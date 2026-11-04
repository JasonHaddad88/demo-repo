package com.vortex.view.core

import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue

class ConversionTest {
    @get:Rule
    val temp = TemporaryFolder()

    private val storage = FileStorage()
    private lateinit var camera: Folder
    private lateinit var stash: File
    private val gallery = Gallery(storage)

    // A stand-in encoder: real pixels are the app's business; this proves the plumbing.
    private val toPng: (Photo, java.io.OutputStream) -> Unit = { photo, out ->
        out.write("PNG of ".toByteArray())
        storage.open(photo).use { it.copyTo(out) }
    }

    private fun setUp(vararg names: String) {
        val dir = File(temp.root, "Camera").apply { mkdirs() }
        names.forEach { File(dir, it).writeText("pixels of $it") }
        camera = storage.folder(dir)
        stash = File(temp.root, "stash")
        gallery.open(camera)
    }

    private fun files() = File(camera.id).list()!!.sorted()

    @Test
    fun `converting replaces the original and shows the new file`() {
        setUp("IMG_1.jfif", "IMG_2.jpg")
        val change = gallery.convertCurrent("png", toPng, stash)
        assertEquals(listOf("IMG_1.png", "IMG_2.jpg"), files())
        assertEquals("PNG of pixels of IMG_1.jfif", File(File(camera.id), "IMG_1.png").readText())
        assertEquals("IMG_1.png", gallery.current?.name)
        assertEquals(2, gallery.photos.size)
        assertTrue(change.stash!!.isFile, "the original is kept for undo")
    }

    @Test
    fun `the same format under another name is only a rename`() {
        setUp("IMG_1.jfif")
        val change = gallery.convertCurrent("jpg", null, stash)
        assertNull(change.stash)
        assertEquals(listOf("IMG_1.jpg"), files())
        assertEquals("pixels of IMG_1.jfif", File(File(camera.id), "IMG_1.jpg").readText(), "not re-encoded")
    }

    @Test
    fun `undo brings back the exact original`() {
        setUp("IMG_1.jfif", "IMG_2.jpg")
        val before = File(File(camera.id), "IMG_1.jfif").readBytes()
        gallery.convertCurrent("webp", toPng, stash)
        assertIs<Conversion>(gallery.undo())
        assertEquals(listOf("IMG_1.jfif", "IMG_2.jpg"), files())
        assertContentEquals(before, File(File(camera.id), "IMG_1.jfif").readBytes())
        assertEquals("IMG_1.jfif", gallery.current?.name)
        assertEquals(0, stash.list()!!.size, "the kept copy is cleaned up")
        assertFalse(gallery.canUndo)
    }

    @Test
    fun `undo of a rename renames it back`() {
        setUp("IMG_1.jfif")
        gallery.convertCurrent("jpg", null, stash)
        gallery.undo()
        assertEquals(listOf("IMG_1.jfif"), files())
    }

    @Test
    fun `never overwrites another photo`() {
        setUp("IMG_1.jfif", "IMG_1.png")
        gallery.goTo(gallery.photos.indexOfFirst { it.name == "IMG_1.jfif" })
        val change = gallery.convertCurrent("png", toPng, stash)
        assertEquals("IMG_1 (2).png", change.result.name)
        assertEquals("pixels of IMG_1.png", File(File(camera.id), "IMG_1.png").readText())
    }

    @Test
    fun `a failed conversion changes nothing`() {
        setUp("IMG_1.jfif")
        val broken: (Photo, java.io.OutputStream) -> Unit = { _, out ->
            out.write("half".toByteArray())
            throw java.io.IOException("disk full")
        }
        val error = assertFailsWith<MoveException> { gallery.convertCurrent("png", broken, stash) }
        assertTrue("disk full" in error.message!!)
        assertEquals(listOf("IMG_1.jfif"), files(), "no half file, the original untouched")
        assertFalse(gallery.canUndo)
    }

    @Test
    fun `converting to its own format is refused`() {
        setUp("IMG_1.png")
        assertFailsWith<MoveException> { gallery.convertCurrent("png", toPng, stash) }
    }

    @Test
    fun `moves and conversions undo in the order they were made`() {
        setUp("IMG_1.jfif", "IMG_2.jpg")
        val keep = storage.folder(File(temp.root, "Keepers").apply { mkdirs() })
        gallery.convertCurrent("png", toPng, stash)
        gallery.moveCurrent(keep)
        assertIs<Move>(gallery.undo())
        assertTrue(File(File(camera.id), "IMG_1.png").exists())
        assertIs<Conversion>(gallery.undo())
        assertEquals(listOf("IMG_1.jfif", "IMG_2.jpg"), files())
    }

    @Test
    fun `formats and names`() {
        assertTrue(Formats.sameFormat("JFIF", "jpg"))
        assertFalse(Formats.sameFormat("png", "jpg"))
        assertEquals("JPEG", Formats.labelOf("jfif"))
        assertEquals("IMG_1.png", Names.withExtension("IMG_1.jfif", "png"))
        assertEquals("README.png", Names.withExtension("README", "png"))
    }
}
