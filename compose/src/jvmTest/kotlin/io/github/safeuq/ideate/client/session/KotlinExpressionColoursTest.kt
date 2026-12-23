package io.github.safeuq.ideate.client.session

import kotlin.test.Test
import kotlin.test.assertEquals
import org.jetbrains.kotlin.lexer.kotlinTokens

class KotlinExpressionColoursTest {
  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/480
   *
   * A Kotlin field is coloured by the client's own lexer, with `KotlinHighlighter`'s keys. The
   * expression in a string template is coloured as code.
   */
  @Test
  fun aKotlinFieldIsColouredByTheClientsLexer() {
    assertEquals(
      listOf(
        "val" to "KOTLIN_KEYWORD_VAL",
        "=" to "KOTLIN_OPERATION_SIGN",
        "\"" to "KOTLIN_STRING",
        "a " to "KOTLIN_STRING",
        "\${" to "KOTLIN_STRING_ESCAPE",
        "+" to "KOTLIN_OPERATION_SIGN",
        "1" to "KOTLIN_NUMBER",
        "}" to "KOTLIN_STRING_ESCAPE",
        "\\n" to "KOTLIN_STRING_ESCAPE",
        "\"" to "KOTLIN_STRING",
        "is" to "KOTLIN_KEYWORD",
        "." to "KOTLIN_DOT",
        "(" to "KOTLIN_PARENTHESIS",
        "null" to "KOTLIN_KEYWORD",
        ")" to "KOTLIN_PARENTHESIS",
      ),
      "val x = \"a \${b + 1}\\n\" is A.b(null)"
        .let { text ->
          KotlinExpressionColours.of(text).map {
            text.substring(it.start, it.end) to it.keyChains.single().first()
          }
        },
    )
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/480
   *
   * The tokens the client's `KotlinLexer` gives for the same text (263.7307.200).
   */
  @Test
  fun theTokensAreTheClients() {
    val text = "if (x is String) null else 1.5f and 'c' /** @param q */"
    assertEquals(
      "IF_KEYWORD LPAR IDENTIFIER IS_KEYWORD IDENTIFIER RPAR NULL_KEYWORD ELSE_KEYWORD " +
        "FLOAT_LITERAL IDENTIFIER CHARACTER_LITERAL DOC_COMMENT",
      kotlinTokens(text)
        .map { it.first.toString() }
        .filter { it != "WHITE_SPACE" }
        .joinToString(" "),
    )
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/480
   *
   * Text still being typed: every character is in some token, and nothing throws.
   */
  @Test
  fun unfinishedTextIsStillLexed() {
    for (text in listOf("", "\"open", "\"a \${b", "'", "/* c", "a !", "\"\"\"raw", "}")) {
      assertEquals(
        text,
        kotlinTokens(text).joinToString("") { text.substring(it.second, it.third) },
      )
    }
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/480
   *
   * Every token the lexer can give: a field missing in our `KtTokens` fails only when it is read.
   */
  @Test
  fun everyKeywordAndSignIsLexed() {
    val keywords =
      "package as typealias class this super val var fun for null true false is in throw return " +
        "break continue object if try else while do when interface typeof as? !in !is"
    val signs =
      "[ ] { } ( ) . ++ -- * + - ! / % < > <= >= === !== == != && & || | -> => .. ..< : :: ; ;; # " +
        "@ , = *= /= %= += -= ?"
    val others = "1 1.5 'c' // line"
    for (text in listOf(keywords, signs, others)) {
      assertEquals(
        text,
        kotlinTokens(text).joinToString("") { text.substring(it.second, it.third) },
      )
    }
    assertEquals(
      setOf("KOTLIN_KEYWORD", "KOTLIN_KEYWORD_VAL", "KOTLIN_KEYWORD_VAR"),
      KotlinExpressionColours.of(keywords).map { it.keyChains.single().first() }.toSet(),
    )
  }
}
