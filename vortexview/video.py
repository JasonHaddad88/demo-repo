"""Videos: the first frame, to show at once, and playing them in the window
with their sound.

PyAV (FFmpeg, bundled in its wheel) decodes and sounddevice plays the sound.
Both are optional. Without PyAV, videos are still listed and can be moved, but
not shown; without sounddevice, or with no sound device, they play silently.

Nothing here touches Tk: the window asks the player for the picture that is
due and draws it, so all of this can be tested without a screen.
"""

from __future__ import annotations

import importlib.util
import threading
import time
from collections import deque
from dataclasses import dataclass
from pathlib import Path

from PIL import Image


def available() -> bool:
    return importlib.util.find_spec("av") is not None


def sound_available() -> bool:
    try:
        import sounddevice  # noqa: F401 - fails without the PortAudio library
    except (ImportError, OSError):
        return False
    return True


@dataclass(frozen=True)
class Info:
    size: tuple[int, int]  # as seen: a phone's portrait video is stored sideways
    duration: float | None  # seconds
    has_audio: bool


def fit(size: tuple[int, int], box: tuple[int, int], upscale: bool = True) -> tuple[int, int]:
    """[size] scaled to fit inside [box], keeping its shape."""
    width, height = max(size[0], 1), max(size[1], 1)
    scale = min(box[0] / width, box[1] / height)
    if not upscale:
        scale = min(scale, 1.0)
    return max(2, round(width * scale)), max(2, round(height * scale))


def _rotation(frame) -> int:
    """Degrees to turn the stored picture anticlockwise to see it the right way up."""
    try:
        angle = int(getattr(frame, "rotation", 0) or 0)
    except (TypeError, ValueError):
        return 0
    return angle % 360 if angle % 90 == 0 else 0


def display_size(frame) -> tuple[int, int]:
    width, height = frame.width, frame.height
    aspect = getattr(frame, "sample_aspect_ratio", None)
    if aspect and aspect.numerator and aspect.denominator and aspect != 1:
        width = round(width * aspect.numerator / aspect.denominator)
    if _rotation(frame) in (90, 270):
        width, height = height, width
    return width, height


def frame_image(frame, box: tuple[int, int], upscale: bool = True) -> Image.Image:
    """The frame as a picture fitted to [box], turned the right way up."""
    width, height = fit(display_size(frame), box, upscale)
    angle = _rotation(frame)
    stored = (height, width) if angle in (90, 270) else (width, height)
    # FFmpeg's scaler, on this (worker) thread: much quicker than Pillow.
    image = frame.reformat(width=stored[0], height=stored[1], format="rgb24").to_image()
    if angle:
        image = image.rotate(angle, expand=True)  # multiples of 90: an exact transpose
    return image


def _start_time(container) -> float:
    start = container.start_time
    return start / 1_000_000 if start else 0.0


def _duration(container, stream) -> float | None:
    if container.duration:
        return container.duration / 1_000_000
    if stream.duration and stream.time_base:
        return float(stream.duration * stream.time_base)
    return None


def poster(path: Path, max_side: int) -> tuple[Image.Image, Info]:
    """The video's first frame, at most [max_side] a side, and what it is."""
    import av

    with av.open(str(path)) as container:
        if not container.streams.video:
            raise ValueError("there's no picture in it")
        stream = container.streams.video[0]
        stream.codec_context.thread_type = "AUTO"
        duration = _duration(container, stream)
        has_audio = bool(container.streams.audio)
        for frame in container.decode(stream):
            image = frame_image(frame, (max_side, max_side), upscale=False)
            return image, Info(display_size(frame), duration, has_audio)
    raise ValueError("there's no picture in it")


class Clock:
    """Where playback is in the video, in seconds. It runs with the wall clock
    while playing, and holds still while paused or waiting for a picture."""

    def __init__(self) -> None:
        self._lock = threading.Lock()
        self._base = 0.0
        self._since: float | None = None

    def now(self) -> float:
        with self._lock:
            if self._since is None:
                return self._base
            return self._base + time.monotonic() - self._since

    @property
    def running(self) -> bool:
        return self._since is not None

    def run(self, at: float | None = None) -> None:
        now = self.now() if at is None else at
        with self._lock:
            self._base, self._since = now, time.monotonic()

    def hold(self, at: float | None = None) -> None:
        now = self.now() if at is None else at
        with self._lock:
            self._base, self._since = now, None


class AudioBuffer:
    """Decoded sound waiting to be heard, each piece with its time in the video.

    read() gives the sound card what belongs at a given moment of the video:
    sound that is late is dropped and sound that is early waits behind
    silence, so the sound stays with the picture through a stall or a seek.
    """

    SLACK = 0.04  # seconds out before it is put right: less is heard as clicks

    def __init__(self, rate: int, channels: int) -> None:
        self.rate = rate
        self.frame_bytes = channels * 2  # 16-bit samples, interleaved
        self._chunks: deque[tuple[float, bytes]] = deque()
        self._lock = threading.Lock()

    def add(self, start: float, data: bytes) -> None:
        if data:
            with self._lock:
                self._chunks.append((start, data))

    def clear(self) -> None:
        with self._lock:
            self._chunks.clear()

    def _seconds(self, size: int) -> float:
        return size // self.frame_bytes / self.rate

    def read(self, frames: int, at: float) -> bytes:
        """[frames] sound frames for the moment [at] seconds into the video."""
        need = frames * self.frame_bytes
        out = bytearray()
        with self._lock:
            chunks = self._chunks
            while len(out) < need and chunks:
                start, data = chunks[0]
                gap = start - (at + self._seconds(len(out)))
                if gap > self.SLACK:
                    # Not yet: silence until it is due.
                    wait = max(1, int(gap * self.rate)) * self.frame_bytes
                    out += bytes(min(need - len(out), wait))
                    continue
                if gap < -self.SLACK:
                    # Late: skip to the part that belongs now.
                    drop = int(-gap * self.rate) * self.frame_bytes
                    if drop >= len(data):
                        chunks.popleft()
                    else:
                        chunks[0] = (start + self._seconds(drop), data[drop:])
                    continue
                take = min(need - len(out), len(data))
                out += data[:take]
                if take == len(data):
                    chunks.popleft()
                else:
                    chunks[0] = (start + self._seconds(take), data[take:])
        out += bytes(need - len(out))
        return bytes(out)


class Player:
    """Plays one video: decodes ahead on a thread, and hands the window the
    picture that is due each time it asks (see [frame_due]).

    Pictures come fitted to [box], the size of the area they are shown in;
    change it with [set_box] when the window is resized.
    """

    AHEAD = 6  # decoded pictures kept ready

    def __init__(self, path: Path, box: tuple[int, int], sound: bool = True, muted: bool = False) -> None:
        import av

        self.path = Path(path)
        self.container = av.open(str(path))
        try:
            if not self.container.streams.video:
                raise ValueError("there's no picture in it")
            self.video = self.container.streams.video[0]
            self.video.codec_context.thread_type = "AUTO"
            self.audio = self.container.streams.audio[0] if self.container.streams.audio else None
        except Exception:
            self.container.close()
            raise
        self.start = _start_time(self.container)
        self.duration = _duration(self.container, self.video)
        self.box = box
        self.muted = muted
        self.clock = Clock()
        self.playing = False
        self.ended = False
        self.error = ""
        self.sound_error = ""
        self.last_time = 0.0

        self._cond = threading.Condition()
        self._frames: deque[tuple[float, Image.Image]] = deque()
        self._seek: float | None = 0.0  # the decoder starts by "seeking" to the start
        self._eof = False
        self._stop = False
        # Until the first picture after opening or a seek arrives, the clock waits.
        self._waiting = True

        self._out = None
        self._sound: AudioBuffer | None = None
        self._layout = "stereo"
        if self.audio is not None and sound:
            self._open_sound()

        self._thread = threading.Thread(target=self._run, name="vortexview-video", daemon=True)
        self._thread.start()

    # -- sound ------------------------------------------------------------------

    def _open_sound(self) -> None:
        try:
            import sounddevice
        except (ImportError, OSError) as exc:
            self.sound_error = f"no sound: {exc}"
            return
        channels = 1 if (self.audio.codec_context.channels or 2) == 1 else 2
        self._layout = "mono" if channels == 1 else "stereo"
        last: Exception | None = None
        for rate in dict.fromkeys((self.audio.codec_context.sample_rate or 48000, 48000, 44100)):
            try:
                out = sounddevice.RawOutputStream(
                    samplerate=rate, channels=channels, dtype="int16", callback=self._callback,
                )
            except Exception as exc:  # noqa: BLE001 - no device, or not at this rate
                last = exc
                continue
            self._sound = AudioBuffer(rate, channels)
            self._out = out
            out.start()
            return
        self.sound_error = f"no sound: {last}"

    def _callback(self, outdata, frames, time_info, _status) -> None:
        sound = self._sound
        if sound is None or not self.clock.running:
            outdata[:] = bytes(len(outdata))
            return
        try:
            ahead = max(0.0, time_info.outputBufferDacTime - time_info.currentTime)
        except AttributeError:
            ahead = 0.0
        if not ahead or ahead > 1:
            ahead = getattr(self._out, "latency", 0.0) or 0.0
        data = sound.read(frames, self.clock.now() + ahead)
        outdata[:] = bytes(len(data)) if self.muted else data

    # -- decoding (on its own thread) ---------------------------------------------

    def _run(self) -> None:
        try:
            self._decode()
        except Exception as exc:  # noqa: BLE001 - shown in the window, never fatal
            with self._cond:
                self.error = str(exc) or type(exc).__name__
                self._eof = True
                self._cond.notify_all()
        finally:
            self.container.close()

    def _decode(self) -> None:
        import av

        streams = [self.video] + ([self.audio] if self._sound is not None else [])
        packets = iter(())
        skip_before = 0.0
        resampler = None
        while True:
            with self._cond:
                if self._stop:
                    return
                if self._seek is not None:
                    skip_before, self._seek = self._seek, None
                    self._eof = False
                    target = skip_before + self.start
                    if skip_before > 0:
                        self.container.seek(int(target * 1_000_000), backward=True)
                    else:
                        self.container.seek(0, backward=True)
                    packets = self.container.demux(*streams)
                    if self._sound is not None:
                        resampler = av.AudioResampler(format="s16", layout=self._layout, rate=self._sound.rate)
                elif self._eof:
                    self._cond.wait()
                    continue
            try:
                packet = next(packets)
            except StopIteration:
                with self._cond:
                    if self._seek is None:
                        self._eof = True
                    self._cond.notify_all()
                continue
            try:
                frames = packet.decode()
            except av.FFmpegError:
                continue  # a damaged packet: carry on with the next
            for frame in frames:
                if frame.time is None:
                    continue
                at = frame.time - self.start
                if packet.stream is self.video:
                    if at < skip_before - 0.001:
                        continue  # on the way from the key frame to where we seeked
                    image = frame_image(frame, self.box)
                    with self._cond:
                        while len(self._frames) >= self.AHEAD and not self._stop and self._seek is None:
                            self._cond.wait(0.2)
                        if self._stop or self._seek is not None:
                            break
                        self._frames.append((at, image))
                        self._cond.notify_all()
                elif resampler is not None and self._sound is not None:
                    for out in resampler.resample(frame):
                        size = out.samples * self._sound.frame_bytes
                        self._sound.add(at, bytes(out.planes[0])[:size])
                        at += out.samples / self._sound.rate

    # -- what the window calls ------------------------------------------------------

    def frame_due(self) -> Image.Image | None:
        """The picture to show now, if it changed since the last call; None if not.
        Call it often (every 10 ms or so) while a video is on screen."""
        with self._cond:
            frames = self._frames
            if self._waiting:
                if frames:
                    at, image = frames.popleft()
                    self._cond.notify_all()
                    self._waiting = False
                    self.last_time = at
                    if self.playing:
                        self.clock.run(at)
                    else:
                        self.clock.hold(at)
                    return image
                if self._eof:
                    self._finish()
                return None
            if not self.playing:
                return None
            now = self.clock.now()
            chosen = None
            # Pictures whose time has passed are skipped: the video keeps time.
            while frames and frames[0][0] <= now:
                self.last_time, chosen = frames.popleft()
            if chosen is not None:
                self._cond.notify_all()
                return chosen
            if not frames:
                if self._eof:
                    if self.duration is None or now >= min(self.duration, self.last_time + 0.5):
                        self._finish()
                elif now > self.last_time + 0.3:
                    # Decoding has fallen behind: wait for it rather than race ahead.
                    self.clock.hold(self.last_time)
                    self._waiting = True
            return None

    def _finish(self) -> None:
        self.playing = False
        self.ended = True
        end = self.duration if self.duration is not None else self.last_time
        self.clock.hold(max(end, self.last_time))

    def position(self) -> float:
        now = self.clock.now()
        return min(now, self.duration) if self.duration else now

    def play(self) -> None:
        if self.ended:
            self.seek(0.0)
        self.playing = True
        with self._cond:
            if not self._waiting:
                self.clock.run()

    def pause(self) -> None:
        self.playing = False
        self.clock.hold()

    def toggle(self) -> bool:
        """Play or pause; True if it is now playing."""
        if self.playing:
            self.pause()
        else:
            self.play()
        return self.playing

    def seek(self, seconds: float) -> None:
        """Go to [seconds] into the video; the picture there shows next."""
        end = self.duration if self.duration is not None else max(self.last_time, seconds)
        seconds = max(0.0, min(seconds, max(end - 0.05, 0.0)))
        with self._cond:
            self._seek = seconds
            self._frames.clear()
            if self._sound is not None:
                self._sound.clear()
            self._waiting = True
            self._eof = False
            self.ended = False
            self.last_time = seconds
            self.clock.hold(seconds)
            self._cond.notify_all()

    def set_box(self, box: tuple[int, int]) -> None:
        self.box = (max(box[0], 2), max(box[1], 2))

    @property
    def has_sound(self) -> bool:
        return self._out is not None

    def close(self) -> None:
        """Stops, and lets go of the file (Windows can't move a file that is open)."""
        with self._cond:
            self._stop = True
            self._cond.notify_all()
        if self._out is not None:
            try:
                self._out.stop()
                self._out.close()
            except Exception:  # noqa: BLE001 - the device went away: nothing to stop
                pass
            self._out = None
        self._thread.join(timeout=5)


def clock_text(seconds: float | None) -> str:
    """1:05, or 1:02:05 for an hour or more."""
    if seconds is None:
        return "–:––"
    seconds = max(int(seconds), 0)
    hours, rest = divmod(seconds, 3600)
    minutes, secs = divmod(rest, 60)
    return f"{hours}:{minutes:02d}:{secs:02d}" if hours else f"{minutes}:{secs:02d}"
