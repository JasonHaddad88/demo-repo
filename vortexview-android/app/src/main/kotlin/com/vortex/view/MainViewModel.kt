package com.vortex.view

import android.app.Application
import android.net.Uri
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.vortex.view.core.Folder
import com.vortex.view.core.Conversion
import com.vortex.view.core.Formats
import com.vortex.view.core.Gallery
import com.vortex.view.core.Move
import com.vortex.view.core.Names
import com.vortex.view.core.MoveException
import com.vortex.view.core.Order
import com.vortex.view.core.Photo
import com.vortex.view.data.Places
import com.vortex.view.data.Prefs
import com.vortex.view.data.SafStorage
import com.vortex.view.media.Converter
import com.vortex.view.media.PhotoLoader
import com.vortex.view.media.VideoPlayback
import com.vortex.view.ui.Themes
import com.vortex.view.ui.VortexPalette
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.launch
import java.util.concurrent.locks.ReentrantLock
import kotlin.concurrent.withLock

const val MAX_TARGETS = 9

/** A snapshot of the gallery for the screen to draw. */
data class UiState(
    val folder: Folder? = null,
    val photos: List<Photo> = emptyList(),
    val index: Int = 0,
    val targets: List<Folder> = emptyList(),
    val canUndo: Boolean = false,
    val busy: Boolean = false,
    val shuffled: Boolean = false,
    /** Newest first, by each file's date. */
    val newest: Boolean = false,
    /** Oldest first, by each file's date. */
    val oldest: Boolean = false,
    /** How many photos have gone into each folder this session, by folder id. */
    val sent: Map<String, Int> = emptyMap(),
) {
    val current: Photo? get() = photos.getOrNull(index)
}

/** The button a message can offer. */
enum class Action(val label: String) {
    UNDO("Undo"),
    NAME_ORDER("Name order"),
}

data class Message(val text: String, val error: Boolean = false, val action: Action? = null)

@OptIn(ExperimentalCoroutinesApi::class)
class MainViewModel @JvmOverloads constructor(
    app: Application,
    private val storage: Places = SafStorage(app),
    private val prefs: Prefs = Prefs(app),
) : AndroidViewModel(app) {
    val loader = PhotoLoader(app)

    /** Plays the video on screen. Main thread only; the screen drives it. */
    val playback = VideoPlayback(app)

    /** Videos play without sound; remembered. */
    var muted by mutableStateOf(prefs.muted)
        private set

    fun toggleMute() {
        muted = !muted
        prefs.muted = muted
        playback.mute(muted)
    }
    private val converter = Converter(app)

    // Originals replaced by a conversion, kept for Undo while the app runs;
    // anything left from an earlier run can no longer be undone, so it goes.
    private val stash = java.io.File(app.cacheDir, "undo").apply { deleteRecursively() }
    private val gallery = Gallery(storage)

    // The gallery is touched by the file-work thread and, for quick steps, the
    // main thread: one at a time.
    private val lock = ReentrantLock()
    private val worker = Dispatchers.IO.limitedParallelism(1)

    var state by mutableStateOf(UiState(targets = prefs.targets))
        private set

    /** The Vortex theme, as chosen in the theme picker; remembered. */
    var palette by mutableStateOf(Themes.byId(prefs.theme))
        private set

    fun setTheme(theme: VortexPalette) {
        palette = theme
        prefs.theme = theme.id
    }

    private val _messages = MutableSharedFlow<Message>(extraBufferCapacity = 8)
    val messages: SharedFlow<Message> = _messages

    init {
        val folder = prefs.folder
        if (folder != null && storage.hasAccess(folder)) {
            background {
                // Carry on in the same order: a shuffle with the same seed comes out the same.
                val seed = prefs.shuffleSeed
                when {
                    prefs.order == ORDER_NEWEST -> gallery.useOrder(Order.Newest)
                    prefs.order == ORDER_OLDEST -> gallery.useOrder(Order.Oldest)
                    seed != null && prefs.order != ORDER_NAME -> gallery.useOrder(Order.Shuffled(seed))
                }
                gallery.open(folder, startAt = prefs.lastPhoto)
            }
        }
    }

    // -- folders ------------------------------------------------------------

    fun openFolder(tree: Uri) = background {
        storage.remember(tree)
        val folder = storage.folder(tree)
        gallery.open(folder)
        prefs.folder = folder
        prefs.lastPhoto = null
        val count = gallery.photos.size
        val found = if (count == 0) "No photos or videos in ${folder.name}" else "${countText(gallery.photos)} in ${folder.name}"
        say(if (count > 0 && state.targets.isEmpty()) "$found. Now choose a folder to move them into, below." else found)
    }

    /** Sets folder [slot] (or adds one, when [slot] is null) to the folder picked. */
    fun setTarget(tree: Uri, slot: Int?) = background {
        storage.remember(tree)
        val folder = storage.folder(tree)
        val open = gallery.folder
        if (open != null && storage.sameFolder(open, folder)) {
            throw MoveException("That's the folder you're going through — choose a different one to move photos into")
        }
        val targets = state.targets.toMutableList()
        val existing = targets.indexOfFirst { storage.sameFolder(it, folder) }
        if (existing >= 0 && existing != slot) {
            say("${folder.name} is already in the list")
            return@background
        }
        if (slot != null && slot < targets.size) {
            val replaced = targets.set(slot, folder)
            if (!storage.sameFolder(replaced, folder)) release(replaced)
        } else {
            if (targets.size >= MAX_TARGETS) throw MoveException("You can have up to $MAX_TARGETS folders — remove one first")
            targets += folder
        }
        prefs.targets = targets
        state = state.copy(targets = targets)
        say("Tap “${folder.name}” below to move the photo you're on into it")
    }

    fun removeTarget(slot: Int) = background {
        val targets = state.targets.toMutableList()
        if (slot !in targets.indices) return@background
        val removed = targets.removeAt(slot)
        release(removed)
        prefs.targets = targets
        state = state.copy(targets = targets)
        say("Removed ${removed.name} from the list (the folder itself is untouched)")
    }

    /** Where the folder picker should open: in the folder you're going through. */
    fun pickerStart(): Uri? = state.folder?.let { runCatching { storage.startingPoint(it) }.getOrNull() }

    private fun release(folder: Folder) {
        val open = gallery.folder
        if (open == null || !storage.sameFolder(open, folder)) storage.forget(Uri.parse(folder.id))
    }

    // -- the point of it all ------------------------------------------------

    fun moveTo(slot: Int) = background {
        val target = state.targets.getOrNull(slot) ?: return@background
        val move = gallery.moveCurrent(target)
        loader.forget(move.photo)
        val note = if (move.renamed) " as ${move.moved.name}" else ""
        val left = gallery.photos.size
        state = state.copy(sent = state.sent + (target.id to (state.sent[target.id] ?: 0) + 1))
        say("Moved ${move.photo.name} → ${target.name}$note · $left left", action = Action.UNDO)
    }

    fun undo() = background {
        when (val change = gallery.undo()) {
            null -> say("Nothing to undo")
            is Move -> {
                val count = (state.sent[change.from.id] ?: 0) - 1
                state = state.copy(sent = if (count > 0) state.sent + (change.from.id to count) else state.sent - change.from.id)
                say("Put ${change.moved.name} back in ${change.to.name}")
            }
            is Conversion -> {
                loader.forget(change.original)
                say("Put ${change.result.name} back as it was (removed ${change.original.name})")
            }
        }
    }

    /**
     * Replaces the photo on screen with the same photo as [extension]. Two
     * names for one format (JFIF and JPG) is only a rename; Undo puts the
     * original back either way.
     */
    fun convert(extension: String) = background {
        val photo = gallery.current ?: return@background
        val encode: ((Photo, java.io.OutputStream) -> Unit)? =
            if (Formats.sameFormat(Names.extension(photo.name), extension)) {
                null
            } else {
                { source, out -> converter.encode(Uri.parse(source.id), extension, out) }
            }
        val change = gallery.convertCurrent(extension, encode, stash)
        loader.forget(change.original)
        val how = if (change.stash == null) "renamed, nothing re-encoded" else "the ${Names.extension(photo.name).uppercase()} is replaced"
        say("${change.original.name} → ${change.result.name} · $how", action = Action.UNDO)
    }

    fun reload() = background { gallery.reload() }

    /** A new random order for the photos, from the top. Files are never renamed. */
    fun shuffle() = background {
        if (gallery.photos.isEmpty()) return@background
        gallery.shuffle()
        prefs.shuffleSeed = (gallery.order as? Order.Shuffled)?.seed
        prefs.order = ORDER_SHUFFLE
        val count = gallery.photos.size
        say("Shuffled $count photo${if (count == 1) "" else "s"}. Tap shuffle again for a new order.", action = Action.NAME_ORDER)
    }

    fun sortByName() = background {
        gallery.sortByName()
        prefs.shuffleSeed = null
        prefs.order = ORDER_NAME
        say("Back to name order")
    }

    /** Newest first, from the newest: by each file's date. Files are never renamed. */
    fun sortByNewest() = background {
        if (gallery.photos.isEmpty()) return@background
        gallery.sortByNewest()
        prefs.shuffleSeed = null
        prefs.order = ORDER_NEWEST
        say("Newest first, by date added", action = Action.NAME_ORDER)
    }

    /** Oldest first, from the oldest: by each file's date. */
    fun sortByOldest() = background {
        if (gallery.photos.isEmpty()) return@background
        gallery.sortByOldest()
        prefs.shuffleSeed = null
        prefs.order = ORDER_OLDEST
        say("Oldest first, by date added", action = Action.NAME_ORDER)
    }

    /** Goes straight to [position] in the folder (counted from 0). */
    fun goTo(position: Int) = background {
        gallery.goTo(position)
    }

    /**
     * Steps right away, on the calling thread, so a swipe lands without a
     * flicker. False at either end, or while a move is still running.
     */
    fun step(delta: Int): Boolean {
        if (!lock.tryLock()) return false
        try {
            if (!gallery.go(delta)) return false
            publish()
            return true
        } finally {
            lock.unlock()
        }
    }

    // -- plumbing -----------------------------------------------------------

    private fun background(block: () -> Unit) {
        viewModelScope.launch(worker) {
            lock.withLock {
                // Every write to [state] happens under the lock, so none is lost.
                state = state.copy(busy = true)
                try {
                    block()
                } catch (e: MoveException) {
                    say(e.message ?: "That didn't work", error = true)
                } catch (e: SecurityException) {
                    say("VortexView wasn't given access to that folder — choose it again", error = true)
                } catch (e: Exception) {
                    say("Something went wrong: ${e.message ?: e.javaClass.simpleName}", error = true)
                } finally {
                    publish()
                }
            }
        }
    }

    /** Copies the gallery into [state]. Called with [lock] held. */
    private fun publish() {
        val current = gallery.current
        state = state.copy(
            folder = gallery.folder,
            photos = gallery.photos.toList(),
            index = gallery.index,
            canUndo = gallery.canUndo,
            busy = false,
            shuffled = gallery.order is Order.Shuffled,
            newest = gallery.order is Order.Newest,
            oldest = gallery.order is Order.Oldest,
        )
        if (current != null) prefs.lastPhoto = current.name
    }

    private fun say(text: String, error: Boolean = false, action: Action? = null) {
        _messages.tryEmit(Message(text, error, action))
    }

    override fun onCleared() {
        playback.release()
        loader.close()
    }

    private companion object {
        const val ORDER_NAME = "name"
        const val ORDER_NEWEST = "newest"
        const val ORDER_OLDEST = "oldest"
        const val ORDER_SHUFFLE = "shuffle"
    }
}

/** "12 photos", "12 photos and 3 videos", "1 video". */
fun countText(photos: List<Photo>): String {
    val videos = photos.count { it.isVideo }
    val stills = photos.size - videos
    val parts = buildList {
        if (stills > 0 || videos == 0) add("$stills photo${if (stills == 1) "" else "s"}")
        if (videos > 0) add("$videos video${if (videos == 1) "" else "s"}")
    }
    return parts.joinToString(" and ")
}
