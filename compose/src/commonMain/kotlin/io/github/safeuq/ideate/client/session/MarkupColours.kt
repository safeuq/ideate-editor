package io.github.safeuq.ideate.client.session

/** A coloured part of a text, with the [keys] of its colour, the first one wins. */
class ColouredPart(val start: Int, val end: Int, val keys: List<String>)

/** The colours of formatted JSON, as `JsonSyntaxHighlighterFactory` has them. */
fun jsonColours(text: String): List<ColouredPart> = buildList {
  fun add(start: Int, end: Int, vararg keys: String) = add(ColouredPart(start, end, keys.toList()))
  var at = 0
  while (at < text.length) {
    val start = at++
    when (val character = text[start]) {
      '"' -> {
        while (at < text.length && text[at] != '"') at += if (text[at] == '\\') 2 else 1
        at = (at + 1).coerceAtMost(text.length)
        // The formatted text has " : " behind each name and nowhere else outside a string.
        if (text.startsWith(" :", at)) add(start, at, "JSON.PROPERTY_KEY", "DEFAULT_INSTANCE_FIELD")
        else add(start, at, "JSON.STRING", "DEFAULT_STRING")
      }
      '{',
      '}' -> add(start, at, "JSON.BRACES", "DEFAULT_BRACES")
      '[',
      ']' -> add(start, at, "JSON.BRACKETS", "DEFAULT_BRACKETS")
      ',' -> add(start, at, "JSON.COMMA", "DEFAULT_COMMA")
      ':' -> add(start, at, "JSON.COLON", "DEFAULT_SEMICOLON")
      else ->
        if (character == '-' || character.isLetterOrDigit()) {
          while (at < text.length && (text[at].isLetterOrDigit() || text[at] in "+-.")) at++
          if (character.isLetter()) add(start, at, "JSON.KEYWORD", "DEFAULT_KEYWORD")
          else add(start, at, "JSON.NUMBER", "DEFAULT_NUMBER")
        }
    }
  }
}

/** The colours of formatted XML, as `XmlHighlighterColors` has them. */
fun xmlColours(text: String): List<ColouredPart> = buildList {
  fun add(start: Int, end: Int, vararg keys: String) = add(ColouredPart(start, end, keys.toList()))
  var at = 0
  while (true) {
    val start = text.indexOf('<', at)
    if (start < 0) break
    fun endOf(mark: String) =
      text.indexOf(mark, start).let { if (it < 0) text.length else it + mark.length }
    if (text.startsWith("<!--", start)) {
      at = endOf("-->")
      add(start, at, "XML_COMMENT", "DEFAULT_LINE_COMMENT")
      continue
    }
    if (text.startsWith("<![CDATA[", start)) {
      at = endOf("]]>")
      continue
    }
    at = endOf(">")
    add(start, at, "XML_TAG", "DEFAULT_TAG")
    val tag = text.substring(start, at)
    fun add(range: IntRange, vararg keys: String) =
      add(start + range.first, start + range.last + 1, *keys)
    val name = XML_NAME.find(tag) ?: continue
    add(name.range, "XML_TAG_NAME", "DEFAULT_KEYWORD")
    for (attribute in XML_ATTRIBUTE.findAll(tag, name.range.last + 1)) {
      add(attribute.groups[1]!!.range, "XML_ATTRIBUTE_NAME", "DEFAULT_ATTRIBUTE")
      add(attribute.groups[2]!!.range, "XML_ATTRIBUTE_VALUE", "DEFAULT_STRING")
    }
  }
}

private val XML_NAME = Regex("""[\w:.-]+""")
private val XML_ATTRIBUTE = Regex("""([\w:.-]+)=("[^"]*")""")
