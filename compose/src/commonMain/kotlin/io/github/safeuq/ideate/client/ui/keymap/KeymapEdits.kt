package io.github.safeuq.ideate.client.ui.keymap

/** `KeymapImpl.doAddShortcut`: [shortcut] after the ones [actionId] has, its parent's included. */
fun Keymap.withShortcut(actionId: String, shortcut: KeymapShortcut): Keymap {
  val inherited = inheritedShortcuts(actionId)
  val current = ownShortcuts()[actionId] ?: inherited
  return withOwn(actionId, if (shortcut in current) current else current + shortcut, inherited)
}

/** `KeymapImpl.doRemoveShortcut`: an action left with none keeps an empty entry of its own. */
fun Keymap.withoutShortcut(actionId: String, shortcut: KeymapShortcut): Keymap {
  val inherited = inheritedShortcuts(actionId)
  val current = ownShortcuts()[actionId] ?: inherited
  return if (shortcut !in current) this else withOwn(actionId, current - shortcut, inherited)
}

/** `KeymapImpl.removeAllActionShortcuts`. */
fun Keymap.withoutShortcuts(actionId: String): Keymap =
  withOwn(actionId, emptyList(), inheritedShortcuts(actionId))

/** `KeymapImpl.clearOwnActionsId`, for Reset Shortcuts: the parent's shortcuts again. */
fun Keymap.withParentShortcuts(actionId: String): Keymap =
  Keymap(name, parentName, ownShortcuts() - actionId)

/** `ActionsTree.isShortcutCustomized`: a keymap of the user's, with other shortcuts here. */
internal fun Keymap.isCustomized(actionId: String): Boolean =
  own?.get(actionId)?.let { it != inheritedShortcuts(actionId) } == true

private fun Keymap.ownShortcuts(): Map<String, List<KeymapShortcut>> =
  checkNotNull(own) { "$name came with Ideate and can't be changed" }

/** `getParentShortcuts`, or the shortcuts of the action [actionId] borrows its own from. */
private fun Keymap.inheritedShortcuts(actionId: String): List<KeymapShortcut> {
  KeymapShortcuts.boundTo(actionId)?.let { bound ->
    ownShortcuts()[bound]?.let {
      return it
    }
  }
  val parent = KeymapManager.parentOf(this) ?: return emptyList()
  return KeymapShortcuts.allShortcuts(parent)[actionId].orEmpty()
}

/** `areShortcutsEqualToParent`: a list equal to the parent's, in any order, needs no entry. */
private fun Keymap.withOwn(
  actionId: String,
  shortcuts: List<KeymapShortcut>,
  inherited: List<KeymapShortcut>,
): Keymap {
  val sameAsParent = shortcuts.size == inherited.size && inherited.containsAll(shortcuts)
  return Keymap(
    name,
    parentName,
    if (sameAsParent) ownShortcuts() - actionId else ownShortcuts() + (actionId to shortcuts),
  )
}

/**
 * `KeymapImpl.getConflicts`, and `KeyboardShortcutDialog.getKeymapConflicts` for a double press:
 * the other actions that [shortcut] would run too, each with its shortcuts that say so. Two
 * shortcuts with the same first stroke don't conflict when both have a second one and those differ.
 */
fun Keymap.conflicts(
  actionId: String,
  shortcut: KeymapShortcut,
): Map<String, List<KeymapShortcut>> = buildMap {
  for ((id, shortcuts) in KeymapShortcuts.allShortcuts(this@conflicts)) {
    if (!isConflictAction(actionId, id)) continue
    val same = shortcuts.filter { it.conflictsWith(shortcut) }
    if (same.isNotEmpty()) put(id, same)
  }
}

private fun KeymapShortcut.conflictsWith(other: KeymapShortcut): Boolean {
  if (this !is KeymapShortcut.Keyboard || other !is KeymapShortcut.Keyboard) return this == other
  if (model.firstKeyStroke != other.model.firstKeyStroke) return false
  val second = model.secondKeyStroke
  val otherSecond = other.model.secondKeyStroke
  return second == null || otherSecond == null || second == otherSecond
}

/**
 * `KeymapPanel.isShortcutConflictAction`: not the action's own twin or one that borrows from it.
 */
private fun isConflictAction(actionId: String, otherId: String): Boolean =
  otherId != actionId &&
    !(actionId.startsWith("Editor") && otherId == "$" + actionId.removePrefix("Editor")) &&
    KeymapShortcuts.boundTo(otherId) != actionId

/**
 * The end of `KeymapPanel.addKeyboardShortcut`: [shortcut] goes to [actionId] in [keymap] or in a
 * copy of it, and with [removeConflicts] away from every other action that has it.
 */
fun assignShortcut(
  keymap: Keymap,
  actionId: String,
  shortcut: KeymapShortcut,
  removeConflicts: Boolean,
) {
  KeymapManager.applyChange(
    KeymapManager.mutableKeymap(keymap).withAssigned(actionId, shortcut, removeConflicts),
  )
}

/** [withShortcut]; with [removeConflicts], [shortcut]'s other actions lose it first. */
fun Keymap.withAssigned(
  actionId: String,
  shortcut: KeymapShortcut,
  removeConflicts: Boolean,
): Keymap {
  var changed = this
  if (removeConflicts) {
    for ((id, shortcuts) in conflicts(actionId, shortcut)) {
      for (other in shortcuts) changed = changed.withoutShortcut(id, other)
    }
  }
  return changed.withShortcut(actionId, shortcut)
}

/**
 * `ActionShortcutRestrictionsImpl.getForActionId`, `allowKeyboardShortcut`: the editor's mouse
 * actions take only mouse shortcuts, and Expand Live Template by Tab can't be changed.
 */
fun allowsKeyboardShortcut(actionId: String): Boolean =
  actionId !in EDITOR_MOUSE_ACTIONS && actionId != "ExpandLiveTemplateByTab"

/**
 * What the client's editor does itself with the mouse; of these Ideate's has Add or Remove Caret
 * (the others: issue 610).
 */
internal val EDITOR_MOUSE_ACTIONS =
  setOf(
    "EditorAddOrRemoveCaret",
    "EditorCreateRectangularSelection",
    "EditorAddRectangularSelectionOnMouseDrag",
    "EditorCreateRectangularSelectionOnMouseDrag",
  )

/** `allowMouseShortcut`: not for the text fields' own actions. */
fun allowsMouseShortcut(actionId: String): Boolean =
  actionId != "ExpandLiveTemplateByTab" && !actionId.startsWith("Swing-")

/** `allowMouseDoubleClick`: the editor's mouse actions take single clicks only. */
fun allowsMouseDoubleClick(actionId: String): Boolean = actionId !in EDITOR_MOUSE_ACTIONS

/** `allowAbbreviation`: not for the text fields' own actions either. */
fun allowsAbbreviation(actionId: String): Boolean =
  allowsKeyboardShortcut(actionId) && !actionId.startsWith("Swing-")

/** `allowKeyboardSecondStroke`: not for the text fields' own actions. */
fun allowsSecondStroke(actionId: String): Boolean = !actionId.startsWith("Swing-")
