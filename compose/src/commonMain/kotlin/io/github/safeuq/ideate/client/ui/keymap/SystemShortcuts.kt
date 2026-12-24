package io.github.safeuq.ideate.client.ui.keymap

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.jetbrains.rd.ide.model.KeyStrokeModel
import io.github.safeuq.ideate.client.connect.StoredText
import kotlinx.serialization.json.Json

/** A shortcut macOS uses itself, e.g. ⌃→ for "Move right a space". */
data class SystemShortcut(val id: String, val stroke: KeyStrokeModel, val name: String)

/**
 * IntelliJ's `SystemShortcuts`: the keys that never reach Ideate because macOS takes them, and the
 * notification when such a key does arrive (`SystemShortcutsNotice`).
 */
object SystemShortcuts {
  /** Set by the desktop app on a Mac, again when the Mac's settings change; else empty. */
  var all: List<SystemShortcut> by mutableStateOf(emptyList())

  /** `MuteConflictsSettings`: where "Don't Show Again"'s actions go. Set once at startup. */
  var storage: StoredText? = null
  private var muted = emptySet<String>()

  fun loadState(text: String?) {
    muted =
      text?.let { runCatching { Json.decodeFromString<Set<String>>(it) }.getOrNull() }.orEmpty()
  }

  fun mute(actionId: String) {
    muted += actionId
    storage?.write(Json.encodeToString(muted))
  }

  /** `myNotifyCount`: one notification for each run of Ideate. */
  private var hasNotified = false

  /** The action whose shortcut was pressed, until a screen has shown the notification. */
  var pressed: Pressed? by mutableStateOf(null)
    internal set

  /** [others]: how many more of macOS's shortcuts the keymap has actions on. */
  class Pressed(val actionId: String, val system: SystemShortcut, val others: Int)

  /** `onUserPressedShortcut`: the keymap has [actionIds] on [first], [second]. UI thread. */
  internal fun onUserPressedShortcut(
    actionIds: List<String>,
    first: KeyStrokeModel,
    second: KeyStrokeModel? = null,
    keymap: Keymap = KeymapManager.activeKeymap,
  ) {
    if (hasNotified || all.isEmpty()) return
    val system =
      all.firstOrNull { KeyStrokeText.same(first, it.stroke) }
        ?: all.firstOrNull { second != null && KeyStrokeText.same(second, it.stroke) }
        ?: return
    val actionId = actionIds.firstOrNull { it !in muted } ?: return
    hasNotified = true
    val unmuted = conflicts(keymap).count { conflict -> conflict.actionIds.any { it !in muted } }
    pressed = Pressed(actionId, system, (unmuted - 1).coerceAtLeast(0))
  }

  /** Tests only: as after a start. */
  internal fun reset() {
    all = emptyList()
    storage = null
    muted = emptySet()
    hasNotified = false
    pressed = null
  }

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
