package io.github.safeuq.ideate.client.session

import com.jetbrains.rd.ide.model.ActionBaseModel
import com.jetbrains.rd.ide.model.ActionModelWithId
import com.jetbrains.rd.ide.model.ActionRegistrationModel
import com.jetbrains.rd.ide.model.GroupBaseModel
import com.jetbrains.rd.ide.model.SeparatorModel
import io.github.safeuq.ideate.client.IdeateBundle

/** One row of the Keymap page's tree, as `ActionTreeGroupUtil.createMainGroup` makes them. */
internal sealed interface KeymapTreeRow {
  /** [id] null for a group that is no action itself, e.g. Editor Actions; it has no shortcuts. */
  data class Group(
    val name: String,
    val id: String?,
    val children: List<KeymapTreeRow>,
    /** Null for the folder every group has. */
    val iconPath: String? = null,
  ) : KeymapTreeRow

  /** [inheritedFrom]: the text of the action whose shortcuts this one has, if it has no own. */
  data class Action(val name: String, val id: String, val inheritedFrom: String? = null) :
    KeymapTreeRow

  data object Separator : KeymapTreeRow
}

/** `IntentionShortcuts.WRAPPER_PREFIX`. */
private const val INTENTION_PREFIX = "IntentionActionAsAction_"

/** `filterOtherActionsGroup`: Generate, New and the scheme switches. */
private val NOT_IN_OTHER = listOf("GenerateGroup", "NewGroup", "ChangeScheme")

/**
 * `ActionTreeGroupUtil.createMainGroup` over the backend's registrations. JetBrains Client with a
 * backend shows the same empty groups (Tool Windows, Macros, …). Only its Plugins group is left out
 * (docs/deviations.md D34): it has the actions of the client's own plugins, the backend's plugin
 * actions are under Other there too. [inheritedFrom] names the action another one borrows its
 * shortcuts from. [children] are the groups' children as `childrenOf` read them, [actions] every
 * registered action, and [shown] says which may be there (`wrapFilter`). [menuGroups] names the
 * main menu's group, at any depth, of an action that only Ideate has, e.g. `GotoFile → Navigate`.
 */
internal fun keymapTree(
  children: Map<String, List<ActionRegistrationModel>>,
  actions: Map<String, ActionBaseModel>,
  menuGroups: Map<String, String>,
  inheritedFrom: (actionId: String) -> String?,
  shown: (actionId: String) -> Boolean,
): List<KeymapTreeRow.Group> {
  fun actionRow(id: String) = KeymapTreeRow.Action(textOf(id, actions), id)

  /** `ActionsTreeUtil.createGroup`: a group with neither a popup nor a name gives its rows. */
  fun rows(
    groupId: String,
    path: List<String>,
    shown: (String) -> Boolean,
  ): List<KeymapTreeRow> {
    if (groupId in path) return emptyList()
    val result = mutableListOf<KeymapTreeRow>()
    for (child in children[groupId].orEmpty()) {
      if (child is SeparatorModel) {
        result += KeymapTreeRow.Separator
        continue
      }
      val id = (child as? ActionModelWithId)?.actionId ?: continue
      val model = child as? ActionBaseModel ?: actions[id] ?: continue
      if (model !is GroupBaseModel) {
        if (shown(id)) result += actionRow(id)
        continue
      }
      val nested = rows(id, path + groupId, shown)
      val named = model.presentation.isPopup || !model.presentation.text.isNullOrEmpty()
      if (!named) result += nested
      else if (nested.isNotEmpty() || shown(id))
        result += KeymapTreeRow.Group(textOf(id, actions), id, nested)
    }
    return result.normalizeSeparators()
  }

  fun actionsUnder(groupId: String): Set<String> {
    val found = LinkedHashSet<String>()
    fun collect(id: String) {
      for (child in children[id].orEmpty()) {
        val childId = (child as? ActionModelWithId)?.actionId ?: continue
        if (found.add(childId)) collect(childId)
      }
    }
    collect(groupId)
    return found
  }

  val editorActions =
    actionsUnder(EDITOR_ACTIONS)
      .filter { it !in children && actions[it] !is GroupBaseModel && shown(it) }
      .sorted()
      .map(::actionRow)
  fun withOwn(group: KeymapTreeRow.Group): KeymapTreeRow.Group {
    // The backend may name one of these in the group itself.
    val there = group.children.mapNotNullTo(HashSet()) { (it as? KeymapTreeRow.Action)?.id }
    val own =
      menuGroups.filter { (id, name) -> name == group.name && id !in there && shown(id) }.keys
    return group.copy(
      children =
        group.children.map { if (it is KeymapTreeRow.Group) withOwn(it) else it } +
          own.sorted().map(::actionRow),
    )
  }
  val menu =
    rows(MAIN_MENU, emptyList(), shown).filterIsInstance<KeymapTreeRow.Group>().map(::withOwn)
  val intentions =
    actions.keys.filter { it.startsWith(INTENTION_PREFIX) && shown(it) }.sorted().map(::actionRow)
  // ExternalSystemKeymapExtension.createGroup passes on a null filter, so the actions that borrow
  // their shortcuts are here, each with the other one's name.
  val buildSystems =
    rows(BUILD_SYSTEMS_GROUP, emptyList()) { true }
      .map { row ->
        if (row is KeymapTreeRow.Action)
          row.copy(inheritedFrom = inheritedFrom(row.id)?.let { textOf(it, actions) })
        else row
      }
  val otherGroups =
    rows(OTHER_GROUP, emptyList(), shown).sortedBy { (it as? KeymapTreeRow.Group)?.name.orEmpty() }

  val placed = HashSet<String>()
  fun place(rows: List<KeymapTreeRow>) {
    for (row in rows) when (row) {
      is KeymapTreeRow.Action -> placed += row.id
      is KeymapTreeRow.Group -> {
        row.id?.let(placed::add)
        place(row.children)
      }
      KeymapTreeRow.Separator -> Unit
    }
  }
  listOf(editorActions, menu, buildSystems, intentions, otherGroups).forEach(::place)
  val leftOut = NOT_IN_OTHER.flatMapTo(HashSet(), ::actionsUnder)
  // `createOtherGroup` leaves out groups that are only a menu or a toolbar, and groups under a
  // group that is there already; the rest are actions of their own in this list.
  val rest =
    actions
      .filter { (id, model) ->
        id !in placed && id !in leftOut && model !is GroupBaseModel && shown(id)
      }
      .keys
      .map(::actionRow)
      .sortedBy { it.name }

  fun group(name: String, rows: List<KeymapTreeRow> = emptyList(), iconPath: String? = null) =
    KeymapTreeRow.Group(name, null, rows, iconPath)
  return listOf(
    group(IdeateBundle.message("editor.actions.group.title"), editorActions),
    group(IdeateBundle.message("main.menu.action.title"), menu),
    group(IdeateBundle.message("group.ToolWindowsGroup.text")),
    group(IdeateBundle.message("actions.tree.external.tools.group")),
    group(
      IdeateBundle.message("external.system.keymap.group"),
      buildSystems,
      "expui/build/taskGroup.svg",
    ),
    group(IdeateBundle.message("macros.group.title")),
    group(IdeateBundle.message("intentions.group.title"), intentions),
    group(IdeateBundle.message("quick.lists.group.title")),
    group(IdeateBundle.message("other.group.title"), otherGroups + rest),
  )
}

private const val MAIN_MENU = "MainMenu"
/** Read with the other roots, for External Build Systems. */
internal const val BUILD_SYSTEMS_GROUP = "ExternalSystem.Actions"
private const val OTHER_GROUP = "Other.KeymapGroup"

/**
 * `ActionsTreeUtil.getName`: the text without its mnemonic, else the id. The backend names some
 * editor actions without registering them, as they are the client's own (EditorPageDown): their
 * text comes from the bundle, by the key `ActionManagerImpl` gives it.
 */
private fun textOf(id: String, actions: Map<String, ActionBaseModel>): String =
  actions[id]
    ?.let { ActionMenus.label(it.presentation) }
    .orEmpty()
    .ifBlank { IdeateBundle.messageOrNull("action.$id.text").orEmpty() }
    .ifBlank {
      when (id) {
        // The backend doesn't register these two; ExternalSystem.ExpandAll borrows from them.
        "ExpandAll" -> IdeateBundle.message("tree.expand.all")
        "CollapseAll" -> IdeateBundle.message("tree.collapse.all")
        else -> id
      }
    }

/**
 * `Group.normalizeSeparators`: none last, and none before another one after the first row. One at
 * the start stays: it separates a nameless group from the rows before it.
 */
private fun List<KeymapTreeRow>.normalizeSeparators(): List<KeymapTreeRow> {
  val rows = dropLastWhile { it == KeymapTreeRow.Separator }
  return rows.filterIndexed { index, row ->
    index == 0 || row != KeymapTreeRow.Separator || rows[index + 1] != KeymapTreeRow.Separator
  }
}
