package com.dreamlife.app.remote

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.time.Instant

/** Unit tests for RSS parsing with a sample feed (issue #14 acceptance). */
class YouTubeFeedParserTest {

    /** Realistic YouTube Atom feed with two entries and all three namespaces. */
    private val sampleFeed = """<?xml version="1.0" encoding="UTF-8"?>
<feed xmlns:yt="http://www.youtube.com/xml/schemas/2015"
      xmlns:media="http://search.yahoo.com/mrss/"
      xmlns="http://www.w3.org/2005/Atom">
  <link rel="self" href="https://www.youtube.com/feeds/videos.xml?channel_id=UCtestchannel1234567890"/>
  <id>yt:channel:UCtestchannel1234567890</id>
  <yt:channelId>UCtestchannel1234567890</yt:channelId>
  <title>Test Channel</title>
  <author>
    <name>Test Channel</name>
    <uri>https://www.youtube.com/channel/UCtestchannel1234567890</uri>
  </author>
  <published>2020-01-01T00:00:00+00:00</published>
  <entry>
    <id>yt:video:abc12345678</id>
    <yt:videoId>abc12345678</yt:videoId>
    <yt:channelId>UCtestchannel1234567890</yt:channelId>
    <title>First Video</title>
    <link rel="alternate" href="https://www.youtube.com/watch?v=abc12345678"/>
    <author>
      <name>Test Channel</name>
      <uri>https://www.youtube.com/channel/UCtestchannel1234567890</uri>
    </author>
    <published>2025-06-10T12:00:00+00:00</published>
    <updated>2025-06-11T12:00:00+00:00</updated>
    <media:group>
      <media:title>First Video</media:title>
      <media:thumbnail url="https://i.ytimg.com/vi/abc12345678/hqdefault.jpg" width="480" height="360"/>
      <media:description>First description</media:description>
    </media:group>
  </entry>
  <entry>
    <id>yt:video:def67890123</id>
    <yt:videoId>def67890123</yt:videoId>
    <yt:channelId>UCtestchannel1234567890</yt:channelId>
    <title>Second Video</title>
    <link rel="alternate" href="https://www.youtube.com/watch?v=def67890123"/>
    <author>
      <name>Test Channel</name>
      <uri>https://www.youtube.com/channel/UCtestchannel1234567890</uri>
    </author>
    <published>2025-06-01T08:30:00+00:00</published>
    <updated>2025-06-01T08:30:00+00:00</updated>
    <media:group>
      <media:title>Second Video</media:title>
      <media:thumbnail url="https://i.ytimg.com/vi/def67890123/hqdefault.jpg" width="480" height="360"/>
    </media:group>
  </entry>
</feed>"""

    @Test
    fun parse_readsChannelIdAndTitle() {
        val feed = YouTubeFeedParser.parse(sampleFeed)
        assertEquals("UCtestchannel1234567890", feed.channelId)
        assertEquals("Test Channel", feed.channelTitle)
    }

    @Test
    fun parse_readsAllEntries() {
        val feed = YouTubeFeedParser.parse(sampleFeed)
        assertEquals(2, feed.entries.size)

        val first = feed.entries[0]
        assertEquals("abc12345678", first.videoId)
        assertEquals("First Video", first.title)
        assertEquals("https://i.ytimg.com/vi/abc12345678/hqdefault.jpg", first.thumbnailUrl)
        assertEquals("https://www.youtube.com/watch?v=abc12345678", first.watchUrl)
        assertEquals(Instant.parse("2025-06-10T12:00:00+00:00").toEpochMilli(), first.publishedAt)

        val second = feed.entries[1]
        assertEquals("def67890123", second.videoId)
        assertEquals("Second Video", second.title)
        assertEquals(Instant.parse("2025-06-01T08:30:00+00:00").toEpochMilli(), second.publishedAt)
    }

    @Test
    fun parse_entryWithoutLinkFallsBackToWatchUrl() {
        val xml = sampleFeed.replace(
            """<link rel="alternate" href="https://www.youtube.com/watch?v=abc12345678"/>""",
            ""
        )
        val feed = YouTubeFeedParser.parse(xml)
        assertEquals("https://www.youtube.com/watch?v=abc12345678", feed.entries[0].watchUrl)
    }

    @Test
    fun parse_malformedXmlThrows() {
        assertThrows(FeedParseException::class.java) {
            YouTubeFeedParser.parse("this is not xml")
        }
    }

    @Test
    fun parse_missingChannelIdThrows() {
        val xml = sampleFeed.replace(
            "<yt:channelId>UCtestchannel1234567890</yt:channelId>",
            ""
        )
        // The entry-level channelIds remain, so remove those too for a true missing case.
        val noChannelIds = xml.replace(Regex("<yt:channelId>[^<]*</yt:channelId>"), "")
        assertThrows(FeedParseException::class.java) {
            YouTubeFeedParser.parse(noChannelIds)
        }
    }

    @Test
    fun parse_missingPublishedThrows() {
        val xml = sampleFeed.replace(
            "<published>2025-06-10T12:00:00+00:00</published>",
            ""
        )
        assertThrows(FeedParseException::class.java) {
            YouTubeFeedParser.parse(xml)
        }
    }

    @Test
    fun parse_unparsablePublishedThrows() {
        val xml = sampleFeed.replace(
            "<published>2025-06-10T12:00:00+00:00</published>",
            "<published>not-a-date</published>"
        )
        assertThrows(FeedParseException::class.java) {
            YouTubeFeedParser.parse(xml)
        }
    }

    @Test
    fun parse_doctypeEntityAttackRejected() {
        // XXE hardening: a DOCTYPE with an external entity must not be resolved.
        val xml = """<?xml version="1.0"?>
<!DOCTYPE feed [<!ENTITY xxe SYSTEM "file:///etc/passwd">]>
<feed xmlns:yt="http://www.youtube.com/xml/schemas/2015" xmlns="http://www.w3.org/2005/Atom">
  <yt:channelId>UCtestchannel1234567890</yt:channelId>
  <title>&xxe;</title>
</feed>"""
        assertThrows(FeedParseException::class.java) {
            YouTubeFeedParser.parse(xml)
        }
    }

    @Test
    fun extractChannelId_acceptsRawId() {
        assertEquals("UCtestchannel1234567890", YouTubeFeedParser.extractChannelId("UCtestchannel1234567890"))
        assertEquals("UCtestchannel1234567890", YouTubeFeedParser.extractChannelId("  UCtestchannel1234567890  "))
    }

    @Test
    fun extractChannelId_acceptsChannelUrls() {
        assertEquals(
            "UCtestchannel1234567890",
            YouTubeFeedParser.extractChannelId("https://www.youtube.com/channel/UCtestchannel1234567890")
        )
        assertEquals(
            "UCtestchannel1234567890",
            YouTubeFeedParser.extractChannelId("https://www.youtube.com/channel/UCtestchannel1234567890?feature=shared")
        )
        assertEquals(
            "UCtestchannel1234567890",
            YouTubeFeedParser.extractChannelId("youtube.com/channel/UCtestchannel1234567890")
        )
    }

    @Test
    fun extractChannelId_rejectsHandlesAndGarbage() {
        assertNull(YouTubeFeedParser.extractChannelId("https://www.youtube.com/@somehandle"))
        assertNull(YouTubeFeedParser.extractChannelId("@somehandle"))
        assertNull(YouTubeFeedParser.extractChannelId("https://www.youtube.com/c/SomeName"))
        assertNull(YouTubeFeedParser.extractChannelId("not a channel"))
        assertNull(YouTubeFeedParser.extractChannelId(""))
    }

    @Test
    fun extractChannelId_rejectsNonUcIds() {
        assertNull(YouTubeFeedParser.extractChannelId("XXtestchannel1234567890"))
        assertTrue(YouTubeFeedParser.extractChannelId("UCabc") != null) // short but valid pattern
    }
}
