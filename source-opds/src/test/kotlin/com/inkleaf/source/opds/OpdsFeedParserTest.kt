package com.inkleaf.source.opds

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class OpdsFeedParserTest {

    private val parser = OpdsFeedParser()

    private val exampleFeed = """<?xml version="1.0"?>
<feed xmlns="http://www.w3.org/2005/Atom">
  <entry><title>Vinland Saga 01</title><id>urn:vs:1</id>
    <link rel="http://opds-spec.org/image/thumbnail" href="/cover/1.jpg" type="image/jpeg"/>
    <link rel="http://opds-spec.org/acquisition" href="/dl/1.cbz" type="application/x-cbz"/></entry>
  <entry><title>Mistborn</title><id>urn:mb:1</id>
    <link rel="http://opds-spec.org/acquisition" href="/dl/mb.epub" type="application/epub+zip"/></entry>
</feed>"""

    @Test
    fun `parse returns two entries`() {
        val entries = parser.parse(exampleFeed)
        assertEquals(2, entries.size)
    }

    @Test
    fun `first entry has title and ID`() {
        val entries = parser.parse(exampleFeed)
        assertEquals("Vinland Saga 01", entries[0].title)
        assertEquals("urn:vs:1", entries[0].id)
    }

    @Test
    fun `first entry has cover and acquisition link`() {
        val entries = parser.parse(exampleFeed)
        assertEquals("/cover/1.jpg", entries[0].coverHref)
        assertEquals("/dl/1.cbz", entries[0].acquisitionHref)
        assertEquals("application/x-cbz", entries[0].acquisitionType)
    }

    @Test
    fun `second entry has no cover`() {
        val entries = parser.parse(exampleFeed)
        assertNull(entries[1].coverHref)
        assertEquals("/dl/mb.epub", entries[1].acquisitionHref)
        assertEquals("application/epub+zip", entries[1].acquisitionType)
    }

    @Test
    fun `empty feed returns an empty list`() {
        val emptyFeed = """<?xml version="1.0"?><feed xmlns="http://www.w3.org/2005/Atom"></feed>"""
        val entries = parser.parse(emptyFeed)
        assertEquals(0, entries.size)
    }

    @Test
    fun `image link as fallback when no thumbnail present`() {
        val feed = """<?xml version="1.0"?>
<feed xmlns="http://www.w3.org/2005/Atom">
  <entry><title>Test</title><id>urn:t:1</id>
    <link rel="http://opds-spec.org/image" href="/cover/full.jpg" type="image/jpeg"/>
    <link rel="http://opds-spec.org/acquisition" href="/dl/t.epub" type="application/epub+zip"/>
  </entry>
</feed>"""
        val entries = parser.parse(feed)
        assertEquals("/cover/full.jpg", entries[0].coverHref)
    }

    @Test
    fun `parses PSE stream link with count and template`() {
        val feed = """<?xml version="1.0"?>
<feed xmlns="http://www.w3.org/2005/Atom" xmlns:pse="http://vaemendis.net/opds-pse/ns">
  <entry><title>Berserk 01</title><id>urn:bk:1</id>
    <link rel="http://opds-spec.org/acquisition" href="/dl/bk.cbz" type="application/x-cbz"/>
    <link rel="http://vaemendis.net/opds-pse/stream" href="/books/bk/pages/{pageNumber}?zero_based=true" type="image/jpeg" pse:count="42"/>
  </entry>
</feed>"""
        val entries = parser.parse(feed)
        assertEquals(42, entries[0].pseCount)
        assertEquals("/books/bk/pages/{pageNumber}?zero_based=true", entries[0].pseTemplateHref)
    }

    @Test
    fun `entry without PSE has pseCount and template null`() {
        val entries = parser.parse(exampleFeed)
        assertNull(entries[0].pseCount)
        assertNull(entries[0].pseTemplateHref)
    }

    @Test
    fun `parses the navigation subsection link of the series`() {
        val feed = """<?xml version="1.0"?>
<feed xmlns="http://www.w3.org/2005/Atom">
  <entry><title>Attack on Titan</title><id>s-aot</id>
    <link type="application/atom+xml;profile=opds-catalog;kind=navigation" rel="subsection" href="/opds/v1.2/series/s-aot"/></entry>
</feed>"""
        val entries = parser.parse(feed)
        assertEquals("/opds/v1.2/series/s-aot", entries[0].navigationHref)
        assertNull(entries[0].acquisitionHref) // series entry, not a book
    }

    @Test
    fun `parseFeed reads the next cursor of the feed root`() {
        val feed = """<?xml version="1.0"?>
<feed xmlns="http://www.w3.org/2005/Atom">
  <link rel="next" href="/opds/v1.2/series?page=1"/>
  <entry><title>A</title><id>a</id></entry>
</feed>"""
        assertEquals("/opds/v1.2/series?page=1", parser.parseFeed(feed).nextHref)
    }

    @Test
    fun `parseFeed without next link has nextHref null`() {
        assertNull(parser.parseFeed(exampleFeed).nextHref)
    }

    @Test
    fun `recognizes acquisition-open-access rel as acquisition`() {
        // Kavita uses `…/acquisition/open-access` instead of the bare `…/acquisition` (Komga).
        val feed = """<?xml version="1.0"?>
<feed xmlns="http://www.w3.org/2005/Atom">
  <entry><title>Chapter 0</title><id>b-c0</id>
    <link rel="http://opds-spec.org/acquisition/open-access" href="/dl/c0.cbz" type="application/x-cbz"/></entry>
</feed>"""
        val entries = parser.parse(feed)
        assertEquals("/dl/c0.cbz", entries[0].acquisitionHref)
        assertNull(entries[0].navigationHref)
    }

    @Test
    fun `thumbnail takes precedence over image link`() {
        val feed = """<?xml version="1.0"?>
<feed xmlns="http://www.w3.org/2005/Atom">
  <entry><title>Test</title><id>urn:t:1</id>
    <link rel="http://opds-spec.org/image" href="/cover/full.jpg" type="image/jpeg"/>
    <link rel="http://opds-spec.org/image/thumbnail" href="/cover/thumb.jpg" type="image/jpeg"/>
    <link rel="http://opds-spec.org/acquisition" href="/dl/t.epub" type="application/epub+zip"/>
  </entry>
</feed>"""
        val entries = parser.parse(feed)
        assertEquals("/cover/thumb.jpg", entries[0].coverHref)
    }
}
