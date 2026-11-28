package com.qmusic.ui.videos

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import com.qmusic.engine.video.VideoCaption
import com.qmusic.engine.video.VideoQuality
import kotlinx.coroutines.flow.StateFlow

/** The player of the Videos section: one picture (and its sound) at a time, separate from the music player. */
interface VideoPlayback {
    val isPlaying: StateFlow<Boolean>
    val positionMs: StateFlow<Long>
    val durationMs: StateFlow<Long>
    val buffering: StateFlow<Boolean>
    val ended: StateFlow<Boolean>

    /** How many times playing stopped to wait for data (not counting the wait right after a start or a seek). */
    val rebuffers: StateFlow<Int>

    /** Why it cannot play (null while it can). */
    val error: StateFlow<String?>

    /** The first frame of what was loaded last is drawn (until then the page shows the video's picture). */
    val showingPicture: StateFlow<Boolean> get() = kotlinx.coroutines.flow.MutableStateFlow(true)

    /** The picture's real width over height once it is known (a film is often wider than 16:9), else null. */
    val videoAspect: StateFlow<Float?> get() = kotlinx.coroutines.flow.MutableStateFlow(null)

    /** Plays [quality] from [startMs]; picture and sound are merged when they are separate streams. */
    fun load(
        quality: VideoQuality,
        startMs: Long = 0,
        autoPlay: Boolean = true,
        caption: VideoCaption? = null,
        preferredAudioLanguage: String? = null,
        preferredAudioLabel: String? = null,
    )

    /** Switches the active audio track on an already-loaded multi-audio stream (e.g. HLS master playlist). */
    fun selectAudioTrack(language: String?, label: String? = null) {}
    fun togglePlay()
    fun pause()
    fun seekTo(ms: Long)
    fun setSpeed(speed: Float)

    /** Plays the same clip again and again (a Short). */
    fun setLooping(loop: Boolean)

    /** Reads the start of [quality] ahead, so that it opens at once later (the next Shorts). */
    fun preload(quality: VideoQuality) {}
    fun release()
}

/** A player that lives as long as the page that remembers it; null where this device cannot play video. */
@Composable
expect fun rememberVideoPlayback(): VideoPlayback?

/** Draws what [playback] plays; [fill] crops the picture to fill the space (upright clips), else it fits inside. */
@Composable
expect fun VideoPlaybackSurface(playback: VideoPlayback, modifier: Modifier, fill: Boolean = false)

/** How subtitles are drawn on the picture: their size as a multiple of the player's default (set from the settings). */
object VideoCaptionStyle {
    val scale = kotlinx.coroutines.flow.MutableStateFlow(1f)
}
