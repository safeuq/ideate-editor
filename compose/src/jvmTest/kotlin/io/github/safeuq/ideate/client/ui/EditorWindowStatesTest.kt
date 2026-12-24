package io.github.safeuq.ideate.client.ui

import androidx.compose.foundation.lazy.LazyListState
import io.github.safeuq.ideate.client.session.EditorsSplitters
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotSame
import kotlin.test.assertSame

class EditorWindowStatesTest {
  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/737
   *
   * A file that moves to another window takes its scroll place along; one in two windows starts at
   * the same place and scrolls on its own from there.
   */
  @Test
  fun aFileKeepsItsScrollPlace() {
    val states = EditorWindowStates()
    var splitters = EditorsSplitters().open("one").open("two")
    states.settle(splitters)
    val place = states.of(0).places.of("two")
    place.listState.requestScrollToItem(12, 5)
    val scrolled = LazyListState(12, 5)

    splitters = splitters.split(0, "two", stacked = false)
    states.settle(splitters)
    val copy = states.of(splitters.currentId).places.of("two")
    assertNotSame(place, copy)
    assertEquals(scrolled.firstVisibleItemIndex, copy.listState.firstVisibleItemIndex)
    assertEquals(5, copy.listState.firstVisibleItemScrollOffset)
    assertSame(place, states.of(0).places.of("two"))

    val one = states.of(0).places.of("one")
    splitters = splitters.splitAndMove(0, "one", stacked = true)
    states.settle(splitters)
    assertSame(one, states.of(splitters.currentId).places.of("one"))

    splitters = splitters.unsplitAll(splitters.currentId)
    states.settle(splitters)
    assertSame(one, states.of(splitters.currentId).places.of("one"))
  }
}
