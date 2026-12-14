package io.github.safeuq.ideate.client.ui.component

import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * Tests for [pointerSelects], the cascade-menu decision of whether a pointer move should switch the
 * selected row. IntelliJ's behaviour is in `ListPopupImpl.MyMouseMotionListener.mouseMoved` (row
 * 748): when the pointer is moving towards the open submenu the selection stays on the last row, so
 * the pointer can cross intervening rows without jumping.
 */
class MenuPointerTest {

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/423
   *
   * A new row and not moving towards the child: selects it.
   */
  @Test
  fun selectsNewRowWhenNotMovingToChild() {
    assertEquals(true, pointerSelects(RowKey("B", 0), RowKey("A", 0), false))
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/423
   *
   * A new row while moving towards the child: keeps the last selection.
   */
  @Test
  fun skipsNewRowWhenMovingToChild() {
    assertEquals(false, pointerSelects(RowKey("B", 0), RowKey("A", 0), true))
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/423
   *
   * The same row as lastPointerKey: no-op.
   */
  @Test
  fun skipsSameRowAsLastPointerKey() {
    assertEquals(false, pointerSelects(RowKey("B", 0), RowKey("B", 0), false))
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/423
   *
   * No row (null key): never selects.
   */
  @Test
  fun nullKeyNeverSelects() {
    assertEquals(false, pointerSelects(null, RowKey("A", 0), false))
  }
}
