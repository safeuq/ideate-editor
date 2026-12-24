package io.github.safeuq.ideate.client.session

import java.io.StringReader
import java.io.StringWriter
import java.net.URLDecoder
import javax.xml.parsers.DocumentBuilderFactory
import javax.xml.transform.OutputKeys
import javax.xml.transform.TransformerFactory
import javax.xml.transform.dom.DOMSource
import javax.xml.transform.stream.StreamResult
import kotlin.io.encoding.Base64
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import org.xml.sax.InputSource

/** One way to show a value's text (`VisualizedContentTab`): [text] is formatted for [kind]. */
data class VisualizedText(val kind: Kind, val text: String) {
  /** In the order of the tabs, as `intellij.platform.debugger.impl.ui.xml` registers them. */
  enum class Kind {
    HTML,
    XML,
    JSON,
    JWT,
    URL,
    RAW,
  }
}

/**
 * The tabs for a value's [text] (`VisualizedTextPopupUtil.collectVisualizedTabs`), the text itself
 * always last. Example: `{"a":1}` gives JSON and RAW, `total` only RAW.
 */
fun visualizedTexts(text: String): List<VisualizedText> {
  if (text.length > MOST_CHARACTERS) return listOf(VisualizedText(VisualizedText.Kind.RAW, text))
  return listOfNotNull(
    text.takeIf(::isHtml)?.let { VisualizedText(VisualizedText.Kind.HTML, it) },
    formattedXml(text)?.let { VisualizedText(VisualizedText.Kind.XML, it) },
    formattedJson(text)?.let { VisualizedText(VisualizedText.Kind.JSON, it) },
    formattedJwt(text)?.let { VisualizedText(VisualizedText.Kind.JWT, it) },
    decodedUrl(text)?.let { VisualizedText(VisualizedText.Kind.URL, it) },
    VisualizedText(VisualizedText.Kind.RAW, text),
  )
}

private fun startsWith(text: String, vararg first: Char) =
  text.firstOrNull { !it.isWhitespace() } in first.toSet()

/** `HtmlTextVisualizer`: a known tag within the first 1,024 characters. */
private fun isHtml(text: String) =
  startsWith(text, '<') && HTML_TAG.containsMatchIn(text.take(1_024))

/** `XmlTextVisualizer`. */
private fun formattedXml(text: String): String? {
  if (!startsWith(text, '<')) return null
  // Any parser error means that the text isn't XML.
  return runCatching {
    val factory = DocumentBuilderFactory.newInstance()
    factory.isExpandEntityReferences = false
    val builder = factory.newDocumentBuilder()
    // The text can come from anywhere: it must not make Ideate read files or addresses.
    builder.setEntityResolver { _, _ -> InputSource(StringReader("")) }
    builder.setErrorHandler(null)
    val document = builder.parse(InputSource(StringReader(text)))
    val transformer = TransformerFactory.newInstance().newTransformer()
    transformer.setOutputProperty(OutputKeys.INDENT, "yes")
    // The default of the desktop's Java; Android's is 0.
    transformer.setOutputProperty("{http://xml.apache.org/xslt}indent-amount", "4")
    val formatted = StringWriter()
    transformer.transform(DOMSource(document), StreamResult(formatted))
    formatted.toString()
  }
    .getOrNull()
}

/** `JsonTextVisualizer`: only an object or an array with something in it. */
private fun formattedJson(text: String): String? {
  if (!startsWith(text, '[', '{') || text == "[]" || text == "{}") return null
  return parsedJson(text)?.let { buildString { appendJson(it, "") } }
}

/** `JwtTextVisualizer`: header, payload and signature of `xxxxx.yyyyy.zzzzz`. */
private fun formattedJwt(text: String): String? {
  val parts = text.split('.')
  if (parts.size != 3) return null
  fun part(index: Int) = runCatching {
    BASE64.decode(parts[index]).decodeToString()
  }
    .getOrNull()
    ?.let(::parsedJson)
  val token =
    JsonObject(
      linkedMapOf(
        "header" to (part(0) ?: return null),
        "payload" to (part(1) ?: return null),
        "signature" to JsonPrimitive(parts[2]),
      ),
    )
  return buildString { appendJson(token, "") }
}

/** `UrlEncodedTextVisualizer`. */
private fun decodedUrl(text: String): String? {
  if ('%' !in text) return null
  return runCatching { URLDecoder.decode(text, "UTF-8") }.getOrNull()?.takeIf { it != text }
}

private fun parsedJson(text: String): JsonElement? =
  try {
    Json.parseToJsonElement(text).takeIf(::isStrict)
  } catch (_: SerializationException) {
    null
  }

/** kotlinx.serialization takes any word for a value, e.g. `{a: b}`; Jackson doesn't. */
private fun isStrict(element: JsonElement): Boolean =
  when (element) {
    is JsonObject -> element.values.all(::isStrict)
    is JsonArray -> element.all(::isStrict)
    is JsonPrimitive -> element.isString || JSON_WORD.matches(element.content)
  }

/** As Jackson's `DefaultPrettyPrinter`: an array stays on its line, `"a" : [ 1, 2 ]`. */
private fun StringBuilder.appendJson(element: JsonElement, indent: String) {
  when (element) {
    is JsonObject -> {
      if (element.isEmpty()) {
        append("{ }")
        return
      }
      val inner = "$indent  "
      element.entries.forEachIndexed { index, (name, value) ->
        append(if (index == 0) "{\n" else ",\n").append(inner)
        append(JsonPrimitive(name)).append(" : ")
        appendJson(value, inner)
      }
      append('\n').append(indent).append('}')
    }
    is JsonArray -> {
      append("[ ")
      element.forEachIndexed { index, value ->
        if (index > 0) append(", ")
        appendJson(value, indent)
      }
      append(if (element.isEmpty()) "]" else " ]")
    }
    is JsonPrimitive -> append(element)
  }
}

/** `FileSizeLimit.getDefaultContentLoadLimit`. */
private const val MOST_CHARACTERS = 20 * 1024 * 1024

private val JSON_WORD = Regex("""true|false|null|-?(0|[1-9]\d*)(\.\d+)?([eE][+-]?\d+)?""")

private val BASE64 = Base64.withPadding(Base64.PaddingOption.ABSENT_OPTIONAL)

private val HTML_TAG =
  Regex(
    "<(" +
      ("a abbr acronym address applet area article aside audio b base basefont bdi bdo big " +
          "blockquote body br button canvas caption center cite code col colgroup data datalist " +
          "dd del details dfn dialog dir div dl dt em embed fieldset figcaption figure font " +
          "footer form frame frameset h1 h2 h3 h4 h5 h6 head header hr html i iframe img input " +
          "ins kbd label legend li link main map mark meta meter nav noframes noscript object " +
          "ol optgroup option output p param picture pre progress q rp rt ruby s samp script " +
          "section select small source span strike strong style sub summary sup svg table tbody " +
          "td template textarea tfoot th thead time title tr track tt u ul var video wbr")
        .replace(' ', '|') +
      ")[ >/]",
  )
