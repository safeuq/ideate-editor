package io.github.safeuq.ideate.client.session

import kotlin.test.Test
import kotlin.test.assertEquals

class SyntaxColoursTest {
  /** The coloured tokens as text and the first key of each chain. */
  private fun colours(path: String, text: String) =
    syntaxColours(path, text).map { highlight ->
      text.substring(highlight.start, highlight.end) to
        highlight.keyChains.joinToString("+") { it.first() }
    }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/836
   *
   * A JSON file without a tab has `JsonSyntaxHighlighterFactory`'s colours.
   */
  @Test
  fun aJsonFileHasItsColours() {
    assertEquals(
      listOf(
        "{" to "JSON.BRACES",
        "\"a\"" to "JSON.STRING",
        ":" to "JSON.COLON",
        "[" to "JSON.BRACKETS",
        "1" to "JSON.NUMBER",
        "," to "JSON.COMMA",
        "true" to "JSON.KEYWORD",
        "]" to "JSON.BRACKETS",
        "}" to "JSON.BRACES",
      ),
      colours("/package.json", """{"a": [1, true]}"""),
    )
    assertEquals(
      listOf("'a'" to "JSON.STRING", "// b" to "JSON.LINE_COMMENT"),
      colours("/a.json5", "'a' // b"),
    )
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/836
   *
   * A YAML file without a tab has `YAMLSyntaxHighlighter`'s colours.
   */
  @Test
  fun aYamlFileHasItsColours() {
    assertEquals(
      listOf(
        "# c" to "YAML_COMMENT",
        "a" to "YAML_SCALAR_KEY",
        ":" to "YAML_SIGN",
        "b" to "YAML_TEXT",
        "l" to "YAML_SCALAR_KEY",
        ":" to "YAML_SIGN",
        "-" to "YAML_SIGN",
        "\"s\"" to "YAML_SCALAR_DSTRING",
      ),
      colours("/a.yml", "# c\na: b\nl:\n  - \"s\"\n"),
    )
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/836
   *
   * An XML file without a tab has `XmlFileHighlighter`'s colours; a tag's name isn't an attribute's
   * (`XmlHighlightingLexer`).
   */
  @Test
  fun anXmlFileHasItsColours() {
    assertEquals(
      listOf(
        "<" to "XML_TAG",
        "a" to "XML_TAG+XML_TAG_NAME",
        " " to "XML_TAG",
        "b" to "XML_TAG+XML_ATTRIBUTE_NAME",
        "=" to "XML_TAG+XML_ATTRIBUTE_VALUE",
        "\"" to "XML_TAG+XML_ATTRIBUTE_VALUE",
        "c" to "XML_TAG+XML_ATTRIBUTE_VALUE",
        "\"" to "XML_TAG+XML_ATTRIBUTE_VALUE",
        ">" to "XML_TAG",
        "d" to "XML_TAG_DATA",
        "<!--" to "XML_COMMENT",
        "e" to "XML_COMMENT",
        "-->" to "XML_COMMENT",
        "</" to "XML_TAG",
        "a" to "XML_TAG+XML_TAG_NAME",
        ">" to "XML_TAG",
      ),
      colours("/pom.xml", "<a b=\"c\">d<!--e--></a>"),
    )
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/836
   *
   * A lexer that fails, or whose class doesn't load, leaves the text without colours.
   */
  @Test
  fun aLexerThatFailsLeavesTheTextPlain() {
    assertEquals(emptyList(), coloursOrNone { error("no token") })
    assertEquals(emptyList(), coloursOrNone { throw NoClassDefFoundError("lexer") })
  }
}
