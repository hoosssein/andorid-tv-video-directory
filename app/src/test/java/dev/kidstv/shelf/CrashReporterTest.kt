package dev.kidstv.shelf

import com.google.zxing.BarcodeFormat
import com.google.zxing.EncodeHintType
import com.google.zxing.qrcode.QRCodeWriter
import com.google.zxing.qrcode.decoder.ErrorCorrectionLevel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class CrashReporterTest {

    private val longReport = buildString {
        appendLine("Kids TV Shelf 0.0.2")
        appendLine("Device: Acme TV · Android 9 (API 28)")
        appendLine("Time: 2026-11-28 18:00:00")
        appendLine("Crash in thread \"main\"")
        appendLine("java.lang.IllegalStateException: Something broke")
        repeat(60) { appendLine("\tat dev.kidstv.shelf.ui.Screen.render(Screen.kt:$it)") }
        appendLine("Caused by: java.io.IOException: Disk full")
        repeat(60) { appendLine("\tat androidx.media3.datasource.cache.SimpleCache.init(SimpleCache.java:$it)") }
        appendLine("\t... 40 more")
    }

    @Test
    fun `short reports are kept as they are`() {
        assertEquals("short", CrashReporter.compact("short"))
    }

    @Test
    fun `long reports keep the header and every cause but fewer frames`() {
        val compact = CrashReporter.compact(longReport)
        assertTrue(compact.length <= CrashReporter.QR_LIMIT)
        assertTrue(compact.startsWith("Kids TV Shelf 0.0.2"))
        assertTrue("Caused by: java.io.IOException: Disk full" in compact)
        assertEquals(12, compact.lines().count { it.trim().startsWith("at ") })
    }

    @Test
    fun `the compact report fits in a QR code`() {
        val hints = mapOf(EncodeHintType.ERROR_CORRECTION to ErrorCorrectionLevel.L, EncodeHintType.CHARACTER_SET to "UTF-8")
        val matrix = QRCodeWriter().encode(CrashReporter.compact(longReport), BarcodeFormat.QR_CODE, 0, 0, hints)
        assertTrue("QR is too dense: ${matrix.width} modules", matrix.width <= 150)
    }
}
