package dev.kidstv.shelf.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.tv.material3.Button
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.OutlinedButton
import androidx.tv.material3.Text
import dev.kidstv.shelf.AppContainer
import dev.kidstv.shelf.media.ItemStorage
import dev.kidstv.shelf.media.StorageSnapshot
import dev.kidstv.shelf.ui.formatBytes
import dev.kidstv.shelf.ui.storageDetail
import dev.kidstv.shelf.ui.theme.ShelfColors
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** What is saved on the TV, with delete buttons. */
@Composable
fun StorageScreen(container: AppContainer, onBack: () -> Unit) {
    BackHandler(onBack = onBack)

    val library by container.libraryRepository.library.collectAsStateWithLifecycle()
    val names = remember(library) {
        library.root.allVideos().associate { (path, video) ->
            video.url to (video.title to path.joinToString(" › ").ifEmpty { "Home" })
        }
    }
    var refresh by remember { mutableIntStateOf(0) }
    val snapshot by produceState<StorageSnapshot?>(initialValue = null, names, refresh) {
        while (true) {
            value = runCatching { container.storage.snapshot(names.keys) }.getOrDefault(value)
            delay(1_500)
        }
    }
    val scope = rememberCoroutineScope()
    var confirmAll by remember { mutableStateOf(false) }
    val backFocus = remember { FocusRequester() }
    LaunchedEffect(Unit) {
        delay(50)
        runCatching { backFocus.requestFocus() }
    }

    Column(Modifier.fillMaxSize().padding(horizontal = 48.dp, vertical = 28.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("Storage", style = MaterialTheme.typography.headlineMedium, color = ShelfColors.Ink)
                val s = snapshot
                Text(
                    text = if (s == null) "Checking…" else "Saved videos use ${formatBytes(s.usedBytes)} · ${formatBytes(s.freeBytes)} free on this TV",
                    style = MaterialTheme.typography.titleMedium,
                    color = ShelfColors.Muted,
                )
            }
            Button(onClick = onBack, modifier = Modifier.focusRequester(backFocus)) { Text("Back") }
        }
        Spacer(Modifier.height(20.dp))

        val items = snapshot?.items?.values.orEmpty()
            .filter { it.savedBytes > 0 || it.downloadState != null }
            .sortedByDescending { it.savedBytes }

        if (snapshot != null && items.isEmpty() && (snapshot?.otherBytes ?: 0) == 0L) {
            Text(
                "Nothing is saved yet. Videos are saved while they play, or when you choose \"Download to keep\".",
                color = ShelfColors.Muted,
                style = MaterialTheme.typography.titleMedium,
            )
        }

        LazyColumn(
            verticalArrangement = Arrangement.spacedBy(10.dp),
            contentPadding = PaddingValues(bottom = 24.dp),
        ) {
            items(items, key = { it.url }) { item ->
                val (title, folder) = names[item.url] ?: (item.url to "No longer in the list")
                StorageRow(title = title, folder = folder, item = item) {
                    scope.launch {
                        container.storage.delete(item.url)
                        refresh++
                    }
                }
            }
            val other = snapshot?.otherBytes ?: 0L
            if (other > 0) {
                item(key = "other") {
                    Text(
                        "Other saved data (stream pieces): ${formatBytes(other)}",
                        color = ShelfColors.Muted,
                        modifier = Modifier.padding(vertical = 8.dp),
                    )
                }
            }
            if (items.isNotEmpty() || other > 0) {
                item(key = "all") {
                    OutlinedButton(
                        onClick = {
                            if (confirmAll) {
                                confirmAll = false
                                scope.launch {
                                    container.storage.deleteAll()
                                    refresh++
                                }
                            } else {
                                confirmAll = true
                            }
                        },
                        modifier = Modifier.padding(top = 12.dp),
                    ) {
                        Text(if (confirmAll) "Press again to delete everything" else "Delete all saved videos")
                    }
                }
            }
        }
    }
}

@Composable
private fun StorageRow(title: String, folder: String, item: ItemStorage, onDelete: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(ShelfColors.Surface, RoundedCornerShape(14.dp))
            .padding(horizontal = 20.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(20.dp),
    ) {
        Column(Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                color = ShelfColors.Ink,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = "$folder · ${storageDetail(item)}",
                style = MaterialTheme.typography.bodyMedium,
                color = if (item.isComplete) ShelfColors.Good else ShelfColors.Muted,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        OutlinedButton(onClick = onDelete) { Text("Delete") }
    }
}
