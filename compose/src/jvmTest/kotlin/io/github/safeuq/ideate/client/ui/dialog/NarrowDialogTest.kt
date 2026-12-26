package io.github.safeuq.ideate.client.ui.dialog

import androidx.compose.foundation.text.BasicText
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import com.jetbrains.rd.ide.model.LxDialog
import com.jetbrains.rd.ide.model.LxSize
import io.github.safeuq.ideate.client.testing.FakeBackend
import io.github.safeuq.ideate.client.testing.addSolution
import io.github.safeuq.ideate.client.testing.boundsOfText
import io.github.safeuq.ideate.client.testing.showLuxDialog
import io.github.safeuq.ideate.client.testing.showUi
import io.github.safeuq.ideate.client.ui.lux.LuxDialogs
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** Dialogs in a window as narrow as a phone. */
@OptIn(ExperimentalTestApi::class)
class NarrowDialogTest {
  private val fakeBackend = FakeBackend()

  @AfterTest fun closeBackend() = fakeBackend.close()

  /** The size the backend's dialog gets in a window [width] dp wide. */
  private fun sizeIn(width: Int, preferred: LxSize): LxSize? {
    fakeBackend.backend { protocol -> protocol.addSolution(1, "/work/alpha") }
    fakeBackend.settle()
    val session = fakeBackend.session("/work/alpha")
    fakeBackend.settle()
    lateinit var dialog: LxDialog
    fakeBackend.backend { protocol -> dialog = protocol.showLuxDialog(1, preferred) }
    fakeBackend.settle()
    var size: LxSize? = null
    showUi(width, 850, content = { LuxDialogs(session.state.value, session) {} }) {
      waitForIdle()
      fakeBackend.settle()
      fakeBackend.backend { size = dialog.size.valueOrNull }
    }
    return size
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/887
   *
   * The decompiler's question asks for 555 dp and was cut off at the right in a window 413 dp wide.
   * It gets the window's width less the margins, and the backend wraps its text.
   */
  @Test fun aBackendDialogFitsAt413() = assertEquals(LxSize(397, 389), sizeIn(413, QUESTION))

  /** Bug: https://github.com/safeuq/ideate-editor/issues/887 */
  @Test fun aBackendDialogFitsAt360() = assertEquals(LxSize(344, 389), sizeIn(360, QUESTION))

  /** Bug: https://github.com/safeuq/ideate-editor/issues/887 */
  @Test fun aWideWindowLeavesTheDialogAlone() = assertEquals(QUESTION, sizeIn(1400, QUESTION))

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/887
   *
   * Ideate's own dialogs stay in the window with every button, or with the arrow button that has
   * the rest (issue 908).
   */
  @Test
  fun ideatesOwnDialogsFit() {
    val names = listOf("Decide later", "Decline and disable", "Accept")
    val buttons = names.map { DialogAction(it) {} }
    for (width in listOf(413, 360)) {
      showUi(width, 850, content = { DialogWrapper("Title", buttons, {}) { BasicText("Text") } }) {
        assertButtonsInside(names, width)
      }
      val message = "word ".repeat(60).trim()
      showUi(
        width,
        850,
        content = { MessageDialog("Title", message, MessageKind.ERROR, buttons, {}) },
      ) {
        assertButtonsInside(names, width)
        assertInside(message, width)
      }
    }
  }

  private fun ComposeUiTest.assertButtonsInside(names: List<String>, width: Int) {
    val shown = names.filter { onAllNodesWithText(it).fetchSemanticsNodes().isNotEmpty() }
    for (name in shown) assertInside(name, width)
    if (shown == names) return
    val arrow = onNodeWithContentDescription("Show drop-down menu").getBoundsInRoot()
    assertTrue(arrow.left >= 0.dp && arrow.right <= width.dp, "$arrow")
    onNodeWithContentDescription("Show drop-down menu").performClick()
    waitForIdle()
    for (name in names - shown.toSet()) assertInside(name, width)
  }

  private fun ComposeUiTest.assertInside(text: String, width: Int) {
    val bounds = boundsOfText(text)
    assertTrue(bounds.left >= 0.dp && bounds.right <= width.dp, "$text at $width: $bounds")
  }

  private companion object {
    val QUESTION = LxSize(555, 389)
  }
}
