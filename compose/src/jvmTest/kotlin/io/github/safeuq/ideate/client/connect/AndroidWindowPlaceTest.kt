package io.github.safeuq.ideate.client.connect

import io.github.safeuq.ideate.client.testing.MemoryText
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull

/**
 * The editor window on Android's desktop; the numbers are a tablet emulator's (Android 16).
 *
 * Bug: https://github.com/safeuq/ideate-editor/issues/631
 */
class AndroidWindowPlaceTest {
  private val store = WindowBoundsStore(MemoryText())
  private val opened = OpenedAs("link:10.0.2.2:5990", null)
  private val place = AndroidWindowPlace(store, opened)
  private val asked = WindowBounds(300, 200, 1200, 800)
  private val givenBySystem = WindowBounds(680, 288, 1200, 800)
  private val chosen = WindowBounds(500, 300, 1500, 1000)

  private fun window(
    bounds: WindowBounds,
    captionBar: Int = 80,
    multiWindow: Boolean = true,
    display: WindowBounds = WindowBounds(0, 0, 2560, 1600),
  ) = androidWindow(multiWindow, captionBar, bounds, display, 320, barsTop = 48, barsBottom = 112)

  private fun AndroidWindowPlace.alpha(window: AndroidWindow?) =
    settled(window, "alpha", "/work/alpha")

  private fun launch(from: AndroidWindow? = window(asked)) =
    AndroidWindowPlace.launchBounds(store, opened, from)

  /** Bug: https://github.com/safeuq/ideate-editor/issues/631 */
  @Test
  fun aWindowOpensAsTheUserLeftIt() {
    place.alpha(window(givenBySystem))
    assertNull(launch(), "Nothing chosen yet: the system's own place")
    place.alpha(window(chosen))
    assertEquals(chosen, launch())
    // Another project on the same address has its own.
    place.settled(window(chosen), "beta", "/work/beta")
    assertNull(launch())
    place.settled(window(asked), "beta", "/work/beta")
    assertEquals(asked, launch())
    assertEquals(
      chosen,
      AndroidWindowPlace.launchBounds(store, opened.copy(path = "/work/alpha"), window(asked)),
    )
  }

  /** Bug: https://github.com/safeuq/ideate-editor/issues/631 — it is not where it was asked for. */
  @Test
  fun thePlaceTheSystemChoseIsNotSaved() {
    place.alpha(window(givenBySystem))
    place.alpha(window(asked))
    assertEquals(asked, launch())
    val next = AndroidWindowPlace(store, opened)
    next.settled(window(givenBySystem), null, null)
    next.alpha(window(givenBySystem))
    next.alpha(window(givenBySystem))
    assertEquals(asked, launch())
  }

  /** Bug: https://github.com/safeuq/ideate-editor/issues/631 */
  @Test
  fun aSplitOrFullScreenIsNoWindow() {
    assertNotNull(window(chosen))
    val half = window(WindowBounds(1290, 0, 1270, 1600), captionBar = 0)
    val full = window(WindowBounds(0, 0, 2560, 1600), captionBar = 0, multiWindow = false)
    assertNull(half)
    assertNull(full)
    place.alpha(window(givenBySystem))
    place.alpha(half)
    place.alpha(full)
    assertNull(launch())
    place.alpha(window(chosen))
    assertNull(launch(from = half), "Started from a split screen")
    assertNull(launch(from = full))
    assertEquals(chosen, launch())
  }

  /** Bug: https://github.com/safeuq/ideate-editor/issues/631 */
  @Test
  fun aMaximizedWindowKeepsThePlaceBefore() {
    place.alpha(window(givenBySystem))
    place.alpha(window(chosen))
    place.alpha(window(WindowBounds(0, 48, 2560, 1440)))
    assertEquals(chosen, launch())
    place.alpha(window(chosen))
    assertEquals(chosen, launch())
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/631 — e.g. an external screen, or turned.
   */
  @Test
  fun eachDisplayHasItsOwnPlace() {
    val external = WindowBounds(0, 0, 1920, 1080)
    place.alpha(window(givenBySystem))
    place.alpha(window(chosen))
    // The system moved it there: not the user's place on that display.
    place.alpha(window(WindowBounds(100, 100, 900, 700), display = external))
    assertNull(launch(from = window(asked, display = external)))
    assertEquals(chosen, launch())
  }
}
