package io.github.safeuq.ideate.client.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.BiasAlignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isCtrlPressed
import androidx.compose.ui.input.key.isMetaPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.key.utf16CodePoint
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.layout
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.offset
import androidx.compose.ui.window.PopupPositionProvider
import com.jetbrains.rd.ide.model.KeyStrokeModel
import io.github.safeuq.ideate.client.IdeateBundle
import io.github.safeuq.ideate.client.session.FileStructureAction
import io.github.safeuq.ideate.client.session.FileStructureModel
import io.github.safeuq.ideate.client.session.FileStructurePopupState
import io.github.safeuq.ideate.client.session.FileStructureRow
import io.github.safeuq.ideate.client.session.FileStructureState
import io.github.safeuq.ideate.client.session.KeyStrokes
import io.github.safeuq.ideate.client.session.ProjectTree
import io.github.safeuq.ideate.client.session.TextFragment
import io.github.safeuq.ideate.client.session.TreeNode
import io.github.safeuq.ideate.client.ui.component.AppPopup
import io.github.safeuq.ideate.client.ui.component.CheckboxRow
import io.github.safeuq.ideate.client.ui.component.LocalPopupHost
import io.github.safeuq.ideate.client.ui.component.Menu
import io.github.safeuq.ideate.client.ui.component.PopupFrame
import io.github.safeuq.ideate.client.ui.component.SpinningProgress
import io.github.safeuq.ideate.client.ui.component.keep
import io.github.safeuq.ideate.client.ui.component.popupContainer
import io.github.safeuq.ideate.client.ui.keymap.KeyStrokeText
import io.github.safeuq.ideate.client.ui.keymap.KeymapShortcuts
import io.github.safeuq.ideate.client.ui.keymap.keyStrokeOf
import io.github.safeuq.ideate.client.ui.theme.Islands
import io.github.safeuq.ideate.client.ui.theme.LocalClientFonts
import io.github.safeuq.ideate.client.ui.theme.label
import io.github.safeuq.ideate.client.ui.theme.uiFontSize
import io.github.safeuq.ideate.client.ui.theme.withLargerText
import kotlin.math.roundToInt

/**
 * IntelliJ's File Structure popup (`FileStructurePopup.show`, ⌘F12) in the middle of the window;
 * sizes in docs/plans/structure-views.md. [change] runs a key or click on the model.
 */
@Composable
internal fun FileStructurePopup(
  state: FileStructureState,
  fileName: String,
  change: ((FileStructureModel) -> Unit) -> Unit,
  onNavigate: (elementId: Int) -> Unit,
  onClose: () -> Unit,
) {
  val stored = FileStructurePopupState.size
  AppPopup(
    CenteredInWindow,
    onDismissRequest = onClose,
    frame =
      PopupFrame(
        pinned = false,
        titleHeight = FileStructureLook.titleHeight.withLargerText(),
        minimum = FileStructureLook.minimum,
        size = stored?.let { DpSize(it.width.dp, it.height.dp) } ?: FileStructureLook.size,
        movable = true,
        onResized = {
          FileStructurePopupState.resized(
            FileStructurePopupState.Size(it.width.value.roundToInt(), it.height.value.roundToInt()),
          )
        },
      ),
  ) {
    FileStructureContent(state, fileName, change, onNavigate)
  }
}

@Composable
internal fun FileStructureContent(
  state: FileStructureState,
  fileName: String,
  change: ((FileStructureModel) -> Unit) -> Unit,
  onNavigate: (elementId: Int) -> Unit,
) {
  val fonts = LocalClientFonts.current
  val treeFocus = remember { FocusRequester() }
  // Again when the rows come: the tree isn't there while the popup loads.
  // Not from the search's field, which has the keyboard while no row matches.
  val search = remember { PopupSpeedSearch(treeFocus::requestFocus) }
  LaunchedEffect(state.rows.isEmpty()) {
    if (!search.takesFocus) runCatching { treeFocus.requestFocus() }
  }
  // The desktop's frame gives the size; inside the window it's IntelliJ's, less where that's small.
  val isFramed = LocalPopupHost.current.framesPopups
  Box(
    (if (isFramed) Modifier.fillMaxSize() else Modifier.padding(16.dp).size(FileStructureLook.size))
      .popupContainer(FileStructureLook.radius)
      .onPreviewKeyEvent { event ->
        if (event.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
        val isDone =
          search.onKey(event, state.searchPrefix, clear = { change { it.search("") } }) ||
            onKey(event, state, change, onNavigate)
        // The tree's own keys need the focus there.
        if (!isDone && event.key in TREE_KEYS) search.close()
        isDone
      },
  ) {
    Column(Modifier.fillMaxSize()) {
      PopupTitleRow(
        search,
        PaddingValues(horizontal = 10.dp),
        Modifier.fillMaxWidth().height(FileStructureLook.titleHeight.withLargerText()),
        isCentred = true,
      ) {
        BasicText(
          fileName,
          style = fonts.label().copy(fontWeight = FontWeight.Bold),
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
        )
      }
      Toolbar(state, change)
      Box(Modifier.fillMaxWidth().height(1.dp).background(FileStructureLook.line))
      Box(Modifier.fillMaxWidth().weight(1f).focusRequester(treeFocus).focusGroup()) {
        if (state.rows.isEmpty())
          BasicText(
            emptyText(state),
            Modifier.align(BiasAlignment(0f, -1f / 3)),
            style = fonts.label(Islands.textSecondary),
          )
        // Also without rows: the tree keeps the keys while nothing matches.
        ProjectTreeView(
          tree = remember(state) { projectTree(state) },
          onToggle = { node -> change { it.toggleExpanded(node.id) } },
          onSelect = { node -> change { it.select(node.id) } },
          onOpen = { node -> onNavigate(node.id) },
          modifier = Modifier.fillMaxSize().withoutToolWindowBorder(),
          opensParents = true,
          onClick = { node -> onNavigate(node.id) },
        )
      }
      Box(Modifier.fillMaxWidth().height(1.dp).background(FileStructureLook.line))
    }
    PopupSpeedSearchField(
      search,
      state.searchPrefix,
      hasMatch = state.rows.any { it.matches.isNotEmpty() },
      onText = { text -> if (startsSearch(text)) change { it.search(text) } },
      onEnter = { state.selectedId?.let(onNavigate) },
    )
  }
}

/** `Islands.treeChevronInset` counts a tool window's border of 1; the popup's tree has none. */
private fun Modifier.withoutToolWindowBorder() = layout { measurable, constraints ->
  val border = 1.dp.roundToPx()
  val placeable = measurable.measure(constraints.offset(horizontal = border))
  layout(constraints.maxWidth, placeable.height) { placeable.place(-border, 0) }
}

/** `updateActions`' check boxes, `createUpdatePendingIndicator` and `createSettingsButton`. */
@Composable
private fun Toolbar(state: FileStructureState, change: ((FileStructureModel) -> Unit) -> Unit) {
  val boxes = state.actions.filter { (action, _) -> action.isCheckBox }
  val columns = if (boxes.isNotEmpty() && boxes.size % 4 == 0) boxes.size / 2 else 3
  Row(
    Modifier.fillMaxWidth()
      .heightIn(min = FileStructureLook.toolbarHeight.withLargerText())
      .background(Islands.color("Popup.Toolbar.background"))
      .padding(start = 10.dp),
    verticalAlignment = Alignment.CenterVertically,
  ) {
    // Narrower than the boxes (a phone): they scroll sideways, where IntelliJ cuts them off.
    Box(Modifier.weight(1f).horizontalScroll(rememberScrollState())) {
      CheckBoxGrid(columns) {
        for ((action, isChecked) in boxes) CheckboxRow(
          boxText(action),
          isChecked,
          Modifier.focusProperties { canFocus = false },
          fontSize = uiFontSize - 2,
        ) {
          change { it.toggle(action) }
        }
      }
    }
    if (state.isUpdatePending) SpinningProgress(16.dp)
    Settings(state, change)
  }
}

/** `GridLayout(0, columns, 10, 0)`: every cell as wide as the widest and as high as the highest. */
@Composable
private fun CheckBoxGrid(columns: Int, content: @Composable () -> Unit) =
  Layout(content) { measurables, _ ->
    val placeables = measurables.map { it.measure(Constraints()) }
    val width = placeables.maxOfOrNull { it.width } ?: 0
    val height = placeables.maxOfOrNull { it.height } ?: 0
    val gap = 10.dp.roundToPx()
    val rows = (placeables.size + columns - 1) / columns
    layout(minOf(columns, placeables.size) * (width + gap), rows * height) {
      placeables.forEachIndexed { index, placeable ->
        placeable.place(index % columns * (width + gap), index / columns * height)
      }
    }
  }

@Composable
private fun Settings(state: FileStructureState, change: ((FileStructureModel) -> Unit) -> Unit) {
  var isMenuOpen by remember { mutableStateOf(false) }
  Box {
    Box(
      Modifier.size(width = 24.dp, height = FileStructureLook.toolbarHeight.withLargerText())
        .focusProperties { canFocus = false }
        .clickable(interactionSource = null, indication = null) { isMenuOpen = true },
      contentAlignment = Alignment.Center,
    ) {
      LocalIcons.current.painter("expui/general/settings.svg")?.let {
        Image(it, IdeateBundle.message("file.structure.settings"), Modifier.size(16.dp))
      }
    }
    if (isMenuOpen)
      AppPopup(DropDownPosition(beside = false), onDismissRequest = { isMenuOpen = false }) {
        Menu({ settingsMenu(state, change) }, close = { isMenuOpen = false })
      }
  }
}

private fun settingsMenu(
  state: FileStructureState,
  change: ((FileStructureModel) -> Unit) -> Unit,
): List<MenuEntry> {
  val sorters =
    state.actions
      .filter { (action, _) -> !action.isCheckBox }
      .map { (action, isOn) ->
        MenuItem(action.text, checked = isOn) { change { it.toggle(action) } }
      }
  val narrowDown =
    MenuItem(IdeateBundle.message("file.structure.narrow.down"), checked = state.isNarrowDown) {
      FileStructurePopupState.setNarrowDown(!state.isNarrowDown)
      change { it.toggleNarrowDown() }
    }
  return if (sorters.isEmpty()) listOf(narrowDown) else sorters + MenuSeparator + narrowDown
}

/**
 * `SpeedSearchBase.SearchPopup`: what was typed, over the popup's top left corner. [content] draws
 * the text in the style it is given, for a field with a caret.
 */
@Composable
internal fun SpeedSearchField(
  prefix: String,
  hasMatch: Boolean,
  modifier: Modifier = Modifier,
  content: @Composable (TextStyle) -> Unit = { style ->
    BasicText(prefix, style = style, maxLines = 1)
  },
) {
  val fonts = LocalClientFonts.current
  Row(
    modifier
      .height(30.dp.withLargerText())
      .background(Islands.color("SpeedSearch.background"))
      .border(1.dp, Islands.color("SpeedSearch.borderColor"))
      .padding(start = 9.dp, end = 17.dp),
    verticalAlignment = Alignment.CenterVertically,
  ) {
    LocalIcons.current.painter("expui/general/search.svg")?.let {
      Image(it, null, Modifier.size(16.dp))
    }
    Box(Modifier.padding(start = 10.dp).widthIn(min = 43.dp)) {
      content(
        fonts.label(
          Islands.color(if (hasMatch) "SpeedSearch.foreground" else "SpeedSearch.errorForeground"),
        ),
      )
    }
  }
}

/**
 * The popup's keys before the tree's: `SpeedSearchBase.SearchField.processKeyEvent`, the check
 * boxes' shortcuts and `NavigateSelectedElementAction` (Enter and F4).
 */
private fun onKey(
  event: KeyEvent,
  state: FileStructureState,
  change: ((FileStructureModel) -> Unit) -> Unit,
  onNavigate: (elementId: Int) -> Unit,
): Boolean {
  val stroke = keyStrokeOf(event)
  val box =
    state.actions.firstOrNull { (action, _) ->
      shortcutOf(action)?.let { KeyStrokeText.same(it, stroke) } == true
    }
  if (box != null) {
    change { it.toggle(box.first) }
    return true
  }
  val isSearching = state.searchPrefix.isNotEmpty()
  when (event.key) {
    Key.Enter,
    Key.NumPadEnter,
    Key.F4 -> state.selectedId?.let(onNavigate)
    Key.Escape -> if (isSearching) change { it.search("") } else return false
    Key.Backspace -> change { it.search(it.searchPrefix.dropLast(1)) }
    Key.DirectionUp -> if (isSearching) change { it.selectNextMatch(-1) } else return false
    Key.DirectionDown -> if (isSearching) change { it.selectNextMatch(1) } else return false
    Key.MoveHome -> if (isSearching) change { it.selectFirstMatch() } else return false
    Key.MoveEnd -> if (isSearching) change { it.selectLastMatch() } else return false
    // They close the field and then work in the tree.
    Key.DirectionLeft,
    Key.DirectionRight,
    Key.PageUp,
    Key.PageDown -> {
      if (isSearching) change { it.search("") }
      return false
    }
    else -> {
      val typed = event.utf16CodePoint
      if (typed < ' '.code || typed == 127 || typed == 0xFFFF) return false
      if (event.isCtrlPressed || event.isMetaPressed) return false
      val character = typed.toChar()
      // A search starts with a letter, a digit or a punctuation mark, not with a space.
      if (!isSearching && !character.isLetterOrDigit() && character !in PUNCTUATION_MARKS)
        return false
      change { it.search(it.searchPrefix + character) }
    }
  }
  return true
}

private val TREE_KEYS =
  setOf(
    Key.DirectionUp,
    Key.DirectionDown,
    Key.DirectionLeft,
    Key.DirectionRight,
    Key.PageUp,
    Key.PageDown,
    Key.MoveHome,
    Key.MoveEnd,
  )

/** `SpeedSearch.PUNCTUATION_MARKS` without its space. */
internal const val PUNCTUATION_MARKS = "*_-+\"'/.#$>:,;?!@%^&"

private fun boxText(action: FileStructureAction): String {
  val shortcut = shortcutOf(action)?.let { KeyStrokes.text(it, IS_MAC) } ?: return action.text
  return "${action.text} ($shortcut)"
}

/** `extractShortcutFor`: the keymap's shortcut of its action, else the backend's own. */
private fun shortcutOf(action: FileStructureAction): KeyStrokeModel? =
  if (action.actionIdForShortcut == null) action.shortcut
  else KeymapShortcuts.shortcutsOf(action.actionIdForShortcut).firstOrNull()?.firstKeyStroke

private fun emptyText(state: FileStructureState): String =
  when {
    state.searchPrefix.isNotEmpty() ->
      IdeateBundle.message("file.structure.not.found", state.searchPrefix)
    state.isUpdatePending -> IdeateBundle.message("structure.loading")
    else -> IdeateBundle.message("file.structure.empty")
  }

/** The rows as [ProjectTreeView] takes them; collapsed children aren't among [state]'s rows. */
private fun projectTree(state: FileStructureState): ProjectTree {
  val ids = state.rows.map { it.element.id }.toSet()
  val nodes =
    state.rows.mapIndexed { index, row ->
      val element = row.element
      TreeNode(
        id = element.id,
        parentId = element.parentId.takeIf { it in ids },
        fragments = fragments(row),
        iconPaths = row.iconPaths,
        hasChildren = row.hasChildren,
        isDirectory = row.hasChildren,
        path = null,
        sortKey = index,
      )
    }
  return ProjectTree(
    nodes.associateBy { it.id },
    state.rows.filter { it.isExpanded }.map { it.element.id }.toSet(),
    state.selectedId,
  )
}

/** The name with what was typed marked, then the grey location. */
private fun fragments(row: FileStructureRow): List<TextFragment> = buildList {
  val name = row.element.name
  var position = 0
  for (match in row.matches) {
    if (match.first > position) add(TextFragment(name.substring(position, match.first), 0, null))
    add(TextFragment(name.substring(match), 0, null, searchMatch = true))
    position = match.last + 1
  }
  if (position < name.length || name.isEmpty()) add(TextFragment(name.substring(position), 0, null))
  if (row.element.location.isNotEmpty())
    add(TextFragment(row.element.location, 0, null, secondary = true))
}

/** `showCenteredInCurrentWindow`: in the middle of the parent, which fills the window. */
internal object CenteredInWindow : PopupPositionProvider {
  override fun calculatePosition(
    anchorBounds: IntRect,
    windowSize: IntSize,
    layoutDirection: LayoutDirection,
    popupContentSize: IntSize,
  ): IntOffset =
    windowSize.keep(
      anchorBounds.center.x - popupContentSize.width / 2,
      anchorBounds.center.y - popupContentSize.height / 2,
      popupContentSize,
    )
}

private object FileStructureLook {
  val size = DpSize(540.dp, 539.dp)
  /** The content's least height; narrower than this the check boxes would be cut off. */
  val minimum = DpSize(540.dp, 83.dp)
  val titleHeight = 39.dp
  val toolbarHeight = 28.dp
  val radius = 8.dp
  val line
    get() = Islands.color("Popup.Toolbar.borderColor")
}
