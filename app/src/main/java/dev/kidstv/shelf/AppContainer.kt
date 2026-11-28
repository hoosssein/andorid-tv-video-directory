package dev.kidstv.shelf

import android.content.Context
import android.util.Log
import dev.kidstv.shelf.data.LibraryRepository
import dev.kidstv.shelf.data.PairingStore
import dev.kidstv.shelf.data.WatchProgressStore
import dev.kidstv.shelf.media.MediaModule
import dev.kidstv.shelf.media.StorageRepository
import dev.kidstv.shelf.server.EditorServer
import fi.iki.elonen.NanoHTTPD
import java.io.File
import java.io.IOException

/** Manual dependency injection. One instance per app process, owned by [ShelfApplication]. */
class AppContainer(context: Context) {

    private val appContext = context.applicationContext

    val libraryRepository = LibraryRepository(File(appContext.filesDir, "list.txt"))
    val watchProgress = WatchProgressStore(appContext)
    val pairing = PairingStore(appContext)
    val media = MediaModule(appContext)
    val storage = StorageRepository(appContext, media)

    /** The running editor server, or null when no port was free. */
    var editorServer: EditorServer? = null
        private set

    fun startEditorServer() {
        if (editorServer?.isAlive == true) return
        for (port in EditorServer.DEFAULT_PORT until EditorServer.DEFAULT_PORT + 10) {
            val server = EditorServer(appContext, libraryRepository, pairing, port)
            try {
                server.start(NanoHTTPD.SOCKET_READ_TIMEOUT, true)
                editorServer = server
                Log.i(TAG, "Editor server running on port $port")
                return
            } catch (e: IOException) {
                Log.w(TAG, "Port $port is busy", e)
            }
        }
    }

    private companion object {
        const val TAG = "AppContainer"
    }
}
