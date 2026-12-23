package io.github.safeuq.ideate.client.ui.keymap

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

/**
 * The Keymap page's own list of keymaps, changed there and saved only by [apply]: IntelliJ's
 * `KeymapSchemeManager` with its `KeymapScheme`s. A new one starts from what [KeymapManager] has.
 */
class KeymapSchemes {
  /** What [KeymapManager] had when the page last read it. */
  private var saved: List<Keymap> by mutableStateOf(KeymapManager.allKeymaps())

  var keymaps: List<Keymap> by mutableStateOf(saved)
    private set

  private var selectedName: String by mutableStateOf(KeymapManager.activeKeymap.name)

  /** The keymap the page shows, active after [apply]. */
  val selected: Keymap
    get() = keymaps.first { it.name == selectedName }

  private val changed: List<Keymap>
    get() = keymaps.filterNot { keymap -> saved.any { it.sameContent(keymap) } }

  val isModified: Boolean
    get() = selectedName != KeymapManager.activeKeymap.name || changed.isNotEmpty()

  fun select(keymap: Keymap) {
    check(keymaps.any { it.name == keymap.name }) { "${keymap.name} is not in the list" }
    selectedName = keymap.name
  }

  /**
   * [change] on the selected keymap when the user made it, else on a new copy of it, "macOS copy",
   * which is selected then (`getMutableKeymap`).
   */
  fun edit(change: (Keymap) -> Keymap) {
    val edited = change(KeymapManager.mutableKeymap(selected, keymaps))
    keymaps = keymaps.filterNot { it.name == edited.name } + edited
    selectedName = edited.name
  }

  /** `canResetActionInKeymap`: the selected keymap has its own entry for [actionId]. */
  fun canReset(actionId: String): Boolean = selected.own?.containsKey(actionId) == true

  /** `KeymapSchemeManager.reset`: back to the saved keymaps, the active one selected. */
  fun reset() {
    saved = KeymapManager.allKeymaps()
    keymaps = saved
    selectedName = KeymapManager.activeKeymap.name
  }

  /** `KeymapSchemeManager.apply`: saves the changed keymaps and makes the selected one active. */
  fun apply() {
    if (!isModified) return
    KeymapManager.applyKeymaps(changed, selected)
    reset()
  }

  /**
   * The keymaps changed outside the page, e.g. by Assign Shortcut in Search Everywhere (Settings
   * doesn't block the main window). Actions changed on the page keep the page's shortcuts, all
   * others take the new ones, so [apply] never undoes the other change.
   */
  fun savedChanged() {
    if (!isModifiedAgainst(saved)) return reset()
    val now = KeymapManager.allKeymaps()
    val merged = now.map { keymap ->
      val mine = keymaps.firstOrNull { it.name == keymap.name }?.own ?: return@map keymap
      val before = saved.firstOrNull { it.name == keymap.name }?.own.orEmpty()
      val touched = (mine.keys + before.keys).filter { mine[it] != before[it] }
      val own = checkNotNull(keymap.own) + touched.mapNotNull { id -> mine[id]?.let { id to it } }
      Keymap(keymap.name, keymap.parentName, own - touched.filterNot(mine::containsKey).toSet())
    }
    keymaps = merged + changed.filter { mine -> now.none { it.name == mine.name } }
    saved = now
  }

  /** As [isModified], when the active keymap may already be another one. */
  private fun isModifiedAgainst(base: List<Keymap>): Boolean = keymaps.any { keymap ->
    base.none { it.sameContent(keymap) }
  }

  /** `KeymapImpl.equals`. */
  private fun Keymap.sameContent(other: Keymap): Boolean =
    name == other.name && parentName == other.parentName && own == other.own
}
