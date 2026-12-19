package com.dreamlife.app.data

import android.content.Context
import android.net.Uri
import com.dreamlife.app.local.entity.BoardItem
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
     * The write is atomic: content goes to a temp file that is renamed into place, so
     * a failure or cancellation mid-copy never leaves a partial image behind.
     */
    fun copyToPrivateStorage(uri: Uri): File {
        if (!directory.exists() && !directory.mkdirs()) {
            throw IllegalStateException("Cannot create $directory")
        }
        // A process kill mid-copy leaves a *.part file behind; sweep stale ones before
        // starting a new copy (copies are user-initiated and never concurrent).
        directory.listFiles { f -> f.name.endsWith(".part") }?.forEach { it.delete() }
        val extension = extensionFor(uri)
        val target = File(directory, "${UUID.randomUUID()}.$extension")
        val temp = File(directory, "${target.name}.part")
        try {
            resolver.openInputStream(uri)?.use { input ->
                temp.outputStream().use { output -> input.copyTo(output) }
            } ?: throw IllegalArgumentException("Cannot open $uri")
            if (!temp.renameTo(target)) {
                throw IllegalStateException("Cannot move $temp into place")
            }
            return target
        } catch (e: Exception) {
            temp.delete()
            throw e
        }
    }

    private fun extensionFor(uri: Uri): String = when (resolver.getType(uri)) {
        "image/png" -> "png"
        "image/webp" -> "webp"
        "image/gif" -> "gif"
        else -> "jpg"
    }
}
