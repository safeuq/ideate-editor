package io.github.safeuq.ideate.client.ui.popup

import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.click
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performMouseInput
import androidx.compose.ui.unit.dp
import com.jetbrains.ide.model.uiautomation.BeLabel
import com.jetbrains.rd.ide.model.BeAbstractPopup
import io.github.safeuq.ideate.client.testing.FakeBackend
import io.github.safeuq.ideate.client.testing.addSolution
import io.github.safeuq.ideate.client.testing.showBackendPopup
import io.github.safeuq.ideate.client.testing.showUi
import io.github.safeuq.ideate.client.ui.BackendOverlays
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** A tooltip the backend opens while the pointer rests on a button of one of its panels. */
@OptIn(ExperimentalTestApi::class)
class BackendTooltipTest {
  private val fakeBackend = FakeBackend()

  @AfterTest fun closeBackend() = fakeBackend.close()

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/672
   *
   * The button isn't told that the pointer left, which closed the tooltip and opened it again; the
   * keyboard stays where it was, and a press beside the tooltip reaches what is there.
   */
  @Test
  fun theButtonUnderThePointerKeepsIt() {
    lateinit var tooltip: BeAbstractPopup
    fakeBackend.backend { protocol ->
      val project = protocol.addSolution(1, "/work/alpha").projectId
      tooltip =
        protocol.showBackendPopup(
          7,
          project,
          BeLabel(false).also { it.text.set("Next Difference") },
          position = null,
          focused = false,
        )
    }
    fakeBackend.settle()
    val session = fakeBackend.session("/work/alpha")
    fakeBackend.settle()
    val events = mutableListOf<PointerEventType>()
    val editor = FocusRequester()
    var editorFocused = false
    var presses = 0
    showUi(
      400,
      300,
      {
        val state by session.state.collectAsState()
        Box(Modifier.fillMaxSize()) {
          Box(
            Modifier.fillMaxSize()
              .onFocusChanged { editorFocused = it.isFocused }
              .focusRequester(editor)
              .focusable(),
          )
          Box(
            Modifier.size(30.dp)
              .pointerInput(Unit) {
                awaitPointerEventScope { while (true) events += awaitPointerEvent().type }
              }
              .clickable { presses++ },
          )
          BackendOverlays(state, session, Modifier.fillMaxSize())
        }
      },
    ) {
      runOnIdle { editor.requestFocus() }
      onRoot().performMouseInput { moveTo(Offset(10f, 10f)) }
      waitForIdle()
      fakeBackend.backend { tooltip.loaded.fire(Unit) }
      fakeBackend.settle()
      waitUntil { session.state.value.backendPopups.isNotEmpty() }
      waitForIdle()
      onRoot().performMouseInput { moveTo(Offset(11f, 10f)) }
      waitForIdle()
      assertEquals(PointerEventType.Enter, events.first())
      assertTrue(PointerEventType.Exit !in events, "$events")
      assertTrue(editorFocused, "the tooltip took the keyboard")
      onRoot().performMouseInput { click(Offset(11f, 10f)) }
      waitForIdle()
      assertEquals(1, presses)
    }
  }
}
