package io.github.safeuq.ideate.client.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.scrollable
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.paddingFrom
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.selection.triStateToggleable
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isAltPressed
import androidx.compose.ui.input.key.isCtrlPressed
import androidx.compose.ui.input.key.isMetaPressed
import androidx.compose.ui.input.key.isShiftPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.PointerInputScope
import androidx.compose.ui.input.pointer.PointerType
import androidx.compose.ui.input.pointer.isCtrlPressed
import androidx.compose.ui.input.pointer.isMetaPressed
import androidx.compose.ui.input.pointer.isPrimaryPressed
import androidx.compose.ui.input.pointer.isShiftPressed
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.FirstBaseline
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.withLink
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import io.github.safeuq.ideate.client.IdeateBundle
import io.github.safeuq.ideate.client.session.ProjectTree
import io.github.safeuq.ideate.client.session.TreeNode
import io.github.safeuq.ideate.client.ui.keymap.KeymapShortcuts
import io.github.safeuq.ideate.client.ui.keymap.keyStrokeOf
import io.github.safeuq.ideate.client.ui.theme.Islands
import io.github.safeuq.ideate.client.ui.theme.LocalClientFonts
import io.github.safeuq.ideate.client.ui.theme.ThemeKeys
import io.github.safeuq.ideate.client.ui.theme.label
import io.github.safeuq.ideate.client.ui.theme.small
import kotlin.math.roundToInt
import kotlinx.coroutines.delay

/** The Project tool window: header plus the tree, laid out with IntelliJ's New UI tree metrics. */
@Composable
fun ProjectToolWindow(
  tree: ProjectTree,
  onToggle: (TreeNode) -> Unit,
  onSelect: (TreeNode) -> Unit,
  onOpen: (TreeNode) -> Unit,
  modifier: Modifier = Modifier,
) {
  val fonts = LocalClientFonts.current
  Column(modifier) {
    Box(
      Modifier.fillMaxWidth().height(Islands.headerHeight).padding(start = Islands.headerLeftInset),
      contentAlignment = Alignment.CenterStart,
    ) {
      BasicText(
        IdeateBundle.message("project.tree.title"),
        style = fonts.label(),
      )
    }
    ProjectTreeView(tree, onToggle, onSelect, onOpen, Modifier.fillMaxSize())
  }
}

@Composable
fun ProjectTreeView(
  tree: ProjectTree,
  onToggle: (TreeNode) -> Unit,
  onSelect: (TreeNode) -> Unit,
  onOpen: (TreeNode) -> Unit,
  modifier: Modifier = Modifier,
  /** Sideways scrolling for names wider than the panel; hoisted for the phone's swipe pager. */
  scroll: SidewaysScroll = remember { SidewaysScroll() },
  /**
   * A right click or long press: on a row, after it is selected; below the rows, for the row that
   * is selected already, or null without one (Tree.MyMouseListener leaves the selection alone
   * there, and PopupHandler's menu is about the selection). Null: no context menu.
   */
  onMenu: ((TreeNode?) -> Unit)? = null,
  /** The open menu's items; null while they load. */
  menuEntries: () -> List<MenuEntry>? = { null },
  /**
   * A right click gives the tree the focus, on a row and below the rows, so the keys are its own
   * after Escape. IntelliJ does this in Project and Structure only: in the debugger's variables,
   * Commit, Problems and Breakpoints the focus stays where it was (measured, issues 1039 and 1126).
   */
  menuTakesFocus: Boolean = false,
  /** The name colour for a [TreeNode.fileStatus], or null for the default text colour. */
  fileStatusColor: (String) -> Color? = { null },
  /**
   * Double click and Enter open a row that has children too, instead of folding it: Structure's
   * rows go to their element, as IntelliJ's do.
   */
  opensParents: Boolean = false,
  /** A tap on a row's check box ([TreeNode.checked] not null), e.g. the Commit window's files. */
  onCheck: (TreeNode) -> Unit = {},
  /** A double click on a row with no children; null: the same as Enter. */
  onDoubleClick: ((TreeNode) -> Unit)? = null,
  /** Enter on a row with no children; null: [onOpen]. */
  onEnter: ((TreeNode) -> Unit)? = null,
  /**
   * Enter with several selected rows opens their files; ⇧Enter and Alt+double click open files in
   * the right split, null: as usual.
   */
  onOpenFiles: ((files: List<TreeNode>, inRightSplit: Boolean) -> Unit)? = null,
  onOpenInNewWindow: ((TreeNode) -> Unit)? = null,
  /** A click on a row's [TextFragment.link]. */
  onLink: (TreeNode) -> Unit = {},
  /** A click or tap on a row, after it is selected; the arrow keys only select. */
  onClick: (TreeNode) -> Unit = {},
  /** Each click opens or closes a row with children (`JTree.toggleClickCount` 1 instead of 2). */
  toggleOnClick: Boolean = false,
  rowHeight: Dp = Islands.treeRowHeight,
  /** Above the first row and below the last: Tree.border's top, none for Settings' tree. */
  topInset: Dp = Islands.treeTopInset,
  /**
   * The text's baseline below the row's top, as Swing's label puts it; null centres the text.
   * Example: 17 for Settings' 25 rows (JetBrains Client, Inter 13).
   */
  textBaseline: Dp? = null,
  /**
   * The selection as Settings' tree paints it (SettingsTreeView.MyTreeUi, a WideSelectionTreeUI): a
   * square band across the tree's whole width, in the focused colour while the window is active
   * (ALWAYS_PAINT_SELECTION_AS_FOCUSED), whether or not the tree has the focus.
   */
  wideSelection: Boolean = false,
  /**
   * What a row shows at its right end, given the width from the renderer's start (after the
   * chevron) to the row's end, e.g. the Keymap page's key caps. The name is cut before it, and the
   * tree doesn't scroll sideways.
   */
  rowEnd: (@Composable (node: TreeNode, rendererWidth: Dp) -> Unit)? = null,
  /**
   * The Keymap page's rows (`KeymapsRenderer`): those without an icon keep its room
   * (`getEvenIcon`), and icon and text are each 1 further in than in the Project tree (measured).
   */
  evenIcons: Boolean = false,
  /** The row that [onRowPlaced] is about, and that is scrolled to when it changes. */
  placedRow: Int? = tree.selected,
  /** Where [placedRow] is and how far in its renderer starts, for a popup under it. */
  onRowPlaced: ((row: LayoutCoordinates, rendererX: Dp) -> Unit)? = null,
  /** A click on a row's [TreeNode.trailingLink], and the link's place in the window. */
  onTrailingLink: (TreeNode, Rect) -> Unit = { _, _ -> },
  /** A mouse click on the icon of a row with a [TreeNode.hoverIconPath]. */
  onIcon: (TreeNode) -> Unit = {},
  /** A row came on screen, e.g. to ask for its icon then, as IntelliJ's renderers do. */
  onRowShown: ((TreeNode) -> Unit)? = null,
  /** Around a row, e.g. to drag it. */
  rowModifier: (TreeNode) -> Modifier = { Modifier },
  /** Finds rows by typing; null for a tree with a search field of its own. */
  speedSearch: TreeSpeedSearch? = null,
  /**
   * Shift or ⌘ (Ctrl) with a click or a key selected several rows: the tree with that selection.
   * Null: one row only (`SINGLE_TREE_SELECTION`).
   */
  onSelectRows: ((ProjectTree) -> Unit)? = null,
  /** A long press' menu has "Select Multiple" ([TreePicking]). Only with [onSelectRows]. */
  picksRows: Boolean = false,
  /** The mouse drags the selected rows; null: it doesn't. Only with [onSelectRows]. */
  rowDrops: TreeRowDrops? = null,
) {
  val rows = remember(tree) { tree.visibleRows() }
  val windowFocused = LocalWindowInfo.current.isWindowFocused
  fun openOrToggle(node: TreeNode) =
    if (node.hasChildren && !opensParents) onToggle(node) else onOpen(node)
  // Each laid-out row's right edge (text end plus the side inset), for the sideways scroll range.
  // ponytail: only rows that have been on screen count, like a lazy list; a wider row further
  // down widens the range when it scrolls into view.
  val rowRights = remember(rows) { mutableStateMapOf<Int, Float>() }
  var viewportWidth by remember { mutableFloatStateOf(0f) }
  val contentWidth = rowRights.values.maxOrNull() ?: 0f
  LaunchedEffect(contentWidth, viewportWidth) { scroll.fit(contentWidth, viewportWidth) }
  val focusRequester = remember { FocusRequester() }
  var focused by remember { mutableStateOf(false) }
  // Not in onFocusChanged: when the search's field takes the focus from the rows, that reports no
  // focus for a moment (issue 857).
  LaunchedEffect(focused) { if (!focused) speedSearch?.focusLeft() }
  val listState = rememberLazyListState()
  val press = remember { TreePress() }
  val picking = remember { TreePicking() }
  picking.Follow(tree)
  val softKeyboard = LocalSoftwareKeyboardController.current
  fun pick(node: TreeNode) {
    picking.add(node.id)
    onSelectRows?.invoke(tree.clicked(node.id, extend = false, toggle = true))
  }
  val rowDrag = remember(listState) { TreeRowDrag(listState) }
  val fileDrop = LocalFileDrop.current
  ReportHeaderScrolled(listState)

  SideEffect {
    rowDrag.drops = rowDrops?.takeIf { onSelectRows != null }
    rowDrag.nodeOf = tree.nodes::get
    rowDrag.take = { pressed ->
      focusRequester.requestFocus()
      // BasicTreeUI.mousePressed selects the row; ours is selected on release.
      val taken =
        if (tree.isSelected(pressed)) tree
        else tree.clicked(pressed, press.extends, press.toggles).also { onSelectRows?.invoke(it) }
      taken.selectedRows.mapNotNull(taken.nodes::get)
    }
  }

  val matcher = remember(speedSearch, speedSearch?.text) { speedSearch?.matcher() }
  if (speedSearch != null) {
    SideEffect {
      speedSearch.rows = rows.map { it.first }
      speedSearch.selectedId = tree.selected
      speedSearch.select = onSelect
      speedSearch.selectAll = onSelectRows?.let { select ->
        { found ->
          val ids = found.map { it.id }
          val isSelected = tree.selectedRows.toSet() == ids.toSet()
          val lead = tree.selected
          // MySelectAllAction: a second press goes back to the one match.
          select(if (isSelected && lead != null) tree.select(lead) else tree.selectAll(ids))
        }
      }
      speedSearch.focusTree = focusRequester::requestFocus
    }
    val searches = LocalTreeSpeedSearches.current
    DisposableEffect(speedSearch, searches) {
      searches?.add(speedSearch)
      onDispose { searches?.remove(speedSearch) }
    }
  }
  fun enter(node: TreeNode) =
    if (onEnter != null && !node.hasChildren) onEnter(node) else openOrToggle(node)

  // Arrow keys like IntelliJ: up/down move, right expands or enters, left collapses or goes to the
  // parent, Enter opens.
  fun onKey(event: KeyEvent): Boolean {
    val index = rows.indexOfFirst { it.first.id == tree.lead }
    val current = rows.getOrNull(index)?.first
    if (onSelectRows != null) {
      val target = rows.getOrNull(rowForKey(event, index, rows.size, listState))?.first
      if (target != null) {
        if (event.isShiftPressed)
          onSelectRows(tree.clicked(target.id, extend = true, toggle = false))
        else onSelect(target)
        return true
      }
      val actionIds = keyStrokeOf(event)?.let(KeymapShortcuts::actionIdsFor).orEmpty()
      if (TREE_SELECT_ALL in actionIds) {
        onSelectRows(tree.selectAll(rows.map { it.first.id }))
        return true
      }
      // EditSource opens all selected files.
      val files = tree.selectedFiles
      if (
        onOpenFiles != null &&
          tree.alsoSelected.isNotEmpty() &&
          files.isNotEmpty() &&
          opensFiles(event)
      ) {
        onOpenFiles(files, false)
        return true
      }
    }
    if (onOpenFiles != null && opensInRightSplit(event)) {
      val files = tree.selectedFiles
      if (files.isNotEmpty()) {
        onOpenFiles(files, true)
        return true
      }
    }
    if (onOpenInNewWindow != null && current?.isDirectory == false && opensInNewWindow(event)) {
      onOpenInNewWindow(current)
      return true
    }
    when (event.key) {
      Key.DirectionDown ->
        rows.getOrNull(if (index < 0) 0 else index + 1)?.let { onSelect(it.first) }
      Key.DirectionUp -> rows.getOrNull(index - 1)?.let { onSelect(it.first) }
      Key.DirectionRight ->
        current?.let { node ->
          if (node.hasChildren && node.id !in tree.expanded) onToggle(node)
          else
            rows
              .getOrNull(index + 1)
              ?.takeIf { it.first.parentId == node.id }
              ?.let { onSelect(it.first) }
        }
      Key.DirectionLeft ->
        current?.let { node ->
          if (node.id in tree.expanded) onToggle(node)
          else node.parentId?.let { parent -> tree.nodes[parent]?.let(onSelect) }
        }
      Key.Enter -> current?.let(::enter)
      // ExpandTreeNode and CollapseTreeNode.
      Key.NumPadAdd -> current?.takeIf { it.hasChildren && it.id !in tree.expanded }?.let(onToggle)
      Key.NumPadSubtract -> current?.takeIf { it.id in tree.expanded }?.let(onToggle)
      // Jump to Source: opens a file row; a group row stays as it is.
      Key.F4 -> current?.takeIf { !it.hasChildren }?.let(onOpen)
      else -> return false
    }
    return true
  }

  LaunchedEffect(placedRow) {
    // Until the next frame the layout is the one without a row that has just come.
    withFrameNanos {}
    val index = rows.indexOfFirst { it.first.id == placedRow }
    val layout = listState.layoutInfo
    // A row that is only in the insets above and below the rows counts as visible for the list.
    val end = layout.viewportEndOffset - layout.afterContentPadding
    val visible = layout.visibleItemsInfo.filter { it.offset + it.size > 0 && it.offset < end }
    if (index >= 0 && visible.isNotEmpty() && visible.none { it.index == index })
      listState.animateScrollToItem(index)
  }

  fun shownEntries(): List<MenuEntry>? {
    val entries = menuEntries()
    if (!picksRows) return entries
    return entries?.let {
      picking.menu(it, tree) {
        focusRequester.requestFocus()
        // Or Back would close it before it ends the mode.
        softKeyboard?.hide()
      }
    }
  }
  fun isBelowRows(position: Offset): Boolean {
    if (rows.isEmpty()) return true
    val layout = listState.layoutInfo
    val last = layout.visibleItemsInfo.lastOrNull()?.takeIf { it.index == rows.lastIndex }
    return last != null && position.y > last.offset + last.size - layout.viewportStartOffset
  }

  // The search's keys come before the caller's too, e.g. Backspace, which removes a watch.
  val searchKeys =
    if (speedSearch == null) Modifier else Modifier.onPreviewKeyEvent(speedSearch::onKey)
  Box(
    rowDrag
      .escape()
      .then(searchKeys)
      .then(modifier)
      .then(picking.endsOffScreen())
      .onFocusChanged { focused = it.hasFocus }
      .onPreviewKeyEvent { event ->
        (event.type == KeyEventType.KeyDown && onKey(event)).also { if (it) picking.end() }
      },
    propagateMinConstraints = true,
  ) {
    ContextMenuArea(
      ::shownEntries,
      onOpen = { _, byTouch ->
        if (menuTakesFocus) focusRequester.requestFocus()
        picking.menuOpened(byTouch)
        onMenu?.invoke(tree.selected?.let(tree.nodes::get))
      },
      reactsAt = { onMenu != null && isBelowRows(it) },
      propagateMinConstraints = true,
    ) {
      LazyColumn(
        state = listState,
        contentPadding = PaddingValues(top = topInset, bottom = topInset),
        modifier =
          Modifier.onSizeChanged { viewportWidth = it.width.toFloat() }
            // BasicTreeUI.mousePressed: a left press on the tree gives it the focus, also below the
            // rows.
            .pointerInput(Unit) { detectTapGestures { focusRequester.requestFocus() } }
            .then(
              if (onSelectRows == null) Modifier
              else Modifier.pointerInput(press) { press.watch(this) },
            )
            .then(if (rowDrops == null) Modifier else remember(rowDrag) { rowDrag.gesture() })
            .then(
              if (rowDrops == null) Modifier
              else remember(rowDrag, fileDrop) { fileDrop(rowDrag.files) },
            )
            .touchPan(listState, scroll)
            .scrollable(scroll.scrollable, Orientation.Horizontal, reverseDirection = true)
            .focusRequester(focusRequester)
            .focusable(),
      ) {
        itemsIndexed(rows, key = { _, row -> row.first.id }) { index, (node, depth) ->
          fun selectedAt(row: Int) =
            rows.getOrNull(row)?.let { tree.isSelected(it.first.id) } == true
          if (onRowShown != null) LaunchedEffect(node.path) { onRowShown(node) }
          MenuArea(
            onMenu?.let { menu ->
              { byTouch ->
                if (menuTakesFocus) focusRequester.requestFocus()
                picking.menuOpened(byTouch)
                // Tree.MyMouseListener: on a selected row the selection stays.
                if (picking.isOn) {
                  if (!tree.isSelected(node.id)) pick(node)
                } else if (tree.alsoSelected.isEmpty() || !tree.isSelected(node.id)) onSelect(node)
                menu(node)
              }
            },
            ::shownEntries,
          ) {
            TreeRow(
              node =
                if (speedSearch == null || matcher == null) node
                else
                  remember(node, matcher) {
                    node.copy(fragments = speedSearch.marked(node, matcher))
                  },
              nameColor = node.fileStatus?.let(fileStatusColor) ?: Islands.text,
              depth = depth,
              expanded = node.id in tree.expanded,
              selected = tree.isSelected(node.id),
              joinsAbove = selectedAt(index - 1),
              joinsBelow = selectedAt(index + 1),
              treeFocused = if (wideSelection) windowFocused else focused,
              wideSelection = wideSelection,
              onPress = {
                focusRequester.requestFocus()
                if (press.byMouse) picking.end()
                if (picking.isOn) pick(node)
                else if (press.severalRows) {
                  onSelectRows?.invoke(tree.clicked(node.id, press.extends, press.toggles))
                } else {
                  onSelect(node)
                  if (toggleOnClick && node.hasChildren) onToggle(node)
                  onClick(node)
                }
              },
              onDoubleClick = {
                if (press.severalRows || picking.isOn) Unit
                else if (onDoubleClick != null && !node.hasChildren) onDoubleClick(node)
                else if (!toggleOnClick || !node.hasChildren) openOrToggle(node)
              },
              // BasicTreeUI.mousePressed: any press on the tree gives it the focus.
              onLink = {
                focusRequester.requestFocus()
                onLink(node)
              },
              onChevron = {
                focusRequester.requestFocus()
                picking.add(node.id)
                onToggle(node)
              },
              onCheck = { onCheck(node) },
              scrolling = { listState.isScrollInProgress || scroll.scrollable.isScrollInProgress },
              scroll = scroll,
              onRight = { right -> if (rowEnd == null) rowRights[node.id] = right },
              rowHeight = rowHeight,
              textBaseline = textBaseline,
              end =
                rowEnd?.let { content ->
                  { rendererX ->
                    val row = with(LocalDensity.current) { viewportWidth.toDp() }
                    content(node, row - rendererX)
                  }
                },
              evenIcons = evenIcons,
              onPlaced = onRowPlaced?.takeIf { node.id == placedRow },
              onTrailingLink = { place -> onTrailingLink(node, place) },
              onIcon = { onIcon(node) },
              modifier =
                rowModifier(node)
                  .then(
                    onOpenFiles
                      ?.takeIf { !node.isDirectory }
                      ?.let { open -> Modifier.opensInRightSplit { open(listOf(node), true) } }
                      ?: Modifier,
                  ),
            )
          }
        }
      }
    }
    rowDrag.Overlay(scroll)
    if (speedSearch?.text != null)
      TreeSpeedSearchField(
        speedSearch,
        hasMatch =
          remember(rows, matcher) {
            matcher == null || rows.any { (node) -> speedSearch.matches(node, matcher) }
          },
        onEnter = { tree.nodes[tree.selected]?.let(::enter) },
      )
  }
}

/** The last press on a tree that takes several selected rows, and the keys held then. */
private class TreePress {
  /** `BasicTreeUI.isMultiSelectEvent`. */
  var extends = false
    private set

  /** `BasicTreeUI.isToggleSelectionEvent`: the menu shortcut key. On a Mac Ctrl opens the menu. */
  var toggles = false
    private set

  var byMouse = false
    private set

  val severalRows
    get() = extends || toggles

  suspend fun watch(scope: PointerInputScope) = scope.awaitPointerEventScope {
    while (true) {
      val event = awaitPointerEvent(PointerEventPass.Initial)
      if (event.type != PointerEventType.Press) continue
      byMouse = event.changes.first().type == PointerType.Mouse
      val keys = event.keyboardModifiers
      extends = keys.isShiftPressed
      toggles = if (IS_MAC) keys.isMetaPressed else keys.isCtrlPressed
    }
  }
}

private fun opensFiles(event: KeyEvent) =
  event.key == Key.F4 || (event.key == Key.Enter && !event.isShiftPressed)

/**
 * `TreeAction`: the row that ↑, ↓ with Shift, or Home, End and Page Up and Down go to from [row].
 */
private fun rowForKey(event: KeyEvent, row: Int, rowCount: Int, list: LazyListState): Int {
  if (event.isAltPressed || event.isCtrlPressed || event.isMetaPressed) return -1
  val layout = list.layoutInfo
  val height = layout.visibleItemsInfo.firstOrNull()?.size ?: return -1
  // TreeAction.pageDown: what is in sight less four rows.
  val page = ((layout.viewportSize.height - height * 4).coerceAtLeast(1)) / height
  return when (event.key) {
    Key.DirectionDown -> if (event.isShiftPressed) row + 1 else -1
    Key.DirectionUp -> if (event.isShiftPressed) row - 1 else -1
    Key.MoveHome -> 0
    Key.MoveEnd -> rowCount - 1
    Key.PageDown -> if (row < 0) rowCount - 1 else (row + 1 + page).coerceAtMost(rowCount - 1)
    Key.PageUp -> if (row < 0) 0 else (row - 1 - page).coerceAtLeast(0)
    else -> -1
  }
}

internal const val SEARCH_MATCH = "searchMatch"

/**
 * `UIUtil.drawSearchMatch` behind the found parts of a row's [label]: rounded, 2 from the row's top
 * and bottom. The themes' two gradient colours are the same.
 */
internal fun DrawScope.drawSearchMatches(
  layout: TextLayoutResult,
  label: AnnotatedString,
  rowHeight: Dp,
) {
  val height = rowHeight.toPx() - 4.dp.toPx()
  for (match in label.getStringAnnotations(SEARCH_MATCH, 0, label.length)) {
    val left = layout.getHorizontalPosition(match.start, usePrimaryDirection = true)
    val right = layout.getHorizontalPosition(match.end, usePrimaryDirection = true)
    drawRoundRect(
      Islands.color("SearchMatch.startBackground"),
      Offset(left, (size.height - height) / 2),
      Size(right - left, height),
      CornerRadius(2.5.dp.toPx()),
    )
  }
}

/** [content] with a context menu when [onOpen] is set. */
@Composable
private fun MenuArea(
  onOpen: ((byTouch: Boolean) -> Unit)?,
  entries: () -> List<MenuEntry>?,
  content: @Composable () -> Unit,
) {
  if (onOpen == null) content()
  else
    ContextMenuArea(entries, Modifier.fillMaxWidth(), onOpen = { _, byTouch -> onOpen(byTouch) }) {
      content()
    }
}

@Composable
private fun TreeRow(
  node: TreeNode,
  /** The colour of fragments that don't set their own. */
  nameColor: Color,
  depth: Int,
  expanded: Boolean,
  selected: Boolean,
  joinsAbove: Boolean,
  joinsBelow: Boolean,
  treeFocused: Boolean,
  wideSelection: Boolean,
  onPress: () -> Unit,
  onDoubleClick: () -> Unit,
  onLink: () -> Unit,
  onChevron: () -> Unit,
  onCheck: () -> Unit,
  /** Whether the tree is moving: a press then only stops it. */
  scrolling: () -> Boolean,
  scroll: SidewaysScroll,
  /** The row's content width in px, from its left edge to the text end plus the side inset. */
  onRight: (Float) -> Unit,
  rowHeight: Dp,
  textBaseline: Dp?,
  /** [ProjectTreeView]'s `rowEnd`, given where the renderer starts. */
  end: (@Composable (rendererX: Dp) -> Unit)?,
  evenIcons: Boolean,
  /** [ProjectTreeView]'s `onRowPlaced`, for its `placedRow`. */
  onPlaced: ((row: LayoutCoordinates, rendererX: Dp) -> Unit)?,
  onTrailingLink: (Rect) -> Unit,
  onIcon: () -> Unit,
  modifier: Modifier,
) {
  val fonts = LocalClientFonts.current
  val density = LocalDensity.current
  val icons = LocalIcons.current
  val interaction = remember { MutableInteractionSource() }
  val hovered by interaction.collectIsHoveredAsState()
  val highlight = treeRowHighlight(selected, treeFocused, hovered, wideSelection)
  val chevronX = Islands.treeChevronInset + Islands.treeIndent * (depth - 1)
  val rendererX = Islands.treeChevronInset + Islands.treeIndent * depth
  val evenIconShift = if (evenIcons) 1.dp else 0.dp
  val checkX = rendererX + Islands.treeIconTextGap + evenIconShift
  // A check box is IntelliJ's 24 dp laf icon (a 16 box inside, 4 from each edge) at the renderer's
  // left, and the node's icon or text starts 4 after it (ChangesTreeCellRenderer: the box WEST of
  // the text renderer). Measured against JetBrains Client's Commit tree (row 100): box 4 dp right
  // of the renderer start, next item 28 dp from it.
  val checkboxX = rendererX
  val iconX = if (node.checked != null) checkboxX + 28.dp else checkX
  // No icon, no icon slot: ColoredTreeCellRenderer starts the text where the icon would be (the
  // Commit tree's "Changes" and "Unversioned Files" groups).
  val hasIcon = evenIcons || node.iconPaths.isNotEmpty()
  // IntelliJ's RowIcon: its icons side by side without a gap, e.g. a method and its visibility.
  val iconsWidth = 16.dp * node.iconPaths.size.coerceAtLeast(1)
  val textX = if (hasIcon) iconX + iconsWidth + Islands.treeTextGap + evenIconShift else iconX
  // The gesture detectors below outlive a recomposition (keyed on the id), so they call the
  // current handlers: Structure's toggle reads the collapsed set of the latest composition (issue
  // 359: a kept first-composition handler collapsed a row again instead of expanding it).
  val currentPress by rememberUpdatedState(onPress)
  val currentDoubleClick by rememberUpdatedState(onDoubleClick)
  val currentLink by rememberUpdatedState(onLink)
  val currentChevron by rememberUpdatedState(onChevron)
  val currentIcon by rememberUpdatedState(onIcon)
  val currentScrolling by rememberUpdatedState(scrolling)
  // In px. The link follows the name, but stays at the right edge when the name goes on past it
  // (XDebuggerTreeRenderer.setupLinkDimensions).
  var rowWidth by remember { mutableIntStateOf(0) }
  var labelRight by remember { mutableFloatStateOf(0f) }
  var linkWidth by remember(node.trailingLink) { mutableIntStateOf(0) }
  // As XDebuggerTreeRenderer: 2 after the text, or 4 before the edge, over the cut off text.
  fun linkX() =
    with(density) {
      minOf(labelRight + 2.dp.toPx() - scroll.x, rowWidth - linkWidth - 4.dp.toPx())
    }

  Box(
    modifier
      .fillMaxWidth()
      .height(rowHeight)
      .then(
        onPlaced?.let { Modifier.onGloballyPositioned { row -> it(row, rendererX) } } ?: Modifier,
      )
      // The scope's file colour fills the whole row, under the selection.
      .then(
        scopeColor(node.backgroundName, node.background)?.let { Modifier.background(it) }
          ?: Modifier,
      )
      .hoverable(interaction)
      .pointerInput(node.id) {
        // On release, not on touch-down: a scroll that starts on a row takes the press over
        // (tryAwaitRelease is false) and selects nothing. In Structure a selection also moves the
        // editor. A press that only stops a fling doesn't select either.
        detectTapGestures(
          onPress = { if (!currentScrolling() && tryAwaitRelease()) currentPress() },
          onDoubleTap = { currentDoubleClick() },
        )
      },
  ) {
    // Selection and hover: a rounded rectangle inset 9 from the left (the root chevron's inset,
    // measured against Gateway) and 12 from the right, not indented with the node.
    if (selected && wideSelection) {
      Box(Modifier.fillMaxSize().background(highlight!!))
    } else if (highlight != null) {
      // It scrolls with the content (drawRowBand), so the viewport cuts it square on a side where
      // the tree goes on, as IntelliJ's tree is clipped. Drawn, not laid out, so a sideways scroll
      // only redraws it.
      Box(
        Modifier.fillMaxSize().clipToBounds().drawBehind {
          drawRowBand(
            highlight,
            scroll,
            start = Islands.treeChevronInset.toPx(),
            end = Islands.treeSideInset.toPx(),
            radius = Islands.treeSelectionRadius.toPx(),
            joinsAbove = selected && joinsAbove,
            joinsBelow = selected && joinsBelow,
          )
        },
      )
    }
    // KeymapsRenderer.doPaint's separator: a line from the renderer's start to the row's end.
    if (node.separator)
      Box(
        Modifier.align(Alignment.CenterStart)
          .padding(start = rendererX)
          .fillMaxWidth()
          .height(1.dp)
          .background(Islands.color("Popup.separatorColor")),
      )
    // Everything but the selection band scrolls sideways.
    // A Row, so a right-aligned duration takes its width first and the name is cut before it.
    Row(
      Modifier.matchParentSize()
        .then(
          if (node.trailingLink == null) Modifier
          else
            Modifier.onSizeChanged { rowWidth = it.width }
              .drawWithContent { clipRect(right = linkX()) { this@drawWithContent.drawContent() } },
        ),
    ) {
      Box(
        Modifier.weight(1f).fillMaxHeight().clipToBounds().offset {
          IntOffset(-scroll.x.roundToInt(), 0)
        },
      ) {
        if (node.hasChildren) {
          val chevron =
            icons.painter(
              if (expanded) "expui/general/chevronDown.svg" else "expui/general/chevronRight.svg",
            )
          if (chevron != null) {
            Image(
              chevron,
              contentDescription =
                if (expanded) IdeateBundle.message("tree.collapse")
                else IdeateBundle.message("tree.expand"),
              modifier =
                Modifier.offset(x = chevronX).size(16.dp).align(Alignment.CenterStart).pointerInput(
                  node.id,
                ) {
                  detectTapGestures(
                    onPress = { if (!currentScrolling() && tryAwaitRelease()) currentChevron() },
                  )
                },
            )
          }
        }
        node.checked?.let { checked ->
          val icon =
            when {
              checked -> "laf/checkBoxSelected.svg"
              node.partlyChecked -> "laf/checkBoxIndeterminateSelected.svg"
              else -> "laf/checkBox.svg"
            }
          icons.painter(icon)?.let {
            Image(
              it,
              contentDescription =
                when {
                  checked -> IdeateBundle.message("tree.checked")
                  node.partlyChecked -> IdeateBundle.message("tree.partly.checked")
                  else -> IdeateBundle.message("tree.not.checked")
                },
              modifier =
                Modifier.offset(x = checkboxX)
                  .size(24.dp)
                  .align(Alignment.CenterStart)
                  .triStateToggleable(
                    state =
                      when {
                        checked -> ToggleableState.On
                        node.partlyChecked -> ToggleableState.Indeterminate
                        else -> ToggleableState.Off
                      },
                    role = Role.Checkbox,
                    interactionSource = null,
                    indication = null,
                    onClick = onCheck,
                  ),
            )
          }
        }
        val hoverIcon = node.hoverIconPath
        var iconTurned by remember { mutableStateOf(false) }
        LaunchedEffect(hovered, hoverIcon) {
          if (hovered && hoverIcon != null) delay(HOVER_ICON_DELAY_MS)
          iconTurned = hovered && hoverIcon != null
        }
        node.iconPaths.forEachIndexed { index, path ->
          val icon =
            icons.painter(hoverIcon?.takeIf { iconTurned } ?: path) ?: return@forEachIndexed
          Image(
            icon,
            contentDescription = null,
            modifier =
              Modifier.offset(x = iconX + 16.dp * index)
                .size(16.dp)
                .align(Alignment.CenterStart)
                .then(
                  if (hoverIcon == null) Modifier
                  else
                    Modifier.pointerHoverIcon(PointerIcon.Hand).pointerInput(node.id) {
                      awaitEachGesture {
                        // Only watched: the row takes the click too and selects itself.
                        val down = awaitFirstDown(requireUnconsumed = false)
                        val pressed =
                          down.type == PointerType.Mouse && currentEvent.buttons.isPrimaryPressed
                        if (pressed && waitForUpOrCancellation() != null) currentIcon()
                      }
                    },
                ),
          )
        }
        val secondaryColor = Islands.textSecondary
        val label =
          remember(node.fragments, nameColor, secondaryColor) {
            buildAnnotatedString {
              for (fragment in node.fragments) {
                withStyle(
                  SpanStyle(
                    color =
                      fragment.themed?.color()
                        ?: fragment.foreground?.let { androidx.compose.ui.graphics.Color(it) }
                        ?: if (fragment.secondary) secondaryColor else nameColor,
                    // Inter has no Bold file; IntelliJ draws "bold" UI text with Inter SemiBold.
                    fontWeight =
                      if (fragment.style and 1 != 0) FontWeight.SemiBold else FontWeight.Normal,
                    fontStyle =
                      if (fragment.style and 2 != 0) FontStyle.Italic else FontStyle.Normal,
                  ),
                ) {
                  if (fragment.searchMatch) {
                    // SimpleColoredComponent.doPaintText: its own text colour on the mark.
                    withStyle(SpanStyle(Islands.searchMatchText)) { append(fragment.text) }
                    addStringAnnotation(SEARCH_MATCH, "", length - fragment.text.length, length)
                  } else if (fragment.link)
                    withLink(
                      LinkAnnotation.Clickable(
                        "link",
                        TextLinkStyles(SpanStyle(textDecoration = TextDecoration.Underline)),
                      ) {
                        currentLink()
                      },
                    ) {
                      append(fragment.text)
                    }
                  else append(fragment.text)
                }
              }
            }
          }
        var laidOut by remember { mutableStateOf<TextLayoutResult?>(null) }
        BasicText(
          label,
          onTextLayout = { laidOut = it },
          style = fonts.label(),
          maxLines = 1,
          softWrap = false,
          modifier =
            Modifier.offset(x = textX)
              .then(
                if (textBaseline == null) Modifier.align(Alignment.CenterStart)
                else Modifier.align(Alignment.TopStart).paddingFrom(FirstBaseline, textBaseline),
              )
              .wrapContentWidth(Alignment.Start, unbounded = true)
              .drawBehind { laidOut?.let { drawSearchMatches(it, label, rowHeight) } }
              .onSizeChanged {
                labelRight = it.width + with(density) { textX.toPx() }
                onRight(labelRight + linkWidth + with(density) { Islands.treeSideInset.toPx() })
              },
        )
      }
      end?.let { Box(Modifier.align(Alignment.CenterVertically)) { it(rendererX) } }
      // A Build step's duration, small and gray at the right edge; it doesn't scroll with the name.
      node.trailing?.let { trailing ->
        BasicText(
          trailing,
          style = fonts.small(if (selected) Islands.text else Islands.textSecondary),
          maxLines = 1,
          softWrap = false,
          modifier =
            Modifier.align(Alignment.CenterVertically)
              .padding(start = 24.dp, end = Islands.treeSideInset + 4.dp),
        )
      }
    }
    node.trailingLink?.let { link ->
      var place by remember { mutableStateOf(Rect.Zero) }
      BasicText(
        link,
        style = fonts.label(Islands.color("Link.secondaryForeground")),
        maxLines = 1,
        softWrap = false,
        modifier =
          Modifier.align(Alignment.CenterStart)
            .offset { IntOffset(linkX().roundToInt(), 0) }
            .onGloballyPositioned { place = it.boundsInWindow() }
            .onSizeChanged {
              linkWidth = it.width
              onRight(labelRight + linkWidth + with(density) { Islands.treeSideInset.toPx() })
            }
            .clickable(interactionSource = null, indication = null) { onTrailingLink(place) },
      )
    }
  }
}

/** `XDebuggerPinToTopManager.DEFAULT_ICON_DELAY`. */
private const val HOVER_ICON_DELAY_MS = 300L

/**
 * A scope's color, for a node or an editor tab, as JetBrains Client picks it
 * (`ProjectScopeUtils.getScopeColor`): the color name through `FileColorManager.getColor`, i.e.
 * `FileColor.Orange` in the current theme (Islands Dark #45322B, Islands Light its own), else the
 * color the backend sent.
 */
internal fun scopeColor(name: String?, sent: Long?): Color? =
  name?.let { ThemeKeys.color("FileColor.$it") } ?: sent?.let { Color(it) }

/**
 * A row's background: the selection colour, the hover colour, or none.
 *
 * With [wideSelection] (Settings' tree) a hovered row stays bare, as in JetBrains Client:
 * SettingsTreeView.java:1026-1027 sets MyTreeUi, a WideSelectionTreeUI (a BasicTreeUI), and only
 * DefaultTreeUI paints tree hover (DefaultTreeUI.java:132 and :364, through TreeHoverListener).
 */
internal fun treeRowHighlight(
  selected: Boolean,
  treeFocused: Boolean,
  hovered: Boolean,
  wideSelection: Boolean,
): Color? =
  when {
    selected ->
      if (treeFocused) Islands.selectionBackground else Islands.selectionInactiveBackground
    hovered && !wideSelection -> Islands.treeHover
    else -> null
  }
