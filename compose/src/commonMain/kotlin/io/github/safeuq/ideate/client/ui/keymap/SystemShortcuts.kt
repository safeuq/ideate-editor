package io.github.safeuq.ideate.client.ui.keymap

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.jetbrains.rd.ide.model.KeyStrokeModel

/** A shortcut macOS uses itself, e.g. ⌃→ for "Move right a space". */
data class SystemShortcut(val id: String, val stroke: KeyStrokeModel, val name: String)

/**
 * IntelliJ's `SystemShortcuts`: the keys that never reach Ideate because macOS takes them. The
 * client's notification when such a key does arrive, and its "Don't show again" list, aren't here.
 */
object SystemShortcuts {
  /** Set by the desktop app on a Mac, again when the Mac's settings change; else empty. */
  var all: List<SystemShortcut> by mutableStateOf(emptyList())

  /** `ConflictItem`: the actions whose shortcut starts with [system]'s keys. */
  class Conflict(val system: SystemShortcut, val actionIds: List<String>)

  /** `updateKeymapConflicts`: one for each of macOS's own actions. */
  fun conflicts(keymap: Keymap): List<Conflict> {
    if (all.isEmpty()) return emptyList()
    val shortcuts = KeymapShortcuts.allShortcuts(keymap)
    return all
      .mapNotNull { system ->
        val actionIds = shortcuts.filterValues { list -> list.any(system::isFirstOf) }.keys
        Conflict(system, actionIds.toList()).takeIf { actionIds.isNotEmpty() }
      }
      .associateBy { it.system.id }
      .values
      .toList()
  }

  /** What macOS does with [shortcut]'s first keys. */
  fun nameOf(shortcut: KeymapShortcut): String? = all.firstOrNull { it.isFirstOf(shortcut) }?.name

  /** `createKeymapConflictsActionFilter`. */
  fun isTaken(shortcut: KeymapShortcut): Boolean = nameOf(shortcut) != null

  /** `calculateConflicts`: [actionId]'s shortcuts with macOS's keys in them, and their names. */
  fun takenOf(keymap: Keymap, actionId: String): List<Pair<KeymapShortcut.Keyboard, String>> =
    KeymapShortcuts.allShortcuts(keymap)[actionId].orEmpty()
      .filterIsInstance<KeymapShortcut.Keyboard>()
      .mapNotNull { shortcut -> all.firstOrNull { it.isIn(shortcut) }?.let { shortcut to it.name } }

  /**
   * `getDescription`: "com.apple.Safari - Search With %WebSearchProvider@ - searchWith…" is "Search
   * With WebSearchProvider".
   */
  fun nameFrom(description: String?): String {
    val parts = (description ?: return "Unknown action").split(" - ", limit = 3)
    return if (parts.size < 3) description else parts[1].replace("%", "").replace("@", "")
  }
}

private fun SystemShortcut.isFirstOf(shortcut: KeymapShortcut) =
  shortcut is KeymapShortcut.Keyboard && KeyStrokeText.same(shortcut.model.firstKeyStroke, stroke)

/** `findKeyboardShortcut`: as the first or the second keys. */
internal fun SystemShortcut.isIn(shortcut: KeymapShortcut) =
  isFirstOf(shortcut) ||
    shortcut is KeymapShortcut.Keyboard &&
      KeyStrokeText.same(shortcut.model.secondKeyStroke, stroke)
