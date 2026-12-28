package io.github.safeuq.ideate.client.ui

/** `diff.divider.width` (registry.properties): the divider between the two sides. */
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.layout.positionInParent
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalViewConfiguration
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import com.jetbrains.rd.ide.model.TextControlId
import io.github.safeuq.ideate.client.session.ClientSession
import io.github.safeuq.ideate.client.session.DiffChange
import io.github.safeuq.ideate.client.session.DiffMarks
import io.github.safeuq.ideate.client.session.DiffSide
import io.github.safeuq.ideate.client.session.DiffTab
import io.github.safeuq.ideate.client.session.DocumentLines
import io.github.safeuq.ideate.client.session.EditorFile
import io.github.safeuq.ideate.client.session.EditorKind
import io.github.safeuq.ideate.client.session.EditorScheme
import io.github.safeuq.ideate.client.session.ErrorStripe
import io.github.safeuq.ideate.client.session.FoldRegion
import io.github.safeuq.ideate.client.session.GutterIcon
import io.github.safeuq.ideate.client.session.GutterIcons
import io.github.safeuq.ideate.client.session.Highlight
import io.github.safeuq.ideate.client.session.Lookup
import io.github.safeuq.ideate.client.session.ProblemsView
import io.github.safeuq.ideate.client.session.SessionState
import io.github.safeuq.ideate.client.session.UnifiedLineNumbers
import io.github.safeuq.ideate.client.session.VisualLines
import io.github.safeuq.ideate.client.session.isTextDiff
import io.github.safeuq.ideate.client.ui.theme.Islands
import io.github.safeuq.ideate.client.ui.theme.LocalClientFonts
import io.github.safeuq.ideate.client.ui.theme.label
import io.github.safeuq.ideate.client.ui.theme.uiWrappedText
import kotlin.time.TimeMark
import kotlin.time.TimeSource
import kotlinx.coroutines.flow.drop

internal val DIVIDER_WIDTH = 24.dp

/**
 * A diff tab's two sides next to each other, half the width each, with their titles above and
 * IntelliJ's divider between them; scrolling one side scrolls the other (docs/plans/diff-viewer.md,
 * steps 1 and 3).
 */
@Composable
internal fun DiffPanes(
  state: SessionState,
  diff: DiffTab,
  scheme: EditorScheme,
  /** What a fold over a side's lines first to last ends in ([ClientSession.diffFoldLabel]). */
  foldLabel: suspend (editorId: TextControlId, first: Int, last: Int) -> String?,
  /** Tells the backend where the user put a side's caret ([ClientSession.moveDiffCaret]). */
  moveCaret: (key: String, offset: Int, anchor: Int, EditorFile?) -> Unit,
  /** Tells the backend which side has the focus ([ClientSession.diffSideFocused]). */
  sideFocused: (key: String) -> Unit,
  iconActions: DiffIconActions,
  /** What typing does in a side with a file's current version ([typingActions]). */
  typing: EditorActions,
  closeReadOnlyHint: () -> Unit,
  onToggleProblems: () -> Unit,
  /** Where the editor's focus goes: the side that had it last. */
  editorFocus: FocusRequester,
  place: DiffPlace,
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
  val listStates = place.listStates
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
  remember(place, blocks, diff.folding) { place.showBlocks(blocks, diff.folding) }
  // Each side's changed lines; an empty range is where the other side's lines are missing.
  val changedLines =
    remember(diff.changes, diff.unifiedLineNumbers, lineStarts) {
      diff.unifiedLineNumbers?.let { numbers ->
        listOf(DiffFolds.unifiedChanges(numbers, lineStarts[0].size).map { it.start1..<it.end1 })
      }
        ?: listOf(
          diff.changes.map { it.start1..<it.end1 },
          diff.changes.map { it.start2..<it.end2 },
        )
    }
  // By side: puts its caret on the change with this index.
  val showChange = remember(sideKeys) { mutableMapOf<Int, (Int) -> Unit>() }
  var hoveredFold by remember(sideKeys) { mutableStateOf<Long?>(null) }
  val foldRegions =
    diff.sides.indices.map { side ->
      DiffFolds.regions(blocks, side, texts[side], lineStarts[side], place::isExpanded)
    }
  val visuals =
    remember(texts, foldRegions) {
      foldRegions.mapIndexed { side, regions ->
        VisualLines(lineStarts[side], texts[side].length, regions)
      }
    }
  if (listStates.size == 2) SyncScroll(listStates, place.scrolls, visuals, leader, diff.changes)
  val highlights =
    diff.sides.mapIndexed { index, side ->
      files[index]?.highlights.orEmpty()
    }
  val icons = diff.sides.map { state.diffIcons[it.key].orEmpty() }
  val gutterSizes =
    diff.sides.indices.map { side ->
      val iconsOnARow =
        remember(icons[side], visuals[side]) {
          icons[side].groupingBy { visuals[side].visualRowOf(it.offset) }.eachCount()
        }
      diffGutterSize(
        diff.unifiedLineNumbers?.let { listOf(it.maxLeft, it.maxRight) }
          ?: listOf(lineStarts[side].size),
        iconsOnARow.values.maxOrNull() ?: 0,
      )
    }
  val gutterWidth = if (listStates.size == 2) gutterSizes[0].width else 0f
  val doubleClickMillis = LocalViewConfiguration.current.doubleTapTimeoutMillis
  // An arrow changes the file and its change goes away, so the next one's arrow can move under the
  // pointer: the second half of a double click must not run that one.
  val lastIconClick = remember { arrayOf<TimeMark?>(null) }
  fun runIcon(key: String, actionId: String, point: IntOffset) {
    if (lastIconClick[0]?.let { it.elapsedNow().inWholeMilliseconds < doubleClickMillis } == true)
      return
    lastIconClick[0] = TimeSource.Monotonic.markNow()
    iconActions.run(key, actionId, point)
  }
  // By side: the caret and the selection's other end where nothing can be typed, so it follows at
  // once.
  val ownSelections =
    diff.sides.mapIndexed { index, side ->
      val file = files[index]
      remember(side.key, file?.caretToShow) {
        val caret = file?.caret ?: 0
        mutableStateOf(caret to caret)
      }
    }
  fun selectionOf(side: Int): Pair<Int, Int> =
    files[side]?.takeIf { it.editable }?.let { it.caret to it.primaryCaret.anchor }
      ?: ownSelections[side].value
  fun differenceFrom(side: Int, forward: Boolean): Int? {
    val lines = lineStarts[side]
    val line = lines.lineOf(selectionOf(side).first)
    return DiffGeometry.nextDifference(changedLines[side], line, lines.size, forward)
  }
  fun goToDifference(side: Int, forward: Boolean): Boolean {
    val change = differenceFrom(side, forward) ?: return false
    leader = side
    // Both sides' carets go to the change, as the backend moves them.
    showChange.values.forEach { it(change) }
    return true
  }
  // The backend paints the toolbar of its own diffs (D126).
  if (sideKeys.any(::isTextDiff))
    DiffToolbarPanel(6.dp) {
      DifferenceButtons(
        { differenceFrom(focusedSide, it) != null },
        { goToDifference(focusedSide, it) },
      )
    }
  Row(modifier) {
    diff.sides.forEachIndexed { index, side ->
      if (index == 1 && listStates.size == 2)
        DiffDivider(
          listStates,
          visuals,
          editorTops.map { it.floatValue },
          diff.changes,
          changeBlocks(diff.changes, highlights, lineStarts),
          DiffFolds.joined(blocks, place::isExpanded),
          hoveredFold,
          scheme,
        )
      val file = files[index]
      val isMirrored = index == 0 && listStates.size == 2
      val currentFoldLabel by rememberUpdatedState(foldLabel)
      val separators =
        remember(side.key, side.editorId, place, gutterWidth) {
          FoldSeparators(
            mirroredGutter = gutterWidth.takeIf { isMirrored },
            hovered = { hoveredFold },
            hover = { hoveredFold = it },
            expand = { place.foldStates[it] = true },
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
          DiffTitle(side, gutterSizes[index], clickTick = { iconActions.clickTick(side.key) })
        if (file == null) return@Column
        val selection = selectionOf(index)
        var differencesShown by remember(side.key) { mutableIntStateOf(0) }
        fun select(offset: Int, anchor: Int, shown: EditorFile?) {
          val end = file.text.length
          ownSelections[index].value = offset.coerceIn(0, end) to anchor.coerceIn(0, end)
          moveCaret(side.key, offset, anchor, shown)
        }
        showChange[index] = { change ->
          val line = changedLines[index][change].first
          val start = lineStarts[index].getOrElse(line) { file.text.length }
          select(start, start, file)
          differencesShown++
        }
        Row(
          Modifier.fillMaxSize().onPlaced {
            editorTops[index].floatValue = it.positionInParent().y
          },
        ) {
          val softKeyboard = LocalEditorTextInput.current
          CompositionLocalProvider(
            LocalEditorTextInput provides if (side.isLocked) { _ -> Modifier } else softKeyboard,
          ) {
            DiffSideEditor(
              side.key,
              file.text,
              highlights[index],
              scheme,
              listStates[index],
              place.scrolls[index],
              selection,
              ::select,
              nextDifference = { goToDifference(index, it) },
              caretToShow = file.caretToShow + differencesShown,
              // Clipped, so a long line scrolls sideways under its own edge, not the other side.
              Modifier.weight(1f)
                .fillMaxHeight()
                .clipToBounds()
                .onGloballyPositioned { place.scrolls[index].bounds = it.boundsInRoot() }
                .then(
                  if (index == focusedSide) Modifier.focusRequester(editorFocus) else Modifier,
                )
                .reportsFocus(side.key, typing.focusEmbedded)
                .onFocusChanged {
                  if (it.hasFocus) {
                    focusedSide = index
                    sideFocused(side.key)
                  }
                },
              diff.unifiedLineNumbers,
              foldRegions[index],
              separators,
              isMirrored,
              setFoldsExpanded = { place.foldStates += it },
              // The left side's are in its own gutter ([DiffGutter]).
              if (isMirrored) emptyList() else icons[index],
              DiffIconActions(::runIcon, iconActions.hover, iconActions.tooltip),
              file.takeIf { it.editable },
              typing,
              state.lookup?.takeIf { it.path == side.key },
              closeReadOnlyHint.takeIf {
                state.readOnlyHint == file.path && state.focusedEmbedded == side.key
              },
              // shortcut: none in the Unified viewer, measure what JetBrains Client shows there
              statusIcon =
                if (listStates.size == 2 && !isTextDiff(side.key)) {
                  {
                    InspectionsIcon(
                      remember(file.highlights, state.problems.severities) {
                        ProblemsView.statusItems(file.highlights, state.problems.severities)
                      },
                      file.daemon,
                      onToggleProblems,
                    )
                  }
                } else null,
            )
          }
          if (isMirrored)
            DiffGutter(
              listStates[index],
              visuals[index],
              lineStarts[index],
              highlights[index],
              foldRegions[index],
              lineStarts[index].lineOf(selection.first),
              separators,
              setFoldsExpanded = { place.foldStates += it },
              scheme,
              gutterSizes[index],
              icons[index],
              iconActions,
              clickIcon = { icon, point ->
                GutterIcons.gutterClickAction(icon, rightButton = false)?.let {
                  runIcon(side.key, it, point)
                }
              },
            )
        }
      }
    }
  }
}

/**
 * The line over a side: an icon, the revision or "Current version", then the file's path in grey
 * (`DiffUtil.createTitle`, `FilePathDiffTitleCustomizer`). 24 dp and the theme's [titleInsets], and
 * 1 more with Islands for the line below (`DiffContentPanel`): 37, or 26 without Islands, as
 * measured in JetBrains Client.
 *
 * A side whose changes can be left out of the commit has a tick box for the whole file over its
 * gutter's own (`LocalTrackerDiffUtil.ExcludeAllCheckboxPanel`), and its texts start after the
 * icons' column.
 */
@Composable
internal fun DiffTitle(side: DiffSide, gutter: DiffGutterSize, clickTick: () -> Unit) {
  val fonts = LocalClientFonts.current
  val (top, left, bottom, right) = titleInsets()
  val height = top + 24.dp + bottom + if (Islands.isIslands) 1.dp else 0.dp
  Row(Modifier.fillMaxWidth().height(height).padding(left, top, right)) {
    side.tickIcon?.let { path ->
      val iconAreaLeft = with(LocalDensity.current) { gutter.iconAreaLeft.toDp() }
      Box(Modifier.width(iconAreaLeft + gutter.iconsAreaWidthDp.dp + 2.dp + 4.dp)) {
        LocalIcons.current.painter(path)?.let {
          Image(
            it,
            null,
            // Over the lines' tick boxes (deviation D138).
            Modifier.padding(start = iconAreaLeft + 2.dp - left, top = 5.dp)
              .size(14.dp)
              .pointerHoverIcon(PointerIcon.Hand)
              .clickable(interactionSource = null, indication = null, onClick = clickTick),
          )
        }
      }
    }
    side.titleIcon?.let { path ->
      Box(Modifier.padding(top = 2.dp).size(24.dp, 16.dp), Alignment.CenterStart) {
        LocalIcons.current.painter(path)?.let { Image(it, null, Modifier.size(16.dp)) }
      }
    }
    val pathStart = side.path?.let(side.title::indexOf) ?: -1
    BasicText(
      buildAnnotatedString {
        append(side.title)
        if (pathStart >= 0)
          addStyle(
            SpanStyle(Islands.contextHelpForeground),
            pathStart,
            pathStart + side.path.orEmpty().length,
          )
      },
      style = fonts.label(Islands.text),
      maxLines = 1,
      overflow = TextOverflow.Ellipsis,
      // The tick box's panel moves the text beside it up.
      modifier = Modifier.padding(top = if (side.tickIcon == null) 2.5.dp else 0.5.dp),
    )
  }
}

/** `DiffUtil.getContentTitleBorderInsets`: top, left, bottom, right. */
@Composable
internal fun titleInsets(): List<Dp> =
  Islands.insets("Diff.ContentTitle.insets", listOf(2, 4, 0, 4)).map { it.dp }

/** The line that holds [offset]. */
internal fun IntArray.lineOf(offset: Int): Int {
  val found = asList().binarySearch(offset)
  return if (found >= 0) found else -found - 2
}

/**
 * The block each of [changes] is painted as on the side that has lines of it: it tells the divider
 * whether the change is included (`DiffDividerDrawUtil.ExcludablePainter`). Null until the marks
 * are here.
 */
internal fun changeBlocks(
  changes: List<DiffChange>,
  highlights: List<List<Highlight>>,
  lineStarts: List<IntArray>,
): List<Highlight?> {
  if (highlights.size != 2) return emptyList()
  val byStart = highlights.map { side ->
    side.filter { it.wholeLines && !it.emptyBlock }.associateBy { it.start }
  }
  return changes.map { change ->
    val (side, line) = if (change.start1 < change.end1) 0 to change.start1 else 1 to change.start2
    lineStarts[side].getOrNull(line)?.let(byStart[side]::get)
  }
}

private fun fileOf(side: DiffSide, state: SessionState): EditorFile? =
  state.embeddedEditors[side.key]

/**
 * The sides of [diff] that show an editor. Their texts come after the tab, so the focus can only go
 * in once this has them.
 */
internal fun shownSides(diff: DiffTab, state: SessionState): List<String> =
  diff.sides.filter { fileOf(it, state) != null }.map { it.key }

/**
 * One side: the main editor's gutter and line numbers. Its gutter's icons work: a change's tick
 * box, and the arrow that copies it to the other side. The side with the file's current version is
 * typed into ([editedFile]); in another one text can be selected and copied.
 */
@Composable
internal fun DiffSideEditor(
  key: String,
  text: String,
  highlights: List<Highlight>,
  scheme: EditorScheme,
  listState: LazyListState,
  scroll: SidewaysScroll,
  /** The caret and the selection's other end. */
  selection: Pair<Int, Int>,
  select: (offset: Int, anchor: Int, EditorFile?) -> Unit,
  nextDifference: (forward: Boolean) -> Boolean,
  /** Goes up when the caret went to a change: the side centres its line. */
  caretToShow: Int,
  modifier: Modifier,
  /** Set for the Unified viewer's one pane: two number columns. */
  unifiedLineNumbers: UnifiedLineNumbers?,
  foldRegions: List<FoldRegion>,
  separators: FoldSeparators,
  isMirrored: Boolean,
  setFoldsExpanded: (Map<Long, Boolean>) -> Unit,
  gutterIcons: List<GutterIcon>,
  iconActions: DiffIconActions,
  /** The file as this side shows it, with all its carets; null where nothing can be typed. */
  editedFile: EditorFile? = null,
  typing: EditorActions = EditorActions({}, {}, { _, _, _ -> }, {}, {}),
  lookup: Lookup? = null,
  closeReadOnlyHint: (() -> Unit)? = null,
  /** Over the marks strip, which then begins below it. */
  statusIcon: (@Composable () -> Unit)? = null,
) {
  val shown =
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
      gutterIcons = gutterIcons,
    )
  EditorView(
    if (editedFile == null) shown
    else
      shown.copy(
        editable = true,
        selectionStart = editedFile.selectionStart,
        selectionEnd = editedFile.selectionEnd,
        caretId = editedFile.caretId,
        caretPast = editedFile.caretPast,
        anchorPast = editedFile.anchorPast,
        otherCarets = editedFile.otherCarets,
        columnMode = editedFile.columnMode,
        canUndo = editedFile.canUndo,
        canRedo = editedFile.canRedo,
        change = editedFile.change,
        version = editedFile.version,
      ),
    scheme,
    EditorActions(
      type = typing.type,
      key = typing.key,
      moveCaret = select,
      undo = typing.undo,
      redo = typing.redo,
      complete = typing.complete,
      lookupKey = typing.lookupKey,
      chooseLookupItem = typing.chooseLookupItem,
      paste = typing.paste,
      pasteSimple = typing.pasteSimple,
      insert = typing.insert,
      correct = typing.correct,
      replaceWord = typing.replaceWord,
      copied = typing.copied,
      runAction = typing.runAction,
      deleteToWord = typing.deleteToWord,
      duplicateLine = typing.duplicateLine,
      deleteLine = typing.deleteLine,
      startNewLine = typing.startNewLine,
      splitLine = typing.splitLine,
      moveCarets = typing.moveCarets,
      caretAction = typing.caretAction,
      cutAtCarets = typing.cutAtCarets,
      dropText = typing.dropText,
      selectRanges = typing.selectRanges,
      placeCarets = typing.placeCarets,
      toggleColumnMode = typing.toggleColumnMode,
      cloneCarets = typing.cloneCarets,
      replaceText = typing.replaceText,
      replaceAll = typing.replaceAll,
      inputOrder = typing.inputOrder,
      nextDifference = nextDifference,
      setFoldsExpanded = setFoldsExpanded,
      gutterAction = { actionId, point -> iconActions.run(key, actionId, point) },
      gutterHover = iconActions.hover,
      gutterTooltip = iconActions.tooltip,
    ),
    modifier,
    kind = EditorKind.DIFF_SIDE,
    scroll = scroll,
    sharedListState = listState,
    unifiedLineNumbers = unifiedLineNumbers,
    foldSeparators = separators,
    isMirrored = isMirrored,
    topEndOverlay = statusIcon,
    errorStripeTop = if (statusIcon == null) 0.dp else ErrorStripe.STATUS_ICON_HEIGHT.dp,
    lookup = lookup,
    closeReadOnlyHint = closeReadOnlyHint,
  )
}

/** Typing in an editor beside the tabs; the session sends it to the one that has the focus. */
internal fun typingActions(session: ClientSession) =
  EditorActions(
    session::type,
    session::key,
    session::moveCaret,
    session::undo,
    session::redo,
    session::complete,
    session::lookupKey,
    session::chooseLookupItem,
    session::paste,
    session::pasteSimple,
    session::insert,
    session::correct,
    session::replaceWord,
    session::copied,
    runAction = session::runEditorAction,
    deleteToWord = { actionId, toStart, camelWords ->
      session.deleteToWord(actionId, toStart, camelWords)
    },
    duplicateLine = session::duplicateLine,
    deleteLine = session::deleteLine,
    startNewLine = session::startNewLine,
    splitLine = session::splitLine,
    moveCarets = session::moveCarets,
    caretAction = session::caretAction,
    cutAtCarets = session::cut,
    dropText = session::dropText,
    selectRanges = session::selectRanges,
    placeCarets = session::placeCarets,
    toggleColumnMode = session::toggleColumnMode,
    toggleInsertMode = session::toggleInsertMode,
    cloneCarets = session::cloneCarets,
    focusEmbedded = session::focusEmbedded,
    replaceText = session::replaceText,
    replaceAll = session::replaceAll,
    inputOrder = session.inputOrder,
  )

/**
 * `SyncScrollSupport.TwosideSyncScrollSupport.syncVerticalScroll`: the [leader]'s line at one third
 * of its height goes through [DiffGeometry.transferLine], and the other side scrolls so that line
 * sits at the same height. Only the leader's position is read, so the follower's scroll never
 * drives the leader back. Sideways (`syncHorizontalScroll`) the other side goes to the same place,
 * as far as its own lines reach.
 */
@Composable
internal fun SyncScroll(
  listStates: List<LazyListState>,
  scrolls: List<SidewaysScroll>,
  visuals: List<VisualLines>,
  leader: Int,
  changes: List<DiffChange>,
) {
  LaunchedEffect(scrolls, leader) {
    val follow = scrolls[1 - leader]
    // Only a scroll moves the other side, not the touch that makes this one the leader.
    snapshotFlow { scrolls[leader].x }.drop(1).collect { follow.x = it.coerceIn(0f, follow.max) }
  }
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
 * the left to its lines on the right, filled in the type's full colour, with a 1 dp middle curve; a
 * change that isn't included has the gutters' paler fill and lines (`ExcludablePainter`).
 */
@Composable
internal fun DiffDivider(
  listStates: List<LazyListState>,
  visuals: List<VisualLines>,
  editorTops: List<Float>,
  changes: List<DiffChange>,
  blocks: List<Highlight?>,
  /** The separators to join, by their folds' start lines. */
  separators: List<DiffFolds.Joined>,
  hoveredFold: Long?,
  scheme: EditorScheme,
  /** The scheme's key of a change's colour. */
  colorKey: (DiffChange) -> String = { DiffMarks.key(DiffGeometry.type(it)) },
) {
  Canvas(Modifier.width(DIVIDER_WIDTH).fillMaxHeight().clipToBounds()) {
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
    // Not over the titles above the texts: `DiffDividerDrawUtil.getDividerGraphics`.
    clipRect(top = editorTops.min()) {
      drawRect(Color(scheme.background))
      for ((change, block) in changes.zip(blocks)) {
        val leftTop = y(0, change.start1) ?: return@clipRect
        val leftBottom = y(0, change.end1) ?: return@clipRect
        val rightTop = y(1, change.start2) ?: return@clipRect
        val rightBottom = y(1, change.end2) ?: return@clipRect
        if (maxOf(leftBottom, rightBottom) < 0 || minOf(leftTop, rightTop) > size.height) continue
        val border = block?.gutterBorder
        val color =
          block?.gutterBackground.takeIf { border != null }
            ?: scheme.style(listOf(listOf(colorKey(change)))).background
            ?: continue
        val shape =
          DiffGeometry.curveTrapezium(size.width, leftTop, leftBottom, rightTop, rightBottom)
        drawPath(path(shape, close = true), Color(color))
        val middle =
          DiffGeometry.middleCurve(size.width, leftTop, leftBottom, rightTop, rightBottom)
        drawPath(path(middle, close = false), Color(color), style = Stroke(1.dp.toPx()))
        if (border != null && block?.dottedBorder == true) {
          // BOLD_DOTTED_STROKE; a side without lines has both lines around its place.
          val dp = 1.dp.toPx()
          fun ends(top: Float, bottom: Float) =
            if (bottom - top < 2 * dp) top - dp to top else top to bottom - dp
          val (left1, left2) = ends(leftTop, leftBottom)
          val (right1, right2) = ends(rightTop, rightBottom)
          val dots =
            Stroke(
              2.3.dp.toPx(),
              pathEffect = PathEffect.dashPathEffect(floatArrayOf(2 * dp, 2 * dp)),
            )
          for ((left, right) in listOf(left1 to right1, left2 to right2)) {
            val line = DiffGeometry.middleCurve(size.width, left, left, right, right)
            drawPath(path(line, close = false), Color(border), style = dots)
          }
        } else if (border != null) {
          // drawCurveLine: 1 dp inside the shape's top and bottom.
          val half = 0.5.dp.toPx()
          for ((left, right) in
            listOf(leftTop + half to rightTop + half, leftBottom - half to rightBottom - half)) {
            val line = DiffGeometry.middleCurve(size.width, left, left, right, right)
            drawPath(path(line, close = false), Color(border), style = Stroke(1.dp.toPx()))
          }
        }
      }
      for (separator in separators) {
        val halfLine = (listStates[0].layoutInfo.visibleItemsInfo.firstOrNull()?.size ?: 0) / 2f
        val left = (y(0, separator.left) ?: return@clipRect) + halfLine
        val right = (y(1, separator.right) ?: return@clipRect) + halfLine
        if (maxOf(left, right) + halfLine < 0 || minOf(left, right) - halfLine > size.height)
          continue
        drawSeparatorConnector(left, right, separator.id == hoveredFold, scheme)
      }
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
 * Find's preview over a file tab: the tab's highlights plus the preview's own marks, in layer order
 * (without a tab they are in its own highlights already).
 */
internal fun highlightsWithMarks(highlights: List<Highlight>, marks: List<Highlight>?) =
  if (marks.isNullOrEmpty()) highlights
  else (highlights + marks).sortedWith(compareBy({ it.layer }, { it.start }))
