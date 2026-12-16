package com.vortex.view.core

/** Something the gallery did to a file, remembered so it can be undone. */
sealed interface Change {
    val index: Int
}

/** One move, remembered so it can be undone. */
data class Move(
    val photo: Photo,
    val from: Folder,
    val to: Folder,
    val moved: Photo,
    override val index: Int,
) : Change {
    val renamed: Boolean get() = photo.name != moved.name
}

/**
 * One photo replaced by the same photo in another format. [stash] is a private
 * copy of the original, kept for undo; null when a rename was all it took
 * (JFIF to JPG: the same pixels, nothing re-encoded).
 */
data class Conversion(
    val original: Photo,
    val result: Photo,
    val folder: Folder,
    val stash: java.io.File?,
    override val index: Int,
) : Change

/**
 * The folder you are going through and the photo you are on. Not thread-safe:
 * the app calls it from one background thread at a time.
 */
class Gallery(private val storage: Storage) {
    var folder: Folder? = null
        private set
    private val list = ArrayList<Photo>()
    val photos: List<Photo> get() = list
    var index: Int = 0
        private set
    private val history = ArrayList<Change>()
    val canUndo: Boolean get() = history.isNotEmpty()

    val current: Photo? get() = list.getOrNull(index)

    /** The viewing order; it carries over to the next folder opened. */
    var order: Order = Order.ByName
        private set

    /** Shows the photos in a new random order, from the start of it. */
    fun shuffle(seed: Long = kotlin.random.Random.nextLong()) {
        order = Order.Shuffled(seed)
        list.sortWith(order.comparator)
        index = 0
    }

    /** Newest first, from the newest. Files are never renamed: only the viewing order changes. */
    fun sortByNewest() {
        order = Order.Newest
        list.sortWith(order.comparator)
        index = 0
    }

    /** Oldest first, from the oldest. */
    fun sortByOldest() {
        order = Order.Oldest
        list.sortWith(order.comparator)
        index = 0
    }

    /** Back to name order, staying on the photo you're looking at. */
    fun sortByName() {
        val currentName = current?.name
        order = Order.ByName
        list.sortWith(order.comparator)
        index = list.indexOfFirst { it.name == currentName }.coerceAtLeast(0)
    }

    /** For carrying on where you left off: the order, before [open] is called. */
    fun useOrder(order: Order) {
        this.order = order
    }

    /** Opens [folder], starting at the photo called [startAt] if it is there. */
    fun open(folder: Folder, startAt: String? = null) {
        if (!storage.exists(folder)) throw MoveException("The folder ${folder.name} isn't there any more — open it again")
        val photos = scan(folder)
        this.folder = folder
        list.clear()
        list.addAll(photos)
        index = startAt?.let { name -> list.indexOfFirst { it.name == name } }?.takeIf { it >= 0 } ?: 0
    }

    /** Reads the folder again, staying on the same photo when it is still there. */
    fun reload() {
        val folder = folder ?: return
        val currentName = current?.name
        val photos = scan(folder)
        list.clear()
        list.addAll(photos)
        val same = list.indexOfFirst { it.name == currentName }
        index = if (same >= 0) same else index.coerceAtMost((list.size - 1).coerceAtLeast(0))
    }

    fun neighbour(offset: Int): Photo? = list.getOrNull(index + offset)

    /** Steps forward or back; false at either end. */
    fun go(delta: Int): Boolean {
        if (list.isEmpty()) return false
        val target = (index + delta).coerceIn(0, list.size - 1)
        val changed = target != index
        index = target
        return changed
    }

    fun goTo(position: Int) {
        if (list.isNotEmpty()) index = position.coerceIn(0, list.size - 1)
    }

    /** Moves the photo on screen into [target]; the next photo takes its place. */
    fun moveCurrent(target: Folder): Move {
        val photo = current ?: throw MoveException("There's no photo to move")
        val from = folder ?: throw MoveException("There's no photo to move")
        if (storage.sameFolder(from, target)) throw MoveException("${photo.name} is already in ${target.name}")
        if (!storage.exists(target)) {
            throw MoveException("The folder ${target.name} isn't there any more — choose it again")
        }
        val name = Names.unique(photo.name, storage.names(target))
        val moved = storage.move(photo, from, target, name)
        val record = Move(photo, from, target, moved, index)
        history += record
        list.removeAt(index)
        if (index >= list.size) index = (list.size - 1).coerceAtLeast(0)
        return record
    }

    /**
     * Replaces the photo on screen with the same photo as [extension]. [encode]
     * writes a photo's picture in the new format, or is null when the formats
     * are the same and renaming is enough. The new file must be complete
     * before the original goes, and the original is kept in [stashDir] so the
     * change can be undone.
     */
    fun convertCurrent(
        extension: String,
        encode: ((Photo, java.io.OutputStream) -> Unit)?,
        stashDir: java.io.File,
    ): Conversion {
        val photo = current ?: throw MoveException("There's no photo to convert")
        val folder = folder ?: throw MoveException("There's no photo to convert")
        if (Names.extension(photo.name) == extension.lowercase()) {
            throw MoveException("${photo.name} is already a .$extension file")
        }
        val name = Names.unique(Names.withExtension(photo.name, extension), storage.names(folder))
        val record = if (encode == null) {
            Conversion(photo, storage.rename(photo, name), folder, null, index)
        } else {
            val made = try {
                storage.create(folder, name) { out -> encode(photo, out) }
            } catch (e: MoveException) {
                throw e
            } catch (e: Exception) {
                throw MoveException("Couldn't convert ${photo.name}: ${e.message ?: e.javaClass.simpleName}", e)
            } catch (e: OutOfMemoryError) {
                throw MoveException("${photo.name} is too big to convert on this device", e)
            }
            // Only now that the new file is whole does the original go, into the stash.
            stashDir.mkdirs()
            val stash = java.io.File(stashDir, "${System.nanoTime()}-${photo.name}")
            try {
                storage.open(photo).use { input -> stash.outputStream().use { input.copyTo(it) } }
                storage.delete(photo)
            } catch (e: Exception) {
                runCatching { storage.delete(made) }
                stash.delete()
                if (e is MoveException) throw e
                throw MoveException("Couldn't replace ${photo.name}: ${e.message ?: e.javaClass.simpleName}", e)
            }
            Conversion(photo, made, folder, stash, index)
        }
        history += record
        list.removeAt(index)
        insert(record.result.copy(modified = photo.modified))
        return record
    }

    /** Adds [photo] where it belongs in the order now, and shows it. */
    private fun insert(photo: Photo) {
        val position = list.indexOfFirst { order.comparator.compare(it, photo) > 0 }.let { if (it < 0) list.size else it }
        list.add(position, photo)
        index = position
    }

    private fun undoConversion(last: Conversion): Conversion {
        if (!storage.exists(last.result)) {
            history.removeAt(history.size - 1)
            throw MoveException("Can't undo: ${last.result.name} is no longer in ${last.folder.name}")
        }
        val stash = last.stash
        if (stash != null && !stash.isFile) {
            history.removeAt(history.size - 1)
            throw MoveException("Can't undo: the saved copy of ${last.original.name} is gone")
        }
        val name = Names.unique(last.original.name, storage.names(last.folder) - last.result.name.lowercase())
        val back = if (stash == null) {
            storage.rename(last.result, name)
        } else {
            val restored = storage.create(last.folder, name) { out -> stash.inputStream().use { it.copyTo(out) } }
            storage.delete(last.result)
            stash.delete()
            restored
        }
        history.removeAt(history.size - 1)
        list.removeAll { it.id == last.result.id }
        val open = folder
        if (open != null && storage.sameFolder(open, last.folder)) insert(back.copy(modified = last.original.modified))
        return Conversion(last.result, back, last.folder, null, last.index)
    }

    /**
     * Undoes the last move or conversion and shows the photo again — even
     * after another folder was opened. Returns the change that undid it.
     */
    fun undo(): Change? {
        val last = history.lastOrNull() ?: return null
        if (last is Conversion) return undoConversion(last)
        last as Move
        if (!storage.exists(last.moved)) {
            history.removeAt(history.size - 1)
            throw MoveException("Can't undo: ${last.moved.name} is no longer in ${last.to.name}")
        }
        if (!storage.exists(last.from)) throw MoveException("Can't undo: the folder ${last.from.name} is gone")
        val name = Names.unique(last.photo.name, storage.names(last.from))
        val back = storage.move(last.moved, last.to, last.from, name)
        history.removeAt(history.size - 1)

        val open = folder
        // Where it belongs in the order now, which may not be the order it left. It keeps
        // the date it had, so newest-first puts it back in its place even when the move
        // back (a copy, between storages) gave the file a new one.
        if (open != null && storage.sameFolder(open, last.from)) insert(back.copy(modified = last.photo.modified))
        return Move(last.moved, last.to, last.from, back, last.index)
    }

    private fun scan(folder: Folder): List<Photo> = storage.list(folder).sortedWith(order.comparator)
}

/**
 * The place for a number typed by hand, counted from 1 as on screen ("7",
 * " 007 ", "7 / 120"), or null when it isn't one from 1 to [total].
 */
fun parseNumber(text: String, total: Int): Int? {
    val digits = text.substringBefore('/').trim()
    if (digits.isEmpty() || !digits.all { it in '0'..'9' }) return null
    val number = digits.toIntOrNull() ?: return null
    return if (number in 1..total) number - 1 else null
}
