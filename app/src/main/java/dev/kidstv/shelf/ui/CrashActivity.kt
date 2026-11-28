package dev.kidstv.shelf.ui

import android.app.Activity
import android.content.Intent
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.BitmapDrawable
import android.os.Bundle
import android.util.TypedValue
import android.view.Gravity
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.widget.Button
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.core.content.ContextCompat
import com.google.zxing.qrcode.decoder.ErrorCorrectionLevel
import dev.kidstv.shelf.CrashReporter
import dev.kidstv.shelf.R
import dev.kidstv.shelf.ShelfApplication
import dev.kidstv.shelf.ui.components.qrBitmap
import kotlin.system.exitProcess

/**
 * Shows the last crash with a QR code, so a parent can scan it and send it to the developer.
 * Built with plain Android views on purpose: it must work even when the Compose screens crash.
 */
class CrashActivity : Activity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val report = CrashReporter.pending(this) ?: CrashReporter.last(this) ?: "No error details were saved."
        val startedOk = (application as ShelfApplication).containerOrNull != null

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setBackgroundColor(0xFF10142A.toInt())
            setPadding(dp(48), dp(32), dp(48), dp(32))
        }

        val qr = ImageView(this).apply {
            val bitmap = runCatching { qrBitmap(CrashReporter.compact(report), ErrorCorrectionLevel.L) }.getOrNull()
            if (bitmap != null) {
                setImageDrawable(BitmapDrawable(resources, bitmap).apply { setFilterBitmap(false) })
            }
            setBackgroundColor(Color.WHITE)
            setPadding(dp(12), dp(12), dp(12), dp(12))
            scaleType = ImageView.ScaleType.FIT_CENTER
            contentDescription = "QR code with the error details"
        }
        root.addView(qr, LinearLayout.LayoutParams(dp(360), dp(360)).apply { gravity = Gravity.CENTER_VERTICAL })

        val column = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(40), 0, 0, 0)
        }
        column.addView(text("Sorry, the app stopped.", 30f, Color.WHITE, bold = true))
        column.addView(
            text(
                "Scan the code with your phone camera. Then send the text to the developer.\n" +
                    "You can also copy it from the list editor on your phone.",
                18f,
                0xFFAAB2D9.toInt(),
            ),
        )

        val buttons = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(0, dp(16), 0, dp(16))
        }
        val tryAgain = button("Try again") { restartApp() }
        buttons.addView(tryAgain)
        if (startedOk) {
            buttons.addView(button("Close") { CrashReporter.markSeen(this); finish() }, LinearLayout.LayoutParams(WRAP_CONTENT, WRAP_CONTENT).apply { leftMargin = dp(16) })
        }
        column.addView(buttons)

        val details = TextView(this).apply {
            text = report
            setTextColor(0xFFDDE1F5.toInt())
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
            typeface = Typeface.MONOSPACE
            setTextIsSelectable(false)
        }
        val scroll = ScrollView(this).apply {
            isFocusable = true
            setBackgroundColor(0xFF1B2142.toInt())
            setPadding(dp(16), dp(12), dp(16), dp(12))
            addView(details)
        }
        column.addView(scroll, LinearLayout.LayoutParams(MATCH_PARENT, 0, 1f))
        root.addView(column, LinearLayout.LayoutParams(0, MATCH_PARENT, 1f))

        setContentView(root)
        tryAgain.requestFocus()
    }

    /** Clears the error and starts the app in a fresh process. */
    private fun restartApp() {
        CrashReporter.markSeen(this)
        val intent = Intent(this, MainActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
        startActivity(intent)
        finish()
        exitProcess(0)
    }

    private fun text(value: String, sizeSp: Float, color: Int, bold: Boolean = false) = TextView(this).apply {
        text = value
        setTextColor(color)
        setTextSize(TypedValue.COMPLEX_UNIT_SP, sizeSp)
        if (bold) setTypeface(typeface, Typeface.BOLD)
        setPadding(0, 0, 0, dp(10))
    }

    private fun button(label: String, onClick: () -> Unit) = Button(this).apply {
        text = label
        isAllCaps = false
        setTextSize(TypedValue.COMPLEX_UNIT_SP, 18f)
        setBackgroundResource(R.drawable.tv_button)
        setTextColor(ContextCompat.getColorStateList(this@CrashActivity, R.color.tv_button_text))
        setPadding(dp(24), dp(10), dp(24), dp(10))
        setOnClickListener { onClick() }
    }

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density).toInt()
}
