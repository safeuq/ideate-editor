package io.github.safeuq.ideate.client.session

import com.intellij.diff.util.MergeConflictType.Type
import com.intellij.diff.util.Side
import com.intellij.diff.util.ThreeSide
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * Merging three texts (docs/plans/merge-window.md).
 *
 * Bug: https://github.com/safeuq/ideate-editor/issues/690
 *
 * Expected results are worked out by hand from IntelliJ's `MergeConflictModel`.
 */
class MergeModelTest {
  private fun lines(vararg lines: String) = lines.joinToString("\n")

  private val MergeModel.text
    get() = state.value.text

  private fun MergeModel.edit(offset: Int, removedLength: Int, inserted: String) =
    edit(listOf(OwnEdit(offset, removedLength, inserted)))

  private fun MergeModel.ranges() = state.value.changes.map { it.start to it.end }

  /** b changed left, d changed right, f changed on both sides. */
  private fun threeChanges() =
    MergeModel(
      left = lines("a", "left b", "c", "d", "e", "left f", "g"),
      base = lines("a", "b", "c", "d", "e", "f", "g"),
      right = lines("a", "b", "c", "right d", "e", "right f", "g"),
    )

  @Test
  fun theResultStartsAsTheCommonTextAndEachChangeWaits() {
    val model = threeChanges()
    assertEquals(lines("a", "b", "c", "d", "e", "f", "g"), model.text)
    assertEquals(
      listOf(Type.MODIFIED, Type.MODIFIED, Type.CONFLICT),
      model.state.value.changes.map { it.type.type },
    )
    assertEquals(
      listOf(true to false, false to true, true to true),
      model.state.value.changes.map { it.hasActions(Side.LEFT) to it.hasActions(Side.RIGHT) },
    )
    assertEquals(3, model.state.value.changesLeft)
    assertEquals(1, model.state.value.conflictsLeft)
    assertFalse(model.canUndo)
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/727
   *
   * What needs no decision is in the result from the start; the conflict waits, and Accept Left
   * still takes the whole left text.
   */
  @Test
  fun aMergedStartLeavesOnlyTheConflicts() {
    val left = lines("left b", "c", "d", "left f")
    val model =
      MergeModel(left, lines("b", "c", "d", "f"), lines("b", "c", "right d", "right f"), true)
    assertEquals(1, model.state.value.changesLeft)
    assertFalse(model.canUndo)
    model.acceptAll(Side.LEFT)
    assertEquals(left, model.text)
    assertEquals(0, model.state.value.changesLeft)
  }

  @Test
  fun changesOfOneSideAreTakenWithOneClickEachAndConflictsStay() {
    val model = threeChanges()
    model.applyNonConflicting(ThreeSide.LEFT)
    assertEquals(lines("a", "left b", "c", "d", "e", "f", "g"), model.text)
    assertFalse(model.hasNonConflicting(ThreeSide.LEFT))
    model.applyNonConflicting(ThreeSide.BASE)
    assertEquals(lines("a", "left b", "c", "right d", "e", "f", "g"), model.text)
    assertFalse(model.hasNonConflicting(ThreeSide.BASE))
    assertEquals(1, model.state.value.changesLeft)
    model.undo()
    model.undo()
    assertEquals(lines("a", "b", "c", "d", "e", "f", "g"), model.text)
    assertEquals(3, model.state.value.changesLeft)
  }

  /** `resetChanges`: what is done waits again; what was typed between the changes stays. */
  @Test
  fun resetBringsBackTheChangesButNotWhatWasTyped() {
    val model = threeChanges()
    model.accept(2, Side.LEFT)
    model.accept(2, Side.RIGHT)
    model.applyNonConflicting(ThreeSide.BASE)
    model.edit(model.text.indexOf("c"), 1, "typed")
    assertEquals(
      lines("a", "left b", "typed", "right d", "e", "left f", "right f", "g"),
      model.text,
    )
    assertFalse(model.canResolveAny)
    model.reset()
    assertEquals(lines("a", "b", "typed", "d", "e", "f", "g"), model.text)
    assertEquals(listOf(1 to 2, 3 to 4, 5 to 6), model.ranges())
    assertEquals(3, model.state.value.changesLeft)
    assertTrue(model.canResolveAny)
    model.accept(2, Side.RIGHT)
    assertEquals(lines("a", "b", "typed", "d", "e", "right f", "g"), model.text)
  }

  @Test
  fun theSecondSideOfAConflictGoesBehindTheFirst() {
    val model = threeChanges()
    model.accept(2, Side.RIGHT)
    assertEquals(lines("a", "b", "c", "d", "e", "right f", "g"), model.text)
    val halfDone = model.state.value.changes[2]
    assertTrue(halfDone.oneSideTaken && halfDone.hasActions(Side.LEFT) && !halfDone.isResolved)
    assertFalse(halfDone.hasActions(Side.RIGHT))
    model.accept(2, Side.LEFT)
    assertEquals(lines("a", "b", "c", "d", "e", "right f", "left f", "g"), model.text)
    assertEquals(5 to 7, model.ranges()[2])
    assertEquals(0, model.state.value.conflictsLeft)

    model.undo()
    assertEquals(lines("a", "b", "c", "d", "e", "right f", "g"), model.text)
    assertTrue(model.state.value.changes[2].hasActions(Side.LEFT))
    model.redo()
    assertEquals(lines("a", "b", "c", "d", "e", "right f", "left f", "g"), model.text)
    assertFalse(model.canRedo)
  }

  @Test
  fun withOnlyOneSideOfAConflictTheOtherIsDone() {
    val model = threeChanges()
    model.accept(2, Side.LEFT, only = true)
    assertEquals(lines("a", "b", "c", "d", "e", "left f", "g"), model.text)
    assertTrue(model.state.value.changes[2].isResolved)
    model.accept(2, Side.RIGHT)
    assertEquals(lines("a", "b", "c", "d", "e", "left f", "g"), model.text)
  }

  @Test
  fun ignoreLeavesTheTextAndTakesTheArrowAway() {
    val model = threeChanges()
    val before = model.text
    model.ignore(0, Side.LEFT)
    assertTrue(model.state.value.changes[0].isResolved)
    model.ignore(2, Side.LEFT)
    assertFalse(model.state.value.changes[2].isResolved)
    assertFalse(model.state.value.changes[2].hasActions(Side.LEFT))
    assertEquals(before, model.text)
    // Nothing of the left side was taken, so the right one replaces.
    model.accept(2, Side.RIGHT)
    assertEquals(lines("a", "b", "c", "d", "e", "right f", "g"), model.text)
    assertTrue(model.state.value.changes[2].isResolved)
    model.undo()
    model.undo()
    model.ignore(2, Side.LEFT, both = true)
    assertTrue(model.state.value.changes[2].isResolved)
  }

  @Test
  fun insertedAndDeletedLinesMoveTheLaterChanges() {
    val model =
      MergeModel(
        left = lines("a", "new 1", "new 2", "b", "c", "d", "e"),
        base = lines("a", "b", "c", "d", "e"),
        right = lines("a", "b", "d", "right e"),
      )
    assertEquals(listOf(Type.INSERTED, Type.DELETED, Type.MODIFIED), model.types())
    model.accept(0, Side.LEFT)
    assertEquals(listOf(1 to 3, 4 to 5, 6 to 7), model.ranges())
    model.accept(1, Side.RIGHT)
    assertEquals(listOf(1 to 3, 4 to 4, 5 to 6), model.ranges())
    model.accept(2, Side.RIGHT)
    assertEquals(lines("a", "new 1", "new 2", "b", "d", "right e"), model.text)
  }

  private fun MergeModel.types() = state.value.changes.map { it.type.type }

  @Test
  fun aWholeTextDeletedOnOneSide() {
    val model = MergeModel(left = "", base = "a\nb", right = "a\nright b")
    model.acceptAll(Side.LEFT)
    assertEquals("", model.text)
    model.edit(0, 0, "typed")
    assertEquals("typed", model.text)
    model.acceptAll(Side.RIGHT)
    assertEquals("a\nright b", model.text)
  }

  @Test
  fun aTextWithoutALineBreakAtTheEnd() {
    val model = MergeModel(left = "a\nb\nleft\n", base = "a\nb", right = "a\nb\nright")
    assertEquals(listOf(Type.CONFLICT), model.types())
    model.accept(0, Side.LEFT)
    assertEquals("a\nb\nleft\n", model.text)
    model.undo()
    assertEquals("a\nb", model.text)
    model.accept(0, Side.RIGHT)
    assertEquals("a\nb\nright", model.text)
  }

  @Test
  fun theMagicWandTakesBothWhenTheyTouchDifferentWords() {
    val model =
      MergeModel(
        left = "int first = 10; int second = 2;",
        base = "int first = 1; int second = 2;",
        right = "int first = 1; int second = 20;",
      )
    assertEquals(listOf(Type.CONFLICT), model.types())
    assertTrue(model.canResolve(0))
    model.resolve(0)
    assertEquals("int first = 10; int second = 20;", model.text)
    assertEquals(0, model.state.value.changesLeft)
    model.undo()
    model.edit(0, 3, "long")
    assertFalse(model.canResolve(0), "the user changed these lines")
    model.resolveAll()
    assertEquals("long first = 1; int second = 2;", model.text)
  }

  @Test
  fun theMagicWandLeavesARealConflict() {
    val model = threeChanges()
    assertFalse(model.canResolve(2))
    model.resolveAll()
    assertEquals(lines("a", "left b", "c", "right d", "e", "f", "g"), model.text)
    assertEquals(1, model.state.value.conflictsLeft)
  }

  @Test
  fun typingInTheResultMovesTheChanges() {
    val model = threeChanges()
    // Above the changes: a new line behind "a".
    model.edit(1, 0, "\nabove")
    assertEquals(listOf(2 to 3, 4 to 5, 6 to 7), model.ranges())
    // Inside the first one: a second line.
    model.edit(model.text.indexOf("\nc"), 0, "\nmore")
    assertEquals(listOf(2 to 4, 5 to 6, 7 to 8), model.ranges())
    model.accept(0, Side.LEFT)
    model.accept(1, Side.RIGHT)
    assertEquals(lines("a", "above", "left b", "c", "right d", "e", "f", "g"), model.text)
    // From inside "right d" to inside "f": both changes lose lines, their order stays.
    val from = model.text.indexOf("d", model.text.indexOf("right"))
    model.edit(from, model.text.indexOf("f", from) - from, "")
    assertEquals(lines("a", "above", "left b", "c", "right f", "g"), model.text)
    assertEquals(listOf(2 to 3, 5 to 5, 5 to 5), model.ranges())
  }

  @Test
  fun wordsTypedAreOneStepAndAnythingElseEndsIt() {
    val model = threeChanges()
    val before = model.text
    "word".forEachIndexed { index, letter -> model.edit(1 + index, 0, "$letter") }
    model.accept(0, Side.LEFT)
    model.edit(5, 0, "s")
    assertEquals("awords", model.state.value.lines[0])
    model.undo()
    assertEquals("aword", model.state.value.lines[0])
    model.undo()
    assertEquals("b", model.state.value.lines[1])
    model.undo()
    assertEquals(before, model.text)
    assertFalse(model.canUndo)
    // A new step ends Redo.
    model.edit(0, 0, "x")
    assertFalse(model.canRedo)
  }

  @Test
  fun anEditOutsideTheTextIsRefused() {
    val model = threeChanges()
    assertFailsWith<IllegalArgumentException> { model.edit(model.text.length, 1, "") }
    assertFalse(model.canUndo)
  }

  @Test
  fun theSameTextsHaveNoChanges() {
    val model = MergeModel("a\nb", "a\nb", "a\nb")
    assertEquals(0, model.state.value.changesLeft)
    model.resolveAll()
    assertFalse(model.canUndo)
  }

  /** Over many small texts: a whole side is that side's text, and Undo leads back to the start. */
  @Test
  fun anyThreeTexts() {
    val random = Random(690)
    fun text(from: List<String>) =
      from
        .flatMap {
          when (random.nextInt(6)) {
            0 -> emptyList()
            1 -> listOf(it, "n${random.nextInt(3)}")
            2 -> listOf("m${random.nextInt(3)}")
            else -> listOf(it)
          }
        }
        .joinToString("\n")
    repeat(2_000) { round ->
      val baseLines = List(random.nextInt(9)) { "l${random.nextInt(5)}" }
      val (left, right) = List(2) { text(baseLines) }
      val base = baseLines.joinToString("\n")
      val model = MergeModel(left, base, right)
      val texts = "round $round: ${listOf(left, base, right)}"
      fun check() {
        val state = model.state.value
        var line = 0
        for (change in state.changes) {
          assertTrue(change.start in line..change.end, "$texts, ${model.ranges()}")
          line = change.end
        }
        assertTrue(line <= state.lines.size, "$texts, ${model.ranges()}")
      }
      model.acceptAll(Side.LEFT)
      assertEquals(left, model.text, texts)
      model.acceptAll(Side.RIGHT)
      assertEquals(right, model.text, texts)
      repeat(8) {
        val changes = model.state.value.changes.size
        val side = if (random.nextBoolean()) Side.LEFT else Side.RIGHT
        when (random.nextInt(5)) {
          0 -> if (changes > 0) model.accept(random.nextInt(changes), side)
          1 -> if (changes > 0) model.ignore(random.nextInt(changes), side)
          2 -> model.undo()
          3 -> model.resolveAll()
          else -> {
            val from = random.nextInt(model.text.length + 1)
            val removed = random.nextInt(model.text.length - from + 1)
            model.edit(from, removed, listOf("", "x", "\n", "x\ny").random(random))
          }
        }
        check()
      }
      while (model.canUndo) model.undo()
      assertEquals(base, model.text, texts)
      assertEquals(0, model.state.value.changes.count { it.isResolved }, texts)
      while (model.canRedo) model.redo()
      check()
    }
  }
}
