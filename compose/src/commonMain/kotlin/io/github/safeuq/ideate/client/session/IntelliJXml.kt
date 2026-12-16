package io.github.safeuq.ideate.client.session

import org.w3c.dom.CDATASection
import org.w3c.dom.Comment
import org.w3c.dom.Element
import org.w3c.dom.Node
import org.w3c.dom.Text

/**
 * The key of the element user data holding its attribute names in source order, as the SAX parse
 * records them (issue 363): the JDK's `NamedNodeMap` iterates attributes in alphabetical order,
 * while IntelliJ writes them in the order they stand (`<file pinned="true" current-in-tab="true">`
 * keeps that order back, `JbXmlOutputter.printAttributes`, `JbXmlOutputter.kt:305`). A new
 * attribute set on a stored element has no recorded position and goes after the recorded ones, in
 * DOM order.
 */
internal const val ATTRIBUTE_ORDER = "ideate-attribute-order"

/**
 * Writes [element] and its subtree the way IntelliJ writes the workspace files, as `JbXmlOutputter`
 * (JetBrains Client, `platform/projectModel-impl`,
 * `com/intellij/configurationStore/JbXmlOutputter.kt`) does with `JDOMUtil.DEFAULT_FORMAT` (two
 * spaces of indent, `Format.TextMode.TRIM`, line separator `\n`, `JDOMUtil.java:563`): no XML
 * declaration, no newline at the end, an element without content as `<tag />` with the space
 * (`printElementImpl` + `writeContent`'s empty branch, :132 and :158), an element with only text or
 * CDATA content with the text inline (:158 and `printTextRange` :254), and an element with element
 * children with each child on its own line (:201). A comment is `<!--text-->` on its own line; the
 * real outputter drops comments from mixed content, which the workspace files never carry.
 * Attribute values are escaped by `JDOMUtil.escapeText(value, false, true)` (`escapeChar`,
 * `JDOMUtil.java:587`): `&`, `<`, `>`, `"`, `\n` as `&#10;`, `\r` as `&#13;`, `\t` as `&#9;`; text
 * by the same without the line-end escapes (MyXMLOutputter, :641 and :646).
 */
internal fun writeXml(element: Element, out: Appendable, level: Int) {
  out.append('<').append(element.tagName)
  appendAttributes(element, out)
  if (writeContent(element, out, level)) out.append("</").append(element.tagName).append('>')
}

/** The element's children; `false` when the element stayed empty and wrote ` />`. */
private fun writeContent(element: Element, out: Appendable, level: Int): Boolean {
  val children = (0 until element.childNodes.length).map { element.childNodes.item(it) }
  val block = children.filter { it is Element || it is Comment }
  if (block.isEmpty() && children.all { it.textContent.trim().isEmpty() }) {
    out.append(" />")
    return false
  }
  out.append('>')
  if (block.isEmpty()) {
    printTextRange(children, out)
  } else {
    newline(out)
    printContentRange(children, out, level + 1)
    newline(out)
    indent(out, level)
  }
  return true
}

/** Children on lines of their own; text and CDATA runs inline, `printContentRange` :201. */
private fun printContentRange(children: List<Node>, out: Appendable, level: Int) {
  var index = 0
  var first = true
  while (index < children.size) {
    if (children[index] is Text || children[index] is CDATASection) {
      val start = index
      while (
        index < children.size && (children[index] is Text || children[index] is CDATASection)
      ) {
        index++
      }
      if (children.subList(start, index).all { it.textContent.trim().isEmpty() }) continue
      if (!first) newline(out)
      indent(out, level)
      printTextRange(children.subList(start, index), out)
    } else {
      val node = children[index]
      if (!first) newline(out)
      indent(out, level)
      when (node) {
        is Element -> writeXml(node, out, level)
        is Comment -> out.append("<!--").append(node.data).append("-->")
        else -> {}
      }
      index++
    }
    first = false
  }
}

/**
 * One line of text or CDATA, each trimmed, `printTextRange` :254 with `TextMode.TRIM`: a node
 * touching a previous one with XML whitespace in between is padded with a space (:254), a
 * CDATASection is written raw (`printCDATA` :83), text escaped (`printString` :103).
 */
private fun printTextRange(nodes: List<Node>, out: Appendable) {
  var previous: String? = null
  for (node in nodes) {
    val next = node.textContent
    if (next.isEmpty()) continue
    val trimmed = next.trim()
    if (trimmed.isEmpty()) continue
    if (previous != null && (endsWithWhite(previous) || startsWithWhite(next))) out.append(' ')
    if (node is CDATASection) out.append("<![CDATA[").append(trimmed).append("]]>")
    else out.append(escapeText(trimmed))
    previous = trimmed
  }
}

/**
 * The attributes with their recorded source order first, then the ones the record does not know
 * (new attributes) in DOM order, `printAttributes` :305: ` name="value"` with the value escaped.
 */
private fun appendAttributes(element: Element, out: Appendable) {
  val recorded =
    (element.getUserData(ATTRIBUTE_ORDER) as? List<*>)?.filterIsInstance<String>().orEmpty()
  val written = mutableSetOf<String>()
  for (name in recorded) {
    if (element.hasAttribute(name)) {
      out
        .append(' ')
        .append(name)
        .append("=\"")
        .append(escapeAttribute(element.getAttribute(name)))
        .append('"')
      written += name
    }
  }
  val attributes = element.attributes
  for (index in 0 until attributes.length) {
    val attribute = attributes.item(index)
    if (attribute.nodeName in written) continue
    out
      .append(' ')
      .append(attribute.nodeName)
      .append("=\"")
      .append(escapeAttribute(attribute.nodeValue))
      .append('"')
  }
}

/** IntelliJ's `newline`, :333: the line separator when the format indents. */
private fun newline(out: Appendable) {
  out.append('\n')
}

/** IntelliJ's `indent`, :345: two spaces per level. */
private fun indent(out: Appendable, level: Int) {
  repeat(level) { out.append("  ") }
}

private fun startsWithWhite(text: String): Boolean = text.isNotEmpty() && text[0].isXmlWhitespace()

private fun endsWithWhite(text: String): Boolean =
  text.isNotEmpty() && text[text.length - 1].isXmlWhitespace()

/** `Verifier.isXMLWhitespace`, `JbXmlOutputter.kt:498` and :503. */
private fun Char.isXmlWhitespace() = this == ' ' || this == '\t' || this == '\r' || this == '\n'

/** `JDOMUtil.escapeText(value, false, true)`, attributes, `JDOMUtil.java:622` and :587. */
private fun escapeAttribute(value: String): String =
  value
    .replace("&", "&amp;")
    .replace("<", "&lt;")
    .replace(">", "&gt;")
    .replace("\"", "&quot;")
    .replace("\n", "&#10;")
    .replace("\r", "&#13;")
    .replace("\t", "&#9;")

/** `JDOMUtil.escapeText(value, false, false)`, text: no line-end escapes (:622 and :587). */
private fun escapeText(value: String): String =
  value.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\"", "&quot;")
