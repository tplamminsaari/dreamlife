package com.dreamlife.app.data

import com.google.gson.Gson
import com.google.gson.GsonBuilder
import com.google.gson.JsonSyntaxException

/** Thrown when an import file cannot be accepted. Message is safe to show to the user. */
class ImportException(message: String, cause: Throwable? = null) : Exception(message, cause)

/**
 * Serializes [ExportEnvelope] to/from JSON. Pure Kotlin (no Android or Room
 * dependencies) so the round-trip and version-guard logic is unit-testable on the JVM.
 */
class ExportCodec(private val gson: Gson = GsonBuilder().setPrettyPrinting().create()) {

    companion object {
        /** Current export format version. Imports of newer versions are rejected. */
        const val EXPORT_VERSION = 1
    }

    fun encode(envelope: ExportEnvelope): String = gson.toJson(envelope)

    @Throws(ImportException::class)
    fun decode(json: String): ExportEnvelope {
        val raw = try {
            gson.fromJson(json, ExportEnvelope::class.java)
        } catch (e: JsonSyntaxException) {
            throw ImportException("Not a valid Dreamlife export file", e)
        } ?: throw ImportException("Not a valid Dreamlife export file")

        if (raw.version != EXPORT_VERSION) {
            throw ImportException(
                "Unsupported export version ${raw.version}; this app supports version $EXPORT_VERSION"
            )
        }
        return raw.copy(
            boardItems = raw.boardItems ?: emptyList(),
            journalEntries = raw.journalEntries ?: emptyList(),
            channels = raw.channels ?: emptyList(),
            videos = raw.videos ?: emptyList()
        )
    }
}
