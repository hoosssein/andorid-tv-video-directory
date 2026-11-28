package dev.kidstv.shelf.parser

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ListParserTest {

    @Test
    fun `bare link becomes a video titled from its file name`() {
        val lib = ListParser.parse("https://example.com/videos/Bluey_S01E04.mkv")
        val video = lib.root.videos.single()
        assertEquals("https://example.com/videos/Bluey_S01E04.mkv", video.url)
        assertEquals("Bluey S01E04", video.title)
    }

    @Test
    fun `text on the same line is the title`() {
        val lib = ListParser.parse(
            """
            - Episode 1 – The Puddle  https://example.com/ep1.mp4
            https://example.com/ep2.mp4 | Episode 2
            1. Episode 4: https://example.com/ep4.mp4,
            """.trimIndent(),
        )
        assertEquals(listOf("Episode 1 – The Puddle", "Episode 2", "Episode 4"), lib.root.videos.map { it.title })
        assertEquals("https://example.com/ep4.mp4", lib.root.videos[2].url)
    }

    @Test
    fun `markdown links and angle brackets are cleaned`() {
        val lib = ListParser.parse(
            """
            [Episode 3](https://example.com/ep3.mp4)
            Volcano <https://cdn.site/volcano.webm>.
            **Bold** (https://example.com/a_(1).mp4)
            """.trimIndent(),
        )
        val videos = lib.root.videos
        assertEquals("Episode 3", videos[0].title)
        assertEquals("https://example.com/ep3.mp4", videos[0].url)
        assertEquals("Volcano", videos[1].title)
        assertEquals("https://cdn.site/volcano.webm", videos[1].url)
        assertEquals("https://example.com/a_(1).mp4", videos[2].url)
        assertEquals("Bold", videos[2].title)
    }

    @Test
    fun `title on the line above a bare link is used`() {
        val lib = ListParser.parse(
            """
            The Puddle Episode
            https://example.com/x/download
            """.trimIndent(),
        )
        assertEquals("The Puddle Episode", lib.root.videos.single().title)
        assertTrue(lib.skipped.isEmpty())
    }

    @Test
    fun `headings make nested folders and repeat headings merge`() {
        val lib = ListParser.parse(
            """
            # Cartoons
            ## Short ones
            https://example.com/a.mp4
            # Science
            https://example.com/b.mp4
            # cartoons
            https://example.com/c.mp4
            """.trimIndent(),
        )
        val cartoons = lib.root.folders[0]
        assertEquals("Cartoons", cartoons.name)
        assertEquals("Short ones", cartoons.folders.single().name)
        assertEquals(listOf("https://example.com/a.mp4"), cartoons.folders.single().videos.map { it.url })
        assertEquals(listOf("https://example.com/c.mp4"), cartoons.videos.map { it.url })
        assertEquals("Science", lib.root.folders[1].name)
        assertEquals(3, lib.videoCount)
        assertEquals(3, lib.folderCount)
    }

    @Test
    fun `colon lines bracket lines and path headings are folders`() {
        val lib = ListParser.parse(
            """
            Science:
            https://example.com/s.mp4
            [Music]
            https://example.com/m.mp4
            # Movies / Animals
            https://example.com/lion.mp4
            """.trimIndent(),
        )
        assertEquals(listOf("Science", "Music", "Movies"), lib.root.folders.map { it.name })
        assertNotNull(lib.root.find(listOf("Movies", "Animals")))
        assertEquals("lion", lib.root.find(listOf("Movies", "Animals"))!!.videos.single().title)
    }

    @Test
    fun `subtitles attach to the video above`() {
        val lib = ListParser.parse(
            """
            Episode 3 https://example.com/ep3.mp4
               sub: https://example.com/ep3.en.srt
               subs fa: https://example.com/persian.vtt
            https://example.com/ep3.de.ass
            """.trimIndent(),
        )
        val subs = lib.root.videos.single().subtitles
        assertEquals(3, subs.size)
        assertEquals("en", subs[0].language)
        assertEquals("English", subs[0].label)
        assertEquals("application/x-subrip", subs[0].mimeType)
        assertEquals("fa", subs[1].language)
        assertEquals("text/vtt", subs[1].mimeType)
        assertEquals("de", subs[2].language)
        assertEquals("text/x-ssa", subs[2].mimeType)
    }

    @Test
    fun `video and subtitle on one line`() {
        val lib = ListParser.parse("Ep 5 https://example.com/ep5.mp4 https://example.com/ep5.srt")
        val video = lib.root.videos.single()
        assertEquals("Ep 5", video.title)
        assertEquals(1, video.subtitles.size)
    }

    @Test
    fun `subtitle without a video is a warning`() {
        val lib = ListParser.parse("https://example.com/lonely.srt")
        assertEquals(0, lib.videoCount)
        assertEquals(1, lib.warnings.size)
    }

    @Test
    fun `junk lines are skipped and notes are silent`() {
        val lib = ListParser.parse(
            """
            check this one later!!
            // a private note
            ----
            https://example.com/a.mp4
            """.trimIndent(),
        )
        assertEquals(1, lib.skipped.size)
        assertEquals(1, lib.skipped[0].line)
        assertEquals("1 video in 0 folders · 1 line skipped", lib.summary())
    }

    @Test
    fun `dirty links are repaired`() {
        val lib = ListParser.parse(
            """
            www.example.com/a.mp4
            hxxps://example.com/b.mp4
            https://example.com/c.mp4?x=1&amp;y=2
            """.trimIndent(),
        )
        assertEquals(
            listOf("https://www.example.com/a.mp4", "https://example.com/b.mp4", "https://example.com/c.mp4?x=1&y=2"),
            lib.root.videos.map { it.url },
        )
    }

    @Test
    fun `several links on one line become several videos`() {
        val lib = ListParser.parse("https://e.com/one.mp4, https://e.com/two.mp4")
        assertEquals(listOf("one", "two"), lib.root.videos.map { it.title })
    }

    @Test
    fun `duplicate links in one folder are dropped`() {
        val lib = ListParser.parse("https://e.com/a.mp4\nhttps://e.com/a.mp4")
        assertEquals(1, lib.videoCount)
        assertEquals(1, lib.warnings.size)
    }

    @Test
    fun `share links become direct links`() {
        assertEquals(
            "https://www.dropbox.com/s/abc/movie.mp4?dl=1",
            ListParser.fixShareLink("https://www.dropbox.com/s/abc/movie.mp4?dl=0"),
        )
        assertEquals(
            "https://www.dropbox.com/scl/fi/abc/movie.mp4?rlkey=x&dl=1",
            ListParser.fixShareLink("https://www.dropbox.com/scl/fi/abc/movie.mp4?rlkey=x"),
        )
        assertEquals(
            "https://drive.usercontent.google.com/download?id=1AbCdEfGhIjKlMn&export=download&confirm=t",
            ListParser.fixShareLink("https://drive.google.com/file/d/1AbCdEfGhIjKlMn/view?usp=sharing"),
        )
        assertEquals(
            "https://drive.usercontent.google.com/download?id=1AbCdEfGhIjKlMn&export=download&confirm=t",
            ListParser.fixShareLink("https://drive.google.com/open?id=1AbCdEfGhIjKlMn"),
        )
    }

    @Test
    fun `web pages are flagged and generic names get a host title`() {
        val lib = ListParser.parse(
            """
            https://www.youtube.com/watch?v=abc
            https://drive.google.com/file/d/1AbCdEfGhIjKlMn/view
            """.trimIndent(),
        )
        assertNotNull(lib.root.videos[0].problem)
        assertNull(lib.root.videos[1].problem)
        assertEquals("Video from drive.usercontent.google.com", lib.root.videos[1].title)
    }

    @Test
    fun `image links are skipped`() {
        val lib = ListParser.parse("https://e.com/poster.jpg")
        assertEquals(0, lib.videoCount)
        assertEquals(1, lib.skipped.size)
    }

    @Test
    fun `empty text gives an empty library`() {
        val lib = ListParser.parse("")
        assertTrue(lib.root.isEmpty)
        assertEquals("0 videos in 0 folders", lib.summary())
    }
}
