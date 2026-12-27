package io.github.safeuq.ideate.client.ui.component

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.font.FontWeight
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** HTML labels, read the way android.text.Html (FROM_HTML_MODE_COMPACT) reads them. */
class HtmlTextTest {
  private fun AnnotatedString.styles() = spanStyles.map { Triple(it.item, it.start, it.end) }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/123
   *
   * Run configurations counter has no style.
   */
  @Test
  fun runConfigurationsCounterHasNoStyle() {
    // RunToolbarPopup's row: an <a> without href adds no span and its style is never read.
    val text =
      htmlText("<html>All Configurations&nbsp;&nbsp;<a style=\"color:#9fa2a8;\">15</a></html>")
    assertEquals("All Configurations  15", text.text)
    assertEquals(emptyList(), text.styles())
    assertEquals(emptyList(), text.getLinkAnnotations(0, text.length))
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/123
   *
   * Bold.
   */
  @Test
  fun bold() {
    val text = htmlText("<b>Bold</b>")
    assertEquals("Bold", text.text)
    assertEquals(listOf(Triple(SpanStyle(fontWeight = FontWeight.Bold), 0, 4)), text.styles())
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/123
   *
   * Font color.
   */
  @Test
  fun fontColor() {
    val text = htmlText("<font color=\"#ff0000\">red</font>")
    assertEquals(listOf(Triple(SpanStyle(color = Color(0xFFFF0000)), 0, 3)), text.styles())
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/123
   *
   * Span style color.
   */
  @Test
  fun spanStyleColor() {
    val text = htmlText("a <span style=\"color:#9fa2a8\">grey</span>")
    assertEquals("a grey", text.text)
    assertEquals(listOf(Triple(SpanStyle(color = Color(0xFF9FA2A8)), 2, 6)), text.styles())
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/123
   *
   * Entities.
   */
  @Test
  fun entities() {
    assertEquals("<>&", htmlText("&lt;&gt;&amp;").text)
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/123
   *
   * Plain text is unchanged.
   */
  @Test
  fun plainTextIsUnchanged() {
    assertEquals(AnnotatedString("a <b>  b</b>"), swingText("a <b>  b</b>"))
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/123
   *
   * Uncolored drops color only.
   */
  @Test
  fun uncoloredDropsColorOnly() {
    val html = "<HTML><b><font color=\"red\">x</font></b><span style=\"color:#9fa2a8\">y</span>"
    assertEquals(2, swingText(html).spanStyles.count { it.item.color != Color.Unspecified })
    val plain = swingText(html, colored = false)
    assertEquals("xy", plain.text)
    assertTrue(plain.spanStyles.none { it.item.color != Color.Unspecified })
    assertEquals(listOf(Triple(SpanStyle(fontWeight = FontWeight.Bold), 0, 1)), plain.styles())
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/964
   *
   * The backend's hints bring a style sheet in their head; it isn't text.
   */
  @Test
  fun aStyleSheetIsNotShown() {
    val html =
      "<html><head><style>body, p {color:#000000;}\nul {margin-left:15px;}</style></head>" +
        "<body>No expression found</body></html>"
    assertEquals("No expression found", htmlText(html).text)
  }
}
