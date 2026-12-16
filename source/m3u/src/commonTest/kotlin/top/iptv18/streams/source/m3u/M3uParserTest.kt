package top.iptv18.streams.source.m3u

import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.test.Test

class M3uParserTest {

    /** Line source like BufferedReader.readLine (\n, \r\n and \r end a line). */
    private fun lines(text: String): () -> String? = text.lineSequence().iterator().let { it -> { if (it.hasNext()) it.next() else null } }

    private fun parse(text: String): Pair<List<M3uEntry>, M3uStats> {
        val out = mutableListOf<M3uEntry>()
        val stats = M3uParser.parse(lines(text)) { out += it }
        return out to stats
    }

    @Test
    fun parsesExtendedAttributesAndTitle() {
        val (entries, stats) = parse(
            """
            ﻿#EXTM3U x-tvg-url="http://epg.example/xmltv.xml"
            #EXTINF:-1 tvg-id="news.uk" tvg-name="News HD" tvg-logo="http://img.example/news.png" group-title="UK | News",News HD
            http://tv.example:8080/live/u/p/101.ts
            """.trimIndent(),
        )
        assertTrue(stats.hadHeader)
        assertEquals(1, entries.size)
        val e = entries.single()
        assertEquals("News HD", e.title)
        assertEquals("news.uk", e.tvgId)
        assertEquals("http://img.example/news.png", e.logo)
        assertEquals("UK | News", e.group)
        assertEquals(-1, e.durationSecs)
        assertEquals("http://tv.example:8080/live/u/p/101.ts", e.url)
    }

    @Test
    fun commaInsideQuotedAttributeDoesNotSplitTitle() {
        val (entries, _) = parse(
            """
            #EXTM3U
            #EXTINF:-1 group-title="Movies, Action" tvg-logo="x",Die Hard, Part 2
            http://vod.example/movie/u/p/7.mp4
            """.trimIndent(),
        )
        assertEquals("Movies, Action", entries.single().group)
        assertEquals("Die Hard, Part 2", entries.single().title)
    }

    @Test
    fun usesExtGrpAndUserAgentAndFallbackTitle() {
        val (entries, _) = parse(
            """
            #EXTM3U
            #EXTGRP:Sports
            #EXTVLCOPT:http-user-agent=MyPlayer/1.0
            #EXTINF:0,Sport 1
            https://s.example/sport1.m3u8
            https://s.example/streams/sport2.m3u8?token=abc
            """.trimIndent(),
        )
        assertEquals(2, entries.size)
        assertEquals("Sports", entries[0].group)
        assertEquals("MyPlayer/1.0", entries[0].userAgent)
        assertEquals(0, entries[0].durationSecs)
        assertEquals("sport2.m3u8", entries[1].title)
        assertNull(entries[1].group)
        assertNull(entries[1].userAgent)
    }

    @Test
    fun skipsGarbageLinesAndHandlesMissingHeader() {
        val (entries, stats) = parse("random text\n#EXTINF:-1,A\nhttp://a.example/1.ts\n\n")
        assertEquals(1, entries.size)
        assertEquals(1, stats.skippedLines)
        assertEquals(false, stats.hadHeader)
    }

    @Test
    fun readsGuideUrlsFromHeader() {
        val reader = M3uReader(
            lines("#EXTM3U url-tvg=\"http://a.example/epg.xml, https://b.example/epg.xml.gz\" x-tvg-url=\"http://a.example/epg.xml\"\n#EXTINF:-1,A\nhttp://h/1.ts\n"),
        )
        while (true) reader.next() ?: break
        assertEquals(listOf("http://a.example/epg.xml", "https://b.example/epg.xml.gz"), reader.guideUrls)
        assertTrue(M3uReader(lines("#EXTM3U\n")).also { it.next() }.guideUrls.isEmpty())
    }

    @Test
    fun classifiesLiveMovieAndEpisode() {
        fun entry(title: String, url: String) = M3uEntry(title, url, emptyMap(), -1, null)
        assertEquals(M3uKind.LIVE, M3uClassifier.classify(entry("News", "http://h/live/u/p/1.ts")))
        assertEquals(M3uKind.LIVE, M3uClassifier.classify(entry("News", "http://h/u/p/1")))
        assertEquals(M3uKind.MOVIE, M3uClassifier.classify(entry("Film", "http://h/movie/u/p/2.mkv")))
        assertEquals(M3uKind.MOVIE, M3uClassifier.classify(entry("Film (2020)", "http://h/files/film.mp4?x=1")))
        assertEquals(M3uKind.EPISODE, M3uClassifier.classify(entry("Show S01 E02", "http://h/series/u/p/3.mp4")))
        assertEquals(M3uKind.EPISODE, M3uClassifier.classify(entry("Show.Name.S2E10.1080p", "http://h/x/show.mkv")))
    }

    @Test
    fun parsesEpisodeReferences() {
        assertEquals(EpisodeRef("The Show", 1, 5), M3uClassifier.episodeRef("The Show S01 E05"))
        assertEquals(EpisodeRef("Show Name", 2, 10), M3uClassifier.episodeRef("Show.Name.S2E10.1080p"))
        assertEquals(EpisodeRef("Drama", 3, 1), M3uClassifier.episodeRef("Drama - S03E01"))
        assertNull(M3uClassifier.episodeRef("Plain Movie 2021"))
        assertEquals("mkv", M3uClassifier.extension("http://h/a/b.MKV?token=1"))
        assertNull(M3uClassifier.extension("http://h/live/stream"))
    }

    @Test
    fun keepsPlaybackPropertyLinesPerEntry() {
        val (entries, _) = parse(
            """
            #EXTM3U
            #EXTINF:-1 group-title="DASH",Protected
            #KODIPROP:inputstream.adaptive.license_type=clearkey
            #KODIPROP:inputstream.adaptive.license_key=00112233445566778899aabbccddeeff:ffeeddccbbaa99887766554433221100
            #EXTVLCOPT:http-user-agent=TestAgent/1.0
            #EXTHTTP:{"cookie":"a=b"}
            https://cdn.example/live/manifest.mpd
            #EXTINF:-1,Plain
            http://tv.example/2.ts
            """.trimIndent(),
        )
        assertEquals(2, entries.size)
        assertEquals(
            listOf(
                "kodi" to "inputstream.adaptive.license_type=clearkey",
                "kodi" to "inputstream.adaptive.license_key=00112233445566778899aabbccddeeff:ffeeddccbbaa99887766554433221100",
                "vlc" to "http-user-agent=TestAgent/1.0",
                "http" to "{\"cookie\":\"a=b\"}",
            ),
            entries[0].props,
        )
        assertEquals("TestAgent/1.0", entries[0].userAgent)
        assertTrue(entries[1].props.isEmpty())
    }
}