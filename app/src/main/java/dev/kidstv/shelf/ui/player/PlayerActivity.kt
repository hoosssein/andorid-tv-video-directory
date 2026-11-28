@file:OptIn(UnstableApi::class)

package dev.kidstv.shelf.ui.player

import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.util.TypedValue
import android.view.Gravity
import android.view.KeyEvent
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.widget.Button
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import android.app.Activity
import androidx.annotation.OptIn
import androidx.core.content.ContextCompat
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
import dev.kidstv.shelf.R
import dev.kidstv.shelf.ShelfApplication
import dev.kidstv.shelf.model.Video
import java.util.Locale

/**
 * Full-screen player for one folder.
 * When a video ends, an "Up next" panel offers the next video in the folder.
 * It plays by itself after a short countdown, unless the kid or parent picks something else.
 * Streams through the shared cache, so every played byte is kept on the TV.
 */
class PlayerActivity : Activity() {

    private lateinit var container: AppContainer
    private lateinit var playerView: PlayerView
    private lateinit var titleView: TextView
    private lateinit var messageView: TextView

    // "Up next" panel
    private lateinit var endPanel: LinearLayout
    private lateinit var endLabel: TextView
    private lateinit var endTitle: TextView
    private lateinit var primaryButton: Button
    private lateinit var backButton: Button
    private var secondsLeft = 0
    private var countdownRunning = false
    private var primaryAction: () -> Unit = {}

    private var player: ExoPlayer? = null
    private var videos: List<Video> = emptyList()
    private var currentIndex = 0

    /** Position to restore when the activity comes back from the background. */
    private var restorePositionMs: Long? = null

    private val handler = Handler(Looper.getMainLooper())
    private val saveTicker = object : Runnable {
        override fun run() {
            saveProgress()
            handler.postDelayed(this, SAVE_INTERVAL_MS)
        }
    }
    private val countdownTicker = object : Runnable {
        override fun run() {
            secondsLeft--
            if (secondsLeft <= 0) {
                countdownRunning = false
                primaryAction()
            } else {
                primaryButton.text = "Play next ($secondsLeft)"
                handler.postDelayed(this, 1_000)
            }
        }
    }

    private val isEndPanelVisible: Boolean
        get() = ::endPanel.isInitialized && endPanel.visibility == View.VISIBLE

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
        root.addView(
            buildEndPanel(),
            FrameLayout.LayoutParams(dp(520), wrap, Gravity.BOTTOM or Gravity.END).apply {
                setMargins(0, 0, dp(48), dp(40))
            },
        )
        playerView.requestFocus()
        return root
    }

    private fun buildEndPanel(): View {
        endLabel = TextView(this).apply {
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 16f)
            setTextColor(0xFFFFC94D.toInt())
        }
        endTitle = TextView(this).apply {
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 24f)
            setTextColor(Color.WHITE)
            maxLines = 2
            setPadding(0, dp(4), 0, dp(16))
        }
        primaryButton = panelButton { primaryAction() }
        backButton = panelButton { finish() }.apply { text = "Back to list" }

        val buttons = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            addView(primaryButton)
            addView(backButton, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                leftMargin = dp(16)
            })
        }

        endPanel = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(28), dp(22), dp(28), dp(24))
            background = GradientDrawable().apply {
                cornerRadius = dp(18).toFloat()
                setColor(0xEE10142A.toInt())
            }
            visibility = View.GONE
            addView(endLabel)
            addView(endTitle)
            addView(buttons)
        }
        return endPanel
    }

    private fun panelButton(onClick: () -> Unit) = Button(this).apply {
        isAllCaps = false
        setTextSize(TypedValue.COMPLEX_UNIT_SP, 18f)
        setBackgroundResource(R.drawable.tv_button)
        setTextColor(ContextCompat.getColorStateList(this@PlayerActivity, R.color.tv_button_text))
        setPadding(dp(24), dp(10), dp(24), dp(10))
        setOnClickListener { onClick() }
    }

    override fun onStart() {
        super.onStart()
        if (videos.isNotEmpty() && player == null) initializePlayer()
    }

    override fun onStop() {
        super.onStop()
        hideEndPanel()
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
        // Stop at the end of each video so we can ask before playing the next one.
        exo.pauseAtEndOfMediaItems = true
        exo.addListener(listener)

        val startUrl = videos[currentIndex].url
        val startPosition = restorePositionMs ?: container.watchProgress.get(startUrl)?.positionMs ?: C.TIME_UNSET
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

    // ---- End of a video: "Up next" or "That's all" ----

    private fun onVideoFinished() {
        val exo = player ?: return
        exo.currentMediaItem?.mediaId?.let { container.watchProgress.clear(it) }
        val nextIndex = exo.nextMediaItemIndex
        if (nextIndex != C.INDEX_UNSET) {
            showEndPanel(
                label = "Up next",
                title = videos.getOrNull(nextIndex)?.title.orEmpty(),
                buttonText = "Play next ($COUNTDOWN_SECONDS)",
                countdown = true,
            ) { playNext() }
        } else {
            showEndPanel(label = "That's all in this folder", title = "", buttonText = "Watch again", countdown = false) {
                hideEndPanel()
                exo.seekTo(0, 0)
                exo.play()
            }
        }
    }

    private fun showEndPanel(label: String, title: String, buttonText: String, countdown: Boolean, action: () -> Unit) {
        if (isEndPanelVisible) return
        primaryAction = action
        endLabel.text = label
        endTitle.text = title
        endTitle.visibility = if (title.isEmpty()) View.GONE else View.VISIBLE
        primaryButton.text = buttonText
        playerView.hideController()
        playerView.useController = false
        titleView.visibility = View.GONE
        endPanel.visibility = View.VISIBLE
        primaryButton.requestFocus()
        handler.removeCallbacks(countdownTicker)
        countdownRunning = countdown
        if (countdown) {
            secondsLeft = COUNTDOWN_SECONDS
            handler.postDelayed(countdownTicker, 1_000)
        }
    }

    private fun stopCountdown() {
        if (countdownRunning) {
            countdownRunning = false
            handler.removeCallbacks(countdownTicker)
            primaryButton.text = "Play next"
        }
    }

    private fun hideEndPanel() {
        countdownRunning = false
        handler.removeCallbacks(countdownTicker)
        if (!::endPanel.isInitialized) return
        endPanel.visibility = View.GONE
        playerView.useController = true
        playerView.requestFocus()
    }

    private fun playNext() {
        hideEndPanel()
        val exo = player ?: return
        exo.seekToNextMediaItem()
        exo.play()
    }

    // ---- Media items and listener ----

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
        if (video.url.substringBefore('?').lowercase().endsWith(".m3u8")) {
            builder.setMimeType(MimeTypes.APPLICATION_M3U8)
        }
        return builder.build()
    }

    private val listener = object : Player.Listener {
        override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
            titleView.text = mediaItem?.mediaMetadata?.title ?: ""
            messageView.visibility = View.GONE
            hideEndPanel()

            // Moving to another video in the folder: continue where the kid stopped before.
            if (reason != Player.MEDIA_ITEM_TRANSITION_REASON_PLAYLIST_CHANGED) {
                val url = mediaItem?.mediaId ?: return
                container.watchProgress.get(url)?.let { player?.seekTo(it.positionMs) }
            }
        }

        override fun onPlayWhenReadyChanged(playWhenReady: Boolean, reason: Int) {
            if (!playWhenReady && reason == Player.PLAY_WHEN_READY_CHANGE_REASON_END_OF_MEDIA_ITEM) {
                onVideoFinished()
            }
        }

        override fun onPlaybackStateChanged(playbackState: Int) {
            if (playbackState == Player.STATE_ENDED) onVideoFinished()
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
        val reason = when {
            http != null -> "The website answered with error ${http.responseCode}. The link may be wrong, expired, or blocked."
            error.errorCode == PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_FAILED ||
                error.errorCode == PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_TIMEOUT ->
                "No internet connection, and this part of the video is not saved yet."
            error.errorCode == PlaybackException.ERROR_CODE_PARSING_CONTAINER_UNSUPPORTED ||
                error.errorCode == PlaybackException.ERROR_CODE_DECODING_FORMAT_UNSUPPORTED ||
                error.errorCode == PlaybackException.ERROR_CODE_DECODER_INIT_FAILED ->
                "This video format is not supported on this TV. The link may be a web page, not a video file."
            error.errorCode == PlaybackException.ERROR_CODE_IO_FILE_NOT_FOUND -> "The file was not found."
            else -> "Something went wrong."
        }
        // The code helps the developer when the parent sends a photo of the screen.
        return "$reason\n(${error.errorCodeName})"
    }

    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        if (isEndPanelVisible) {
            // Moving between the buttons means the user is choosing: stop the countdown.
            if (event.action == KeyEvent.ACTION_DOWN && event.keyCode in NAVIGATION_KEYS) stopCountdown()
            return super.dispatchKeyEvent(event)
        }
        return (::playerView.isInitialized && playerView.dispatchKeyEvent(event)) || super.dispatchKeyEvent(event)
    }

    override fun onDestroy() {
        handler.removeCallbacksAndMessages(null)
        super.onDestroy()
    }

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density).toInt()

    companion object {
        private const val EXTRA_PATH = "path"
        private const val EXTRA_INDEX = "index"
        private const val SAVE_INTERVAL_MS = 10_000L
        private const val COUNTDOWN_SECONDS = 10
        private val NAVIGATION_KEYS = setOf(
            KeyEvent.KEYCODE_DPAD_LEFT, KeyEvent.KEYCODE_DPAD_RIGHT,
            KeyEvent.KEYCODE_DPAD_UP, KeyEvent.KEYCODE_DPAD_DOWN,
        )

        fun intent(context: Context, folderPath: List<String>, index: Int): Intent =
            Intent(context, PlayerActivity::class.java)
                .putStringArrayListExtra(EXTRA_PATH, ArrayList(folderPath))
                .putExtra(EXTRA_INDEX, index)
    }
}
