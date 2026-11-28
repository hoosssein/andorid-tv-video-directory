@file:OptIn(UnstableApi::class)

package dev.kidstv.shelf.ui.player

import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.net.Uri
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.KeyEvent
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.widget.FrameLayout
import android.widget.TextView
import androidx.activity.ComponentActivity
import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.MimeTypes
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.HttpDataSource
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.ui.PlayerView
import androidx.media3.ui.SubtitleView
import dev.kidstv.shelf.AppContainer
import dev.kidstv.shelf.ShelfApplication
import dev.kidstv.shelf.model.Video
import java.util.Locale

/**
 * Full-screen player for one folder. Plays the chosen video, then the next ones in the folder.
 * Streams through the shared cache, so every played byte is kept on the TV.
 */
class PlayerActivity : ComponentActivity() {

    private lateinit var container: AppContainer
    private lateinit var playerView: PlayerView
    private lateinit var titleView: TextView
    private lateinit var messageView: TextView

    private var player: ExoPlayer? = null
    private var videos: List<Video> = emptyList()
    private var currentIndex = 0
    private var currentUrl: String? = null

    /** Position to restore when the activity comes back from the background. */
    private var restorePositionMs: Long? = null

    private val handler = Handler(Looper.getMainLooper())
    private val saveTicker = object : Runnable {
        override fun run() {
            saveProgress()
            handler.postDelayed(this, SAVE_INTERVAL_MS)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        container = (application as ShelfApplication).container

        val path = intent.getStringArrayListExtra(EXTRA_PATH).orEmpty()
        videos = container.libraryRepository.library.value.root.find(path)?.videos.orEmpty()
        if (videos.isEmpty()) {
            finish()
            return
        }
        currentIndex = intent.getIntExtra(EXTRA_INDEX, 0).coerceIn(videos.indices)

        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        setContentView(buildViews())
    }

    private fun buildViews(): View {
        val root = FrameLayout(this).apply { setBackgroundColor(Color.BLACK) }

        titleView = TextView(this).apply {
            textSize = 24f
            setTextColor(Color.WHITE)
            setShadowLayer(10f, 0f, 0f, Color.BLACK)
            setPadding(dp(48), dp(28), dp(48), 0)
        }

        messageView = TextView(this).apply {
            textSize = 22f
            gravity = Gravity.CENTER
            setTextColor(Color.WHITE)
            setBackgroundColor(0xCC000000.toInt())
            setPadding(dp(32), dp(24), dp(32), dp(24))
            visibility = View.GONE
        }

        playerView = PlayerView(this).apply {
            setShowSubtitleButton(true)
            setShowNextButton(true)
            setShowPreviousButton(true)
            setShowBuffering(PlayerView.SHOW_BUFFERING_ALWAYS)
            controllerShowTimeoutMs = 4_000
            setKeepContentOnPlayerReset(true)
            subtitleView?.apply {
                setApplyEmbeddedFontSizes(false)
                setFractionalTextSize(SubtitleView.DEFAULT_TEXT_SIZE_FRACTION * 1.35f)
            }
            setControllerVisibilityListener(PlayerView.ControllerVisibilityListener { visibility ->
                titleView.visibility = visibility
            })
            isFocusable = true
        }

        val match = ViewGroup.LayoutParams.MATCH_PARENT
        val wrap = ViewGroup.LayoutParams.WRAP_CONTENT
        root.addView(playerView, FrameLayout.LayoutParams(match, match))
        root.addView(titleView, FrameLayout.LayoutParams(match, wrap, Gravity.TOP))
        root.addView(messageView, FrameLayout.LayoutParams(wrap, wrap, Gravity.CENTER))
        playerView.requestFocus()
        return root
    }

    override fun onStart() {
        super.onStart()
        if (videos.isNotEmpty() && player == null) initializePlayer()
    }

    override fun onStop() {
        super.onStop()
        releasePlayer()
    }

    private fun initializePlayer() {
        val exo = ExoPlayer.Builder(this)
            .setMediaSourceFactory(DefaultMediaSourceFactory(container.media.cacheDataSourceFactory))
            .setSeekBackIncrementMs(10_000)
            .setSeekForwardIncrementMs(10_000)
            .build()
        exo.trackSelectionParameters = exo.trackSelectionParameters.buildUpon()
            .setPreferredTextLanguage(Locale.getDefault().language)
            .build()
        exo.addListener(listener)

        val startUrl = videos[currentIndex].url
        val startPosition = restorePositionMs ?: container.watchProgress.get(startUrl)?.positionMs ?: C.TIME_UNSET
        currentUrl = startUrl
        titleView.text = videos[currentIndex].title

        exo.setMediaItems(videos.map(::toMediaItem), currentIndex, startPosition)
        exo.prepare()
        exo.playWhenReady = true
        playerView.player = exo
        player = exo
        handler.postDelayed(saveTicker, SAVE_INTERVAL_MS)
    }

    private fun releasePlayer() {
        handler.removeCallbacks(saveTicker)
        val exo = player ?: return
        saveProgress()
        currentIndex = exo.currentMediaItemIndex
        restorePositionMs = exo.currentPosition
        exo.removeListener(listener)
        exo.release()
        playerView.player = null
        player = null
    }

    private fun saveProgress() {
        val exo = player ?: return
        val url = exo.currentMediaItem?.mediaId ?: return
        val duration = exo.duration.takeIf { it != C.TIME_UNSET } ?: 0L
        container.watchProgress.save(url, exo.currentPosition, duration)
    }

    private fun toMediaItem(video: Video): MediaItem {
        val subtitles = video.subtitles.mapIndexed { i, sub ->
            MediaItem.SubtitleConfiguration.Builder(Uri.parse(sub.url))
                .setMimeType(sub.mimeType ?: MimeTypes.APPLICATION_SUBRIP)
                .setLanguage(sub.language)
                .setLabel(sub.label)
                // Show the first subtitle the parent added, unless the kid turns it off.
                .setSelectionFlags(if (i == 0) C.SELECTION_FLAG_DEFAULT else 0)
                .build()
        }
        val builder = MediaItem.Builder()
            .setUri(video.url)
            .setMediaId(video.url)
            .setMediaMetadata(MediaMetadata.Builder().setTitle(video.title).build())
            .setSubtitleConfigurations(subtitles)
        val path = video.url.substringBefore('?').lowercase()
        when {
            path.endsWith(".m3u8") -> builder.setMimeType(MimeTypes.APPLICATION_M3U8)
        }
        return builder.build()
    }

    private val listener = object : Player.Listener {
        override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
            val previous = currentUrl
            if (reason == Player.MEDIA_ITEM_TRANSITION_REASON_AUTO && previous != null) {
                container.watchProgress.clear(previous)
            }
            currentUrl = mediaItem?.mediaId
            titleView.text = mediaItem?.mediaMetadata?.title ?: ""
            messageView.visibility = View.GONE

            // Moving to another video in the folder: continue where the kid stopped before.
            if (reason != Player.MEDIA_ITEM_TRANSITION_REASON_PLAYLIST_CHANGED) {
                val url = mediaItem?.mediaId ?: return
                container.watchProgress.get(url)?.let { player?.seekTo(it.positionMs) }
            }
        }

        override fun onPlaybackStateChanged(playbackState: Int) {
            if (playbackState == Player.STATE_ENDED) {
                currentUrl?.let { container.watchProgress.clear(it) }
                finish()
            }
        }

        override fun onPlayerError(error: PlaybackException) {
            messageView.text = "Can't play this video.\n${explain(error)}\n\nPress Back to go back, or pick Next."
            messageView.visibility = View.VISIBLE
            playerView.showController()
        }
    }

    private fun explain(error: PlaybackException): String {
        val http = generateSequence(error.cause) { it.cause }
            .filterIsInstance<HttpDataSource.InvalidResponseCodeException>()
            .firstOrNull()
        return when {
            http != null -> "The website answered with error ${http.responseCode}. The link may be wrong, expired, or blocked."
            error.errorCode == PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_FAILED ||
                error.errorCode == PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_TIMEOUT ->
                "No internet connection, and this part of the video is not saved yet."
            error.errorCode == PlaybackException.ERROR_CODE_PARSING_CONTAINER_UNSUPPORTED ||
                error.errorCode == PlaybackException.ERROR_CODE_DECODING_FORMAT_UNSUPPORTED ||
                error.errorCode == PlaybackException.ERROR_CODE_DECODER_INIT_FAILED ->
                "This video format is not supported on this TV. The link may be a web page, not a video file."
            error.errorCode == PlaybackException.ERROR_CODE_IO_FILE_NOT_FOUND -> "The file was not found."
            else -> "(${error.errorCodeName})"
        }
    }

    override fun dispatchKeyEvent(event: KeyEvent): Boolean =
        (::playerView.isInitialized && playerView.dispatchKeyEvent(event)) || super.dispatchKeyEvent(event)

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density).toInt()

    companion object {
        private const val EXTRA_PATH = "path"
        private const val EXTRA_INDEX = "index"
        private const val SAVE_INTERVAL_MS = 10_000L

        fun intent(context: Context, folderPath: List<String>, index: Int): Intent =
            Intent(context, PlayerActivity::class.java)
                .putStringArrayListExtra(EXTRA_PATH, ArrayList(folderPath))
                .putExtra(EXTRA_INDEX, index)
    }
}
