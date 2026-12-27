package io.github.safeuq.ideate.client.session

import com.intellij.json.syntax.JsonSyntaxElementTypes as Json
import com.intellij.json.syntax.JsonSyntaxLexer
import com.intellij.json.syntax.json5.Json5SyntaxLexer
import com.intellij.platform.syntax.SyntaxElementType
import com.intellij.platform.syntax.element.SyntaxTokenTypes
import com.intellij.platform.syntax.lexer.Lexer
import com.intellij.xml.syntax.XmlSyntaxTokenType as Xml
import com.intellij.xml.syntax.lexer.XmlLexer
import com.intellij.xml.syntax.lexer.__XmlLexer
import com.intellij.yaml.syntax.YamlSyntaxTokenTypes as Yaml
import com.intellij.yaml.syntax.lexer.YamlLexer

/** `HighlighterLayer.SYNTAX`. */
private const val SYNTAX_LAYER = 2000

/**
 * The syntax colours of a [text] the backend doesn't colour, as those of the file at [path], by the
 * extensions of IntelliJ's file types.
 *
 * shortcut: Java, Kotlin, JSON, YAML and XML; add a lexer when another language's plain text
 * matters.
 */
internal fun syntaxColours(path: String?, text: String): List<ClientSession.RawHighlight> =
  coloursOrNone {
    when (path?.substringAfterLast('.')) {
      "java" -> JavaExpressionColours.of(text)
      "kt",
      "kts" -> KotlinExpressionColours.of(text)
      "har",
      "json",
      "jsonc",
      "jsonl",
      "jsonlines",
      "ldjson",
      "ndjson" -> JsonSyntaxLexer().colours(text, JSON_KEYS::get)
      "json5" -> Json5SyntaxLexer().colours(text, JSON_KEYS::get)
      "yaml",
      "yml" -> YamlLexer().colours(text, YAML_KEYS::get)
      "ant",
      "fxml",
      "jhm",
      "jnlp",
      "jrxml",
      "rng",
      "tld",
      "wsdl",
      "xml",
      "xsd",
      "xsl",
      "xslt",
      "xul" -> xmlFileColours(text)
      else -> emptyList()
    }
  }

/** What [colours] gives, or none when its lexer fails: the text then shows in one colour. */
internal fun coloursOrNone(
  colours: () -> List<ClientSession.RawHighlight>,
): List<ClientSession.RawHighlight> =
  try {
    colours()
  } catch (lexerFailure: RuntimeException) {
    println("No syntax colours: $lexerFailure")
    emptyList()
  } catch (missingClass: LinkageError) {
    // The lexers come from IntelliJ's jars, and ART may refuse a class of theirs.
    println("No syntax colours: $missingClass")
    emptyList()
  }

/**
 * The coloured tokens of [text]: [keys] gives the key chains of a token, the later ones over the
 * earlier ones (`LayeredTextAttributes`). The ids are negative so they never meet a backend
 * highlighter's.
 */
internal fun Lexer.colours(
  text: String,
  keys: (SyntaxElementType) -> List<List<String>>?,
): List<ClientSession.RawHighlight> {
  start(text)
  val highlights = mutableListOf<ClientSession.RawHighlight>()
  while (true) {
    val type = getTokenType() ?: break
    keys(type)?.let { keyChains ->
      highlights +=
        ClientSession.RawHighlight(
          id = -1L - highlights.size,
          start = getTokenStart(),
          end = getTokenEnd(),
          layer = SYNTAX_LAYER,
          keyChains = keyChains,
          gutterIconPaths = emptyList(),
          info = null,
          thinErrorStripeMark = false,
          modelName = "SyntaxLexer",
        )
    }
    advance()
  }
  return highlights
}

/**
 * `JsonSyntaxHighlighterFactory`'s table. A property's name has the colour of a string: its own
 * comes from an annotator of the backend.
 *
 * shortcut: no lexer for the escapes in a string (`JsonStringLiteralLexer`), they keep its colour.
 */
private val JSON_KEYS: Map<SyntaxElementType, List<List<String>>> by lazy {
  buildMap {
    fun put(key: String, fallback: String, vararg types: SyntaxElementType) = types.forEach {
      put(it, listOf(listOf(key, fallback)))
    }
    put("JSON.BRACES", "DEFAULT_BRACES", Json.L_CURLY, Json.R_CURLY)
    put("JSON.BRACKETS", "DEFAULT_BRACKETS", Json.L_BRACKET, Json.R_BRACKET)
    put("JSON.COMMA", "DEFAULT_COMMA", Json.COMMA)
    put("JSON.COLON", "DEFAULT_SEMICOLON", Json.COLON)
    put("JSON.STRING", "DEFAULT_STRING", Json.DOUBLE_QUOTED_STRING, Json.SINGLE_QUOTED_STRING)
    put("JSON.NUMBER", "DEFAULT_NUMBER", Json.NUMBER)
    put("JSON.KEYWORD", "DEFAULT_KEYWORD", Json.TRUE, Json.FALSE, Json.NULL)
    put("JSON.LINE_COMMENT", "DEFAULT_LINE_COMMENT", Json.LINE_COMMENT)
    put("JSON.BLOCK_COMMENT", "DEFAULT_BLOCK_COMMENT", Json.BLOCK_COMMENT)
    put("JSON.IDENTIFIER", "DEFAULT_IDENTIFIER", Json.IDENTIFIER)
    put(SyntaxTokenTypes.BAD_CHARACTER, listOf(listOf("BAD_CHARACTER")))
  }
}

/** `YAMLSyntaxHighlighter`'s table with `YAMLHighlighter`'s keys. */
private val YAML_KEYS: Map<SyntaxElementType, List<List<String>>> by lazy {
  buildMap {
    fun put(key: String, fallback: String, vararg types: SyntaxElementType) = types.forEach {
      put(it, listOf(listOf(key, fallback)))
    }
    put("YAML_SCALAR_KEY", "DEFAULT_KEYWORD", Yaml.SCALAR_KEY)
    put("YAML_SCALAR_STRING", "DEFAULT_STRING", Yaml.SCALAR_STRING)
    put("YAML_SCALAR_DSTRING", "DEFAULT_STRING", Yaml.SCALAR_DSTRING)
    put("YAML_SCALAR_VALUE", "TEXT", Yaml.SCALAR_TEXT)
    put("YAML_SCALAR_LIST", "TEXT", Yaml.SCALAR_LIST)
    put("YAML_COMMENT", "DEFAULT_DOC_COMMENT", Yaml.COMMENT)
    put("YAML_TEXT", "TEXT", Yaml.TEXT)
    put(
      "YAML_SIGN",
      "DEFAULT_OPERATION_SIGN",
      Yaml.LBRACE,
      Yaml.RBRACE,
      Yaml.LBRACKET,
      Yaml.RBRACKET,
      Yaml.COMMA,
      Yaml.QUESTION,
      Yaml.COLON,
      Yaml.AMPERSAND,
      Yaml.DOCUMENT_MARKER,
      Yaml.SEQUENCE_MARKER,
    )
    put("YAML_ANCHOR", "DEFAULT_IDENTIFIER", Yaml.ANCHOR, Yaml.ALIAS, Yaml.TAG)
  }
}

/** The tokens `XmlHighlightingLexer` renames by the lexer's state, then [XML_KEYS]. */
private fun xmlFileColours(text: String): List<ClientSession.RawHighlight> {
  val lexer = XmlLexer()
  return lexer.colours(text) { type ->
    val state = lexer.getState() and 0x1f
    val shown =
      when (type) {
        Xml.XML_NAME ->
          if (state == __XmlLexer.TAG || state == __XmlLexer.END_TAG) Xml.XML_TAG_NAME else type
        Xml.XML_WHITE_SPACE ->
          if (state == __XmlLexer.ATTR_LIST || state == __XmlLexer.ATTR) Xml.TAG_WHITE_SPACE
          else type
        Xml.XML_CHAR_ENTITY_REF,
        Xml.XML_ENTITY_REF_TOKEN ->
          if (state == __XmlLexer.COMMENT) Xml.XML_COMMENT_CHARACTERS else type
        else -> type
      }
    XML_KEYS[shown]
  }
}

/** `XmlFileHighlighter`'s table: some tokens have a key over the tag's. */
private val XML_KEYS: Map<SyntaxElementType, List<List<String>>> by lazy {
  val tag = listOf("XML_TAG", "DEFAULT_TAG", "TEXT")
  val tagName = listOf("XML_TAG_NAME", "DEFAULT_KEYWORD")
  val value = listOf("XML_ATTRIBUTE_VALUE", "DEFAULT_STRING")
  val prologue = listOf("XML_PROLOGUE", "TEXT")
  buildMap {
    fun put(keyChains: List<List<String>>, vararg types: SyntaxElementType) = types.forEach {
      put(it, keyChains)
    }
    put(listOf(listOf("XML_TAG_DATA", "TEXT")), Xml.XML_DATA_CHARACTERS)
    put(
      listOf(listOf("XML_COMMENT", "DEFAULT_LINE_COMMENT")),
      Xml.XML_COMMENT_START,
      Xml.XML_COMMENT_END,
      Xml.XML_COMMENT_CHARACTERS,
      Xml.XML_CONDITIONAL_COMMENT_END,
      Xml.XML_CONDITIONAL_COMMENT_END_START,
      Xml.XML_CONDITIONAL_COMMENT_START,
      Xml.XML_CONDITIONAL_COMMENT_START_END,
    )
    put(
      listOf(tag),
      Xml.XML_START_TAG_START,
      Xml.XML_END_TAG_START,
      Xml.XML_TAG_END,
      Xml.XML_EMPTY_ELEMENT_END,
      Xml.TAG_WHITE_SPACE,
    )
    put(
      listOf(tag, tagName),
      Xml.XML_TAG_NAME,
      Xml.XML_CONDITIONAL_IGNORE,
      Xml.XML_CONDITIONAL_INCLUDE,
      Xml.XML_DECL_START,
      Xml.XML_DOCTYPE_START,
      Xml.XML_DOCTYPE_SYSTEM,
      Xml.XML_DOCTYPE_PUBLIC,
      Xml.XML_ATTLIST_DECL_START,
      Xml.XML_ELEMENT_DECL_START,
      Xml.XML_ENTITY_DECL_START,
    )
    put(listOf(tag, listOf("XML_ATTRIBUTE_NAME", "DEFAULT_ATTRIBUTE")), Xml.XML_NAME)
    put(
      listOf(tag, value),
      Xml.XML_EQ,
      Xml.XML_TAG_CHARACTERS,
      Xml.XML_ATTRIBUTE_VALUE_TOKEN,
      Xml.XML_ATTRIBUTE_VALUE_START_DELIMITER,
      Xml.XML_ATTRIBUTE_VALUE_END_DELIMITER,
    )
    put(
      listOf(prologue, tagName),
      Xml.XML_CONDITIONAL_SECTION_START,
      Xml.XML_CONDITIONAL_SECTION_END,
      Xml.XML_DECL_END,
      Xml.XML_DOCTYPE_END,
    )
    put(listOf(prologue), Xml.XML_PI_START, Xml.XML_PI_END)
    put(
      listOf(listOf("XML_ENTITY_REFERENCE", "DEFAULT_ENTITY")),
      Xml.XML_CHAR_ENTITY_REF,
      Xml.XML_ENTITY_REF_TOKEN,
    )
    put(listOf(listOf("BAD_CHARACTER")), Xml.XML_BAD_CHARACTER)
  }
}
