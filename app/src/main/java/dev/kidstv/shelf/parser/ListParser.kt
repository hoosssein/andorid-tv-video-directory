package dev.kidstv.shelf.parser

import dev.kidstv.shelf.model.Folder
import dev.kidstv.shelf.model.Library
import dev.kidstv.shelf.model.LineNote
import dev.kidstv.shelf.model.Subtitle
import dev.kidstv.shelf.model.Video
import java.net.URLDecoder
import java.util.Locale

/**
 * Turns a messy, hand-written list into a [Library].
 *
 * Rules (keep README.md and the editor help text in sync):
 * - Any line with a link becomes a video. Text on the same line is the title.
 * - A text line right above a bare link is used as that link's title.
 * - `# Name` is a folder, `## Name` a sub-folder. `Name:` and `[Name]` work like `# Name`.
 *   `# A / B` creates the path A → B.
 * - Links ending in .srt/.vtt/.ass/.ssa/.ttml, or lines starting with `sub:`, are subtitles
 *   for the video above.
 * - Lines starting with `//` are notes and are ignored silently.
 *
 * Pure Kotlin: no Android classes, so it runs in JVM unit tests.
 */
object ListParser {

    const val MAX_TITLE_LENGTH = 120

    private val URL_REGEX = Regex("""(?i)(?:(?:https?|hxxps?)://|www\.)[^\s<>"'`|]+""")
    private val HEADING_REGEX = Regex("""^(#{1,6})\s*(.*?)\s*#*$""")
    private val BRACKET_FOLDER_REGEX = Regex("""^\[([^\[\]]{1,80})]$""")
    private val COLON_FOLDER_REGEX = Regex("""^(?:[-*+•]\s*)?([^:]{1,60}?)\s*:$""")
    private val PATH_SPLIT_REGEX = Regex("""\s+[/>»]\s+""")
    private val DECORATION_REGEX = Regex("""^([-=*_~#])\1{2,}$""")
    private val SUB_PREFIX_REGEX =
        Regex("""^(?:[-*+•]\s*)?(subtitles|subtitle|subs|sub|captions|caption|cc)(?:[\s_-]*([a-z]{2,3}))?\s*[:=]\s*""", RegexOption.IGNORE_CASE)
    private val BULLET_REGEX = Regex("""^\s*(?:[-*+•·>]+|\d{1,3}[.)]|\[[ xX]?])\s+""")
    private val EMPTY_BRACKETS_REGEX = Regex("""<\s*>|\(\s*\)|\[\s*]|\{\s*}""")
    private val MD_LINK_REGEX = Regex("""\[([^\]]*)]\(\s*\)""")
    private val WHITESPACE_REGEX = Regex("""\s+""")
    private val INVISIBLE_REGEX = Regex("[\u200B-\u200D\uFEFF\u2060]")
    private val DRIVE_FILE_REGEX = Regex("""drive\.google\.com/file/d/([A-Za-z0-9_-]{10,})""")
    private val DRIVE_ID_REGEX = Regex("""drive\.google\.com/(?:open|uc)\?(?:.*&)?id=([A-Za-z0-9_-]{10,})""")

    private val SUBTITLE_TYPES = mapOf(
        "srt" to "application/x-subrip",
        "vtt" to "text/vtt",
        "webvtt" to "text/vtt",
        "ass" to "text/x-ssa",
        "ssa" to "text/x-ssa",
        "ttml" to "application/ttml+xml",
        "dfxp" to "application/ttml+xml",
    )
    private val IMAGE_EXTENSIONS = setOf("jpg", "jpeg", "png", "gif", "webp", "bmp", "svg", "avif")
    private val VIDEO_EXTENSIONS =
        setOf("mp4", "m4v", "mkv", "webm", "mov", "avi", "ts", "m3u8", "mpd", "3gp", "flv", "ogv", "mp3", "m4a", "aac", "ogg", "opus", "wav", "flac")
    private val WEB_PAGE_HOSTS = listOf(
        "youtube.com", "youtu.be", "vimeo.com", "facebook.com", "fb.watch", "instagram.com",
        "tiktok.com", "twitch.tv", "dailymotion.com", "aparat.com",
    )
    private val GENERIC_FILE_NAMES = setOf("download", "view", "uc", "watch", "index", "video", "file", "raw", "")

    /** Language tokens we accept in file names like `ep3.en.srt`. Value is the two-letter code. */
    private val LANGUAGE_CODES = mapOf(
        "en" to "en", "eng" to "en", "fr" to "fr", "fra" to "fr", "fre" to "fr",
        "de" to "de", "deu" to "de", "ger" to "de", "es" to "es", "spa" to "es",
        "it" to "it", "ita" to "it", "pt" to "pt", "por" to "pt", "nl" to "nl", "nld" to "nl", "dut" to "nl",
        "ru" to "ru", "rus" to "ru", "ar" to "ar", "ara" to "ar", "fa" to "fa", "per" to "fa", "fas" to "fa",
        "tr" to "tr", "tur" to "tr", "zh" to "zh", "chi" to "zh", "zho" to "zh", "ja" to "ja", "jpn" to "ja",
        "ko" to "ko", "kor" to "ko", "hi" to "hi", "hin" to "hi", "sv" to "sv", "swe" to "sv",
        "nb" to "nb", "nor" to "nb", "da" to "da", "dan" to "da", "fi" to "fi", "fin" to "fi",
        "pl" to "pl", "pol" to "pl", "he" to "he", "heb" to "he", "id" to "id", "ind" to "id",
        "uk" to "uk", "ukr" to "uk", "el" to "el", "ell" to "el", "gre" to "el", "ur" to "ur", "urd" to "ur",
    )

    private class MutableFolder(val name: String) {
        val folders = mutableListOf<MutableFolder>()
        val videos = mutableListOf<MutableVideo>()

        fun child(name: String): MutableFolder =
            folders.firstOrNull { it.name.equals(name, ignoreCase = true) }
                ?: MutableFolder(name).also { folders += it }

        fun freeze(): Folder = Folder(name, folders.map { it.freeze() }, videos.map { it.freeze() })
    }

    private class MutableVideo(val url: String, var title: String, val problem: String?, val line: Int) {
        val subtitles = mutableListOf<Subtitle>()
        fun freeze() = Video(url, title, subtitles.toList(), problem, line)
    }

    private data class FoundUrl(val raw: String, val url: String)

    private enum class Kind { VIDEO, SUBTITLE, IMAGE }

    fun parse(text: String): Library {
        val root = MutableFolder("")
        val stack = mutableListOf<MutableFolder>()
        val skipped = mutableListOf<LineNote>()
        val warnings = mutableListOf<LineNote>()
        var lastVideo: MutableVideo? = null
        // A plain text line that may be the title of a bare link on the next line.
        var pendingTitle: LineNote? = null

        text.lines().forEachIndexed { index, rawLine ->
            val lineNo = index + 1
            val line = normalize(rawLine)
            val previousPending = pendingTitle
            pendingTitle = null

            if (line.isEmpty() || line.startsWith("```") || line.startsWith("//") || line.startsWith("<!--")) {
                return@forEachIndexed
            }

            val urls = findUrls(line)
            if (urls.isEmpty()) {
                val heading = folderHeading(line)
                when {
                    heading != null -> {
                        val (level, names) = heading
                        while (stack.size > level - 1) stack.removeAt(stack.lastIndex)
                        for (name in names) {
                            val parent = stack.lastOrNull() ?: root
                            stack += parent.child(name)
                        }
                        lastVideo = null
                    }
                    DECORATION_REGEX.matches(line) -> Unit
                    else -> {
                        val note = LineNote(lineNo, line.take(MAX_TITLE_LENGTH), "No link on this line")
                        skipped += note
                        pendingTitle = note
                    }
                }
                return@forEachIndexed
            }

            val subPrefix = SUB_PREFIX_REGEX.find(line)
            val forcedSubtitle = subPrefix != null
            val prefixLanguage = subPrefix?.groupValues?.get(2)?.lowercase()?.let { LANGUAGE_CODES[it] }
            val lineWithoutPrefix = if (subPrefix != null) line.substring(subPrefix.range.last + 1) else line
            val leftoverText = cleanTitle(removeUrls(lineWithoutPrefix, urls))

            val kinds = urls.map { if (forcedSubtitle) Kind.SUBTITLE else classify(it.url) }
            val videoCount = kinds.count { it == Kind.VIDEO }

            urls.forEachIndexed { i, found ->
                when (kinds[i]) {
                    Kind.SUBTITLE -> {
                        val target = lastVideo
                        if (target == null) {
                            warnings += LineNote(lineNo, found.url, "Subtitle has no video above it")
                        } else {
                            val language = prefixLanguage ?: languageFromFileName(found.url)
                            val label = leftoverText.takeIf { it.isNotEmpty() && videoCount == 0 }
                                ?: language?.let { displayLanguage(it) }
                                ?: "Subtitles ${target.subtitles.size + 1}"
                            target.subtitles += Subtitle(found.url, language, label, mimeTypeFor(found.url))
                        }
                    }
                    Kind.IMAGE -> skipped += LineNote(lineNo, found.url, "Image links are not used yet")
                    Kind.VIDEO -> {
                        val url = fixShareLink(found.url)
                        val folder = stack.lastOrNull() ?: root
                        if (folder.videos.any { it.url == url }) {
                            warnings += LineNote(lineNo, url, "Same link twice in one folder")
                            return@forEachIndexed
                        }
                        var title = if (videoCount == 1) leftoverText else ""
                        if (title.isEmpty() && videoCount == 1 && previousPending != null && previousPending.line == lineNo - 1) {
                            title = cleanTitle(previousPending.text)
                            skipped.remove(previousPending)
                        }
                        if (title.isEmpty()) title = titleFromUrl(url)
                        val video = MutableVideo(url, title.take(MAX_TITLE_LENGTH), webPageProblem(url), lineNo)
                        folder.videos += video
                        lastVideo = video
                    }
                }
            }
        }

        return Library(root.freeze(), skipped.toList(), warnings.toList())
    }

    private fun normalize(raw: String): String =
        raw.replace(INVISIBLE_REGEX, "")
            .replace(' ', ' ')
            .replace("&amp;", "&")
            .trim()

    private fun findUrls(line: String): List<FoundUrl> =
        URL_REGEX.findAll(line).mapNotNull { match ->
            val trimmed = trimTrailing(match.value)
            if (trimmed.length < 8) return@mapNotNull null
            val url = when {
                trimmed.startsWith("hxxp", ignoreCase = true) -> "http" + trimmed.substring(4)
                trimmed.startsWith("www.", ignoreCase = true) -> "https://$trimmed"
                else -> trimmed
            }
            FoundUrl(trimmed, url)
        }.toList()

    private fun trimTrailing(value: String): String {
        var s = value
        while (s.isNotEmpty()) {
            val c = s.last()
            val remove = when (c) {
                ')' -> s.count { it == '(' } < s.count { it == ')' }
                ']' -> s.count { it == '[' } < s.count { it == ']' }
                '.', ',', ';', ':', '!', '?', '}', '>', '\'', '"', '*', '»', '”', '’' -> true
                else -> false
            }
            if (!remove) break
            s = s.dropLast(1)
        }
        return s
    }

    private fun removeUrls(line: String, urls: List<FoundUrl>): String {
        var s = line
        urls.forEach { s = s.replaceFirst(it.raw, " ") }
        return s
    }

    private fun cleanTitle(text: String): String {
        var s = MD_LINK_REGEX.replace(text, "$1")
        s = EMPTY_BRACKETS_REGEX.replace(s, " ")
        s = BULLET_REGEX.replace(s, "")
        s = s.replace("**", "")
        var previous: String
        do {
            previous = s
            s = s.trim().trim('|', '-', '–', '—', ':', ',', ';', '•', '=', '>', '*', '~', '.').trim()
        } while (s != previous)
        return WHITESPACE_REGEX.replace(s, " ")
    }

    private fun folderHeading(line: String): Pair<Int, List<String>>? {
        val (level, rawName) = HEADING_REGEX.matchEntire(line)?.let { it.groupValues[1].length to it.groupValues[2] }
            ?: BRACKET_FOLDER_REGEX.matchEntire(line)?.let { 1 to it.groupValues[1] }
            ?: COLON_FOLDER_REGEX.matchEntire(line)?.let { 1 to it.groupValues[1] }
            ?: return null
        val names = rawName.split(PATH_SPLIT_REGEX)
            .map { it.trim().trim('*', '_', ':').trim() }
            .filter { it.isNotEmpty() }
        return if (names.isEmpty()) null else level to names
    }

    private fun extensionOf(url: String): String {
        val path = url.substringBefore('#').substringBefore('?').trimEnd('/')
        val last = path.substringAfterLast('/')
        return if ('.' in last) last.substringAfterLast('.').lowercase() else ""
    }

    private fun classify(url: String): Kind {
        val ext = extensionOf(url)
        return when (ext) {
            in SUBTITLE_TYPES -> Kind.SUBTITLE
            in IMAGE_EXTENSIONS -> Kind.IMAGE
            else -> Kind.VIDEO
        }
    }

    private fun mimeTypeFor(url: String): String? = SUBTITLE_TYPES[extensionOf(url)]

    private fun languageFromFileName(url: String): String? {
        val name = url.substringBefore('#').substringBefore('?').substringAfterLast('/')
            .substringBeforeLast('.').lowercase()
        val token = name.split('.', '_', '-', ' ').lastOrNull() ?: return null
        return LANGUAGE_CODES[token]
    }

    private fun displayLanguage(code: String): String =
        Locale.forLanguageTag(code).getDisplayLanguage(Locale.ENGLISH).ifEmpty { code }

    private fun hostOf(url: String): String =
        url.substringAfter("://").substringBefore('/').substringBefore('?').substringBefore('#')
            .substringAfterLast('@').substringBefore(':').lowercase()

    /** Turns common "share" links into direct download links. */
    fun fixShareLink(url: String): String {
        val host = hostOf(url)
        if (host == "dropbox.com" || host.endsWith(".dropbox.com")) {
            return when {
                Regex("""([?&])dl=0""").containsMatchIn(url) -> url.replace(Regex("""([?&])dl=0"""), "$1dl=1")
                Regex("""[?&](dl|raw)=1""").containsMatchIn(url) -> url
                '?' in url -> "$url&dl=1"
                else -> "$url?dl=1"
            }
        }
        val driveId = DRIVE_FILE_REGEX.find(url)?.groupValues?.get(1) ?: DRIVE_ID_REGEX.find(url)?.groupValues?.get(1)
        if (driveId != null) {
            return "https://drive.usercontent.google.com/download?id=$driveId&export=download&confirm=t"
        }
        return url
    }

    private fun webPageProblem(url: String): String? {
        if (extensionOf(url) in VIDEO_EXTENSIONS) return null
        val host = hostOf(url)
        val isPage = WEB_PAGE_HOSTS.any { host == it || host.endsWith(".$it") }
        return if (isPage) "This is a web page, not a video file. The app can't play it." else null
    }

    fun titleFromUrl(url: String): String {
        val path = url.substringBefore('#').substringBefore('?').trimEnd('/')
        var name = if (path.count { it == '/' } > 2) path.substringAfterLast('/') else ""
        name = try {
            URLDecoder.decode(name.replace("+", "%2B"), "UTF-8")
        } catch (e: IllegalArgumentException) {
            name
        }
        if ('.' in name && name.substringAfterLast('.').length in 1..5) name = name.substringBeforeLast('.')
        name = WHITESPACE_REGEX.replace(name.replace('_', ' ').replace('.', ' ').replace('+', ' '), " ").trim()
        if (name.lowercase() in GENERIC_FILE_NAMES) {
            name = "Video from ${hostOf(url).removePrefix("www.")}"
        }
        return name
    }
}
