package io.github.safeuq.ideate.client.ui.popup

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.click
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performMouseInput
import androidx.compose.ui.test.pressKey
import com.jetbrains.ide.model.uiautomation.BeControl
import com.jetbrains.ide.model.uiautomation.BeLabel
import com.jetbrains.ide.model.uiautomation.BeTextBox
import com.jetbrains.ide.model.uiautomation.BeTextBoxSettings
import com.jetbrains.ide.model.uiautomation.DialogResult
import com.jetbrains.ide.model.uiautomation.UpdateSourceTrigger
import com.jetbrains.rd.ide.model.BeAbstractPopup
import com.jetbrains.rd.util.lifetime.Lifetime
import io.github.safeuq.ideate.client.testing.FakeBackend
import io.github.safeuq.ideate.client.testing.addSolution
import io.github.safeuq.ideate.client.testing.showBackendPopup
import io.github.safeuq.ideate.client.testing.showUi
import io.github.safeuq.ideate.client.testing.testFonts
import io.github.safeuq.ideate.client.ui.theme.LocalClientFonts
import java.util.concurrent.CopyOnWriteArraySet
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals

/** A press while popups of the backend are open one after the other, e.g. a name and its hint. */
@OptIn(ExperimentalTestApi::class)
class PopupStackPressTest {
  private val fakeBackend = FakeBackend()

  @AfterTest fun closeBackend() = fakeBackend.close()

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/845
   *
   * A press outside all of them closes them all.
   */
  @Test fun aPressOutsideClosesEveryPopup() = assertEquals(setOf(7, 8, 9), cancelledBy(null))

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/845
   *
   * A press in one of them closes only those opened after it.
   */
  @Test
  fun aPressInAPopupClosesOnlyThoseAfterIt() {
    assertEquals(setOf(8, 9), cancelledBy("popup 7"))
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/845
   *
   * A popup that stays open on a press outside keeps those before it open too.
   */
  @Test
  fun aPopupThatStaysKeepsThoseBeforeIt() = assertEquals(setOf(9), cancelledBy(null, staysOpen = 8))

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/845
   *
   * Escape closes the newest, also when an older one has the focus.
   */
  @Test
  fun escapeClosesOnlyTheNewest() {
    val cancelled = cancelledBy(focused = 7) { onRoot().performKeyInput { pressKey(Key.Escape) } }
    assertEquals(setOf(9), cancelled)
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/845
   *
   * A click beside the text field of a popup leaves the focus in the field.
   */
  @Test
  fun aClickBesideTheFieldKeepsItsFocus() {
    val field =
      BeTextBox(BeTextBoxSettings(UpdateSourceTrigger.TextChanged)).also { it.text.set("name") }
    cancelledBy(first = field) {
      onNodeWithText("name").performMouseInput { click() }
      waitForIdle()
      onNodeWithText("name").assertIsFocused()
      onNodeWithText("name").performMouseInput { click(Offset(width / 2f, -6f)) }
      waitForIdle()
      onNodeWithText("name").assertIsFocused()
    }
  }

  /** The popups of 7, 8 and 9 that a press on [text], or outside with null, cancels. */
  private fun cancelledBy(text: String?, staysOpen: Int? = null): Set<Int> =
    cancelledBy(staysOpen = staysOpen) {
      if (text == null) onRoot().performMouseInput { click(Offset(5f, 5f)) }
      else onNodeWithText(text).performMouseInput { click() }
    }

  /** The popups of 7 (with [first] in it), 8 and 9 that [act] cancels; [focused] null: all are. */
  private fun cancelledBy(
    staysOpen: Int? = null,
    focused: Int? = null,
    first: BeControl = BeLabel(false).also { it.text.set("popup 7") },
    act: ComposeUiTest.() -> Unit,
  ): Set<Int> {
    val cancelled = CopyOnWriteArraySet<Int>()
    fakeBackend.backend { protocol -> protocol.addSolution(1, "/work/alpha") }
    fakeBackend.settle()
    val session = fakeBackend.session("/work/alpha")
    fakeBackend.settle()
    for (id in 7..9) {
      lateinit var popup: BeAbstractPopup
      fakeBackend.backend { protocol ->
        popup =
          protocol.showBackendPopup(
            id,
            protocol.addSolution(id, "/work/project$id").projectId,
            if (id == 7) first else BeLabel(false).also { it.text.set("popup $id") },
            null,
            focused = focused == null || focused == id,
            cancelOnClickOutside = id != staysOpen,
          )
        popup.result.advise(Lifetime.Eternal) { if (it == DialogResult.CANCEL) cancelled += id }
      }
      fakeBackend.settle()
      fakeBackend.backend { popup.loaded.fire(Unit) }
      fakeBackend.settle()
    }
    showUi(
      600,
      400,
      {
        val state by session.state.collectAsState()
        CompositionLocalProvider(LocalClientFonts provides testFonts) {
          BackendPopups(state.backendPopups, session)
        }
      },
    ) {
      waitUntil { session.state.value.backendPopups.size == 3 }
      waitForIdle()
      act()
      waitForIdle()
      fakeBackend.settle()
    }
    return cancelled.toSet()
  }
}
