package io.github.safeuq.ideate.client.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.unit.dp
import io.github.safeuq.ideate.client.testing.boundsOfText
import io.github.safeuq.ideate.client.testing.showUi
import io.github.safeuq.ideate.client.testing.testFonts
import io.github.safeuq.ideate.client.ui.theme.LocalClientFonts
import kotlin.test.Test
import kotlin.test.assertEquals

/** The spaces of a documentation page, as measured in JetBrains Client. */
@OptIn(ExperimentalTestApi::class)
class DocumentationSpacingTest {
  private fun show(
    html: String,
    isPlain: Boolean = false,
    check: ComposeUiTest.() -> Unit,
  ) =
    showUi(
      400,
      400,
      content = {
        CompositionLocalProvider(LocalClientFonts provides testFonts) {
          Box(Modifier.width(400.dp)) { HtmlPage(html, null, isPlain) }
        }
      },
      check = check,
    )

  private fun ComposeUiTest.leftOf(text: String) = boundsOfText(text).left.value

  private fun ComposeUiTest.middleOf(text: String) =
    boundsOfText(text).let { (it.top.value + it.bottom.value) / 2 }

  /**
   * A cell of a table is 4 from the text's edge and a heading 7, the next column starts 10 + 2
   * after the widest cell, and two rows are 27 apart.
   *
   * Bug: https://github.com/safeuq/ideate-editor/issues/779
   */
  @Test
  fun aTablesCellsAreAsFarApartAsInTheClient() =
    show(
      "text<table><tr><th>Name</th><th>Wide</th></tr>" +
        "<tr><td>a longer cell</td><td>b</td></tr></table>",
    ) {
      val edge = leftOf("text")
      assertEquals(4f, leftOf("a longer cell") - edge, 0.5f)
      assertEquals(7f, leftOf("Name") - edge, 0.5f)
      assertEquals(12f, leftOf("b") - boundsOfText("a longer cell").right.value, 1f)
      assertEquals(3f, leftOf("Wide") - leftOf("b"), 0.5f)
      assertEquals(27f, middleOf("a longer cell") - middleOf("Name"), 1f)
    }

  /**
   * The middles of the lines, as measured: 31 above an `h2`, 25 below it.
   *
   * Bug: https://github.com/safeuq/ideate-editor/issues/779
   */
  @Test
  fun aHeadingIsAsFarFromItsTextAsInTheClient() =
    show("<h1>First</h1>above<h2>Heading</h2>below") {
      assertEquals(31f, middleOf("Heading") - middleOf("above"), 1f)
      assertEquals(25f, middleOf("below") - middleOf("Heading"), 1f)
    }

  /**
   * An intention's preview is a plain text pane: 17 from line to line, also between two paragraphs,
   * and no side of its own.
   *
   * Bug: https://github.com/safeuq/ideate-editor/issues/1018
   */
  @Test
  fun aPlainPageHasNoSpaceAroundItsParagraphs() =
    show("<html> <body> first <p>second</p> <p>third</p> </body> </html>", isPlain = true) {
      assertEquals(0f, leftOf("first"), 0.5f)
      assertEquals(17f, middleOf("second") - middleOf("first"), 0.5f)
      assertEquals(17f, middleOf("third") - middleOf("second"), 0.5f)
    }
}
