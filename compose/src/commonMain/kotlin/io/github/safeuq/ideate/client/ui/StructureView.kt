package io.github.safeuq.ideate.client.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import io.github.safeuq.ideate.client.IdeateBundle
import io.github.safeuq.ideate.client.session.ClientSession
import io.github.safeuq.ideate.client.session.ProjectTree
import io.github.safeuq.ideate.client.session.SessionState
import io.github.safeuq.ideate.client.session.StructureTree
import io.github.safeuq.ideate.client.session.StructureViews
import io.github.safeuq.ideate.client.session.TextFragment
import io.github.safeuq.ideate.client.session.TreeNode
import io.github.safeuq.ideate.client.ui.theme.Islands
import io.github.safeuq.ideate.client.ui.theme.LocalClientFonts
import io.github.safeuq.ideate.client.ui.theme.uiWrappedText

/**
 * The Structure tool window: the backend's tree for the selected file, drawn with the Project
 * tree's rows. Everything starts expanded, as in IntelliJ. A tap selects and moves the caret to the
 * element (IntelliJ's "Navigate with Single Click" is on by default); a double tap, on any row
 * including a class, also calls [onNavigated], which on a phone held upright slides back to the
 * editor. Left out: caret following, sorting and filters.
 */
@Composable
fun StructureView(
  state: SessionState,
  session: ClientSession,
  /** [StructureViews.LOGICAL] or [StructureViews.PHYSICAL], when the file has both. */
  tab: String,
  onNavigated: () -> Unit,
  modifier: Modifier,
  scroll: SidewaysScroll = remember { SidewaysScroll() },
  /**
   * Collapsed rows by name path (node ids change on every rebuild); kept by the caller for the
   * header's Expand All and Collapse All.
   */
  collapsed: Set<String> = emptySet(),
  onCollapsedChange: (Set<String>) -> Unit = {},
) {
  val structure = shownStructure(state, tab)
  var selected by remember { mutableStateOf<String?>(null) }
  if (structure.nodes.isEmpty() || structure.path != state.selectedEditor) {
    val fonts = LocalClientFonts.current
    Box(modifier.padding(12.dp)) {
      BasicText(
        if (state.selectedEditor == null) IdeateBundle.message("structure.no.file.open")
        else IdeateBundle.message("structure.loading"),
        style = fonts.uiWrappedText(color = Islands.textSecondary),
      )
    }
    return
  }
  val keys = remember(structure) { nameKeys(structure) }
  val tree =
    remember(structure, collapsed, selected) { toProjectTree(structure, keys, collapsed, selected) }
  fun navigate(node: TreeNode) {
    selected = keys[node.id]
    val structureNode = structure.nodes[node.sortKey]
    if (structure === state.structurePhysical) session.navigateToPhysicalElement(structureNode.id)
    else if (structureNode.offset >= 0) session.moveCaret(structureNode.offset)
  }
  ProjectTreeView(
    tree = tree,
    onToggle = { node ->
      keys[node.id]?.let { key ->
        onCollapsedChange(if (key in collapsed) collapsed - key else collapsed + key)
      }
    },
    onSelect = ::navigate,
    onOpen = { node ->
      navigate(node)
      onNavigated()
    },
    modifier = modifier,
    scroll = scroll,
    // ProjectTreeView selects the row first, which moves the caret to the element.
    onMenu = { session.structureMenu() },
    menuEntries = { state.contextMenu?.entries },
    opensParents = true,
  )
}

/**
 * The tree of the selected tab: the Physical one when the file has two views and it's chosen, else
 * the backend's rd tree (StructureViews).
 */
fun shownStructure(state: SessionState, tab: String): StructureTree =
  state.structurePhysical?.takeIf { tab == StructureViews.PHYSICAL } ?: state.structure

/**
 * Collapse All: every row with children except the root, so the file's top level stays in view, as
 * IntelliJ's Structure does.
 */
fun allStructureParents(structure: StructureTree): Set<String> {
  if (structure.nodes.isEmpty()) return emptySet()
  val keys = nameKeys(structure)
  return structure.nodes
    .drop(1)
    .filter { it.children.isNotEmpty() }
    .mapNotNull { keys[it.id] }
    .toSet()
}

/**
 * `Main.java/Main/main(String[]): void`: a node's names from the root down, stable across rebuilds.
 */
private fun nameKeys(structure: StructureTree): Map<Int, String> {
  val keys = mutableMapOf<Int, String>()
  fun visit(index: Int, prefix: String) {
    val node = structure.nodes[index]
    val key = "$prefix/${node.name}"
    keys[node.id] = key
    node.children.forEach { visit(it, key) }
  }
  visit(0, "")
  return keys
}

/**
 * The pre-order list with child indexes, as the Project tree's id/parent map; `sortKey` keeps the
 * index.
 */
private fun toProjectTree(
  structure: StructureTree,
  keys: Map<Int, String>,
  collapsed: Set<String>,
  selected: String?,
): ProjectTree {
  val parents = mutableMapOf<Int, Int>()
  structure.nodes.forEach { node ->
    node.children.forEach { child -> parents[structure.nodes[child].id] = node.id }
  }
  val nodes =
    structure.nodes
      .mapIndexed { index, node ->
        node.id to
          TreeNode(
            id = node.id,
            parentId = parents[node.id],
            fragments = listOf(TextFragment(displayName(structure, index), 0, null)),
            iconPaths = node.iconPaths,
            hasChildren = node.children.isNotEmpty(),
            isDirectory = node.children.isNotEmpty(),
            path = null,
            sortKey = index,
          )
      }
      .toMap()
  val expanded = nodes.keys.filter { keys[it] !in collapsed }.toSet()
  return ProjectTree(nodes, expanded, nodes.keys.firstOrNull { keys[it] == selected })
}

/**
 * A node's name as the backend sent it (`getPresentableText`). Some structure views leave that
 * empty and draw their text another way, e.g. Spring's Logical view for a bean class; the backend
 * then sends `""`. The root then shows the file's name, as IntelliJ's root does.
 */
private fun displayName(structure: StructureTree, index: Int): String {
  val name = structure.nodes[index].name
  if (name.isNotBlank() || index != 0) return name
  return structure.path?.substringAfterLast('/').orEmpty()
}
