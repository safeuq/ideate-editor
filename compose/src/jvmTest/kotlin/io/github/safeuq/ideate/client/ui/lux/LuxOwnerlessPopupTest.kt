package io.github.safeuq.ideate.client.ui.lux

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import com.jetbrains.rd.ide.model.LxSize
import com.jetbrains.rd.ide.model.LxWindow
import com.jetbrains.rd.ide.model.LxWindowEvent
import com.jetbrains.rd.ide.model.LxWindowEventType
import com.jetbrains.rd.ide.model.luxModel
import io.github.safeuq.ideate.client.testing.FakeBackend
import io.github.safeuq.ideate.client.testing.addSolution
import io.github.safeuq.ideate.client.testing.showLuxDialog
import io.github.safeuq.ideate.client.testing.showLuxPopup
import io.github.safeuq.ideate.client.testing.showUi
import io.github.safeuq.ideate.client.testing.testFonts
import io.github.safeuq.ideate.client.ui.theme.LocalClientFonts
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.atomic.AtomicInteger
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class LuxOwnerlessPopupTest {
  private val fakeBackend = FakeBackend()

  @AfterTest fun closeBackend() = fakeBackend.close()

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/453
   *
   * In the in-window host a press outside a focusable ownerless popup (the Build eye's "Filters"
   * tooltip) closes it and still reaches what is under it, as in JetBrains Client, where the popup
   * is a window of its own.
   */
  @Test
  fun anOutsidePressClosesThePopupAndStillLands() {
    fakeBackend.backend { protocol -> protocol.addSolution(1, "/work/alpha") }
    fakeBackend.settle()
    val session = fakeBackend.session("/work/alpha")
    fakeBackend.settle()
    val windowEvents = CopyOnWriteArrayList<LxWindowEventType>()
    fakeBackend.backend { protocol ->
      protocol.showLuxPopup(2, LxSize(62, 34)).events.advise(protocol.lifetime) { event ->
        (event as? LxWindowEvent)?.let { windowEvents += it.type }
      }
    }
    fakeBackend.settle()
    val presses = AtomicInteger()
    showUi(
      400,
      300,
      content = {
        CompositionLocalProvider(LocalClientFonts provides testFonts) {
          val state by session.state.collectAsState()
          Box(Modifier.fillMaxSize()) {
            Box(Modifier.fillMaxSize().testTag("under").clickable { presses.incrementAndGet() })
            LuxDialogs(state, session) {}
          }
        }
      },
    ) {
      // The popup is at (0, 0), 62 × 34; the click goes to the middle, (200, 150).
      onNodeWithTag("under").performClick()
      waitForIdle()
      fakeBackend.settle()
      assertEquals(1, presses.get())
      assertTrue(LxWindowEventType.Closing in windowEvents, "events: $windowEvents")
    }
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/578
   *
   * The backend closes the popup while the finger is still down, and the button under the finger
   * gets its click.
   */
  @Test
  fun aButtonGetsItsClickWhenThePopupGoesOnThePress() {
    fakeBackend.backend { protocol -> protocol.addSolution(1, "/work/alpha") }
    fakeBackend.settle()
    val session = fakeBackend.session("/work/alpha")
    fakeBackend.settle()
    fakeBackend.backend { it.showLuxPopup(2, LxSize(62, 34)) }
    fakeBackend.settle()
    val clicks = AtomicInteger()
    showUi(
      400,
      300,
      content = {
        CompositionLocalProvider(LocalClientFonts provides testFonts) {
          val state by session.state.collectAsState()
          Box(Modifier.fillMaxSize()) {
            Box(Modifier.fillMaxSize().testTag("under").clickable { clicks.incrementAndGet() })
            LuxDialogs(state, session) {}
          }
        }
      },
    ) {
      onNodeWithTag("under").performTouchInput { down(center) }
      fakeBackend.backend { it.luxModel.components.remove(2) }
      fakeBackend.settle()
      waitForIdle()
      assertEquals(emptyList(), session.state.value.luxDialogs)
      onNodeWithTag("under").performTouchInput { up() }
      waitForIdle()
      assertEquals(1, clicks.get())
    }
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/865
   *
   * "Add New Configuration" asks for 252 × 539 over its dialog. In a lower window the backend is
   * told the window's height, so its list scrolls to the last row; a popup that fits keeps its
   * size.
   */
  @Test
  fun aPopupHigherThanTheWindowGetsTheWindowsHeight() {
    assertEquals(LxSize(252, 480), sizeInWindow(480, withDialog = true))
    assertEquals(LxSize(252, 390), sizeInWindow(390, withDialog = true), "a phone held sideways")
    assertEquals(LxSize(252, 539), sizeInWindow(800, withDialog = true), "a higher window")
    assertEquals(LxSize(252, 480), sizeInWindow(480, withDialog = false))
  }

  /** The size the backend is told for a popup of 252 × 539 in a window [height] high. */
  private fun sizeInWindow(height: Int, withDialog: Boolean): LxSize? {
    val backend = FakeBackend()
    try {
      backend.backend { protocol -> protocol.addSolution(1, "/work/alpha") }
      backend.settle()
      val session = backend.session("/work/alpha")
      backend.settle()
      lateinit var popup: LxWindow
      backend.backend { protocol ->
        if (withDialog) protocol.showLuxDialog(2, LxSize(300, 200))
        popup = protocol.showLuxPopup(3, LxSize(252, 539))
      }
      backend.settle()
      showUi(
        600,
        height,
        content = {
          CompositionLocalProvider(LocalClientFonts provides testFonts) {
            val state by session.state.collectAsState()
            LuxDialogs(state, session) {}
          }
        },
      ) {
        waitForIdle()
        backend.settle()
      }
      return popup.size.valueOrNull
    } finally {
      backend.close()
    }
  }
}
