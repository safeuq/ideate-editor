package io.github.safeuq.ideate.client.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.isCtrlPressed
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.min
import com.intellij.diff.util.Side
import com.intellij.diff.util.ThreeSide
import io.github.safeuq.ideate.client.IdeateBundle
import io.github.safeuq.ideate.client.session.DiffChange
import io.github.safeuq.ideate.client.session.DocumentLines
import io.github.safeuq.ideate.client.session.EditorFile
import io.github.safeuq.ideate.client.session.EditorKey
import io.github.safeuq.ideate.client.session.EditorScheme
import io.github.safeuq.ideate.client.session.GutterIcon
import io.github.safeuq.ideate.client.session.GutterIcons
import io.github.safeuq.ideate.client.session.Highlight
import io.github.safeuq.ideate.client.session.MergeChange
import io.github.safeuq.ideate.client.session.MergeMarks
import io.github.safeuq.ideate.client.session.MergeOperation
import io.github.safeuq.ideate.client.session.MergeState
import io.github.safeuq.ideate.client.session.VisualLines
import io.github.safeuq.ideate.client.session.syntaxColours
import io.github.safeuq.ideate.client.ui.component.DefaultButton
import io.github.safeuq.ideate.client.ui.component.OutlinedButton
import io.github.safeuq.ideate.client.ui.dialog.DialogAction
import io.github.safeuq.ideate.client.ui.dialog.DialogLook
import io.github.safeuq.ideate.client.ui.dialog.DialogTitleBar
import io.github.safeuq.ideate.client.ui.dialog.DialogWindow
import io.github.safeuq.ideate.client.ui.dialog.MessageDialog
import io.github.safeuq.ideate.client.ui.dialog.MessageKind
import io.github.safeuq.ideate.client.ui.dialog.dialogFrame
import io.github.safeuq.ideate.client.ui.theme.Islands
import io.github.safeuq.ideate.client.ui.theme.LocalClientFonts
import io.github.safeuq.ideate.client.ui.theme.label
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Measured in JetBrains Client (docs/plans/merge-window.md, "Layout"). */
private object MergeLook {
  val width = 1000.dp
  val height = 700.dp
  val titleHeight = 17.dp
  val lockSize = 14.dp

  /** Below it three texts next to each other have less than 200 each, so they are stacked. */
  val stackedBelow = 900.dp
}

/** A question over the merge window, with what its first button does. */
private class MergeQuestion(
  val title: String,
  val text: String,
  val yes: String,
  val no: String,
  val onYes: () -> Unit,
)

/**
 * IntelliJ's merge window (`MergeWindow`, `TextMergeViewer`) for texts only Ideate has: the file's
 * own text, the result, and the text to bring in, next to each other. The result is Ideate's until
 * [apply] gets it (deviation D71 in docs/deviations.md).
 */
@Composable
internal fun MergeWindow(
  work: MergeWork,
  scheme: EditorScheme,
  apply: (result: String) -> Unit,
  /** Closed without Apply. */
  close: () -> Unit,
  /** Accept Left for a file that is gone. */
  keepDeleted: () -> Unit,
  softKeyboardOpen: Boolean = WindowInsets.ime.getBottom(LocalDensity.current) > 0,
) {
  var question by remember(work) { mutableStateOf<MergeQuestion?>(null) }
  LaunchedEffect(work) { work.compare() }
  val round = work.round

  /** `MergeUtil.showConfirmDiscardChangesDialog`. */
  fun ifDiscarded(action: String, then: () -> Unit) {
    if (round?.isModified != true) return then()
    question =
      MergeQuestion(
        action,
        IdeateBundle.message("merge.discard.text", action.lowercase()),
        IdeateBundle.message("merge.discard.yes", action),
        IdeateBundle.message("merge.continue"),
        then,
      )
  }
  val cancel = {
    if (!work.isApplying) ifDiscarded(IdeateBundle.message("merge.cancel.title"), close)
  }
  fun acceptAll(side: Side, action: String) =
    ifDiscarded(action) {
      checkNotNull(round) { "Accept needs the compared texts" }.act { acceptAll(side) }
      apply(round.editor.session.text)
    }
  /** The text is deleted with it, so it asks in any case. */
  fun keepFileDeleted() {
    question =
      MergeQuestion(
        IdeateBundle.message("merge.keep.deleted"),
        IdeateBundle.message("merge.keep.deleted.text", work.path.substringAfterLast('/')),
        IdeateBundle.message("merge.keep.deleted"),
        IdeateBundle.message("merge.continue"),
        keepDeleted,
      )
  }

  /** `MergeThreesideViewer.handleResolvedCase`. */
  fun applyResult() {
    val merged = checkNotNull(round) { "Apply needs the compared texts" }
    val conflicts = merged.state.conflictsLeft
    val changes = merged.state.changesLeft - conflicts
    if (conflicts + changes == 0) return apply(merged.editor.session.text)
    question =
      MergeQuestion(
        IdeateBundle.message("merge.apply"),
        IdeateBundle.message("merge.apply.unprocessed", changes, conflicts),
        IdeateBundle.message("merge.apply.yes"),
        IdeateBundle.message("merge.continue"),
      ) {
        apply(merged.editor.session.text)
      }
  }

  val windowSize = LocalWindowInfo.current.containerSize
  val (windowWidth, windowHeight) =
    with(LocalDensity.current) { windowSize.width.toDp() to windowSize.height.toDp() }
  // DiffUtil.getDefaultDiffWindowSize: 80 % of the screen; never larger than Ideate's window.
  val width = maxOf(MergeLook.width, windowWidth * 0.8f).coerceAtMost(windowWidth)
  // Deviation D72 (docs/deviations.md): by the window's width, not the device.
  val isStacked = windowWidth < MergeLook.stackedBelow
  // Stacked, all the height there is goes to the texts: about 9 lines each on a phone.
  val height =
    if (isStacked) windowHeight
    else maxOf(MergeLook.height, windowHeight * 0.8f).coerceAtMost(windowHeight)
  // Without a default action: Enter in one of the texts must not apply anything.
  DialogWindow(emptyList(), cancel, focusFrame = false, docks = false) {
    // The room above the soft keyboard, as SettingsFrame.
    BoxWithConstraints {
      Column(Modifier.size(width, min(height, maxHeight)).dialogFrame()) {
        DialogTitleBar(IdeateBundle.message("merge.title", work.path.substringAfterLast('/')))
        if (work.isNewRound) EditorNotificationPanel(IdeateBundle.message("merge.new.round"))
        work.note?.let { EditorNotificationPanel(it) }
        if (work.isDeleted)
          EditorNotificationPanel(
            IdeateBundle.message("merge.deleted", work.path.substringAfterLast('/')),
          )
        work.failure?.let { EditorNotificationPanel(it) }
        if (round == null)
          Box(Modifier.weight(1f).fillMaxWidth(), Alignment.Center) {
            BasicText(
              IdeateBundle.message("merge.comparing"),
              style = LocalClientFonts.current.label(Islands.textSecondary),
            )
          }
        else {
          MergeToolbar(round, enabled = !work.isApplying, isStacked) {
            question =
              MergeQuestion(
                IdeateBundle.message("merge.reset.title"),
                IdeateBundle.message("merge.reset.text"),
                IdeateBundle.message("merge.reset.yes"),
                IdeateBundle.message("dialog.cancel"),
              ) {
                round.act(keepsCaret = true) { reset() }
              }
          }
          MergePanes(
            round,
            work.path,
            work.isDeleted,
            scheme,
            isStacked,
            resultOnly = isStacked && softKeyboardOpen,
            Modifier.weight(1f).fillMaxWidth(),
          )
          if (isStacked) MergeDifferenceBar(round, enabled = !work.isApplying)
        }
        Box(Modifier.fillMaxWidth().height(1.dp).background(Islands.southPanelDivider))
        // One row; on a phone too narrow for it the second pair goes to a second row.
        FlowRow(
          Modifier.fillMaxWidth().padding(DialogLook.southPadding),
          Arrangement.SpaceBetween,
          Arrangement.spacedBy(12.dp),
        ) {
          val isReady = round != null && !work.isApplying
          val left = IdeateBundle.message("merge.accept.left")
          val right = IdeateBundle.message("merge.accept.right")
          Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            if (work.isDeleted)
              OutlinedButton(
                IdeateBundle.message("merge.keep.deleted"),
                enabled = isReady,
                onClick = ::keepFileDeleted,
              )
            else OutlinedButton(left, enabled = isReady) { acceptAll(Side.LEFT, left) }
            OutlinedButton(right, enabled = isReady) { acceptAll(Side.RIGHT, right) }
          }
          Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            val cancelButton: @Composable RowScope.() -> Unit = {
              OutlinedButton(
                IdeateBundle.message("dialog.cancel"),
                enabled = !work.isApplying,
                onClick = cancel,
              )
            }
            if (IS_MAC) cancelButton()
            DefaultButton(
              IdeateBundle.message("merge.apply"),
              enabled = isReady,
              onClick = ::applyResult,
            )
            if (!IS_MAC) cancelButton()
          }
        }
      }
    }
  }
  question?.let {
    val no = { question = null }
    MessageDialog(
      it.title,
      it.text,
      MessageKind.QUESTION,
      listOf(
        DialogAction(it.yes) {
          question = null
          it.onYes()
        },
        DialogAction(it.no, isCancel = true, onClick = no),
      ),
      onCancel = no,
    )
  }
}

/**
 * The three texts with their titles, IntelliJ's `ThreesideContentPanel`. [isStacked]: from top to
 * bottom at full width, without dividers; then [resultOnly] leaves the room to the text typed into.
 */
@Composable
private fun MergePanes(
  round: MergeRound,
  path: String,
  isDeleted: Boolean,
  scheme: EditorScheme,
  isStacked: Boolean,
  resultOnly: Boolean,
  modifier: Modifier,
) {
  // Read, so that each change of the result shows.
  round.revision
  val state = round.state
  val text = round.editor.session.text
  val lines = remember(text) { DocumentLines.of(text) }
  val documents = listOf(round.left, lines, round.right)
  val words by
    produceState(emptyList<List<List<IntRange>>>(), state) {
      value =
        withContext(Dispatchers.Default) {
          MergeMarks.words(state, round.leftLines, round.rightLines)
        }
    }
  val sides = listOf(ThreeSide.LEFT, ThreeSide.BASE, ThreeSide.RIGHT)
  // Made here: the backend colours no text of a merge. In the composition, as a later one would
  // have the colours beside what is typed for a moment.
  val syntax = documents.map { document ->
    remember(document, path, scheme) {
      syntaxColours(path, document.text).map { it.toHighlight(scheme) }
    }
  }
  val highlights =
    remember(state, words, scheme, round, syntax) {
      sides.mapIndexed { index, side ->
        val document = documents[index]
        MergeMarks.highlights(
          state,
          side,
          document.starts,
          document.text.length,
          words,
          scheme,
        ) + syntax[index]
      }
    }
  val icons =
    remember(state, round) {
      sides.mapIndexed { index, side ->
        MergeMarks.icons(state, side, documents[index].starts, round.model::canResolve)
      }
    }
  val visuals =
    remember(round, lines) { documents.map { VisualLines(it.starts, it.text.length, emptyList()) } }
  // New ones for the other layout: its texts all start at the result's caret, as on opening.
  val listStates = remember(round, isStacked) { List(3) { LazyListState() } }
  val scrolls = remember(round, isStacked) { List(3) { SidewaysScroll() } }
  val changes = remember(state) { listOf(ThreeSide.LEFT, ThreeSide.RIGHT).map { pair(state, it) } }
  // SyncScrollSupport.ThreesideSyncScrollSupport: a side moves the result, that the other side.
  SyncScroll(
    listStates.take(2),
    scrolls.take(2),
    visuals.take(2),
    leader = if (round.leader == 0) 0 else 1,
    changes[0].map { it.second },
  )
  SyncScroll(
    listStates.drop(1),
    scrolls.drop(1),
    visuals.drop(1),
    leader = if (round.leader == 2) 1 else 0,
    changes[1].map { it.second },
  )
  // Whether Ctrl is held, from the last pointer event.
  val isCtrlHeld = remember { booleanArrayOf(false) }
  fun run(iconId: Long, side: Side) {
    val (operation, change) = MergeMarks.operation(iconId)
    round.run(operation, change, side, withCtrl = isCtrlHeld[0])
  }
  val resultFocus = remember { FocusRequester() }
  LaunchedEffect(round) { runCatching { resultFocus.requestFocus() } }
  // The result has the focus from the start, but a soft keyboard would cover the texts to compare.
  var resultTapped by remember { mutableStateOf(false) }
  val softKeyboard = LocalEditorTextInput.current
  LaunchedEffect(round, isStacked) { round.leader = 1 }

  @Composable
  fun pane(
    index: Int,
    title: String,
    grey: String? = null,
    modifier: Modifier,
    content: @Composable RowScope.() -> Unit,
  ) =
    Column(
      modifier.pointerInput(round, index) {
        awaitPointerEventScope {
          while (true) {
            isCtrlHeld[0] =
              awaitPointerEvent(PointerEventPass.Initial).keyboardModifiers.isCtrlPressed
            round.leader = index
          }
        }
      },
    ) {
      MergeTitle(title, grey, scheme)
      Row(Modifier.fillMaxSize().clipToBounds()) { content() }
    }

  @Composable
  fun divider(first: Int, side: ThreeSide) {
    val shown = changes[first].filter { (change) -> MergeMarks.isShown(change, side) }
    val keys = shown.associate { (change, place) -> place to MergeMarks.colorKey(change) }
    val byChange =
      highlights[if (first == 0) 0 else 2].filter { it.wholeLines }.associateBy { it.id }
    DiffDivider(
      listStates.subList(first, first + 2),
      visuals.subList(first, first + 2),
      // Both titles have the same height, and the divider starts below them.
      listOf(0f, 0f),
      shown.map { it.second },
      shown.map { (change) -> byChange[state.changes.indexOf(change).toLong()] },
      emptyList(),
      hoveredFold = null,
      scheme,
      colorKey = { keys.getValue(it) },
    )
  }

  @Composable
  fun side(index: Int, title: String, modifier: Modifier) =
    pane(index, title, modifier = modifier) {
      SidePane(
        index,
        round,
        documents[index],
        highlights[index],
        icons[index],
        listStates[index],
        scrolls[index],
        visuals[index],
        scheme,
        run = { run(it, if (index == 0) Side.LEFT else Side.RIGHT) },
      )
    }

  @Composable
  fun result(modifier: Modifier) =
    pane(1, IdeateBundle.message("merge.result"), path.substringAfterLast('/'), modifier) {
      CompositionLocalProvider(
        LocalEditorTextInput provides if (resultTapped) softKeyboard else { _ -> Modifier },
      ) {
        ResultPane(
          round,
          text,
          highlights[1],
          icons[1],
          listStates[1],
          scrolls[1],
          scheme,
          Modifier.weight(1f).fillMaxHeight().focusRequester(resultFocus).pointerInput(Unit) {
            awaitEachGesture {
              awaitFirstDown(requireUnconsumed = false, PointerEventPass.Initial)
              if (waitForUpOrCancellation(PointerEventPass.Initial) != null) resultTapped = true
            }
          },
          run = { run(it, Side.LEFT) },
        )
      }
    }
  val left =
    if (isDeleted) IdeateBundle.message("merge.local.version.deleted")
    else IdeateBundle.message("merge.local.version")
  val right = IdeateBundle.message("merge.patched.version")
  if (isStacked)
    Column(modifier) {
      val third = Modifier.weight(1f).fillMaxWidth()
      if (!resultOnly) {
        side(0, left, third)
        Box(Modifier.fillMaxWidth().height(1.dp).background(Islands.separator))
      }
      result(third)
      if (!resultOnly) {
        Box(Modifier.fillMaxWidth().height(1.dp).background(Islands.separator))
        side(2, right, third)
      }
    }
  else
    Row(modifier) {
      val third = Modifier.weight(1f).fillMaxHeight()
      side(0, left, third)
      Column(Modifier.width(DIVIDER_WIDTH)) {
        val (top, _, bottom) = titleInsets()
        Spacer(Modifier.height(top + MergeLook.titleHeight + bottom))
        TitleLine(scheme)
        divider(0, ThreeSide.LEFT)
      }
      result(third)
      Column(Modifier.width(DIVIDER_WIDTH)) {
        val (top, _, bottom) = titleInsets()
        Spacer(Modifier.height(top + MergeLook.titleHeight + bottom))
        TitleLine(scheme)
        divider(1, ThreeSide.RIGHT)
      }
      side(2, right, third)
    }
}

/** Each change's lines in [side] and the result, the one on the left first. */
private fun pair(state: MergeState, side: ThreeSide): List<Pair<MergeChange, DiffChange>> =
  state.changes.map { change ->
    val own = MergeMarks.lines(change, side)
    val ownToResult = DiffChange(own.first, own.last + 1, change.start, change.end)
    change to if (side == ThreeSide.LEFT) ownToResult else DiffGeometry.swapped(ownToResult)
  }

/**
 * The line over a text; a lock where nobody can type (`DiffUtil.createTitle`): 17 dp and the
 * theme's [titleInsets].
 */
@Composable
private fun MergeTitle(title: String, grey: String?, scheme: EditorScheme) {
  val (top, left, bottom, right) = titleInsets()
  val lockGap = if (grey == null) 2.dp else 0.dp
  Column {
    Row(
      Modifier.fillMaxWidth()
        .padding(left + lockGap, top, right + lockGap, bottom)
        .height(MergeLook.titleHeight),
      verticalAlignment = Alignment.CenterVertically,
    ) {
      if (grey == null)
        LocalIcons.current.painter("expui/diff/disableEditing.svg")?.let {
          Image(it, null, Modifier.size(MergeLook.lockSize))
        }
      BasicText(
        buildAnnotatedString {
          append(title)
          if (grey != null) {
            append("  ")
            pushStyle(SpanStyle(Islands.contextHelpForeground))
            append(grey)
          }
        },
        style = LocalClientFonts.current.label(Islands.text),
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
      )
    }
    TitleLine(scheme)
  }
}

/**
 * The line under the titles, which goes through the dividers; only with Islands
 * (`DiffContentPanel`, `DiffUtil.getContentTitleSeparatorColor`).
 */
@Composable
private fun TitleLine(scheme: EditorScheme) {
  if (!Islands.isIslands) return
  val color = scheme.color("TEARLINE_COLOR")?.let(::Color) ?: Islands.separator
  Box(Modifier.fillMaxWidth().height(1.dp).background(color))
}

/** The text at the left or the right: read-only, its icons bring its changes into the result. */
@Composable
private fun RowScope.SidePane(
  index: Int,
  round: MergeRound,
  document: DocumentLines,
  highlights: List<Highlight>,
  icons: List<GutterIcon>,
  listState: LazyListState,
  scroll: SidewaysScroll,
  visual: VisualLines,
  scheme: EditorScheme,
  run: (iconId: Long) -> Unit,
) {
  val isMirrored = index == 0
  var selection by remember(round) { mutableStateOf(0 to 0) }
  val gutter = diffGutterSize(listOf(document.count), maxIcons = 2)
  val separators =
    remember(gutter) {
      FoldSeparators(
        mirroredGutter = gutter.width.takeIf { isMirrored },
        hovered = { null },
        hover = {},
        expand = {},
        loadLabel = { _, _ -> null },
      )
    }
  val iconActions = mergeIconActions(icons, run)
  DiffSideEditor(
    "merge:$index",
    document.text,
    highlights,
    scheme,
    listState,
    scroll,
    selection,
    select = { offset, anchor, _ ->
      selection =
        offset.coerceIn(0, document.text.length) to anchor.coerceIn(0, document.text.length)
    },
    nextDifference = round::nextDifference,
    caretToShow = 0,
    Modifier.weight(1f).fillMaxHeight().clipToBounds(),
    unifiedLineNumbers = null,
    foldRegions = emptyList(),
    separators,
    isMirrored,
    setFoldsExpanded = {},
    if (isMirrored) emptyList() else icons,
    iconActions,
  )
  if (isMirrored)
    DiffGutter(
      listState,
      visual,
      document.starts,
      highlights,
      foldRegions = emptyList(),
      document.starts.lineOf(selection.first),
      separators,
      setFoldsExpanded = {},
      scheme,
      gutter,
      icons,
      iconActions,
      clickIcon = { icon, _ -> run(icon.id) },
    )
}

/** The text in the middle, typed into as in a tab ([OwnTextEditor]). */
@Composable
private fun ResultPane(
  round: MergeRound,
  text: String,
  highlights: List<Highlight>,
  icons: List<GutterIcon>,
  listState: LazyListState,
  scroll: SidewaysScroll,
  scheme: EditorScheme,
  modifier: Modifier,
  run: (iconId: Long) -> Unit,
) {
  val editor = round.editor
  val session = editor.session
  val primary = session.primary
  val iconActions = mergeIconActions(icons, run)
  EditorView(
    EditorFile(
      path = "merge:result",
      text = text,
      highlights = highlights,
      indentGuides = emptyList(),
      gutterIcons = icons,
      caret = session.caret,
      selectionStart = session.selectionStart,
      selectionEnd = session.selectionEnd,
      caretId = primary.id,
      caretPast = primary.past,
      anchorPast = primary.anchorPast,
      otherCarets = session.carets - primary,
      columnMode = session.columnMode,
      insertMode = session.insertMode,
      editable = true,
      caretToShow = round.caretToShow,
      canUndo = round.model.canUndo,
      canRedo = round.model.canRedo,
      change = session.change,
      version = session.backendDocumentVersion,
    ),
    scheme,
    remember(round, icons) {
      EditorActions(
        type = { editor.act { type(it) } },
        key = {
          editor.act {
            when (it) {
              EditorKey.ENTER -> enter()
              EditorKey.BACKSPACE -> backspace()
              EditorKey.DELETE -> delete()
            }
          }
        },
        moveCaret = { offset, anchor, shown ->
          editor.act { moveCaret(offset, anchor, shown) }
        },
        undo = { round.act { undo() } },
        redo = { round.act { redo() } },
        paste = { editor.act { paste(it) } },
        pasteSimple = { editor.act { paste(it) } },
        insert = { editor.act { insert(it) } },
        correct = { typed, deleted, text -> editor.act { correct(typed, deleted, text) } },
        replaceWord = { shown, start, end, replacement ->
          editor.act { replaceWord(shown, start, end, replacement) }
        },
        deleteToWord = { actionId, toStart, camelWords ->
          editor.act { deleteToWord(actionId, toStart, camelWords) }
        },
        duplicateLine = { editor.act { duplicateLine() } },
        deleteLine = { editor.act { deleteLine() } },
        startNewLine = { editor.act { startNewLine() } },
        splitLine = { editor.act { splitLine() } },
        moveCarets = { moved, shown -> editor.act { moveCarets(moved, shown) } },
        caretAction = { actionId, offset, repeated, shown ->
          editor.act {
            if (offset == null) caretAction(actionId, repeated = repeated)
            else caretAction(actionId, offset, repeated, shown)
          }
        },
        cutAtCarets = { editor.act { cut() } },
        selectRanges = { ranges, shown -> editor.act { selectRanges(ranges, shown) } },
        placeCarets = { places, shown -> editor.act { placeCarets(places, shown) } },
        toggleColumnMode = { editor.act { toggleColumnMode(it) } },
        toggleInsertMode = { editor.act { toggleInsertMode() } },
        cloneCarets = { above, times, repeated ->
          editor.act { cloneCarets(above, times, repeated) }
        },
        replaceText = { change, caretAfter, shown ->
          editor.act { replace(change, caretAfter, shown) }
        },
        replaceAll = { editor.act { replaceAll(it) } },
        gutterAction = { actionId, point -> iconActions.run("", actionId, point) },
        gutterTooltip = iconActions.tooltip,
        nextDifference = round::nextDifference,
      )
    },
    modifier.clipToBounds(),
    scroll = scroll,
    sharedListState = listState,
  )
}

/** `ThreesideMergeHighlighters.createIconRenderer`: what the icons do and say. */
private fun mergeIconActions(icons: List<GutterIcon>, run: (iconId: Long) -> Unit) =
  DiffIconActions(
    run = { _: String, actionId: String, _: IntOffset ->
      icons
        .firstOrNull { GutterIcons.gutterClickAction(it, rightButton = false) == actionId }
        ?.let { run(it.id) }
    },
    tooltip = { icon, found ->
      found(
        when (MergeMarks.operation(icon.id).first) {
          MergeOperation.ACCEPT -> IdeateBundle.message("merge.accept")
          MergeOperation.IGNORE -> IdeateBundle.message("merge.ignore")
          MergeOperation.RESOLVE -> IdeateBundle.message("merge.resolve")
        },
      )
    },
  )
