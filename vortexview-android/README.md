# VortexView for Android

A photo and video viewer for sorting, on your phone: the Android version of
[VortexView for Windows](../vortexview/README.md). Open a folder of photos and
videos, choose the folders you want them moved into, and **tap one**. The photo
or video you're looking at moves there and the next one slides into its place.
**Undo** puts it back.

Set up to nine destination folders (*Keepers*, *Rejects*, *Print*…) and sort a
whole camera roll with one thumb.

## Install

1. On your phone, open
   **https://github.com/JasonHaddad88/demo-repo/releases/tag/vortexview-android-latest**
2. Download **VortexView.apk** and open it.
3. Android asks to allow installs from your browser or file manager. Allow it
   for this one install.

Every push rebuilds the APK, and newer builds install over older ones and keep
your folders. Android 8.0 or newer. It installs alongside VortexPlorer; they
are separate apps.

## Using it

1. **Open a folder of photos.** Android's folder picker opens: find the folder
   and tap **Use this folder**, then **Allow**. Camera photos are usually in
   *DCIM › Camera*. SD cards and USB drives are in the picker's menu (☰).
2. **Choose a folder to move photos into** with the button at the bottom. It
   becomes a big button under *Move photo to*. Add more with **+ Add folder**.
3. Look at each photo and **tap a folder's button** to move the photo into it,
   or **swipe** to leave it and go to the next one.

| Gesture | Does |
| --- | --- |
| Tap a folder button | Move the photo there; the next one takes its place |
| **Undo** (top) or *Undo* on the message | Put the last moved photo back, as many times as you like |
| Swipe left / right | Next / previous photo |
| Tap the number (`007 / 120`), or ⋮ → *Go to number…* | Type a number and go straight to it |
| Pinch, or double-tap | Zoom in where your fingers are; double-tap again to fit |
| Drag (when zoomed) | Look around the photo |
| Back (when zoomed) | Back to the whole photo |
| ⋮ → *Newest first* / *Oldest first (date added)* | The newest, or the oldest, photos and videos first |
| **Shuffle** (⤮, top) | Show the photos in a random order; tap again for a new one |
| ▶ / ❚❚ under a video | Play or pause it; drag the bar to go anywhere in it |
| 🔊 under a video | Sound on or off (remembered) |
| **Convert** (⇄, top) | Replace the photo with the same photo as JPEG, PNG or WebP; Undo puts it back |
| Tap the photo | Hide or show the controls (full screen) |
| 🎨 (top, on the first screen) or ⋮ → *Theme* | Choose one of the seven Vortex themes |
| Press and hold a folder button | Change that folder, or remove it from the list |
| ⋮ menu | Open another folder, read the folder again, go to a number, newest or oldest first, or back to name order |

## Looks

VortexView wears the Vortex family's design, the same as
[VortexTawla](https://github.com/JasonHaddad88/vortex-tawla): a near-black
ground with soft haloes, glass bars, the gradient Vortex mark and wordmark, and
outlined, wide-spaced capital buttons that light up in the accent colour.

Choose one with 🎨 on the first screen, or ⋮ → *Theme* later; it has Tawla's seven themes, colour for colour:

| Theme | Looks like |
| --- | --- |
| **Vortex** | The original: black, purple and cyan |
| **Nova** | Brushed silver under glass; the one light theme |
| **Atrium** | Smoked glass lit from behind, electric cyan |
| **GTX** | Carbon-fibre weave, gloss and racing red |
| **Mono** | No colour at all: black, white and grey |
| **Bamboo** | Leaf green and pale culm, ghost leaves behind |
| **Qahwa** | The coffeehouse table: walnut and brass |

The bar along the top shows how far through the folder you are, as a line in
the theme's gradient, and each folder button counts the photos you've sent to
it this session.

## Convert

Turn the photo you're on into another format with **⇄** at the top (or ⋮ → *Convert*): JPEG, PNG or WebP.
**The photo is replaced, not copied**: `IMG_1.jfif` becomes `IMG_1.png`, and
the JFIF is gone from the folder.

- **Undo brings the original back**, byte for byte: before it goes, VortexView
  keeps a private copy of it until you close the app.
- **Nothing is lost on the way:** the new file is written and checked before the
  original is removed, so a failed conversion changes nothing. If a file of the
  new name already exists (say a separate `IMG_1.png`), the result is
  `IMG_1 (2).png`; another photo is never overwritten.
- **JFIF to JPG is only a rename.** They are the same format under two names, so
  the pixels aren't touched and no quality is lost.
- The photo is turned the right way up first, and the camera details (date,
  camera, location) come along. JPEG has no transparency, so see-through areas
  become white.

## Videos

Videos sit in the folder alongside the photos and are sorted the same way: tap
a folder button to move one, **Undo** to put it back, swipe to go past it.

- A video **starts playing, with its sound, as soon as you're on it**, and stops
  when you swipe on. Its first frame shows straight away, and the ones either
  side are ready before you get there.
- Under it: **play/pause**, the time, a **bar to drag** to any moment, and the
  **sound** on or off (remembered). They hide with the other controls when you
  tap the screen.
- Phone videos are the right way up and fill the screen. Videos don't zoom.
- The sound pauses for a call, and a video never plays on once you leave the app.
- **Convert** is for photos only.
- A video the phone can't play says why, and can still be moved.

Formats: whatever your phone plays. Every Android phone plays MP4, 3GP, WebM and
MKV with H.264, VP8 or VP9; most newer ones also HEVC (iPhone and many Android
cameras) and AV1. Also listed: MOV, M4V, AVI, TS/MTS/M2TS, MPEG, WMV, FLV.

## Newest or oldest first

⋮ → **Newest first (date added)** puts the newest photos and videos at the top,
and starts you there; ⋮ → **Oldest first (date added)** does the opposite. The
badge at the top says *newest* or *oldest* while one is on; ⋮ → **Back to name
order** (or *Name order* on the message) goes back.

"Newest" is each file's date as the phone keeps it: when the photo or video was
taken, downloaded, or copied into the folder. (Android's folder picker, which
lets VortexView work without any permissions, gives no separate "date added".)
Files with the same date stay in name order.

- The order holds still while you sort: a moved file that **Undo** puts back
  returns to its place, even when the move back gave it a new date (as copying
  between internal storage and an SD card does).
- It's still on when you open another folder, and when you open the app again.
- ⋮ → *Read the folder again* takes in anything that arrived since: at the top
  in newest first, at the end in oldest first.

## Shuffle

Tap **⤮** at the top to go through the folder in a random order, starting from
a random photo. The button lights up while you're shuffled, and the counter
says *(shuffled)*. Tap it again to deal a new order; to go back, choose
**Back to name order** from the ⋮ menu, or **Name order** on the message.

Only the viewing order changes: files are never renamed. Sorting works just the
same while shuffled, and the order holds still while you sort:

- moving a photo out never reshuffles the rest, and Undo puts it back in its
  place in the shuffle;
- a photo that arrives in the folder later lands somewhere random;
- close the app and open it again and you're in the same order, on the same
  photo. A shuffle carries over to the next folder you open, with a new order.

## What it's careful about

- **Never overwrites.** If the destination already has `IMG_0042.jpg`, the
  moved photo becomes `IMG_0042 (2).jpg`, and the message says so.
- **Undo really undoes.** It moves the file back and shows it again, even after
  you've opened another folder. If something new has taken its old name, it
  comes back as `name (2)` rather than replacing it.
- **A real move when possible.** Within the same storage the photo is moved
  instantly and keeps its date. Between internal storage and an SD card, Android
  can't move, so the photo is copied, the copy's size is checked, and only then
  is the original removed. If anything goes wrong the original stays where it was.
- **Zooming shows the real pixels.** Photos open at screen size for speed. Zoom
  in past that and the part on screen is read at full resolution, so even a
  huge photo zooms in sharp without running out of memory. Past 300%
  the pixels are shown as crisp squares, so you can check focus.
- **Phone photos are the right way up** (EXIF orientation), and the size shown
  is the size you see.
- **Quick:** the photos either side are prepared while you look, so a swipe is
  instant.
- **No permissions.** VortexView sees only the folders you choose in Android's
  own folder picker, and nothing else on your phone.
- **It remembers** your folders and the photo you were on: next time it opens
  right where you stopped.
- Only photos and videos directly in the folder are listed. Other files,
  subfolders and Android's hidden `.trashed-…` files are left alone.

Photo formats: JPEG, PNG, WebP, GIF (first frame), BMP, and HEIC/HEIF (Android 9
and newer) and AVIF (Android 12 and newer). A photo the phone can't show can
still be moved.

## Development

```
cd vortexview-android
./gradlew :core:test            # anywhere with Java 17
./gradlew :app:assembleDebug    # needs the Android SDK
```

`:core` is plain Kotlin: the folder and position, moving, never-overwrite
names, undo, the orders (name, newest first, shuffled), the zoom and pan
arithmetic, and mapping a zoomed region onto sideways-stored camera pixels. Its tests run on any JVM, with real files.
`:app` is the Android app (Jetpack Compose); it moves files through the Storage
Access Framework (`app/.../data/SafStorage.kt`) and plays videos with Media3
ExoPlayer (`app/.../media/VideoPlayback.kt`). The on-device test plays a real
clip (`app/src/androidTest/assets/clip.mp4`) on the emulator. The GitHub workflow
`.github/workflows/vortexview-android.yml` runs the tests, builds the APK and
publishes it on every push.

The signing key `app/vortexview.jks` is committed on purpose, so every build
installs as an update of the last. It isn't a secret: anyone can sign an APK
with it. Use your own key before handing the app to other people.
