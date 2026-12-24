package com.luma.gallery.ui

import androidx.annotation.OptIn
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.media3.common.C
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.Tracks
import androidx.media3.common.VideoSize
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import com.luma.gallery.image.EditHistory
import com.luma.gallery.video.CutSide
import com.luma.gallery.video.VideoCut
import kotlin.math.roundToLong

/** Everything the cutting window remembers about one video. Times are in milliseconds. */
@Stable
internal class CutterState(val player: ExoPlayer) : Player.Listener {
    /** 0 until the video has been opened. */
    var duration by mutableLongStateOf(0L)
        private set
    /** The width of the pictures to their height, 0 while it is unknown. */
    var shape by mutableFloatStateOf(0f)
        private set
    var playing by mutableStateOf(false)
        private set
    var failed by mutableStateOf(false)
        private set
    /** The moment the window shows. */
    var position by mutableLongStateOf(0L)
        private set
    var error by mutableStateOf<String?>(null)

    var history by mutableStateOf(EditHistory(VideoCut(0, 0)))
        private set
    /** What a finger is just doing; it becomes one step when the finger lifts. */
    var live by mutableStateOf<VideoCut?>(null)
        private set
    /** The end a finger holds. */
    var held by mutableStateOf<CutSide?>(null)
    val cut: VideoCut get() = history.now
    val shown: VideoCut get() = live ?: cut
    val ready: Boolean get() = duration > 0 && !failed
    val isCut: Boolean get() = ready && cut != VideoCut(0, duration)

    /** The part of the video the strip shows: all of it, or a few seconds around the end being held. */
    var strip by mutableStateOf(0f..1f)
    val whole: Boolean get() = strip == wholeStrip
    val wholeStrip: ClosedFloatingPointRange<Float> get() = 0f..duration.coerceAtLeast(1).toFloat()

    // A phone shows a moment of a large video in a fraction of a second. A finger asks for more of them than that, so only
    // the newest wish is kept until the one before has been shown.
    private var seeking = false
    private var wanted: Long? = null

    fun move(side: CutSide, to: Long) {
        val next = shown.moved(side, to, duration)
        live = next
        show(next.at(side))
    }

    /** One tenth of a second or a few, onto full tenths. */
    fun step(side: CutSide, tenths: Int) = move(side, ((shown.at(side) / 100.0).roundToLong() + tenths) * 100)

    /** The finger has lifted. */
    fun settle() {
        live?.let { history = history.change(it) }
        live = null
    }

    fun undo() { live = null; history = history.undo(); show(cut.start) }
    fun redo() { live = null; history = history.redo(); show(cut.start) }

    fun show(moment: Long) {
        pause()
        position = moment.coerceIn(0, duration)
        if (seeking) { wanted = position; return }
        seeking = true
        if (player.playbackState == Player.STATE_IDLE) player.prepare()
        // At its very end a video has no picture any more.
        player.seekTo(position.coerceAtMost((duration - 40).coerceAtLeast(0)))
    }

    fun toggle() {
        if (!ready) return
        if (playing) { pause(); return }
        if (position < cut.start || position >= cut.end - 50) show(cut.start)
        playing = true
        if (player.playbackState == Player.STATE_IDLE) player.prepare()
        player.play()
    }

    fun pause() {
        if (!playing) return
        playing = false
        player.pause()
    }

    /** While it plays, again and again: only what will be left is played. */
    fun follow() {
        if (!playing || seeking) return
        position = player.currentPosition.coerceIn(0, duration)
        if (position >= cut.end) show(cut.start)
    }

    /** Lets go of the phone's decoder, which saving needs. The last picture stays. */
    fun rest() {
        pause()
        seeking = false
        wanted = null
        player.stop()
    }

    override fun onPlaybackStateChanged(playbackState: Int) {
        if (playbackState != Player.STATE_READY && playbackState != Player.STATE_ENDED) return
        if (duration == 0L) player.duration.takeIf { it > 0 }?.let { length ->
            duration = length
            strip = wholeStrip
            history = EditHistory(VideoCut(0, length))
        }
        seeking = false
        val next = wanted
        wanted = null
        if (next != null) { val on = playing; show(next); if (on) toggle() }
        else if (playbackState == Player.STATE_ENDED && playing) show(cut.start)
    }

    /** The shape as the file says it: the player reports it only once it draws, and it draws only once the window knows it. */
    @OptIn(UnstableApi::class)
    override fun onTracksChanged(tracks: Tracks) {
        val format = tracks.groups.firstOrNull { it.type == C.TRACK_TYPE_VIDEO && it.isSelected }?.getTrackFormat(0)
        // Without a picture there is nothing to cut to.
        if (format == null) { if (!tracks.isEmpty) failed = true; return }
        if (shape > 0) return
        val along = videoShape(format.width, format.height, format.pixelWidthHeightRatio)
        if (along > 0) shape = if (format.rotationDegrees % 180 == 0) along else 1 / along
    }

    override fun onPlayerError(error: PlaybackException) { playing = false; seeking = false; failed = true }
    override fun onVideoSizeChanged(videoSize: VideoSize) {
        videoShape(videoSize.width, videoSize.height, videoSize.pixelWidthHeightRatio).takeIf { it > 0 }?.let { shape = it }
    }
}

/** A moment of a video to the tenth of a second, such as 1:04.5. */
internal fun formatCutTime(millis: Long): String {
    val tenths = (millis.coerceAtLeast(0) / 100.0).roundToLong()
    val minutes = tenths / 600
    val seconds = "%04.1f".format(tenths % 600 / 10.0)
    return if (minutes >= 60) "%d:%02d:%s".format(minutes / 60, minutes % 60, seconds) else "%d:%s".format(minutes, seconds)
}
