package io.github.safeuq.ideate.client.session

import kotlin.test.Test
import kotlin.test.assertEquals

/** The list behind the Notifications tool window. */
class NotificationsModelTest {
  private val layout = BalloonLayout()
  private val model = NotificationsModel(layout)
  private val ended = mutableListOf<String>()

  private fun balloon(title: String) =
    NotificationBalloon(
      title,
      NotificationBalloon.Type.INFORMATION,
      title,
      "",
      onExpire = { ended += title },
    )

  private fun add(title: String, isSuggestion: Boolean = false, isNew: Boolean = true) =
    balloon(title).also { model.add(it, 0, isSuggestion, isNew = isNew) }

  private fun titles() = model.entries.value.map { it.balloon.title }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/687
   *
   * An ended suggestion goes, an entry of the Timeline stays without the dot; both lose their
   * balloon, and what the backend ended isn't reported back to it.
   */
  @Test
  fun whatEndsLeavesTheSuggestionsOnly() {
    val event = balloon("event").also(model::notify)
    val suggestion = add("suggestion", isSuggestion = true)
    model.expire(event)
    model.expire(suggestion)
    assertEquals(listOf("event"), titles())
    assertEquals(listOf(true to false), model.entries.value.map { it.isExpired to it.isNew })
    assertEquals(emptyList(), layout.balloons.value)
    assertEquals(emptyList(), ended)
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/687
   *
   * "Clear all" leaves the suggestions; Mark All Notifications as Read ends all but keeps the
   * Timeline; Clear All Notifications empties the window. Each ends an entry only once.
   */
  @Test
  fun theThreeWaysToClear() {
    add("first")
    add("suggestion", isSuggestion = true)
    model.clearTimeline()
    assertEquals(listOf("suggestion"), titles())
    assertEquals(listOf("first"), ended)
    add("second")
    layout.add(balloon("on screen"))
    model.expireAll()
    assertEquals(listOf("second"), titles())
    assertEquals(emptyList(), layout.balloons.value)
    model.clearAll()
    assertEquals(emptyList(), titles())
    assertEquals(listOf("first", "second", "suggestion"), ended)
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/687
   *
   * A long session keeps 500: the oldest one that was read goes first, an unread one only when
   * there is no other.
   */
  @Test
  fun aLongSessionDropsTheOldestReadOnes() {
    add("oldest")
    add("read", isNew = false)
    repeat(498) { add("$it") }
    add("one more")
    assertEquals(500, titles().size)
    assertEquals(listOf("0", "oldest"), titles().takeLast(2))
    add("two more")
    assertEquals(500, titles().size)
    assertEquals("0", titles().last())
    assertEquals(emptyList(), ended)
  }
}
