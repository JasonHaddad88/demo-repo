# VortexView

A photo and video viewer for sorting. Open a folder of photos and videos,
point at the folder you want them moved into, and press **M** (or click the
button): the photo or video you're looking at moves there and the next one
takes its place. **Ctrl+Z** puts it back.

Set up to nine destination folders and sort into all of them with the number
keys — `1` Keepers, `2` Rejects, `3` Print… — without touching the mouse.

## Get it

**No Python needed:** download `VortexView.exe` from
https://github.com/JasonHaddad88/demo-repo/releases/tag/vortexview-latest
and run it. It isn't digitally signed, so Windows may say *"Windows protected
your PC"* the first time: click **More info → Run anyway**.

**With Python** (3.9 or newer), from the repository folder:

```
py -m pip install pillow av sounddevice
py -m vortexview
```

or double-click `vortexview\VortexView.pyw`. `av` plays videos and
`sounddevice` gives them sound; without them videos are still listed and can
be moved. Add `py -m pip install pillow-heif` to open iPhone HEIC photos. (The
.exe already includes all of these.)

You can also pass a folder, a photo or a video: `py -m vortexview "D:\Camera\2024"`, or
set VortexView as the *Open with* program for your photos.

## Using it

1. **Open folder…** (Ctrl+O) — the folder of photos to go through.
2. **Choose the folder to move photos into…** — your first destination.
   Add more with **+ Another folder…** (Ctrl+T).
3. Look at each photo and press **M** or **1** to move it to the first folder,
   **2**–**9** for the others, or **→** to leave it and go to the next one.

| Key | Does |
| --- | --- |
| `M` or `1` | Move the photo to the first folder |
| `2` … `9` | Move it to folder 2 … 9 |
| `Ctrl+Z` | Undo the last move (as many times as you like) |
| `→` `←` / mouse wheel / `Space` `Backspace` | Next / previous photo (on a video, `Space` plays and pauses) |
| `Page Up` `Page Down` | Jump 10 photos |
| `Home` `End` | First / last photo |
| `G` / click the number | Go to a number: type it, then `Enter` |
| `Ctrl` + mouse wheel / `+` `−` | Zoom in and out (at the mouse pointer with the wheel) |
| Double-click | Switch between fit-to-window and 100% at the point you clicked |
| `Ctrl+1` / `Ctrl+0` | 100% (actual pixels) / fit to the window |
| Drag | Move around a zoomed-in photo |
| `C` / **Convert** | Replace the photo with the same photo in another format (Ctrl+Z puts it back) |
| `D` / **Newest** | Newest first, by date added |
| `O` / **Oldest** | Oldest first, by date added |
| `S` / **Shuffle** | Show the photos in a random order (again for a new one) |
| `N` / **Name** | Back to name order, staying on the same photo |
| `Space` or `K`, or click the video | Play / pause a video |
| `J` / `L`, or click the seek bar | Back / on 10 seconds in a video (or go where you clicked) |
| `F11` or `⛶` | Full screen (`Esc` to leave) |
| `F5` | Re-read the folder |
| `Ctrl+O` / `Ctrl+T` | Open a folder / add a destination folder |

Right-click a destination button to change it, open it in Explorer, or remove
it from the list (removing never touches the folder itself).

**Zooming** goes up to 800%; the `− 100% +` buttons at the top do the same, and
clicking the percentage goes back to *Fit*. Each new photo starts fitted to the
window. `Ctrl+1` is 100% zoom, not a move: only the plain number keys move
photos. A touchpad pinch zooms too.

## Looks

VortexView wears the Vortex family's design, the same as
[VortexTawla](https://github.com/JasonHaddad88/vortex-tawla): a near-black
ground with soft haloes, glass bars, the gradient Vortex mark and wordmark, and
outlined, wide-spaced capital buttons that light up in the accent colour.

Pick a theme with the button at the top right (it shows the theme's name); it has Tawla's seven themes, colour for colour:

| Theme | Looks like |
| --- | --- |
| **Vortex** | The original: black, purple and cyan |
| **Nova** | Brushed silver under glass; the one light theme |
| **Atrium** | Smoked glass lit from behind, electric cyan |
| **GTX** | Carbon-fibre weave, gloss and racing red |
| **Mono** | No colour at all: black, white and grey |
| **Bamboo** | Leaf green and pale culm, ghost leaves behind |
| **Qahwa** | The coffeehouse table: walnut and brass |

## Convert

Turn the photo you're on into another format with **Convert** (or `C`): JPEG, PNG or WebP, BMP, TIFF or GIF.
**The photo is replaced, not copied**: `IMG_1.jfif` becomes `IMG_1.png`, and
the JFIF is gone from the folder.

- **Undo brings the original back**, byte for byte: before it goes, VortexView
  keeps a private copy of it until you close the app.
- **Nothing is lost on the way:** the new file is written and checked before the
  original is removed, so a failed conversion changes nothing. If a file of the
  new name already exists (say a separate `IMG_1.png`), the result is
  `IMG_1 (2).png`; another photo is never overwritten.
- **JFIF to JPG is only a rename.** They are the same format under two names, so
  the pixels aren't touched and no quality is lost. (The same goes for TIFF and
  TIF.)
- The photo is turned the right way up first, and the camera details (date,
  camera, location) come along. JPEG has no transparency, so see-through areas
  become white.

## Videos

Videos sit in the folder alongside the photos and are sorted the same way:
**M**, `1`–`9` and **Ctrl+Z** move them and put them back. A video starts
playing, with its sound, as soon as you're on it, and stops when you move on.

- **Controls** under the video: play/pause, the time, a seek bar (click or drag
  it), and the sound (**SOUND ON** / **MUTED**; click to switch, and it's
  remembered). Click the video itself to pause it.
- The **first frame shows at once**, and the next and previous videos are
  prepared while you watch, as photos are.
- **Phone videos are the right way up**, and fill the window (scaled up if
  needed).
- A playing video is **let go of before it's moved**, so Windows never says
  it's in use. **Convert** is for photos only.
- A video that can't be played (damaged, or an unusual codec) says why and can
  still be moved.

Formats: MP4, MOV, M4V, MKV, WebM, AVI, WMV, MPEG, 3GP, MTS/M2TS/TS and FLV,
with whatever codecs FFmpeg reads (H.264, HEVC, VP9, AV1 and many more).

## Order

The order button at the top shows the order you're in. Click it for the
choices, or use the keys:

- **Name** (`N`): Explorer's order (`IMG_2` before `IMG_10`), staying on the
  photo you're on.
- **Newest** (`D`) or **Oldest** (`O`): by **date added**, newest first or
  oldest first, from the top. That's the date Windows shows as *Date
  created*: when the file was copied, downloaded or saved into the folder.
  Files that arrived together stay in name order. The order holds still while
  you sort: a moved file that Ctrl+Z puts back returns to its place, not to
  the end. Press `F5` to read the folder again and take in files that arrived
  since (at the top in Newest, at the end in Oldest).
- **Shuffle** (`S`), below.

Like a shuffle, Newest and Oldest carry over to the next folder you open and
are still in force when VortexView reopens.

## Shuffle

**Shuffle** (or `S`, or *Shuffle* on the order button) goes through the folder
in a random order, from a random photo; press `S` again for a new order, and
`N` (or *Name order*) to go back.
Only the viewing order changes: files are never renamed. The order holds still
while you sort (moving a photo never reshuffles the rest, and Ctrl+Z puts it
back in its place), and VortexView reopens in the same order on the same photo.

## What it's careful about

- **Never overwrites.** If the destination already has `IMG_0042.jpg`, the
  moved photo becomes `IMG_0042 (2).jpg`, and the status bar says so.
- **Undo really undoes.** Ctrl+Z moves the file back to where it was and shows
  it again — even after you've opened a different folder. If something new has
  taken its old name, it comes back as `name (2)` rather than replacing it.
- **Phone photos are the right way up** (EXIF orientation), and the size shown
  is the size you see.
- **Big photos are quick:** JPEGs are decoded straight at screen size, and the
  next and previous photos are prepared in the background while you look.
- **Small photos aren't blown up** past their real size (unless you zoom in).
- **Zooming in shows the real pixels.** Past screen size, the full-resolution
  photo is loaded in the background (up to 12000 pixels a side), and only the
  part on screen is drawn, so even huge photos pan smoothly. Beyond 300% the
  pixels are shown sharp rather than smoothed.
- **Locked files are explained**, not silently skipped: a photo open in another
  program stays put and the status bar tells you why.
- **It remembers** your destination folders, window size, and the folder and
  photo you were on — next time it opens right where you stopped.
- Moves across drives work (copied, then removed from the original drive).
- Only the photos and videos directly in the folder are listed; other files
  and subfolders are left alone.

Photo formats: JPEG, PNG, GIF (first frame), BMP, WebP, TIFF, ICO — plus HEIC,
HEIF and AVIF with `pillow-heif`.

Settings live in `%APPDATA%\VortexView\settings.json`.

## Development

```
python -m unittest tests.test_vortexview_library tests.test_vortexview_viewport tests.test_vortexview_convert tests.test_vortexview_video tests.test_vortexview_app
```

`test_vortexview_library` covers scanning, natural order, moving, name
collisions, undo and settings without any GUI. `test_vortexview_viewport`
checks the zoom and pan arithmetic (the point under the mouse stays put,
panning stops at the edges). `test_vortexview_video` makes real clips with
PyAV and plays them without a screen: in time, paused, seeked, turned the right
way up, with the sound kept in step with the picture. `test_vortexview_app` opens the
real window, presses real keys and checks files really moved; on Linux run it
under `xvfb-run`. The GitHub workflow `.github/workflows/vortexview.yml` runs
both on Windows and builds `VortexView.exe` with PyInstaller on every push.
