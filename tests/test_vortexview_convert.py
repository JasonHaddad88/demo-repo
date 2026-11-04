"""Converting a photo in place: the new file, the original gone, and Undo."""

import tempfile
import unittest
from pathlib import Path

from vortexview import convert
from vortexview.library import Conversion, Gallery, MoveError

try:
    from PIL import Image

    HAVE_PIL = True
except ImportError:  # pragma: no cover
    HAVE_PIL = False


def photo(path: Path, size=(120, 80), colour=(200, 60, 40), mode="RGB", orientation=None, fmt="JPEG") -> Path:
    path.parent.mkdir(parents=True, exist_ok=True)
    image = Image.new(mode, size, colour)
    exif = Image.Exif()
    exif[0x010F] = "VortexCam"  # Make
    if orientation is not None:
        exif[0x0112] = orientation
    options = {"exif": exif.tobytes()} if fmt in ("JPEG", "PNG", "WEBP") else {}
    image.save(path, fmt, **options)
    return path


@unittest.skipUnless(HAVE_PIL, "Pillow is needed")
class ConvertTests(unittest.TestCase):
    def setUp(self):
        self.tmp = tempfile.TemporaryDirectory()
        self.addCleanup(self.tmp.cleanup)
        self.root = Path(self.tmp.name)
        self.photos = self.root / "Photos"
        self.stash = self.root / "stash"
        photo(self.photos / "IMG_1.jfif")
        photo(self.photos / "IMG_2.jpg", colour=(30, 90, 200))
        photo(self.photos / "IMG_3.jpg", colour=(40, 160, 90))
        self.gallery = Gallery()
        self.gallery.open(self.photos)

    def names(self):
        return sorted(p.name for p in self.photos.iterdir())

    def convert(self, suffix):
        current = self.gallery.current
        return self.gallery.convert_current(suffix, convert.encoder(current, suffix), self.stash)

    def test_jfif_to_png_replaces_the_original(self):
        record = self.convert(".png")
        self.assertEqual(self.names(), ["IMG_1.png", "IMG_2.jpg", "IMG_3.jpg"])
        with Image.open(self.photos / "IMG_1.png") as made:
            self.assertEqual(made.format, "PNG")
            self.assertEqual(made.size, (120, 80))
            self.assertEqual(made.getexif().get(0x010F), "VortexCam", "camera details carried over")
            red = made.convert("RGB").getpixel((60, 40))
        self.assertGreater(red[0], 180)
        self.assertEqual(self.gallery.current.name, "IMG_1.png", "the new file is on screen")
        self.assertEqual(len(self.gallery.images), 3)
        self.assertIsNotNone(record.stash)

    def test_jfif_to_jpg_is_only_a_rename(self):
        before = (self.photos / "IMG_1.jfif").read_bytes()
        record = self.convert(".jpg")
        self.assertIsNone(record.stash)
        self.assertEqual((self.photos / "IMG_1.jpg").read_bytes(), before, "not re-encoded: no quality lost")
        self.assertFalse((self.photos / "IMG_1.jfif").exists())

    def test_undo_brings_back_the_exact_original(self):
        before = (self.photos / "IMG_1.jfif").read_bytes()
        self.convert(".webp")
        self.assertIsInstance(self.gallery.undo(), Conversion)
        self.assertEqual(self.names(), ["IMG_1.jfif", "IMG_2.jpg", "IMG_3.jpg"])
        self.assertEqual((self.photos / "IMG_1.jfif").read_bytes(), before)
        self.assertEqual(self.gallery.current.name, "IMG_1.jfif")
        self.assertEqual(list(self.stash.iterdir()), [], "the stashed copy is cleaned up")

    def test_undo_of_a_rename(self):
        self.convert(".jpg")
        self.gallery.undo()
        self.assertEqual(self.names(), ["IMG_1.jfif", "IMG_2.jpg", "IMG_3.jpg"])

    def test_never_overwrites_another_photo(self):
        photo(self.photos / "IMG_1.png", colour=(0, 0, 0), fmt="PNG")
        self.gallery.reload()
        self.gallery.go_to([p.name for p in self.gallery.images].index("IMG_1.jfif"))
        record = self.convert(".png")
        self.assertEqual(record.result.name, "IMG_1 (2).png")
        with Image.open(self.photos / "IMG_1.png") as untouched:
            self.assertEqual(untouched.convert("RGB").getpixel((5, 5)), (0, 0, 0))

    def test_a_failed_conversion_changes_nothing(self):
        def broken(src, dst):
            dst.write_bytes(b"half a file")
            raise OSError("disk full")

        before = self.names()
        with self.assertRaises(MoveError) as caught:
            self.gallery.convert_current(".png", broken, self.stash)
        self.assertIn("disk full", str(caught.exception))
        self.assertEqual(self.names(), before, "no half-written file left, original still there")
        self.assertFalse(self.gallery.history)

    def test_converting_to_its_own_format_is_refused(self):
        self.gallery.go(1)  # IMG_2.jpg
        with self.assertRaises(MoveError):
            self.convert(".jpg")

    def test_moves_and_conversions_undo_in_order(self):
        keep = self.root / "Keepers"
        keep.mkdir()
        self.convert(".png")  # IMG_1.jfif -> IMG_1.png
        self.gallery.move_current(keep)  # IMG_1.png -> Keepers
        self.gallery.undo()  # the move
        self.assertTrue((self.photos / "IMG_1.png").exists())
        self.gallery.undo()  # the conversion
        self.assertTrue((self.photos / "IMG_1.jfif").exists())
        self.assertFalse((self.photos / "IMG_1.png").exists())

    def test_phone_photos_are_turned_upright(self):
        sideways = photo(self.photos / "IMG_0.jpg", size=(160, 90), orientation=6)
        out = self.root / "upright.png"
        convert.encode(sideways, out, ".png")
        with Image.open(out) as made:
            self.assertEqual(made.size, (90, 160), "pixels rotated")
            self.assertNotIn(0x0112, made.getexif(), "and not told to rotate again")

    def test_transparency_becomes_white_in_jpeg(self):
        clear = photo(self.photos / "logo.png", mode="RGBA", colour=(0, 0, 0, 0), fmt="PNG")
        out = self.root / "logo.jpg"
        convert.encode(clear, out, ".jpg")
        with Image.open(out) as made:
            self.assertEqual(made.mode, "RGB")
            self.assertGreater(min(made.getpixel((10, 10))), 245)

    def test_every_format_round_trips(self):
        source = self.photos / "IMG_2.jpg"
        for label, suffix in convert.FORMATS:
            out = self.root / f"out{suffix}"
            convert.encode(source, out, suffix)
            with Image.open(out) as made:
                self.assertEqual(made.size, (120, 80), label)

    def test_labels(self):
        self.assertEqual(convert.label_of(".jfif"), "JPEG")
        self.assertEqual(convert.label_of(".tiff"), "TIFF")
        self.assertTrue(convert.same_format(".JFIF", ".jpg"))
        self.assertFalse(convert.same_format(".png", ".jpg"))


if __name__ == "__main__":
    unittest.main()
