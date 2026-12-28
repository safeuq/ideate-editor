package io.github.safeuq.ideate.client.session

import com.jetbrains.codeWithMe.model.RdEditorAreaFocusLocation
import com.jetbrains.codeWithMe.model.RdFocusLocation
import com.jetbrains.codeWithMe.model.RdToolWindowFocusLocation
import com.jetbrains.codeWithMe.model.userFocusModel
import com.jetbrains.rd.ide.model.LxSize
import com.jetbrains.rd.ide.model.LxWindow
import com.jetbrains.rd.ide.model.LxWindowEvent
import com.jetbrains.rd.ide.model.LxWindowEventType
import com.jetbrains.rd.ide.model.RdContentTabName
import com.jetbrains.rd.ide.model.Solution
import com.jetbrains.rd.ide.model.ideFrameSynchronizerModel
import com.jetbrains.rd.util.lifetime.Lifetime
import io.github.safeuq.ideate.client.testing.FakeBackend
import io.github.safeuq.ideate.client.testing.addSolution
import io.github.safeuq.ideate.client.testing.showLuxPopup
import io.github.safeuq.ideate.client.ui.lux.LuxFocus
import java.util.concurrent.CopyOnWriteArrayList
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNull

/**
 * Where the user's focus is, told to the backend (`userFocusModel.currentFocus`), on the fake
 * backend.
 */
class UserFocusTest {
  private val fakeBackend = FakeBackend()

  @AfterTest fun closeBackend() = fakeBackend.close()

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/448
   *
   * The focus is sent as JetBrains Client's `UserFocusManager.updateCurrentFocus` does: the editor
   * area, a tool window, or nothing once the window loses the focus. The backend's
   * `GuestFileEditorManager` marks the selected editor focused only for the editor area, and
   * `TrailingSpacesStripper` keeps the caret line's trailing space only in a focused editor.
   */
  @Test
  fun theBackendIsToldWhereTheFocusIs() {
    lateinit var solution: Solution
    fakeBackend.backend { protocol ->
      solution = protocol.addSolution(1, "/work/alpha")
      // The backend's BackendUserFocusHost listens from the session's start.
      solution.userFocusModel
    }
    fakeBackend.settle()
    val session = fakeBackend.session("/work/alpha").also { fakeBackend.settle() }
    fun backendFocus(): RdFocusLocation? {
      var focus: RdFocusLocation? = null
      fakeBackend.backend { focus = solution.userFocusModel.currentFocus.value }
      return focus
    }

    session.setFrameFocused(true)
    session.setActiveToolWindow(null, null)
    fakeBackend.settle()
    assertIs<RdEditorAreaFocusLocation>(backendFocus())

    session.setActiveToolWindow("Project", "Project")
    fakeBackend.settle()
    val toolWindow = assertIs<RdToolWindowFocusLocation>(backendFocus())
    assertEquals("Project", toolWindow.toolWindowId)
    assertEquals(RdContentTabName("Project"), toolWindow.contentTabName)

    session.setActiveToolWindow(null, null)
    session.setFrameFocused(false)
    fakeBackend.settle()
    assertNull(backendFocus())

    session.setFrameFocused(true)
    fakeBackend.settle()
    assertIs<RdEditorAreaFocusLocation>(backendFocus())
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/448
   *
   * The focus known before the project's model came (the screen tells it on its first frame) is
   * sent once the project is there.
   */
  @Test
  fun theFocusKnownBeforeTheProjectIsSentWithIt() {
    val session = fakeBackend.session("/work/alpha").also { fakeBackend.settle() }
    session.setFrameFocused(true)
    session.setActiveToolWindow(null, null)
    fakeBackend.settle()
    lateinit var solution: Solution
    fakeBackend.backend { protocol ->
      solution = protocol.addSolution(1, "/work/alpha")
      solution.userFocusModel
    }
    fakeBackend.settle()
    var focus: RdFocusLocation? = null
    fakeBackend.backend { focus = solution.userFocusModel.currentFocus.value }
    assertIs<RdEditorAreaFocusLocation>(focus)
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/959
   *
   * A second project is on screen before its session has the backend's models. The window's focus
   * was dropped then, so the backend's frame of that project never became the active one.
   */
  @Test
  fun theWindowsFocusKnownBeforeTheProjectIsSentWithIt() {
    val events = CopyOnWriteArrayList<LxWindowEventType>()
    val session = fakeBackend.session("/work/alpha").also { fakeBackend.settle() }
    session.setFrameFocused(true)
    fakeBackend.settle()
    fakeBackend.backend { protocol ->
      val solution = protocol.addSolution(1, "/work/alpha")
      solution.ideFrameSynchronizerModel.transferEvent.advise(Lifetime.Eternal) {
        events += (it as LxWindowEvent).type
      }
    }
    fakeBackend.settle()
    assertEquals(listOf(LxWindowEventType.GainedFocus), events.toList())
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/993
   *
   * A painted popup had the focus, e.g. the one of Git's Branch filter. After it closes the frame
   * and the panel behind it get the focus again, else the backend gives the keys to nothing.
   */
  @Test
  fun aPanelGetsTheFocusBackFromAPaintedPopup() {
    val heard = afterAPaintedPopup {}
    assertEquals(listOf("frame GainedFocus", "panel GainedFocus"), heard)
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/993
   *
   * The click that closes the popup goes into the editor: the panel must not get the focus.
   */
  @Test
  fun aClickElsewhereKeepsTheFocusFromThePanel() {
    assertEquals(emptyList(), afterAPaintedPopup { luxFocus.leave(it) })
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/993
   *
   * The user went to another app, which closes the popup: Ideate has no focus to give back.
   */
  @Test
  fun aPopupThatClosesBehindAnotherAppReturnsNothing() {
    val heard = afterAPaintedPopup { setFrameFocused(false) }
    assertEquals(listOf("frame LostFocus", "panel LostFocus"), heard)
  }

  /** What the frame and a painted panel hear from [before] on, until the popup has closed. */
  private fun afterAPaintedPopup(before: ClientSession.(LuxFocus.Panel) -> Unit): List<String> {
    val heard = CopyOnWriteArrayList<String>()
    fakeBackend.backend { protocol ->
      protocol.addSolution(1, "/work/alpha").ideFrameSynchronizerModel.transferEvent.advise(
        Lifetime.Eternal,
      ) {
        heard += "frame ${(it as LxWindowEvent).type}"
      }
    }
    val session = fakeBackend.session("/work/alpha").also { fakeBackend.settle() }
    session.setFrameFocused(true)
    val panel = LuxFocus.Panel { heard += "panel ${(it as LxWindowEvent).type}" }
    session.luxFocus.enter(panel)
    lateinit var popup: LxWindow
    fakeBackend.backend { popup = it.showLuxPopup(2, LxSize(200, 100)) }
    fakeBackend.settle()
    assertEquals(1, session.state.value.luxDialogs.size)
    heard.clear()
    session.before(panel)
    fakeBackend.settle()
    fakeBackend.backend { popup.visible.set(false) }
    fakeBackend.settle()
    assertEquals(0, session.state.value.luxDialogs.size)
    // The panel is told here directly, the frame over the protocol: no order to compare.
    return heard.sorted()
  }
}
