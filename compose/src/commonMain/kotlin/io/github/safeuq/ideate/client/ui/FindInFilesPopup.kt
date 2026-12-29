package io.github.safeuq.ideate.client.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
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
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.PopupPositionProvider
import io.github.safeuq.ideate.client.IdeateBundle
import io.github.safeuq.ideate.client.kernel.FindInFilesQuery
import io.github.safeuq.ideate.client.kernel.FindInFilesRow
import io.github.safeuq.ideate.client.kernel.FindInFilesScope
import io.github.safeuq.ideate.client.session.ClientSession
import io.github.safeuq.ideate.client.session.EditorScheme
import io.github.safeuq.ideate.client.session.FindInFilesOpen
import io.github.safeuq.ideate.client.session.FleetRpc
import io.github.safeuq.ideate.client.session.PopupList
import io.github.safeuq.ideate.client.session.PopupRow
import io.github.safeuq.ideate.client.session.SearchSettings
import io.github.safeuq.ideate.client.session.TextOptions
import io.github.safeuq.ideate.client.session.TextScope
import io.github.safeuq.ideate.client.ui.component.AppPopup
import io.github.safeuq.ideate.client.ui.component.BottomUp
import io.github.safeuq.ideate.client.ui.component.CheckboxRow
import io.github.safeuq.ideate.client.ui.component.DefaultButton
import io.github.safeuq.ideate.client.ui.component.DialogFrame
import io.github.safeuq.ideate.client.ui.component.FieldLook
import io.github.safeuq.ideate.client.ui.component.FixedSizeButton
import io.github.safeuq.ideate.client.ui.component.HelpTooltip
import io.github.safeuq.ideate.client.ui.component.IconButton
import io.github.safeuq.ideate.client.ui.component.IconButtonLook
import io.github.safeuq.ideate.client.ui.component.LayerPopup
import io.github.safeuq.ideate.client.ui.component.LocalDock
import io.github.safeuq.ideate.client.ui.component.LocalPopupHost
import io.github.safeuq.ideate.client.ui.component.OutlinedButton
import io.github.safeuq.ideate.client.ui.component.PopupFrame
import io.github.safeuq.ideate.client.ui.component.SearchTextField
import io.github.safeuq.ideate.client.ui.component.SplitPane
import io.github.safeuq.ideate.client.ui.component.TextField
import io.github.safeuq.ideate.client.ui.component.TooltipAlignment
import io.github.safeuq.ideate.client.ui.component.WindowKeys
import io.github.safeuq.ideate.client.ui.component.disabledIconFilter
import io.github.safeuq.ideate.client.ui.component.fieldFrame
import io.github.safeuq.ideate.client.ui.component.isDockedAtBottom
import io.github.safeuq.ideate.client.ui.component.isNarrowWindow
import io.github.safeuq.ideate.client.ui.component.isNewLineStroke
import io.github.safeuq.ideate.client.ui.component.keep
import io.github.safeuq.ideate.client.ui.component.popupContainer
import io.github.safeuq.ideate.client.ui.component.uncutDockTop
import io.github.safeuq.ideate.client.ui.dialog.DialogAction
import io.github.safeuq.ideate.client.ui.dialog.MessageDialog
import io.github.safeuq.ideate.client.ui.dialog.MessageKind
import io.github.safeuq.ideate.client.ui.keymap.KeyContext
import io.github.safeuq.ideate.client.ui.keymap.KeymapDispatcher
import io.github.safeuq.ideate.client.ui.popup.ClientListPopupView
import io.github.safeuq.ideate.client.ui.theme.Islands
import io.github.safeuq.ideate.client.ui.theme.LafManager
import io.github.safeuq.ideate.client.ui.theme.LocalClientFonts
import io.github.safeuq.ideate.client.ui.theme.label
import io.github.safeuq.ideate.client.ui.theme.medium
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.JsonElement

/**
 * IntelliJ's Find in Files popup (`FindPopupPanel`, platform/lang-impl/src/com/intellij/find/impl):
 * the title and match count with the file mask and the filter, the search field with Cc / W / .*,
 * the scope row, a row per match, and the selected match in its file. Each change of the query or
 * options waits 100 ms, as `FindPopupPanel` reschedules, then starts a new `findByModel` in place
 * of the running one.
 *
 * On the desktop it is a window of its own that can be pinned beside the editor; elsewhere a layer
 * over the window, which closes with each chosen match (deviation D60).
 *
 * Docked ([LocalDock], deviation D100) its parts are, from top to bottom: the title, the preview,
 * the results with the first match lowest, the fields, the scope, the buttons.
 */
@Composable
internal fun FindInFilesPopup(
  opened: FindInFilesOpen,
  session: ClientSession,
  scheme: EditorScheme?,
  top: Dp,
  screenHeight: Dp,
  /** The selected editor's find bar, while it is open. */
  findBar: () -> FindBarState? = { null },
  onChosen: () -> Unit,
) {
  val replace = opened.replace
  val popupHost = LocalPopupHost.current
  val framed = popupHost.framesPopups
  val pinned = framed && SearchSettings.pinFindInPath
  val density = LocalDensity.current
  val focus = remember { FocusRequester() }
  val textFocus = remember { TextFocus() }
  val last = remember { session.lastFindInFiles() }
  var query by remember { mutableStateOf(last.query) }
  var replacement by remember { mutableStateOf(last.replacement.orEmpty()) }
  var options by remember {
    mutableStateOf(TextOptions(last.matchCase, last.wholeWords, last.regex))
  }
  // `FindInProjectUtil.initStringToFindFromDataContext`, also when opened again while pinned: the
  // selection, else the find bar's text, else what is there.
  remember(opened.asked) {
    val bar = findBar().takeIf { opened.query.isEmpty() }
    query = bar?.options?.query ?: searchTextFrom(opened.query, options.regex) ?: query
    if (bar != null && replace) replacement = bar.replacement
  }
  var context by remember { mutableStateOf(last.context) }
  var masked by remember { mutableStateOf(last.fileMask != null) }
  // FindSettings.recentFileMasks, else the language masks, which the backend knows.
  var languageMasks by remember { mutableStateOf(emptyList<String>()) }
  val recentMasks = remember { SearchSettings.recentFileMasks?.reversed() }
  val masks = recentMasks ?: languageMasks
  var typedMask by remember { mutableStateOf<String?>(null) }
  val mask = typedMask ?: masks.firstOrNull().orEmpty()
  DisposableEffect(Unit) {
    val job = session.languageFileMasks { languageMasks = it }
    onDispose { job?.cancel() }
  }
  val directories = remember { session.findDirectories() }
  var scope by remember { mutableStateOf(last.scope) }
  var modules by remember { mutableStateOf(emptyList<String>()) }
  DisposableEffect(Unit) {
    val job = session.projectModules { modules = it }
    onDispose { job?.cancel() }
  }
  var scopes by remember { mutableStateOf<List<TextScope>?>(null) }
  val scopeModel = remember { FleetRpc.newUid() }
  DisposableEffect(Unit) {
    val job =
      session.findScopes(scopeModel) { info ->
        // The last search's scope has another id in each popup (`FindModel.customScopeName`).
        val named = (scope as? FindInFilesScope.Custom)?.takeIf { scopes == null }?.name
        scopes = info.scopes
        // shortcut: one that asks for a class or a list first isn't asked for again; the project
        // is searched then. Ask when someone misses it.
        if (named != null)
          scope =
            info.scopes
              .firstOrNull { it.name == named && !it.asksFirst }
              ?.let { FindInFilesScope.Custom(it.id, it.name) } ?: FindInFilesScope.Project
        // The one just made in the Scopes dialog.
        val made = info.scopes.firstOrNull { it.id == info.selectedId }
        if (made != null && scope is FindInFilesScope.Custom)
          scope = FindInFilesScope.Custom(made.id, made.name)
      }
    onDispose { job?.cancel() }
  }
  // `FrontendScopeChooser.awaitScopeSelection`: the backend still asks what the scope is.
  var asked by remember { mutableStateOf<String?>(null) }
  val scopeAsks =
    (scope as? FindInFilesScope.Custom)?.let { scopes == null || asked == it.id } ?: false
  // The backend searches all files, libraries too, for a scope it doesn't know.
  val noScope =
    (scope as? FindInFilesScope.Custom)?.let { custom -> scopes?.none { it.id == custom.id } }
      ?: false
  var newTab by remember { mutableStateOf(SearchSettings.findOptions.newTab) }
  var preserveCase by remember { mutableStateOf(last.preserveCase) }
  val replaces by rememberUpdatedState(replace)
  // FindPopupPanel.saveSettings, whatever closes the popup. It reads the states themselves: the
  // last key can come in the frame that closes it.
  DisposableEffect(Unit) {
    onDispose {
      val used = typedMask ?: (recentMasks ?: languageMasks).firstOrNull()
      // Without the language masks the list would stay at this one mask.
      if (masked && !used.isNullOrBlank() && (recentMasks ?: languageMasks).isNotEmpty())
        SearchSettings.addRecentFileMask(used, languageMasks)
      // FindManagerImpl.changeGlobalSettings
      recentSearches.add(query)
      if (replaces) recentReplacements.add(replacement)
      session.keepFindInFiles(
        FindInFilesQuery(
          query,
          options.matchCase,
          options.words,
          options.regex,
          context,
          used.orEmpty().takeIf { masked },
          scope,
          replacement,
          preserveCase,
        ),
        replaces,
        newTab,
      )
    }
  }
  // FindPopupPanel.getValidationInfo: nothing is searched while one of these is wrong.
  val maskProblem = if (masked) fileMaskProblem(mask) else null
  var noDirectory by remember { mutableStateOf(false) }
  /** What the last Replace couldn't do, under the list. */
  var notReplaced by remember { mutableStateOf<String?>(null) }
  var replaceError by remember { mutableStateOf<String?>(null) }
  var replaceAllAsked by remember { mutableStateOf<FindInFilesQuery?>(null) }
  var replacing by remember { mutableStateOf(false) }
  val scopeOfReplace = rememberCoroutineScope()
  val preview = remember { PopupPreview() }
  val rows = remember { mutableStateListOf<FindInFilesRow>() }
  var selection by remember { mutableStateOf(RowSelection()) }
  var searching by remember { mutableStateOf(false) }
  val listState = rememberLazyListState()
  val paging = remember { FindInFilesPaging(FindInFilesPaging.PAGE_SIZE) }
  var countText by remember { mutableStateOf("") }
  fun findQuery(newText: String) =
    FindInFilesQuery(
      query,
      options.matchCase,
      options.words,
      options.regex,
      context,
      mask.takeIf { masked },
      scope,
      newText.takeIf { replace },
      preserveCase,
    )
  fun nearEnd(): Boolean {
    val info = listState.layoutInfo
    val last = info.visibleItemsInfo.lastOrNull() ?: return true
    // Rows are all one height, so the rows below the last visible one are that many rows.
    val yetToScroll =
      (info.totalItemsCount - 1 - last.index) * last.size + last.offset + last.size -
        info.viewportEndOffset
    return nearListEnd(yetToScroll, info.viewportEndOffset - info.viewportStartOffset)
  }
  // FindPopupPanel.canSearchThisString: without a text, the first line of each file of the mask.
  val searchable = query.isNotEmpty() || !replace && masked && mask.isNotEmpty()
  LaunchedEffect(
    query,
    options,
    context,
    masked,
    mask.takeIf { masked },
    scope,
    noScope,
    scopeAsks,
    replace,
  ) {
    noDirectory = false
    notReplaced = null
    rows.clear()
    selection = RowSelection()
    paging.resetForFreshSearch()
    countText = ""
    if (!searchable || maskProblem != null || noScope || scopeAsks)
      return@LaunchedEffect run { searching = false }
    // Searching from the first key, so "Nothing found" doesn't flash during the wait.
    searching = true
    delay(DEBOUNCE_MS)
    // The new text doesn't change what is found, so typing it doesn't search again.
    val findQuery = findQuery("")
    // FindPopupResultsAutoloadHandler: no "+" while a pass streams its rows; at a pass's end "+"
    // while more can load.
    fun updateCount(incomplete: Boolean) {
      if (paging.matchCount > 0)
        countText = matchCountText(paging.matchCount, paging.fileCount, incomplete)
    }
    try {
      // FindPopupResultsAutoloadHandler: a fresh pass, then load-more passes with a bigger cap
      // when the list is scrolled near its end or doesn't fill its viewport.
      var loadMore = false
      while (true) {
        if (loadMore) paging.beginLoadMorePass(rows.size)
        paging.beginPass()
        val maxUsages = paging.currentMaxUsages
        searching = true
        // Rows come on a background thread; this effect adds them on the UI thread. A null ends.
        val arrived = Channel<FindInFilesRow?>(Channel.UNLIMITED)
        val running =
          session.findInFiles(
            findQuery,
            maxUsages,
            onRow = { arrived.trySend(it) },
            onEnd = { arrived.trySend(null) },
            onNoDirectory = { noDirectory = true },
          )
        var occurrences = 0
        try {
          for (row in arrived) {
            if (row == null || occurrences >= maxUsages) break
            val at = paging.addRow(rows, row, occurrences++)
            // Until another is chosen, it is the first row, whichever that is.
            if (at != null && selection != RowSelection()) selection = selection.afterInsert(at)
            updateCount(incomplete = false)
          }
        } finally {
          running?.cancel()
        }
        paging.recordPassFinished(loadMore, rows.size, occurrences, maxUsages)
        searching = false
        updateCount(incomplete = !paging.isExhausted)
        if (paging.isExhausted || rows.isEmpty()) break
        // Let the list lay out the new rows before deciding (FindPopupResultsAutoloadHandler :453).
        withFrameNanos {}
        if (paging.autoloadStalled) {
          // No more autoload (FindPopupSearchState.autoloadStalled); as FindPopupPanel's scroll bar
          // listener, a scroll that ends near the end still loads more. A list that fits its
          // viewport never scrolls, so it stops here, as in IntelliJ.
          snapshotFlow { listState.firstVisibleItemIndex to listState.firstVisibleItemScrollOffset }
            .drop(1)
            .first { nearEnd() }
        } else if (!nearEnd()) snapshotFlow { nearEnd() }.first { it }
        loadMore = true
      }
    } finally {
      searching = false
    }
  }
  LaunchedEffect(selection) {
    val visible = listState.layoutInfo.visibleItemsInfo
    if (visible.isEmpty()) return@LaunchedEffect
    if (selection.lead < visible.first().index) listState.scrollToItem(selection.lead)
    if (selection.lead > visible.last().index)
      listState.scrollBy(((selection.lead - visible.last().index) * visible.last().size).toFloat())
  }
  fun choose(row: FindInFilesRow, inRightSplit: Boolean = false) {
    if (pinned) popupHost.focusOwner() else session.closeFindInFiles()
    session.openFindResult(row, inRightSplit)
    onChosen()
  }
  /** `getSelectedUsages`, from the first to the last. */
  val chosen = selection.rows.sorted().mapNotNull(rows::getOrNull)
  /** The rows of the file move with what was typed in its preview; the chosen ones after that. */
  fun rowsTyped(fileId: JsonElement, change: TextChange): List<FindInFilesRow> {
    val moved = rowsAfterTyping(rows, fileId, change)
    rows.clear()
    rows.addAll(moved)
    paging.rowsMoved(rows)
    return selection.rows.sorted().mapNotNull(rows::getOrNull)
  }
  /** `myReplaceSelectedButton`: the chosen matches, then the row after them is selected. */
  fun replaceSelected() {
    if (replacing || chosen.isEmpty()) return
    replacing = true
    notReplaced = null
    val next = selection.rows.min()
    val replaceQuery = findQuery(replacement)
    scopeOfReplace.launch {
      val popup = coroutineContext.job
      try {
        // Closing the popup must not leave a part of the files without the change.
        withContext(NonCancellable) {
          // The last letters can be on their way to the screen: their matches move first.
          val typed = preview.key?.let { session.typedInPreview(it) }
          // Not when another search's rows are here now.
          if (chosen.any { row -> rows.none { it === row } }) return@withContext
          val change = typed?.let { (text, caret) -> preview.typed(text, caret) }
          val toReplace =
            if (change == null) chosen else rowsTyped(requireNotNull(preview.fileId), change)
          val outcome =
            replaceInFiles(toReplace, { session.replaceInFile(it, replaceQuery) }) { changes ->
              // Not when another search's rows are here now.
              if (rows.none { row -> changes.made.any { it.first === row } }) return@replaceInFiles
              preview.replaced(changes)
              val left =
                changes.made.asReversed().fold(rows.toList()) { all, (row, change) ->
                  rowsAfterReplace(all, row, change)
                }
              // The ones still to do stay chosen.
              val stillChosen = left.indices.filter { at -> toReplace.any { it === left[at] } }
              rows.clear()
              rows.addAll(left)
              paging.rowsMoved(rows)
              selection =
                if (stillChosen.isEmpty()) RowSelection(next.coerceIn(0, maxOf(rows.lastIndex, 0)))
                else RowSelection(stillChosen.first(), rows = stillChosen.toSet())
            }
          replaceError = outcome.malformed
          notReplaced = outcome.problem
          if (!popup.isActive) (outcome.malformed ?: outcome.problem)?.let(session::showNotice)
        }
      } finally {
        replacing = false
      }
    }
  }
  fun replaceAllNow(replaceQuery: FindInFilesQuery) {
    session.replaceAllInFiles(replaceQuery)
    session.closeFindInFiles()
  }
  /** `FindPopupPanel.doOK`: asks only with matches in more than one file. */
  fun replaceAll() {
    val row = rows.firstOrNull() ?: return
    val replaceQuery = findQuery(replacement)
    replaceError = replaceAllProblem(row, replaceQuery)
    if (replaceError != null) return
    if (rows.size > 1 && paging.fileCount != 1) replaceAllAsked = replaceQuery
    else replaceAllNow(replaceQuery)
  }
  val canOpenInWindow = searchable && maskProblem == null && !noDirectory && !noScope && !scopeAsks
  /** `myOKButton`: needs no match, as in JetBrains Client. */
  fun openInWindow() {
    if (!canOpenInWindow) return
    session.openInFindWindow(findQuery(replacement), newTab)
    session.closeFindInFiles()
  }
  // The second and third line of a field.
  fun moreLines(text: String) = FindLooks.fieldLine * minOf(text.count { it == '\n' }, 2)
  val otherRows =
    FindLooks.chromeHeight +
      moreLines(query) +
      if (replace) FindLooks.replaceRow + moreLines(replacement) else 0.dp
  val roomForBoth = screenHeight - top - otherRows
  val fitsBoth = framed || roomForBoth - FindLooks.listHeight >= FindLooks.lowestPreview
  var isPreviewFocused by remember { mutableStateOf(false) }
  // Docked, with the keyboard open to type in the preview: without its view that would close again.
  val isPreviewAlone = !fitsBoth && isPreviewFocused
  val previewHeight =
    minOf(
      if (isPreviewAlone) maxOf(roomForBoth, 0.dp) else roomForBoth - FindLooks.listHeight,
      FindLooks.previewHeight,
    )
  // A low window, or a phone with the keyboard up, has the list alone.
  val previewFits = fitsBoth || isPreviewAlone
  val selectedRow = chosen.firstOrNull()
  val inOneFile = chosen.all { it.fileId == selectedRow?.fileId }
  PreviewedFile(
    preview,
    selectedRow.takeIf { previewFits && inOneFile },
    chosen,
    session,
    isReplacing = replacing,
    onTyped = ::rowsTyped,
  )
  fun submit(inRightSplit: Boolean = false) {
    // `navigateToSelectedUsage` opens the last one of several.
    if (replace) replaceSelected() else chosen.lastOrNull()?.let { choose(it, inRightSplit) }
  }
  /** [down] rows further with Down: -1 when the first match is the lowest one. */
  val scopeKeys = remember { mutableMapOf<Key, () -> Unit>() }
  fun onKey(event: KeyEvent, down: Int = 1): Boolean {
    // The field's own key (SearchTextArea.NewLineAction).
    if (event.type != KeyEventType.KeyDown || isNewLineStroke(event)) return false
    if (FindModeKeys(session::setFindInFilesMode).take(event)) return true
    if (isMnemonic(event)) {
      textToggleFor(event.key, options)?.let {
        options = it
        return true
      }
      scopeKeys[event.key]?.let {
        it()
        return true
      }
    }
    when (event.key) {
      Key.DirectionUp,
      Key.DirectionDown -> {
        val step = if (event.key == Key.DirectionDown) down else -down
        selection = RowSelection((selection.lead + step).coerceIn(0, maxOf(rows.lastIndex, 0)))
      }
      Key.Enter,
      Key.NumPadEnter ->
        when {
          replace && event.isShiftPressed && event.isAltPressed -> replaceAll()
          if (IS_MAC) event.isMetaPressed else event.isCtrlPressed -> openInWindow()
          else -> submit(opensInRightSplit(event))
        }
      Key.Escape -> session.closeFindInFiles()
      else -> return false
    }
    return true
  }
  fun panelKey(event: KeyEvent): Boolean =
    panelKeyInPreview(
      event,
      replace,
      preview.lookupShown,
      switchMode = {
        val file = preview.editor(session.state.value)
        val selected = file?.run { text.substring(selectionStart, selectionEnd) }.orEmpty()
        query = searchTextFrom(selected, options.regex) ?: query
        session.setFindInFilesMode(it)
      },
      onKey = { onKey(it) },
    )
  val problem =
    maskProblem
      ?: IdeateBundle.message("find.in.files.no.directory").takeIf { noDirectory }
      ?: IdeateBundle.message("find.in.files.no.scope").takeIf { noScope }
  val emptyText =
    when {
      searching || scopeAsks -> null
      problem != null && (query.isNotEmpty() || framed) -> problem
      searchable -> "Nothing found"
      framed && !masked -> IdeateBundle.message("find.in.files.empty")
      else -> null
    }
  val list: @Composable (Modifier) -> Unit = { modifier ->
    LazyColumn(
      state = listState,
      reverseLayout = isDockedAtBottom(),
      modifier =
        modifier.fillMaxWidth().selectsRows(listState, rows.size, { selection }) { selection = it },
    ) {
      items(rows.size) { position ->
        ResultRow(
          rows[position],
          rows.getOrNull(position - 1),
          position in selection.rows,
          // A click shows the match in the preview or chooses the one to replace; without a
          // preview it opens the match.
          onClick = {
            if (replace || previewFits) selection = RowSelection(position)
            else choose(rows[position])
          },
          onDoubleClick = { choose(rows[position]) }.takeIf { previewFits },
          Modifier.opensInRightSplit { choose(rows[position], inRightSplit = true) },
        )
      }
    }
  }
  val selectedPreview: @Composable (Modifier) -> Unit = { modifier ->
    // Until the next file is here, the match isn't marked in the last one's text.
    if (selectedRow != null) {
      val isDocked = isDockedAtBottom()
      DisposableEffect(Unit) { onDispose { isPreviewFocused = false } }
      PopupPreviewView(
        preview,
        chosen,
        scheme,
        session,
        findQuery(replacement),
        modifier
          .onFocusChanged { isPreviewFocused = isDocked && it.hasFocus }
          .onPreviewKeyEvent(::panelKey),
        titleStart = if (framed) 24.dp else 16.dp,
      )
    }
  }
  val fieldPlace: @Composable (focused: Boolean) -> Modifier = { focused ->
    if (framed) Modifier.searchAreaFrame(focused)
    else Modifier.padding(horizontal = 14.dp, vertical = 2.dp)
  }
  val iconGap = if (framed) FindLooks.iconGap else 2.dp
  var listShare by remember { mutableFloatStateOf(FindLooks.LIST_SHARE) }
  // In a window of its own the popup keeps its width.
  val isNarrow = !framed && isNarrowWindow()
  FindInFilesWindow(opened, session, top, { onKey(it) }) { modifier ->
    val dock = LocalDock.current
    val isDocked = dock != null
    // The popup's height without the list, which the list's own height doesn't change.
    var heightAroundList by remember { mutableIntStateOf(0) }
    var listHeight by remember { mutableIntStateOf(0) }
    /** As many rows as fit, less a part of one when the popup would end inside the editor tabs. */
    fun dockedListHeight(most: Dp): Dp =
      with(density) {
        val wanted = minOf(most, FindLooks.rowHeight * rows.size + FindLooks.listPadding * 2)
        val top = dock!!.bottom - heightAroundList - wanted.roundToPx()
        (wanted - (uncutDockTop(top) - top).toDp()).coerceAtLeast(0.dp)
      }
    fun onFieldKey(event: KeyEvent) = onKey(event, if (isDocked) -1 else 1)
    val fonts = LocalClientFonts.current
    LaunchedEffect(opened.asked) { focus.requestFocus() }
    Column(
      Modifier.onSizeChanged {
          heightAroundList = it.height - if (rows.isEmpty() || isPreviewAlone) 0 else listHeight
        }
        .then(
          if (framed || isDocked) Modifier
          else Modifier.heightIn(max = maxOf(screenHeight - top - FindLooks.bottomGap, 0.dp)),
        )
        .then(modifier),
    ) {
      val corner = if (isDocked) 0.dp else FindLooks.radius
      Row(
        Modifier.fillMaxWidth()
          .background(
            Islands.color("ComplexPopup.Header.background"),
            RoundedCornerShape(topStart = corner, topEnd = corner),
          )
          .then(
            if (framed) Modifier.height(FindLooks.titleHeight).padding(start = 21.dp, end = 15.dp)
            else Modifier.height(FindLooks.rowHeight + 8.dp).padding(horizontal = 12.dp),
          ),
        verticalAlignment = Alignment.CenterVertically,
      ) {
        BasicText(
          if (replace) IdeateBundle.message("find.in.files.replace.title") else "Find in Files",
          style = fonts.label(Islands.text).copy(fontWeight = FontWeight.Bold),
        )
        Spacer(Modifier.width(12.dp))
        BasicText(
          // "24 matches in 1 file": no room for the files.
          if (isNarrow) countText.substringBefore(" in ") else countText,
          Modifier.weight(1f),
          style = fonts.label(Islands.textSecondary),
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
        )
        CheckboxRow(IdeateBundle.message("find.in.files.mask"), masked) { masked = it }
        Spacer(Modifier.width(6.dp))
        ChoiceField(
          mask,
          masks.map { PopupRow(null, it) },
          { typedMask = it.text },
          Modifier.width(FindLooks.maskWidth),
          enabled = masked,
          error = maskProblem != null,
          onType = { typedMask = it },
        )
        Spacer(Modifier.width(12.dp))
        FindMenu(
          "expui/general/filter.svg",
          IdeateBundle.message("find.filter"),
          contextEntries(context) { context = it },
          badge = context != SearchContext.ANYWHERE,
        )
        if (framed) {
          Spacer(Modifier.width(6.dp))
          HelpTooltip(IdeateBundle.message("find.in.files.pin"), TooltipAlignment.BOTTOM) {
            IconButton(
              "expui/general/pin.svg",
              IdeateBundle.message("find.in.files.pin"),
              SearchSettings::togglePinFindInPath,
              selected = pinned,
            )
          }
        }
      }
      if (framed || isDocked)
        Box(Modifier.fillMaxWidth().height(1.dp).background(Islands.separator))
      Column(
        Modifier.weight(1f, fill = framed),
        if (isDocked) BottomUp else Arrangement.Top,
      ) {
        Column {
          key(opened.asked) {
            SearchTextField(
              query,
              { query = it },
              Modifier.focusRequester(focus)
                .onFocusChanged { textFocus.search = it.hasFocus }
                .onPreviewKeyEvent(::onFieldKey)
                .then(fieldPlace(textFocus.search)),
              iconGap = iconGap,
              placeholder = "",
              undecorated = true,
              history = recentSearches,
              onSubmit = { submit() },
              selectAllAtStart = true,
              newLines = true,
              trailing = { TextToggles(options, { options = it }, spaced = framed) },
            )
          }
          if (replace)
            SearchTextField(
              replacement,
              { replacement = it },
              Modifier.onFocusChanged { textFocus.replace = it.hasFocus }
                .onPreviewKeyEvent(::onFieldKey)
                .then(fieldPlace(textFocus.replace)),
              iconGap = iconGap,
              placeholder = IdeateBundle.message("find.replace"),
              undecorated = true,
              history = recentReplacements,
              onSubmit = { submit() },
              newLines = true,
              trailing = {
                FieldToggle(
                  "preserveCase",
                  IdeateBundle.message("find.preserve.case"),
                  preserveCase,
                ) {
                  preserveCase = !preserveCase
                }
              },
            )
          // The empty place of the replace field.
          if (framed && !replace) Spacer(Modifier.height(4.dp))
          ScopeRow(
            scope,
            modules,
            scopes.orEmpty(),
            directories,
            chooseDirectory = session::chooseDirectory,
            editScopes = { session.editScopes(it, scopeModel) },
            ask = { id ->
              asked = id
              session.performScopeSelection(id)
              if (asked == id) asked = null
            },
            // `updateScopeDetailsPanel`: another scope's fields, and the focus is in a text field.
            onTab = { if (!textFocus.search && !textFocus.replace) focus.requestFocus() },
            framed = framed,
            keys = scopeKeys,
          ) {
            scope = it
          }
        }
        // Docked with nothing to show, the line under the title is enough.
        if (!framed && (!isDocked || rows.isNotEmpty() || emptyText != null))
          Box(Modifier.fillMaxWidth().height(1.dp).background(Islands.separator))
        if (framed)
          // FindPopupPanel's OnePixelSplitter: without a match the list's text has all the room.
          Box(Modifier.weight(1f).fillMaxWidth(), Alignment.Center) {
            if (rows.isEmpty()) emptyText?.let { EmptyText(it, problem != null) }
            else
              SplitPane(
                stacked = true,
                listShare,
                { listShare = it },
                gap = 1.dp,
                gapColor = Islands.separator,
                gapInset = FindLooks.dividerInset,
                first = {
                  list(Modifier.fillMaxSize().padding(start = 1.dp, end = 1.dp, bottom = 4.dp))
                },
                second = { selectedPreview(Modifier.fillMaxSize()) },
              )
          }
        else {
          if (!isPreviewAlone && (!isDocked || rows.isNotEmpty()))
            list(
              // What the other rows leave, so that the buttons are always seen.
              Modifier.weight(1f, fill = false)
                .onSizeChanged { listHeight = it.height }
                .heightIn(
                  // The list keeps its height, so the preview and the buttons stay where they are.
                  // Docked, nothing under the list moves with it.
                  min =
                    if (rows.isEmpty() || isDocked) 0.dp
                    else minOf(FindLooks.listHeight, maxOf(screenHeight - top - otherRows, 0.dp)),
                  max =
                    when {
                      isDocked ->
                        dockedListHeight(if (previewFits) FindLooks.listHeight else screenHeight)
                      previewFits -> FindLooks.listHeight
                      else -> screenHeight * 0.6f
                    },
                )
                .padding(vertical = FindLooks.listPadding),
            )
          if (rows.isEmpty())
            emptyText?.let {
              EmptyText(it, problem != null, Modifier.padding(horizontal = 16.dp, vertical = 12.dp))
            }
          if (previewFits && selectedRow != null) {
            Box(Modifier.fillMaxWidth().height(1.dp).background(Islands.separator))
            selectedPreview(Modifier.height(previewHeight))
          }
        }
      }
      if (!framed) Box(Modifier.fillMaxWidth().height(1.dp).background(Islands.separator))
      notReplaced?.let {
        BasicText(
          it,
          Modifier.padding(start = 12.dp, top = 8.dp, end = 12.dp),
          style = fonts.label(Islands.textError),
        )
      }
      FlowRow(
        Modifier.fillMaxWidth()
          .background(
            Islands.color("Popup.Advertiser.background"),
            RoundedCornerShape(bottomStart = corner, bottomEnd = corner),
          )
          .then(
            if (framed) Modifier.padding(start = 19.dp, top = 8.dp, end = 22.dp, bottom = 8.dp)
            else Modifier.padding(horizontal = 12.dp, vertical = 5.dp),
          ),
        horizontalArrangement = Arrangement.spacedBy(if (framed) 9.dp else 6.dp, Alignment.End),
        // Between two lines as much as over and under them.
        verticalArrangement = Arrangement.spacedBy(5.dp),
        itemVerticalAlignment = Alignment.CenterVertically,
      ) {
        CheckboxRow(IdeateBundle.message("find.in.files.new.tab"), newTab) { newTab = it }
        Spacer(Modifier.weight(1f))
        BasicText(
          if (IS_MAC) "\u2318\u23CE" else "Ctrl+Enter",
          style = fonts.label(Islands.textDisabled),
        )
        OutlinedButton(
          IdeateBundle.message("find.in.files.open.in.window"),
          enabled = canOpenInWindow,
          onClick = ::openInWindow,
        )
        if (replace) {
          OutlinedButton(
            IdeateBundle.message("find.replace.all"),
            enabled = rows.isNotEmpty() && !replacing,
            onClick = ::replaceAll,
          )
          DefaultButton(
            IdeateBundle.message("find.in.files.replace.selected", chosen.size),
            enabled = chosen.isNotEmpty() && !replacing,
            onClick = ::replaceSelected,
          )
        }
      }
      replaceAllAsked?.let { replaceQuery ->
        val plus = if (paging.isExhausted) "" else "+"
        val close = { replaceAllAsked = null }
        MessageDialog(
          title = IdeateBundle.message("find.replace.all"),
          message =
            replaceAllQuestion(
              replaceQuery,
              "${paging.matchCount}$plus",
              "${paging.fileCount}$plus",
            ),
          kind = MessageKind.QUESTION,
          actions =
            listOf(
              DialogAction(IdeateBundle.message("find.replace")) { replaceAllNow(replaceQuery) },
              DialogAction(IdeateBundle.message("dialog.cancel"), isCancel = true, onClick = close),
            ),
          onCancel = close,
        )
      }
      replaceError?.let { message ->
        val ok = DialogAction(IdeateBundle.message("dialog.ok")) { replaceError = null }
        MessageDialog(
          title = IdeateBundle.message("find.replace.error"),
          message = message,
          kind = MessageKind.ERROR,
          actions = listOf(ok),
          onCancel = { replaceError = null },
          focused = ok,
        )
      }
    }
  }
}

/**
 * What holds [content]: a window of its own where popups have one (`FindPopupPanel.showUI`), with
 * its size and place kept per project; elsewhere a layer over the window, below [top].
 */
@Composable
private fun FindInFilesWindow(
  opened: FindInFilesOpen,
  session: ClientSession,
  top: Dp,
  onKey: (KeyEvent) -> Boolean,
  content: @Composable (Modifier) -> Unit,
) {
  val density = LocalDensity.current
  if (!LocalPopupHost.current.framesPopups)
    return LayerPopup(
      position =
        remember(top, density) {
          with(density) { SearchPosition(top.roundToPx(), FindLooks.bottomGap.roundToPx()) }
        },
      onDismissRequest = session::closeFindInFiles,
      docks = true,
    ) {
      content(
        (if (LocalDock.current != null) Modifier.fillMaxWidth()
          else Modifier.widthIn(max = FindLooks.width).fillMaxWidth().padding(horizontal = 8.dp))
          .popupContainer(FindLooks.radius),
      )
    }
  val places = LocalWindowBounds.current
  val project = session.state.value.project.projectId
  val bounds = remember { project?.let { places?.dialog(it, DIMENSION_KEY) } }
  Box(Modifier.fillMaxSize()) {
    AppPopup(
      remember(density) { BelowToolbar(with(density) { FindLooks.windowTop.roundToPx() }) },
      onDismissRequest = session::closeFindInFiles,
      frame =
        PopupFrame(
          pinned = SearchSettings.pinFindInPath,
          titleHeight = FindLooks.titleHeight,
          minimum = FindLooks.leastWindow,
          size = FindLooks.window,
          movable = true,
          dialog =
            DialogFrame(
              FindLooks.leastWindow,
              bounds,
              onClosed = { if (project != null) places?.saveDialog(project, DIMENSION_KEY, it) },
              toFront = opened.asked,
              // The main window's shortcuts don't work in it (`ComponentInModalWindowLikeContext`).
              keys = WindowKeys(preview = { false }, unhandled = onKey),
            ),
        ),
    ) {
      content(Modifier.fillMaxSize().popupContainer(FindLooks.radius))
    }
  }
}

/** Centred over the anchor, the main window, [top] px below its upper edge, on the screen. */
internal class BelowToolbar(private val top: Int) : PopupPositionProvider {
  override fun calculatePosition(
    anchorBounds: IntRect,
    windowSize: IntSize,
    layoutDirection: LayoutDirection,
    popupContentSize: IntSize,
  ): IntOffset =
    windowSize.keep(
      anchorBounds.center.x - popupContentSize.width / 2,
      anchorBounds.top + top,
      popupContentSize,
    )
}

/** Whether the search or the replace field has the focus. */
private class TextFocus {
  var search by mutableStateOf(false)
  var replace by mutableStateOf(false)
}

/** One of [ScopeRow]'s four; like a toolbar's button it never takes the focus. */
@Composable
private fun ScopeTab(
  title: String,
  selected: Boolean,
  enabled: Boolean = true,
  onSelect: () -> Unit,
) =
  Box(
    Modifier.alpha(if (enabled) 1f else DISABLED_SCOPE_ALPHA).focusProperties { canFocus = false },
  ) {
    TabbedPaneHeaderTab(title, selected, onSelect)
  }

/**
 * One of [ScopeRow]'s four in a window: `ActionButtonWithText` with `JBFont.medium` and the margins
 * of `FindPopupPanel.createScopeToolbar`, painted by `IdeaActionButtonLook`.
 */
@Composable
private fun ScopeButton(
  title: String,
  letter: Char,
  selected: Boolean,
  enabled: Boolean,
  onSelect: () -> Unit,
) {
  val interaction = remember { MutableInteractionSource() }
  val hovered by interaction.collectIsHoveredAsState()
  val pressed by interaction.collectIsPressedAsState()
  val state =
    when {
      enabled && (selected || pressed) -> "pressed"
      enabled && hovered -> "hover"
      else -> null
    }
  val underlined = title.indexOf(letter)
  Box(
    // 23 high in the middle of 34, rounded up as in Swing.
    Modifier.padding(end = 4.dp).height(FindLooks.scopeHeight).padding(top = 5.dp),
  ) {
    BasicText(
      buildAnnotatedString {
        append(title)
        if (underlined >= 0)
          addStyle(
            SpanStyle(textDecoration = TextDecoration.Underline),
            underlined,
            underlined + 1,
          )
      },
      Modifier.alpha(if (enabled) 1f else DISABLED_SCOPE_ALPHA)
        .height(23.dp)
        .then(
          if (state == null) Modifier
          else
            Modifier.background(
                Islands.color("ActionButton.${state}Background"),
                IconButtonLook.shape,
              )
              .border(
                1.dp,
                Islands.color("ActionButton.${state}BorderColor"),
                IconButtonLook.shape,
              ),
        )
        .hoverable(interaction, enabled)
        .focusProperties { canFocus = false }
        .clickable(interaction, indication = null, enabled = enabled, onClick = onSelect)
        .padding(horizontal = 6.dp, vertical = 4.dp),
      style = LocalClientFonts.current.medium(),
      maxLines = 1,
      softWrap = false,
    )
  }
}

/**
 * The place and frame of a text field in the window: `FindPopupPanel.configureTextAreaComponent`
 * with `DarculaTextBorder.paintDarculaSearchArea`, which fills the field only in a light theme.
 */
@Composable
private fun Modifier.searchAreaFrame(focused: Boolean): Modifier =
  padding(horizontal = 8.dp, vertical = 4.dp)
    .fieldFrame(
      focused,
      background = if (LafManager.currentTheme.isDark) Color.Transparent else null,
    )
    .padding(start = 4.dp, top = 2.dp, end = 2.dp, bottom = 2.dp)

/** In place of the rows: [text] says why there are none. */
@Composable
private fun EmptyText(text: String, error: Boolean, modifier: Modifier = Modifier) =
  BasicText(
    text,
    modifier,
    style = LocalClientFonts.current.label(if (error) Islands.textError else Islands.textSecondary),
  )

/**
 * `FindPopupScopeUIImpl`: the four scopes, then the selected one's own fields.
 *
 * The backend shows the dialogs of [chooseDirectory] (from a folder to the chosen one),
 * [editScopes] (from a scope's id to the chosen one's) and [ask], for a scope that needs a class or
 * a list first; the first two give null when cancelled.
 */
@Composable
internal fun ScopeRow(
  scope: FindInFilesScope,
  modules: List<String>,
  scopes: List<TextScope>,
  directories: List<String>,
  chooseDirectory: suspend (String) -> String?,
  editScopes: suspend (String) -> String?,
  ask: suspend (String) -> Unit,
  onTab: () -> Unit,
  /** In a window of its own: toolbar buttons with their letters underlined. */
  framed: Boolean = false,
  /** Gets the underlined letters, each with what it chooses. */
  keys: MutableMap<Key, () -> Unit> = mutableMapOf(),
  onScope: (FindInFilesScope) -> Unit,
) {
  val dialogs = rememberCoroutineScope()
  val directoryFocus = remember { FocusRequester() }
  val currentScopes by rememberUpdatedState(scopes)
  // Back on a scope chosen before, its module or folder is still there.
  var module by remember { mutableStateOf<String?>(null) }
  var directory by remember { mutableStateOf<FindInFilesScope.Directory?>(null) }
  var custom by remember { mutableStateOf<FindInFilesScope.Custom?>(null) }
  SideEffect {
    if (scope is FindInFilesScope.Module) module = scope.name
    if (scope is FindInFilesScope.Directory) directory = scope
    if (scope is FindInFilesScope.Custom) custom = scope
  }
  FlowRow(
    if (framed)
      Modifier.fillMaxWidth().padding(start = 21.dp, top = 4.dp, end = 21.dp, bottom = 4.dp)
    else Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 2.dp),
    itemVerticalAlignment = Alignment.CenterVertically,
  ) {
    fun chooseTab(chosen: FindInFilesScope) {
      onScope(chosen)
      onTab()
    }
    @Composable
    fun Tab(
      title: String,
      letter: Char,
      key: Key,
      selected: Boolean,
      enabled: Boolean = true,
      choose: () -> Unit,
    ) {
      SideEffect { if (framed && enabled) keys[key] = choose else keys.remove(key) }
      if (framed) ScopeButton(title, letter, selected, enabled, choose)
      else ScopeTab(title, selected, enabled, choose)
    }
    Tab(
      IdeateBundle.message("find.in.files.project"),
      'P',
      Key.P,
      scope == FindInFilesScope.Project,
    ) {
      chooseTab(FindInFilesScope.Project)
    }
    Tab(
      IdeateBundle.message("find.in.files.module"),
      'M',
      Key.M,
      scope is FindInFilesScope.Module,
      enabled = modules.isNotEmpty(),
    ) {
      (module ?: modules.firstOrNull())?.let { chooseTab(FindInFilesScope.Module(it)) }
    }
    Tab(
      IdeateBundle.message("find.in.files.directory"),
      'D',
      Key.D,
      scope is FindInFilesScope.Directory,
    ) {
      chooseTab(directory ?: FindInFilesScope.Directory(directories.firstOrNull().orEmpty()))
    }
    // `tryToSelectItem`: one that asks is never chosen by itself.
    val firstScope = scopes.firstOrNull { !it.separator && !it.asksFirst }
    Tab(
      IdeateBundle.message("find.in.files.scope"),
      'S',
      Key.S,
      scope is FindInFilesScope.Custom,
      enabled = firstScope != null,
    ) {
      (custom ?: firstScope?.let { FindInFilesScope.Custom(it.id, it.name) })?.let(::chooseTab)
    }
    Spacer(Modifier.width(if (framed) FindLooks.scopeGap else 8.dp))
    when (scope) {
      FindInFilesScope.Project,
      is FindInFilesScope.File -> {}
      is FindInFilesScope.Module ->
        ChoiceField(
          scope.name,
          modules.map { PopupRow(null, it) },
          { onScope(FindInFilesScope.Module(it.text)) },
          Modifier.width(FindLooks.scopeWidth),
        )
      is FindInFilesScope.Custom -> {
        // A separator is the heading of the row after it.
        val rows = scopes.zip(listOf(null) + scopes).filter { !it.first.separator }
        val choices = rows.map { (entry, before) ->
          PopupRow(null, entry.name, header = before?.takeIf { it.separator }?.name)
        }
        ChoiceField(
          scope.name,
          choices,
          { row ->
            val entry = rows[choices.indexOf(row)].first
            onScope(FindInFilesScope.Custom(entry.id, entry.name))
            if (entry.asksFirst)
              dialogs.launch(start = CoroutineStart.UNDISPATCHED) { ask(entry.id) }
          },
          Modifier.width(FindLooks.scopeWidth),
        )
        Spacer(Modifier.width(FindLooks.buttonGap))
        FixedSizeButton(IdeateBundle.message("find.in.files.edit.scopes")) {
          dialogs.launch {
            val chosen = editScopes(scope.id)
            currentScopes
              .firstOrNull { it.id == chosen }
              ?.let { onScope(FindInFilesScope.Custom(it.id, it.name)) }
          }
        }
      }
      is FindInFilesScope.Directory -> {
        ChoiceField(
          scope.path,
          directories.map { PopupRow(null, it) },
          { onScope(scope.copy(path = it.text)) },
          Modifier.width(FindLooks.directoryWidth).focusRequester(directoryFocus),
          onType = { onScope(scope.copy(path = it)) },
          tag = FIND_DIRECTORY_TAG,
          extraListWidth = FindLooks.folderListExtra,
        )
        Spacer(Modifier.width(FindLooks.buttonGap))
        FixedSizeButton(IdeateBundle.message("find.in.files.select.directory")) {
          dialogs.launch {
            chooseDirectory(scope.path)?.let { onScope(scope.copy(path = it)) }
            directoryFocus.requestFocus()
          }
        }
        Spacer(Modifier.width(FindLooks.recursiveGap))
        HelpTooltip(IdeateBundle.message("find.in.files.recursive"), TooltipAlignment.BOTTOM) {
          IconButton(
            "expui/general/showAsTree.svg",
            IdeateBundle.message("find.in.files.recursive"),
            { onScope(scope.copy(recursive = !scope.recursive)) },
            selected = scope.recursive,
          )
        }
      }
    }
  }
}

/** A combo box: [value], and an arrow with the list of [rows]; editable with [onType]. */
@Composable
private fun ChoiceField(
  value: String,
  rows: List<PopupRow>,
  onChoose: (PopupRow) -> Unit,
  modifier: Modifier,
  enabled: Boolean = true,
  error: Boolean = false,
  onType: ((String) -> Unit)? = null,
  tag: String = "",
  extraListWidth: Dp = 0.dp,
) {
  var open by remember { mutableStateOf(false) }
  var focused by remember { mutableStateOf(false) }
  Box(modifier) {
    Row(
      Modifier.fillMaxWidth()
        .height(FieldLook.height)
        .fieldFrame(focused || open, enabled, error)
        .onFocusChanged { focused = it.hasFocus }
        .then(
          if (onType == null) Modifier.clickable(enabled) { open = true } else Modifier,
        ),
      verticalAlignment = Alignment.CenterVertically,
    ) {
      if (onType == null)
        BasicText(
          value,
          Modifier.weight(1f).padding(start = FieldLook.horizontalPadding),
          style = LocalClientFonts.current.label(),
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
        )
      else {
        TextField(
          value,
          onType,
          Modifier.weight(1f).padding(start = FieldLook.horizontalPadding).testTag(tag),
          enabled = enabled,
          undecorated = true,
        )
        Box(Modifier.width(1.dp).fillMaxHeight().background(Islands.controlBorder))
      }
      Box(
        Modifier.width(FindLooks.arrowWidth).fillMaxHeight().clickable(enabled) { open = true },
        contentAlignment = Alignment.Center,
      ) {
        LocalIcons.current.painter("expui/general/chevronDown.svg")?.let {
          Image(
            it,
            null,
            Modifier.size(16.dp),
            colorFilter = disabledIconFilter.takeIf { !enabled },
          )
        }
      }
    }
    if (open) {
      val list = remember {
        PopupList(rows, listPopup = true).also { list ->
          list.selected = rows.indexOfFirst { it.text == value }
        }
      }
      val offset = with(LocalDensity.current) { -FindLooks.listOffset.roundToPx() }
      AppPopup(DropDownPosition(beside = false, offsetX = offset), { open = false }) {
        ClientListPopupView(
          list,
          onChoose = {
            open = false
            onChoose(it)
          },
          onCancel = { open = false },
          maximumRows = FindLooks.listRows,
          extraWidth = extraListWidth,
        )
      }
    }
  }
}

/** What is wrong with the file mask [mask] (`FindPopupPanel.getValidationInfo`), else null. */
internal fun fileMaskProblem(mask: String): String? =
  when {
    mask.isEmpty() -> IdeateBundle.message("find.in.files.mask.empty")
    ';' in mask -> IdeateBundle.message("find.in.files.mask.commas")
    else -> null
  }

/**
 * `FindPopupPanel.updateInfoLabel` with FindBundle's `message.matches.in.files` ("{0} {0,choice,
 * 0#matches|1#match|2#matches} in {1} {1,choice, 0#files|1#file|2#files}") and, while more can
 * load, `message.matches.in.files.incomplete` (the same with "+" after each count).
 */
internal fun matchCountText(matches: Int, files: Int, incomplete: Boolean): String {
  val plus = if (incomplete) "+" else ""
  val matchWord = if (matches == 1) "match" else "matches"
  val fileWord = if (files == 1) "file" else "files"
  return "$matches$plus $matchWord in $files$plus $fileWord"
}

/** The line with the match marked, then the short path and the line number, right aligned. */
@Composable
internal fun ResultRow(
  row: FindInFilesRow,
  above: FindInFilesRow?,
  selected: Boolean,
  onClick: () -> Unit,
  onDoubleClick: (() -> Unit)?,
  modifier: Modifier = Modifier,
) {
  Row(
    modifier
      .fillMaxWidth()
      .height(FindLooks.rowHeight)
      // The whole row, also beside the selection (`SelectablePanel`).
      .background(row.background?.color() ?: Color.Transparent)
      .padding(horizontal = 8.dp)
      .background(
        if (selected) Islands.selectionBackground else Color.Transparent,
        RoundedCornerShape(4.dp),
      )
      .clicksAtOnce(row, onDoubleClick, onClick)
      .padding(horizontal = 8.dp),
    verticalAlignment = Alignment.CenterVertically,
  ) {
    UsageLineText(
      remember(row) {
        row.chunks.mapIndexed { index, chunk ->
          if (index == 0) chunk.copy(text = chunk.text.trimStart()) else chunk
        }
      },
      selected,
      marked = true,
      Modifier.weight(1f),
    )
    UsageFileText(
      row.shortenPresentablePath,
      "${row.line + 1}",
      repeated = row.shortenPresentablePath == above?.shortenPresentablePath,
      selected,
      Modifier.padding(start = 6.dp),
    )
  }
}

private const val DEBOUNCE_MS = 100L
private const val DISABLED_SCOPE_ALPHA = 0.4f

/** `FindPopupPanel.SERVICE_KEY`. */
private const val DIMENSION_KEY = "find.popup"

internal const val FIND_DIRECTORY_TAG = "find-directory"

private object FindLooks {
  // Measured in JetBrains Client 263.7307, as the sizes below.
  val window = DpSize(721.dp, 945.dp)
  val leastWindow = DpSize(649.dp, 243.dp)
  /** Below the main window's upper edge. */
  val windowTop = 115.dp
  val titleHeight = 42.dp

  /** From the search field's icon to its text. */
  val iconGap = 11.dp

  /** The scope buttons' row without its insets. */
  val scopeHeight = 34.dp

  /** From the last scope button's place to the fields: 26, and the 3 of a combo box's border. */
  val scopeGap = 29.dp

  /** The line over the preview ends here (`ComplexPopup.textFieldBorderInsets`). */
  val dividerInset = 13.dp
  val radius = 8.dp

  // shortcut: a dragged divider is back here in the next popup; keep it per project
  // (`SPLITTER_SERVICE_KEY`) once other dividers are kept.
  const val LIST_SHARE = 0.33f

  /** The folders' list is this much wider than its longest path needs. */
  val folderListExtra = 24.dp

  val width = 700.dp

  // JetBrains Client: 85 and 300 with the 3 of the border on each side.
  val maskWidth = 79.dp
  val scopeWidth = 294.dp
  val directoryWidth = 262.dp

  /** Between a combo box and its "…" button, frame to frame. */
  val buttonGap = 6.dp
  val recursiveGap = 8.dp
  val arrowWidth = 24.dp

  /**
   * A combo box's list starts this far left of its frame: the rows line up with the field's text.
   */
  val listOffset = 7.dp

  /** `FindPopupDirectoryChooser`'s `setMaximumRowCount`, also `JComboBox`'s default. */
  const val listRows = 8
  val listHeight = 238.dp

  /** Over and under the list's rows. */
  val listPadding = 4.dp

  /** The preview with its title: 37 and 455. */
  val previewHeight = 492.dp
  val lowestPreview = 140.dp

  val bottomGap = 8.dp

  /** The title, search, scope and button rows with their lines, and [bottomGap]. */
  val chromeHeight = 180.dp
  val replaceRow = 40.dp

  /** What a field grows by with a second or third line. */
  val fieldLine = 16.dp

  val rowHeight
    get() = Islands.int("List.rowHeight", 24).dp
}

/** The keys that change an open popup between Find and Replace (`FindUIHelper.registerAction`). */
private val FIND_MODE_ACTIONS = setOf(ClientSession.FIND_IN_PATH, ClientSession.REPLACE_IN_PATH)

private class FindModeKeys(private val switchMode: (replace: Boolean) -> Unit) : KeyContext {
  override val editableText = true

  fun take(event: KeyEvent) = KeymapDispatcher.dispatch(event, this) { it in FIND_MODE_ACTIONS }

  override fun perform(actionId: String): Boolean {
    switchMode(actionId == ClientSession.REPLACE_IN_PATH)
    return true
  }

  override fun runOnBackend(actionIds: List<String>, answered: (enabled: Boolean) -> Boolean) = Unit
}

/**
 * The keys that belong to the popup while its preview is typed into (`FindPopupPanel`: Escape on
 * the root pane, `ENTER_WITH_MODIFIERS`, `REPLACE_ALL`; `FindUIHelper.registerAction`);
 * `MyEnterAction` leaves the editor Enter.
 */
internal fun panelKeyInPreview(
  event: KeyEvent,
  replace: Boolean,
  lookupShown: Boolean,
  switchMode: (replace: Boolean) -> Unit,
  onKey: (KeyEvent) -> Boolean,
): Boolean {
  // The second stroke of a shortcut goes to the editor, which took the first.
  if (!KeymapDispatcher.isWaiting() && FindModeKeys(switchMode).take(event)) return true
  val modified =
    (if (IS_MAC) event.isMetaPressed else event.isCtrlPressed) ||
      (replace && event.isShiftPressed && event.isAltPressed)
  val isEnter = event.key == Key.Enter || event.key == Key.NumPadEnter
  val isPopups = event.key == Key.Escape && !lookupShown || isEnter && modified
  return isPopups && onKey(event)
}

/**
 * The text to search for after [selected] in the preview; null: the one there stays
 * (`FindUtil.initStringToFindWithSelection`, `StringUtil.escapeToRegexp`).
 */
internal fun searchTextFrom(selected: String, isRegex: Boolean): String? {
  if (selected.isEmpty() || selected.length >= 10_000) return null
  if (!isRegex) return selected
  return selected
    .map { if (it == '\n') "\\n" else if (it in REGEX_SIGNS) "\\$it" else "$it" }
    .joinToString("")
}

private const val REGEX_SIGNS = ".\$|()[]{}^?*+\\"
