package io.github.safeuq.ideate.client.session

import kotlin.test.Test
import kotlin.test.assertEquals

class JavaExpressionColoursTest {
  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/444
   *
   * A Java field is coloured by the client's own lexer, with `JavaFileHighlighter`'s keys.
   */
  @Test
  fun aJavaFieldIsColouredByTheClientsLexer() {
    assertEquals(
      listOf(
        Triple(0, 1, "JAVA_NUMBER"),
        Triple(2, 3, "JAVA_OPERATION_SIGN"),
        Triple(4, 10, "JAVA_STRING"),
        Triple(10, 11, "JAVA_DOT"),
        Triple(22, 23, "JAVA_PARENTH"),
        Triple(23, 24, "JAVA_PARENTH"),
        Triple(25, 29, "JAVA_KEYWORD"),
      ),
      JavaExpressionColours.of("1 + \"text\".toUpperCase() null").map {
        Triple(it.start, it.end, it.keyChains.single().first())
      },
    )
  }
}
