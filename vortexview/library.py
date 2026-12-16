"""The folder you are looking through, the photo or video you are on, and moving it.

No GUI in here, so all of it can be tested without a screen.
"""

from __future__ import annotations

import hashlib
import importlib.util
import json
import os
import random
import re
import shutil
import sys
from dataclasses import asdict, dataclass, field
from pathlib import Path
from typing import Callable, Union

BASE_EXTENSIONS = {
    ".jpg", ".jpeg", ".jpe", ".jfif", ".png", ".gif", ".bmp", ".dib",
    ".webp", ".tif", ".tiff", ".ico",
}
# Pillow reads these only with the pillow-heif plugin installed.
HEIF_EXTENSIONS = {".heic", ".heif", ".avif"}
# Listed (and moved) whether or not PyAV is there to play them.
VIDEO_EXTENSIONS = {
    ".mp4", ".m4v", ".mov", ".avi", ".mkv", ".webm", ".wmv", ".mpg", ".mpeg",
    ".3gp", ".mts", ".m2ts", ".ts", ".flv",
}
MAX_TARGETS = 9

# The orders the folder can be gone through in.
ORDER_NAME = "name"
ORDER_ADDED = "added"  # newest first
ORDER_OLDEST = "oldest"  # date added, oldest first
ORDER_SHUFFLE = "shuffle"
ORDERS = (ORDER_NAME, ORDER_ADDED, ORDER_OLDEST, ORDER_SHUFFLE)
DATE_ORDERS = (ORDER_ADDED, ORDER_OLDEST)


def heif_supported() -> bool:
    return importlib.util.find_spec("pillow_heif") is not None


def image_extensions() -> set[str]:
    return BASE_EXTENSIONS | HEIF_EXTENSIONS if heif_supported() else set(BASE_EXTENSIONS)


def media_extensions() -> set[str]:
    """Everything VortexView lists: photos and videos."""
    return image_extensions() | VIDEO_EXTENSIONS


def is_video(path: Path) -> bool:
    return path.suffix.lower() in VIDEO_EXTENSIONS


def added_time(path: Path) -> float:
    """When the file arrived in its folder, as far as the file system says.

    On Windows (and macOS) that is the file's creation time, Explorer's *Date
    created*: when it was copied, downloaded or saved there. Linux keeps no
    creation time Python can read, so it is the last time the file was
    renamed, moved or changed (st_ctime), which moving a file in also sets.
    """
    try:
        info = path.stat()
    except OSError:
        return 0.0
    birth = getattr(info, "st_birthtime", None)
    return float(birth) if birth is not None else float(info.st_ctime)


def natural_key(name: str) -> list:
    """Sort "IMG_2" before "IMG_10", the way Explorer does."""
    return [int(part) if part.isdigit() else part.lower() for part in re.split(r"(\d+)", name)]


def is_hidden(path: Path) -> bool:
    if path.name.startswith("."):
        return True
    if sys.platform == "win32":
        try:
            attributes = os.stat(path).st_file_attributes  # type: ignore[attr-defined]
        except (OSError, AttributeError):
            return False
        return bool(attributes & 0x2)  # FILE_ATTRIBUTE_HIDDEN
    return False


def scan(folder: Path, extensions: set[str] | None = None) -> list[Path]:
    """The photos and videos directly inside [folder], in natural name order."""
    wanted = extensions if extensions is not None else media_extensions()
    try:
        entries = list(folder.iterdir())
    except OSError as exc:
        raise MoveError(f"Can't read {folder}: {exc.strerror or exc}") from exc
    photos = [
        entry for entry in entries
        if entry.suffix.lower() in wanted and entry.is_file() and not is_hidden(entry)
    ]
    return sorted(photos, key=lambda p: natural_key(p.name))


def shuffle_key(seed: int, name: str) -> int:
    """A photo's place in a shuffle: from its name and the seed alone, so
    moving photos out never reshuffles the rest, and the same seed deals the
    same order again next time."""
    digest = hashlib.blake2b(f"{seed}\0{name}".encode("utf-8"), digest_size=8).digest()
    return int.from_bytes(digest, "big")


def unique_destination(folder: Path, name: str) -> Path:
    """`photo.jpg`, or `photo (2).jpg` if that is taken — never overwrite."""
    candidate = folder / name
    if not candidate.exists():
        return candidate
    stem, suffix = Path(name).stem, Path(name).suffix
    number = 2
    while True:
        candidate = folder / f"{stem} ({number}){suffix}"
        if not candidate.exists():
            return candidate
        number += 1


def same_folder(a: Path, b: Path) -> bool:
    try:
        return a.samefile(b)
    except OSError:
        return os.path.normcase(os.path.abspath(a)) == os.path.normcase(os.path.abspath(b))


class MoveError(Exception):
    """Something a person can fix: the message is shown as is."""


@dataclass(frozen=True)
class Move:
    """One move, remembered so it can be undone."""

    source: Path
    destination: Path
    index: int
    # When the file had arrived in the folder it left, so that in date-added
    # order Undo puts it back where it was rather than at the top.
    added: float | None = None

    @property
    def renamed(self) -> bool:
        return self.source.name != self.destination.name


@dataclass(frozen=True)
class Conversion:
    """One photo converted to another format in place, remembered so it can be undone.

    [stash] is a private copy of the original, kept until the app closes; it is
    None when the conversion was only a rename (JFIF to JPG: the same pixels).
    """

    original: Path
    result: Path
    stash: Path | None
    index: int
    added: float | None = None


Change = Union[Move, Conversion]


class Gallery:
    """A folder of photos and videos, and where you are in it.

    [images] holds both: a video is listed, moved and undone like a photo.
    """

    def __init__(self) -> None:
        self.folder: Path | None = None
        self.images: list[Path] = []
        self.index = 0
        self.history: list[Change] = []
        # The seed of the shuffle in force, or None when not shuffled. Like
        # the date-added order, it carries over to the next folder opened.
        self.shuffle_seed: int | None = None
        # ORDER_ADDED (newest first) or ORDER_OLDEST while going by date added; else None.
        self.date_order: str | None = None
        # Each file's date added, read once per scan so the order holds still
        # while you sort: a file keeps its place even if moving it out and
        # back would give it a new date on disk.
        self._added: dict[Path, float] = {}

    @property
    def order(self) -> str:
        if self.shuffle_seed is not None:
            return ORDER_SHUFFLE
        return self.date_order or ORDER_NAME

    def added(self, path: Path) -> float:
        when = self._added.get(path)
        if when is None:
            when = self._added[path] = added_time(path)
        return when

    def _key(self, path: Path):
        if self.shuffle_seed is not None:
            return (shuffle_key(self.shuffle_seed, path.name), natural_key(path.name))
        if self.date_order is not None:
            # Files that arrived together stay in name order, either way round.
            when = self.added(path)
            return (-when if self.date_order == ORDER_ADDED else when, natural_key(path.name))
        return natural_key(path.name)

    def _sorted(self, paths: list[Path]) -> list[Path]:
        self._added = {}
        return sorted(paths, key=self._key)

    # -- order --------------------------------------------------------------

    def shuffle(self, seed: int | None = None) -> int:
        """Shows the photos in a new random order, from the top of it. Files
        are never renamed: only the viewing order changes."""
        self.shuffle_seed = seed if seed is not None else random.getrandbits(63)
        self.date_order = None
        self.images.sort(key=self._key)
        self.index = 0
        return self.shuffle_seed

    def sort_by_name(self) -> None:
        """Back to name order, staying on the photo you're looking at."""
        current = self.current
        self.shuffle_seed = None
        self.date_order = None
        self.images.sort(key=self._key)
        if current is not None:
            self.index = self.images.index(current)

    def sort_by_added(self, oldest: bool = False) -> None:
        """By the date each file arrived in the folder, newest first (or
        [oldest] first), from the top. Files are never renamed: only the
        viewing order changes."""
        self.shuffle_seed = None
        self.date_order = ORDER_OLDEST if oldest else ORDER_ADDED
        self.images = self._sorted(self.images)
        self.index = 0

    def set_order(self, order: str, seed: int | None = None) -> None:
        """Sets the order without re-sorting: for before a folder is opened."""
        self.date_order = order if order in DATE_ORDERS else None
        self.shuffle_seed = (seed if seed is not None else random.getrandbits(63)) if order == ORDER_SHUFFLE else None

    @property
    def video_count(self) -> int:
        return sum(1 for image in self.images if is_video(image))

    # -- opening ------------------------------------------------------------

    def open(self, path: Path) -> None:
        """Open a folder, or a photo — then its folder, starting at that photo."""
        path = Path(path).expanduser()
        if path.is_file():
            folder, start = path.parent, path
        elif path.is_dir():
            folder, start = path, None
        else:
            raise MoveError(f"{path} doesn't exist")
        images = self._sorted(scan(folder))
        self.folder = folder
        self.images = images
        self.index = 0
        if start is not None:
            for position, image in enumerate(images):
                if same_folder(image, start):
                    self.index = position
                    break

    def reload(self) -> None:
        """Re-read the folder, staying on the same photo when it is still there."""
        if self.folder is None:
            return
        current = self.current
        self.images = self._sorted(scan(self.folder))
        if current is not None and current in self.images:
            self.index = self.images.index(current)
        else:
            self.index = min(self.index, max(len(self.images) - 1, 0))

    # -- where we are -------------------------------------------------------

    @property
    def current(self) -> Path | None:
        if 0 <= self.index < len(self.images):
            return self.images[self.index]
        return None

    def neighbour(self, offset: int) -> Path | None:
        position = self.index + offset
        if 0 <= position < len(self.images):
            return self.images[position]
        return None

    def go(self, delta: int) -> bool:
        """Step forward or back; False at either end."""
        if not self.images:
            return False
        target = max(0, min(len(self.images) - 1, self.index + delta))
        changed = target != self.index
        self.index = target
        return changed

    def go_to(self, position: int) -> None:
        if self.images:
            self.index = max(0, min(len(self.images) - 1, position))

    # -- moving -------------------------------------------------------------

    def move_current(self, target: Path) -> Move:
        """Move the photo on screen into [target]; the next photo takes its place."""
        current = self.current
        if current is None:
            raise MoveError("There's no photo to move")
        target = Path(target)
        if not target.is_dir():
            raise MoveError(f"The folder {target} doesn't exist any more — pick it again")
        if same_folder(current.parent, target):
            raise MoveError(f"{current.name} is already in {target.name}")

        destination = unique_destination(target, current.name)
        added = self.added(current)  # read before it goes
        try:
            # shutil.move renames on the same drive and copies across drives.
            shutil.move(str(current), str(destination))
        except PermissionError as exc:
            raise MoveError(
                f"Couldn't move {current.name}: it's open in another program, or the folder is read-only"
            ) from exc
        except OSError as exc:
            raise MoveError(f"Couldn't move {current.name}: {exc.strerror or exc}") from exc

        record = Move(current, destination, self.index, added)
        self.history.append(record)
        del self.images[self.index]
        if self.index >= len(self.images):
            self.index = max(len(self.images) - 1, 0)
        return record

    # -- converting -----------------------------------------------------------

    def convert_current(
        self,
        suffix: str,
        encode: Callable[[Path, Path], None] | None,
        stash_dir: Path,
    ) -> Conversion:
        """Replaces the photo on screen with the same photo in another format.

        [encode] writes the source file's picture to the destination path, or is
        None when the formats are the same and a rename is all it takes. The new
        file is written and must be complete before the original goes, and the
        original is kept in [stash_dir] so the change can be undone.
        """
        current = self.current
        if current is None:
            raise MoveError("There's no photo to convert")
        if current.suffix.lower() == suffix.lower():
            raise MoveError(f"{current.name} is already a {suffix} file")
        result = unique_destination(current.parent, current.stem + suffix)
        added = self.added(current)
        if encode is None:
            try:
                current.rename(result)
            except PermissionError as exc:
                raise MoveError(f"Couldn't rename {current.name}: it's open in another program, or the folder is read-only") from exc
            except OSError as exc:
                raise MoveError(f"Couldn't rename {current.name}: {exc.strerror or exc}") from exc
            stash = None
        else:
            try:
                encode(current, result)
            except MoveError:
                result.unlink(missing_ok=True)
                raise
            except Exception as exc:  # noqa: BLE001 - any failure leaves the original as it was
                result.unlink(missing_ok=True)
                raise MoveError(f"Couldn't convert {current.name}: {exc}") from exc
            # Only now that the new file is whole does the original go, into the stash.
            stash = None
            try:
                stash_dir.mkdir(parents=True, exist_ok=True)
                stash = unique_destination(stash_dir, current.name)
                shutil.copy2(current, stash)
                current.unlink()
            except OSError as exc:
                result.unlink(missing_ok=True)
                if stash is not None:
                    stash.unlink(missing_ok=True)
                if current.exists() and isinstance(exc, PermissionError):
                    raise MoveError(
                        f"Couldn't replace {current.name}: it's open in another program, or the folder is read-only"
                    ) from exc
                raise MoveError(f"Couldn't replace {current.name}: {exc.strerror or exc}") from exc

        record = Conversion(current, result, stash, self.index, added)
        self.history.append(record)
        del self.images[self.index]
        self._added[result] = added  # the same photo: it keeps its place
        self._insert(result)
        return record

    def _insert(self, path: Path) -> None:
        """Adds [path] where it belongs in the order now, and shows it."""
        key = self._key(path)
        position = next((i for i, image in enumerate(self.images) if self._key(image) > key), len(self.images))
        self.images.insert(position, path)
        self.index = position

    def _undo_conversion(self, last: Conversion) -> Conversion:
        if not last.result.exists():
            self.history.pop()
            raise MoveError(f"Can't undo: {last.result.name} is no longer in {last.result.parent.name}")
        if last.stash is not None and not last.stash.exists():
            self.history.pop()
            raise MoveError(f"Can't undo: the saved copy of {last.original.name} is gone")
        back = last.original if not last.original.exists() else unique_destination(last.original.parent, last.original.name)
        try:
            if last.stash is None:
                last.result.rename(back)
            else:
                shutil.copy2(last.stash, back)
                last.result.unlink()
                last.stash.unlink()
        except OSError as exc:
            raise MoveError(f"Couldn't undo: {exc.strerror or exc}") from exc
        self.history.pop()
        if last.result in self.images:
            self.images.remove(last.result)
        if self.folder is not None and same_folder(back.parent, self.folder):
            self._remember_added(back, last.added)
            self._insert(back)
        return Conversion(last.result, back, None, last.index)

    def _remember_added(self, path: Path, added: float | None) -> None:
        if added is not None:
            self._added[path] = added
        else:
            self._added.pop(path, None)

    # -- undo -----------------------------------------------------------------

    def undo(self) -> Change | None:
        """Undoes the last move or conversion, and shows the photo again."""
        if not self.history:
            return None
        last = self.history[-1]
        if isinstance(last, Conversion):
            return self._undo_conversion(last)
        if not last.destination.exists():
            self.history.pop()
            raise MoveError(f"Can't undo: {last.destination.name} is no longer in {last.destination.parent.name}")
        if not last.source.parent.is_dir():
            raise MoveError(f"Can't undo: the folder {last.source.parent} is gone")
        back = last.source if not last.source.exists() else unique_destination(last.source.parent, last.source.name)
        try:
            shutil.move(str(last.destination), str(back))
        except OSError as exc:
            raise MoveError(f"Couldn't undo: {exc.strerror or exc}") from exc
        self.history.pop()

        if self.folder is not None and same_folder(back.parent, self.folder):
            # Where it belongs in the order now, which may not be the order it left.
            self._remember_added(back, last.added)
            self._insert(back)
        return Move(last.destination, back, last.index)


def parse_number(text: str, total: int) -> int | None:
    """The place for a number typed by hand, counted from 1 as on screen
    ("7", " 007 ", "7 / 120"), or None when it isn't one from 1 to [total]."""
    text = text.split("/")[0].strip()
    if not text.isdigit() or not text.isascii():
        return None
    number = int(text)
    return number - 1 if 1 <= number <= total else None


# -- settings ---------------------------------------------------------------


def settings_path() -> Path:
    override = os.environ.get("VORTEXVIEW_SETTINGS")
    if override:
        return Path(override)
    if sys.platform == "win32":
        base = Path(os.environ.get("APPDATA", Path.home() / "AppData" / "Roaming"))
        return base / "VortexView" / "settings.json"
    base = Path(os.environ.get("XDG_CONFIG_HOME", Path.home() / ".config"))
    return base / "vortexview" / "settings.json"


@dataclass
class Settings:
    last_folder: str = ""
    last_image: str = ""
    targets: list[str] = field(default_factory=list)
    geometry: str = ""
    theme: str = "vortex"
    shuffle_seed: int | None = None
    # "name", "added" (newest first), "oldest" (oldest first) or "shuffle" (with shuffle_seed).
    order: str = ORDER_NAME
    muted: bool = False

    @classmethod
    def load(cls, path: Path | None = None) -> "Settings":
        path = path or settings_path()
        try:
            data = json.loads(path.read_text(encoding="utf-8"))
        except (OSError, ValueError):
            return cls()
        if not isinstance(data, dict):
            return cls()
        targets = [str(t) for t in data.get("targets", []) if isinstance(t, str) and t][:MAX_TARGETS]
        seed = data.get("shuffle_seed")
        if not isinstance(seed, int) or isinstance(seed, bool):
            seed = None
        order = data.get("order")
        if order not in ORDERS:
            # Settings from before date-added order: a seed meant shuffled.
            order = ORDER_SHUFFLE if seed is not None else ORDER_NAME
        if order == ORDER_SHUFFLE and seed is None:
            order = ORDER_NAME
        if order != ORDER_SHUFFLE:
            seed = None
        return cls(
            last_folder=str(data.get("last_folder", "")),
            last_image=str(data.get("last_image", "")),
            targets=targets,
            geometry=str(data.get("geometry", "")),
            theme=str(data.get("theme", "vortex")) or "vortex",
            shuffle_seed=seed,
            order=order,
            muted=data.get("muted") is True,
        )

    def save(self, path: Path | None = None) -> None:
        path = path or settings_path()
        try:
            path.parent.mkdir(parents=True, exist_ok=True)
            temporary = path.with_suffix(".tmp")
            temporary.write_text(json.dumps(asdict(self), indent=2), encoding="utf-8")
            os.replace(temporary, path)
        except OSError:
            pass  # settings are a convenience, never a reason to lose work

    def add_target(self, folder: Path) -> int:
        """Adds a target folder (or finds it) and returns its slot, 0-based."""
        text = str(folder)
        for position, existing in enumerate(self.targets):
            if os.path.normcase(existing) == os.path.normcase(text):
                return position
        if len(self.targets) >= MAX_TARGETS:
            raise MoveError(f"You can have up to {MAX_TARGETS} target folders — remove one first")
        self.targets.append(text)
        return len(self.targets) - 1
