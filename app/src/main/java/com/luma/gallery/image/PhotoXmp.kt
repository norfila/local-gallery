package com.luma.gallery.image

import com.luma.gallery.data.MetadataRating
import java.io.StringReader
import javax.xml.parsers.DocumentBuilderFactory
import org.w3c.dom.Element
import org.w3c.dom.Node
import org.xml.sax.InputSource

/**
 * The part of a photo's XMP packet that is still true once the photo has been edited: rating, title, description,
 * keywords, author, rights and place names. What describes the picture itself or other parts of the file (faces and their
 * places, camera and depth data, the brightness map, a motion photo's video) no longer fits and is left out.
 */
internal object PhotoXmp {
    private const val RDF = "http://www.w3.org/1999/02/22-rdf-syntax-ns#"
    private const val XMP = "http://ns.adobe.com/xap/1.0/"
    private const val XML = "http://www.w3.org/XML/1998/namespace"
    private const val XMLNS = "http://www.w3.org/2000/xmlns/"
    private val kept = setOf(
        XMP,
        "http://ns.adobe.com/xap/1.0/rights/",
        "http://purl.org/dc/elements/1.1/",
        "http://ns.adobe.com/photoshop/1.0/",
        "http://ns.adobe.com/lightroom/1.0/",
        "http://iptc.org/std/Iptc4xmpCore/1.0/xmlns/",
        "http://ns.microsoft.com/photo/1.0/",
    )
    /** The type of the old file and its preview picture. */
    private val dropped = setOf("format", "Thumbnails")
    /** What fits into a JPEG's one XMP segment, with room to spare. */
    private const val MAX_PACKET = 60_000

    /**
     * The packet for an edited photo: what [original] (the old photo's packet) and [rating] say, added to [written], the
     * packet the new file already has. Null when there is nothing to say.
     */
    fun forEdited(original: String?, rating: Int?, written: String?): String? {
        fun joined(added: String): String {
            val end = written?.lastIndexOf("</rdf:RDF>") ?: -1
            return if (end >= 0) written!!.substring(0, end) + added + written.substring(end) else packet(added)
        }
        val stars = if (rating != null && rating > 0) """<rdf:Description xmlns:rdf="$RDF" rdf:about="" xmlns:xmp="$XMP" xmp:Rating="$rating"/>""" else ""
        val descriptions = original?.let(::descriptions).orEmpty()
        val all = if (MetadataRating.fromXmp(packet(descriptions)) == null) descriptions + stars else descriptions
        // A packet that is too long for the file keeps at least the rating.
        return sequenceOf(all, stars).filter(String::isNotEmpty).map(::joined).firstOrNull { it.length <= MAX_PACKET } ?: written
    }

    private fun packet(descriptions: String) = """<x:xmpmeta xmlns:x="adobe:ns:meta/"><rdf:RDF xmlns:rdf="$RDF">$descriptions</rdf:RDF></x:xmpmeta>"""

    private fun descriptions(xml: String): String {
        if (xml.length > MetadataRating.MAX_METADATA_BYTES || xml.contains("<!DOCTYPE", ignoreCase = true)) return ""
        return runCatching {
            val document = DocumentBuilderFactory.newInstance().apply { isNamespaceAware = true }.newDocumentBuilder()
                .parse(InputSource(StringReader(xml.trim('\uFEFF', '\u0000', ' ', '\n', '\r', '\t'))))
            val found = document.getElementsByTagNameNS(RDF, "RDF").item(0) ?: return@runCatching ""
            buildString {
                found.children().filterIsInstance<Element>().filter { it.namespaceURI == RDF && it.localName == "Description" }.forEach { description ->
                    val attributes = description.attributeNodes().filter(::stays)
                    val children = description.children().filter { it is Element && stays(it) }
                    if (attributes.isNotEmpty() || children.isNotEmpty())
                        write(description, attributes + description.attributeNodes().filter { it.namespaceURI == RDF }, children)
                }
            }
        }.getOrDefault("")
    }

    private fun stays(node: Node) = node.namespaceURI in kept && node.localName !in dropped

    private fun Node.children(): List<Node> = (0 until childNodes.length).map(childNodes::item)
    private fun Node.attributeNodes(): List<Node> = (0 until attributes.length).map(attributes::item)

    /** Every element names the namespaces it uses itself, as the elements around it are not all taken over. */
    private fun StringBuilder.write(element: Node, attributes: List<Node>, children: List<Node>) {
        append('<').append(element.nodeName)
        (attributes + element).filter { it.namespaceURI != null && it.namespaceURI != XML }.associate { it.prefix to it.namespaceURI }
            .forEach { (prefix, uri) -> append(if (prefix == null) " xmlns=\"" else " xmlns:$prefix=\""); text(uri); append('"') }
        attributes.forEach { append(' ').append(it.nodeName).append("=\""); text(it.nodeValue); append('"') }
        append('>')
        children.forEach { child ->
            when (child.nodeType) {
                Node.ELEMENT_NODE -> write(child, child.attributeNodes().filter { it.namespaceURI != XMLNS }, child.children())
                Node.TEXT_NODE, Node.CDATA_SECTION_NODE -> text(child.nodeValue)
            }
        }
        append("</").append(element.nodeName).append('>')
    }

    /** Plain ASCII, the only thing ExifInterface can write into a packet; other letters go in as their numbers. */
    private fun StringBuilder.text(value: String) = value.codePoints().forEach { code ->
        if (code in 32..126 && code.toChar() !in "<>&\"") append(code.toChar()) else append("&#").append(code).append(';')
    }
}
