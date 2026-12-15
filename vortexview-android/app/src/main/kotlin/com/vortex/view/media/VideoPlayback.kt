package com.vortex.view.media

import android.content.Context
import android.net.Uri
import android.view.TextureView
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import com.vortex.view.core.Photo

/**
 * Plays the video on screen, with its sound, through one ExoPlayer that is
 * made the first time a video is shown. Its state is Compose state, so the
 * controls follow it. Call it on the main thread only.
 */
class VideoPlayback(context: Context) {
    private val context = context.applicationContext
    private var player: ExoPlayer? = null
    private var view: TextureView? = null

    /** The video being played, by its [Photo.id]; null when none is. */
    var photoId: String? = null
        private set
    var playing by mutableStateOf(false)
        private set
    var positionMs by mutableLongStateOf(0L)
        private set
    var durationMs by mutableLongStateOf(0L)
        private set
    var muted by mutableStateOf(false)
        private set
    var error by mutableStateOf<String?>(null)
        private set

    private val listener = object : Player.Listener {
        override fun onIsPlayingChanged(isPlaying: Boolean) {
            playing = isPlaying
            refresh()
        }

        override fun onPlaybackStateChanged(playbackState: Int) {
            refresh()
        }

        override fun onPlayerError(error: PlaybackException) {
            this@VideoPlayback.error = error.message ?: error.errorCodeName
            playing = false
        }
    }

    private fun player(): ExoPlayer = player ?: ExoPlayer.Builder(context)
        .setAudioAttributes(
            AudioAttributes.Builder().setUsage(C.USAGE_MEDIA).setContentType(C.AUDIO_CONTENT_TYPE_MOVIE).build(),
            // Pauses for a call, and lowers or stops other apps' sound while a video plays.
            true,
        )
        .build()
        .also { made ->
            made.addListener(listener)
            made.volume = if (muted) 0f else 1f
            view?.let(made::setVideoTextureView)
            player = made
        }

    /** Plays [photo] from the start, unless it is already the one playing. */
    fun show(photo: Photo, muted: Boolean) {
        setMuted(muted)
        if (photoId == photo.id) return
        photoId = photo.id
        error = null
        positionMs = 0
        durationMs = 0
        val made = player()
        made.setMediaItem(MediaItem.fromUri(Uri.parse(photo.id)))
        made.prepare()
        made.playWhenReady = true
    }

    /** Nothing playing: the photo on screen isn't a video. */
    fun stop() {
        photoId = null
        player?.let {
            it.stop()
            it.clearMediaItems()
        }
        playing = false
        positionMs = 0
        durationMs = 0
        error = null
    }

    fun toggle() {
        val made = player ?: return
        if (made.isPlaying) {
            made.pause()
        } else {
            if (made.playbackState == Player.STATE_ENDED) made.seekTo(0)
            made.play()
        }
    }

    fun pause() {
        player?.pause()
    }

    fun seekTo(ms: Long) {
        player?.seekTo(ms.coerceAtLeast(0))
        positionMs = ms.coerceAtLeast(0)
    }

    fun setMuted(muted: Boolean) {
        this.muted = muted
        player?.volume = if (muted) 0f else 1f
    }

    /** Reads the position and length again: called while playing, a few times a second. */
    fun refresh() {
        val made = player ?: return
        positionMs = made.currentPosition.coerceAtLeast(0)
        val length = made.duration
        if (length != C.TIME_UNSET && length > 0) durationMs = length
    }

    /** Where the picture goes: the video slot on screen. */
    fun attach(view: TextureView) {
        this.view = view
        player?.setVideoTextureView(view)
    }

    fun detach(view: TextureView) {
        if (this.view !== view) return
        player?.clearVideoTextureView(view)
        this.view = null
    }

    fun release() {
        player?.release()
        player = null
        photoId = null
        playing = false
    }
}
