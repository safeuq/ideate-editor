package io.github.safeuq.ideate.client.ui.dialog

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.click
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.performMouseInput
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.height
import com.jetbrains.rd.ide.model.LxDialog
import com.jetbrains.rd.ide.model.LxMouseEvent
import com.jetbrains.rd.ide.model.LxRect
import com.jetbrains.rd.ide.model.LxSize
import com.jetbrains.rd.util.lifetime.Lifetime
import io.github.safeuq.ideate.client.testing.FakeBackend
import io.github.safeuq.ideate.client.testing.addSolution
import io.github.safeuq.ideate.client.testing.boundsOfText
import io.github.safeuq.ideate.client.testing.showLuxDialog
import io.github.safeuq.ideate.client.testing.showUi
import io.github.safeuq.ideate.client.testing.testFonts
import io.github.safeuq.ideate.client.ui.LocalDialog
import io.github.safeuq.ideate.client.ui.lux.DialogPopup
import io.github.safeuq.ideate.client.ui.lux.LuxDialogs
import io.github.safeuq.ideate.client.ui.overWindow
import io.github.safeuq.ideate.client.ui.popup.PopupLayer
import io.github.safeuq.ideate.client.ui.theme.LocalClientFonts
import java.util.concurrent.CopyOnWriteArrayList
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** Dialogs in the room Android leaves over the soft keyboard ([LocalDialog]). */
@OptIn(ExperimentalComposeUiApi::class)
class LowDialogTest {
  private val fakeBackend = FakeBackend()
  private var room by mutableIntStateOf(600)

  @AfterTest fun closeBackend() = fakeBackend.close()

  /** Stands for Android's dialog window: its content gets [room] dp of height. */
  private fun showInRoom(content: @Composable () -> Unit, check: ComposeUiTest.() -> Unit) =
    showUi(
      500,
      600,
      content = {
        CompositionLocalProvider(
          LocalClientFonts provides testFonts,
          LocalDialog provides
            { _, _, _, dialog ->
              Box(Modifier.size(500.dp, room.dp)) { dialog() }
            },
          content = content,
        )
      },
      check = check,
    )

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/555
   *
   * The dialog's buttons stay above the soft keyboard: the content between them scrolls instead.
   */
  @Test
  fun theButtonsStayInALowRoom() =
    showInRoom(
      {
        DialogWrapper("Title", listOf(DialogAction("OK") {}), onCancel = {}) {
          BasicText("First")
          Spacer(Modifier.height(500.dp))
        }
      },
    ) {
      assertTrue(boundsOfText("OK").bottom > 300.dp)
      room = 300
      waitForIdle()
      assertTrue(boundsOfText("OK").bottom <= 300.dp, "${boundsOfText("OK")}")
    }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/814
   *
   * A message longer than the window scrolls, and the buttons stay in the window.
   */
  @Test
  fun aLongMessageLeavesRoomForTheButtons() =
    showInRoom(
      {
        MessageDialog(
          "Title",
          "word ".repeat(600),
          MessageKind.ERROR,
          listOf(DialogAction("OK") {}),
          {},
        )
      },
    ) {
      room = 300
      waitForIdle()
      assertTrue(boundsOfText("OK").bottom <= 300.dp, "${boundsOfText("OK")}")
      assertTrue(boundsOfText("OK").height > 10.dp, "${boundsOfText("OK")}")
    }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/555
   *
   * A backend dialog with its text field at the bottom: when the room gets lower it scrolls to the
   * caret, so a click there reaches the field.
   */
  @Test
  fun aBackendDialogScrollsToItsCaret() {
    fakeBackend.backend { protocol -> protocol.addSolution(1, "/work/alpha") }
    fakeBackend.settle()
    val session = fakeBackend.session("/work/alpha")
    fakeBackend.settle()
    val clicks = CopyOnWriteArrayList<Int>()
    fakeBackend.backend { protocol ->
      val dialog = protocol.showLuxDialog(1, LxSize(400, 500))
      dialog.inputLocation.set(LxRect(12, 460, 1, 18))
      dialog.events.advise(Lifetime.Eternal) { event ->
        if (event is LxMouseEvent) clicks += event.y
      }
    }
    fakeBackend.settle()
    showInRoom({ LuxDialogs(session.state.value, session) {} }) {
      room = 300
      waitForIdle()
      onNode(isRoot()).performMouseInput { click(Offset(100f * density, 290f * density)) }
      waitForIdle()
      fakeBackend.settle()
      // The caret ends at 478, its field about 10 lower: that is at the room's bottom, 300.
      assertEquals(290 + 488 - 300, clicks.last())
    }
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/913
   *
   * A backend dialog too wide for the window, e.g. Tag with a long folder: what was typed past the
   * window's edge couldn't be seen. The dialog follows the caret there, and back to the field's
   * start.
   */
  @Test
  fun aBackendDialogFollowsItsCaretSideways() {
    fakeBackend.backend { protocol -> protocol.addSolution(1, "/work/alpha") }
    fakeBackend.settle()
    val session = fakeBackend.session("/work/alpha")
    fakeBackend.settle()
    val clicks = CopyOnWriteArrayList<Int>()
    lateinit var dialog: LxDialog
    fakeBackend.backend { protocol ->
      dialog = protocol.showLuxDialog(1, LxSize(900, 300))
      dialog.minimumSize.set(LxSize(900, 300))
      dialog.events.advise(Lifetime.Eternal) { event ->
        if (event is LxMouseEvent) clicks += event.x
      }
    }
    fakeBackend.settle()
    showInRoom({ LuxDialogs(session.state.value, session) {} }) {
      waitForIdle()
      fakeBackend.settle()
      fun clickedWithCaretAt(x: Int): Int {
        fakeBackend.backend { dialog.inputLocation.set(LxRect(x, 60, 1, 18)) }
        fakeBackend.settle()
        waitForIdle()
        onNode(isRoot()).performMouseInput { click(Offset(300f * density, 200f * density)) }
        waitForIdle()
        fakeBackend.settle()
        return clicks.last()
      }
      // 484 of the window's 500 dp are the dialog's, at 0.75. The caret ends at 801, its field
      // about 10 later: that is at the right edge. Then at the left one. Whole pixels: 1 off is
      // fine.
      assertEquals(300 / 0.75f + 811 - 484 / 0.75f, clickedWithCaretAt(800).toFloat(), 1f)
      assertEquals(300 / 0.75f + 90, clickedWithCaretAt(100).toFloat(), 1f)
    }
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/581
   *
   * A press beside a dialog closes the list popup open over it, and never the dialog.
   */
  @Test
  fun aPressBesideTheDialogClosesItsPopup() {
    var popupOpen by mutableStateOf(true)
    var cancelled = false
    showUi(
      600,
      400,
      content = {
        Box(Modifier.size(600.dp, 400.dp))
        DialogWindow(
          emptyList(),
          onCancel = { cancelled = true },
          focusFrame = false,
          popup =
            DialogPopup(cancelOnClickOutside = true, isFocused = true) { popupOpen = false }
              .takeIf { popupOpen },
        ) {
          Box(Modifier.size(100.dp))
          PopupLayer(popupOpen, { popupOpen = false }, modifier = Modifier.overWindow()) {}
        }
      },
    ) {
      repeat(2) {
        onAllNodes(isRoot())[0].performMouseInput { click(Offset(5f, 5f)) }
        waitForIdle()
        assertFalse(popupOpen)
        assertFalse(cancelled)
      }
    }
  }
}
