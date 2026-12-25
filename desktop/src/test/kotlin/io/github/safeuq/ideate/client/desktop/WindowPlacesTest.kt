package io.github.safeuq.ideate.client.desktop

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.WindowPlacement
import androidx.compose.ui.window.WindowPosition
import androidx.compose.ui.window.WindowState
import io.github.safeuq.ideate.client.connect.OpenedAs
import io.github.safeuq.ideate.client.connect.StoredText
import io.github.safeuq.ideate.client.connect.WindowBounds
import io.github.safeuq.ideate.client.connect.WindowBoundsStore
import java.awt.Rectangle
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.runBlocking

/**
 * The windows open where they were left.
 *
 * Bug: https://github.com/safeuq/ideate-editor/issues/631
 */
class WindowPlacesTest {
  /** A MacBook's screen: the menu bar takes 33 at the top. */
  private val laptop = Screen(Rectangle(0, 0, 1728, 1117), Rectangle(0, 33, 1728, 1084))
  /** An external screen to the right of it. */
  private val external = Screen(Rectangle(1728, 0, 2560, 1440), Rectangle(1728, 25, 2560, 1415))
  private var screens = listOf(laptop, external)
  private var now = 0L

  private var text: String? = null
  private var writes = 0
  private val store =
    WindowBoundsStore(
      object : StoredText {
        override fun read() = text

        override fun write(text: String) {
          this@WindowPlacesTest.text = text
          writes++
        }
      },
    )

  private val leftPlace = WindowBounds(10, 50, 900, 700)
  private val rightPlace = WindowBounds(1800, 60, 1500, 1200)
  private val link = "link:127.0.0.1:5990"

  private fun placed(saved: WindowBounds?) =
    PlacedWindow(saved, { screens }, ::defaultEditorBounds, onMac = true)

  private fun editor(path: String? = null) =
    EditorWindowPlace(store, OpenedAs(link, path), { screens }, onMac = true, clock = { now })

  /** The project is named, and the open window gets its bounds. */
  private fun EditorWindowPlace.names(id: String, path: String?) {
    shows(id, path)
    show()
  }

  private fun EditorWindowPlace.show() = window.apply({}) { asked += it }

  private val asked = mutableListOf<WindowPlacement>()

  private val WindowState.bounds
    get() =
      listOf(position.x, position.y, size.width, size.height).map {
        it.value.toInt()
      }

  private fun WindowState.become(bounds: Rectangle, placement: WindowPlacement = this.placement) {
    this.placement = placement
    position = WindowPosition(bounds.x.dp, bounds.y.dp)
    size = DpSize(bounds.width.dp, bounds.height.dp)
  }

  /** Bug: https://github.com/safeuq/ideate-editor/issues/631 */
  @Test
  fun aWindowOpensWhereItWasLeft() {
    val window = placed(rightPlace)
    assertEquals(listOf(1800, 60, 1500, 1200), window.state.bounds)
    assertFalse(window.moved)
    window.state.become(Rectangle(20, 60, 1000, 800))
    assertTrue(window.moved)
    assertEquals(WindowBounds(20, 60, 1000, 800), window.current())
  }

  /** Bug: https://github.com/safeuq/ideate-editor/issues/631 — also where IntelliJ puts it. */
  @Test
  fun withoutASavedPlaceTheDefaultsAreIntelliJs() {
    assertEquals(listOf(164, 75, 1400, 1000), placed(null).state.bounds)
    assertEquals(Rectangle(464, 177, 800, 650), defaultConnectionsBounds(laptop))
    val small = Screen(Rectangle(0, 0, 1280, 800), Rectangle(0, 25, 1280, 775))
    assertEquals(Rectangle(10, 45, 1260, 735), defaultEditorBounds(small))
  }

  /** Bug: https://github.com/safeuq/ideate-editor/issues/631 — a screen gone or smaller. */
  @Test
  fun thePlaceIsFittedToAScreenThatExists() {
    screens = listOf(laptop)
    assertNull(fitToScreen(rightPlace, screens))
    assertEquals(listOf(164, 75, 1400, 1000), placed(rightPlace).state.bounds)
    val tooLarge = WindowBounds(-60, -20, 2000, 1400)
    assertEquals(Rectangle(-10, 23, 1738, 1094), fitToScreen(tooLarge, screens))
    val tiny = WindowBounds(100, 100, 5, 5)
    assertEquals(Rectangle(100, 100, 350, 150), fitToScreen(tiny, screens))
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/631 — macOS un-maximizes a window whose
   * bounds are too large, so only the location is restored first, as `createIdeFrame` does.
   */
  @Test
  fun aMaximizedWindowKeepsItsNormalBounds() {
    val saved = leftPlace.copy(maximized = true)
    val window = placed(saved)
    assertEquals(WindowPlacement.Maximized, window.state.placement)
    assertEquals(listOf(10, 50, 1400, 1000), window.state.bounds)
    assertFalse(window.arrived)
    assertEquals(saved, window.current())
    window.state.become(laptop.free)
    assertTrue(window.arrived)
    assertEquals(saved, window.current())
    assertFalse(window.moved)
    // To the other screen while maximized: the normal bounds go along, in proportion.
    window.state.become(external.free)
    assertEquals(WindowBounds(1742, 64, 1333, 902, maximized = true), window.current())
    window.state.become(Rectangle(30, 60, 900, 700), WindowPlacement.Floating)
    assertEquals(WindowBounds(30, 60, 900, 700), window.current())
  }

  /** Bug: https://github.com/safeuq/ideate-editor/issues/631 */
  @Test
  fun aFullScreenWindowKeepsItsNormalBounds() {
    val saved = leftPlace.copy(fullScreen = true)
    val window = placed(saved)
    assertEquals(WindowPlacement.Floating, window.state.placement)
    assertEquals(listOf(10, 50, 900, 700), window.state.bounds)
    repeat(2) { window.apply({}) { asked += it } }
    assertEquals(listOf(WindowPlacement.Fullscreen), asked, "Asked for once")
    assertFalse(window.arrived)
    window.state.become(laptop.all, WindowPlacement.Fullscreen)
    assertTrue(window.arrived)
    assertEquals(saved, window.current())
    // Leaving: the window is still as large as the screen for a moment.
    window.state.placement = WindowPlacement.Floating
    assertEquals(leftPlace, window.current())
    window.state.become(Rectangle(10, 50, 900, 700))
    assertEquals(leftPlace, window.current())
  }

  /** Bug: https://github.com/safeuq/ideate-editor/issues/631 */
  @Test
  fun boundsUnderAHundredAreNotKept() {
    val window = placed(leftPlace)
    window.state.become(Rectangle(10, 50, 90, 700))
    assertEquals(leftPlace, window.current())
  }

  /** Bug: https://github.com/safeuq/ideate-editor/issues/631 — the guess is right. */
  @Test
  fun aProjectOpensWhereItWasLeftOnItsAddress() {
    store.saveProject("alpha", leftPlace)
    store.showed(link, "/work/alpha", "alpha")
    writes = 0
    for (place in listOf(editor(), editor("/work/alpha"))) {
      assertEquals(listOf(10, 50, 900, 700), place.window.state.bounds)
      place.names("alpha", "/work/alpha")
      assertEquals(listOf(10, 50, 900, 700), place.window.state.bounds)
      place.save()
    }
    assertEquals(0, writes, "The start writes nothing")
  }

  private fun alphaExpectedBetaSaved(): EditorWindowPlace {
    store.saveProject("alpha", leftPlace)
    store.saveProject("beta", rightPlace)
    store.showed(link, "/work/alpha", "alpha")
    return editor()
  }

  /** Bug: https://github.com/safeuq/ideate-editor/issues/631 — the guess is wrong. */
  @Test
  fun anotherProjectThanExpectedMovesTheWindowOnce() {
    val place = alphaExpectedBetaSaved()
    now = 300
    place.names("beta", "/work/beta")
    assertEquals(listOf(1800, 60, 1500, 1200), place.window.state.bounds)
    place.save()
    assertEquals(rightPlace, store.project("beta"))
    // Another project in the open window: it stays, and the place is that project's now too.
    place.names("alpha", "/work/alpha")
    assertEquals(listOf(1800, 60, 1500, 1200), place.window.state.bounds)
    assertEquals(rightPlace, store.project("alpha"))
  }

  /** Bug: https://github.com/safeuq/ideate-editor/issues/631 — named too late to move. */
  @Test
  fun aProjectNamedLateDoesNotMoveTheWindow() {
    val place = alphaExpectedBetaSaved()
    now = 2001
    place.names("beta", "/work/beta")
    assertEquals(listOf(10, 50, 900, 700), place.window.state.bounds)
    place.save()
    assertEquals(rightPlace, store.project("beta"), "Its own place until the user moves the window")
    place.window.state.become(Rectangle(40, 80, 900, 700))
    place.save()
    assertEquals(WindowBounds(40, 80, 900, 700), store.project("beta"))
  }

  /** Bug: https://github.com/safeuq/ideate-editor/issues/631 — the user was faster. */
  @Test
  fun aWindowTheUserMovedStays() {
    val place = alphaExpectedBetaSaved()
    place.window.state.become(Rectangle(40, 80, 900, 700))
    now = 300
    place.names("beta", "/work/beta")
    assertEquals(listOf(40, 80, 900, 700), place.window.state.bounds)
    place.save()
    assertEquals(WindowBounds(40, 80, 900, 700), store.project("beta"))
    assertEquals(leftPlace, store.project("alpha"))
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/631 — a history entry of beta: the backend
   * shows alpha first and beta a moment later, in the same window.
   */
  @Test
  fun theProjectOfTheHistoryEntryIsWaitedFor() {
    store.saveProject("alpha", leftPlace)
    store.saveProject("beta", rightPlace)
    val place = editor("/work/beta")
    assertEquals(listOf(164, 75, 1400, 1000), place.window.state.bounds)
    place.names("alpha", "/work/alpha")
    assertEquals(listOf(164, 75, 1400, 1000), place.window.state.bounds)
    now = 400
    place.names("beta", "/work/beta")
    assertEquals(listOf(1800, 60, 1500, 1200), place.window.state.bounds)
    assertEquals(leftPlace, store.project("alpha"))
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/631 — only the address is known: a
   * maximized window is maximized once the project is sure.
   */
  @Test
  fun aGuessedWindowIsMaximizedOnceTheProjectIsSure() {
    store.saveProject("alpha", leftPlace.copy(maximized = true))
    store.showed(link, null, "alpha")
    val place = editor()
    assertEquals(WindowPlacement.Floating, place.window.state.placement)
    assertEquals(listOf(10, 50, 900, 700), place.window.state.bounds)
    place.shows("alpha", null)
    assertFalse(place.window.arrived)
    place.show()
    assertEquals(leftPlace.copy(maximized = true), place.window.current())
    place.window.state.become(laptop.free, WindowPlacement.Maximized)
    assertTrue(place.window.arrived)
    place.save()
    assertEquals(leftPlace.copy(maximized = true), store.project("alpha"))
  }

  /** Bug: https://github.com/safeuq/ideate-editor/issues/631 — the panes wait, but not for long. */
  @Test
  fun theToolWindowsWaitForTheWindowsSize() = runBlocking {
    store.saveProject("alpha", leftPlace.copy(maximized = true))
    store.showed(link, "/work/alpha", "alpha")
    val place = editor("/work/alpha")
    place.names("alpha", "/work/alpha")
    place.window.state.become(laptop.free)
    place.awaitPlace("alpha")
    assertTrue(place.window.arrived)
    now = 2001
    editor("/work/alpha").also { now += 2001 }.awaitPlace("alpha")
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/738
   *
   * A tab let go outside gets its window around the pointer, on the pointer's screen, and all of it
   * in view.
   */
  @Test
  fun aTabLetGoOutsideGetsItsWindowAroundThePointer() {
    fun around(x: Int, y: Int, width: Int = 1000, height: Int = 600) =
      placeAround(
          Offset(x.toFloat(), y.toFloat()),
          Size(width.toFloat(), height.toFloat()),
          screens,
        )
        .bounds
    assertEquals(WindowBounds(300, 200, 1000, 660), around(800, 500))
    assertEquals(WindowBounds(728, 457, 1000, 660), around(1700, 1100))
    assertEquals(WindowBounds(1728, 25, 1000, 660), around(1800, 30))
    assertEquals(WindowBounds(0, 33, 1728, 1084), around(800, 500, 3000, 2000))
  }
}
