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
   * Enter chooses the selected label's row, wherever it moved, and nothing once it is disabled or
   * gone.
   */
  @Test
  fun enterChoosesTheSelectedLabelOnlyWhileSelectable() {
    // A row added above Copy: Enter still chooses Copy, not the row now at Copy's old index.
    assertEquals(3, rowToChoose(listOf(MenuItem("Undo")) + rows, "Copy"))
    assertNull(
      rowToChoose(
        rows.map { if (it == MenuItem("Copy")) MenuItem("Copy", enabled = false) else it },
        "Copy",
      ),
    )
    assertNull(rowToChoose(rows - MenuItem("Copy"), "Copy"))
    assertNull(rowToChoose(rows, "Paste"))
  }

  /** The phone's in-place submenus are looked up again in the rebuilt entries, never kept stale. */
  @Test
  fun inPlacePathFollowsTheCurrentEntries() {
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
    assertEquals(
      listOf(MenuItem("Method", enabled = false)),
      resolvePath(old, listOf("Refactor", "Extract")).last().entries,
    )
    assertEquals(
      listOf(MenuItem("Method")),
      resolvePath(new, listOf("Refactor", "Extract")).last().entries,
    )
    // Extract gone: the path stops at Refactor.
    assertEquals(
      listOf("Refactor"),
      resolvePath(listOf(SubMenu("Refactor", emptyList())), listOf("Refactor", "Extract"))
        .map(SubMenu::label),
    )
    assertEquals(emptyList(), resolvePath(null, listOf("Refactor")))
  }
}
