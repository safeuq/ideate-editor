package io.github.safeuq.ideate.client.ui.component

import io.github.safeuq.ideate.client.ui.MenuItem
import io.github.safeuq.ideate.client.ui.MenuSeparator
import io.github.safeuq.ideate.client.ui.SubMenu
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

/** The keys of [Menu]: Up/Down (row 134), Enter (row 133) and the open submenus (row 135). */
class MenuKeysTest {
  private val rows =
    listOf(MenuItem("Cut"), MenuSeparator, MenuItem("Copy"), MenuItem("Paste", enabled = false))

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/314
   *
   * ide.cycle.scrolling: Down on the last selectable row goes to the first, Up on the first to the
   * last.
   */
  @Test
  fun upAndDownWrap() {
    assertEquals(0, nextSelectable(rows, 2, 1))
    assertEquals(2, nextSelectable(rows, 0, -1))
    assertEquals(2, nextSelectable(rows, 0, 1))
    assertEquals(0, nextSelectable(rows, null, 1))
    assertEquals(2, nextSelectable(rows, null, -1))
    assertNull(nextSelectable(listOf(MenuSeparator, MenuItem("Paste", enabled = false)), null, 1))
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/315
   *
   * Enter chooses the selected row wherever it moved, and nothing once it is disabled or gone.
   */
  @Test
  fun enterChoosesTheSelectedRowOnlyWhileSelectable() {
    val copy = rows.keyOf(2)
    // A row added above Copy: Enter still chooses Copy, not the row now at Copy's old index.
    assertEquals(3, rowToChoose(listOf(MenuItem("Undo")) + rows, copy))
    assertNull(
      rowToChoose(
        rows.map { if (it == MenuItem("Copy")) MenuItem("Copy", enabled = false) else it },
        copy,
      ),
    )
    assertNull(rowToChoose(rows - MenuItem("Copy"), copy))
    assertNull(rowToChoose(rows, rows.keyOf(3)))
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/313
   *
   * Bug: https://github.com/safeuq/ideate-editor/issues/315
   *
   * Two rows with one label are told apart, also after a row is added above both.
   */
  @Test
  fun sameLabelRowsHaveTheirOwnKeys() {
    val twice = listOf(MenuItem("Run", id = "a"), MenuItem("Debug"), MenuItem("Run", id = "b"))
    val second = twice.keyOf(2)
    assertEquals(RowKey("Run", 1), second)
    assertEquals(2, rowToChoose(twice, second))
    assertEquals(3, rowToChoose(listOf(MenuItem("Stop")) + twice, second))
    assertEquals(
      MenuItem("Run", id = "b"),
      twice[nextSelectable(twice, twice.indexOf(twice.keyOf(1)), 1)!!],
    )
    assertNull(rows.keyOf(1))
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/313
   *
   * The phone's in-place submenus are looked up again in the rebuilt entries, never kept stale.
   */
  @Test
  fun inPlacePathFollowsTheCurrentEntries() {
    val path = listOf(RowKey("Refactor", 0), RowKey("Extract", 0))
    val old =
      listOf(
        SubMenu(
          "Refactor",
          listOf(SubMenu("Extract", listOf(MenuItem("Method", enabled = false)))),
        ),
      )
    val new =
      listOf(
        MenuItem("Undo"),
        SubMenu("Refactor", listOf(SubMenu("Extract", listOf(MenuItem("Method"))))),
      )
    assertEquals(listOf(MenuItem("Method", enabled = false)), resolvePath(old, path).last().entries)
    assertEquals(listOf(MenuItem("Method")), resolvePath(new, path).last().entries)
    // Extract gone: the path stops at Refactor.
    assertEquals(
      listOf("Refactor"),
      resolvePath(listOf(SubMenu("Refactor", emptyList())), path).map(SubMenu::label),
    )
    assertEquals(emptyList(), resolvePath(null, path))
    // Two submenus named Refactor: the second one's path opens the second one.
    val twice =
      listOf(SubMenu("Refactor", listOf(MenuItem("A"))), SubMenu("Refactor", listOf(MenuItem("B"))))
    assertEquals(
      listOf(MenuItem("B")),
      resolvePath(twice, listOf(RowKey("Refactor", 1))).last().entries,
    )
  }
}
