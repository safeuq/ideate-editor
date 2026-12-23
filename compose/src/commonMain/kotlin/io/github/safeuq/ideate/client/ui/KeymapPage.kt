package io.github.safeuq.ideate.client.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.round
import io.github.safeuq.ideate.client.IdeateBundle
import io.github.safeuq.ideate.client.session.ActionPlace
import io.github.safeuq.ideate.client.session.ClientSession
import io.github.safeuq.ideate.client.session.KeymapTreeRow
import io.github.safeuq.ideate.client.session.PopupList
import io.github.safeuq.ideate.client.session.PopupRow
import io.github.safeuq.ideate.client.session.ProjectTree
import io.github.safeuq.ideate.client.session.RowInsets
import io.github.safeuq.ideate.client.session.TextFragment
import io.github.safeuq.ideate.client.session.TreeNode
import io.github.safeuq.ideate.client.ui.component.AppPopup
import io.github.safeuq.ideate.client.ui.component.IconButton
import io.github.safeuq.ideate.client.ui.component.PopupPlacement
import io.github.safeuq.ideate.client.ui.component.ShortcutKeyCaps
import io.github.safeuq.ideate.client.ui.component.fieldFrame
import io.github.safeuq.ideate.client.ui.component.keyCap
import io.github.safeuq.ideate.client.ui.component.keyCapElements
import io.github.safeuq.ideate.client.ui.component.text
import io.github.safeuq.ideate.client.ui.component.width
import io.github.safeuq.ideate.client.ui.dialog.AssignShortcut
import io.github.safeuq.ideate.client.ui.keymap.Keymap
import io.github.safeuq.ideate.client.ui.keymap.KeymapManager
import io.github.safeuq.ideate.client.ui.keymap.KeymapSchemes
import io.github.safeuq.ideate.client.ui.keymap.KeymapShortcuts
import io.github.safeuq.ideate.client.ui.keymap.allowsKeyboardShortcut
import io.github.safeuq.ideate.client.ui.keymap.isCustomized
import io.github.safeuq.ideate.client.ui.keymap.withAssigned
import io.github.safeuq.ideate.client.ui.keymap.withParentShortcuts
import io.github.safeuq.ideate.client.ui.keymap.withoutShortcut
import io.github.safeuq.ideate.client.ui.keymap.withoutShortcuts
import io.github.safeuq.ideate.client.ui.popup.ClientListPopupView
import io.github.safeuq.ideate.client.ui.theme.Islands
import io.github.safeuq.ideate.client.ui.theme.LocalClientFonts
import io.github.safeuq.ideate.client.ui.theme.label
import io.github.safeuq.ideate.client.ui.theme.medium
import io.github.safeuq.ideate.client.ui.theme.withLargerText
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Measured in docs/plans/keymap-editor.md, "Measured: the Keymap page". */
private object KeymapPageLook {
  val padding = 16.dp
  val paddingTop = 11.dp
  /** Swing's 200 × 34 box, 28 high as drawn, with 3 of insets on each side. */
  val comboWidth = 194.dp
  val comboHeight = 28.dp
  val comboInset = 3.dp
  /** Under the combo box, where the client has its link; then the line, in 3 of room. */
  val separatorTop = 12.dp
  val separatorHeight = 3.dp
  val toolbarHeight = 34.dp
  val toolbarInset = 7.dp
  /** Swing's 26 × 24 button with its border's 2 and 1 left out. */
  val toolbarButton = 22.dp
  val toolbarButtonInset = 2.dp
  /** `NewKeymapsRenderer.TEXT_SHORTCUTS_GAP` and `ActionsTree.SHORTCUTS_RIGHT_GAP`. */
  val nameGap = 6.dp
  val rightGap = 19.dp
  /** From the page's left edge to "Based on macOS keymap"; the gear is between (204 to 230). */
  val basedOnStart = 239.dp
  /**
   * The combo box's list: SchemesCombo's rows, a user's keymap 10 further in than a bundled one.
   */
  val listWidth = 208.dp
  const val LIST_MAXIMUM_ROWS = 11
  const val COPY_INDENT = 10
  /** `PREFERRED_TEXT_WIDTH_RATIO`. */
  const val NAME_SHARE = 0.3f
}

/** [KeymapTreeRow]s as [ProjectTreeView] draws them; a node's id is its index in the lists. */
internal class KeymapTreeNodes(rows: List<KeymapTreeRow>, iconPath: (String) -> String?) {
  val nodes = mutableListOf<TreeNode>()

  /** Null for a separator and a group without an id. */
  val actionIds = mutableListOf<String?>()

  /** The row's place in words, the same in the next tree while its groups are the same. */
  val keys = mutableListOf<String>()

  init {
    val seen = HashSet<String>()
    fun add(rows: List<KeymapTreeRow>, parentId: Int?, parentKey: String) {
      for (row in rows) {
        val (name, actionId) =
          when (row) {
            is KeymapTreeRow.Action -> row.name to row.id
            is KeymapTreeRow.Group -> row.name to row.id
            KeymapTreeRow.Separator -> "" to null
          }
        val id = nodes.size
        val plainKey = "$parentKey/${actionId ?: name}"
        val key = if (seen.add(plainKey)) plainKey else "$plainKey#$id".also(seen::add)
        val children = (row as? KeymapTreeRow.Group)?.children.orEmpty()
        val icon =
          (row as? KeymapTreeRow.Group)?.iconPath
            ?: actionId?.let(iconPath)
            ?: FOLDER.takeIf { row is KeymapTreeRow.Group }
        val inherited =
          (row as? KeymapTreeRow.Action)?.inheritedFrom?.let {
            TextFragment(" ${IdeateBundle.message("uses.shortcut.of")} $it", 0, null, true)
          }
        nodes +=
          TreeNode(
            id = id,
            parentId = parentId,
            fragments = listOfNotNull(TextFragment(name, 0, null), inherited),
            iconPaths = listOfNotNull(icon),
            hasChildren = children.isNotEmpty(),
            isDirectory = false,
            path = null,
            sortKey = id,
            separator = row == KeymapTreeRow.Separator,
          )
        actionIds += actionId
        keys += key
        add(children, id, key)
      }
    }
    add(rows, null, "")
  }

  /** The actions with other shortcuts than [keymap]'s parent, and the groups around them. */
  fun customized(keymap: Keymap): Set<Int> {
    val changed = keymap.own.orEmpty().keys.filterTo(HashSet(), keymap::isCustomized)
    val result = HashSet<Int>()
    for (node in nodes) {
      // `areGroupShortcutsCustomized` looks at a group's actions, not at the group's own shortcut.
      if (node.hasChildren || actionIds[node.id] !in changed) continue
      var id: Int? = node.id
      while (id != null && result.add(id)) id = nodes[id].parentId
    }
    return result
  }

  private companion object {
    const val FOLDER = "expui/nodes/folder.svg"
  }
}

/**
 * `KeymapPanel.createEditActionGroup`: Add Keyboard Shortcut ([onAdd]), Remove "⌥⌘L" for each
 * shortcut, Remove All Shortcuts and Reset Shortcuts. The right-click menu and Edit Shortcuts.
 */
internal fun keymapRowMenu(
  keymaps: KeymapSchemes,
  actionId: String,
  onAdd: () -> Unit,
): List<MenuEntry> {
  val shortcuts = KeymapShortcuts.allShortcuts(keymaps.selected)[actionId].orEmpty()
  return buildList {
    if (allowsKeyboardShortcut(actionId)) {
      add(
        MenuItem(
          IdeateBundle.message("action.Anonymous.text.add.keyboard.shortcut"),
          onClick = onAdd,
        ),
      )
      if (shortcuts.isNotEmpty()) add(MenuSeparator)
    }
    for (shortcut in shortcuts) add(
      MenuItem(IdeateBundle.message("action.text.remove.0", shortcut.text())) {
        keymaps.edit { it.withoutShortcut(actionId, shortcut) }
      },
    )
    if (shortcuts.size > 2) {
      add(MenuSeparator)
      add(
        MenuItem(IdeateBundle.message("action.text.remove.all.shortcuts")) {
          keymaps.edit { it.withoutShortcuts(actionId) }
        },
      )
    }
    if (keymaps.canReset(actionId)) {
      if (isNotEmpty()) add(MenuSeparator)
      add(
        MenuItem(IdeateBundle.message("action.text.reset.shortcuts")) {
          keymaps.edit { it.withParentShortcuts(actionId) }
        },
      )
    }
  }
}

/**
 * IntelliJ's `KeymapPanel`: the keymap's combo box over the tree of actions with their shortcuts.
 * Changes stay in [keymaps] until the window's Apply.
 */
@Composable
internal fun KeymapPage(keymaps: KeymapSchemes, session: ClientSession) {
  LaunchedEffect(session) { session.readActionGroups() }
  val groupsKnown by session.actionGroupsKnown.collectAsState()
  KeymapPage(
    keymaps,
    loadKey = groupsKnown,
    treeOf = session.actionSearch::keymapTree,
    iconPath = session::actionIconPath,
    placeOf = session.actionSearch::placeOf,
  )
}

/** The page over [treeOf], read again off the UI thread for every keymap and [loadKey]. */
@Composable
internal fun KeymapPage(
  keymaps: KeymapSchemes,
  loadKey: Any?,
  treeOf: (Keymap) -> List<KeymapTreeRow.Group>,
  iconPath: (String) -> String?,
  placeOf: (String) -> ActionPlace?,
) {
  val keymap = keymaps.selected
  var shown by remember { mutableStateOf<KeymapTreeNodes?>(null) }
  LaunchedEffect(keymap, loadKey) {
    shown = withContext(Dispatchers.Default) { KeymapTreeNodes(treeOf(keymap), iconPath) }
  }
  Column(
    Modifier.fillMaxSize()
      .padding(
        start = KeymapPageLook.padding,
        top = KeymapPageLook.paddingTop,
        end = KeymapPageLook.padding,
        bottom = KeymapPageLook.padding,
      ),
  ) {
    Box {
      KeymapComboBox(keymaps)
      KeymapManager.parentOf(keymap)
        ?.takeIf { keymap.canModify }
        ?.let { parent ->
          BasicText(
            IdeateBundle.message("based.on.keymap.label", parent.presentableName()),
            Modifier.align(Alignment.CenterStart).padding(start = KeymapPageLook.basedOnStart),
            style = LocalClientFonts.current.label(Islands.textSecondary),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
          )
        }
    }
    Box(
      Modifier.fillMaxWidth()
        .padding(top = KeymapPageLook.separatorTop)
        .height(KeymapPageLook.separatorHeight),
      contentAlignment = Alignment.Center,
    ) {
      Box(Modifier.fillMaxWidth().height(1.dp).background(Islands.separator))
    }
    shown?.let { KeymapTree(it, keymaps, placeOf, Modifier.fillMaxWidth().weight(1f)) }
  }
}

/** `KeymapSelector`'s combo box. */
@Composable
private fun KeymapComboBox(keymaps: KeymapSchemes) {
  val icons = LocalIcons.current
  var open by remember { mutableStateOf(false) }
  Box(Modifier.padding(KeymapPageLook.comboInset)) {
    Row(
      Modifier.size(KeymapPageLook.comboWidth, KeymapPageLook.comboHeight.withLargerText())
        .fieldFrame(focused = open)
        .padding(1.dp)
        .background(Islands.color("ComboBox.nonEditableBackground"), RoundedCornerShape(3.dp))
        .clickable(remember { MutableInteractionSource() }, indication = null) { open = true }
        .padding(start = 8.dp, end = 5.dp),
      verticalAlignment = Alignment.CenterVertically,
    ) {
      BasicText(
        keymaps.selected.presentableName(),
        Modifier.weight(1f),
        style = LocalClientFonts.current.label().copy(fontWeight = weightOf(keymaps.selected)),
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
      )
      icons.painter("expui/general/chevronDown.svg")?.let { Image(it, null, Modifier.size(16.dp)) }
    }
    if (open) {
      val choices = remember { KeymapManager.popupKeymaps(all = keymaps.keymaps) }
      val list = remember {
        val rows = choices.map { keymap ->
          val indent = if (keymap.canModify) KeymapPageLook.COPY_INDENT else 0
          PopupRow(
            null,
            keymap.presentableName(),
            insets = RowInsets(left = 16 + indent),
            bold = !keymap.canModify,
          )
        }
        PopupList(rows, listPopup = true).also {
          it.selected = choices.indexOfFirst { keymap -> keymap.name == keymaps.selected.name }
        }
      }
      AppPopup(DropDownPosition(beside = false), onDismissRequest = { open = false }) {
        ClientListPopupView(
          list,
          onChoose = { row ->
            keymaps.select(choices[list.rows.indexOf(row)])
            open = false
          },
          onCancel = { open = false },
          width = KeymapPageLook.listWidth,
          maximumRows = KeymapPageLook.LIST_MAXIMUM_ROWS,
        )
      }
    }
  }
}

/** SchemesCombo: a bundled keymap in bold. */
private fun weightOf(keymap: Keymap) =
  if (keymap.canModify) FontWeight.Normal else FontWeight.SemiBold

/** An open Edit Shortcuts popup: the action and the popup's top left, from [KeymapTree]'s. */
private class EditShortcuts(val actionId: String, val at: Offset)

/** `KeymapPanel.createToolbarPanel`'s left toolbar over `ActionsTree` with `NewKeymapsRenderer`. */
@Composable
private fun KeymapTree(
  rows: KeymapTreeNodes,
  keymaps: KeymapSchemes,
  placeOf: (String) -> ActionPlace?,
  modifier: Modifier,
) {
  val keymap = keymaps.selected
  // By key, not by id: another keymap can have other rows.
  var expanded by remember { mutableStateOf(emptySet<String>()) }
  var selected by remember { mutableStateOf(rows.keys.firstOrNull()) }
  val modifiedColor = Islands.treeModifiedItem.toArgb().toLong() and 0xFFFFFFFF
  val nodes =
    remember(rows, keymap, modifiedColor) {
      val customized = rows.customized(keymap)
      rows.nodes.associate { node ->
        fun coloured() =
          listOf(node.fragments.first().copy(foreground = modifiedColor)) + node.fragments.drop(1)
        node.id to if (node.id in customized) node.copy(fragments = coloured()) else node
      }
    }
  val tree =
    remember(rows, nodes, expanded, selected) {
      ProjectTree(
        // The selected row has the selection's own text colour.
        nodes.mapValues { (id, node) -> if (rows.keys[id] == selected) rows.nodes[id] else node },
        rows.keys.indices.filterTo(HashSet()) { rows.keys[it] in expanded },
        rows.keys.indexOf(selected).takeIf { it >= 0 },
      )
    }
  val shortcuts = remember(keymap) { KeymapShortcuts.allShortcuts(keymap) }
  val fonts = LocalClientFonts.current
  val measurer = rememberTextMeasurer()
  val density = LocalDensity.current
  fun widthOf(text: String, style: TextStyle): Dp =
    with(density) { measurer.measure(text, style).size.width.toDp() }

  fun toggle(node: TreeNode) {
    val key = rows.keys[node.id]
    expanded = if (key in expanded) expanded - key else expanded + key
  }
  val selectedAction = tree.selected?.let(rows.actionIds::get)
  var editing by remember { mutableStateOf<EditShortcuts?>(null) }
  // The action the shortcut dialog is open for.
  var adding by remember { mutableStateOf<String?>(null) }
  // Not states: read only when a popup opens.
  val places = remember { PopupPlaces() }
  Box(
    modifier
      .onGloballyPositioned { places.area = it }
      .pointerInput(Unit) {
        awaitPointerEventScope {
          while (true) places.pointer =
            awaitPointerEvent(PointerEventPass.Initial).changes.first().position
        }
      },
  ) {
    Column {
      KeymapToolbar(
        canEdit = selectedAction != null,
        onExpandAll = {
          expanded = rows.nodes.filter { it.hasChildren }.mapTo(HashSet()) { rows.keys[it.id] }
        },
        onCollapseAll = {
          // The selection goes to the group that stays visible, as TreeUtil.collapseAll moves it.
          var top = tree.selected?.let(rows.nodes::get)
          while (top?.parentId != null) top = rows.nodes[top.parentId]
          top?.let { selected = rows.keys[it.id] }
          expanded = emptySet()
        },
        onEdit = { selectedAction?.let { editing = EditShortcuts(it, places.pointer) } },
      )
      // DarculaScrollPaneBorder's line around the tree.
      Box(Modifier.fillMaxSize().border(1.dp, Islands.separator).padding(1.dp)) {
        ProjectTreeView(
          tree,
          onToggle = ::toggle,
          onSelect = { selected = rows.keys[it.id] },
          onOpen = {},
          evenIcons = true,
          // EditShortcutAction's Enter, on a group with a shortcut of its own too; others fold.
          modifier =
            Modifier.fillMaxSize().onPreviewKeyEvent { event ->
              val enter = event.key == Key.Enter || event.key == Key.NumPadEnter
              if (!enter || event.type != KeyEventType.KeyDown || selectedAction == null) false
              else {
                editing = EditShortcuts(selectedAction, places.underRow)
                true
              }
            },
          onDoubleClick = { node ->
            rows.actionIds[node.id]?.let { editing = EditShortcuts(it, places.pointer) }
          },
          onSelectedPlaced = { row, rendererX ->
            // PopupFactoryImpl.guessBestPopupLocation for a tree.
            with(density) {
              val corner = Offset((rendererX + 2.dp).toPx(), row.size.height - 1.dp.toPx())
              places.area
                ?.takeIf { it.isAttached }
                ?.let { places.underRow = it.localPositionOf(row, corner) }
            }
          },
          onMenu = {},
          menuEntries = {
            selectedAction?.let { keymapRowMenu(keymaps, it) { adding = it } }.orEmpty()
          },
          rowEnd = { node, rendererWidth ->
            val ofRow = rows.actionIds[node.id]?.let(shortcuts::get).orEmpty()
            if (ofRow.isNotEmpty()) {
              val available = rendererWidth - KeymapPageLook.nameGap - KeymapPageLook.rightGap
              val text = node.fragments.joinToString("") { it.text }
              val name =
                Islands.treeIconTextGap +
                  16.dp +
                  Islands.treeTextGap +
                  2.dp +
                  widthOf(text, fonts.label())
              val room =
                if (name <= available * KeymapPageLook.NAME_SHARE) available - name
                else available * (1 - KeymapPageLook.NAME_SHARE)
              val elements =
                keyCapElements(
                  ofRow,
                  room,
                  capTextWidth = { widthOf(it, fonts.keyCap()) },
                  textWidth = { widthOf(it, fonts.medium()) },
                )
              if (elements.width() > 0.dp)
                ShortcutKeyCaps(
                  elements,
                  Modifier.padding(start = KeymapPageLook.nameGap, end = KeymapPageLook.rightGap),
                )
            }
          },
        )
      }
    }
    editing?.let { edit ->
      EditShortcutsPopup(
        remember(edit) { keymapRowMenu(keymaps, edit.actionId) { adding = edit.actionId } },
        edit.at,
        onClose = { editing = null },
      )
    }
  }
  adding?.let { actionId ->
    AssignShortcut(
      actionId,
      placeOf,
      keymap,
      assignTo = { shortcut, removeConflicts ->
        keymaps.edit { it.withAssigned(actionId, shortcut, removeConflicts) }
      },
      onClose = { adding = null },
    )
  }
}

/** Where [KeymapTree]'s popups open, from its top left. */
private class PopupPlaces {
  var area: LayoutCoordinates? = null

  /** The last place of the pointer, for a click. */
  var pointer = Offset.Zero

  /** Under the selected row, for Enter. */
  var underRow = Offset.Zero
}

/** Expand All, Collapse All and Edit Shortcut. */
@Composable
private fun KeymapToolbar(
  canEdit: Boolean,
  onExpandAll: () -> Unit,
  onCollapseAll: () -> Unit,
  onEdit: () -> Unit,
) {
  Row(
    Modifier.fillMaxWidth()
      .height(KeymapPageLook.toolbarHeight)
      .padding(horizontal = KeymapPageLook.toolbarInset),
    verticalAlignment = Alignment.CenterVertically,
  ) {
    @Composable
    fun Button(icon: String, text: String, enabled: Boolean = true, onClick: () -> Unit) =
      IconButton(
        icon,
        text,
        onClick,
        Modifier.padding(horizontal = KeymapPageLook.toolbarButtonInset),
        size = KeymapPageLook.toolbarButton,
        enabled = enabled,
      )
    Button(
      "expui/general/expandAll.svg",
      IdeateBundle.message("tree.expand.all"),
      onClick = onExpandAll,
    )
    Button(
      "expui/general/collapseAll.svg",
      IdeateBundle.message("tree.collapse.all"),
      onClick = onCollapseAll,
    )
    // LayeredIcon.EDIT_WITH_DROPDOWN.
    Box(contentAlignment = Alignment.Center) {
      Button(
        "expui/general/edit.svg",
        IdeateBundle.message("edit.shortcut.action.text"),
        canEdit,
        onEdit,
      )
      LocalIcons.current.painter("expui/general/dropdown.svg")?.let {
        Image(it, null, Modifier.size(16.dp), alpha = if (canEdit) 1f else 0.5f)
      }
    }
  }
}

/** `KeymapPanel.editSelection`'s list popup, with the right-click menu's [entries]. */
@Composable
private fun EditShortcutsPopup(entries: List<MenuEntry>, at: Offset, onClose: () -> Unit) {
  val items = remember(entries) { entries.filterIsInstance<MenuItem>() }
  val list =
    remember(entries) {
      val rows = items.map { item ->
        val separated = entries.getOrNull(entries.indexOf(item) - 1) == MenuSeparator
        PopupRow(null, item.label, header = if (separated) "" else null)
      }
      PopupList(rows, listPopup = true, searchEnabled = true).also { it.selected = 0 }
    }
  AppPopup(PopupPlacement(at.round(), flipBy = 0), onDismissRequest = onClose) {
    ClientListPopupView(
      list,
      onChoose = { row ->
        onClose()
        items[list.rows.indexOf(row)].onClick()
      },
      onCancel = onClose,
      title = IdeateBundle.message("popup.title.edit.shortcuts"),
    )
  }
}
