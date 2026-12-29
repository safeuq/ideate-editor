package io.github.safeuq.ideate.client.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.BiasAlignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isCtrlPressed
import androidx.compose.ui.input.key.isMetaPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.key.utf16CodePoint
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.PointerType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.PopupPositionProvider
import io.github.safeuq.ideate.client.IdeateBundle
import io.github.safeuq.ideate.client.session.BranchOption
import io.github.safeuq.ideate.client.session.GitMenus
import io.github.safeuq.ideate.client.session.GitRef
import io.github.safeuq.ideate.client.session.GitRefKind
import io.github.safeuq.ideate.client.session.GitRepository
import io.github.safeuq.ideate.client.session.GitState
import io.github.safeuq.ideate.client.session.SwitcherPopupState
import io.github.safeuq.ideate.client.ui.component.AppPopup
import io.github.safeuq.ideate.client.ui.component.IconButton
import io.github.safeuq.ideate.client.ui.component.LocalPopupHost
import io.github.safeuq.ideate.client.ui.component.Menu
import io.github.safeuq.ideate.client.ui.component.PopupFrame
import io.github.safeuq.ideate.client.ui.component.SearchTextField
import io.github.safeuq.ideate.client.ui.component.SpinningProgress
import io.github.safeuq.ideate.client.ui.component.SubmenuPosition
import io.github.safeuq.ideate.client.ui.component.popupContainer
import io.github.safeuq.ideate.client.ui.keymap.isKeyOf
import io.github.safeuq.ideate.client.ui.keymap.keyStrokeOf
import io.github.safeuq.ideate.client.ui.popup.MouseMoves
import io.github.safeuq.ideate.client.ui.theme.Islands
import io.github.safeuq.ideate.client.ui.theme.LocalClientFonts
import io.github.safeuq.ideate.client.ui.theme.label
import io.github.safeuq.ideate.client.ui.theme.small
import io.github.safeuq.ideate.client.ui.theme.withLargerText
import kotlin.math.roundToInt
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.delay

/**
 * What one branches popup leaves for the next one. shortcut: until the window closes, store it when
 * someone misses it after a restart.
 */
internal class BranchesPopupMemory {
  var openGroups: Set<Any> = emptySet()
}

/**
 * The branches of the project's repository (`GitDefaultBranchesPopup`), once the backend has sent
 * the actions above them. Sizes and behaviour in docs/intellij-look.md.
 */
@Composable
internal fun BranchesPopup(
  git: GitState,
  menus: GitMenus,
  memory: BranchesPopupMemory,
  position: PopupPositionProvider,
  onClose: () -> Unit,
) {
  val repository = git.repository ?: return
  val tree = remember(repository.id) { BranchTree(repository, memory.openGroups, git.switchedOff) }
  LaunchedEffect(tree, repository) { tree.onRepository(repository) }
  LaunchedEffect(tree, git.switchedOff) { tree.onOptions(git.switchedOff) }
  var hasActions by remember(tree) { mutableStateOf(false) }
  LaunchedEffect(tree) {
    tree.onActions(answer { menus.actions(repository, it) })
    hasActions = true
  }
  if (!hasActions) return
  val close = {
    memory.openGroups = tree.openGroups
    onClose()
  }
  val rowsAtStart = remember(tree) { tree.rowsAtStart }
  val preferred =
    DpSize(
      BranchesLook.minimum.width,
      maxOf(
        BranchesLook.minimum.height,
        BranchesLook.dragHeight +
          BranchesLook.searchHeight.withLargerText() +
          BranchesLook.treeTop +
          BranchesLook.rowHeight.withLargerText() * rowsAtStart +
          BranchesLook.treeBottom,
      ),
    )
  val size = SwitcherPopupState.branchesSize?.let { DpSize(it.width.dp, it.height.dp) } ?: preferred
  val frame =
    PopupFrame(
      pinned = false,
      titleHeight = BranchesLook.dragHeight,
      minimum = BranchesLook.minimum,
      size = size,
      movable = true,
      onResized = {
        SwitcherPopupState.branchesResized(
          SwitcherPopupState.Size(it.width.value.roundToInt(), it.height.value.roundToInt()),
        )
      },
    )
  AppPopup(position, onDismissRequest = close, frame = frame) {
    BranchesContent(
      git,
      tree,
      repository,
      menus,
      close,
      if (LocalPopupHost.current.framesPopups) Modifier.fillMaxSize() else Modifier.size(preferred),
    )
  }
}

@Composable
internal fun BranchesContent(
  git: GitState,
  tree: BranchTree,
  repository: GitRepository,
  menus: GitMenus,
  close: () -> Unit,
  modifier: Modifier,
) {
  val focus = remember { FocusRequester() }
  val field = remember { FocusRequester() }
  var isFieldFocused by remember { mutableStateOf(false) }
  /** The row whose actions are open beside it. */
  var opened by remember { mutableStateOf<BranchRow?>(null) }
  var isGearOpen by remember { mutableStateOf(false) }
  LaunchedEffect(opened == null && !isGearOpen) {
    if (opened == null && !isGearOpen) runCatching { focus.requestFocus() }
  }
  val list = rememberLazyListState()
  val rows = tree.rows
  val searchesActions = BranchOption.ACTIONS_IN_SEARCH !in git.switchedOff
  LaunchedEffect(tree.selected, rows) { list.show(rows.indexOfFirst { it.key == tree.selected }) }
  fun choose(row: BranchRow) {
    tree.select(row)
    when (row) {
      is BranchRow.Separator -> {}
      is BranchRow.Group -> tree.toggle(row)
      is BranchRow.Ref -> opened = row
      is BranchRow.Action ->
        when (val entry = row.entry) {
          is SubMenu -> if (entry.enabled) opened = row
          is MenuItem -> {
            close()
            if (entry.enabled) entry.onClick()
          }
          else -> {}
        }
    }
  }
  fun selectedRow() = rows.firstOrNull { it.key == tree.selected }
  fun onKey(event: KeyEvent): Boolean {
    if (event.type != KeyEventType.KeyDown) return false
    val page = (list.layoutInfo.visibleItemsInfo.size - 1).coerceAtLeast(1)
    val isTextKey = isFieldFocused && tree.search.isNotEmpty()
    when (event.key) {
      Key.DirectionUp -> tree.move(-1)
      Key.DirectionDown -> tree.move(1)
      Key.PageUp -> tree.moveBy(-page)
      Key.PageDown -> tree.moveBy(page)
      Key.Enter,
      Key.NumPadEnter -> selectedRow()?.let(::choose)
      Key.Escape -> if (tree.search.isEmpty()) close() else tree.search("")
      Key.Tab -> {}
      Key.MoveHome -> if (isTextKey) return false else tree.moveBy(-rows.size)
      Key.MoveEnd -> if (isTextKey) return false else tree.moveBy(rows.size)
      Key.DirectionLeft -> if (isTextKey) return false else tree.closeSelected()
      Key.DirectionRight ->
        if (isTextKey) return false
        else if (!tree.openSelected())
          // It opens what there is beside the row and chooses nothing.
          selectedRow()
            ?.takeIf { it is BranchRow.Ref || (it as? BranchRow.Action)?.entry is SubMenu }
            ?.let(::choose)
      Key.Backspace -> if (isFieldFocused) return false else tree.search(tree.search.dropLast(1))
      else -> {
        if (event.isKeyOf("Find")) {
          field.requestFocus()
          return true
        }
        // `closePopupOnTopLevelActionsShortcuts`
        val stroke = keyStrokeOf(event)
        val action = rows.firstOrNull {
          stroke != null && ((it as? BranchRow.Action)?.entry as? MenuItem)?.keyStroke == stroke
        }
        if (action != null) {
          choose(action)
          return true
        }
        val typed = event.utf16CodePoint
        if (event.isCtrlPressed || event.isMetaPressed || typed == 127 || typed == 0xFFFF)
          return false
        if (typed == ' '.code) return true
        if (isFieldFocused || typed < ' '.code) return false
        tree.search(tree.search + typed.toChar())
      }
    }
    return true
  }
  Column(
    modifier
      .popupContainer(BranchesLook.radius)
      .clip(RoundedCornerShape(BranchesLook.radius))
      .onPreviewKeyEvent(::onKey)
      .focusRequester(focus)
      .focusable(),
  ) {
    Spacer(Modifier.height(BranchesLook.dragHeight))
    Row(
      Modifier.fillMaxWidth()
        .height(BranchesLook.searchHeight.withLargerText())
        .padding(start = 13.dp, end = 8.dp),
      verticalAlignment = Alignment.CenterVertically,
    ) {
      Box(Modifier.weight(1f)) {
        SearchTextField(
          tree.search,
          tree::search,
          Modifier.height(30.dp.withLargerText()).focusRequester(field).onFocusChanged {
            isFieldFocused = it.isFocused
          },
          placeholder =
            if (searchesActions) IdeateBundle.message("git.branches.search")
            else IdeateBundle.message("git.branches.search.branches"),
          iconGap = 6.dp,
          background = Islands.color("Popup.background"),
          onSubmit = { selectedRow()?.let(::choose) },
        )
      }
      Spacer(Modifier.width(9.dp))
      FetchButton(repository, menus)
      Box {
        IconButton(
          "expui/general/settings.svg",
          IdeateBundle.message("git.branches.settings"),
          onClick = { isGearOpen = true },
          size = 24.dp,
          width = 26.dp,
        )
        if (isGearOpen)
          DropDownMenu(optionRows(git.switchedOff, menus.setOption), beside = false) {
            isGearOpen = false
          }
      }
    }
    Box(Modifier.fillMaxWidth().weight(1f)) {
      if (rows.isEmpty())
        BasicText(
          if (searchesActions) IdeateBundle.message("git.branches.nothing.found")
          else IdeateBundle.message("git.branches.branch.not.found"),
          Modifier.align(BiasAlignment(0f, -1f / 3)),
          style = LocalClientFonts.current.label(Islands.textSecondary),
        )
      val mouse = remember { MouseMoves() }
      val treeName = IdeateBundle.message("git.branches.tree")
      LazyColumn(
        Modifier.fillMaxSize().then(mouse.modifier).padding(top = BranchesLook.treeTop).semantics {
          contentDescription = treeName
        },
        list,
      ) {
        itemsIndexed(rows, key = { _, row -> row.key.toString() }) { _, row ->
          Box {
            if (opened?.key == row.key) RowMenu(row, repository, menus, close) { opened = null }
            BranchRowView(
              git,
              tree,
              row,
              Modifier.pointerInput(row, tree) {
                awaitPointerEventScope {
                  while (true) {
                    val event = awaitPointerEvent()
                    if (
                      mouse.moved &&
                        event.type != PointerEventType.Exit &&
                        event.changes.first().type != PointerType.Touch
                    )
                      tree.select(row)
                  }
                }
              },
            ) {
              choose(row)
            }
          }
        }
      }
    }
  }
}

/** `Git.Branches.Popup.Settings`, as far as one repository has them. */
private fun optionRows(
  switchedOff: Set<BranchOption>,
  setOption: (BranchOption, Boolean) -> Unit,
): List<MenuEntry> {
  fun row(option: BranchOption, text: String): MenuItem {
    val isOn = option !in switchedOff
    return MenuItem(text, checked = isOn) { setOption(option, !isOn) }
  }
  return listOf(
    row(BranchOption.ACTIONS_IN_SEARCH, IdeateBundle.message("git.branches.show.actions")),
    MenuSeparator,
    row(BranchOption.BY_DIRECTORY, IdeateBundle.message("git.branches.by.directory")),
    row(BranchOption.RECENT, IdeateBundle.message("git.branches.show.recent")),
    row(BranchOption.TAGS, IdeateBundle.message("git.branches.show.tags")),
    MenuItem(
      IdeateBundle.message("git.branches.restore.size"),
      enabled = SwitcherPopupState.branchesSize != null,
    ) {
      SwitcherPopupState.branchesResized(null)
    },
  )
}

/** What can be done with a branch, right of the popup (`GitBranchesPopupBase.handleNextStep`). */
@Composable
private fun RowMenu(
  row: BranchRow,
  repository: GitRepository,
  menus: GitMenus,
  closeAll: () -> Unit,
  onClose: () -> Unit,
) {
  var entries by remember { mutableStateOf<List<MenuEntry>?>(null) }
  LaunchedEffect(row.key) {
    entries =
      when (row) {
        is BranchRow.Ref -> answer { menus.ofRef(repository, row.ref, it) }
        is BranchRow.Action -> (row.entry as? SubMenu)?.entries
        else -> null
      }
  }
  val shown = entries
  if (shown == null) LoadingSpinnerPopup(anchor = null, onClose)
  else {
    val closing = remember(shown) { shown.closing(closeAll) }
    val step = with(LocalDensity.current) { 2.dp.roundToPx() }
    AppPopup(SubmenuPosition(step, 0), onDismissRequest = onClose) {
      Menu({ closing }, cascade = !isPhoneWindow(), back = onClose, close = onClose)
    }
  }
}

/** A chosen action closes the popup too, not only the menu (`disposeAllParents`). */
private fun List<MenuEntry>.closing(closeAll: () -> Unit): List<MenuEntry> = map { entry ->
  when (entry) {
    is MenuItem ->
      entry.copy(
        onClick = {
          closeAll()
          entry.onClick()
        },
      )
    is SubMenu -> entry.copy(entries = entry.entries.closing(closeAll))
    else -> entry
  }
}

/** `GitBranchPopupFetchAction`: turns while a fetch runs. */
@Composable
private fun FetchButton(repository: GitRepository, menus: GitMenus) {
  var clicks by remember { mutableIntStateOf(0) }
  var isFetching by remember { mutableStateOf(false) }
  LaunchedEffect(repository.id, clicks) {
    do {
      isFetching = answer { menus.isFetching(repository, it) }
      delay(FETCH_UPDATE_MILLIS)
    } while (isFetching)
  }
  if (isFetching) {
    val description = IdeateBundle.message("git.branches.fetching")
    Box(
      Modifier.size(26.dp, 24.dp).semantics { contentDescription = description },
      contentAlignment = Alignment.Center,
    ) {
      SpinningProgress(16.dp)
    }
  } else
    IconButton(
      "expui/vcs/fetch.svg",
      IdeateBundle.message("git.branches.fetch"),
      onClick = { menus.fetch(repository) { clicks++ } },
      size = 24.dp,
      width = 26.dp,
    )
}

/** The backend tells its toolbars a change twice a second (`ActionToolbarImpl`'s timer). */
private const val FETCH_UPDATE_MILLIS = 500L

@Composable
private fun BranchRowView(
  git: GitState,
  tree: BranchTree,
  row: BranchRow,
  modifier: Modifier,
  onClick: () -> Unit,
) {
  val height = Modifier.fillMaxWidth().height(BranchesLook.rowHeight.withLargerText())
  if (row is BranchRow.Separator) {
    Box(height.padding(horizontal = 8.dp), contentAlignment = Alignment.Center) {
      Box(Modifier.fillMaxWidth().height(1.dp).background(Islands.color("Popup.separatorColor")))
    }
    return
  }
  val isSelected = row.key == tree.selected
  Row(
    modifier
      .then(height)
      .padding(horizontal = BranchesLook.selectionInset)
      .clip(RoundedCornerShape(4.dp))
      .background(if (isSelected) Islands.selectionBackground else Color.Transparent)
      .focusProperties { canFocus = false }
      .clickable(remember { MutableInteractionSource() }, indication = null, onClick = onClick)
      .semantics { selected = isSelected },
    verticalAlignment = Alignment.CenterVertically,
  ) {
    when (row) {
      is BranchRow.Action -> ActionRow(row, tree, isSelected)
      is BranchRow.Group -> GroupRow(row, tree)
      is BranchRow.Ref -> RefRow(row, git, tree, isSelected)
      is BranchRow.Separator -> {}
    }
  }
}

@Composable
private fun RowScope.ActionRow(row: BranchRow.Action, tree: BranchTree, isSelected: Boolean) {
  val entry = row.entry
  val isEnabled = if (entry is SubMenu) entry.enabled else (entry as MenuItem).enabled
  val color = if (isEnabled) Islands.text else Islands.textDisabled
  Icon(if (entry is SubMenu) entry.iconPath else (entry as MenuItem).iconPath, start = 10)
  Name(row.text, tree, color)
  (entry as? MenuItem)?.shortcut?.let {
    BasicText(
      it,
      Modifier.weight(1f).padding(start = 10.dp, end = 8.dp),
      style =
        LocalClientFonts.current
          .label(secondaryColor(isSelected && isEnabled))
          .copy(textAlign = TextAlign.End),
      maxLines = 1,
    )
  } ?: Spacer(Modifier.weight(1f))
  if (entry is SubMenu && isEnabled) Arrow()
}

@Composable
private fun GroupRow(row: BranchRow.Group, tree: BranchTree) {
  val chevron =
    if (row.isOpen) "expui/general/chevronDown.svg" else "expui/general/chevronRight.svg"
  if (row.path.isEmpty()) {
    Icon(chevron, start = 12, gap = 4)
    Name(sectionName(row.kind), tree = null, Islands.text)
  } else {
    Icon(chevron, start = BranchesLook.handleStart + BranchesLook.indent * (row.depth - 1), gap = 3)
    Icon("expui/nodes/folder.svg", start = 0)
    Name(row.path.last(), tree, Islands.text)
  }
}

private fun sectionName(kind: GitRefKind): String =
  when (kind) {
    GitRefKind.RECENT -> IdeateBundle.message("git.branches.recent")
    GitRefKind.LOCAL -> IdeateBundle.message("git.branches.local")
    GitRefKind.REMOTE -> IdeateBundle.message("git.branches.remote")
    GitRefKind.TAG -> IdeateBundle.message("git.branches.tags")
  }

@Composable
private fun RowScope.RefRow(
  row: BranchRow.Ref,
  git: GitState,
  tree: BranchTree,
  isSelected: Boolean,
) {
  val repository = tree.repository
  Icon(
    iconOf(row.ref, repository),
    start = BranchesLook.handleStart + BranchesLook.indent * row.depth,
  )
  // What the arrow leaves: the tracked branch gets shorter first, then the name.
  Row(Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically) {
    Row(verticalAlignment = Alignment.CenterVertically) {
      Name(row.text, tree, Islands.text, Modifier.weight(1f, fill = false))
      if (row.ref.kind == GitRefKind.LOCAL) CommitCounts(git, repository, row.ref.name)
    }
    val tracked = repository.tracked[row.ref.name]?.takeIf { row.ref.kind == GitRefKind.LOCAL }
    BasicText(
      tracked.orEmpty(),
      Modifier.weight(1f).padding(start = 10.dp),
      style =
        LocalClientFonts.current.label(secondaryColor(isSelected)).copy(textAlign = TextAlign.End),
      maxLines = 1,
      overflow = TextOverflow.Ellipsis,
    )
  }
  Arrow()
}

@Composable
private fun CommitCounts(git: GitState, repository: GitRepository, branch: String) {
  val incoming = git.incoming[repository.id]?.get(branch)
  val outgoing = git.outgoing[repository.id]?.get(branch)?.takeIf { it > 0 }
  if (incoming != null)
    CommitCount("icons/new/changesUpdate@12x12.svg", incoming, Islands.incomingCommits, 10)
  if (outgoing != null)
    CommitCount(
      "icons/new/changesPush@12x12.svg",
      outgoing,
      Islands.outgoingCommits,
      if (incoming == null) 10 else 2,
    )
}

/** `GitBranchesTreeIconProvider.forRef`. */
private fun iconOf(ref: GitRef, repository: GitRepository): String {
  val isCurrent = ref == repository.current
  val isFavorite = ref in repository.favorites
  return when {
    isCurrent && isFavorite -> "icons/new/currentBranchFavoriteLabel.svg"
    isCurrent -> "icons/new/currentBranchLabel.svg"
    isFavorite -> "expui/nodes/star.svg"
    ref.kind == GitRefKind.TAG -> "icons/new/branchLabel.svg"
    else -> "expui/general/vcs.svg"
  }
}

@Composable
private fun secondaryColor(isSelected: Boolean) =
  if (isSelected) Islands.text else BranchesLook.gray

@Composable
private fun Icon(path: String?, start: Int, gap: Int = 6) {
  Box(Modifier.padding(start = start.dp, end = gap.dp).size(16.dp)) {
    path?.let { LocalIcons.current.painter(it) }?.let { Image(it, null, Modifier.size(16.dp)) }
  }
}

/** As wide as its text: what is right of it gets the rest. [tree] marks what was typed. */
@Composable
private fun Name(
  text: String,
  tree: BranchTree?,
  color: Color,
  modifier: Modifier = Modifier,
) =
  MatchedText(
    text,
    "",
    { tree?.matchedRanges(it).orEmpty() },
    LocalClientFonts.current.label(color),
    hasProblems = false,
    modifier,
  )

@Composable
private fun Arrow() {
  LocalIcons.current.painter("expui/general/chevronRight.svg")?.let {
    Image(it, null, Modifier.padding(start = 4.dp).size(16.dp))
  }
}

/** `GitIncomingOutgoingUi`: 0 is a branch with commits that aren't fetched yet. */
@Composable
private fun CommitCount(icon: String, count: Int, color: Color, start: Int) {
  Spacer(Modifier.width(start.dp))
  LocalIcons.current.painter(icon)?.let { Image(it, null, Modifier.size(12.dp)) }
  if (count > 0)
    BasicText(
      if (count > 99) "99+" else "$count",
      Modifier.padding(start = 1.dp),
      style = LocalClientFonts.current.small(color),
      maxLines = 1,
    )
}

/** Waits for what [ask] gets, which comes on another thread. */
internal suspend fun <T> answer(ask: ((T) -> Unit) -> Unit): T {
  val answer = CompletableDeferred<T>()
  ask { answer.complete(it) }
  return answer.await()
}

private object BranchesLook {
  val minimum = DpSize(375.dp, 312.dp)
  val radius = 8.dp
  val dragHeight = 12.dp
  val searchHeight = 36.dp
  val treeTop = 5.dp
  val treeBottom = 12.dp
  val rowHeight = 24.dp
  val selectionInset = 12.dp

  // From the selection's left edge, in dp.
  const val handleStart = 30
  const val indent = 19

  /** `JBColor.GRAY`. */
  val gray = Color(0xFF808080)
}
