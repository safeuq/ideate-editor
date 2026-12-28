package io.github.safeuq.ideate.client.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import io.github.safeuq.ideate.client.IdeateBundle
import io.github.safeuq.ideate.client.session.ProjectTree

/**
 * Several rows of a tree selected with a finger, which has no Shift and no ⌘ (D102): the menu of a
 * long press has "Select Multiple", after which each tap adds or removes a row, until Back.
 */
internal class TreePicking {
  /** The rows the finger selected since the mode is on; null: it is off. */
  private var picked by mutableStateOf<Set<Int>?>(null)
  /** Whether a finger opened the menu. */
  private var menuByTouch by mutableStateOf(false)

  val isOn
    get() = picked != null

  fun end() {
    picked = null
  }

  /** The finger selects [row], or its folder [row] takes the place of selected rows. */
  fun add(row: Int) {
    picked = picked?.plus(row)
  }

  fun menuOpened(byTouch: Boolean) {
    menuByTouch = byTouch
    if (!byTouch) end()
  }

  /**
   * The menu's [entries] with "Select Multiple", or while the mode is on, without: each ends it.
   */
  fun menu(entries: List<MenuEntry>, tree: ProjectTree, onStart: () -> Unit): List<MenuEntry> =
    when {
      isOn -> entries.map(::ending)
      !menuByTouch || entries.isEmpty() -> entries
      else ->
        entries +
          MenuSeparator +
          MenuItem(IdeateBundle.message("project.tree.select.multiple")) {
            picked = tree.selectedRows.toSet()
            onStart()
          }
    }

  private fun ending(entry: MenuEntry): MenuEntry =
    when (entry) {
      is MenuItem ->
        entry.copy(
          onClickAt =
            entry.onClickAt?.let { run ->
              { at ->
                end()
                run(at)
              }
            },
          onClick = {
            end()
            entry.onClick()
          },
        )
      is SubMenu ->
        entry.copy(
          entries = entry.entries.map(::ending),
          onClick =
            entry.onClick?.let { run ->
              {
                end()
                run()
              }
            },
        )
      MenuSeparator,
      is MenuHeading -> entry
    }

  /**
   * Back, and what else ends the mode: no selected row in [tree], or one the finger didn't pick.
   */
  @Composable
  fun Follow(tree: ProjectTree) {
    val rows = picked ?: return
    // Composed only now, so it comes before every other Back.
    LocalBackHandler.current(true, ::end)
    val selected = tree.selectedRows
    LaunchedEffect(selected) { if (selected.isEmpty() || !rows.containsAll(selected)) end() }
  }

  /** A phone's page beside the editor stays composed off screen. */
  fun endsOffScreen(): Modifier =
    if (isOn) Modifier.onGloballyPositioned { if (it.boundsInWindow().isEmpty) end() } else Modifier
}
