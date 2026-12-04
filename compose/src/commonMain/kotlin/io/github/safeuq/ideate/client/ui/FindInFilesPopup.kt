package io.github.safeuq.ideate.client.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupProperties
import io.github.safeuq.ideate.client.kernel.FindInFilesQuery
import io.github.safeuq.ideate.client.kernel.FindInFilesRow
import io.github.safeuq.ideate.client.session.ClientSession
import io.github.safeuq.ideate.client.session.TextOptions
import io.github.safeuq.ideate.client.session.iconPath
import io.github.safeuq.ideate.client.ui.component.SearchTextField
import io.github.safeuq.ideate.client.ui.component.popupContainer
import io.github.safeuq.ideate.client.ui.theme.Islands
import io.github.safeuq.ideate.client.ui.theme.LocalClientFonts
import io.github.safeuq.ideate.client.ui.theme.label
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.first

/**
 * IntelliJ's Find in Files popup (`FindPopupPanel`, platform/lang-impl/src/com/intellij/find/impl):
 * the title and match count, the search field with Cc / W / .*, the scope row (only In Project for
 * now), then a row per match. Each change of the query or options waits 100 ms, as `FindPopupPanel`
 * reschedules, then starts a new `findByModel` in place of the running one.
 */
@Composable
internal fun FindInFilesPopup(
  initialQuery: String,
  session: ClientSession,
  top: Dp,
  maxHeight: Dp,
  onChosen: () -> Unit,
) {
  val fonts = LocalClientFonts.current
  val density = LocalDensity.current
  val focus = remember { FocusRequester() }
  LaunchedEffect(Unit) { focus.requestFocus() }
  var query by remember { mutableStateOf(initialQuery) }
  var options by remember { mutableStateOf(TextOptions()) }
  val rows = remember { mutableStateListOf<FindInFilesRow>() }
  var selected by remember { mutableIntStateOf(0) }
  var searching by remember { mutableStateOf(false) }
  val listState = rememberLazyListState()
  val paging = remember { FindInFilesPaging(FindInFilesPaging.PAGE_SIZE) }
  var countText by remember { mutableStateOf("") }
  fun nearEnd(): Boolean {
    val info = listState.layoutInfo
    val last = info.visibleItemsInfo.lastOrNull() ?: return true
    // Rows are all one height, so the rows below the last visible one are that many rows.
    val yetToScroll =
      (info.totalItemsCount - 1 - last.index) * last.size + last.offset + last.size -
        info.viewportEndOffset
    return nearListEnd(yetToScroll, info.viewportEndOffset - info.viewportStartOffset)
  }
  LaunchedEffect(query, options) {
    rows.clear()
    selected = 0
    paging.resetForFreshSearch()
    countText = ""
    if (query.isEmpty()) return@LaunchedEffect run { searching = false }
    // Searching from the first key, so "Nothing found" doesn't flash during the wait.
    searching = true
    delay(DEBOUNCE_MS)
    val findQuery = FindInFilesQuery(query, options.matchCase, options.words, options.regex)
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
          )
        var occurrences = 0
        try {
          for (row in arrived) {
            if (row == null || occurrences >= maxUsages) break
            paging.addRow(rows, row, occurrences++)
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
  LaunchedEffect(selected) {
    val visible = listState.layoutInfo.visibleItemsInfo
    if (visible.isNotEmpty() && selected !in visible.first().index..visible.last().index)
      listState.scrollToItem(selected)
  }
  fun choose(row: FindInFilesRow) {
    session.closeFindInFiles()
    session.openFindResult(row)
    onChosen()
  }
  Popup(
    popupPositionProvider =
      remember(top, density) { SearchPosition(with(density) { top.roundToPx() }) },
    onDismissRequest = session::closeFindInFiles,
    properties = PopupProperties(focusable = true),
  ) {
    Column(
      Modifier.widthIn(max = FindLooks.width)
        .fillMaxWidth()
        .padding(horizontal = 8.dp)
        .popupContainer(8.dp),
    ) {
      Row(
        Modifier.fillMaxWidth().height(FindLooks.rowHeight + 8.dp).padding(horizontal = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
      ) {
        BasicText(
          "Find in Files",
          style = fonts.label(Islands.text).copy(fontWeight = FontWeight.Bold),
        )
        Spacer(Modifier.width(12.dp))
        BasicText(
          countText,
          style = fonts.label(Islands.textSecondary),
        )
      }
      SearchTextField(
        query,
        { query = it },
        Modifier.focusRequester(focus)
          .onPreviewKeyEvent { event ->
            if (event.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
            when (event.key) {
              Key.DirectionUp -> selected = (selected - 1).coerceAtLeast(0)
              Key.DirectionDown -> selected = (selected + 1).coerceAtMost(rows.lastIndex)
              Key.Enter,
              Key.NumPadEnter -> rows.getOrNull(selected)?.let(::choose)
              Key.Escape -> session.closeFindInFiles()
              else -> return@onPreviewKeyEvent false
            }
            true
          }
          .padding(horizontal = 14.dp, vertical = 2.dp),
        placeholder = "",
        undecorated = true,
        onSubmit = { rows.getOrNull(selected)?.let(::choose) },
        trailing = { TextToggles(options) { options = it } },
      )
      // FindPopupPanel's scope row: In Project, Module, Directory, Scope; only the first works yet.
      Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 2.dp)) {
        TabbedPaneHeaderTab("In Project", isSelected = true, onSelect = {})
        for (other in listOf("Module", "Directory", "Scope")) Box(Modifier.alpha(0.4f)) {
          TabbedPaneHeaderTab(other, isSelected = false, onSelect = {})
        }
      }
      Box(Modifier.fillMaxWidth().height(1.dp).background(Islands.popupBorder))
      LazyColumn(
        state = listState,
        modifier = Modifier.fillMaxWidth().heightIn(max = maxHeight).padding(vertical = 4.dp),
      ) {
        items(rows.size) { position ->
          ResultRow(rows[position], position == selected) { choose(rows[position]) }
        }
      }
      if (rows.isEmpty() && query.isNotEmpty() && !searching)
        BasicText(
          "Nothing found",
          style = fonts.label(Islands.textSecondary),
          modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
        )
    }
  }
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

/** The line with the match bold, then the short path and the line number, right aligned. */
@Composable
private fun ResultRow(row: FindInFilesRow, selected: Boolean, onClick: () -> Unit) {
  val fonts = LocalClientFonts.current
  val icons = LocalIcons.current
  Row(
    Modifier.fillMaxWidth()
      .height(FindLooks.rowHeight)
      .padding(horizontal = 8.dp)
      .background(
        if (selected) Islands.selectionBackground else Color.Transparent,
        RoundedCornerShape(4.dp),
      )
      .clickable(onClick = onClick)
      .padding(horizontal = 8.dp),
    verticalAlignment = Alignment.CenterVertically,
  ) {
    Box(Modifier.requiredSize(16.dp)) {
      iconPath(row.iconId)?.let(icons::painter)?.let { Image(it, null, Modifier.size(16.dp)) }
    }
    Spacer(Modifier.width(6.dp))
    BasicText(
      buildAnnotatedString {
        for (chunk in row.chunks) withStyle(
          SpanStyle(fontWeight = if (chunk.bold) FontWeight.Bold else null),
        ) {
          append(if (chunk === row.chunks.first()) chunk.text.trimStart() else chunk.text)
        }
      },
      style = fonts.label(Islands.text),
      maxLines = 1,
      softWrap = false,
      modifier = Modifier.weight(1f),
    )
    BasicText(
      "${row.shortenPresentablePath} ${row.line + 1}",
      style = fonts.label(Islands.textSecondary),
      maxLines = 1,
      softWrap = false,
      modifier = Modifier.padding(start = 6.dp),
    )
  }
}

private const val DEBOUNCE_MS = 100L

private object FindLooks {
  val width = 700.dp

  val rowHeight
    get() = Islands.int("List.rowHeight", 24).dp
}
