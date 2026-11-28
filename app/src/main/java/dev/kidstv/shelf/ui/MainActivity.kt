package dev.kidstv.shelf.ui

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.kidstv.shelf.AppContainer
import dev.kidstv.shelf.CrashReporter
import dev.kidstv.shelf.ShelfApplication
import dev.kidstv.shelf.ui.screens.LibraryScreen
import dev.kidstv.shelf.ui.screens.PairingScreen
import dev.kidstv.shelf.ui.screens.StorageScreen
import dev.kidstv.shelf.ui.theme.ShelfColors
import dev.kidstv.shelf.ui.theme.ShelfTheme

class MainActivity : ComponentActivity() {

    private val app: ShelfApplication get() = application as ShelfApplication

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val container = app.containerOrNull
        // The app crashed last time, or could not start now: show the error first.
        if (container == null || CrashReporter.pending(this) != null) {
            startActivity(Intent(this, CrashActivity::class.java))
            finish()
            return
        }
        setContent {
            ShelfTheme {
                ShelfRoot(container)
            }
        }
    }

    override fun onStart() {
        super.onStart()
        // The system may stop the server while the app is in the background.
        app.containerOrNull?.startEditorServerInBackground()
    }
}

private enum class Screen { Library, Pairing, Storage }

@Composable
private fun ShelfRoot(container: AppContainer) {
    val library by container.libraryRepository.library.collectAsStateWithLifecycle()
    var screen by remember { mutableStateOf(Screen.Library) }
    var path by remember { mutableStateOf(emptyList<String>()) }

    // If the parent removed the open folder, go back to the top.
    LaunchedEffect(library) {
        if (library.root.find(path) == null) path = emptyList()
    }

    Box(Modifier.fillMaxSize().background(ShelfColors.Background)) {
        when {
            screen == Screen.Pairing || (screen == Screen.Library && library.root.isEmpty) ->
                PairingScreen(
                    container = container,
                    firstRun = library.root.isEmpty,
                    onDone = { screen = Screen.Library },
                )
            screen == Screen.Storage -> StorageScreen(container = container, onBack = { screen = Screen.Library })
            else -> LibraryScreen(
                container = container,
                library = library,
                path = path,
                onOpenFolder = { name -> path = path + name },
                onUp = { path = path.dropLast(1) },
                onEditList = { screen = Screen.Pairing },
                onOpenStorage = { screen = Screen.Storage },
            )
        }
    }
}
