package io.github.safeuq.ideate.client.connect

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.unit.dp
import io.github.safeuq.ideate.client.testing.boundsOfTag
import io.github.safeuq.ideate.client.testing.showUi
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals

/** The connect page's Join link field (issues 283 and 302, D13). */
@OptIn(ExperimentalTestApi::class)
class JoinLinkFieldTest {
  private val token = "1988c27d-0000-4000-8000-00000000test"
  private val link = "tcp://127.0.0.1:5990#jt=$token&p=IU&fp=A75B41FE"

  private fun field(check: ComposeUiTest.() -> Unit) =
    showUi(
      600,
      100,
      {
        var value by remember { mutableStateOf(link) }
        Box(Modifier.padding(10.dp).width(505.dp)) { JoinLinkField(value, { value = it }) }
      },
      check,
    )

  private fun ComposeUiTest.allSemantics(): List<String> {
    val values = mutableListOf<String>()
    fun walk(node: SemanticsNode) {
      for ((key, value) in node.config) values += "${key.name}=$value"
      node.children.forEach(::walk)
    }
    walk(onRoot(useUnmergedTree = true).fetchSemanticsNode())
    return values
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/302
   *
   * The field put the whole join link, token included, into the semantic tree (`editableText`, and
   * Compose's `inputText` holds the raw value even under a visual transformation). Screen readers
   * and agents must get only the masked link, hidden and revealed alike.
   */
  @Test
  fun theTokenIsNeverInTheSemantics() = field {
    assertFalse(
      allSemantics().any { token in it },
      "hidden: ${allSemantics().filter { token in it }}",
    )
    onNodeWithTag(JOIN_LINK_REVEAL_TAG).performClick()
    waitForIdle()
    assertFalse(
      allSemantics().any { token in it },
      "revealed: ${allSemantics().filter { token in it }}",
    )
    assertEquals(
      "tcp://127.0.0.1:5990#jt=${"•".repeat(token.length)}&p=IU&fp=A75B41FE",
      JoinLinkMask.filter(AnnotatedString(link)).text.text,
    )
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/283
   *
   * The token showed in clear on the connect page (and so in screen shares and screenshots). It is
   * masked until the reveal button is pressed, and the button shows it.
   */
  @Test
  fun theRevealButtonShowsAndHidesTheToken() = field {
    val hidden = onNodeWithTag(JOIN_LINK_FIELD_TAG).captureToImage()
    onNodeWithTag(JOIN_LINK_REVEAL_TAG).performClick()
    waitForIdle()
    val shown = onNodeWithTag(JOIN_LINK_FIELD_TAG).captureToImage()
    assertNotEquals<List<Int>>(
      hidden.toPixelMap().buffer.toList(),
      shown.toPixelMap().buffer.toList(),
    )
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/283
   *
   * IntelliJ's text field extension button, measured in JetBrains Client (join-link-mask.md): 20 ×
   * 20, 6 from the field's right edge, centred in height.
   */
  @Test
  fun theButtonHasTheExtensionSizes() = field {
    val field = boundsOfTag(JOIN_LINK_FIELD_TAG)
    val button = boundsOfTag(JOIN_LINK_REVEAL_TAG)
    assertEquals(20.dp, button.right - button.left)
    assertEquals(20.dp, button.bottom - button.top)
    assertEquals(6.dp, field.right - button.right)
    // Centred: 4 from the top of the 28-high field, 2 in the 24-high compact one.
    assertEquals(button.top - field.top, field.bottom - button.bottom)
  }
}
