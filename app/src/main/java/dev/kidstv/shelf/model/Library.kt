package dev.kidstv.shelf.model

/** A subtitle file that belongs to one video. */
data class Subtitle(
    val url: String,
    /** Two-letter language code (for example "en"), or null when unknown. */
    val language: String?,
    val label: String,
    /** MIME type string understood by Media3, or null to let the player guess. */
    val mimeType: String?,
)

/** One playable item. The URL is its ID everywhere (cache key, download ID, progress key). */
data class Video(
    val url: String,
    val title: String,
    val subtitles: List<Subtitle> = emptyList(),
    /** Non-null when the link is probably not a video file (for example a YouTube page). */
    val problem: String? = null,
    /** 1-based line number in the list text. */
    val line: Int = 0,
)

data class Folder(
    val name: String,
    val folders: List<Folder> = emptyList(),
    val videos: List<Video> = emptyList(),
) {
    val isEmpty: Boolean get() = folders.isEmpty() && videos.isEmpty()

    fun find(path: List<String>): Folder? {
        var current = this
        for (name in path) {
            current = current.folders.firstOrNull { it.name == name } ?: return null
        }
        return current
    }

    fun countVideos(): Int = videos.size + folders.sumOf { it.countVideos() }

    fun countFolders(): Int = folders.size + folders.sumOf { it.countFolders() }

    /** Every video with the folder path that holds it. */
    fun allVideos(path: List<String> = emptyList()): Sequence<Pair<List<String>, Video>> = sequence {
        videos.forEach { yield(path to it) }
        folders.forEach { yieldAll(it.allVideos(path + it.name)) }
    }
}

/** A line the parser did not use, with a short reason a parent can understand. */
data class LineNote(val line: Int, val text: String, val reason: String)

data class Library(
    val root: Folder,
    val skipped: List<LineNote> = emptyList(),
    val warnings: List<LineNote> = emptyList(),
) {
    val videoCount: Int = root.countVideos()
    val folderCount: Int = root.countFolders()

    fun summary(): String {
        val v = plural(videoCount, "video")
        val f = plural(folderCount, "folder")
        val s = if (skipped.isEmpty()) "" else " · ${plural(skipped.size, "line")} skipped"
        return "$v in $f$s"
    }

    companion object {
        val EMPTY = Library(Folder(""))

        private fun plural(n: Int, word: String) = if (n == 1) "1 $word" else "$n ${word}s"
    }
}
