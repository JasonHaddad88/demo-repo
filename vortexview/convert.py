"""Turning a photo into another file format, with Pillow.

The picture is turned the right way up first (phones store rotation as a
tag, which some programs ignore), and the camera details (EXIF: date,
camera, location) and colour profile come along wherever the new format
can hold them. Two names for the same format, such as JFIF and JPG, need no
conversion at all: the file is only renamed, so nothing is lost.
"""

from __future__ import annotations

from pathlib import Path
from typing import Callable

from PIL import Image, ImageOps

# What can be chosen, in menu order: (label, suffix written).
FORMATS: list[tuple[str, str]] = [
    ("JPEG", ".jpg"),
    ("PNG", ".png"),
    ("WebP", ".webp"),
    ("BMP", ".bmp"),
    ("TIFF", ".tif"),
    ("GIF", ".gif"),
]

# Suffixes that are the same format under another name.
_SAME = [
    {".jpg", ".jpeg", ".jpe", ".jfif"},
    {".tif", ".tiff"},
]

_PIL_FORMAT = {".jpg": "JPEG", ".png": "PNG", ".webp": "WEBP", ".bmp": "BMP", ".tif": "TIFF", ".gif": "GIF"}


def same_format(a: str, b: str) -> bool:
    a, b = a.lower(), b.lower()
    return a == b or any(a in group and b in group for group in _SAME)


def label_of(suffix: str) -> str:
    """"JPEG" for .jfif, "PNG" for .png…: the format a suffix stands for."""
    for label, written in FORMATS:
        if same_format(suffix, written):
            return label
    return suffix.lstrip(".").upper()


def encoder(source: Path, suffix: str) -> Callable[[Path, Path], None] | None:
    """What converts [source] to [suffix]: None when renaming is enough."""
    if same_format(source.suffix, suffix):
        return None
    return lambda src, dst: encode(src, dst, suffix)


def encode(source: Path, destination: Path, suffix: str) -> None:
    fmt = _PIL_FORMAT[suffix.lower()]
    with Image.open(source) as original:
        original.load()
        icc = original.info.get("icc_profile")
        exif = original.getexif()
        picture = ImageOps.exif_transpose(original)
    # The pixels are upright now, so the "rotate me" tag must not be applied again.
    exif.pop(0x0112, None)

    picture = _fit_mode(picture, fmt)
    options: dict = {}
    if fmt == "JPEG":
        options.update(quality=92, optimize=True)
    elif fmt == "WEBP":
        options.update(quality=90, method=6)
    elif fmt == "PNG":
        options.update(optimize=True)
    elif fmt == "TIFF":
        options.update(compression="tiff_lzw")
    if fmt in ("JPEG", "WEBP", "PNG", "TIFF") and len(exif):
        options["exif"] = exif.tobytes()
    if fmt in ("JPEG", "WEBP", "PNG", "TIFF") and icc:
        options["icc_profile"] = icc

    picture.save(destination, fmt, **options)
    # Read it back: a file that won't open is no replacement for the original.
    with Image.open(destination) as check:
        check.verify()


def _fit_mode(picture: Image.Image, fmt: str) -> Image.Image:
    """Into a pixel mode the format can store."""
    has_alpha = picture.mode in ("RGBA", "LA", "PA") or (picture.mode == "P" and "transparency" in picture.info)
    if fmt == "JPEG":
        if has_alpha:
            # JPEG has no transparency: what was see-through becomes white.
            rgba = picture.convert("RGBA")
            flat = Image.new("RGB", rgba.size, (255, 255, 255))
            flat.paste(rgba, mask=rgba.getchannel("A"))
            return flat
        return picture if picture.mode in ("RGB", "L", "CMYK") else picture.convert("RGB")
    if fmt in ("PNG", "WEBP", "BMP"):
        if has_alpha:
            return picture.convert("RGBA")
        if fmt == "PNG" and picture.mode in ("L", "P", "RGB", "I;16"):
            return picture
        return picture if picture.mode in ("RGB", "L") else picture.convert("RGB")
    if fmt == "GIF":
        return picture.convert("RGBA" if has_alpha else "RGB")
    return picture  # TIFF takes anything
