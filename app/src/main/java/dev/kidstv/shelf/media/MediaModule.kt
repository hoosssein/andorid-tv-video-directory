@file:OptIn(UnstableApi::class)

package dev.kidstv.shelf.media

import android.content.Context
import androidx.annotation.OptIn
import androidx.media3.common.util.UnstableApi
import androidx.media3.database.StandaloneDatabaseProvider
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.datasource.cache.CacheDataSource
import androidx.media3.datasource.cache.NoOpCacheEvictor
import androidx.media3.datasource.cache.SimpleCache
import androidx.media3.datasource.okhttp.OkHttpDataSource
import androidx.media3.exoplayer.offline.DownloadManager
import java.io.File
import java.util.concurrent.Executors

/**
 * One shared disk cache for streaming and downloads.
 *
 * Playing a video goes through [cacheDataSourceFactory]: every byte streamed is saved.
 * A half-watched video keeps its saved part, and the next play only fetches what is missing.
 * Downloads write into the same cache, so "streamed" and "downloaded" are the same file.
 *
 * Nothing is removed automatically ([NoOpCacheEvictor]). The parent deletes from the Storage screen.
 */
class MediaModule(context: Context) {

    val cacheDir: File = File(context.getExternalFilesDir(null) ?: context.filesDir, "media-cache")

    private val databaseProvider = StandaloneDatabaseProvider(context)

    val cache = SimpleCache(cacheDir, NoOpCacheEvictor(), databaseProvider)

    private val httpClient = BrowserHttp.createClient()

    val httpDataSourceFactory: OkHttpDataSource.Factory =
        OkHttpDataSource.Factory(httpClient).setUserAgent(BrowserHttp.USER_AGENT)

    /** Also handles file:// and content:// links. */
    private val upstreamFactory = DefaultDataSource.Factory(context, httpDataSourceFactory)

    val cacheDataSourceFactory: CacheDataSource.Factory = CacheDataSource.Factory()
        .setCache(cache)
        .setUpstreamDataSourceFactory(upstreamFactory)
        .setFlags(CacheDataSource.FLAG_IGNORE_CACHE_ON_ERROR)

    val downloadManager: DownloadManager = DownloadManager(
        context,
        databaseProvider,
        cache,
        httpDataSourceFactory,
        Executors.newFixedThreadPool(2),
    ).apply {
        maxParallelDownloads = 2
    }
}
