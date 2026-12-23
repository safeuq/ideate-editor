package io.github.safeuq.ideate.client.ui.component

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.hasText
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.height
import androidx.compose.ui.unit.width
import io.github.safeuq.ideate.client.testing.boundsOfTag
import io.github.safeuq.ideate.client.testing.showUi
import io.github.safeuq.ideate.client.testing.testFonts
import io.github.safeuq.ideate.client.ui.theme.LocalClientFonts
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** Controls at Android's larger font sizes (`LocalDensity.fontScale`). */
class LargeFontTest {
  private fun showAt(fontScale: Float, check: ComposeUiTest.() -> Unit) =
    showUi(
      400,
      300,
      content = {
        CompositionLocalProvider(
          LocalClientFonts provides testFonts,
          LocalDensity provides Density(1f, fontScale),
        ) {
          Column(Modifier.width(300.dp)) {
            OutlinedButton("Close Project", Modifier.testTag("button")) {}
            SearchTextField("query", {}, Modifier.testTag("field"))
          }
        }
      },
      check = check,
    )

  /** The one-line text's own size, as laid out without a limit. */
  private fun ComposeUiTest.textSize(text: String) =
    mutableListOf<TextLayoutResult>().let { layouts ->
      val node = onNode(hasText(text), useUnmergedTree = true).fetchSemanticsNode()
      node.config.getOrNull(SemanticsActions.GetTextLayoutResult)!!.action!!.invoke(layouts)
      layouts.single().multiParagraph.let { it.maxIntrinsicWidth to it.height }
    }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/556
   *
   * A button is as wide as its label at the phone's font size and the 14 on each side; the label
   * was measured at 100 % and ran over the edge.
   */
  @Test
  fun aButtonIsAsWideAsItsLargerLabel() =
    showAt(1.5f) {
      val label = textSize("Close Project").first
      val button = boundsOfTag("button").width.value
      assertTrue(button in label + 27f..label + 30f, "label $label, button $button")
    }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/556
   *
   * A field has the same room around its text at every font size; at 150 % only the upper part of
   * the text showed. At 100 % it keeps IntelliJ's height.
   */
  @Test
  fun aFieldIsAsHighAsItsLargerText() {
    showAt(1f) { assertEquals(FieldLook.height, boundsOfTag("field").height) }
    showAt(1.5f) {
      val text = textSize("query").second
      val field = boundsOfTag("field").height.value
      assertTrue(field >= text + 8f, "text $text, field $field")
    }
  }
}
