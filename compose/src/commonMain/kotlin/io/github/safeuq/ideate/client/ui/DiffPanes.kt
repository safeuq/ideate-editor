package io.github.safeuq.ideate.client.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.layout.positionInParent
import androidx.compose.ui.unit.dp
import com.jetbrains.rd.ide.model.TextControlId
import io.github.safeuq.ideate.client.session.DiffChange
import io.github.safeuq.ideate.client.session.DiffMarks
import io.github.safeuq.ideate.client.session.DiffSide
import io.github.safeuq.ideate.client.session.DiffTab
import io.github.safeuq.ideate.client.session.DocumentLines
import io.github.safeuq.ideate.client.session.EditorFile
import io.github.safeuq.ideate.client.session.EditorKind
import io.github.safeuq.ideate.client.session.EditorScheme
import io.github.safeuq.ideate.client.session.FoldRegion
import io.github.safeuq.ideate.client.session.Highlight
import io.github.safeuq.ideate.client.session.SessionState
import io.github.safeuq.ideate.client.session.UnifiedLineNumbers
import io.github.safeuq.ideate.client.session.VisualLines
import io.github.safeuq.ideate.client.ui.theme.Islands
import io.github.safeuq.ideate.client.ui.theme.LocalClientFonts
import io.github.safeuq.ideate.client.ui.theme.label
import io.github.safeuq.ideate.client.ui.theme.uiWrappedText

/** `diff.divider.width` (registry.properties): the divider between the two sides. */
private val DIVIDER_WIDTH = 24.dp

/**
 * A diff tab's two sides next to each other, half the width each, read-only, with their titles
 * above and IntelliJ's divider between them; scrolling one side scrolls the other
 * (docs/plans/diff-viewer.md, steps 1 and 3).
 */
@Composable
fun DiffPanes(
  state: SessionState,
  diff: DiffTab,
  scheme: EditorScheme,
  /** What a fold over a side's lines first to last ends in ([ClientSession.diffFoldLabel]). */
  foldLabel: suspend (editorId: TextControlId, first: Int, last: Int) -> String?,
  /** Where the editor's focus goes: the side that had it last. */
  editorFocus: FocusRequester,
  modifier: Modifier,
) {
  val fonts = LocalClientFonts.current
  diff.notice?.let { notice ->
    BasicText(
      notice,
      style = fonts.uiWrappedText(color = Islands.textSecondary),
      modifier = modifier.padding(16.dp),
    )
    return
  }
  val sideKeys = diff.sides.map { it.key }
  val hasTitles = diff.sides.any { it.title.isNotBlank() }
  val listStates = remember(sideKeys) { sideKeys.map { LazyListState() } }
  // Where each side's editor starts below the row's top (its title row above it).
  val editorTops = remember(sideKeys) { sideKeys.map { mutableFloatStateOf(0f) } }
  // The side the user last touched or scrolled leads; the other follows it.
  var leader by remember(sideKeys) { mutableIntStateOf(0) }
  // FocusTrackerSupport.Twoside: the right side at first, then the one that had the focus last; it
  // stays when another file is shown.
  var focusedSide by remember(sideKeys.size) { mutableIntStateOf(sideKeys.lastIndex) }
  val files = diff.sides.map { fileOf(it, state) }
  val texts = files.map { it?.text.orEmpty() }
  val lineStarts = remember(texts) { texts.map { DocumentLines.of(it).starts } }
  val blocks =
    remember(diff.changes, diff.unifiedLineNumbers, diff.folding, lineStarts) {
      val lineCounts = lineStarts.map { it.size }
      val unified = diff.unifiedLineNumbers
      when {
        // Without every text the folds would be cut at the missing one's end.
        diff.folding == null || files.any { it == null } -> emptyList()
        unified != null ->
          DiffFolds.blocks(
            DiffFolds.unifiedChanges(unified, lineCounts[0]),
            lineCounts,
            diff.folding.contextRange,
          )
        // shortcut: a one-side diff has no folds here; IntelliJ gives it none either.
        listStates.size == 2 ->
          DiffFolds.blocks(diff.changes, lineCounts, diff.folding.contextRange)
        else -> emptyList()
      }
    }
  // shortcut: the folds' states go by the place of the unchanged part, so they start again when an
  // edit adds or removes a change; keep them by lines (FoldingCache) if that is a bother.
  val foldStates =
    remember(sideKeys, diff.folding, blocks.map { it.id }) { mutableStateMapOf<Long, Boolean>() }
  val isExpanded = { id: Long -> foldStates[id] ?: (diff.folding?.isExpanded != false) }
  var hoveredFold by remember(sideKeys) { mutableStateOf<Long?>(null) }
  val foldRegions =
    diff.sides.indices.map { side ->
      DiffFolds.regions(blocks, side, texts[side], lineStarts[side], isExpanded)
    }
  val visuals =
    remember(texts, foldRegions) {
      foldRegions.mapIndexed { side, regions ->
        VisualLines(lineStarts[side], texts[side].length, regions)
      }
    }
  if (listStates.size == 2) SyncScroll(listStates, visuals, leader, diff.changes)
  Row(modifier) {
    diff.sides.forEachIndexed { index, side ->
      if (index == 1 && listStates.size == 2)
        DiffDivider(
          listStates,
          visuals,
          editorTops.map { it.floatValue },
          diff.changes,
          DiffFolds.joined(blocks, isExpanded),
          hoveredFold,
          scheme,
        )
      val file = files[index]
      val currentFoldLabel by rememberUpdatedState(foldLabel)
      val separators =
        remember(side.key, side.editorId, foldStates) {
          FoldSeparators(
            isMirrored = index == 0 && listStates.size == 2,
            hovered = { hoveredFold },
            hover = { hoveredFold = it },
            expand = { foldStates[it] = true },
            loadLabel = { first, last ->
              // UnifiedHighlightingTracker's folds have no labels.
              side.editorId
                ?.takeIf { listStates.size == 2 }
                ?.let { currentFoldLabel(it, first, last) }
            },
          )
        }
      Column(
        Modifier.weight(1f).pointerInput(sideKeys, index) {
          awaitPointerEventScope {
            while (true) {
              awaitPointerEvent(PointerEventPass.Initial)
              leader = index
            }
          }
        },
      ) {
        // A title row on both sides when either has a title, so their lines start level.
        if (hasTitles)
          BasicText(
            side.title.ifBlank { " " },
            style = fonts.label(Islands.textSecondary),
            maxLines = 1,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
          )
        if (file != null)
          DiffSideEditor(
            side.key,
            file.text,
            if (side.key in state.embeddedEditors) file.highlights
            else highlightsWithMarks(file.highlights, state.diffMarks[side.key]),
            scheme,
            listStates[index],
            file.caret,
            file.caretToShow,
            // Clipped, so a long line scrolls sideways under its own edge, not the other side.
            Modifier.fillMaxSize()
              .clipToBounds()
              .onPlaced { editorTops[index].floatValue = it.positionInParent().y }
              .then(
                if (index == focusedSide) Modifier.focusRequester(editorFocus) else Modifier,
              )
              .onFocusChanged { if (it.hasFocus) focusedSide = index },
            diff.unifiedLineNumbers,
            foldRegions[index],
            separators,
            setFoldsExpanded = { foldStates += it },
          )
      }
    }
  }
}

private fun fileOf(side: DiffSide, state: SessionState): EditorFile? =
  state.embeddedEditors[side.key] ?: state.editors.firstOrNull { it.path == side.filePath }

/**
 * The sides of [diff] that show an editor. Their texts come after the tab, so the focus can only go
 * in once this has them.
 */
internal fun shownSides(diff: DiffTab, state: SessionState): List<String> =
  diff.sides.filter { fileOf(it, state) != null }.map { it.key }

/**
 * One read-only side: the main editor's gutter and line numbers, no typing; the caret and selection
 * live here, so text can be selected and copied. It never takes the editor's keys elsewhere.
 */
@Composable
private fun DiffSideEditor(
  key: String,
  text: String,
  highlights: List<Highlight>,
  scheme: EditorScheme,
  listState: LazyListState,
  /** The backend's caret on this side, e.g. moved there by the toolbar's next difference. */
  backendCaret: Int,
  /** Goes up when the backend moved [backendCaret]: the side takes it and centres its line. */
  caretToShow: Int,
  modifier: Modifier,
  /** Set for the Unified viewer's one pane: two number columns. */
  unifiedLineNumbers: UnifiedLineNumbers?,
  foldRegions: List<FoldRegion>,
  separators: FoldSeparators,
  setFoldsExpanded: (Map<Long, Boolean>) -> Unit,
) {
  var selection by remember(key, caretToShow) { mutableStateOf(backendCaret to backendCaret) }
  EditorView(
    EditorFile(
      path = "diff-side:$key",
      text = text,
      highlights = highlights,
      indentGuides = emptyList(),
      caret = selection.first,
      selectionStart = selection.second,
      selectionEnd = selection.first,
      caretToShow = caretToShow,
      foldRegions = foldRegions,
    ),
    scheme,
    EditorActions(
      type = {},
      key = {},
      moveCaret = { offset, anchor ->
        selection = offset.coerceIn(0, text.length) to anchor.coerceIn(0, text.length)
      },
      undo = {},
      redo = {},
      setFoldsExpanded = setFoldsExpanded,
    ),
    modifier,
    kind = EditorKind.DIFF_SIDE,
    sharedListState = listState,
    unifiedLineNumbers = unifiedLineNumbers,
    foldSeparators = separators,
  )
}

/**
 * `SyncScrollSupport.TwosideSyncScrollSupport.syncVerticalScroll`: the [leader]'s line at one third
 * of its height goes through [DiffGeometry.transferLine], and the other side scrolls so that line
 * sits at the same height. Only the leader's position is read, so the follower's scroll never
 * drives the leader back.
 */
@Composable
private fun SyncScroll(
  listStates: List<LazyListState>,
  visuals: List<VisualLines>,
  leader: Int,
  changes: List<DiffChange>,
) {
  LaunchedEffect(listStates, visuals, leader, changes) {
    val lead = listStates[leader]
    val follow = listStates[1 - leader]
    val fromLeader = if (leader == 0) changes else changes.map(DiffGeometry::swapped)
    snapshotFlow { lead.firstVisibleItemIndex to lead.firstVisibleItemScrollOffset }
      .collect { (firstIndex, firstOffset) ->
        val lineHeight = lead.layoutInfo.visibleItemsInfo.firstOrNull()?.size ?: return@collect
        if (lineHeight == 0 || follow.layoutInfo.totalItemsCount == 0) return@collect
        val anchor = firstIndex * lineHeight + firstOffset + lead.layoutInfo.viewportSize.height / 3
        val row = anchor / lineHeight
        val line = DiffFolds.lineOfRow(visuals[leader], row)
        val otherRow =
          DiffFolds.rowOfLine(visuals[1 - leader], DiffGeometry.transferLine(line, fromLeader))
        // The leader's line keeps its height on the other side: its offset into the line, too.
        val otherTop =
          maxOf(
            0,
            otherRow * lineHeight + (anchor - row * lineHeight) -
              (anchor - firstIndex * lineHeight - firstOffset),
          )
        follow.scrollToItem(otherTop / lineHeight, otherTop % lineHeight)
      }
  }
}

/**
 * IntelliJ's divider (`DiffDividerDrawUtil`): for each change, a curve trapezium from its lines on
 * the left to its lines on the right, filled in the type's full colour, with a 1 dp middle curve.
 */
@Composable
private fun DiffDivider(
  listStates: List<LazyListState>,
  visuals: List<VisualLines>,
  editorTops: List<Float>,
  changes: List<DiffChange>,
  /** The separators to join, by their folds' start lines. */
  separators: List<DiffFolds.Joined>,
  hoveredFold: Long?,
  scheme: EditorScheme,
) {
  Canvas(
    Modifier.width(DIVIDER_WIDTH)
      .fillMaxHeight()
      .clipToBounds()
      .background(Color(scheme.background)),
  ) {
    // y of a line's top on side [index], in the divider's coordinates.
    fun y(index: Int, line: Int): Float? {
      val first = listStates[index].layoutInfo.visibleItemsInfo.firstOrNull() ?: return null
      return editorTops[index] +
        DiffGeometry.lineY(
          DiffFolds.rowOfLine(visuals[index], line),
          first.index,
          first.offset.toFloat(),
          first.size.toFloat(),
        )
    }
    for (change in changes) {
      val leftTop = y(0, change.start1) ?: return@Canvas
      val leftBottom = y(0, change.end1) ?: return@Canvas
      val rightTop = y(1, change.start2) ?: return@Canvas
      val rightBottom = y(1, change.end2) ?: return@Canvas
      if (maxOf(leftBottom, rightBottom) < 0 || minOf(leftTop, rightTop) > size.height) continue
      val color =
        scheme.style(listOf(listOf(DiffMarks.key(DiffGeometry.type(change))))).background
          ?: continue
      val shape =
        DiffGeometry.curveTrapezium(size.width, leftTop, leftBottom, rightTop, rightBottom)
      drawPath(path(shape, close = true), Color(color))
      val middle = DiffGeometry.middleCurve(size.width, leftTop, leftBottom, rightTop, rightBottom)
      drawPath(path(middle, close = false), Color(color), style = Stroke(1.dp.toPx()))
    }
    for (separator in separators) {
      val halfLine = (listStates[0].layoutInfo.visibleItemsInfo.firstOrNull()?.size ?: 0) / 2f
      val left = (y(0, separator.left) ?: return@Canvas) + halfLine
      val right = (y(1, separator.right) ?: return@Canvas) + halfLine
      if (maxOf(left, right) + halfLine < 0 || minOf(left, right) - halfLine > size.height) continue
      drawSeparatorConnector(left, right, separator.id == hoveredFold, scheme)
    }
  }
}

/** A path through cubic curves given as start, control, control, end (then line, control, …). */
private fun path(points: List<Offset>, close: Boolean) =
  Path().apply {
    moveTo(points[0].x, points[0].y)
    for (start in points.indices step 4) {
      if (start > 0) lineTo(points[start].x, points[start].y)
      val (first, second, end) = points.subList(start + 1, start + 4)
      cubicTo(first.x, first.y, second.x, second.y, end.x, end.y)
    }
    if (close) close()
  }

/**
 * A side over a file tab: the tab's highlights plus the side's own change marks, in layer order (a
 * side without a tab has its marks in its own highlights already).
 */
internal fun highlightsWithMarks(highlights: List<Highlight>, marks: List<Highlight>?) =
  if (marks.isNullOrEmpty()) highlights
  else (highlights + marks).sortedWith(compareBy({ it.layer }, { it.start }))
