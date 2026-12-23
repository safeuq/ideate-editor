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
