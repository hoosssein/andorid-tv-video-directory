package dev.kidstv.shelf.data

import dev.kidstv.shelf.model.Library
import dev.kidstv.shelf.parser.ListParser
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.io.File

/**
 * Stores the parent's list text in a file on the TV and keeps the parsed [Library] in memory.
 * Saving from the phone editor updates [library] at once, so the TV screen refreshes live.
 */
class LibraryRepository(private val file: File) {

    private val lock = Any()
    private val _text = MutableStateFlow("")
    private val _library = MutableStateFlow(Library.EMPTY)
    private val _savedAt = MutableStateFlow(0L)

    val text: StateFlow<String> = _text.asStateFlow()
    val library: StateFlow<Library> = _library.asStateFlow()
    val savedAt: StateFlow<Long> = _savedAt.asStateFlow()

    init {
        val stored = runCatching { if (file.exists()) file.readText() else "" }.getOrDefault("")
        _text.value = stored
        _library.value = ListParser.parse(stored)
        _savedAt.value = if (file.exists()) file.lastModified() else 0L
    }

    /** Saves the text and returns the parsed result. Throws if the text is too large. */
    fun save(newText: String): Library {
        require(newText.length <= MAX_CHARS) { "The list is too long (max $MAX_CHARS characters)." }
        synchronized(lock) {
            file.parentFile?.mkdirs()
            val tmp = File(file.parentFile, file.name + ".tmp")
            tmp.writeText(newText)
            if (!tmp.renameTo(file)) {
                file.writeText(newText)
                tmp.delete()
            }
            val parsed = ListParser.parse(newText)
            _text.value = newText
            _library.value = parsed
            _savedAt.value = System.currentTimeMillis()
            return parsed
        }
    }

    companion object {
        const val MAX_CHARS = 500_000
    }
}
