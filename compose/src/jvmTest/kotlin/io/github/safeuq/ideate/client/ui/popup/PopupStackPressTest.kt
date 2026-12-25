package io.github.safeuq.ideate.client.ui.popup

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.click
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performMouseInput
import com.jetbrains.ide.model.uiautomation.BeLabel
import com.jetbrains.ide.model.uiautomation.DialogResult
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

  /** The popups of 7, 8 and 9 that a press on [text], or outside with null, cancels. */
  private fun cancelledBy(text: String?, staysOpen: Int? = null): Set<Int> {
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
            BeLabel(false).also { it.text.set("popup $id") },
            null,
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
      if (text == null) onRoot().performMouseInput { click(Offset(5f, 5f)) }
      else onNodeWithText(text).performMouseInput { click() }
      waitForIdle()
      fakeBackend.settle()
    }
    return cancelled.toSet()
  }
}
