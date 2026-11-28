package dev.kidstv.shelf

import android.app.Application
import android.util.Log

class ShelfApplication : Application() {

    /** Null when the app could not start. Then [startupError] says why and the error screen is shown. */
    var containerOrNull: AppContainer? = null
        private set

    var startupError: Throwable? = null
        private set

    val container: AppContainer
        get() = containerOrNull ?: throw IllegalStateException("The app did not start correctly", startupError)

    override fun onCreate() {
        super.onCreate()
        CrashReporter.install(this)
        try {
            containerOrNull = AppContainer(this).also { it.startEditorServerInBackground() }
        } catch (t: Throwable) {
            Log.e("ShelfApplication", "Startup failed", t)
            startupError = t
            CrashReporter.save(this, t, "Crash while the app was starting")
        }
    }
}
