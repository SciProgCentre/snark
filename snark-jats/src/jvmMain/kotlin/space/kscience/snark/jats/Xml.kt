package space.kscience.snark.jats

import java.io.Writer
import javax.xml.XMLConstants
import javax.xml.stream.XMLOutputFactory
import javax.xml.stream.XMLStreamWriter

// LLM generated code: a small XML tree and its deterministic serialization for the JATS writer (R0-09 T1)

/** Namespaces of a JATS article by prefix, in the order they are declared on the root element. */
internal val NAMESPACES: Map<String, String> = linkedMapOf(
    "ali" to "http://www.niso.org/schemas/ali/1.0/",
    "mml" to "http://www.w3.org/1998/Math/MathML",
    "xlink" to "http://www.w3.org/1999/xlink",
)

/** JATS elements that stand inside a line of text: an element with one of them as a child is not indented. */
private val INLINE_ELEMENTS = setOf(
    "bold", "ext-link", "inline-formula", "inline-graphic", "italic", "monospace", "sc", "sub", "sup", "underline", "xref",
)

/** Elements without text of their own: always indented, even with an inline child such as the `xref` of a contributor. */
private val ELEMENT_ONLY = setOf("contrib")

internal sealed interface XmlNode

internal class XmlText(val text: String) : XmlNode

/**
 * An element with a qualified [name] (`ali:license_ref`) and attributes in the order they are written.
 */
internal class XmlElement(val name: String, val attributes: List<Pair<String, String>> = emptyList()) : XmlNode {
    val children: MutableList<XmlNode> = mutableListOf()

    /** Appends an element; attributes with a null value are left out. */
    fun element(name: String, vararg attributes: Pair<String, String?>, block: XmlElement.() -> Unit = {}): XmlElement =
        XmlElement(name, attributes.mapNotNull { (key, value) -> value?.let { key to it } }).apply(block)
            .also { children += it }

    /** Appends an element that holds only [text]. */
    fun text(name: String, text: String, vararg attributes: Pair<String, String?>): XmlElement =
        element(name, *attributes) { text(text) }

    fun text(text: String) {
        if (text.isNotEmpty()) children += XmlText(text)
    }
}

private fun XMLStreamWriter.start(name: String, empty: Boolean) {
    val prefix = name.substringBefore(':', "")
    val local = name.substringAfter(':')
    when {
        prefix.isEmpty() -> if (empty) writeEmptyElement(local) else writeStartElement(local)
        empty -> writeEmptyElement(prefix, local, NAMESPACES.getValue(prefix))
        else -> writeStartElement(prefix, local, NAMESPACES.getValue(prefix))
    }
}

private fun XMLStreamWriter.attribute(name: String, value: String) {
    val prefix = name.substringBefore(':', "")
    val local = name.substringAfter(':')
    when (prefix) {
        "" -> writeAttribute(local, value)
        "xml" -> writeAttribute(prefix, XMLConstants.XML_NS_URI, local, value)
        else -> writeAttribute(prefix, NAMESPACES.getValue(prefix), local, value)
    }
}

/**
 * Writes [element]. An element whose children are all elements, none of them inline, has them on their own lines, indented by two spaces
 * per level; an element with text keeps its content on one line, so no space is added to mixed content.
 */
private fun XMLStreamWriter.write(element: XmlElement, depth: Int, inline: Boolean, root: Boolean = false) {
    start(element.name, element.children.isEmpty())
    if (root) NAMESPACES.forEach { (prefix, uri) -> writeNamespace(prefix, uri) }
    element.attributes.forEach { (name, value) -> attribute(name, value) }
    if (element.children.isEmpty()) return
    // MathML is written on one line: a space between its elements means nothing, and formulas stay compact
    val block = !inline && !element.name.startsWith("mml:") && element.children.all { it is XmlElement && (element.name in ELEMENT_ONLY || it.name !in INLINE_ELEMENTS) }
    element.children.forEach { child ->
        if (block) writeCharacters("\n" + "  ".repeat(depth + 1))
        when (child) {
            is XmlText -> writeCharacters(child.text)
            is XmlElement -> write(child, depth + 1, !block)
        }
    }
    if (block) writeCharacters("\n" + "  ".repeat(depth))
    writeEndElement()
}

/** Writes the document with the [root] element: an XML declaration, UTF-8, `\n` line ends, a final line end. */
internal fun writeXml(root: XmlElement, out: Writer) {
    out.write("<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n")
    val writer = XMLOutputFactory.newDefaultFactory().createXMLStreamWriter(out)
    writer.write(root, 0, inline = false, root = true)
    writer.flush()
    writer.close()
    out.write("\n")
}
