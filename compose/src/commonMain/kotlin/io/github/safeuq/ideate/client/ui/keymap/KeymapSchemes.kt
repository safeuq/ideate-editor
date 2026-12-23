package io.github.safeuq.ideate.client.ui.keymap

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import io.github.safeuq.ideate.client.IdeateBundle

/**
 * The Keymap page's own list of keymaps, changed there and saved only by [apply]: IntelliJ's
 * `KeymapSchemeManager` with its `KeymapScheme`s. A new one starts from what [KeymapManager] has.
 */
class KeymapSchemes {
  /** What [KeymapManager] had when the page last read it. */
  private var saved: List<Keymap> by mutableStateOf(KeymapManager.allKeymaps())

  var keymaps: List<Keymap> by mutableStateOf(saved)
    private set

  /** The saved name of each keymap renamed on the page, by its new name. */
  private var savedNames: Map<String, String> by mutableStateOf(emptyMap())

  private var selectedName: String by mutableStateOf(KeymapManager.activeKeymap.name)

  /** The keymap the page shows, active after [apply]. */
  val selected: Keymap
    get() = keymaps.first { it.name == selectedName }

  private val changed: List<Keymap>
    get() = keymaps.filterNot { keymap -> saved.any { it.sameContent(keymap) } }

  /** The saved keymaps that are deleted or have another name on the page. */
  private val removed: List<String>
    get() = saved.map { it.name }.filter { name -> keymaps.none { it.name == name } }

  val isModified: Boolean
    get() =
      selectedName != KeymapManager.activeKeymap.name ||
        changed.isNotEmpty() ||
        removed.isNotEmpty()

  fun select(keymap: Keymap) {
    check(keymaps.any { it.name == keymap.name }) { "${keymap.name} is not in the list" }
    selectedName = keymap.name
  }

  /**
   * [change] on the selected keymap when the user made it, else on a new copy of it, "macOS copy",
   * which is selected then (`getMutableKeymap`).
   */
  fun edit(change: (Keymap) -> Keymap) {
    put(change(KeymapManager.mutableKeymap(selected, ::isNameTaken)))
  }

  private fun put(keymap: Keymap) {
    keymaps = keymaps.filterNot { it.name == keymap.name } + keymap
    selectedName = keymap.name
  }

  /** `containsScheme`: a renamed keymap keeps its old name taken until [apply]. */
  fun isNameTaken(name: String): Boolean =
    name in savedNames.values || KeymapManager.isNameTaken(name, keymaps)

  /**
   * `SchemeNameGenerator.getUniqueName`, the name Duplicate starts with: "macOS" → "macOS copy" →
   * "macOS copy1".
   */
  fun nameForCopy(): String = uniqueName(selected.presentableName())

  private fun uniqueName(name: String): String {
    if (!isNameTaken(name)) return name
    val base = name.trimEnd(Char::isDigit).takeIf { it.endsWith("copy") } ?: "$name copy"
    return generateSequence(0) { it + 1 }
      .map { number -> if (number == 0) base else base + number }
      .first { !isNameTaken(it) }
  }

  /**
   * `duplicateScheme`: a copy of the selected keymap, selected then. A bundled one becomes the
   * copy's parent; a copy of the user's own has the same parent and the same changes.
   */
  fun duplicate(name: String) {
    checkNewName(name)
    val source = selected
    put(
      if (source.canModify) source.named(name) else Keymap(name, source.name, emptyMap()),
    )
  }

  /** `renameScheme`, for one of the user's own. */
  fun rename(name: String) {
    checkNewName(name)
    val old = selected
    check(old.canModify) { "${old.name} came with Ideate and can't be renamed" }
    val savedName = savedNames[old.name] ?: old.name.takeIf { saved.any { it.name == old.name } }
    savedNames = savedNames - old.name
    if (savedName != null) savedNames = savedNames + (name to savedName)
    keymaps = keymaps.filterNot { it.name == old.name }
    put(old.named(name))
  }

  /** The name being typed in place of the combo box, for Duplicate or Rename. */
  var nameEdit: NameEdit? by mutableStateOf(null)
    private set

  fun startDuplicate() {
    nameEdit = NameEdit(nameForCopy(), ::duplicate)
  }

  fun startRename() {
    val name = selected.name
    nameEdit = NameEdit(name) { if (it != name) rename(it) }
  }

  fun cancelNameEdit() {
    nameEdit = null
  }

  /** `stopEdit`: false, and the typing goes on, while the name can't be used. */
  fun finishNameEdit(): Boolean {
    val edit = nameEdit ?: return true
    if (edit.error != null) return false
    edit.onName(edit.text)
    nameEdit = null
    return true
  }

  /** `EditableSchemesCombo.NameEditData`. */
  inner class NameEdit(private val initial: String, internal val onName: (String) -> Unit) {
    var text by mutableStateOf(initial)

    /** `validateSchemeName`; null when [text] can be used. */
    val error: String?
      get() =
        when {
          text == initial -> null
          text.isBlank() -> IdeateBundle.message("error.empty.name")
          isNameTaken(text) -> IdeateBundle.message("error.name.already.exists")
          else -> null
        }
  }

  private fun checkNewName(name: String) {
    require(name.isNotBlank()) { "A keymap needs a name" }
    require(!isNameTaken(name)) { "Another keymap is named $name" }
  }

  /** `differsFromDefault`: Restore Defaults has something to do. */
  val canRestoreDefaults: Boolean
    get() = !selected.own.isNullOrEmpty()

  /** `resetScheme`: the selected keymap has its parent's shortcuts again. */
  fun restoreDefaults() {
    check(canRestoreDefaults) { "$selectedName has no changes" }
    edit { Keymap(it.name, it.parentName, emptyMap()) }
  }

  /** `removeScheme`: the parent is selected then. */
  fun delete() {
    val deleted = selected
    check(deleted.canModify) { "${deleted.name} came with Ideate and can't be deleted" }
    keymaps = keymaps.filterNot { it.name == deleted.name }
    savedNames = savedNames - deleted.name
    selectedName = checkNotNull(deleted.parentName) { "${deleted.name} has no parent" }
  }

  /** `canResetActionInKeymap`: the selected keymap has its own entry for [actionId]. */
  fun canReset(actionId: String): Boolean = selected.own?.containsKey(actionId) == true

  /** `KeymapSchemeManager.reset`: back to the saved keymaps, the active one selected. */
  fun reset() {
    nameEdit = null
    readSaved()
  }

  private fun readSaved() {
    saved = KeymapManager.allKeymaps()
    keymaps = saved
    savedNames = emptyMap()
    selectedName = KeymapManager.activeKeymap.name
  }

  /**
   * `KeymapSchemeManager.apply`: saves the changed keymaps and makes the selected one active. A
   * name still being typed counts, as in Swing, where the click on OK takes the focus from its
   * field.
   */
  fun apply() {
    finishNameEdit()
    if (!isModified) return
    KeymapManager.applyKeymaps(changed, selected, removed)
    readSaved()
  }

  /**
   * The keymaps changed outside the page, e.g. by Assign Shortcut in Search Everywhere (Settings
   * doesn't block the main window). Actions changed on the page keep the page's shortcuts, all
   * others take the new ones, so [apply] never undoes the other change.
   */
  fun savedChanged() {
    if (!isModifiedAgainst(saved) && removed.isEmpty()) return readSaved()
    val now = KeymapManager.allKeymaps()
    fun savedNameOf(keymap: Keymap) = savedNames[keymap.name] ?: keymap.name
    val deleted = removed - savedNames.values.toSet()
    val merged =
      now
        .filterNot { it.name in deleted }
        .map { keymap ->
          val page = keymaps.firstOrNull { savedNameOf(it) == keymap.name } ?: return@map keymap
          val mine = page.own ?: return@map keymap
          val before = saved.firstOrNull { it.name == keymap.name }?.own.orEmpty()
          val touched = (mine.keys + before.keys).filter { mine[it] != before[it] }
          val own =
            checkNotNull(keymap.own) + touched.mapNotNull { id -> mine[id]?.let { id to it } }
          Keymap(page.name, keymap.parentName, own - touched.filterNot(mine::containsKey).toSet())
        }
    keymaps = merged + changed.filter { mine -> now.none { it.name == savedNameOf(mine) } }
    saved = now
  }

  /** As [isModified], when the active keymap may already be another one. */
  private fun isModifiedAgainst(base: List<Keymap>): Boolean = keymaps.any { keymap ->
    base.none { it.sameContent(keymap) }
  }

  /** `KeymapImpl.equals`. */
  private fun Keymap.sameContent(other: Keymap): Boolean =
    name == other.name && parentName == other.parentName && own == other.own

  private fun Keymap.named(name: String) =
    Keymap(name, parentName, checkNotNull(own) { "${this.name} came with Ideate" })
}
