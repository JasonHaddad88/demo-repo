package com.vortex.view.core

import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class GalleryTest {
    @get:Rule
    val temp = TemporaryFolder()

    private val storage = FileStorage()

    private fun folder(name: String, vararg files: String): Folder {
        val dir = File(temp.root, name).apply { mkdirs() }
        files.forEach { File(dir, it).writeText("pixels of $it") }
        return storage.folder(dir)
    }

    private fun names(folder: Folder) = File(folder.id).list()!!.sorted()

    @Test
    fun `lists only photos and videos, in natural order, skipping hidden and trashed files`() {
        val camera = folder(
            "Camera",
            "IMG_10.jpg", "IMG_2.JPG", "IMG_1.heic", "notes.txt", ".nomedia", "song.mp3",
            ".trashed-1700000000-IMG_3.jpg", ".pending-1700000000-IMG_4.jpg", "VID_5.mp4",
            ".trashed-1700000000-VID_6.mp4",
        )
        File(File(camera.id), "Sub.jpg").mkdir() // a folder with a photo-like name
        val gallery = Gallery(storage)
        gallery.open(camera)
        assertEquals(listOf("IMG_1.heic", "IMG_2.JPG", "IMG_10.jpg", "VID_5.mp4"), gallery.photos.map { it.name })
        assertEquals("IMG_1.heic", gallery.current?.name)
        assertTrue(gallery.photos.last().isVideo)
        assertFalse(gallery.photos.first().isVideo)
    }

    @Test
    fun `videos by extension or by type`() {
        for (name in listOf("a.mp4", "b.MOV", "c.mkv", "d.webm", "e.3gp", "f.avi", "g.m4v", "h.ts")) {
            assertTrue(Names.isVideo(name), name)
            assertTrue(Names.isMedia(name), name)
        }
        assertFalse(Names.isVideo("a.jpg"))
        assertFalse(Names.isVideo("a.mp3"))
        assertFalse(Names.isVideo(".trashed-1-a.mp4"))
        assertTrue(Names.isVideo("no-extension", "video/mp4"))
        assertFalse(Names.isVideo("no-extension", "image/jpeg"))
        assertFalse(Names.isMedia("notes.txt"))
    }

    @Test
    fun `a video moves and comes back like a photo`() {
        val camera = folder("Camera", "IMG_1.jpg", "VID_2.mp4")
        val keep = folder("Keep")
        val gallery = Gallery(storage)
        gallery.open(camera)
        gallery.go(1)
        gallery.moveCurrent(keep)
        assertEquals(listOf("VID_2.mp4"), names(keep))
        gallery.undo()
        assertEquals("VID_2.mp4", gallery.current?.name)
        assertEquals("pixels of VID_2.mp4", File(File(camera.id), "VID_2.mp4").readText())
    }

    @Test
    fun `opens at the photo it was on last time`() {
        val gallery = Gallery(storage)
        gallery.open(folder("Camera", "a.jpg", "b.jpg", "c.jpg"), startAt = "b.jpg")
        assertEquals("b.jpg", gallery.current?.name)
        gallery.open(folder("Other", "x.jpg"), startAt = "gone.jpg")
        assertEquals("x.jpg", gallery.current?.name)
    }

    @Test
    fun `moving takes the photo out and the next one takes its place`() {
        val camera = folder("Camera", "a.jpg", "b.jpg", "c.jpg")
        val keep = folder("Keepers")
        val gallery = Gallery(storage)
        gallery.open(camera)
        gallery.go(1)

        val move = gallery.moveCurrent(keep)
        assertEquals("b.jpg", move.moved.name)
        assertFalse(move.renamed)
        assertEquals(listOf("b.jpg"), names(keep))
        assertEquals(listOf("a.jpg", "c.jpg"), names(camera))
        assertEquals("c.jpg", gallery.current?.name)

        gallery.moveCurrent(keep) // the last one: we step back to the one before
        assertEquals("a.jpg", gallery.current?.name)
        gallery.moveCurrent(keep)
        assertNull(gallery.current)
        assertEquals(listOf("a.jpg", "b.jpg", "c.jpg"), names(keep))
    }

    @Test
    fun `never overwrites a photo already in the destination`() {
        val camera = folder("Camera", "IMG_1.jpg")
        val keep = folder("Keepers", "IMG_1.jpg", "img_1 (2).jpg")
        val gallery = Gallery(storage)
        gallery.open(camera)
        val move = gallery.moveCurrent(keep)
        assertTrue(move.renamed)
        assertEquals("IMG_1 (3).jpg", move.moved.name)
        assertEquals("pixels of IMG_1.jpg", File(File(keep.id), "IMG_1.jpg").readText())
    }

    @Test
    fun `undo puts it back in its place and shows it again`() {
        val camera = folder("Camera", "a.jpg", "b.jpg", "c.jpg")
        val keep = folder("Keepers")
        val gallery = Gallery(storage)
        gallery.open(camera)
        gallery.go(1)
        gallery.moveCurrent(keep)
        gallery.moveCurrent(keep)
        assertTrue(gallery.canUndo)

        assertEquals("c.jpg", (gallery.undo() as Move).moved.name)
        assertEquals("c.jpg", gallery.current?.name)
        assertEquals("b.jpg", (gallery.undo() as Move).moved.name)
        assertEquals(listOf("a.jpg", "b.jpg", "c.jpg"), gallery.photos.map { it.name })
        assertEquals("b.jpg", gallery.current?.name)
        assertEquals(listOf("a.jpg", "b.jpg", "c.jpg"), names(camera))
        assertFalse(gallery.canUndo)
        assertNull(gallery.undo())
    }

    @Test
    fun `undo works after opening another folder`() {
        val camera = folder("Camera", "a.jpg")
        val keep = folder("Keepers")
        val gallery = Gallery(storage)
        gallery.open(camera)
        gallery.moveCurrent(keep)
        gallery.open(folder("Elsewhere", "z.jpg"))
        gallery.undo()
        assertEquals(listOf("a.jpg"), names(camera))
        assertEquals("z.jpg", gallery.current?.name, "the open folder is left as it was")
    }

    @Test
    fun `undo never overwrites a new photo with the same name`() {
        val camera = folder("Camera", "a.jpg")
        val keep = folder("Keepers")
        val gallery = Gallery(storage)
        gallery.open(camera)
        gallery.moveCurrent(keep)
        File(File(camera.id), "a.jpg").writeText("a new photo")
        assertEquals("a (2).jpg", (gallery.undo() as Move).moved.name)
        assertEquals("a new photo", File(File(camera.id), "a.jpg").readText())
    }

    @Test
    fun `undo explains when the moved photo has gone`() {
        val camera = folder("Camera", "a.jpg")
        val keep = folder("Keepers")
        val gallery = Gallery(storage)
        gallery.open(camera)
        gallery.moveCurrent(keep)
        File(File(keep.id), "a.jpg").delete()
        val error = assertFailsWith<MoveException> { gallery.undo() }
        assertTrue("no longer in Keepers" in error.message!!, error.message)
        assertFalse(gallery.canUndo)
    }

    @Test
    fun `refuses to move into the same folder or a missing one`() {
        val camera = folder("Camera", "a.jpg")
        val gallery = Gallery(storage)
        gallery.open(camera)
        assertFailsWith<MoveException> { gallery.moveCurrent(camera) }
        val missing = Folder(File(temp.root, "Gone").absolutePath, "Gone")
        val error = assertFailsWith<MoveException> { gallery.moveCurrent(missing) }
        assertTrue("isn't there any more" in error.message!!)
        assertEquals(listOf("a.jpg"), names(camera))
    }

    @Test
    fun `reload keeps the current photo`() {
        val camera = folder("Camera", "b.jpg", "c.jpg")
        val gallery = Gallery(storage)
        gallery.open(camera, startAt = "c.jpg")
        File(File(camera.id), "a.jpg").writeText("new")
        gallery.reload()
        assertEquals(listOf("a.jpg", "b.jpg", "c.jpg"), gallery.photos.map { it.name })
        assertEquals("c.jpg", gallery.current?.name)
    }

    @Test
    fun `stepping stops at the ends`() {
        val gallery = Gallery(storage)
        gallery.open(folder("Camera", "a.jpg", "b.jpg"))
        assertFalse(gallery.go(-1))
        assertTrue(gallery.go(5))
        assertEquals("b.jpg", gallery.current?.name)
        assertEquals("a.jpg", gallery.neighbour(-1)?.name)
        assertNull(gallery.neighbour(1))
    }
}

class NamesTest {
    @Test
    fun `natural order`() {
        val sorted = listOf("IMG_10.jpg", "img_9.jpg", "IMG_2.jpg", "IMG_002.jpg", "a.jpg", "IMG_1 (2).jpg", "IMG_1.jpg")
            .sortedWith(Names.naturalOrder)
        assertEquals(listOf("a.jpg", "IMG_1 (2).jpg", "IMG_1.jpg", "IMG_002.jpg", "IMG_2.jpg", "img_9.jpg", "IMG_10.jpg"), sorted)
    }

    @Test
    fun `very long numbers do not overflow`() {
        val sorted = listOf("PXL_20240101_123456789012345678.jpg", "PXL_20240101_99.jpg").sortedWith(Names.naturalOrder)
        assertEquals("PXL_20240101_99.jpg", sorted.first())
    }

    @Test
    fun `photos by extension or by type`() {
        assertTrue(Names.isPhoto("x.JPG"))
        assertTrue(Names.isPhoto("x.heic"))
        assertTrue(Names.isPhoto("download", "image/jpeg"))
        assertFalse(Names.isPhoto("clip.mp4", "video/mp4"))
        assertFalse(Names.isPhoto(".hidden.jpg"))
        assertFalse(Names.isPhoto("notes.txt", "image/png"), "a telling extension wins")
    }

    @Test
    fun `unique names`() {
        assertEquals("a.jpg", Names.unique("a.jpg", setOf("b.jpg")))
        assertEquals("a (2).jpg", Names.unique("a.jpg", setOf("a.jpg")))
        assertEquals("A (3).JPG", Names.unique("A.JPG", setOf("a.jpg", "a (2).jpg")))
        assertEquals("README (2)", Names.unique("README", setOf("readme")))
        assertEquals(".x (2)", Names.unique(".x", setOf(".x")))
    }
}

class ShuffleTest {
    @get:Rule
    val temp = TemporaryFolder()

    private val storage = FileStorage()
    private val names = (1..40).map { "IMG_$it.jpg" }

    private fun camera(): Folder {
        val dir = File(temp.root, "Camera").apply { mkdirs() }
        names.forEach { File(dir, it).writeText(it) }
        return storage.folder(dir)
    }

    private fun Gallery.names() = photos.map { it.name }

    @Test
    fun `shuffling changes the order and starts from the top`() {
        val gallery = Gallery(storage)
        gallery.open(camera())
        gallery.go(5)
        gallery.shuffle(seed = 1)
        assertEquals(names.toSet(), gallery.names().toSet(), "the same photos, no more, no fewer")
        assertTrue(gallery.names() != names, "a shuffle of 40 should not come out in name order")
        assertEquals(0, gallery.index)
        assertEquals(Order.Shuffled(1), gallery.order)
    }

    @Test
    fun `the same seed gives the same order, another seed another`() {
        val a = Gallery(storage).apply { open(camera()); shuffle(seed = 7) }
        val b = Gallery(storage).apply { open(camera()); shuffle(seed = 7) }
        val c = Gallery(storage).apply { open(camera()); shuffle(seed = 8) }
        assertEquals(a.names(), b.names())
        assertTrue(a.names() != c.names())
    }

    @Test
    fun `moving a photo out leaves the rest of the shuffle as it was`() {
        val gallery = Gallery(storage)
        gallery.open(camera())
        gallery.shuffle(seed = 3)
        val before = gallery.names()
        gallery.go(4)
        val moving = gallery.current!!.name
        gallery.moveCurrent(storage.folder(File(temp.root, "Keepers").apply { mkdirs() }))
        assertEquals(before - moving, gallery.names())
        assertEquals(before[5], gallery.current?.name, "the next photo in the shuffle takes its place")

        gallery.undo()
        assertEquals(before, gallery.names(), "undo puts it back in its place in the shuffle")
        assertEquals(moving, gallery.current?.name)
    }

    @Test
    fun `reopening with the same seed carries on where you were`() {
        val folder = camera()
        val first = Gallery(storage).apply { open(folder); shuffle(seed = 11); go(9) }
        val again = Gallery(storage).apply { useOrder(Order.Shuffled(11)); open(folder, startAt = first.current?.name) }
        assertEquals(first.names(), again.names())
        assertEquals(9, again.index)
    }

    @Test
    fun `a photo added later lands somewhere in the shuffle, and the rest keep their order`() {
        val folder = camera()
        val gallery = Gallery(storage)
        gallery.open(folder)
        gallery.shuffle(seed = 5)
        val before = gallery.names()
        File(File(folder.id), "IMG_new.jpg").writeText("new")
        gallery.reload()
        assertEquals(before, gallery.names() - "IMG_new.jpg")
        assertTrue("IMG_new.jpg" in gallery.names())
    }

    @Test
    fun `back to name order stays on the same photo`() {
        val gallery = Gallery(storage)
        gallery.open(camera())
        gallery.shuffle(seed = 2)
        gallery.go(3)
        val looking = gallery.current?.name
        gallery.sortByName()
        assertEquals(names.sortedWith(Names.naturalOrder), gallery.names())
        assertEquals(looking, gallery.current?.name)
        assertEquals(Order.ByName, gallery.order)
    }

    @Test
    fun `a shuffle is a fair one`() {
        // Where IMG_1 lands over many shuffles: every position should come up.
        val gallery = Gallery(storage)
        gallery.open(camera())
        val seen = HashSet<Int>()
        for (seed in 0L until 2000L) {
            gallery.shuffle(seed)
            seen += gallery.names().indexOf("IMG_1.jpg")
        }
        assertEquals(names.size, seen.size, "IMG_1 should be able to land anywhere")
    }
}

class NewestFirstTest {
    @get:Rule
    val temp = TemporaryFolder()

    private val storage = FileStorage()

    private fun Gallery.names() = photos.map { it.name }

    private fun folder(name: String, vararg files: String): Folder {
        val dir = File(temp.root, name).apply { mkdirs() }
        files.forEach { File(dir, it).writeText("pixels of $it") }
        return storage.folder(dir)
    }

    private fun dated(vararg files: Pair<String, Long>): Folder {
        val folder = folder("Dated", *files.map { it.first }.toTypedArray())
        files.forEach { (name, minutes) -> File(File(folder.id), name).setLastModified(1_700_000_000_000L + minutes * 60_000) }
        return folder
    }

    @Test
    fun `newest first, from the top, with ties in name order`() {
        val folder = dated("IMG_1.jpg" to 10, "IMG_2.jpg" to 30, "IMG_3.jpg" to 20, "VID_4.mp4" to 40, "IMG_5.jpg" to 20)
        val gallery = Gallery(storage)
        gallery.open(folder)
        gallery.go(3)
        gallery.sortByNewest()
        assertEquals(listOf("VID_4.mp4", "IMG_2.jpg", "IMG_3.jpg", "IMG_5.jpg", "IMG_1.jpg"), gallery.names())
        assertEquals(0, gallery.index)
        assertEquals(Order.Newest, gallery.order)
        gallery.go(1)
        gallery.sortByName()
        assertEquals("IMG_2.jpg", gallery.current?.name, "name order stays on the photo")
    }

    @Test
    fun `oldest first, from the top, with ties in name order`() {
        val folder = dated("IMG_1.jpg" to 10, "IMG_2.jpg" to 30, "IMG_3.jpg" to 20, "VID_4.mp4" to 40, "IMG_5.jpg" to 20)
        val gallery = Gallery(storage)
        gallery.open(folder)
        gallery.go(3)
        gallery.sortByOldest()
        assertEquals(listOf("IMG_1.jpg", "IMG_3.jpg", "IMG_5.jpg", "IMG_2.jpg", "VID_4.mp4"), gallery.names())
        assertEquals(0, gallery.index)
        assertEquals(Order.Oldest, gallery.order)
    }

    @Test
    fun `undo puts a photo back in its place in oldest first`() {
        val folder = dated("IMG_1.jpg" to 10, "IMG_2.jpg" to 30, "IMG_3.jpg" to 20)
        val keep = folder("Keep")
        val gallery = Gallery(storage).apply { open(folder); sortByOldest() }
        val before = gallery.names()
        val move = gallery.moveCurrent(keep)
        File(move.moved.id).setLastModified(1_800_000_000_000L)
        gallery.undo()
        assertEquals(before, gallery.names())
        assertEquals("IMG_1.jpg", gallery.current?.name)
    }

    @Test
    fun `newest first carries over to the next folder`() {
        val gallery = Gallery(storage)
        gallery.useOrder(Order.Newest)
        gallery.open(dated("old.jpg" to 1, "new.jpg" to 2))
        assertEquals(listOf("new.jpg", "old.jpg"), gallery.names())
    }

    @Test
    fun `undo puts a photo back in its place even if the move gave it a new date`() {
        val folder = dated("IMG_1.jpg" to 10, "IMG_2.jpg" to 30, "IMG_3.jpg" to 20)
        val keep = folder("Keep")
        val gallery = Gallery(storage).apply { open(folder); sortByNewest() }
        val before = gallery.names()
        gallery.go(1)
        val move = gallery.moveCurrent(keep)
        assertEquals("IMG_1.jpg", gallery.current?.name)
        // As a copy onto an SD card would: the file arrives with today's date.
        File(move.moved.id).setLastModified(1_800_000_000_000L)
        gallery.undo()
        assertEquals(before, gallery.names())
        assertEquals("IMG_3.jpg", gallery.current?.name)
    }

    @Test
    fun `a converted photo keeps its place in newest first`() {
        val folder = dated("IMG_1.jpg" to 10, "IMG_2.jpg" to 30, "IMG_3.jpg" to 20)
        val gallery = Gallery(storage).apply { open(folder); sortByNewest(); go(1) }
        gallery.convertCurrent("png", { _, out -> out.write(byteArrayOf(1, 2, 3)) }, temp.newFolder("stash"))
        assertEquals(listOf("IMG_2.jpg", "IMG_3.png", "IMG_1.jpg"), gallery.names())
        assertEquals("IMG_3.png", gallery.current?.name)
        gallery.undo()
        assertEquals(listOf("IMG_2.jpg", "IMG_3.jpg", "IMG_1.jpg"), gallery.names())
    }
}

class NumberTest {
    @Test
    fun `a number typed by hand`() {
        assertEquals(6, parseNumber("7", 120))
        assertEquals(6, parseNumber(" 007 ", 120))
        assertEquals(6, parseNumber("7 / 120", 120))
        assertEquals(0, parseNumber("1", 1))
        assertEquals(119, parseNumber("120", 120))
        for (wrong in listOf("", "0", "121", "-3", "3.5", "seven", "٣", "99999999999")) {
            assertNull(parseNumber(wrong, 120), wrong)
        }
    }
}
