package com.inkleaf.source.opds

import org.w3c.dom.Document
import org.w3c.dom.Element
import org.w3c.dom.NodeList
import javax.xml.parsers.DocumentBuilderFactory

private const val ATOM_NS = "http://www.w3.org/2005/Atom"
private const val REL_THUMBNAIL = "http://opds-spec.org/image/thumbnail"
private const val REL_IMAGE = "http://opds-spec.org/image"
// Acquisition rels come in several variants: the bare `…/acquisition` (Komga)
// and `…/acquisition/open-access` (Kavita) among others. Match by prefix, otherwise the
// parser misses the download source of some servers.
private const val REL_ACQUISITION_PREFIX = "http://opds-spec.org/acquisition"
// Navigation subsection: leads from the series level to the book level (hierarchical OPDS tree).
private const val REL_SUBSECTION = "subsection"

// OPDS-PSE (Page Streaming Extension, vaemendis.net): allows page-by-page streaming
// instead of a whole-file download. The stream link carries a `{pageNumber}` href template and
// the page count in the `pse:count` attribute (its own namespace).
private const val REL_PSE_STREAM = "http://vaemendis.net/opds-pse/stream"
private const val PSE_NS = "http://vaemendis.net/opds-pse/ns"

/** Sets a parser feature tolerantly — features not supported by the respective parser are ignored. */
private fun DocumentBuilderFactory.trySetFeature(name: String, value: Boolean) {
    runCatching { setFeature(name, value) }
}

/**
 * Parses an OPDS Atom feed (XML string) and returns the contained entries.
 * Uses namespace-aware DOM parsing (JVM built-in).
 */
class OpdsFeedParser {

    /** Parses entries **and** the pagination cursor (`<link rel="next">` of the feed root). */
    fun parseFeed(xml: String): OpdsFeed {
        val doc = parseDocument(xml)
        val entryNodes: NodeList = doc.getElementsByTagNameNS(ATOM_NS, "entry")
        val entries = (0 until entryNodes.length).map { i -> parseEntry(entryNodes.item(i) as Element) }
        return OpdsFeed(entries = entries, nextHref = feedNextHref(doc))
    }

    /** Only the entries (backward compatibility for pure entry consumers). */
    fun parse(xml: String): List<OpdsEntry> = parseFeed(xml).entries

    /**
     * Href of the feed-wide `<link rel="next">` — only **direct** children of the `<feed>` root
     * (entries carry their own links, which do not count here). `null` = last page.
     */
    private fun feedNextHref(doc: Document): String? {
        val root = doc.documentElement ?: return null
        val children = root.childNodes
        for (i in 0 until children.length) {
            val node = children.item(i)
            if (node is Element && node.namespaceURI == ATOM_NS && node.localName == "link" &&
                node.getAttribute("rel") == "next"
            ) {
                return node.getAttribute("href").takeIf { it.isNotEmpty() }
            }
        }
        return null
    }

    private fun parseDocument(xml: String): Document {
        // XXE hardening: OPDS feeds come from foreign servers → disable DTDs and external
        // entities (prevents file leak/SSRF). The feature names are
        // parser-dependent: Android's Harmony parser does not know e.g. `disallow-doctype-decl`
        // and would throw otherwise — hence set each feature individually and tolerantly.
        // The external-entity features decisive for XXE work on both platforms;
        // `isExpandEntityReferences = false` is the platform-independent bolt.
        val factory = DocumentBuilderFactory.newInstance().apply {
            isNamespaceAware = true
            trySetFeature("http://apache.org/xml/features/disallow-doctype-decl", true)
            trySetFeature("http://xml.org/sax/features/external-general-entities", false)
            trySetFeature("http://xml.org/sax/features/external-parameter-entities", false)
            trySetFeature("http://apache.org/xml/features/nonvalidating/load-external-dtd", false)
            // These setters are also partially rejected by Android's parser (UnsupportedOperationException) — tolerant.
            runCatching { isXIncludeAware = false }
            runCatching { isExpandEntityReferences = false }
        }
        return factory.newDocumentBuilder().parse(xml.byteInputStream())
    }

    private fun parseEntry(entry: Element): OpdsEntry {
        val id = entry.getElementsByTagNameNS(ATOM_NS, "id").item(0)?.textContent.orEmpty()
        val title = entry.getElementsByTagNameNS(ATOM_NS, "title").item(0)?.textContent.orEmpty()

        val linkNodes = entry.getElementsByTagNameNS(ATOM_NS, "link")
        val links = (0 until linkNodes.length).map { linkNodes.item(it) as Element }

        val thumbnailHref = links.firstOrNull { it.getAttribute("rel") == REL_THUMBNAIL }
            ?.getAttribute("href")?.takeIf { it.isNotEmpty() }
        val imageHref = links.firstOrNull { it.getAttribute("rel") == REL_IMAGE }
            ?.getAttribute("href")?.takeIf { it.isNotEmpty() }
        val coverHref = thumbnailHref ?: imageHref

        val acquisitionLink = links.firstOrNull { it.getAttribute("rel").startsWith(REL_ACQUISITION_PREFIX) }
        val acquisitionHref = acquisitionLink?.getAttribute("href")?.takeIf { it.isNotEmpty() }
        val acquisitionType = acquisitionLink?.getAttribute("type")?.takeIf { it.isNotEmpty() }

        // Navigation link (subsection): only relevant when the entry is NOT a book —
        // it points to the series' acquisition feed (drill-down in the hierarchical catalog).
        val navigationHref = links.firstOrNull { it.getAttribute("rel") == REL_SUBSECTION }
            ?.getAttribute("href")?.takeIf { it.isNotEmpty() }

        val pseLink = links.firstOrNull { it.getAttribute("rel") == REL_PSE_STREAM }
        val pseTemplateHref = pseLink?.getAttribute("href")?.takeIf { it.isNotEmpty() }
        // `pse:count` lives in the PSE namespace. Read namespace-aware, with a fallback to the
        // qualified name for parsers that do not deliver the attribute namespace-bound.
        val pseCount = pseLink
            ?.let { it.getAttributeNS(PSE_NS, "count").ifEmpty { it.getAttribute("pse:count") } }
            ?.takeIf { it.isNotEmpty() }
            ?.toIntOrNull()

        return OpdsEntry(
            id = id,
            title = title,
            coverHref = coverHref,
            acquisitionHref = acquisitionHref,
            acquisitionType = acquisitionType,
            pseCount = pseCount,
            pseTemplateHref = pseTemplateHref,
            navigationHref = navigationHref,
        )
    }
}
