package io.github.safeuq.ideate.client.session

import kotlin.test.Test
import kotlin.test.assertEquals

/** The order of keys and letters, with a queue that runs only when the test says so. */
class InputOrderTest {
  private val queued = ArrayDeque<() -> Unit>()
  private val ran = mutableListOf<String>()
  private var isOnRd = false
  private var isEnded = false
  /** What the state has; [showEdits] brings it up to [made]. */
  private var published = 0
  private var made = 0
  private var goesTo: String? = null

  private val order =
    InputOrder(
      queue = { dropped, action -> if (isEnded) dropped() else queued += action },
      failed = { ran += "failed" },
      isOnRd = { isOnRd },
      showEdits = { published = made },
      changesOf = { published },
      fileOf = { file(published) },
      inputGoesTo = { goesTo = it },
    )

  private fun file(changes: Int, path: String = "/a") =
    EditorFile(path, "", emptyList(), emptyList(), changes = changes)

  private fun key(name: String, view: String, edits: Boolean = false) =
    WaitingKey(name, view, "/$view", edits) { ran += "$name without rows" }

  private fun letter(letter: String) = order.post {
    made++
    order.edited("/a", made)
    ran += goesTo?.let { "$letter in $it" } ?: letter
  }

  private fun runQueue() {
    isOnRd = true
    while (queued.isNotEmpty()) queued.removeFirst()()
    isOnRd = false
  }

  private fun draw(view: String) = order.drawn(view, published) { ran += it }

  /** Bug: https://github.com/safeuq/ideate-editor/issues/924 — only a key behind letters waits. */
  @Test
  fun nothingToWaitFor() {
    assertEquals(false, order.waits(key("Left", "a"), file(0)))
    letter("x")
    runQueue()
    assertEquals(true, order.waits(key("Left", "a"), file(0)))
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/924 — a key of a second view stands behind
   * the first one's. When the second view closes, nothing waits for a drawing that never comes.
   */
  @Test
  fun theSecondViewClosesFirst() {
    letter("x")
    order.waits(key("Left", "a"), file(0))
    order.waits(key("Right", "b"), file(0, "/b"))
    letter("y")
    runQueue()
    order.stopsDrawing("b")
    runQueue()
    assertEquals(listOf("x", "Left without rows", "Right without rows", "y in /b"), ran)
    assertEquals(null, goesTo)
    letter("z")
    runQueue()
    assertEquals("z", ran.last())
  }

  /** Bug: https://github.com/safeuq/ideate-editor/issues/924 — each edit needs new rows. */
  @Test
  fun aKeyBehindAnEditWaitsForItsOwnDrawing() {
    letter("x")
    order.waits(key("Cut", "a", edits = true), file(0))
    order.waits(key("Left", "a"), file(0))
    runQueue()
    draw("a")
    assertEquals(listOf("x", "Cut"), ran)
    runQueue()
    draw("a")
    assertEquals(listOf("x", "Cut", "Left"), ran)
  }

  /** Bug: https://github.com/safeuq/ideate-editor/issues/924 — an old drawing is not enough. */
  @Test
  fun anOldDrawingRunsNothing() {
    letter("x")
    order.waits(key("Left", "a"), file(0))
    runQueue()
    order.drawn("a", 0) { ran += it }
    order.drawn("b", 1) { ran += it }
    assertEquals(listOf("x"), ran)
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/924 — when the session has ended, a
   * shortcut that waits for an answer behind a key still gets one.
   */
  @Test
  fun afterTheEndNothingWaits() {
    letter("x")
    order.waits(key("Left", "a"), file(0))
    isEnded = true
    order.post(dropped = { ran += "dropped" }) {}
    order.stopsDrawing(null)
    assertEquals(listOf("dropped"), ran)
    order.waits(key("Left", "a"), file(0))
    order.post(dropped = { ran += "dropped again" }) {}
    assertEquals(listOf("dropped", "dropped again"), ran)
  }

  /** Bug: https://github.com/safeuq/ideate-editor/issues/924 — a failure holds nothing back. */
  @Test
  fun aFailureHoldsNothingBack() {
    letter("x")
    order.waits(key("Left", "a"), file(0))
    order.post { error("no") }
    letter("y")
    order.stopsDrawing("a")
    runQueue()
    assertEquals(listOf("x", "Left without rows", "failed", "y in /a"), ran)
  }
}
