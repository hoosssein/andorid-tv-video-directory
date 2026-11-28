package dev.kidstv.shelf.server

import android.content.Context
import android.util.Log
import dev.kidstv.shelf.CrashReporter
import dev.kidstv.shelf.data.LibraryRepository
import dev.kidstv.shelf.data.PairingStore
import dev.kidstv.shelf.model.Folder
import dev.kidstv.shelf.model.Library
import dev.kidstv.shelf.model.LineNote
import dev.kidstv.shelf.parser.ListParser
import fi.iki.elonen.NanoHTTPD
import fi.iki.elonen.NanoHTTPD.IHTTPSession
import fi.iki.elonen.NanoHTTPD.Method
import fi.iki.elonen.NanoHTTPD.Response
import org.json.JSONArray
import org.json.JSONObject
import java.io.DataInputStream
import java.security.MessageDigest

/**
 * Tiny web server on the TV. The phone opens it from the QR code and edits the list.
 *
 * Routes:
 * - `GET  /`             editor page (assets/editor/index.html)
 * - `POST /api/pair`     {code} → {token}. For people who type the address instead of scanning.
 * - `GET  /api/list`     → {text, savedAt, result}
 * - `PUT  /api/list`     body = list text → {savedAt, result}
 * - `POST /api/preview`  body = list text → {result}, without saving
 * - `GET  /api/crash`    → {report} (the last crash, or null)
 * - `DELETE /api/crash`  clears the saved crash
 *
 * Every API route except `/api/pair` needs the `X-Shelf-Token` header.
 */
class EditorServer(
    private val context: Context,
    private val repository: LibraryRepository,
    private val pairing: PairingStore,
    port: Int,
) : NanoHTTPD(port) {

    private val failedPairs = ArrayDeque<Long>()

    override fun serve(session: IHTTPSession): Response = try {
        route(session)
    } catch (e: IllegalArgumentException) {
        json(Response.Status.BAD_REQUEST, JSONObject().put("error", e.message ?: "Bad request"))
    } catch (e: Exception) {
        Log.e(TAG, "Request failed", e)
        json(Response.Status.INTERNAL_ERROR, JSONObject().put("error", "Something went wrong on the TV."))
    }

    private fun route(session: IHTTPSession): Response {
        val method = session.method
        return when (session.uri) {
            "/", "/index.html" -> if (method == Method.GET) editorPage() else notFound()
            "/api/pair" -> if (method == Method.POST) pair(session) else notFound()
            "/api/list" -> when (method) {
                Method.GET -> authorized(session) { getList() }
                Method.PUT, Method.POST -> authorized(session) { saveList(session) }
                else -> notFound()
            }
            "/api/preview" -> if (method == Method.POST) authorized(session) { preview(session) } else notFound()
            "/api/crash" -> when (method) {
                Method.GET -> authorized(session) {
                    json(Response.Status.OK, JSONObject().put("report", CrashReporter.last(context) ?: JSONObject.NULL))
                }
                Method.DELETE -> authorized(session) {
                    CrashReporter.clearAll(context)
                    json(Response.Status.OK, JSONObject().put("report", JSONObject.NULL))
                }
                else -> notFound()
            }
            else -> notFound()
        }
    }

    private fun editorPage(): Response {
        val html = context.assets.open("editor/index.html").use { it.readBytes().toString(Charsets.UTF_8) }
        return newFixedLengthResponse(Response.Status.OK, "text/html; charset=utf-8", html).apply {
            addHeader("Cache-Control", "no-store")
            addHeader("X-Content-Type-Options", "nosniff")
            addHeader("Referrer-Policy", "no-referrer")
        }
    }

    private fun pair(session: IHTTPSession): Response {
        val now = System.currentTimeMillis()
        synchronized(failedPairs) {
            while (failedPairs.isNotEmpty() && now - failedPairs.first() > PAIR_WINDOW_MS) failedPairs.removeFirst()
            if (failedPairs.size >= MAX_FAILED_PAIRS) {
                return json(Response.Status.TOO_MANY_REQUESTS, JSONObject().put("error", "Too many wrong codes. Wait a few minutes."))
            }
        }
        val body = readBody(session)
        val code = runCatching { JSONObject(body).optString("code") }.getOrDefault("").filter { it.isDigit() }
        val secrets = pairing.secrets.value
        return if (code.isNotEmpty() && constantTimeEquals(code, secrets.code)) {
            json(Response.Status.OK, JSONObject().put("token", secrets.token))
        } else {
            synchronized(failedPairs) { failedPairs.addLast(now) }
            json(Response.Status.UNAUTHORIZED, JSONObject().put("error", "Wrong code. Check the code on the TV."))
        }
    }

    private fun getList(): Response {
        val text = repository.text.value
        return json(
            Response.Status.OK,
            JSONObject()
                .put("text", text)
                .put("savedAt", repository.savedAt.value)
                .put("result", libraryJson(repository.library.value)),
        )
    }

    private fun saveList(session: IHTTPSession): Response {
        val library = repository.save(readBody(session))
        return json(
            Response.Status.OK,
            JSONObject().put("savedAt", repository.savedAt.value).put("result", libraryJson(library)),
        )
    }

    private fun preview(session: IHTTPSession): Response =
        json(Response.Status.OK, JSONObject().put("result", libraryJson(ListParser.parse(readBody(session)))))

    private inline fun authorized(session: IHTTPSession, block: () -> Response): Response {
        val token = session.headers["x-shelf-token"].orEmpty()
        return if (token.isNotEmpty() && constantTimeEquals(token, pairing.secrets.value.token)) {
            block()
        } else {
            json(Response.Status.UNAUTHORIZED, JSONObject().put("error", "This phone is not paired. Scan the QR code on the TV."))
        }
    }

    private fun readBody(session: IHTTPSession): String {
        val length = session.headers["content-length"]?.toIntOrNull() ?: 0
        require(length in 0..MAX_BODY_BYTES) { "The list is too large." }
        val bytes = ByteArray(length)
        DataInputStream(session.inputStream).readFully(bytes)
        return bytes.toString(Charsets.UTF_8)
    }

    private fun libraryJson(library: Library): JSONObject = JSONObject()
        .put("summary", library.summary())
        .put("videos", library.videoCount)
        .put("folders", library.folderCount)
        .put("tree", folderJson(library.root))
        .put("skipped", notesJson(library.skipped))
        .put("warnings", notesJson(library.warnings))

    private fun folderJson(folder: Folder): JSONObject {
        val videos = JSONArray()
        folder.videos.forEach { v ->
            videos.put(
                JSONObject()
                    .put("title", v.title)
                    .put("url", v.url)
                    .put("line", v.line)
                    .put("subtitles", JSONArray(v.subtitles.map { it.label }))
                    .put("problem", v.problem ?: JSONObject.NULL),
            )
        }
        return JSONObject()
            .put("name", folder.name)
            .put("videos", videos)
            .put("folders", JSONArray(folder.folders.map { folderJson(it) }))
    }

    private fun notesJson(notes: List<LineNote>) = JSONArray(
        notes.map { JSONObject().put("line", it.line).put("text", it.text).put("reason", it.reason) },
    )

    private fun json(status: Response.Status, body: JSONObject): Response =
        newFixedLengthResponse(status, "application/json; charset=utf-8", body.toString()).apply {
            addHeader("Cache-Control", "no-store")
        }

    private fun notFound(): Response = json(Response.Status.NOT_FOUND, JSONObject().put("error", "Not found"))

    private fun constantTimeEquals(a: String, b: String): Boolean =
        MessageDigest.isEqual(a.toByteArray(), b.toByteArray())

    companion object {
        private const val TAG = "EditorServer"
        const val DEFAULT_PORT = 8765
        private const val MAX_BODY_BYTES = 2_000_000
        private const val MAX_FAILED_PAIRS = 5
        private const val PAIR_WINDOW_MS = 5 * 60_000L
    }
}
