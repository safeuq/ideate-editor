package io.github.safeuq.ideate.client.desktop

import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.awt.ComposeWindow
import androidx.compose.ui.window.Window
import androidx.compose.ui.window.application
import io.github.safeuq.ideate.client.connect.OpenedAs
import io.github.safeuq.ideate.client.connect.StoredText
import io.github.safeuq.ideate.client.connect.WindowBounds
import io.github.safeuq.ideate.client.connect.WindowBoundsStore
import java.awt.GraphicsEnvironment
import java.awt.Rectangle
import kotlin.concurrent.thread
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow

/**
 * A real window, never focused, opened as Main.kt opens the editor window.
 *
 * Bug: https://github.com/safeuq/ideate-editor/issues/631
 */
class WindowPlaceOnScreenTest {
  private val store =
    WindowBoundsStore(
      object : StoredText {
        var text: String? = null

        override fun read() = text

        override fun write(text: String) {
          this.text = text
        }
      },
    )

  /** Opens the window, runs [steps] in it, and quits the app at once. */
  private fun run(place: EditorWindowPlace, steps: suspend (ComposeWindow) -> Unit) {
    val app =
      thread(name = "app") {
        application(exitProcessOnExit = false) {
          Window({}, state = place.window.state, focusable = false) {
            KeepsItsPlace(window, place.window, place::save)
            LaunchedEffect(Unit) {
              steps(window)
              exitApplication()
            }
          }
        }
      }
    app.join(20_000)
    assertFalse(app.isAlive, "The app quits")
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/631 — the project's name comes while the
   * window is still opening: position and size are both the project's. The size stayed the first
   * one, because an event of the opening set it back.
   */
  @Test
  fun aWrongGuessIsPutRightWhileTheWindowOpens() {
    if (GraphicsEnvironment.isHeadless()) return
    store.saveProject("alpha", WindowBounds(60, 80, 500, 400))
    store.saveProject("beta", WindowBounds(120, 140, 620, 460))
    store.showed("link:here:1", null, "alpha")
    val place = EditorWindowPlace(store, OpenedAs("link:here:1", null))
    var shown = Rectangle()
    run(place) { window ->
      while (!window.isShowing) delay(1)
      val first = place.window.state.size
      place.shows("beta", "/work/beta")
      // What the late event of the opening does, before Compose has set the new size.
      place.window.state.size = first
      place.window.applyTo(window)
      delay(800)
      shown = window.bounds
    }
    assertEquals(Rectangle(120, 140, 620, 460), shown)
    assertEquals(WindowBounds(120, 140, 620, 460), store.project("beta"))
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/631 — and a maximized one is maximized; a
   * size set afterwards undid it.
   */
  @Test
  fun aWrongGuessCanBecomeAMaximizedWindow() {
    if (GraphicsEnvironment.isHeadless()) return
    val beta = WindowBounds(120, 140, 620, 460, maximized = true)
    store.saveProject("alpha", WindowBounds(60, 80, 500, 400, maximized = true))
    store.saveProject("beta", beta)
    store.showed("link:here:1", null, "alpha")
    val place = EditorWindowPlace(store, OpenedAs("link:here:1", null))
    var shown = Rectangle()
    run(place) { window ->
      while (!window.isShowing) delay(1)
      place.shows("beta", "/work/beta")
      place.window.applyTo(window)
      delay(1500)
      shown = window.bounds
    }
    assertEquals(screens().first().free, shown)
    assertEquals(beta, store.project("beta"))
  }

  /** Bug: https://github.com/safeuq/ideate-editor/issues/631 — the app quits right after a move. */
  @Test
  fun aMoveJustBeforeQuittingIsSaved() {
    if (GraphicsEnvironment.isHeadless()) return
    val place = EditorWindowPlace(store, OpenedAs("link:here:1", null))
    run(place) { window ->
      while (!window.isShowing) delay(1)
      place.shows("alpha", "/work/alpha")
      delay(500)
      window.setBounds(100, 120, 640, 480)
      delay(100)
    }
    assertEquals(WindowBounds(100, 120, 640, 480), store.project("alpha"))
  }

  /**
   * The editor window as Main.kt opens it, with sessions that show the projects of their flows. The
   * app ends when [open] is false: by then the window has closed by itself, as after the x and
   * after "Close and Stop", which only take it out of the composition.
   */
  private fun runEditor(
    session: MutableState<Flow<ShownProject>>,
    opened: () -> OpenedAs,
    steps: suspend (ComposeWindow) -> Unit,
  ) {
    val app =
      thread(name = "app") {
        application(exitProcessOnExit = false) {
          var open by remember { mutableStateOf(true) }
          if (open) {
            val place = rememberEditorPlace(store, opened)
            Window({}, state = place.window.state, focusable = false) {
              KeepsItsPlace(window, place, session.value) { it }
              LaunchedEffect(Unit) {
                while (!window.isShowing) delay(1)
                steps(window)
                open = false
              }
            }
          }
        }
      }
    app.join(20_000)
    assertFalse(app.isAlive, "The window closes")
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/631 — a reconnect is another session in the
   * same window, with no project at first: the window stays as it is, also when another place is
   * stored for the project by then, and also right after the start.
   */
  @Test
  fun aReconnectLeavesTheWindowWhereItIs() {
    if (GraphicsEnvironment.isHeadless()) return
    store.saveProject("alpha", WindowBounds(60, 80, 500, 400))
    store.showed("link:here:1", null, "alpha")
    val alpha = ShownProject("alpha", "/work/alpha")
    val session = mutableStateOf<Flow<ShownProject>>(MutableStateFlow(alpha))
    var opened = OpenedAs("link:here:1", null)
    val seen = mutableListOf<Rectangle>()
    runEditor(session, { opened }) { window ->
      delay(300)
      seen += window.bounds
      store.saveProject("alpha", WindowBounds(200, 220, 700, 600))
      opened = OpenedAs("link:here:2", "/work/alpha")
      val resumed = MutableStateFlow(ShownProject(null, null))
      session.value = resumed
      delay(300)
      seen += window.bounds
      resumed.value = alpha
      delay(800)
      seen += window.bounds
    }
    assertEquals(List(3) { Rectangle(60, 80, 500, 400) }, seen)
  }

  /** Bug: https://github.com/safeuq/ideate-editor/issues/631 — moved right before the x. */
  @Test
  fun aMoveJustBeforeTheWindowClosesIsSaved() {
    if (GraphicsEnvironment.isHeadless()) return
    val session =
      mutableStateOf<Flow<ShownProject>>(MutableStateFlow(ShownProject("alpha", "/work/alpha")))
    runEditor(session, { OpenedAs("link:here:1", null) }) { window ->
      delay(500)
      window.setBounds(100, 120, 640, 480)
    }
    assertEquals(WindowBounds(100, 120, 640, 480), store.project("alpha"))
  }
}
