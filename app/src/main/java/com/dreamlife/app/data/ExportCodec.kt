package com.dreamlife.app.data

import com.dreamlife.app.local.entity.BoardItemType
import com.google.gson.Gson
import com.google.gson.GsonBuilder
import com.google.gson.JsonObject
import com.google.gson.JsonParser

/** Thrown when an import file cannot be accepted. Message is safe to show to the user. */
class ImportException(message: String, cause: Throwable? = null) : Exception(message, cause)

/**
 * Serializes [ExportEnvelope] to/from JSON. Pure Kotlin (no Android or Room
 * dependencies) so the round-trip and validation logic is unit-testable on the JVM.
 *
 * Decoding validates the JSON tree *before* deserializing: Gson populates Kotlin
 * non-null fields reflectively and would otherwise silently produce null ids/enums
 * that surface later as internal NPE or SQLite errors. Any structural or semantic
 * problem is reported as an [ImportException] with a user-safe message.
 */
class ExportCodec(private val gson: Gson = GsonBuilder().setPrettyPrinting().create()) {

    companion object {
        /** Current export format version. Any other version is rejected. */
        const val EXPORT_VERSION = 1

        private val BOARD_ITEM_REQUIRED = listOf(
            "id", "type", "offsetX", "offsetY", "rotation", "scale", "zIndex"
        )
        private val JOURNAL_ENTRY_REQUIRED = listOf("id", "text", "createdAt")
        private val CHANNEL_REQUIRED = listOf("id", "channelId", "title")
        private val VIDEO_REQUIRED = listOf(
            "id", "channelId", "videoId", "title", "thumbnailUrl", "publishedAt"
        )
    }

    fun encode(envelope: ExportEnvelope): String = gson.toJson(envelope)

    @Throws(ImportException::class)
    fun decode(json: String): ExportEnvelope {
        val root = try {
            JsonParser.parseString(json).asJsonObject
        } catch (e: Exception) {
            throw ImportException("Not a valid Dreamlife export file", e)
        }

        val version = root.get("version")?.takeIf { it.isJsonPrimitive }?.let {
            runCatching { it.asInt }.getOrNull()
        } ?: throw ImportException("Not a valid Dreamlife export file")
        if (version != EXPORT_VERSION) {
            throw ImportException(
                "Unsupported export version $version; this app supports version $EXPORT_VERSION"
            )
        }

        validateItems(root, "boardItems", BOARD_ITEM_REQUIRED) { item ->
            val type = item.get("type").takeIf { it.isJsonPrimitive }?.asString
                ?: throw ImportException("Invalid export file: board item has no valid 'type'")
            if (runCatching { BoardItemType.valueOf(type) }.isFailure) {
                throw ImportException("Invalid export file: unknown board item type '$type'")
            }
        }
        validateItems(root, "journalEntries", JOURNAL_ENTRY_REQUIRED)
        validateItems(root, "channels", CHANNEL_REQUIRED)
        validateItems(root, "videos", VIDEO_REQUIRED)

        val envelope = try {
            gson.fromJson(root, ExportEnvelope::class.java)
        } catch (e: RuntimeException) {
            // JsonSyntaxException, NumberFormatException (wrong scalar types), etc.
            throw ImportException("Not a valid Dreamlife export file", e)
        } ?: throw ImportException("Not a valid Dreamlife export file")

        return envelope.copy(
            boardItems = envelope.boardItems ?: emptyList(),
            journalEntries = envelope.journalEntries ?: emptyList(),
            channels = envelope.channels ?: emptyList(),
            videos = envelope.videos ?: emptyList()
        )
    }

    /** Checks that every element of [arrayField] is an object containing [required] fields. */
    private fun validateItems(
        root: JsonObject,
        arrayField: String,
        required: List<String>,
        extraCheck: (JsonObject) -> Unit = {}
    ) {
        val array = root.get(arrayField) ?: return // absent list = empty, normalized later
        if (!array.isJsonArray) throw ImportException("Invalid export file: '$arrayField' is not a list")
        array.asJsonArray.forEachIndexed { index, element ->
            if (!element.isJsonObject) {
                throw ImportException("Invalid export file: $arrayField[$index] is not an object")
            }
            val obj = element.asJsonObject
            for (field in required) {
                val value = obj.get(field)
                if (value == null || value.isJsonNull) {
                    throw ImportException("Invalid export file: $arrayField[$index] is missing '$field'")
                }
            }
            extraCheck(obj)
        }
    }
}
