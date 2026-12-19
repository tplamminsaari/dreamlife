package com.dreamlife.app.data

import android.content.Context
import android.net.Uri
import java.io.File
import java.util.UUID

/**
 * Copies picked images into app-private storage before they are pinned to the board.
 *
 * Raw content:// URIs from the Photo Picker are transient: the grant can be revoked
 * and the URI breaks across reboots and devices. The board therefore persists the
 * path of a private copy ([BoardItem.sourceUri] for IMAGE items) instead.
 *
 * Image binaries are NOT included in the Drive export (see [BoardItemDto]); restoring
 * an export on another device leaves IMAGE items referencing a missing file, which the
 * canvas renders as an "image unavailable" placeholder. Bundling binaries is future
 * work.
 *
 * Orphan cleanup is deliberately out of scope for now: deleting a board item does not
 * delete its image file.
 */
class ImageStore(context: Context) {

    private val directory = File(context.filesDir, "board_images")
    private val resolver = context.contentResolver

    /**
     * Copies the content at [uri] into app-private storage and returns the copy.
     * Blocking file I/O — call from an IO dispatcher. Throws on read/write failure.
     */
    fun copyToPrivateStorage(uri: Uri): File {
        if (!directory.exists() && !directory.mkdirs()) {
            throw IllegalStateException("Cannot create $directory")
        }
        val extension = extensionFor(uri)
        val target = File(directory, "${UUID.randomUUID()}.$extension")
        resolver.openInputStream(uri)?.use { input ->
            target.outputStream().use { output -> input.copyTo(output) }
        } ?: throw IllegalArgumentException("Cannot open $uri")
        return target
    }

    private fun extensionFor(uri: Uri): String = when (resolver.getType(uri)) {
        "image/png" -> "png"
        "image/webp" -> "webp"
        "image/gif" -> "gif"
        else -> "jpg"
    }
}
