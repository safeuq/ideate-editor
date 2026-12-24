package io.github.safeuq.ideate.client.session

import com.intellij.diff.util.Side
import com.intellij.diff.util.ThreeSide
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

/**
 * How a merge's changes look, compared with the picture of IntelliJ's merge window in
 * docs/plans/merge-window.md, "Layout".
 *
 * Bug: https://github.com/safeuq/ideate-editor/issues/690
 */
class MergeMarksTest {
  private val left = "a\nint x = 4444;\nb\nnew\nc"
  private val base = "a\nint x = 77;\nb\nc"
  private val right = "a\nint x = 5555;\nb\nc"
  private val model = MergeModel(left, base, right)

  private fun icons(side: ThreeSide, text: String) =
    MergeMarks.icons(model.state.value, side, DocumentLines.of(text).starts, model::canResolve)
      .map { Triple(it.offset, it.iconPaths.single().substringAfterLast('/'), it.id) }

  private fun words() = MergeMarks.words(model.state.value, left.split('\n'), right.split('\n'))

  @Test
  fun eachSideHasTheIconsOfItsOwnChanges() {
    assertEquals(
      listOf(
        Triple(2, "arrowRight@14x14.svg", 0L),
        Triple(2, "remove@14x14.svg", 1L),
        Triple(18, "arrowRight@14x14.svg", 3L),
        Triple(18, "remove@14x14.svg", 4L),
      ),
      icons(ThreeSide.LEFT, left),
    )
    assertEquals(
      listOf(Triple(2, "arrow@14x14.svg", 0L), Triple(2, "remove@14x14.svg", 1L)),
      icons(ThreeSide.RIGHT, right),
    )
    assertEquals(MergeOperation.IGNORE to 1, MergeMarks.operation(4))
  }

  @Test
  fun afterOneSideOfAConflictTheOtherArrowAppends() {
    model.accept(0, Side.LEFT)
    assertEquals("arrowLeftDown@14x14.svg", icons(ThreeSide.RIGHT, right).first().second)
    assertEquals(listOf(3L, 4L), icons(ThreeSide.LEFT, left).map { it.third })
  }

  @Test
  fun theWordsThatDifferAreFoundInEachText() {
    // Only the number differs, as IntelliJ marks it.
    assertEquals(
      listOf(listOf(8..11), listOf(8..9, 8..9), listOf(8..11)),
      words()[0],
    )
    // A line only the left text has: nothing to compare it with.
    assertEquals(List(3) { emptyList() }, words()[1])
  }

  @Test
  fun aChangeThatIsDoneHasOnlyItsBorder() {
    val scheme =
      EditorScheme(
        "Test",
        listOf(
          mapOf(
            "TEXT" to TextStyle(foreground = 0xFF000000, background = 0xFFFFFFFF),
            "DIFF_CONFLICT" to TextStyle(background = 0xFFFFD5CC),
          ),
        ),
        listOf(emptyMap()),
        emptyMap(),
      )
    fun marks(side: ThreeSide, text: String) =
      MergeMarks.highlights(
        model.state.value,
        side,
        DocumentLines.of(text).starts,
        text.length,
        words(),
        scheme,
      )
    val conflict = marks(ThreeSide.LEFT, left).first()
    assertEquals(2 to 15, conflict.start to conflict.end)
    assertEquals(0xFFFFD5CC, conflict.gutterBackground)
    // Measured in IntelliJ: ffeeeb behind the line, ffd5cc behind the number.
    assertEquals(0xFFFFEEEB, conflict.style.background)
    val number = marks(ThreeSide.LEFT, left).first { !it.wholeLines }
    assertEquals("4444", left.substring(number.start, number.end))
    model.ignore(0, Side.LEFT)
    val done = marks(ThreeSide.LEFT, left).first()
    assertEquals(MergeMarks.TRANSPARENT, done.style.background)
    // Not null: the gutter leaves out a block without a background, and its border with it.
    assertEquals(MergeMarks.TRANSPARENT, done.gutterBackground)
    assertEquals(0xFFFFD5CC, done.gutterBorder)
    // The other side and the result still wait.
    assertNull(marks(ThreeSide.RIGHT, right).first().gutterBorder)
    assertNull(marks(ThreeSide.BASE, base).first().gutterBorder)
  }
}
