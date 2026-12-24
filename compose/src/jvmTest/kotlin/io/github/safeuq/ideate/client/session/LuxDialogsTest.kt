package io.github.safeuq.ideate.client.session

import com.jetbrains.rd.ide.model.LuxLayoutSource
import com.jetbrains.rd.ide.model.LxDialog
import com.jetbrains.rd.ide.model.LxFrame
import com.jetbrains.rd.ide.model.LxFrameInfo
import com.jetbrains.rd.ide.model.LxIdeFrameRef
import com.jetbrains.rd.ide.model.LxMouseEvent
import com.jetbrains.rd.ide.model.LxMouseEventType
import com.jetbrains.rd.ide.model.LxMouseWheelEvent
import com.jetbrains.rd.ide.model.LxPanel
import com.jetbrains.rd.ide.model.LxPoint
import com.jetbrains.rd.ide.model.LxRect
import com.jetbrains.rd.ide.model.LxSize
import com.jetbrains.rd.ide.model.LxWindowEvent
import com.jetbrains.rd.ide.model.LxWindowEventType
import com.jetbrains.rd.ide.model.RdProjectId
import com.jetbrains.rd.ide.model.luxModel
import com.jetbrains.rd.util.lifetime.Lifetime
import io.github.safeuq.ideate.client.testing.FakeBackend
import io.github.safeuq.ideate.client.testing.addSolution
import io.github.safeuq.ideate.client.testing.showLuxDialog
import io.github.safeuq.ideate.client.testing.showLuxPopup
import java.util.concurrent.CopyOnWriteArrayList
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals

/** Backend dialogs over Lux (`LuxDialogs`), on the fake backend. */
class LuxDialogsTest {
  private val fakeBackend = FakeBackend()

  @AfterTest fun closeBackend() = fakeBackend.close()

  private fun session(): ClientSession {
    fakeBackend.backend { protocol -> protocol.addSolution(1, "/work/alpha") }
    fakeBackend.settle()
    return fakeBackend.session("/work/alpha").also { fakeBackend.settle() }
  }

  private fun ClientSession.dialog(id: Int) = state.value.luxDialogs.single { it.id == id }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/56
   *
   * A preferred size that comes after the dialog shows is taken too, and written back as its size:
   * the decompiler's licence dialog grew from 555 × 158 to 555 × 389 and showed its buttons cut
   * off.
   */
  @Test
  fun aDialogFollowsEveryPreferredSize() {
    val session = session()
    lateinit var dialog: LxDialog
    fakeBackend.backend { protocol -> dialog = protocol.showLuxDialog(1, LxSize(555, 158)) }
    fakeBackend.settle()
    fakeBackend.backend { dialog.preferredSize.set(LxSize(555, 389)) }
    fakeBackend.settle()
    assertEquals(555 to 389, session.dialog(1).let { it.width to it.height })
    var backendSize: LxSize? = null
    fakeBackend.backend { backendSize = dialog.size.valueOrNull }
    assertEquals(LxSize(555, 389), backendSize)
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/697
   *
   * The "Resolve" link over a file with a conflict opens its merge window as a frame of the project
   * (`LxFrame`). It is shown as a dialog; the backend's main window and its welcome screen aren't.
   */
  @Test
  fun aFrameOfTheProjectIsShown() {
    val session = session()
    fakeBackend.backend { protocol ->
      val project = RdProjectId("alpha")
      fun frame(id: Int, isMainWindow: Boolean, projectId: RdProjectId?) {
        val info = LxFrameInfo(isMainWindow, projectId, "ideate-test", "MyJFrame")
        val frame =
          LxFrame(
            LxIdeFrameRef(),
            false,
            false,
            false,
            emptyList(),
            LuxLayoutSource.Frontend,
            true,
            info,
          )
        protocol.luxModel.components[id] = frame
        frame.title.set("Merge Revisions")
        frame.preferredSize.set(LxSize(300, 200))
        frame.visible.set(true)
      }
      frame(1, isMainWindow = true, project)
      frame(2, isMainWindow = false, null)
      frame(3, isMainWindow = false, project)
    }
    fakeBackend.settle()
    val shown = session.state.value.luxDialogs.single()
    assertEquals(listOf(3, "Merge Revisions", 300), listOf(shown.id, shown.title, shown.width))
    assertEquals(false to false, shown.modal to shown.popup)
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/26
   *
   * The dialog is placed where the backend put it (its popups go at their offset from it, under
   * their combo), and the soft keyboard is for a focused text field only (`inputLocation`).
   */
  @Test
  fun aDialogTakesItsPositionAndTextFocus() {
    val session = session()
    lateinit var dialog: LxDialog
    fakeBackend.backend { protocol -> dialog = protocol.showLuxDialog(1, LxSize(400, 200)) }
    fakeBackend.settle()
    // The backend places the dialog once the client gave it a size, e.g. Rename at (282, 242).
    fakeBackend.backend { dialog.position.set(LxPoint(282.0, 242.0)) }
    fakeBackend.settle()
    assertEquals(282 to 242, session.dialog(1).let { it.x to it.y })
    assertEquals(false, session.dialog(1).acceptsText)
    fakeBackend.backend { dialog.inputLocation.set(LxRect(12, 40, 1, 18)) }
    fakeBackend.settle()
    assertEquals(true, session.dialog(1).acceptsText)
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/26
   *
   * A popup over a dialog (e.g. Rename's Scope list) leaves the focus with its dialog, as an OS
   * does for a combo's list: the dialog is activated and focused, the popup is not.
   */
  @Test
  fun aPopupLeavesTheFocusWithItsDialog() {
    val session = session()
    val focusEvents = CopyOnWriteArrayList<Pair<Int, LxWindowEventType>>()
    fun recordFocus(id: Int, window: LxPanel, lifetime: Lifetime) =
      window.events.advise(lifetime) { event ->
        (event as? LxWindowEvent)?.let { focusEvents += id to it.type }
      }
    fakeBackend.backend { protocol ->
      recordFocus(1, protocol.showLuxDialog(1, LxSize(400, 200)), protocol.lifetime)
    }
    fakeBackend.settle()
    fakeBackend.backend { protocol ->
      recordFocus(2, protocol.showLuxPopup(2, LxSize(200, 100)), protocol.lifetime)
    }
    fakeBackend.settle()
    assertEquals(listOf(1, 2), session.state.value.luxDialogs.map { it.id })
    assertEquals(
      listOf(1 to LxWindowEventType.Activated, 1 to LxWindowEventType.GainedFocus),
      focusEvents.toList(),
    )
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/753
   *
   * rd delivers what was sent without a connection after the reconnect. Clicks made meanwhile are
   * dropped, and a button that was down when the connection went is let go outside the dialog.
   * Moves and the wheel are dropped too. The first click after the reconnect works.
   */
  @Test
  fun clicksWithoutAConnectionNeverReachTheBackend() {
    val session = session()
    val received = CopyOnWriteArrayList<String>()
    fakeBackend.backend { protocol ->
      protocol.showLuxDialog(1, LxSize(400, 200)).events.advise(Lifetime.Eternal) { event ->
        (event as? LxMouseEvent)?.let { received += "${it.type} ${it.x}" }
        (event as? LxMouseWheelEvent)?.let { received += "${it.type} ${it.x}" }
      }
    }
    fakeBackend.settle()
    fun wheel() {
      session.luxEvent(
        1,
        LxMouseWheelEvent(
          0,
          3,
          1,
          1.0,
          LxMouseEventType.Wheel,
          20,
          30,
          120,
          130,
          0,
          false,
          0,
          false,
          0,
        ),
      )
      fakeBackend.settle()
    }
    fun mouse(vararg types: LxMouseEventType) {
      for (type in types) session.luxEvent(
        1,
        LxMouseEvent(type, 20, 30, 120, 130, 1, false, 1, false, 0),
      )
      fakeBackend.settle()
    }

    mouse(LxMouseEventType.Pressed)
    fakeBackend.connectionDown(true)
    mouse(LxMouseEventType.Released, LxMouseEventType.Clicked)
    // A whole click while the connection is down, and one that ends after the reconnect.
    mouse(LxMouseEventType.Pressed, LxMouseEventType.Released, LxMouseEventType.Clicked)
    mouse(LxMouseEventType.Entered, LxMouseEventType.Moved, LxMouseEventType.Exited)
    wheel()
    mouse(LxMouseEventType.Pressed)
    fakeBackend.connectionDown(false)
    mouse(LxMouseEventType.Released, LxMouseEventType.Clicked)
    assertEquals(listOf("Pressed 20", "Released $OFF_WINDOW", "Exited 20"), received)

    received.clear()
    mouse(LxMouseEventType.Pressed, LxMouseEventType.Released, LxMouseEventType.Clicked)
    mouse(LxMouseEventType.Moved)
    wheel()
    assertEquals(
      listOf("Pressed 20", "Released 20", "Clicked 20", "Moved 20", "Wheel 20"),
      received,
    )
  }
}
