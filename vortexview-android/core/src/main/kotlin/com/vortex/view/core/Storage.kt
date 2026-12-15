package com.vortex.view.core

/**
 * A folder the app may read and write. [id] means something only to the
 * [Storage] that made it: a file path in tests, a document-tree URI on a phone.
 */
data class Folder(val id: String, val name: String)

/**
 * A photo or a video inside a folder: VortexView sorts both the same way.
 * [id] is likewise the storage's own handle. [modified] is the file's date in
 * milliseconds, which on a phone is when it was taken, downloaded or copied
 * there: what "newest first" and "oldest first" go by.
 */
data class Photo(
    val id: String,
    val name: String,
    val size: Long = -1,
    val modified: Long = 0,
) {
    val isVideo: Boolean get() = Names.isVideo(name)
}

/** Something a person can fix; the message is shown to them as is. */
class MoveException(message: String, cause: Throwable? = null) : Exception(message, cause)

/** Where photos live. Everything the gallery does to files goes through here. */
interface Storage {
    /** The photos and videos directly inside [folder], in no particular order. */
    fun list(folder: Folder): List<Photo>

    /** Every name inside [folder], photo or not, lower-cased: for picking a free name. */
    fun names(folder: Folder): Set<String>

    fun exists(folder: Folder): Boolean

    fun exists(photo: Photo): Boolean

    fun sameFolder(a: Folder, b: Folder): Boolean

    /**
     * Moves [photo] out of [from] into [to], naming it [name] there — a name
     * the caller has checked is free. Returns the photo at its new home.
     */
    fun move(photo: Photo, from: Folder, to: Folder, name: String): Photo

    /** The photo's bytes. */
    fun open(photo: Photo): java.io.InputStream

    /**
     * Makes a new file [name] (checked free by the caller) in [folder] from
     * what [write] writes. A file that fails half-way is removed again.
     */
    fun create(folder: Folder, name: String, write: (java.io.OutputStream) -> Unit): Photo

    fun delete(photo: Photo)

    /** Renames [photo] in its folder to [name], a name the caller has checked is free. */
    fun rename(photo: Photo, name: String): Photo
}
