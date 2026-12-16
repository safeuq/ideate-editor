package io.github.safeuq.ideate.client.session

import com.intellij.java.syntax.element.JavaDocSyntaxElementType
import com.intellij.java.syntax.element.JavaSyntaxTokenType as Token
import com.intellij.java.syntax.element.SyntaxElementTypes
import com.intellij.java.syntax.lexer.JavaLexer
import com.intellij.platform.syntax.SyntaxElementType
import com.intellij.platform.syntax.element.SyntaxTokenTypes
import com.intellij.pom.java.LanguageLevel

/**
 * Syntax colours of a Java breakpoint expression field, made on this side as JetBrains Client does:
 * the backend sends no highlighters for those documents, so the client runs its own lexer
 * (`com.intellij.java.syntax.lexer.JavaLexer`) through `JavaSyntaxHighlighterFactory` →
 * `JavaFileHighlighter`. [KEYS] is `AbstractBasicJavaFileHighlighter.fillStandardMaps`' table, each
 * key with its `JavaHighlightingColors` fallback.
 *
 * shortcut: no string-escape sub-lexer (`JavaStringLiteralLexer`), so `\n` in a string keeps the
 * string colour; add it if escapes in fields matter.
 */
internal object JavaExpressionColours {
  /** `HighlighterLayer.SYNTAX`. */
  private const val SYNTAX_LAYER = 2000

  private val KEYWORD = listOf("JAVA_KEYWORD", "DEFAULT_KEYWORD")
  private val NUMBER = listOf("JAVA_NUMBER", "DEFAULT_NUMBER")
  private val STRING = listOf("JAVA_STRING", "DEFAULT_STRING")
  private val OPERATION_SIGN = listOf("JAVA_OPERATION_SIGN", "DEFAULT_OPERATION_SIGN")
  private val DOC_COMMENT = listOf("JAVA_DOC_COMMENT", "DEFAULT_DOC_COMMENT")

  private val KEYS: Map<SyntaxElementType, List<String>> = buildMap {
    SyntaxElementTypes.KEYWORD_BIT_SET.forEach { put(it, KEYWORD) }
    SyntaxElementTypes.LITERAL_BIT_SET.forEach { put(it, KEYWORD) }
    SyntaxElementTypes.OPERATION_BIT_SET.forEach { put(it, OPERATION_SIGN) }
    listOf(Token.INTEGER_LITERAL, Token.LONG_LITERAL, Token.FLOAT_LITERAL, Token.DOUBLE_LITERAL)
      .forEach { put(it, NUMBER) }
    listOf(
        Token.STRING_LITERAL,
        Token.TEXT_BLOCK_LITERAL,
        Token.STRING_TEMPLATE_BEGIN,
        Token.STRING_TEMPLATE_MID,
        Token.STRING_TEMPLATE_END,
        Token.TEXT_BLOCK_TEMPLATE_BEGIN,
        Token.TEXT_BLOCK_TEMPLATE_MID,
        Token.TEXT_BLOCK_TEMPLATE_END,
        Token.CHARACTER_LITERAL,
      )
      .forEach { put(it, STRING) }
    put(Token.LPARENTH, listOf("JAVA_PARENTH", "DEFAULT_PARENTHS"))
    put(Token.RPARENTH, listOf("JAVA_PARENTH", "DEFAULT_PARENTHS"))
    put(Token.LBRACE, listOf("JAVA_BRACES", "DEFAULT_BRACES"))
    put(Token.RBRACE, listOf("JAVA_BRACES", "DEFAULT_BRACES"))
    put(Token.LBRACKET, listOf("JAVA_BRACKETS", "DEFAULT_BRACKETS"))
    put(Token.RBRACKET, listOf("JAVA_BRACKETS", "DEFAULT_BRACKETS"))
    put(Token.COMMA, listOf("JAVA_COMMA", "DEFAULT_COMMA"))
    put(Token.DOT, listOf("JAVA_DOT", "DEFAULT_DOT"))
    put(Token.SEMICOLON, listOf("JAVA_SEMICOLON", "DEFAULT_SEMICOLON"))
    put(Token.C_STYLE_COMMENT, listOf("JAVA_BLOCK_COMMENT", "DEFAULT_BLOCK_COMMENT"))
    put(Token.END_OF_LINE_COMMENT, listOf("JAVA_LINE_COMMENT", "DEFAULT_LINE_COMMENT"))
    put(JavaDocSyntaxElementType.DOC_COMMENT, DOC_COMMENT)
    put(SyntaxTokenTypes.BAD_CHARACTER, listOf("BAD_CHARACTER"))
  }

  /** The coloured tokens of [text]; ids are negative so they never meet a backend highlighter's. */
  fun of(text: String): List<ClientSession.RawHighlight> {
    val lexer = JavaLexer(LanguageLevel.HIGHEST)
    lexer.start(text)
    val highlights = mutableListOf<ClientSession.RawHighlight>()
    while (true) {
      val type = lexer.getTokenType() ?: break
      KEYS[type]?.let { keys ->
        highlights +=
          ClientSession.RawHighlight(
            id = -1L - highlights.size,
            start = lexer.getTokenStart(),
            end = lexer.getTokenEnd(),
            layer = SYNTAX_LAYER,
            keyChains = listOf(keys),
            gutterIconPaths = emptyList(),
            info = null,
            thinErrorStripeMark = false,
            modelName = "JavaLexer",
          )
      }
      lexer.advance()
    }
    return highlights
  }
}
