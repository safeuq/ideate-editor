package io.github.safeuq.ideate.client.session

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertSame

class EditorSchemeStyleTest {
  private val scheme =
    EditorScheme(
      "Test",
      listOf(
        mapOf(
          "TEXT" to TextStyle(foreground = 1, background = 2),
          "XML_TAG" to TextStyle(foreground = 3, background = 4, fontType = 1),
          "DEFAULT_KEYWORD" to TextStyle(foreground = 5, fontType = 2),
        ),
      ),
      emptyList(),
      emptyMap(),
    )

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/989
   *
   * A tag's name has its own colour over the tag's, and keeps what it has no value for.
   */
  @Test
  fun aLaterKeyLiesOverTheEarlierOnes() {
    fun merged() =
      scheme.style(listOf(listOf("XML_TAG"), listOf("XML_TAG_NAME", "DEFAULT_KEYWORD")))
    assertEquals(TextStyle(foreground = 5, background = 4, fontType = 3), merged())
    assertSame(merged(), merged(), "Every highlight asks: merged once")
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/989
   *
   * Within a key's own chain the first one the scheme has still wins alone; keys the scheme doesn't
   * have change nothing.
   */
  @Test
  fun withinAChainTheFirstKeyWins() {
    assertEquals(
      TextStyle(foreground = 3, background = 4, fontType = 1),
      scheme.style(listOf(listOf("XML_TAG", "DEFAULT_KEYWORD"), listOf("UNKNOWN"))),
    )
    assertEquals(TextStyle(), scheme.style(listOf(listOf("UNKNOWN"))))
  }
}
