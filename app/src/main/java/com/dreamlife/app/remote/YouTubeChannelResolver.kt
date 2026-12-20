package com.dreamlife.app.remote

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
 */
class YouTubeChannelResolver(
    private val rssClient: YouTubeRssClient = YouTubeRssClient()
) : ChannelResolver {

    private val channelIdJsonRegex = Regex("\"channelId\":\"(UC[\\w-]+)\"")
    private val channelIdMetaRegex = Regex("itemprop=\"channelId\" content=\"(UC[\\w-]+)\"")

    override suspend fun resolve(input: String): ResolvedChannel? {
        val trimmed = input.trim()
        if (trimmed.isEmpty()) return null

        val channelId = YouTubeFeedParser.extractChannelId(trimmed) ?: resolveFromPage(trimmed)
            ?: return null

        val xml = try {
            rssClient.fetchFeed(channelId)
        } catch (e: Exception) {
            return null
        }
        val feed = try {
            YouTubeFeedParser.parse(xml)
        } catch (e: Exception) {
            return null
        }
        return ResolvedChannel(
            channelId = feed.channelId.ifEmpty { channelId },
            title = feed.channelTitle.ifEmpty { channelId },
            videos = feed.entries
        )
    }

    /** Resolves handle/legacy URLs by scraping the channel page HTML for the ID. */
    private suspend fun resolveFromPage(input: String): String? {
        val url = normalizeToUrl(input) ?: return null
        val html = try {
            // The page fetch goes through the same client so tests can mock it.
            rssClient.fetchPage(url)
        } catch (e: Exception) {
            return null
        }
        return channelIdJsonRegex.find(html)?.groupValues?.get(1)
            ?: channelIdMetaRegex.find(html)?.groupValues?.get(1)
    }

    private fun normalizeToUrl(input: String): String? {
        val trimmed = input.trim()
        return when {
            trimmed.startsWith("http://") || trimmed.startsWith("https://") -> trimmed
            trimmed.startsWith("@") -> "https://www.youtube.com/$trimmed"
            trimmed.startsWith("youtube.com/") || trimmed.startsWith("www.youtube.com/") ->
                "https://$trimmed"
            else -> null
        }
    }
}
