package dev.kidstv.shelf.ui

import dev.kidstv.shelf.media.ItemStorage
import java.util.Locale

fun formatBytes(bytes: Long): String {
    if (bytes < 1024) return "$bytes B"
    val units = listOf("KB", "MB", "GB", "TB")
    var value = bytes / 1024.0
    var unit = 0
    while (value >= 1024 && unit < units.lastIndex) {
        value /= 1024
        unit++
    }
    return if (value >= 100) "${value.toInt()} ${units[unit]}" else String.format(Locale.US, "%.1f %s", value, units[unit])
}

/** Short badge text for a video tile, or null when nothing is saved. */
fun storageBadge(item: ItemStorage?): String? = when {
    item == null -> null
    item.isComplete -> "Saved"
    item.isDownloading -> if (item.percent >= 0) "Downloading ${item.percent}%" else "Downloading"
    item.savedBytes > 0 && item.percent >= 0 -> "${item.percent}% saved"
    item.savedBytes > 0 -> "${formatBytes(item.savedBytes)} saved"
    else -> null
}

/** Longer status line for menus and the storage screen. */
fun storageDetail(item: ItemStorage?): String = when {
    item == null || (item.savedBytes == 0L && item.downloadState == null) -> "Not saved on this TV yet."
    item.isComplete -> "Saved on this TV · ${formatBytes(item.savedBytes)}"
    item.isDownloading && item.totalBytes > 0 ->
        "Downloading · ${formatBytes(item.savedBytes)} of ${formatBytes(item.totalBytes)} (${item.percent}%)"
    item.isDownloading -> "Downloading · ${formatBytes(item.savedBytes)}"
    item.totalBytes > 0 -> "Partly saved · ${formatBytes(item.savedBytes)} of ${formatBytes(item.totalBytes)} (${item.percent}%)"
    else -> "Partly saved · ${formatBytes(item.savedBytes)}"
}
