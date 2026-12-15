"""Videos without a screen: the first frame, playing, pausing, seeking, and
keeping the sound with the picture. Needs PyAV; skips cleanly without it."""

import math
import shutil
import struct
import subprocess
import sys
import tempfile
import time
import types
import unittest
from pathlib import Path
from unittest import mock

from vortexview import video
from vortexview.video import AudioBuffer, Clock, clock_text

try:
    import av
    from PIL import Image

    HAVE_AV = True
except ImportError:
    HAVE_AV = False


def make_video(path: Path, seconds=2.0, size=(320, 240), fps=10, audio=True) -> Path:
    """A clip that tells you where you are in it: it fades from blue to red,
    with a white band along its top edge so you can tell which way is up."""
    path.parent.mkdir(parents=True, exist_ok=True)
    with av.open(str(path), "w") as out:
        picture = out.add_stream("mpeg4", rate=fps)
        picture.codec_context.width, picture.codec_context.height = size
        picture.codec_context.pix_fmt = "yuv420p"
        sound = None
        if audio:
            sound = out.add_stream("aac", rate=44100)
            sound.codec_context.layout = "mono"
        count = int(seconds * fps)
        for i in range(count):
            image = Image.new("RGB", size, shade_at(i / fps, seconds))
            image.paste((255, 255, 255), (0, 0, size[0], size[1] // 4))
            frame = av.VideoFrame.from_image(image)
            frame.pts = i
            for packet in picture.encode(frame):
                out.mux(packet)
        for packet in picture.encode():
            out.mux(packet)
        if sound is not None:
            total, done = int(seconds * 44100), 0
            while done < total:
                samples = min(1024, total - done)
                data = b"".join(
                    struct.pack("<h", int(8000 * math.sin(2 * math.pi * 440 * (done + j) / 44100)))
                    for j in range(samples)
                )
                frame = av.AudioFrame(format="s16", layout="mono", samples=samples)
                frame.sample_rate = 44100
                frame.planes[0].update(data)
                frame.pts = done
                for packet in sound.encode(frame):
                    out.mux(packet)
                done += samples
            for packet in sound.encode():
                out.mux(packet)
    return path


def shade_at(at: float, seconds: float) -> tuple[int, int, int]:
    red = int(255 * min(at / seconds, 1))
    return (red, 0, 255 - red)


def time_in(image) -> float:
    """Reads the time back off a frame of make_video's 2-second clip."""
    red = image.convert("RGB").getpixel((image.width // 2, image.height * 3 // 4))[0]
    return red / 255 * 2.0


class PureTests(unittest.TestCase):
    def test_fit(self):
        self.assertEqual(video.fit((1920, 1080), (960, 960)), (960, 540))
        self.assertEqual(video.fit((320, 240), (640, 640)), (640, 480))
        self.assertEqual(video.fit((320, 240), (640, 640), upscale=False), (320, 240))

    def test_clock_text(self):
        self.assertEqual(clock_text(0), "0:00")
        self.assertEqual(clock_text(65.9), "1:05")
        self.assertEqual(clock_text(3725), "1:02:05")
        self.assertEqual(clock_text(None), "–:––")

    def test_clock_runs_and_holds(self):
        clock = Clock()
        self.assertEqual(clock.now(), 0.0)
        clock.run(5.0)
        time.sleep(0.05)
        self.assertGreater(clock.now(), 5.03)
        clock.hold()
        held = clock.now()
        time.sleep(0.03)
        self.assertEqual(clock.now(), held)
        self.assertFalse(clock.running)


class AudioBufferTests(unittest.TestCase):
    """Mono, 1000 frames a second, so a frame is a millisecond (2 bytes)."""

    def setUp(self):
        self.buffer = AudioBuffer(rate=1000, channels=1)

    def samples(self, data: bytes) -> list:
        return list(struct.unpack(f"<{len(data) // 2}h", data))

    def test_on_time_sound_is_played_as_it_is(self):
        self.buffer.add(1.0, struct.pack("<4h", 1, 2, 3, 4))
        self.assertEqual(self.samples(self.buffer.read(4, at=1.0)), [1, 2, 3, 4])

    def test_early_sound_waits_behind_silence(self):
        self.buffer.add(1.1, struct.pack("<3h", 7, 8, 9))
        out = self.samples(self.buffer.read(103, at=1.0))
        self.assertEqual(out[:100], [0] * 100)
        self.assertEqual(out[100:], [7, 8, 9])

    def test_late_sound_is_skipped_to_now(self):
        self.buffer.add(1.0, struct.pack("<200h", *range(200)))
        out = self.samples(self.buffer.read(3, at=1.1))
        self.assertEqual(out, [100, 101, 102])
        # ...and carries on from there.
        self.assertEqual(self.samples(self.buffer.read(2, at=1.103)), [103, 104])

    def test_small_slips_are_not_corrected(self):
        self.buffer.add(1.0, struct.pack("<3h", 5, 6, 7))
        self.assertEqual(self.samples(self.buffer.read(3, at=1.02)), [5, 6, 7])

    def test_nothing_buffered_is_silence(self):
        self.assertEqual(self.buffer.read(5, at=0.0), bytes(10))

    def test_stereo_is_kept_in_whole_frames(self):
        stereo = AudioBuffer(rate=1000, channels=2)
        stereo.add(0.0, struct.pack("<6h", 1, -1, 2, -2, 3, -3))
        out = stereo.read(2, at=0.0)
        self.assertEqual(struct.unpack("<4h", out), (1, -1, 2, -2))
        self.assertEqual(struct.unpack("<2h", stereo.read(1, at=0.002)), (3, -3))


@unittest.skipUnless(HAVE_AV, "PyAV is needed")
class PlayerTests(unittest.TestCase):
    @classmethod
    def setUpClass(cls):
        cls.tmp = tempfile.TemporaryDirectory()
        cls.clip = make_video(Path(cls.tmp.name) / "clip.mp4")
        cls.silent = make_video(Path(cls.tmp.name) / "silent.mp4", audio=False)

    @classmethod
    def tearDownClass(cls):
        cls.tmp.cleanup()

    def open(self, path=None, **kwargs) -> "video.Player":
        player = video.Player(path or self.clip, (640, 640), sound=False, **kwargs)
        self.addCleanup(player.close)
        return player

    def wait_for_frame(self, player, timeout=5.0):
        deadline = time.monotonic() + timeout
        while time.monotonic() < deadline:
            image = player.frame_due()
            if image is not None:
                return image
            time.sleep(0.005)
        self.fail("no picture came")

    def test_poster(self):
        image, info = video.poster(self.clip, 100)
        self.assertEqual(image.size, (100, 75))
        self.assertEqual(info.size, (320, 240))
        self.assertAlmostEqual(info.duration, 2.0, delta=0.15)
        self.assertTrue(info.has_audio)
        self.assertFalse(video.poster(self.silent, 100)[1].has_audio)
        self.assertLess(time_in(image), 0.15)

    def test_not_a_video(self):
        broken = Path(self.tmp.name) / "broken.mp4"
        broken.write_bytes(b"not a video at all")
        with self.assertRaises(Exception):
            video.poster(broken, 100)
        with self.assertRaises(Exception):
            video.Player(broken, (100, 100), sound=False)

    def test_first_picture_comes_paused_and_fitted(self):
        player = self.open()
        image = self.wait_for_frame(player)
        self.assertEqual(image.size, (640, 480))  # fitted to the box, upscaled
        self.assertFalse(player.playing)
        time.sleep(0.2)
        self.assertIsNone(player.frame_due())
        self.assertEqual(player.position(), 0.0)

    def test_plays_in_time_to_the_end(self):
        player = self.open(self.silent)
        self.wait_for_frame(player)
        started = time.monotonic()
        player.play()
        seen = []
        while not player.ended and time.monotonic() - started < 6:
            image = player.frame_due()
            if image is not None:
                seen.append((time.monotonic() - started, time_in(image)))
            time.sleep(0.01)
        self.assertTrue(player.ended)
        self.assertFalse(player.playing)
        took = time.monotonic() - started
        self.assertGreater(took, 1.6)
        self.assertLess(took, 3.5)
        self.assertGreater(len(seen), 10)
        # Each picture is shown when its time comes, not as fast as it decodes.
        for when, at in seen:
            self.assertLess(abs(when - at), 0.4, (when, at))
        self.assertAlmostEqual(player.position(), 2.0, delta=0.15)

    def test_pause_holds_still(self):
        player = self.open()
        self.wait_for_frame(player)
        player.play()
        time.sleep(0.4)
        player.frame_due()
        player.pause()
        held = player.position()
        time.sleep(0.3)
        self.assertIsNone(player.frame_due())
        self.assertEqual(player.position(), held)
        self.assertGreater(held, 0.2)

    def test_seek_shows_the_picture_there_even_when_paused(self):
        player = self.open()
        self.wait_for_frame(player)
        player.seek(1.5)
        image = self.wait_for_frame(player)
        self.assertAlmostEqual(time_in(image), 1.5, delta=0.15)
        self.assertAlmostEqual(player.position(), 1.5, delta=0.11)
        self.assertFalse(player.playing)

    def test_seek_back_after_the_end_and_play_again(self):
        player = self.open(self.silent)
        self.wait_for_frame(player)
        player.seek(1.8)
        self.wait_for_frame(player)
        player.play()
        deadline = time.monotonic() + 3
        while not player.ended and time.monotonic() < deadline:
            player.frame_due()
            time.sleep(0.01)
        self.assertTrue(player.ended)
        player.play()  # from the start again
        self.assertTrue(player.playing)
        image = self.wait_for_frame(player)
        self.assertLess(time_in(image), 0.2)

    def test_resizing_changes_the_pictures_that_follow(self):
        player = self.open()
        self.wait_for_frame(player)
        player.set_box((160, 160))
        player.seek(1.0)
        self.assertEqual(self.wait_for_frame(player).size, (160, 120))

    def test_close_lets_go_of_the_file(self):
        copy = Path(self.tmp.name) / "moving.mp4"
        shutil.copy(self.clip, copy)
        player = video.Player(copy, (320, 320), sound=False)
        self.wait_for_frame(player)
        player.play()
        player.close()
        self.assertFalse(player._thread.is_alive())
        moved = copy.rename(copy.with_name("moved.mp4"))  # fails on Windows if still open
        moved.unlink()

    def test_with_sound_asked_for_but_no_device_it_still_plays(self):
        player = video.Player(self.clip, (320, 320), sound=True)
        self.addCleanup(player.close)
        self.wait_for_frame(player)
        player.play()
        time.sleep(0.3)
        self.assertGreater(player.position(), 0.1)

    def test_the_sound_card_gets_the_sound_for_the_moment_it_plays(self):
        """With a stand-in for sounddevice: the callback is the sound card asking."""
        streams = []

        class FakeStream:
            latency = 0.0

            def __init__(self, samplerate, channels, dtype, callback):
                self.samplerate, self.channels, self.callback = samplerate, channels, callback
                self.started = self.closed = False
                streams.append(self)

            def start(self):
                self.started = True

            def stop(self):
                pass

            def close(self):
                self.closed = True

        fake = mock.MagicMock(RawOutputStream=FakeStream)
        with mock.patch.dict(sys.modules, {"sounddevice": fake}):
            player = video.Player(self.clip, (320, 320), sound=True)
        self.addCleanup(player.close)
        self.assertTrue(player.has_sound)
        stream = streams[0]
        self.assertEqual((stream.samplerate, stream.channels), (44100, 1))
        self.assertTrue(stream.started)

        def ask(frames=441):
            out = bytearray(frames * 2)
            timing = types.SimpleNamespace(outputBufferDacTime=0.0, currentTime=0.0)
            stream.callback(out, frames, timing, None)
            return struct.unpack(f"<{frames}h", bytes(out))

        self.wait_for_frame(player)
        self.assertEqual(set(ask()), {0}, "silent while paused")
        player.seek(1.0)
        self.wait_for_frame(player)
        player.play()
        deadline = time.monotonic() + 3
        heard = ()
        while time.monotonic() < deadline and max(heard, default=0) < 4000:
            time.sleep(0.02)
            player.frame_due()
            heard = ask()
        self.assertGreater(max(heard), 4000, "the 440 Hz tone, from the middle of the clip")
        player.muted = True
        time.sleep(0.02)
        self.assertEqual(set(ask()), {0}, "muted")
        player.close()
        self.assertTrue(stream.closed)

    @unittest.skipUnless(shutil.which("ffmpeg"), "ffmpeg is needed to tag a clip as rotated")
    def test_a_phone_video_is_the_right_way_up(self):
        for angle in ("90", "-90"):
            rotated = Path(self.tmp.name) / f"rotated{angle}.mp4"
            subprocess.run(
                ["ffmpeg", "-v", "error", "-y", "-display_rotation", angle, "-i", str(self.silent), "-c", "copy", str(rotated)],
                check=True,
            )
            image, info = video.poster(rotated, 1000)
            self.assertEqual(info.size, (240, 320))
            self.assertEqual(image.size, (240, 320))
            # The band along the clip's top edge is now down one side: the same side ffmpeg turns it to.
            expected = Path(self.tmp.name) / f"ffmpeg{angle}.png"
            subprocess.run(["ffmpeg", "-v", "error", "-y", "-i", str(rotated), "-frames:v", "1", str(expected)], check=True)
            with Image.open(expected) as reference:
                reference = reference.convert("RGB")
                for x in (5, 235):
                    mine, theirs = image.getpixel((x, 160)), reference.getpixel((x, 160))
                    self.assertLess(sum(abs(a - b) for a, b in zip(mine, theirs)), 60, (angle, x, mine, theirs))


if __name__ == "__main__":
    unittest.main()
