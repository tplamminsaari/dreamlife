package com.dreamlife.app.remote

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.net.URI
import java.net.URLEncoder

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
 * responsive while feeds are fetched and parsed. [pageBaseUrl] is the base that
 * channel-page URLs are rebuilt onto (youtube.com in production); tests override
 * it to point at a MockWebServer so no test hits the real site.
 */
class YouTubeChannelResolver(
    private val rssClient: YouTubeRssClient = YouTubeRssClient(),
    private val pageBaseUrl: String = DEFAULT_PAGE_BASE_URL
) : ChannelResolver {

    companion object {
        const val DEFAULT_PAGE_BASE_URL = "https://www.youtube.com"

        /** Only these hosts are ever fetched when resolving a pasted URL.
         *  (youtu.be short links never expose a channel id, so they are useless here.) */
        private val ALLOWED_PAGE_HOSTS =
            setOf("youtube.com", "www.youtube.com", "m.youtube.com")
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
     * for other origins (or plain-http endpoints). The path is rebuilt onto
     * [pageBaseUrl]: in production that is youtube.com itself (a no-op rewrite);
     * in tests it points at a MockWebServer, so no test ever hits the real site.
     */
    private fun normalizeToUrl(input: String): String? {
        val trimmed = input.trim()
        val path = if (trimmed.startsWith("@")) {
            // Encode the handle name as a path segment (space -> %20, not +);
            // the leading @ stays literal, as it does in real channel URLs.
            val encoded = URLEncoder.encode(trimmed.substring(1), "UTF-8").replace("+", "%20")
            "/@$encoded"
        } else {
            val withScheme = when {
                trimmed.startsWith("https://", ignoreCase = true) -> trimmed
                trimmed.startsWith("http://", ignoreCase = true) -> return null
                else -> {
                    val lower = trimmed.lowercase()
                    if (lower.startsWith("youtube.com/") ||
                        lower.startsWith("www.youtube.com/") ||
                        lower.startsWith("m.youtube.com/")
                    ) {
                        "https://$trimmed"
                    } else {
                        return null
                    }
                }
            }
            val uri = runCatching { URI(withScheme) }.getOrNull() ?: return null
            val scheme = uri.scheme?.lowercase() ?: return null
            val host = uri.host?.lowercase() ?: return null
            if (scheme != "https" || host !in ALLOWED_PAGE_HOSTS) return null
            uri.rawPath?.takeIf { it.isNotEmpty() } ?: "/"
        }
        return "${pageBaseUrl.trimEnd('/')}$path"
    }
}
