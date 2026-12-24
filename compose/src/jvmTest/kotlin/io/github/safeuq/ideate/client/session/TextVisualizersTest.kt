package io.github.safeuq.ideate.client.session

import io.github.safeuq.ideate.client.session.VisualizedText.Kind
import kotlin.io.path.createTempFile
import kotlin.io.path.deleteExisting
import kotlin.io.path.writeText
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse

class TextVisualizersTest {
  private fun kinds(text: String) = visualizedTexts(text).map { it.kind }

  private fun text(kind: Kind, text: String) =
    visualizedTexts(text).single { it.kind == kind }.text.replace("\r\n", "\n")

  /**
   * The popup of a long value always showed the plain text. The cases are those of IntelliJ's
   * `JsonTextVisualizerTest`, and what kotlinx.serialization reads but Jackson doesn't.
   *
   * Bug: https://github.com/safeuq/ideate-editor/issues/570
   */
  @Test
  fun jsonIsFormattedAsIntelliJDoes() {
    assertEquals(
      """
      {
        "a" : 37,
        "b" : "f\"oo",
        "c" : [ 1.50, {
          "d" : null
        }, [ ] ],
        "e" : { }
      }
      """
        .trimIndent(),
      text(
        Kind.JSON,
        """ {"a": 37,${"\r\n"}"b": "f\"oo", "c": [1.50, {"d": null}, []], "e": {}} """,
      ),
    )
    for (other in
      listOf("Hello, world!", "123", "[]", "{}", "{\"a\": b}", "[1] 2", "{", "")) assertEquals(
      listOf(Kind.RAW),
      kinds(other),
      other,
    )
  }

  /**
   * The cases of IntelliJ's `XmlTextVisualizerTest` and `HtmlTextVisualizerTest`.
   *
   * Bug: https://github.com/safeuq/ideate-editor/issues/570
   */
  @Test
  fun xmlAndHtmlAreFound() {
    assertEquals(
      """
      <?xml version="1.0" encoding="UTF-8" standalone="no"?>
      <note>
          <to>Tove</to>
          <heading type="reminder">Don't forget</heading>
      </note>

      """
        .trimIndent(),
      text(Kind.XML, "<note><to>Tove</to><heading type=\"reminder\">Don't forget</heading></note>"),
    )
    assertEquals(listOf(Kind.XML, Kind.RAW), kinds("<note><to>Tove</to></note>"))
    assertEquals(listOf(Kind.HTML, Kind.XML, Kind.RAW), kinds(" <p>Hello, world!</p> "))
    assertEquals(listOf(Kind.HTML, Kind.RAW), kinds("<p>Hello, <b>world</b>!"))
    assertEquals(listOf(Kind.RAW), kinds("Hello, <b>world</b>!"))
    assertEquals(listOf(Kind.RAW), kinds("<unknown:a x:b=\"1\"><c></unknown:a>"))
  }

  /**
   * A value's XML must not make Ideate read a file.
   *
   * Bug: https://github.com/safeuq/ideate-editor/issues/570
   */
  @Test
  fun xmlReadsNoFile() {
    val secret = createTempFile("visualizer")
    try {
      secret.writeText("not for the popup")
      val shown =
        visualizedTexts(
          "<!DOCTYPE a [<!ENTITY file SYSTEM \"${secret.toUri()}\">]><a><b>&file;</b></a>",
        )
      assertFalse(shown.any { "not for the popup" in it.text })
    } finally {
      secret.deleteExisting()
    }
  }

  /**
   * The cases of IntelliJ's `JwtTextVisualizerTest` and `UrlEncodedTextVisualizerTest`.
   *
   * Bug: https://github.com/safeuq/ideate-editor/issues/570
   */
  @Test
  fun tokensAndAddressesAreDecoded() {
    assertEquals(
      """
      {
        "header" : {
          "alg" : "HS256"
        },
        "payload" : {
          "sub" : "12"
        },
        "signature" : "abc"
      }
      """
        .trimIndent(),
      text(Kind.JWT, "eyJhbGciOiJIUzI1NiJ9.eyJzdWIiOiIxMiJ9.abc"),
    )
    assertEquals(listOf(Kind.RAW), kinds("Hello.world.!"))
    assertEquals("a?q=Hello, world!", text(Kind.URL, "a?q=Hello%2C+world%21"))
    assertEquals(listOf(Kind.RAW), kinds("123+456"))
    assertEquals(listOf(Kind.RAW), kinds("100%"))
  }

  /**
   * The formatted text has the editor's colours; a word in a string is no keyword.
   *
   * Bug: https://github.com/safeuq/ideate-editor/issues/570
   */
  @Test
  fun formattedTextsHaveColours() {
    fun parts(text: String, colours: List<ColouredPart>) = colours.map {
      text.substring(it.start, it.end) to it.keys.first()
    }
    val json = """{ "a\"" : [ "true", -1.5e3, null ] }"""
    assertEquals(
      listOf(
        "{" to "JSON.BRACES",
        "\"a\\\"\"" to "JSON.PROPERTY_KEY",
        ":" to "JSON.COLON",
        "[" to "JSON.BRACKETS",
        "\"true\"" to "JSON.STRING",
        "," to "JSON.COMMA",
        "-1.5e3" to "JSON.NUMBER",
        "," to "JSON.COMMA",
        "null" to "JSON.KEYWORD",
        "]" to "JSON.BRACKETS",
        "}" to "JSON.BRACES",
      ),
      parts(json, jsonColours(json)),
    )
    val xml = "<!-- <b> --><a x=\"1\">t</a>"
    assertEquals(
      listOf(
        "<!-- <b> -->" to "XML_COMMENT",
        "<a x=\"1\">" to "XML_TAG",
        "a" to "XML_TAG_NAME",
        "x" to "XML_ATTRIBUTE_NAME",
        "\"1\"" to "XML_ATTRIBUTE_VALUE",
        "</a>" to "XML_TAG",
        "a" to "XML_TAG_NAME",
      ),
      parts(xml, xmlColours(xml)),
    )
  }
}
