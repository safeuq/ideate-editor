package io.github.safeuq.ideate.client.ui

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import io.github.safeuq.ideate.client.session.BackendToolWindow
import io.github.safeuq.ideate.client.session.SavedLayout
import kotlin.test.Test
import kotlin.test.assertEquals

class ToolWindowDropTest {
  private fun window(id: String, place: Place) = ToolWindow(id, id, null, place)

  private val project = window("Project", Place.LEFT_TOP)
  private val commit = window("Commit", Place.LEFT_TOP)
  private val structure = window("Structure", Place.LEFT_BOTTOM)

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/536
   *
   * `recomputeBounds`: the gap opens in front of the first button whose middle the dragged one's
   * start has not passed; the separator divides the halves.
   */
  @Test
  fun theGapFollowsTheButtonAlongTheBar() {
    val section =
      BarSection(
        listOf(Place.LEFT_TOP to listOf(project, commit), Place.LEFT_BOTTOM to listOf(structure)),
      )
    fun at(along: Float) = section.dropAt(along, 40f)
    assertEquals(ToolWindowDrop(Place.LEFT_TOP, project, 0), at(-5f))
    assertEquals(ToolWindowDrop(Place.LEFT_TOP, project, 0), at(19f))
    assertEquals(ToolWindowDrop(Place.LEFT_TOP, commit, 1), at(30f))
    assertEquals(ToolWindowDrop(Place.LEFT_TOP, null, 2), at(84f))
    assertEquals(ToolWindowDrop(Place.LEFT_BOTTOM, structure, 0), at(90f))
    assertEquals(ToolWindowDrop(Place.LEFT_BOTTOM, null, 1), at(500f))

    // An empty half can be reached, at either end.
    val empty = BarSection(listOf(Place.LEFT_TOP to listOf(project), Place.LEFT_BOTTOM to listOf()))
    assertEquals(ToolWindowDrop(Place.LEFT_BOTTOM, null, 0), empty.dropAt(60f, 40f))
    val top = BarSection(listOf(Place.LEFT_TOP to listOf(), Place.LEFT_BOTTOM to listOf(structure)))
    assertEquals(ToolWindowDrop(Place.LEFT_TOP, null, 0), top.dropAt(10f, 40f))
    assertEquals(ToolWindowDrop(Place.LEFT_BOTTOM, structure, 0), top.dropAt(60f, 40f))
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/536
   *
   * The foot is drawn from the bottom up: wherever a button is dropped there, the saved order draws
   * it in the gap the user saw.
   */
  @Test
  fun aDropAtTheFootSavesTheOrderTheUserSees() {
    val ids = listOf("Version Control", "Problems", "Services")
    val backend = ids.map { BackendToolWindow(it, it, null, "BOTTOM") }
    val saved =
      SavedLayout(
        visible = emptySet(),
        unifiedWeights = emptyMap(),
        sideWeights = emptyMap(),
        places = (ids + "Terminal").associateWith { Place.BOTTOM_LEFT },
        orders = (ids + "Terminal").withIndex().associate { (order, id) -> id to order },
      )
    val buttons = toolWindowButtons(backend, saved)
    fun drawn(layout: SavedLayout) =
      toolWindowButtons(backend, layout).byPlace.getValue(Place.BOTTOM_LEFT).asReversed()
    for (dragged in drawn(saved)) {
      val others = drawn(saved) - dragged
      val section = BarSection(listOf(Place.BOTTOM_LEFT to others), fromTheFoot = true)
      for (index in 0..others.size) {
        // Just before the middle of the button at [index], or past the last one.
        val drop = section.dropAt(index * 40f + 10f, 40f)
        assertEquals(index, drop.index)
        assertEquals(
          (others.take(index) + dragged + others.drop(index)).map { it.id },
          drawn(saved.moved(buttons, dragged, drop.place, drop.before)).map { it.id },
        )
      }
    }
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/536
   *
   * `ToolWindowDropArea`: a closed side is 350 wide, the bottom a quarter and at least 200 high; an
   * open one is the window's own rectangle; each has two halves. Outside them there is no target.
   */
  @Test
  fun thePanesAreDropAreasToo() {
    val panes = Rect(40f, 0f, 1240f, 1000f)
    val closed = PaneAreas(panes, emptyMap())
    assertEquals(Rect(40f, 0f, 390f, 500f), closed.target(Place.LEFT_TOP))
    assertEquals(Rect(890f, 500f, 1240f, 1000f), closed.target(Place.RIGHT_BOTTOM))
    assertEquals(Rect(640f, 750f, 1240f, 1000f), closed.target(Place.BOTTOM_RIGHT))
    assertEquals(Place.LEFT_BOTTOM, closed.placeAt(Offset(100f, 600f), Side.LEFT))
    // Left and bottom overlap in the corner: the window's own side wins.
    assertEquals(Place.LEFT_BOTTOM, closed.placeAt(Offset(100f, 900f), Side.RIGHT))
    assertEquals(Place.BOTTOM_LEFT, closed.placeAt(Offset(100f, 900f), Side.BOTTOM))
    assertEquals(null, closed.placeAt(Offset(640f, 300f), Side.LEFT))

    // Both halves open: the divider divides, not the middle. The sides end above the bottom.
    val open =
      PaneAreas(
        panes,
        mapOf(
          Place.LEFT_TOP to Rect(40f, 0f, 300f, 200f),
          Place.LEFT_BOTTOM to Rect(40f, 210f, 300f, 700f),
          Place.BOTTOM_LEFT to Rect(40f, 710f, 1240f, 1000f),
        ),
      )
    assertEquals(Place.LEFT_BOTTOM, open.placeAt(Offset(100f, 250f), Side.RIGHT))
    assertEquals(Rect(40f, 210f, 300f, 700f), open.target(Place.LEFT_BOTTOM))
    assertEquals(Rect(890f, 0f, 1240f, 355f), open.target(Place.RIGHT_TOP))
  }
}
