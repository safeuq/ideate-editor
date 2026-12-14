package io.github.safeuq.ideate.client.ui

import androidx.compose.ui.geometry.Offset
import com.jetbrains.rd.ide.model.DiffMarkerType
import io.github.safeuq.ideate.client.session.DiffChange
import kotlin.test.Test
import kotlin.test.assertEquals

/** The divider and synced scrolling geometry (diff-viewer.md, 05:38 addendum). */
class DiffGeometryTest {
  private val modified = DiffChange(4, 5, 4, 5)
  private val inserted = DiffChange(7, 7, 7, 9)

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/166
   *
   * Bug: https://github.com/safeuq/ideate-editor/issues/203
   *
   * Transfer line follows the addendum examples.
   */
  @Test
  fun transferLineFollowsTheAddendumExamples() {
    val changes = listOf(modified, inserted)
    assertEquals(3, DiffGeometry.transferLine(3, changes))
    assertEquals(4, DiffGeometry.transferLine(4, changes))
    assertEquals(5, DiffGeometry.transferLine(5, changes))
    assertEquals(6, DiffGeometry.transferLine(6, changes))
    assertEquals(7, DiffGeometry.transferLine(7, changes))
    assertEquals(10, DiffGeometry.transferLine(8, changes))
    // From the right side: lines 7 and 8 are the inserted ones, both map into the empty left range.
    val fromRight = changes.map(DiffGeometry::swapped)
    assertEquals(7, DiffGeometry.transferLine(8, fromRight))
    assertEquals(7, DiffGeometry.transferLine(9, fromRight))
    assertEquals(8, DiffGeometry.transferLine(10, fromRight))
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/166
   *
   * Bug: https://github.com/safeuq/ideate-editor/issues/203
   *
   * Type from the empty side.
   */
  @Test
  fun typeFromTheEmptySide() {
    assertEquals(DiffMarkerType.MODIFIED, DiffGeometry.type(modified))
    assertEquals(DiffMarkerType.INSERTED, DiffGeometry.type(inserted))
    assertEquals(DiffMarkerType.DELETED, DiffGeometry.type(DiffChange(2, 4, 2, 2)))
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/166
   *
   * Bug: https://github.com/safeuq/ideate-editor/issues/203
   *
   * Lines off screen are counted on from the first visible.
   */
  @Test
  fun linesOffScreenAreCountedOnFromTheFirstVisible() {
    assertEquals(-5f, DiffGeometry.lineY(10, 11, 15f, 20f))
    assertEquals(55f, DiffGeometry.lineY(13, 11, 15f, 20f))
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/166
   *
   * Bug: https://github.com/safeuq/ideate-editor/issues/203
   *
   * A wedge starts at one point on the left.
   */
  @Test
  fun aWedgeStartsAtOnePointOnTheLeft() {
    val points = DiffGeometry.curveTrapezium(24f, 140f, 140f, 140f, 180f)
    assertEquals(
      listOf(
        Offset(0f, 140f),
        Offset(24f * 0.3f, 140f),
        Offset(24f * 0.7f, 140f),
        Offset(24f, 140f),
        Offset(24f, 180f),
        Offset(24f * 0.7f, 180f),
        Offset(24f * 0.3f, 140f),
        Offset(0f, 140f),
      ),
      points,
    )
    assertEquals(Offset(24f, 160f), DiffGeometry.middleCurve(24f, 140f, 140f, 140f, 180f).last())
  }
}
