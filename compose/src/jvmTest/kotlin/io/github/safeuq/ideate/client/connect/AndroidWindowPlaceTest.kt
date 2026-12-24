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
  private val default = WindowBounds(20, 88, 2520, 1360)
  private val chosen = WindowBounds(500, 300, 1500, 1000)

  private fun window(
    bounds: WindowBounds,
    captionBar: Int = 80,
    multiWindow: Boolean = true,
    display: WindowBounds = WindowBounds(0, 0, 2560, 1600),
    freeform: Boolean = false,
  ) =
    androidWindow(
      multiWindow,
      captionBar,
      freeform,
      bounds,
      display,
      320,
      barsTop = 48,
      barsBottom = 112,
    )

  private fun AndroidWindowPlace.alpha(window: AndroidWindow?) =
    settled(window, "alpha", "/work/alpha")

  private fun launch(from: AndroidWindow? = window(asked)) =
    AndroidWindowPlace.launchBounds(store, opened, from)

  /** Bug: https://github.com/safeuq/ideate-editor/issues/631 */
  @Test
  fun aWindowOpensAsTheUserLeftIt() {
    place.alpha(window(givenBySystem))
    assertEquals(default, launch(), "Nothing chosen yet")
    place.alpha(window(chosen))
    assertEquals(chosen, launch())
    // Another project on the same address has its own.
    place.settled(window(chosen), "beta", "/work/beta")
    assertEquals(default, launch(), "Not alpha's place")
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
    assertEquals(default, launch())
    place.alpha(window(chosen))
    assertNull(launch(from = half), "Started from a split screen")
    assertNull(launch(from = full))
    assertEquals(chosen, launch())
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/654 — Samsung's Android 14 draws the bar
   * outside the app, so there is no caption bar inset.
   */
  @Test
  fun aFreeWindowWithoutACaptionBarIsAWindow() {
    fun free(bounds: WindowBounds) = window(bounds, captionBar = 0, freeform = true)
    place.alpha(free(givenBySystem))
    place.alpha(free(chosen))
    assertEquals(chosen, launch(from = free(asked)))
    place.settled(free(chosen), "beta", "/work/beta")
    assertEquals(default, launch(from = free(asked)), "Not alpha's place")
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
    assertEquals(
      WindowBounds(20, 88, 1880, 840),
      launch(from = window(asked, display = external)),
      "The default on that display",
    )
    assertEquals(chosen, launch())
  }
}
