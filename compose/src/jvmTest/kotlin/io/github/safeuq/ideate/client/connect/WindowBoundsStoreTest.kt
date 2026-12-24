package io.github.safeuq.ideate.client.connect

import io.github.safeuq.ideate.client.ui.theme.IdeScale
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

/** Bug: https://github.com/safeuq/ideate-editor/issues/631 */
class WindowBoundsStoreTest {
  private class Text(var text: String? = null) : StoredText {
    override fun read() = text

    override fun write(text: String) {
      this.text = text
    }
  }

  private val place = WindowBounds(-1200, 40, 1000, 800, maximized = true)

  /** Bug: https://github.com/safeuq/ideate-editor/issues/631 */
  @Test
  fun placesAreReadBack() {
    val text = Text()
    val store = WindowBoundsStore(text)
    assertNull(store.connections)
    store.connections = place
    store.saveProject("mac:alpha", place.copy(x = 5, fullScreen = true))
    store.saveProject("phone:alpha", place.copy(x = 6))
    store.showed("link:127.0.0.1:5990", "/work/alpha", "mac:alpha")
    store.showed("link:127.0.0.1:5991", "/work/alpha", "phone:alpha")
    val read = WindowBoundsStore(Text(text.text))
    assertEquals(place, read.connections)
    assertEquals(place.copy(x = 5, fullScreen = true), read.project("mac:alpha"))
    // The same folder on two backends: each address has its own.
    assertEquals("mac:alpha", read.expected(OpenedAs("link:127.0.0.1:5990", "/work/alpha")))
    assertEquals("phone:alpha", read.expected(OpenedAs("link:127.0.0.1:5991", null)))
    assertNull(read.expected(OpenedAs("link:127.0.0.1:5990", "/work/beta")))
  }

  /** Bug: https://github.com/safeuq/ideate-editor/issues/631 */
  @Test
  fun aBrokenFileOnlyCostsThePlaces() {
    val text = Text("{\"connections\": {\"x\": 1")
    val store = WindowBoundsStore(text)
    assertNull(store.connections)
    store.connections = place
    assertEquals(place, store.connections)
    assertNull(WindowBoundsStore(Text("{\"connections\": 5}")).connections)
  }

  /** Bug: https://github.com/safeuq/ideate-editor/issues/631 */
  @Test
  fun onlyTheNewestHundredProjectsAreKept() {
    val store = WindowBoundsStore(Text())
    for (number in 1..101) store.saveProject("project$number", place)
    assertNull(store.project("project1"))
    assertEquals(place, store.project("project2"))
    assertEquals(place, store.project("project101"))
  }

  /** Bug: https://github.com/safeuq/ideate-editor/issues/588 */
  @Test
  fun aDialogHasAPlacePerProject() {
    val text = Text()
    val store = WindowBoundsStore(text)
    store.saveProject("mac:alpha", place)
    store.saveDialog("mac:alpha", "BreakpointsDialog", place.copy(x = 7))
    val read = WindowBoundsStore(Text(text.text))
    assertEquals(place.copy(x = 7), read.dialog("mac:alpha", "BreakpointsDialog"))
    assertNull(read.dialog("mac:beta", "BreakpointsDialog"))
    assertEquals(place, read.project("mac:alpha"))
  }

  /**
   * A dialog has a place for each zoom, and starts with the one at 100 %. Saved again and again
   * without a change it keeps its size.
   *
   * Bug: https://github.com/safeuq/ideate-editor/issues/740
   */
  @Test
  fun aDialogHasAPlaceForEachZoom() {
    val store = WindowBoundsStore(Text())
    val larger = place.copy(width = 1250, height = 1000)
    try {
      IdeScale.loadState(null)
      store.saveDialog("mac:alpha", "BreakpointsDialog", place)
      IdeScale.loadState("125")
      assertEquals(place, store.dialog("mac:alpha", "BreakpointsDialog"))
      store.saveDialog("mac:alpha", "BreakpointsDialog", larger)
      repeat(3) {
        val read = store.dialog("mac:alpha", "BreakpointsDialog")!!
        store.saveDialog("mac:alpha", "BreakpointsDialog", read)
      }
      assertEquals(larger, store.dialog("mac:alpha", "BreakpointsDialog"))
      IdeScale.loadState(null)
      assertEquals(place, store.dialog("mac:alpha", "BreakpointsDialog"))
    } finally {
      IdeScale.loadState(null)
    }
  }
}
