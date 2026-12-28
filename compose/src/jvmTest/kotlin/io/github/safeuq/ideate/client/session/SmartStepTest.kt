package io.github.safeuq.ideate.client.session

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlinx.serialization.json.JsonPrimitive

class SmartStepTest {
  private fun target(name: String, start: Int?, end: Int = 0) =
    SmartStepTarget(JsonPrimitive(name), name, null, start, end.takeIf { start != null })

  /** Lines of ten characters. */
  private fun placeOf(offset: Int) = offset / 10 to (offset % 10).toFloat()

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/1103
   *
   * ← and → go round; ↑ and ↓ go to the closest call of the next line that has one, and without one
   * they do as ← and →.
   */
  @Test
  fun theArrowsGoFromCallToCall() {
    val step =
      SmartStep.of(
        listOf(target("a", 1, 3), target("b", 6, 8), target("c", 21, 23), target("d", 27, 29)),
      )
    fun chosen(step: SmartStep) = step.targets[step.chosen].text
    assertEquals("b", chosen(step.next(forward = true)))
    assertEquals("d", chosen(step.next(forward = false)))
    val second = step.next(forward = true)
    assertEquals("d", chosen(second.nextLine(down = true, ::placeOf)))
    assertEquals("a", chosen(second.nextLine(down = false, ::placeOf)))
    assertEquals(
      "b",
      chosen(second.nextLine(down = true, ::placeOf).nextLine(down = false, ::placeOf)),
    )
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/1103
   *
   * A click takes the shortest call under it, e.g. `size` inside `println(size())`; outside of all
   * it takes none.
   */
  @Test
  fun aClickTakesTheCallUnderIt() {
    val step = SmartStep.of(listOf(target("outer", 0, 20), target("inner", 5, 9)))
    assertEquals(1, step.at(5))
    assertEquals(0, step.at(9))
    assertNull(step.at(20))
    // One without a place: all go into the popup, in the backend's order.
    val popup = SmartStep.of(listOf(target("b", 5, 9), target("a", null)))
    assertFalse(popup.isInText)
    assertNull(popup.at(6))
    assertEquals(listOf("b", "a"), popup.targets.map { it.text })
  }
}
