package io.github.safeuq.ideate.client.session

import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** The lists of [DocumentMarks] against one plain list that is picked and sorted each time. */
class DocumentMarksTest {
  private fun mark(id: Long, start: Int, end: Int, layer: Int = 0) =
    ClientSession.RawHighlight(
      id,
      start,
      end,
      layer,
      emptyList(),
      emptyList(),
      null,
      false,
      "Test",
    )

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/928
   *
   * The highlights of a file were picked and sorted again at each letter. Kept in order instead,
   * they have to be the same after any edits and changes: also two that fall together because the
   * text between them goes, and one that comes for a place in the middle.
   */
  @Test
  fun theKeptListsAreInTheOrderOfASortedOne() {
    val random = Random(928)
    val names = listOf("document", "editor#1", "editor#2", "diff:kernel:left")
    val shown = setOf("document", "editor#1")
    val marks = DocumentMarks()
    // As before: by markup and id, in the order they arrived.
    val plain = LinkedHashMap<Pair<String, Long>, ClientSession.RawHighlight>()
    var length = 400
    var fellTogether = 0
    repeat(5_000) { step ->
      val name = names.random(random)
      val id = random.nextLong(60)
      when (random.nextInt(10)) {
        in 0..4 -> {
          val start = random.nextInt(length + 1)
          val end = random.nextInt(start, length + 1)
          val mark = mark(id, start, end, layer = random.nextInt(3))
          marks.markup(name)[id] = mark
          plain[name to id] = mark
        }
        5 -> assertEquals(plain.remove(name to id), marks.markup(name).remove(id))
        6 ->
          if (random.nextInt(50) == 0) {
            marks.markup(name).clear()
            plain.keys.removeAll { it.first == name }
          }
        else -> {
          val offset = random.nextInt(length + 1)
          val removed = random.nextInt(minOf(12, length - offset) + 1)
          val inserted = if (length > 600) 0 else random.nextInt(14)
          length += inserted - removed
          val edits = listOf(EditSession.TextEdit(offset, removed, inserted))
          val before = plain.values.map { it.start }.distinct().size
          marks.move { it.shifted(edits) }
          plain.entries.forEach { it.setValue(it.value.shifted(edits)) }
          if (plain.values.map { it.start }.distinct().size < before) fellTogether++
        }
      }
      fun sorted(isShown: (String) -> Boolean) =
        plain.entries
          .filter { (key, mark) -> isShown(key.first) && mark.end <= length }
          .map { it.value }
          .sortedWith(compareBy({ it.layer }, { it.start }))
      assertEquals(sorted { it in shown }, marks.inOrder(length) { it in shown }, "step $step")
      assertEquals(
        sorted { it == "diff:kernel:left" },
        marks.bySide(length)["kernel:left"].orEmpty(),
        "side at step $step",
      )
    }
    assertTrue(fellTogether > 100, "only $fellTogether times two marks fell together")
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/928
   *
   * A highlight that comes again keeps its place among those at the same spot, one that was removed
   * goes to their end; what reaches behind the text isn't shown.
   */
  @Test
  fun oneThatComesAgainKeepsItsPlace() {
    val marks = DocumentMarks()
    val document = marks.markup("document")
    for (id in 1L..3L) document[id] = mark(id, 5, 6)
    document[1] = mark(1, 5, 7)
    assertEquals(listOf(1L, 2L, 3L), marks.inOrder(10) { true }.map { it.id })
    document.remove(2)
    document[2] = mark(2, 5, 6)
    assertEquals(listOf(1L, 3L, 2L), marks.inOrder(10) { true }.map { it.id })
    assertEquals(listOf(3L, 2L), marks.inOrder(6) { true }.map { it.id })
  }
}
