package dev.kidstv.shelf

import android.app.Application

class ShelfApplication : Application() {

    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        container = AppContainer(this)
        container.startEditorServer()
    }
}
