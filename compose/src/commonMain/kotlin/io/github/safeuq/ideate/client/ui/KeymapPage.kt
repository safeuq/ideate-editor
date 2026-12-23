package io.github.safeuq.ideate.client.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withLink
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.round
import androidx.compose.ui.unit.roundToIntRect
import androidx.compose.ui.unit.sp
import io.github.safeuq.ideate.client.IdeateBundle
import io.github.safeuq.ideate.client.session.ActionPlace
import io.github.safeuq.ideate.client.session.ClientSession
import io.github.safeuq.ideate.client.session.KeymapTextFilter
import io.github.safeuq.ideate.client.session.KeymapTreeRow
import io.github.safeuq.ideate.client.session.PopupList
import io.github.safeuq.ideate.client.session.PopupRow
import io.github.safeuq.ideate.client.session.ProjectTree
import io.github.safeuq.ideate.client.session.RowInsets
import io.github.safeuq.ideate.client.session.TextFragment
import io.github.safeuq.ideate.client.session.TreeNode
import io.github.safeuq.ideate.client.session.matching
import io.github.safeuq.ideate.client.session.onlyTaken
import io.github.safeuq.ideate.client.session.withShortcut
import io.github.safeuq.ideate.client.ui.component.AppPopup
import io.github.safeuq.ideate.client.ui.component.CheckboxRow
import io.github.safeuq.ideate.client.ui.component.IconButton
import io.github.safeuq.ideate.client.ui.component.PopupPlacement
import io.github.safeuq.ideate.client.ui.component.SearchHistory
import io.github.safeuq.ideate.client.ui.component.SearchTextField
import io.github.safeuq.ideate.client.ui.component.ShortcutKeyCaps
import io.github.safeuq.ideate.client.ui.component.ShortcutTextField
import io.github.safeuq.ideate.client.ui.component.TextField
import io.github.safeuq.ideate.client.ui.component.fieldFrame
import io.github.safeuq.ideate.client.ui.component.keyCap
import io.github.safeuq.ideate.client.ui.component.keyCapElements
import io.github.safeuq.ideate.client.ui.component.popupContainer
import io.github.safeuq.ideate.client.ui.component.text
import io.github.safeuq.ideate.client.ui.component.textOf
import io.github.safeuq.ideate.client.ui.component.width
import io.github.safeuq.ideate.client.ui.dialog.AssignShortcut
import io.github.safeuq.ideate.client.ui.dialog.DialogAction
import io.github.safeuq.ideate.client.ui.dialog.InputDialog
import io.github.safeuq.ideate.client.ui.dialog.MessageDialog
import io.github.safeuq.ideate.client.ui.dialog.MessageKind
import io.github.safeuq.ideate.client.ui.dialog.gestureText
import io.github.safeuq.ideate.client.ui.keymap.AbbreviationManager
import io.github.safeuq.ideate.client.ui.keymap.KeyboardShortcutInput
import io.github.safeuq.ideate.client.ui.keymap.Keymap
import io.github.safeuq.ideate.client.ui.keymap.KeymapManager
import io.github.safeuq.ideate.client.ui.keymap.KeymapSchemes
import io.github.safeuq.ideate.client.ui.keymap.KeymapShortcut
import io.github.safeuq.ideate.client.ui.keymap.KeymapShortcuts
import io.github.safeuq.ideate.client.ui.keymap.MouseStroke
import io.github.safeuq.ideate.client.ui.keymap.SystemShortcut
import io.github.safeuq.ideate.client.ui.keymap.SystemShortcuts
import io.github.safeuq.ideate.client.ui.keymap.allowsAbbreviation
import io.github.safeuq.ideate.client.ui.keymap.allowsKeyboardShortcut
import io.github.safeuq.ideate.client.ui.keymap.allowsMouseShortcut
import io.github.safeuq.ideate.client.ui.keymap.gestureKeyEventOf
import io.github.safeuq.ideate.client.ui.keymap.isCustomized
import io.github.safeuq.ideate.client.ui.keymap.isIn
import io.github.safeuq.ideate.client.ui.keymap.keyStrokeOf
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
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.drop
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
  /** The Find Shortcut popup, and from its button's top left to its own. */
  val findWidth = 234.dp
  val findLeft = 16.dp
  val findBelow = 28.dp
  /** The gear's box is at 204 to 230, its button 2 further in; "Based on macOS keymap" at 239. */
  val gearStart = 6.dp
  val infoStart = 9.dp
  /** The hint beside the name field, at 213; the gear is hidden then. */
  val hintStart = 13.dp
  /** `ERROR_MESSAGE_FOREGROUND`, plain red in every theme. */
  val errorColor = Color.Red
  /**
   * The combo box's list: SchemesCombo's rows, a user's keymap 10 further in than a bundled one.
   */
  val listWidth = 208.dp
  const val LIST_MAXIMUM_ROWS = 11
  const val COPY_INDENT = 10
  /** The warning under the tree: 5, two lines of 17, 5; the text 4 beside the icon. */
  val warningPadding = 5.dp
  val warningGap = 4.dp
  val warningLine = 17.sp
  const val NAMED_CONFLICTS = 3
  /** `PREFERRED_TEXT_WIDTH_RATIO`. */
  const val NAME_SHARE = 0.3f
}

/** What the page's tree is narrowed to. */
internal sealed interface KeymapFilter {
  data class Text(val text: KeymapTextFilter) : KeymapFilter

  data class Shortcut(val shortcut: KeymapShortcut) : KeymapFilter
}

/** [KeymapTreeRow]s as [ProjectTreeView] draws them; a node's id is its index in the lists. */
internal class KeymapTreeNodes(
  rows: List<KeymapTreeRow>,
  iconPath: (String) -> String?,
  /** What [rows] were searched for; null shows them all. */
  val filter: KeymapFilter? = null,
  /** Whether [rows] are only those with a shortcut that macOS uses itself. */
  val onlyConflicts: Boolean = false,
) {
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
            listOf(
              TextFragment(" ${IdeateBundle.message("uses.shortcut.of")} ", 0, null, true),
              TextFragment(it, 0, null, secondary = true, link = true),
            )
          }
        nodes +=
          TreeNode(
            id = id,
            parentId = parentId,
            fragments = marked(name) + inherited.orEmpty(),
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

  /** [name] with what the search found in it marked. */
  private fun marked(name: String): List<TextFragment> {
    var end = 0
    return buildList {
      for (range in (filter as? KeymapFilter.Text)?.text?.rangesIn(name).orEmpty()) {
        if (range.first > end) add(TextFragment(name.substring(end, range.first), 0, null))
        add(TextFragment(name.substring(range), 0, null, searchMatch = true))
        end = range.last + 1
      }
      if (end < name.length || isEmpty()) add(TextFragment(name.substring(end), 0, null))
    }
  }

  /** The groups that can unfold, by [keys]. */
  fun groupKeys(): Set<String> = nodes.filter { it.hasChildren }.mapTo(HashSet()) { keys[it.id] }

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
 * `KeymapPanel.createEditActionGroup`: Add Keyboard Shortcut ([onAdd]), Add Mouse Shortcut
 * ([onAddMouse]), Add Abbreviation ([onAddAbbreviation]), Remove "⌥⌘L" for each shortcut, Remove
 * Abbreviation for each of those, Remove All Shortcuts and Reset Shortcuts. The right-click menu
 * and Edit Shortcuts.
 */
internal fun keymapRowMenu(
  keymaps: KeymapSchemes,
  actionId: String,
  onAdd: () -> Unit,
  onAddMouse: () -> Unit,
  onAddAbbreviation: () -> Unit,
): List<MenuEntry> {
  val shortcuts = KeymapShortcuts.allShortcuts(keymaps.selected)[actionId].orEmpty()
  val abbreviations = AbbreviationManager.abbreviationsOf(actionId)
  return buildList {
    if (allowsKeyboardShortcut(actionId)) {
      add(
        MenuItem(
          IdeateBundle.message("action.Anonymous.text.add.keyboard.shortcut"),
          onClick = onAdd,
        ),
      )
    }
    if (allowsMouseShortcut(actionId)) {
      add(
        MenuItem(
          IdeateBundle.message("action.Anonymous.text.add.mouse.shortcut"),
          onClick = onAddMouse,
        ),
      )
    }
    if (allowsAbbreviation(actionId)) {
      add(
        MenuItem(
          IdeateBundle.message("action.Anonymous.text.add.abbreviation"),
          onClick = onAddAbbreviation,
        ),
      )
    }
    if (isNotEmpty() && (shortcuts.isNotEmpty() || abbreviations.isNotEmpty())) add(MenuSeparator)
    for (shortcut in shortcuts) add(
      MenuItem(IdeateBundle.message("action.text.remove.0", shortcut.text())) {
        keymaps.edit { it.withoutShortcut(actionId, shortcut) }
      },
    )
    for (abbreviation in abbreviations) add(
      MenuItem(IdeateBundle.message("action.text.remove.abbreviation.0", abbreviation)) {
        AbbreviationManager.remove(abbreviation, actionId)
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
internal fun KeymapPage(keymaps: KeymapSchemes, session: ClientSession, lowRoom: Boolean) {
  LaunchedEffect(session) { session.readActionGroups() }
  val groupsKnown by session.actionGroupsKnown.collectAsState()
  KeymapPage(
    keymaps,
    loadKey = groupsKnown,
    treeOf = session.actionSearch::keymapTree,
    iconPath = session::actionIconPath,
    placeOf = session.actionSearch::placeOf,
    descriptionOf = session.actionSearch::descriptionOf,
    lowRoom = lowRoom,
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
  descriptionOf: (String) -> String? = { null },
  /** Only the search and the tree, without the row of the combo box ([SettingsFrame]). */
  lowRoom: Boolean = false,
) {
  val keymap = keymaps.selected
  var shown by remember { mutableStateOf<KeymapTreeNodes?>(null) }
  var filter by remember { mutableStateOf<KeymapFilter?>(null) }
  val conflicts =
    remember(keymap, loadKey, SystemShortcuts.all) { SystemShortcuts.conflicts(keymap) }
  var showOnlyConflicts by remember { mutableStateOf(false) }
  // Without conflicts there is no button to show the other actions again.
  val onlyConflicts = showOnlyConflicts && conflicts.isNotEmpty()
  LaunchedEffect(keymap, loadKey, filter, onlyConflicts, conflicts) {
    val shortcuts = KeymapShortcuts.allShortcuts(keymap)
    shown =
      withContext(Dispatchers.Default) {
        val all =
          treeOf(keymap).let {
            if (onlyConflicts)
              it.onlyTaken({ id -> shortcuts[id].orEmpty() }, SystemShortcuts::isTaken)
            else it
          }
        val rows =
          when (val current = filter) {
            null -> all
            is KeymapFilter.Text -> all.matching(current.text, descriptionOf)
            is KeymapFilter.Shortcut ->
              all.withShortcut(current.shortcut) { shortcuts[it].orEmpty() }
          }
        KeymapTreeNodes(rows, iconPath, filter, onlyConflicts)
      }
  }
  Column(
    Modifier.fillMaxSize()
      .padding(
        start = KeymapPageLook.padding,
        top = if (lowRoom) 0.dp else KeymapPageLook.paddingTop,
        end = KeymapPageLook.padding,
        bottom = if (lowRoom) 0.dp else KeymapPageLook.padding,
      ),
  ) {
    // Stays while a name is typed in it.
    if (!lowRoom || keymaps.nameEdit != null) {
      KeymapSelector(keymaps)
      Box(
        Modifier.fillMaxWidth()
          .padding(top = KeymapPageLook.separatorTop)
          .height(KeymapPageLook.separatorHeight),
        contentAlignment = Alignment.Center,
      ) {
        Box(Modifier.fillMaxWidth().height(1.dp).background(Islands.separator))
      }
    }
    shown?.let {
      KeymapTree(
        it,
        keymaps,
        placeOf,
        filter,
        { filter = it },
        conflicts,
        onlyConflicts,
        { showOnlyConflicts = it },
        lowRoom,
        Modifier.fillMaxWidth().weight(1f),
      )
    }
  }
}

/**
 * `KeymapSelector`: the combo box, the gear and what the keymap is based on. While a name is typed
 * (`EditableSchemesCombo.startEdit`) its field takes the combo box's place, and a hint or what is
 * wrong with the name the rest of the row.
 */
@Composable
private fun KeymapSelector(keymaps: KeymapSchemes) {
  val comboFocus = remember { FocusRequester() }
  var focusCombo by remember { mutableStateOf(false) }
  Row(verticalAlignment = Alignment.CenterVertically) {
    val edit = keymaps.nameEdit
    if (edit != null) KeymapNameField(keymaps, edit, onClosed = { focusCombo = true })
    else {
      KeymapComboBox(keymaps, Modifier.focusRequester(comboFocus))
      // Runs once the combo box is back.
      LaunchedEffect(Unit) {
        if (focusCombo) comboFocus.requestFocus()
        focusCombo = false
      }
      KeymapGear(keymaps)
    }
    val parent =
      keymaps.selected.takeIf { it.canModify }?.let(KeymapManager::parentOf)?.presentableName()
    val error = edit?.error
    BasicText(
      when {
        error != null -> error
        edit != null -> IdeateBundle.message("hint.scheme.editing")
        parent != null -> IdeateBundle.message("based.on.keymap.label", parent)
        else -> ""
      },
      Modifier.padding(
        start = if (edit == null) KeymapPageLook.infoStart else KeymapPageLook.hintStart,
      ),
      style =
        LocalClientFonts.current.label(
          if (error != null) KeymapPageLook.errorColor else Islands.textSecondary,
        ),
      // The error is 338 wide; on a phone it goes on in a second line.
      maxLines = 2,
      overflow = TextOverflow.Ellipsis,
    )
  }
}

/**
 * `EditableSchemesCombo`'s name field. Enter, or the focus going elsewhere, takes the name; Escape
 * leaves everything as it was. With a name that can't be used it stays open.
 */
@Composable
private fun KeymapNameField(
  keymaps: KeymapSchemes,
  edit: KeymapSchemes.NameEdit,
  onClosed: () -> Unit,
) {
  val focus = remember { FocusRequester() }
  var hadFocus by remember { mutableStateOf(false) }
  val currentOnClosed by rememberUpdatedState(onClosed)
  LaunchedEffect(Unit) { focus.requestFocus() }
  // Another Settings page takes the field away, and with it the focus.
  DisposableEffect(edit) {
    onDispose {
      if (keymaps.nameEdit === edit && !keymaps.finishNameEdit()) keymaps.cancelNameEdit()
    }
  }
  fun close(done: Boolean) {
    if (done) currentOnClosed()
  }
  TextField(
    edit.text,
    { edit.text = it },
    Modifier.padding(KeymapPageLook.comboInset)
      .width(KeymapPageLook.comboWidth)
      .focusRequester(focus)
      .onFocusChanged {
        if (hadFocus && !it.isFocused) keymaps.finishNameEdit()
        hadFocus = it.isFocused
      }
      .onPreviewKeyEvent { event ->
        val enter = event.key == Key.Enter || event.key == Key.NumPadEnter
        val escape = event.key == Key.Escape
        if (event.type == KeyEventType.KeyDown) {
          if (enter) close(keymaps.finishNameEdit())
          if (escape) {
            keymaps.cancelNameEdit()
            close(true)
          }
        }
        // Taken, so that they aren't the Settings window's OK and Cancel.
        enter || escape
      },
    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
    keyboardActions = KeyboardActions(onDone = { close(keymaps.finishNameEdit()) }),
  )
}

/** `ShowSchemesActionsListAction` with `AbstractSchemeActions.getActions`. */
@Composable
private fun KeymapGear(keymaps: KeymapSchemes) {
  var open by remember { mutableStateOf(false) }
  var deleting by remember { mutableStateOf(false) }
  Box(
    Modifier.padding(start = KeymapPageLook.gearStart, end = KeymapPageLook.toolbarButtonInset),
    contentAlignment = Alignment.Center,
  ) {
    IconButton(
      "expui/general/settings.svg",
      IdeateBundle.message("show.scheme.actions"),
      { open = true },
      size = KeymapPageLook.toolbarButton,
      selected = open,
    )
    LocalIcons.current.painter("expui/general/dropdown.svg")?.let {
      Image(it, null, Modifier.size(16.dp))
    }
    if (open) {
      val actions = remember {
        buildList {
          add(PopupRow(null, IdeateBundle.message("scheme.copy")) to keymaps::startDuplicate)
          if (keymaps.selected.canModify) {
            add(PopupRow(null, IdeateBundle.message("scheme.rename")) to keymaps::startRename)
            val reset = IdeateBundle.message("scheme.reset")
            add(
              PopupRow(null, reset, enabled = keymaps.canRestoreDefaults) to
                keymaps::restoreDefaults,
            )
            add(PopupRow(null, IdeateBundle.message("scheme.delete")) to { deleting = true })
          }
        }
      }
      val list = remember {
        PopupList(actions.map { it.first }, listPopup = true).also { it.selected = 0 }
      }
      AppPopup(DropDownPosition(beside = false), onDismissRequest = { open = false }) {
        ClientListPopupView(
          list,
          onChoose = { row ->
            open = false
            actions.first { it.first === row }.second()
          },
          onCancel = { open = false },
        )
      }
    }
  }
  if (deleting) {
    val close = { deleting = false }
    val scheme = IdeateBundle.message("scheme.type.name")
    MessageDialog(
      IdeateBundle.message("dialog.title.delete.0", scheme),
      IdeateBundle.message(
        "message.do.you.want.to.delete.0.1",
        keymaps.selected.name,
        scheme.lowercase(),
      ),
      MessageKind.QUESTION,
      listOf(
        DialogAction(IdeateBundle.message("button.delete")) {
          close()
          keymaps.delete()
        },
        DialogAction(IdeateBundle.message("dialog.cancel"), onClick = close),
      ),
      onCancel = close,
    )
  }
}

/** `KeymapSelector`'s combo box. */
@Composable
private fun KeymapComboBox(keymaps: KeymapSchemes, modifier: Modifier) {
  val icons = LocalIcons.current
  val interaction = remember { MutableInteractionSource() }
  val focused by interaction.collectIsFocusedAsState()
  var open by remember { mutableStateOf(false) }
  Box(Modifier.padding(KeymapPageLook.comboInset)) {
    Row(
      Modifier.size(KeymapPageLook.comboWidth, KeymapPageLook.comboHeight.withLargerText())
        .fieldFrame(focused = open || focused)
        .padding(1.dp)
        .background(Islands.color("ComboBox.nonEditableBackground"), RoundedCornerShape(3.dp))
        .then(modifier)
        .clickable(interaction, indication = null) { open = true }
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
  filter: KeymapFilter?,
  onFilter: (KeymapFilter?) -> Unit,
  conflicts: List<SystemShortcuts.Conflict>,
  onlyConflicts: Boolean,
  onOnlyConflicts: (Boolean) -> Unit,
  lowRoom: Boolean,
  modifier: Modifier,
) {
  val keymap = keymaps.selected
  // By key, not by id: another keymap can have other rows.
  // `TreeExpansionMonitor`: a search starts unfolded, and after it the folding from before is back.
  val whole = remember { mutableStateOf(emptySet<String>()) }
  val found = remember(rows.filter, rows.onlyConflicts) { mutableStateOf(rows.groupKeys()) }
  var expanded by if (rows.filter == null && !rows.onlyConflicts) whole else found
  var selected by remember { mutableStateOf(rows.keys.firstOrNull()) }
  val modifiedColor = Islands.treeModifiedItem.toArgb().toLong() and 0xFFFFFFFF
  val nodes =
    remember(rows, keymap, modifiedColor) {
      val customized = rows.customized(keymap)
      rows.nodes.associate { node ->
        fun coloured() =
          node.fragments.map { if (it.secondary) it else it.copy(foreground = modifiedColor) }
        node.id to if (node.id in customized) node.copy(fragments = coloured()) else node
      }
    }
  val tree =
    remember(rows, nodes, expanded, selected) {
      ProjectTree(
        // The selected row has the selection's own text colour.
        nodes.mapValues { (id, node) -> if (rows.keys[id] == selected) rows.nodes[id] else node },
        rows.keys.indices.filterTo(HashSet()) { rows.keys[it] in expanded },
        // A search that left the selected row out selects the first one.
        rows.keys.indexOf(selected).takeIf { it >= 0 } ?: 0.takeIf { rows.keys.isNotEmpty() },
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
  /** `ActionsTree.selectAction`: where the action is first, with its groups unfolded. */
  fun select(actionId: String) {
    val node = rows.nodes.getOrNull(rows.actionIds.indexOf(actionId)) ?: return
    expanded =
      expanded + generateSequence(node.parentId) { rows.nodes[it].parentId }.map { rows.keys[it] }
    selected = rows.keys[node.id]
  }
  val selectedAction = tree.selected?.let(rows.actionIds::get)
  fun expandAll() {
    expanded = rows.groupKeys()
  }
  fun collapseAll() {
    // The selection goes to the group that stays visible, as TreeUtil.collapseAll moves it.
    var top = tree.selected?.let(rows.nodes::get)
    while (top?.parentId != null) top = rows.nodes[top.parentId]
    top?.let { selected = rows.keys[it.id] }
    expanded = emptySet()
  }
  var editing by remember { mutableStateOf<EditShortcuts?>(null) }
  // The action the shortcut dialog is open for.
  var adding by remember { mutableStateOf<String?>(null) }
  var addingMouse by remember { mutableStateOf(false) }
  // The shortcut it starts with, from the warning's link.
  var conflicting by remember { mutableStateOf<KeymapShortcut?>(null) }
  var abbreviating by remember { mutableStateOf<String?>(null) }
  fun menuOf(actionId: String) =
    keymapRowMenu(
      keymaps,
      actionId,
      onAdd = { adding = actionId },
      onAddMouse = {
        addingMouse = true
        adding = actionId
      },
      onAddAbbreviation = { abbreviating = actionId },
    )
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
        hasRows = rows.nodes.isNotEmpty(),
        canEdit = selectedAction != null,
        onExpandAll = ::expandAll,
        onCollapseAll = ::collapseAll,
        onEdit = { selectedAction?.let { editing = EditShortcuts(it, places.pointer) } },
        filter,
        onFilter,
        onlyConflicts.takeIf { conflicts.isNotEmpty() },
        {
          // TreeUtil.collapseAll; showing only the conflicts starts unfolded.
          if (!it) whole.value = emptySet()
          onOnlyConflicts(it)
        },
      )
      // DarculaScrollPaneBorder's line around the tree.
      BoxWithConstraints(
        Modifier.fillMaxWidth().weight(1f).border(1.dp, Islands.separator).padding(1.dp),
      ) {
        if (rows.nodes.isEmpty() && rows.filter != null)
          // StatusText: at a third of the height.
          BasicText(
            IdeateBundle.message("popup.list.empty.text"),
            Modifier.align(Alignment.TopCenter).padding(top = maxHeight / 3),
            style = LocalClientFonts.current.label(Islands.textDisabled),
          )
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
              if (event.type != KeyEventType.KeyDown) false
              else if (enter && selectedAction != null) {
                editing = EditShortcuts(selectedAction, places.underRow)
                true
              } else {
                // The toolbar's two actions have their own keys, e.g. ⌘+ and ⌘-.
                val actions = keyStrokeOf(event)?.let(KeymapShortcuts::actionIdsFor).orEmpty()
                if ("ExpandAll" in actions) expandAll()
                if ("CollapseAll" in actions) collapseAll()
                "ExpandAll" in actions || "CollapseAll" in actions
              }
            },
          onDoubleClick = { node ->
            rows.actionIds[node.id]?.let { editing = EditShortcuts(it, places.pointer) }
          },
          onLink = { node ->
            rows.actionIds[node.id]?.let(KeymapShortcuts::boundTo)?.let(::select)
          },
          onRowPlaced = { row, rendererX ->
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
            selectedAction?.let(::menuOf).orEmpty()
          },
          rowEnd = { node, rendererWidth ->
            val ofRow = rows.actionIds[node.id]?.let(shortcuts::get).orEmpty()
            val abbreviations =
              rows.actionIds[node.id]?.let(AbbreviationManager::abbreviationsOf).orEmpty()
            if (ofRow.isNotEmpty() || abbreviations.isNotEmpty()) {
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
                  abbreviations = abbreviations,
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
      if (conflicts.isNotEmpty() && !lowRoom)
        SystemShortcutsWarning(
          // The actions the page has a name for first; the rest show their id, as in the client.
          conflicts
            .map { conflict ->
              val named = conflict.actionIds.firstOrNull { placeOf(it) != null }
              conflict.system to (named ?: conflict.actionIds.first())
            }
            .sortedBy { (_, actionId) -> placeOf(actionId) == null },
          nameOf = { placeOf(it)?.name ?: it },
          onAction = { system, actionId ->
            if (allowsKeyboardShortcut(actionId)) {
              conflicting = shortcuts[actionId].orEmpty().firstOrNull(system::isIn)
              adding = actionId
            }
          },
          onMore = { onOnlyConflicts(true) },
        )
    }
    editing?.let { edit ->
      EditShortcutsPopup(
        remember(edit) { menuOf(edit.actionId) },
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
      assignTo = { shortcut, removeConflicts, alsoRemove ->
        keymaps.edit { edited ->
          alsoRemove
            .fold(edited) { changed, other -> changed.withoutShortcut(actionId, other) }
            .withAssigned(actionId, shortcut, removeConflicts)
        }
      },
      withSystemShortcuts = true,
      mouse = addingMouse,
      initial = conflicting,
      onClose = {
        adding = null
        addingMouse = false
        conflicting = null
      },
    )
  }
  abbreviating?.let { actionId ->
    InputDialog(
      IdeateBundle.message("dialog.title.abbreviation"),
      IdeateBundle.message("label.enter.new.abbreviation"),
      onCancel = { abbreviating = null },
    ) {
      abbreviating = null
      AbbreviationManager.register(it, actionId)
    }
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

/**
 * `KeymapPanel.fillConflictsPanel`: up to three actions whose shortcut macOS uses itself, as links
 * to their shortcut dialog, and a link to all of them. The client cuts a long line off; here it
 * goes on in the next (docs/deviations.md, D45).
 */
@Composable
private fun SystemShortcutsWarning(
  conflicts: List<Pair<SystemShortcut, String>>,
  nameOf: (actionId: String) -> String,
  onAction: (SystemShortcut, actionId: String) -> Unit,
  onMore: () -> Unit,
) {
  val currentOnAction by rememberUpdatedState(onAction)
  val currentOnMore by rememberUpdatedState(onMore)
  val linkStyle = TextLinkStyles(SpanStyle(Islands.link))
  val named = conflicts.take(KeymapPageLook.NAMED_CONFLICTS)
  val more = conflicts.size - named.size
  // Where the links go in the bundle's sentence.
  val message =
    if (more > 0) IdeateBundle.message("macos.shortcut.conflict.many", "\u0000", "\u0001")
    else IdeateBundle.message("macos.shortcut.conflict.few", "\u0000")
  Row(Modifier.padding(vertical = KeymapPageLook.warningPadding)) {
    LocalIcons.current.painter("expui/status/warning.svg")?.let {
      Image(it, null, Modifier.size(16.dp))
    }
    BasicText(
      buildAnnotatedString {
        fun link(text: String, onClick: () -> Unit) =
          withLink(LinkAnnotation.Clickable(text, linkStyle) { onClick() }) { append(text) }
        for (letter in message) when (letter) {
          '\u0000' ->
            named.forEachIndexed { index, (system, actionId) ->
              if (index > 0) append(", ")
              link(nameOf(actionId)) { currentOnAction(system, actionId) }
            }
          '\u0001' ->
            link(IdeateBundle.message("more.shortcuts.link.text.with.count", more)) {
              currentOnMore()
            }
          else -> append(letter)
        }
        append("\n")
        append(IdeateBundle.message("assign.custom.shortcuts.or.change.the.macos.system.settings"))
      },
      Modifier.padding(start = KeymapPageLook.warningGap),
      style = LocalClientFonts.current.label().copy(lineHeight = KeymapPageLook.warningLine),
    )
  }
}

/** Expand All, Collapse All and Edit Shortcut; from the middle on, the search. */
@Composable
private fun KeymapToolbar(
  hasRows: Boolean,
  canEdit: Boolean,
  onExpandAll: () -> Unit,
  onCollapseAll: () -> Unit,
  onEdit: () -> Unit,
  filter: KeymapFilter?,
  onFilter: (KeymapFilter?) -> Unit,
  /** Null without conflicts with macOS's shortcuts: no button then. */
  onlyConflicts: Boolean?,
  onOnlyConflicts: (Boolean) -> Unit,
) {
  Row(
    Modifier.fillMaxWidth().height(KeymapPageLook.toolbarHeight.withLargerText()),
    verticalAlignment = Alignment.CenterVertically,
  ) {
    Row(
      Modifier.weight(1f).padding(horizontal = KeymapPageLook.toolbarInset),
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
        hasRows,
        onClick = onExpandAll,
      )
      Button(
        "expui/general/collapseAll.svg",
        IdeateBundle.message("tree.collapse.all"),
        hasRows,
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
      if (onlyConflicts != null)
        IconButton(
          "expui/status/warningOutline.svg",
          IdeateBundle.message("keymap.show.system.conflicts"),
          onClick = { onOnlyConflicts(!onlyConflicts) },
          Modifier.padding(horizontal = KeymapPageLook.toolbarButtonInset),
          size = KeymapPageLook.toolbarButton,
          selected = onlyConflicts,
        )
      Spacer(Modifier.weight(1f))
    }
    KeymapSearch(filter, onFilter, Modifier.weight(1f))
  }
}

/** `KeymapPanel`'s `FilterComponent` with Find Actions by Shortcut and Clear Filtering. */
@Composable
private fun KeymapSearch(
  filter: KeymapFilter?,
  onFilter: (KeymapFilter?) -> Unit,
  modifier: Modifier,
) {
  var typed by remember { mutableStateOf("") }
  var finding by remember { mutableStateOf(false) }
  val byShortcut = filter as? KeymapFilter.Shortcut
  Row(modifier, verticalAlignment = Alignment.CenterVertically) {
    Box(Modifier.weight(1f).padding(3.dp)) {
      SearchTextField(
        typed,
        { typed = it },
        Modifier.onPreviewKeyEvent { event ->
          // Taken, so that it isn't the dialog's OK.
          (event.key == Key.Enter || event.key == Key.NumPadEnter).also {
            if (it && event.type == KeyEventType.KeyDown) searches.add(typed)
          }
        },
        history = searches,
      )
    }
    // Typing ends the shortcut's filter.
    LaunchedEffect(typed) {
      val text = KeymapTextFilter(typed)
      if (text.isEmpty && filter !is KeymapFilter.Text) return@LaunchedEffect
      delay(FILTER_DELAY_MS)
      onFilter(if (text.isEmpty) null else KeymapFilter.Text(text))
    }
    Spacer(Modifier.width(KeymapPageLook.toolbarInset))
    var findButton by remember { mutableStateOf<IntRect?>(null) }
    Box {
      IconButton(
        "expui/actions/shortcutFilter.svg",
        IdeateBundle.message("filter.shortcut.action.text"),
        onClick = {
          typed = ""
          if (byShortcut == null) onFilter(null)
          finding = true
        },
        Modifier.padding(horizontal = KeymapPageLook.toolbarButtonInset)
          .onGloballyPositioned { findButton = it.boundsInWindow().roundToIntRect() }
          .liveBadge(byShortcut != null),
        size = KeymapPageLook.toolbarButton,
      )
      if (finding)
        FindShortcutPopup(
          byShortcut?.shortcut,
          findButton,
          onShortcut = { onFilter(it?.let(KeymapFilter::Shortcut)) },
          onClose = { finding = false },
        )
    }
    // An empty place while there is nothing to clear.
    if (byShortcut == null)
      Spacer(Modifier.width(KeymapPageLook.toolbarButton + KeymapPageLook.toolbarButtonInset * 2))
    else
      IconButton(
        "expui/general/close.svg",
        IdeateBundle.message("filter.clear.action.text"),
        onClick = { onFilter(null) },
        Modifier.padding(horizontal = KeymapPageLook.toolbarButtonInset),
        size = KeymapPageLook.toolbarButton,
      )
    Spacer(Modifier.width(KeymapPageLook.toolbarInset))
  }
}

/** `FilterComponent("KEYMAP", 5)`'s history. */
private val searches = SearchHistory()

/** `FilterComponent.onChange` waits 100 ms, `KeymapPanel`'s own filter 300. */
private const val FILTER_DELAY_MS = 400L

/**
 * `ShortcutFilteringPanel`: every change is a new filter at once. All keys are strokes here, so
 * Escape closes it only when pressed twice.
 */
@Composable
private fun FindShortcutPopup(
  initial: KeymapShortcut?,
  /** The button that opened it, px in the window. */
  button: IntRect?,
  onShortcut: (KeymapShortcut?) -> Unit,
  onClose: () -> Unit,
) {
  val input = remember { KeyboardShortcutInput(initial) }
  val currentShortcut by rememberUpdatedState(onShortcut)
  LaunchedEffect(Unit) {
    snapshotFlow { input.shortcut }.drop(1).collect { currentShortcut(it) }
  }
  val firstFocus = remember { FocusRequester() }
  val secondFocus = remember { FocusRequester() }
  var escapePressed by remember { mutableStateOf(false) }
  val place =
    with(LocalDensity.current) {
      val below = KeymapPageLook.findBelow.roundToPx()
      PopupPlacement(IntOffset(-KeymapPageLook.findLeft.roundToPx(), below), below, button = button)
    }
  AppPopup(place, onDismissRequest = onClose) {
    LaunchedEffect(input.secondEnabled) {
      (if (input.secondEnabled && input.first != null) secondFocus else firstFocus).requestFocus()
    }
    Column(
      Modifier.width(KeymapPageLook.findWidth)
        .popupContainer(8.dp)
        .clip(RoundedCornerShape(8.dp))
        .onPreviewKeyEvent { event ->
          if (event.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
          val escape = event.key == Key.Escape
          (escape && escapePressed).also {
            escapePressed = escape
            if (it) onClose()
          }
        },
      horizontalAlignment = Alignment.CenterHorizontally,
    ) {
      BasicText(
        IdeateBundle.message("filter.settings.popup.title"),
        Modifier.height(39.dp).padding(top = 12.dp),
        style = LocalClientFonts.current.label().copy(fontWeight = FontWeight.SemiBold),
        maxLines = 1,
      )
      Column(
        Modifier.padding(horizontal = 1.dp)
          .padding(bottom = if (input.secondEnabled) 1.dp else 0.dp)
          .background(Islands.color("Panel.background"))
          .padding(horizontal = 3.dp, vertical = 4.dp)
          // The gap above the mouse area.
          .padding(bottom = if (input.secondEnabled) 0.dp else 3.dp),
        verticalArrangement = Arrangement.spacedBy(2.dp),
      ) {
        ShortcutTextField(
          input.mouse?.text()
            ?: input.gesture?.let(::gestureText)
            ?: input.first?.let(::textOf).orEmpty(),
          hasStroke = input.first != null,
          onStroke = {
            input.firstPressed(it)
            if (input.secondEnabled) secondFocus.requestFocus()
          },
          firstFocus,
          Modifier.fillMaxWidth().padding(3.dp),
          onKeyEvent = { event -> gestureKeyEventOf(event)?.let(input::modifierEvent) },
          focusKeys = false,
          searchIcon = true,
        )
        CheckboxRow(
          IdeateBundle.message("filter.enable.second.stroke.checkbox"),
          input.secondEnabled,
          onCheckedChange = input::enableSecond,
        )
        if (input.secondEnabled)
          ShortcutTextField(
            input.second?.let(::textOf).orEmpty(),
            hasStroke = input.second != null,
            onStroke = input::secondPressed,
            secondFocus,
            Modifier.fillMaxWidth().padding(3.dp),
            focusKeys = false,
            searchIcon = true,
          )
      }
      if (!input.secondEnabled) MouseArea(input::mousePressed)
    }
  }
}

/** `ShortcutFilteringPanel`'s `MouseShortcutPanel`: a click or a turn of the wheel to look for. */
@Composable
private fun MouseArea(onStroke: (MouseStroke) -> Unit) {
  Column(
    Modifier.padding(start = 1.dp, end = 1.dp, bottom = 1.dp)
      .fillMaxWidth()
      .background(Islands.mouseShortcutBackground)
      .recordsMouseStrokes(doubleClick = true, onStroke),
  ) {
    Box(Modifier.fillMaxWidth().height(1.dp).background(Islands.separator))
    Row(
      Modifier.height(44.dp).padding(horizontal = 3.dp),
      Arrangement.spacedBy(4.dp),
      Alignment.CenterVertically,
    ) {
      LocalIcons.current.painter("general/mouse.svg")?.let {
        Image(it, null, Modifier.size(16.dp))
      }
      BasicText(
        IdeateBundle.message("filter.mouse.pad.label"),
        style = LocalClientFonts.current.label().copy(color = Islands.textSecondary),
      )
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
