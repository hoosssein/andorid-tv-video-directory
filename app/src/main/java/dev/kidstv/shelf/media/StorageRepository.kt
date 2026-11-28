@file:OptIn(UnstableApi::class)

package dev.kidstv.shelf.media

import android.content.Context
import android.net.Uri
import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.MimeTypes
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.cache.ContentMetadata
import androidx.media3.exoplayer.offline.Download
import androidx.media3.exoplayer.offline.DownloadRequest
import androidx.media3.exoplayer.offline.DownloadService
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** How much of one video is saved on the TV. */
data class ItemStorage(
    val url: String,
    val savedBytes: Long,
    /** Full size of the file, or -1 when the server did not say. */
    val totalBytes: Long,
    /** Media3 download state, or null when the video was only streamed. */
    val downloadState: Int?,
) {
    val isComplete: Boolean
        get() = downloadState == Download.STATE_COMPLETED || (totalBytes > 0 && savedBytes >= totalBytes)

    val isDownloading: Boolean
        get() = downloadState == Download.STATE_DOWNLOADING || downloadState == Download.STATE_QUEUED ||
            downloadState == Download.STATE_RESTARTING

    val percent: Int
        get() = when {
            isComplete -> 100
            totalBytes > 0 -> ((savedBytes * 100) / totalBytes).toInt().coerceIn(0, 99)
            else -> -1
        }
}

data class StorageSnapshot(
    val items: Map<String, ItemStorage>,
    /** Bytes used by cache keys that are not single video links (for example HLS segments). */
    val otherBytes: Long,
    val usedBytes: Long,
    val freeBytes: Long,
)

/** Reads and changes what is saved on the device. Cache reads run on [Dispatchers.IO]. */
class StorageRepository(private val context: Context, private val media: MediaModule) {

    suspend fun snapshot(videoUrls: Set<String>): StorageSnapshot = withContext(Dispatchers.IO) {
        val downloads = mutableMapOf<String, Int>()
        media.downloadManager.downloadIndex.getDownloads().use { cursor ->
            while (cursor.moveToNext()) {
                downloads[cursor.download.request.id] = cursor.download.state
            }
        }
        val items = mutableMapOf<String, ItemStorage>()
        var other = 0L
        var used = 0L
        for (key in media.cache.keys) {
            val saved = media.cache.getCachedSpans(key).filter { it.isCached }.sumOf { it.length }
            used += saved
            if (key in videoUrls || key in downloads) {
                val total = ContentMetadata.getContentLength(media.cache.getContentMetadata(key))
                items[key] = ItemStorage(key, saved, if (total == C.LENGTH_UNSET.toLong()) -1 else total, downloads[key])
            } else {
                other += saved
            }
        }
        // Downloads that are queued but have no bytes yet.
        downloads.forEach { (id, state) ->
            if (id !in items) items[id] = ItemStorage(id, 0, -1, state)
        }
        StorageSnapshot(items, other, used, media.cacheDir.usableSpace)
    }

    fun download(url: String, title: String) {
        val builder = DownloadRequest.Builder(url, Uri.parse(url)).setData(title.toByteArray())
        if (url.substringBefore('?').endsWith(".m3u8", ignoreCase = true)) {
            builder.setMimeType(MimeTypes.APPLICATION_M3U8)
        }
        DownloadService.sendAddDownload(context, ShelfDownloadService::class.java, builder.build(), false)
    }

    suspend fun delete(url: String) {
        val hasDownload = withContext(Dispatchers.IO) { media.downloadManager.downloadIndex.getDownload(url) != null }
        if (hasDownload) {
            DownloadService.sendRemoveDownload(context, ShelfDownloadService::class.java, url, false)
        }
        withContext(Dispatchers.IO) { media.cache.removeResource(url) }
    }

    suspend fun deleteAll() {
        DownloadService.sendRemoveAllDownloads(context, ShelfDownloadService::class.java, false)
        withContext(Dispatchers.IO) {
            media.cache.keys.toList().forEach { media.cache.removeResource(it) }
        }
    }
}
