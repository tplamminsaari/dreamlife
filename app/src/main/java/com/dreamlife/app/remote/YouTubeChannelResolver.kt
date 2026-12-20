package com.dreamlife.app.remote

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.net.URI

/** A channel resolved from user input: its ID, title and recent feed entries. */
data class ResolvedChannel(
    val channelId: String,
    val title: String,
    val videos: List<YouTubeFeedParser.FeedEntry>
)

/** Resolves user input (channel ID or URL) to a channel with its recent videos. */
interface ChannelResolver {
    /** Returns null when the input cannot be resolved or the feed cannot be fetched. */
    suspend fun resolve(input: String): ResolvedChannel?
}

/**
 * Default [ChannelResolver]: extracts the channel ID directly from raw IDs and
 * /channel/ URLs; for @handle, /c/ and /user/ URLs it fetches the channel page and
 * scrapes the channel ID from the embedded data. The title and recent videos come
 * from the channel's public feed.
 *
 * All work runs on [Dispatchers.IO] — callers (e.g. a viewModelScope on Main) stay
 * responsive while feeds are fetched and parsed. [pageBaseUrl] is injectable so
 * tests can point handle resolution at a MockWebServer.
 */
class YouTubeChannelResolver(
    private val rssClient: YouTubeRssClient = YouTubeRssClient(),
    private val pageBaseUrl: String = DEFAULT_PAGE_BASE_URL
) : ChannelResolver {

    companion object {
        const val DEFAULT_PAGE_BASE_URL = "https://www.youtube.com"

        /** Only these hosts are ever fetched when resolving a pasted URL. */
        private val ALLOWED_PAGE_HOSTS =
            setOf("youtube.com", "www.youtube.com", "m.youtube.com", "youtu.be")
    }

    // Prefer the <meta itemprop="channelId"> tag: the first "channelId":"UC…"
    // occurrence in the page data can belong to a featured/related channel.
    private val channelIdMetaRegex = Regex("itemprop=\"channelId\" content=\"(UC[\\w-]+)\"")
    private val channelIdJsonRegex = Regex("\"channelId\":\"(UC[\\w-]+)\"")

    override suspend fun resolve(input: String): ResolvedChannel? = withContext(Dispatchers.IO) {
        val trimmed = input.trim()
        if (trimmed.isEmpty()) return@withContext null

        val channelId = YouTubeFeedParser.extractChannelId(trimmed) ?: resolveFromPage(trimmed)
            ?: return@withContext null
        if (!YouTubeFeedParser.isValidChannelId(channelId)) return@withContext null

        val xml = try {
            rssClient.fetchFeed(channelId)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            return@withContext null
        }
        val feed = try {
            YouTubeFeedParser.parse(xml)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            return@withContext null
        }
        // Cross-check: the feed must belong to the channel we resolved, otherwise a
        // scraper mismatch would silently add the wrong channel.
        if (feed.channelId.isNotEmpty() && feed.channelId != channelId) return@withContext null
        return@withContext ResolvedChannel(
            channelId = channelId,
            title = feed.channelTitle.ifEmpty { channelId },
            videos = feed.entries
        )
    }

    /** Resolves handle/legacy URLs by scraping the channel page HTML for the ID. */
    private suspend fun resolveFromPage(input: String): String? {
        val url = normalizeToUrl(input) ?: return null
        val html = try {
            rssClient.fetchPage(url)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            return null
        }
        return channelIdMetaRegex.find(html)?.groupValues?.get(1)
            ?: channelIdJsonRegex.find(html)?.groupValues?.get(1)
    }

    /**
     * Maps user input to a channel-page URL. Only YouTube hosts over https are
     * fetched — an arbitrary pasted URL must never turn the app into a fetcher
     * for other origins (or plain-http endpoints).
     */
    private fun normalizeToUrl(input: String): String? {
        val trimmed = input.trim()
        if (trimmed.startsWith("@")) return "${pageBaseUrl.trimEnd('/')}/$trimmed"
        val withScheme = when {
            trimmed.startsWith("https://") -> trimmed
            trimmed.startsWith("http://") -> return null
            trimmed.startsWith("youtube.com/") ||
                trimmed.startsWith("www.youtube.com/") ||
                trimmed.startsWith("m.youtube.com/") -> "https://$trimmed"
            else -> return null
        }
        val host = runCatching { URI(withScheme).host?.lowercase() }.getOrNull() ?: return null
        return if (host in ALLOWED_PAGE_HOSTS) withScheme else null
    }
}
