package dev.kidstv.shelf.data

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** Where the kid stopped in each video. Keyed by video URL. */
class WatchProgressStore(context: Context) {

    data class Progress(val positionMs: Long, val durationMs: Long) {
        val fraction: Float get() = if (durationMs > 0) (positionMs.toFloat() / durationMs).coerceIn(0f, 1f) else 0f
    }

    private val prefs = context.getSharedPreferences("watch_progress", Context.MODE_PRIVATE)
    private val _version = MutableStateFlow(0)

    /** Changes every time progress is saved, so screens can refresh. */
    val version: StateFlow<Int> = _version.asStateFlow()

    fun get(url: String): Progress? {
        val raw = prefs.getString(url, null) ?: return null
        val parts = raw.split(':')
        val position = parts.getOrNull(0)?.toLongOrNull() ?: return null
        val duration = parts.getOrNull(1)?.toLongOrNull() ?: 0L
        return Progress(position, duration)
    }

    fun save(url: String, positionMs: Long, durationMs: Long) {
        val finished = durationMs > 0 && positionMs >= durationMs - FINISHED_MARGIN_MS
        val editor = prefs.edit()
        if (positionMs < MIN_POSITION_MS || finished) {
            editor.remove(url)
        } else {
            editor.putString(url, "$positionMs:$durationMs")
        }
        editor.apply()
        _version.value++
    }

    fun clear(url: String) {
        prefs.edit().remove(url).apply()
        _version.value++
    }

    private companion object {
        const val MIN_POSITION_MS = 5_000L
        const val FINISHED_MARGIN_MS = 15_000L
    }
}
