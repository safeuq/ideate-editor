package io.github.safeuq.ideate.client.session

import com.intellij.psi.TokenType
import com.intellij.psi.tree.IElementType
import org.jetbrains.kotlin.lexer.KtKeywordToken
import org.jetbrains.kotlin.lexer.KtTokens as Token
import org.jetbrains.kotlin.lexer.kotlinTokens

/**
 * Syntax colours of a Kotlin breakpoint expression field, as [JavaExpressionColours] for Java.
 * [KEYS] is `KotlinHighlighter`'s table, each key with its `KotlinHighlightingColors` fallbacks.
 *
 * shortcut: no sub-lexers for KDoc tags and for escapes in a character literal
 * (`KotlinHighlightingLexer`'s layers); add them if they matter in a field.
 */
internal object KotlinExpressionColours {
  /** `HighlighterLayer.SYNTAX`. */
  private const val SYNTAX_LAYER = 2000

  private val KEYWORD = listOf("KOTLIN_KEYWORD", "JAVA_KEYWORD", "DEFAULT_KEYWORD")
  private val NUMBER = listOf("KOTLIN_NUMBER", "DEFAULT_NUMBER")
  private val STRING = listOf("KOTLIN_STRING", "DEFAULT_STRING")
  private val STRING_ESCAPE = listOf("KOTLIN_STRING_ESCAPE", "DEFAULT_VALID_STRING_ESCAPE")
  private val OPERATOR_SIGN = listOf("KOTLIN_OPERATION_SIGN", "DEFAULT_OPERATION_SIGN")
  private val PARENTHESIS = listOf("KOTLIN_PARENTHESIS", "DEFAULT_PARENTHS")
  private val BRACES = listOf("KOTLIN_BRACES", "DEFAULT_BRACES")
  private val BRACKETS = listOf("KOTLIN_BRACKETS", "DEFAULT_BRACKETS")
  private val LINE_COMMENT = listOf("KOTLIN_LINE_COMMENT", "DEFAULT_LINE_COMMENT")

  private val KEYS: Map<IElementType, List<String>> = buildMap {
    put(Token.VAL_KEYWORD, listOf("KOTLIN_KEYWORD_VAL") + KEYWORD)
    put(Token.VAR_KEYWORD, listOf("KOTLIN_KEYWORD_VAR") + KEYWORD)
    put(Token.AS_SAFE, KEYWORD)
    put(Token.INTEGER_LITERAL, NUMBER)
    put(Token.FLOAT_LITERAL, NUMBER)
    // KtTokens.OPERATIONS without the keywords, IDENTIFIER and AT.
    listOf(
        Token.PLUSPLUS,
        Token.MINUSMINUS,
        Token.MUL,
        Token.PLUS,
        Token.MINUS,
        Token.EXCL,
        Token.DIV,
        Token.PERC,
        Token.LT,
        Token.GT,
        Token.LTEQ,
        Token.GTEQ,
        Token.EQEQEQ,
        Token.EXCLEQEQEQ,
        Token.EQEQ,
        Token.EXCLEQ,
        Token.ANDAND,
        Token.OROR,
        Token.RANGE,
        Token.RANGE_UNTIL,
        Token.EQ,
        Token.MULTEQ,
        Token.DIVEQ,
        Token.PERCEQ,
        Token.PLUSEQ,
        Token.MINUSEQ,
      )
      .forEach { put(it, OPERATOR_SIGN) }
    put(Token.AND, listOf("KOTLIN_AMPERSAND") + OPERATOR_SIGN)
    put(Token.LPAR, PARENTHESIS)
    put(Token.RPAR, PARENTHESIS)
    put(Token.LBRACE, BRACES)
    put(Token.RBRACE, BRACES)
    put(Token.LBRACKET, BRACKETS)
    put(Token.RBRACKET, BRACKETS)
    put(Token.COMMA, listOf("KOTLIN_COMMA", "DEFAULT_COMMA"))
    put(Token.SEMICOLON, listOf("KOTLIN_SEMICOLON", "DEFAULT_SEMICOLON"))
    put(Token.COLON, listOf("KOTLIN_COLON"))
    put(Token.COLONCOLON, listOf("KOTLIN_DOUBLE_COLON"))
    put(Token.QUEST, listOf("KOTLIN_QUEST"))
    put(Token.DOT, listOf("KOTLIN_DOT", "DEFAULT_DOT"))
    put(Token.ARROW, listOf("KOTLIN_ARROW") + PARENTHESIS)
    listOf(
        Token.INTERPOLATION_PREFIX,
        Token.LONG_TEMPLATE_ENTRY_START,
        Token.LONG_TEMPLATE_ENTRY_END,
        Token.SHORT_TEMPLATE_ENTRY_START,
        Token.ESCAPE_SEQUENCE,
      )
      .forEach { put(it, STRING_ESCAPE) }
    listOf(
        Token.OPEN_QUOTE,
        Token.CLOSING_QUOTE,
        Token.REGULAR_STRING_PART,
        Token.CHARACTER_LITERAL,
      )
      .forEach { put(it, STRING) }
    put(Token.EOL_COMMENT, LINE_COMMENT)
    put(Token.SHEBANG_COMMENT, LINE_COMMENT)
    put(Token.BLOCK_COMMENT, listOf("KOTLIN_BLOCK_COMMENT", "DEFAULT_BLOCK_COMMENT"))
    put(Token.DOC_COMMENT, listOf("KOTLIN_DOC_COMMENT", "DEFAULT_DOC_COMMENT"))
    put(TokenType.BAD_CHARACTER, listOf("KOTLIN_BAD_CHARACTER", "BAD_CHARACTER"))
  }

  /** The coloured tokens of [text]; ids are negative so they never meet a backend highlighter's. */
  fun of(text: String): List<ClientSession.RawHighlight> =
    kotlinTokens(text).mapIndexedNotNull { index, (type, start, end) ->
      val keys = KEYS[type] ?: KEYWORD.takeIf { type is KtKeywordToken }
      keys?.let {
        ClientSession.RawHighlight(
          id = -1L - index,
          start = start,
          end = end,
          layer = SYNTAX_LAYER,
          keyChains = listOf(it),
          gutterIconPaths = emptyList(),
          info = null,
          thinErrorStripeMark = false,
          modelName = "KotlinLexer",
        )
      }
    }
}
