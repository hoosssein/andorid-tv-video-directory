package dev.kidstv.shelf.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Warning
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.tv.material3.Border
import androidx.tv.material3.Button
import androidx.tv.material3.Card
import androidx.tv.material3.CardDefaults
import androidx.tv.material3.ExperimentalTvMaterial3Api
import androidx.tv.material3.Icon
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.OutlinedButton
import androidx.tv.material3.Text
import dev.kidstv.shelf.AppContainer
import dev.kidstv.shelf.data.WatchProgressStore
import dev.kidstv.shelf.media.ItemStorage
import dev.kidstv.shelf.model.Folder
import dev.kidstv.shelf.model.Library
import dev.kidstv.shelf.model.Video
import dev.kidstv.shelf.ui.player.PlayerActivity
import dev.kidstv.shelf.ui.storageBadge
import dev.kidstv.shelf.ui.storageDetail
import dev.kidstv.shelf.ui.theme.ShelfColors
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private val TileShape = RoundedCornerShape(18.dp)

/** Folders and videos of one folder, as big tiles. */
@Composable
fun LibraryScreen(
    container: AppContainer,
    library: Library,
    path: List<String>,
    onOpenFolder: (String) -> Unit,
    onUp: () -> Unit,
    onEditList: () -> Unit,
    onOpenStorage: () -> Unit,
) {
    BackHandler(enabled = path.isNotEmpty(), onBack = onUp)

    val folder = library.root.find(path) ?: library.root
    val context = LocalContext.current
    val progressVersion by container.watchProgress.version.collectAsStateWithLifecycle()
    val urls = remember(library) { library.root.allVideos().map { it.second.url }.toSet() }
    val storage by produceState(initialValue = emptyMap<String, ItemStorage>(), urls) {
        while (true) {
            value = runCatching { container.storage.snapshot(urls).items }.getOrDefault(value)
            delay(2_000)
        }
    }
    var menuFor by remember { mutableStateOf<Video?>(null) }
    val firstTileFocus = remember { FocusRequester() }

    LaunchedEffect(path) {
        delay(80)
        runCatching { firstTileFocus.requestFocus() }
    }

    fun play(index: Int) {
        context.startActivity(PlayerActivity.intent(context, path, index))
    }

    Column(Modifier.fillMaxSize().padding(horizontal = 48.dp, vertical = 28.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("Kids TV Shelf", style = MaterialTheme.typography.headlineMedium, color = ShelfColors.Ink)
                Text(
                    text = (listOf("Home") + path).joinToString("  ›  "),
                    style = MaterialTheme.typography.titleMedium,
                    color = ShelfColors.Muted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                OutlinedButton(onClick = onEditList) {
                    Icon(Icons.Filled.Edit, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text("Edit list")
                }
                OutlinedButton(onClick = onOpenStorage) {
                    Icon(Icons.Filled.Settings, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text("Storage")
                }
            }
        }

        Spacer(Modifier.height(12.dp))

        if (folder.isEmpty) {
            Text("This folder is empty.", color = ShelfColors.Muted, style = MaterialTheme.typography.titleLarge)
        }

        LazyVerticalGrid(
            columns = GridCells.Adaptive(minSize = 230.dp),
            contentPadding = PaddingValues(vertical = 16.dp, horizontal = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(24.dp),
            verticalArrangement = Arrangement.spacedBy(24.dp),
            modifier = Modifier.fillMaxSize(),
        ) {
            if (path.isNotEmpty()) {
                item(key = "up") {
                    BackTile(onClick = onUp, modifier = Modifier.focusRequester(firstTileFocus))
                }
            }
            items(folder.folders, key = { "f:" + it.name }) { child ->
                val isFirst = path.isEmpty() && child == folder.folders.first()
                FolderTile(
                    folder = child,
                    onClick = { onOpenFolder(child.name) },
                    modifier = if (isFirst) Modifier.focusRequester(firstTileFocus) else Modifier,
                )
            }
            itemsIndexed(folder.videos, key = { _, v -> "v:" + v.url }) { index, video ->
                val isFirst = path.isEmpty() && folder.folders.isEmpty() && index == 0
                // Read progress again whenever it changes.
                val progress = remember(video.url, progressVersion) { container.watchProgress.get(video.url) }
                VideoTile(
                    video = video,
                    storage = storage[video.url],
                    progress = progress,
                    onClick = { if (video.problem != null) menuFor = video else play(index) },
                    onLongClick = { menuFor = video },
                    modifier = if (isFirst) Modifier.focusRequester(firstTileFocus) else Modifier,
                )
            }
        }
    }

    menuFor?.let { video ->
        VideoMenu(
            container = container,
            video = video,
            storage = storage[video.url],
            onPlay = {
                menuFor = null
                play(folder.videos.indexOf(video).coerceAtLeast(0))
            },
            onDismiss = { menuFor = null },
        )
    }
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun ShelfCard(
    color: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    onLongClick: (() -> Unit)? = null,
    content: @Composable BoxScope.() -> Unit,
) {
    Card(
        onClick = onClick,
        onLongClick = onLongClick,
        modifier = modifier.fillMaxWidth().aspectRatio(16f / 10f),
        shape = CardDefaults.shape(shape = TileShape),
        colors = CardDefaults.colors(containerColor = color, focusedContainerColor = color),
        border = CardDefaults.border(
            focusedBorder = Border(border = BorderStroke(4.dp, ShelfColors.Accent), shape = TileShape),
        ),
    ) {
        Box(Modifier.fillMaxSize()) { content() }
    }
}

@Composable
private fun BackTile(onClick: () -> Unit, modifier: Modifier = Modifier) {
    ShelfCard(color = ShelfColors.SurfaceHigh, onClick = onClick, modifier = modifier) {
        Column(
            modifier = Modifier.fillMaxSize(),
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = null, tint = ShelfColors.Ink, modifier = Modifier.size(48.dp))
            Text("Back", style = MaterialTheme.typography.titleLarge, color = ShelfColors.Ink)
        }
    }
}

@Composable
private fun FolderTile(folder: Folder, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val count = folder.countVideos()
    ShelfCard(color = ShelfColors.tileFor(folder.name), onClick = onClick, modifier = modifier) {
        Column(Modifier.fillMaxSize().padding(18.dp), verticalArrangement = Arrangement.SpaceBetween) {
            Box(
                modifier = Modifier.size(52.dp).background(Color.White.copy(alpha = 0.22f), CircleShape),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = folder.name.take(1).uppercase(),
                    style = MaterialTheme.typography.headlineMedium,
                    color = Color.White,
                    fontWeight = FontWeight.Bold,
                )
            }
            Column {
                Text(
                    text = folder.name,
                    style = MaterialTheme.typography.titleLarge,
                    color = Color.White,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = if (count == 1) "1 video" else "$count videos",
                    style = MaterialTheme.typography.bodyMedium,
                    color = Color.White.copy(alpha = 0.85f),
                )
            }
        }
    }
}

@Composable
private fun VideoTile(
    video: Video,
    storage: ItemStorage?,
    progress: WatchProgressStore.Progress?,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val base = ShelfColors.tileFor(video.title)
    ShelfCard(color = base.copy(alpha = 0.55f), onClick = onClick, onLongClick = onLongClick, modifier = modifier) {
        Icon(
            imageVector = if (video.problem != null) Icons.Filled.Warning else Icons.Filled.PlayArrow,
            contentDescription = null,
            tint = Color.White.copy(alpha = 0.9f),
            modifier = Modifier.align(Alignment.Center).padding(bottom = 28.dp).size(56.dp),
        )
        storageBadge(storage)?.let { badge ->
            Text(
                text = badge,
                style = MaterialTheme.typography.labelMedium,
                color = ShelfColors.Background,
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(10.dp)
                    .background(if (storage?.isComplete == true) ShelfColors.Good else ShelfColors.Accent, RoundedCornerShape(50))
                    .padding(horizontal = 10.dp, vertical = 3.dp),
            )
        }
        Column(
            modifier = Modifier
                .align(Alignment.BottomStart)
                .fillMaxWidth()
                .background(Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = 0.75f))))
                .padding(start = 14.dp, end = 14.dp, top = 24.dp, bottom = 10.dp),
        ) {
            Text(
                text = video.title,
                style = MaterialTheme.typography.titleMedium,
                color = Color.White,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            if (progress != null) {
                Spacer(Modifier.height(6.dp))
                Box(Modifier.fillMaxWidth().height(5.dp).background(Color.White.copy(alpha = 0.3f), RoundedCornerShape(50))) {
                    Box(
                        Modifier
                            .fillMaxWidth(progress.fraction.coerceAtLeast(0.03f))
                            .height(5.dp)
                            .background(ShelfColors.Accent, RoundedCornerShape(50)),
                    )
                }
            }
        }
    }
}

@Composable
private fun VideoMenu(
    container: AppContainer,
    video: Video,
    storage: ItemStorage?,
    onPlay: () -> Unit,
    onDismiss: () -> Unit,
) {
    val scope = rememberCoroutineScope()
    val firstButton = remember { FocusRequester() }
    val hasProgress = container.watchProgress.get(video.url) != null
    LaunchedEffect(Unit) {
        delay(50)
        runCatching { firstButton.requestFocus() }
    }

    Dialog(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .width(560.dp)
                .background(ShelfColors.Surface, RoundedCornerShape(20.dp))
                .padding(32.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(video.title, style = MaterialTheme.typography.headlineSmall, color = ShelfColors.Ink)
            Text(storageDetail(storage), color = ShelfColors.Muted)
            if (video.subtitles.isNotEmpty()) {
                Text("Subtitles: " + video.subtitles.joinToString { it.label }, color = ShelfColors.Muted)
            }
            video.problem?.let { Text(it, color = ShelfColors.Warn) }
            Spacer(Modifier.height(4.dp))

            Button(onClick = onPlay, modifier = Modifier.focusRequester(firstButton)) {
                Text(if (video.problem != null) "Try to play anyway" else if (hasProgress) "Continue watching" else "Play")
            }
            if (hasProgress) {
                OutlinedButton(onClick = {
                    container.watchProgress.clear(video.url)
                    onPlay()
                }) { Text("Play from the start") }
            }
            if (storage?.isComplete != true && storage?.isDownloading != true) {
                OutlinedButton(onClick = {
                    container.storage.download(video.url, video.title)
                    onDismiss()
                }) { Text("Download to keep") }
            }
            if (storage != null && (storage.savedBytes > 0 || storage.downloadState != null)) {
                OutlinedButton(onClick = {
                    scope.launch { container.storage.delete(video.url) }
                    onDismiss()
                }) { Text(if (storage.isDownloading) "Stop and delete download" else "Delete saved copy") }
            }
            OutlinedButton(onClick = onDismiss) { Text("Close") }
        }
    }
}
