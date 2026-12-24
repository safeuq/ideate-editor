package io.github.safeuq.ideate.client.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SnapshotMutationPolicy
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.referentialEqualityPolicy
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.structuralEqualityPolicy
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.geometry.Offset
import io.github.safeuq.ideate.client.IdeateBundle
import io.github.safeuq.ideate.client.session.AddedLogpointBox
import io.github.safeuq.ideate.client.session.BreakpointHoverType
import io.github.safeuq.ideate.client.session.ChangeLines
import io.github.safeuq.ideate.client.session.DocumentLines
import io.github.safeuq.ideate.client.session.EditorFile
import io.github.safeuq.ideate.client.session.FoldRegion
import io.github.safeuq.ideate.client.session.GutterIcon
import io.github.safeuq.ideate.client.session.Highlight
import io.github.safeuq.ideate.client.session.InlineHint
import io.github.safeuq.ideate.client.session.LineAnnotation
import io.github.safeuq.ideate.client.session.LineBreakpoint
import io.github.safeuq.ideate.client.session.Lookup
import io.github.safeuq.ideate.client.session.VisualLines
import io.github.safeuq.ideate.client.ui.keymap.KeyContext
import kotlin.reflect.KProperty
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.delay

/*
 * The states of EditorView, in groups. Not single variables in the function: the Android compiler
 * (D8) needs a register for each, and with more than 255 it can put two values into one register;
 * Android then refuses the class when a file opens (issue 706).
 */

/** What is under the pointer in one file, and the popups and tooltips that follow from it. */
internal class EditorHover {
  // The marker under the mouse pointer (hand, drawn wider) and the change popup.
  var hoveredChange by mutableStateOf<Long?>(null)
  var changePopup by mutableStateOf<ChangePopupState?>(null)

  // The gutter icon under the pointer and the pointer's place; its tooltip once the backend
  // answered (EditorGutterComponentImpl.computeTooltipInBackground), after TOOLTIP_DELAY_MS.
  var hoveredGutterIcon by mutableStateOf<Pair<GutterIcon, Offset>?>(null)
  var gutterTooltip by mutableStateOf<Pair<Offset, String>?>(null)

  // A click on this icon ran its action or opened its menu: no tooltip until the pointer leaves it.
  var tooltipHiddenFor by mutableStateOf<Long?>(null)

  // The line whose number the pointer is over when it takes a breakpoint, and the tooltip's place:
  // JetBrains Client's ghost breakpoint (BreakpointPromoterEditorListener) and its "Add Breakpoint"
  // tooltip after TOOLTIP_DELAY_MS. Between the lines it is the logpoint's ghost and "Add Logpoint"
  // (XLogpointInterLineConfigurationProvider).
  var breakpointGhost by mutableStateOf<BreakpointGhost?>(null)

  // The hint under the mouse pointer (InlayMouseMotionListener.inlayUnderCursor), the pointer's
  // place when it came there, its tooltip, and its action while ⌘ (Ctrl) is held.
  var hoveredHint by mutableStateOf<Pair<PlacedHint, Offset>?>(null)

  var hintTooltip by mutableStateOf<Pair<Offset, String>?>(null)

  var hintLink by mutableStateOf<HoveredHint?>(null)

  // The text annotation under the pointer and its tooltip's place; the tooltip after
  // TOOLTIP_DELAY_MS, in the gutter icon's tooltip.
  var hoveredAnnotation by mutableStateOf<Pair<LineAnnotation, Offset>?>(null)

  // The problems under the resting mouse pointer and where the pointer is; shown after
  // TOOLTIP_DELAY_MS. List of highlights at the offset, most severe first.
  var hovered by mutableStateOf<Pair<List<Highlight>, Offset>?>(null)

  var hoverShown by mutableStateOf<Pair<List<Highlight>, Offset>?>(null)

  // The pointer is over the popup: keep it, so its fix link can be clicked.
  var overHoverPopup by mutableStateOf(false)

  // The pointer over the scrollbar stripe at a line out of view, and the pointer's y: IntelliJ
  // shows that part of the file (EditorMarkupModelImpl.showToolTipByMouseMove →
  // EditorFragmentRenderer), the first time after 300 ms, then following the pointer at once.
  var stripeLine by mutableStateOf<Pair<Int, Float>?>(null)

  var stripeShown by mutableStateOf<Pair<Int, Float>?>(null)

  // The pointer on the stripe near marks of lines in view: their problems' texts, and the y of the
  // nearest mark's middle (showToolTipByMouseMove's second half, getNearestRangeHighlighter).
  var stripeMarks by mutableStateOf<Pair<List<Highlight>, Float>?>(null)

  /** The tooltips and popups after their waiting times. */
  @Composable
  fun Effects(actions: EditorActions, breakpointsByLine: Map<Int, LineBreakpoint>) {
    val ghostLineHasBreakpoint = breakpointGhost?.let { breakpointsByLine[it.line] } != null
    LaunchedEffect(breakpointGhost, ghostLineHasBreakpoint) {
      val ghost = breakpointGhost ?: return@LaunchedEffect
      val position = ghost.at
      val interLine = ghost.type == BreakpointHoverType.INTER_LINE_ONLY
      // A line with a breakpoint shows that breakpoint, not the ghost; the inter-line ghost shows
      // over it.
      if (ghostLineHasBreakpoint && !interLine) return@LaunchedEffect
      val tooltip =
        if (interLine) IdeateBundle.message("logpoint.add")
        else IdeateBundle.message("breakpoint.add")
      try {
        delay(TOOLTIP_DELAY_MS)
        gutterTooltip = position to tooltip
        awaitCancellation()
      } finally {
        if (gutterTooltip?.second == tooltip) gutterTooltip = null
      }
    }
    LaunchedEffect(hoveredGutterIcon?.first?.id) {
      gutterTooltip = null
      val (icon, position) = hoveredGutterIcon ?: return@LaunchedEffect
      actions.gutterHover(icon, true)
      try {
        delay(TOOLTIP_DELAY_MS)
        actions.gutterTooltip(icon) { text ->
          if (
            text != null && hoveredGutterIcon?.first?.id == icon.id && tooltipHiddenFor != icon.id
          )
            gutterTooltip = position to text
        }
        awaitCancellation()
      } finally {
        actions.gutterHover(icon, false)
      }
    }
    LaunchedEffect(hoveredHint?.first?.id) {
      hintTooltip = null
      val (placed, position) = hoveredHint ?: return@LaunchedEffect
      if (placed.hint.kind == InlineHint.Kind.DECLARATIVE)
        hintTooltip = placed.hint.tooltip?.takeIf { it.isNotBlank() }?.let { position to it }
      else
        actions.hintTooltip(placed.hint, placed.id) { text ->
          if (text != null && hoveredHint?.first?.id == placed.id) hintTooltip = position to text
        }
    }
    LaunchedEffect(hoveredAnnotation?.first) {
      val (annotation, position) = hoveredAnnotation ?: return@LaunchedEffect
      val tooltip = annotation.tooltip?.takeIf { it.isNotBlank() } ?: return@LaunchedEffect
      try {
        delay(TOOLTIP_DELAY_MS)
        gutterTooltip = position to tooltip
        awaitCancellation()
      } finally {
        if (gutterTooltip?.second == tooltip) gutterTooltip = null
      }
    }
    LaunchedEffect(hovered?.first?.map { it.id }, overHoverPopup) {
      if (overHoverPopup) return@LaunchedEffect
      val resting = hovered
      if (resting == null) {
        // Time to move the pointer from the problem down into the popup.
        delay(HOVER_HIDE_DELAY_MS)
        hoverShown = null
        return@LaunchedEffect
      }
      if (resting.first.map { it.id }.toSet() == hoverShown?.first?.map { it.id }?.toSet())
        return@LaunchedEffect
      hoverShown = null
      delay(TOOLTIP_DELAY_MS)
      hoverShown = resting
    }
    LaunchedEffect(stripeLine != null) {
      if (stripeLine == null) {
        stripeShown = null
        return@LaunchedEffect
      }
      delay(FRAGMENT_DELAY_MS)
      snapshotFlow { stripeLine }.collect { stripeShown = it }
    }
  }
}

/** Where the mouse is besides [EditorHover], and the last press; kept when another file shows. */
internal class EditorPress {
  // Over a link of the text that a plain click follows (a console's): the hand.
  var overTextLink by mutableStateOf(false)

  // The mouse over the gutter: IntelliJ shows the arrow there and the I-beam over the text.
  var overGutter by mutableStateOf(false)

  // Over a gutter icon that does something on a click: the hand.
  var overGutterIcon by mutableStateOf(false)

  // A left click on a gutter icon opened its popup group here (px in the editor).
  var gutterMenuAnchor by mutableStateOf<Offset?>(null)

  // The editor's top-left in the window (px), for a gutter click's point.
  var editorOrigin by mutableStateOf(Offset.Zero)

  // The last press was a middle click or Alt+left click (invokeGutterAction's middle action).
  var middlePress by mutableStateOf(false)
  var fingerPress by mutableStateOf(false)
  var shiftPress by mutableStateOf(false)
  var controlPress by mutableStateOf(false)
  val mousePresses = MousePresses()
}

/** What the caret of one file keeps between two actions. */
internal class EditorCaretMemory(addedLogpointBox: AddedLogpointBox?) {
  val keptColumns = KeptColumns()
  val sentMoves = SentMoves()
  val lastAction = LastAction()

  // IntelliJ's light bulb (IntentionHintComponent). JetBrains Client asks for it about 280 ms
  // after each caret stop; it is asked again when the text or the problems change.
  var bulb by mutableStateOf<String?>(null)
  var dragAnchor by mutableIntStateOf(0)

  // A box opened while this file shows takes focus (createEditorsForOpenEditors(true)); the value
  // already there when the view opened is an old one (editorOpened: no focus).
  var shownAdded by mutableStateOf(addedLogpointBox)

  // The primary caret after the find bar's Select All Occurrences, which doesn't scroll to it.
  var caretLeftOutOfView by mutableIntStateOf(-1)
  var heightFollowed by mutableIntStateOf(0)
}

/** The editor's focus, and what takes it or waits for it; kept when another file shows. */
internal class EditorFocus {
  val focusRequester = FocusRequester()
  var focused by mutableStateOf(false)

  // Focus in a child (the logpoint box's field): its keys are not the editor's.
  var focusInChild by mutableStateOf(false)

  // The logpoint box an arrow key moves the caret into.
  var logpointFocus by mutableStateOf<LogpointArrows.IntoBox?>(null)
  var caretOn by mutableStateOf(true)
  var refocusAfterFind by mutableIntStateOf(0)

  /** A replacement template with an error, e.g. "No group 2": Replace Error's message. */
  var replaceError by mutableStateOf<String?>(null)
}

/**
 * What the pointer handlers and other long-lived lambdas read: the values of the last composition,
 * as `rememberUpdatedState` gives them. Each is a state of its own, so a reader of one doesn't run
 * again when another changes.
 */
internal class EditorLatest {
  // By identity: comparing two contents goes through all highlights.
  var file by LatestState<EditorFile>(referentialEqualityPolicy())

  private var mostIcons: Pair<String, Int>? = null

  /**
   * The most icons a line of the file at [path] has had, now [icons]: the icons' column gets wider,
   * never narrower, so a diff's text doesn't move when its last arrow goes
   * (`EditorGutterComponentImpl.calcLineMarkerAreaWidth` with `canShrink` false).
   *
   * shortcut: only for a diff's side, a tab's column still gets narrower; when that is reported,
   * drop the check of the kind.
   */
  fun mostIcons(path: String, icons: Int): Int {
    val most = maxOf(icons, mostIcons?.takeIf { it.first == path }?.second ?: 0)
    mostIcons = path to most
    return most
  }

  var lines by LatestState<DocumentLines>()
  var visual by LatestState<VisualLines>()
  var mapper by LatestState<EditorCoordinateMapper>()
  var rowGaps by LatestState<Map<Int, Int>>()
  var hints by LatestState<Map<Int, RowHints>>()
  var foldAnchors by LatestState<Map<Int, FoldRegion>>()
  var searchHighlights by LatestState<List<Highlight>>()
  var annotationsByLine by LatestState<Map<Int, List<LineAnnotation?>>>()
  var gutterIcons by LatestState<Map<Int, List<GutterIcon>>>()
  var changeRanges by LatestState<List<ChangeLines>>()

  /** By line; [breakpointList] has all of them. */
  var breakpoints by LatestState<Map<Int, LineBreakpoint>>()
  var breakpointList by LatestState<List<LineBreakpoint>>()

  /** Lines with an inter-line breakpoint above them. */
  var interLineLines by LatestState<Set<Int>>()
  var lookup by LatestState<Lookup?>()
  var areRowsKnown by LatestState<Boolean>()
  var mouseContext by LatestState<KeyContext>()
  var localClipboard by LatestState<(List<MenuEntry>) -> List<MenuEntry>>()
  var perform by LatestState<(String) -> Boolean>()
}

/** The main editor on screen, for the main menu and Find Action; empty while there is none. */
class ShownEditor {
  /** Puts the editor's own Cut, Copy and Paste into the backend's main menu. */
  var menu by mutableStateOf<((List<MenuEntry>) -> List<MenuEntry>)?>(null)

  /** Runs an action the editor has, e.g. `ExpandAllRegions`; false for any other. */
  var perform: ((actionId: String) -> Boolean)? = null
}

/** A state that each composition sets before anything reads it. */
private class LatestState<T>(policy: SnapshotMutationPolicy<T?> = structuralEqualityPolicy()) {
  private val state = mutableStateOf<T?>(null, policy)

  @Suppress("UNCHECKED_CAST")
  operator fun getValue(owner: Any?, property: KProperty<*>): T = state.value as T

  operator fun setValue(owner: Any?, property: KProperty<*>, value: T) {
    state.value = value
  }
}
