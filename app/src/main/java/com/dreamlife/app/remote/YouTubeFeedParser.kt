package com.dreamlife.app.remote

import org.w3c.dom.Element
import org.xml.sax.InputSource
import java.io.StringReader
import java.time.Instant
import javax.xml.parsers.DocumentBuilderFactory

/** Thrown when a feed document cannot be parsed or is missing required fields. */
class FeedParseException(message: String) : Exception(message)

/**
 * Parser for YouTube's Atom video feed (youtube.com/feeds/videos.xml?channel_id=...).
 *
 * Pure JVM (javax.xml DOM, namespace-aware) so it is unit-testable without Android;
 * the same code runs on-device. YouTube's feed uses three namespaces: Atom (default),
 * yt (youtube.com/xml/schemas/2015) and media (search.yahoo.com/mrss).
 */
object YouTubeFeedParser {

    private const val NS_ATOM = "http://www.w3.org/2005/Atom"
    private const val NS_YT = "http://www.youtube.com/xml/schemas/2015"
    private const val NS_MEDIA = "http://search.yahoo.com/mrss/"

    /** Channel IDs start with UC and contain word characters and dashes. */
    private val CHANNEL_ID_REGEX = Regex("^UC[\\w-]+$")
    private val CHANNEL_URL_REGEX = Regex("youtube\\.com/channel/(UC[\\w-]+)")

    data class FeedEntry(
        val videoId: String,
        val title: String,
        val thumbnailUrl: String,
        val publishedAt: Long,
        val watchUrl: String
    )

    data class Feed(
        val channelId: String,
        val channelTitle: String,
        val entries: List<FeedEntry>
    )

    fun parse(xml: String): Feed {
        val factory = DocumentBuilderFactory.newInstance().apply {
            isNamespaceAware = true
            // Harden against XXE / billion laughs: the feed normally comes from
            // youtube.com over TLS, but debug builds permit cleartext to local
            // hosts, so do not parse untrusted DTDs/entities. Features that the
            // platform parser does not support are skipped silently.
            runCatching { setFeature("http://apache.org/xml/features/disallow-doctype-decl", true) }
            runCatching { setFeature("http://xml.org/sax/features/external-general-entities", false) }
            runCatching { setFeature("http://xml.org/sax/features/external-parameter-entities", false) }
            runCatching { setFeature("http://apache.org/xml/features/nonvalidating/load-external-dtd", false) }
            runCatching { setFeature(javax.xml.XMLConstants.FEATURE_SECURE_PROCESSING, true) }
            runCatching { isXIncludeAware = false }
            runCatching { setExpandEntityReferences(false) }
        }
        val doc = try {
            factory.newDocumentBuilder().parse(InputSource(StringReader(xml)))
        } catch (e: Exception) {
            throw FeedParseException("Malformed feed XML: ${e.message}")
        }

        // The feed-level title is the first Atom title in document order (entry
        // titles come later; media: titles live in a different namespace).
        val channelTitle = doc.getElementsByTagNameNS(NS_ATOM, "title")
            .item(0)?.textContent?.trim().orEmpty()
        val channelId = doc.getElementsByTagNameNS(NS_YT, "channelId")
            .item(0)?.textContent?.trim()
            ?.takeIf { it.isNotEmpty() }
            ?: throw FeedParseException("Feed has no yt:channelId")

        val entryNodes = doc.getElementsByTagNameNS(NS_ATOM, "entry")
        val entries = (0 until entryNodes.length).map { i ->
            parseEntry(entryNodes.item(i) as Element)
        }
        return Feed(channelId, channelTitle, entries)
    }

    private fun parseEntry(entry: Element): FeedEntry {
        val videoId = entry.getElementsByTagNameNS(NS_YT, "videoId")
            .item(0)?.textContent?.trim()
            ?.takeIf { it.isNotEmpty() }
            ?: throw FeedParseException("Entry has no yt:videoId")
        val title = entry.getElementsByTagNameNS(NS_ATOM, "title")
            .item(0)?.textContent?.trim().orEmpty()
        val publishedRaw = entry.getElementsByTagNameNS(NS_ATOM, "published")
            .item(0)?.textContent?.trim()
        // A missing or unparsable timestamp is a parse failure, not 1970-01-01:
        // 0L would silently fail every recency filter and render as a 1970 date.
        val publishedAt = publishedRaw?.let {
            runCatching { Instant.parse(it).toEpochMilli() }.getOrNull()
        } ?: throw FeedParseException("Entry $videoId has no valid atom:published")
        val thumbnailUrl = entry.getElementsByTagNameNS(NS_MEDIA, "thumbnail")
            .item(0)?.attributes?.getNamedItem("url")?.nodeValue.orEmpty()
        // Prefer the alternate link; fall back to the canonical watch URL.
        val watchUrl = run {
            val links = entry.getElementsByTagNameNS(NS_ATOM, "link")
            var href: String? = null
            for (i in 0 until links.length) {
                val link = links.item(i) as Element
                if (link.getAttribute("rel") == "alternate") {
                    href = link.getAttribute("href")
                    break
                }
            }
            href?.takeIf { it.isNotEmpty() } ?: "https://www.youtube.com/watch?v=$videoId"
        }
        return FeedEntry(videoId, title, thumbnailUrl, publishedAt, watchUrl)
    }

    /**
     * Extracts a channel ID from a raw ID (UC...) or a youtube.com/channel/... URL.
     * Returns null for handles (@name), /c/ and /user/ URLs and anything else —
     * those need network resolution (see [YouTubeChannelResolver]).
     */
    fun extractChannelId(input: String): String? {
        val trimmed = input.trim()
        if (CHANNEL_ID_REGEX.matches(trimmed)) return trimmed
        return CHANNEL_URL_REGEX.find(trimmed)?.groupValues?.get(1)
    }

    /** True when [id] has the shape of a YouTube channel ID (UC + word chars/dashes). */
    fun isValidChannelId(id: String): Boolean = CHANNEL_ID_REGEX.matches(id)
}
