package io.github.safeuq.ideate.client.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SnapshotMutationPolicy
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.referentialEqualityPolicy
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.structuralEqualityPolicy
import androidx.compose.runtime.withFrameMillis
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.platform.WindowInfo
import io.github.safeuq.ideate.client.IdeateBundle
import io.github.safeuq.ideate.client.session.AddedLogpointBox
import io.github.safeuq.ideate.client.session.BreakpointHoverType
import io.github.safeuq.ideate.client.session.ChangeLines
import io.github.safeuq.ideate.client.session.DocumentLines
import io.github.safeuq.ideate.client.session.EditorCaret
import io.github.safeuq.ideate.client.session.EditorFile
import io.github.safeuq.ideate.client.session.ErrorStripeTrack
import io.github.safeuq.ideate.client.session.FoldRegion
import io.github.safeuq.ideate.client.session.GutterFill
import io.github.safeuq.ideate.client.session.GutterIcon
import io.github.safeuq.ideate.client.session.Highlight
import io.github.safeuq.ideate.client.session.IndentGuide
import io.github.safeuq.ideate.client.session.InlineHint
import io.github.safeuq.ideate.client.session.LineAnnotation
import io.github.safeuq.ideate.client.session.LineBreakpoint
import io.github.safeuq.ideate.client.session.Lookup
import io.github.safeuq.ideate.client.session.UnifiedLineNumbers
import io.github.safeuq.ideate.client.session.VisualLines
import io.github.safeuq.ideate.client.ui.component.PopupFrame
import io.github.safeuq.ideate.client.ui.keymap.KeyContext
import kotlin.math.roundToInt
import kotlin.reflect.KProperty
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first

/*
 * The states of EditorView, in groups. Not single variables in the function: the Android compiler
 * (D8) needs a register for each, and with more than 255 it can put two values into one register;
 * Android then refuses the class when a file opens (issue 706).
 */

/**
 * What is drawn on each line or row, as one value for the editor's layout. Without `equals`: two
 * are the same only as objects, as comparing the maps would go through a large file with each
 * letter. A lambda given to a row takes the map it needs, not this.
 */
internal class EditorLineMarks(
  val highlightsByLine: HighlightsByLine,
  val breakpointsByLine: Map<Int, LineBreakpoint>,
  val annotationsByLine: Map<Int, List<LineAnnotation?>>,
  val gutterIconsByLine: Map<Int, List<GutterIcon>>,
  val changeRangesByLine: Map<Int, List<ChangeLines>>,
  val guidesByLine: Map<Int, List<IndentGuide>>,
  val hintsByRow: Map<Int, RowHints>,
  val caretsByRow: Map<Int, List<EditorCaret>>,
  val foldAnchors: Map<Int, FoldRegion>,
  val logpointGaps: Map<Int, Int>,
  val visions: VisionRows,
  val rowGaps: Map<Int, Int>,
  val gutterFills: Map<Int, GutterFill>,
)

/**
 * The popup under the caret's line: the backend's Alt+Enter list, Quick Documentation or Quick
 * Definition.
 */
@Immutable
data class EditorCaretPopup(
  val content: @Composable () -> Unit,
  /** Documentation or source: on a small screen it is right below the caret's line. */
  val isText: Boolean = false,
  /** False: the documentation beside the completion list, which leaves the editor the keys. */
  val isFocused: Boolean = true,
  val onDismiss: () -> Unit = {},
  /** Set for one the user can resize and move. */
  val frame: PopupFrame? = null,
)

/**
 * What the mouse rests on (`HoverPopupContext`): the [problems] there, most severe first, the
 * [word] whose documentation shows below them, and the pointer's place [at].
 */
internal class HoverContext(val problems: List<Highlight>, val word: IntRange?, val at: Offset) {
  private val problemIds = problems.map { it.id }.toSet()

  fun hasSameProblems(other: HoverContext?) = problemIds == other?.problemIds

  /** `compareTo`'s SAME. */
  fun isSame(other: HoverContext?) = hasSameProblems(other) && word == other?.word

  companion object {
    /**
     * What stands for `findElementForQuickDoc`, as the client has no syntax tree: the identifier at
     * [offset], or the single other character; null for white space.
     */
    fun wordAt(text: String, offset: Int): IntRange? {
      val character = text.getOrNull(offset) ?: return null
      if (character.isWhitespace()) return null
      if (!Character.isJavaIdentifierPart(character)) return offset..offset
      var start = offset
      while (start > 0 && Character.isJavaIdentifierPart(text[start - 1])) start--
      var end = offset
      while (end < text.lastIndex && Character.isJavaIdentifierPart(text[end + 1])) end++
      return start..end
    }
  }
}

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

  // What the mouse pointer rests on; shown after TOOLTIP_DELAY_MS.
  var hovered by mutableStateOf<HoverContext?>(null)

  // Where the last pointer event was. When a popup goes, the window reports a move there though the
  // mouse rests: it shows nothing (EditorMouseHoverPopupManager.skipNextMovement).
  private var pointerAt: Offset? = null

  /** An event at [position]; false for a move to where the pointer was already. */
  fun moved(type: PointerEventType, position: Offset): Boolean {
    val isSamePlace = position == pointerAt
    pointerAt = position
    return type != PointerEventType.Move || !isSamePlace
  }

  var hoverShown by mutableStateOf<HoverContext?>(null)
    private set

  // The popup was clicked: it stays when the pointer leaves it (`myKeepPopupOnMouseMove`).
  var keepsHoverPopup by mutableStateOf(false)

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

  /** Closes the popup of problems and documentation; it opens again only after a move. */
  fun closePopup(actions: EditorActions) {
    hovered = null
    hidePopup(actions)
  }

  private fun hidePopup(actions: EditorActions) {
    if (hoverShown?.word != null) actions.hoverDocumentation(null)
    hoverShown = null
    overHoverPopup = false
    keepsHoverPopup = false
  }

  /** The tooltips and popups after their waiting times. */
  @Composable
  fun Effects(
    actions: EditorActions,
    breakpointsByLine: Map<Int, LineBreakpoint>,
    values: QuickValueTips,
  ) {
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
    DisposableEffect(Unit) { onDispose { hidePopup(actions) } }
    // Also what the pointer still waits for (`EditorMouseHoverPopupManager`'s action and modality
    // listeners).
    ClosesForNewWindow { closePopup(actions) }
    // A pause or its end closes it (EditorMouseHoverPopupManager.MyPopupDisableListener).
    LaunchedEffect(values.ask == null) { closePopup(actions) }
    LaunchedEffect(values.answered) { if (values.answered) closePopup(actions) }
    LaunchedEffect(hovered?.problems?.map { it.id }, hovered?.word, overHoverPopup) {
      if (overHoverPopup || keepsHoverPopup) return@LaunchedEffect
      val resting = hovered
      if (resting == null) {
        // Time to move the pointer from the text down into the popup.
        delay(HOVER_HIDE_DELAY_MS)
        hidePopup(actions)
        return@LaunchedEffect
      }
      val shown = hoverShown
      if (resting.isSame(shown)) return@LaunchedEffect
      // Another word of the same problem changes the popup (SIMILAR), anything else closes it.
      val stays = resting.problems.isNotEmpty() && resting.hasSameProblems(shown)
      if (!stays) hidePopup(actions)
      val isPaused = values.ask != null
      delay(TOOLTIP_DELAY_MS)
      snapshotFlow { values.holdsHover }.first { !it }
      // The program paused or ran on meanwhile: only a move opens it again.
      if (isPaused != (values.ask != null)) return@LaunchedEffect
      hoverShown = if (stays) HoverContext(resting.problems, resting.word, shown!!.at) else resting
      if (resting.word != null || shown?.word != null)
        actions.hoverDocumentation(resting.word?.first)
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

  var windowTop: () -> Int = { 0 }

  /** The editor's upper edge in the main window (px), also in a docked popup ([LocalWindowTop]). */
  val topInMainWindow
    get() = windowTop() + editorOrigin.y.roundToInt()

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

  /** Where the last click put the caret; -1 once the caret has left [caretBeforeClick]. */
  var caretClicked = -1
  var caretBeforeClick = -1
  var heightFollowed by mutableIntStateOf(0)

  /**
   * The height in px that the sticky lines have with the view scrolled to the given y
   * (`EditorImpl.getStickyLinesPanelHeight`).
   */
  var stickyHeightAt: (Int) -> Int = { 0 }

  /**
   * The height of the sticky lines once the line at [lineTop] is right under them. They can be more
   * there than now; IntelliJ's `verticalScrollOffset` leaves a line of room for that.
   */
  fun stickyHeightOver(lineTop: Int): Int {
    var height = 0
    while (true) {
      val shown = stickyHeightAt(maxOf(0, lineTop - height))
      if (shown <= height) return height
      height = shown
    }
  }

  /**
   * The popups right below a line that the editor scrolls up for ([LinePlacement]): two while a
   * value's whole text is open over its tree, or the documentation over the completion list.
   */
  val linePopups = mutableStateListOf<LinePopup>()

  /**
   * The soft keyboard is open, or was until a menu or dialog took the window's focus: it comes back
   * with the focus.
   */
  var isKeyboardOpen by mutableStateOf(false)

  /** Where the completion list is, for the documentation beside it. */
  val lookupPlace = LookupPlace()

  /** The completion list's height in px, for the documentation that covers it. */
  var lookupHeight by mutableIntStateOf(0)

  /** A caret popup is open that left the editor the focus: Escape and Back come here. */
  var hasUnfocusedPopup by mutableStateOf(false)
}

/** A popup below the visual [row], which needs the window's height from [top] px on. */
internal data class LinePopup(val row: Int, val top: Int)

/** The editor's focus, and what takes it or waits for it; kept when another file shows. */
internal class EditorFocus(val focusRequester: FocusRequester) {
  /**
   * The user clicked last into text that can be typed in. A diff side takes the focus by itself
   * when the diff opens; the soft keyboard waits for this. A deleted line of a Unified diff takes
   * no typing, so a click there closes the keyboard.
   */
  var textClicked by mutableStateOf(false)
  var focused by mutableStateOf(false)

  // Focus in a child (the logpoint box's field): its keys are not the editor's.
  var focusInChild by mutableStateOf(false)

  // Focus in the find bar, which is beside the editor's node but part of the editor.
  var inFindBar by mutableStateOf(false)

  /**
   * A press on the selection of an editor without the focus: the selection stays grey until it is
   * cleared, and doesn't turn blue for a moment (`shouldKeepSelectionInactiveOnMousePress`).
   */
  var pressedOnInactive by mutableStateOf(false)

  // The logpoint box an arrow key moves the caret into.
  var logpointFocus by mutableStateOf<LogpointArrows.IntoBox?>(null)
  var caretOn by mutableStateOf(true)
  var refocusAfterFind by mutableIntStateOf(0)

  /** A replacement template with an error, e.g. "No group 2": Replace Error's message. */
  var replaceError by mutableStateOf<String?>(null)

  /**
   * `EditorImpl.isInFocus`, for the selection's colour. Read it while drawing. A popup with the
   * focus is a window of its own; the completion list leaves the focus here.
   */
  fun isSelectionActive(window: WindowInfo) =
    window.isWindowFocused && (focused || inFindBar) && !pressedOnInactive

  /** The press is over: a click clears the selection, a menu takes the focus. */
  suspend fun endPressOnInactive(carets: () -> List<EditorCaret>) {
    val end = withFrameMillis { it } + PRESS_ENDS_MILLIS
    while (carets().any { it.hasSelection } && withFrameMillis { it } < end) Unit
    pressedOnInactive = false
  }
}

/**
 * What the pointer handlers and other long-lived lambdas read: the values of the last composition,
 * as `rememberUpdatedState` gives them. Each is a state of its own, so a reader of one doesn't run
 * again when another changes.
 */
internal class EditorLatest {
  // By identity: comparing two contents goes through all highlights.
  var file by LatestState<EditorFile>(referentialEqualityPolicy())

  val errorStripe = ErrorStripeTrack()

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

  var metrics by LatestState<EditorMetrics>()

  /** By identity: they are functions. */
  var actions by LatestState<EditorActions>(referentialEqualityPolicy())
  var readOnly by LatestState<Boolean>()

  /** Where the error stripe starts, in px. */
  var stripeTop by LatestState<Float>()
  var lines by LatestState<DocumentLines>()
  var unifiedLineNumbers by LatestState<UnifiedLineNumbers?>()
  var visual by LatestState<VisualLines>()
  var mapper by LatestState<EditorCoordinateMapper>()
  var rowGaps by LatestState<Map<Int, Int>>()
  var hints by LatestState<Map<Int, RowHints>>()
  var foldAnchors by LatestState<Map<Int, FoldRegion>>()
  var searchHighlights by LatestState<List<Highlight>>()
  var annotationsByLine by LatestState<Map<Int, List<LineAnnotation?>>>()
  var gutterIcons by LatestState<Map<Int, List<GutterIcon>>>()
  var gutterFills by LatestState<Map<Int, GutterFill>>()
  var changeRanges by LatestState<List<ChangeLines>>()

  /** By line; [breakpointList] has all of them. */
  var breakpoints by LatestState<Map<Int, LineBreakpoint>>()
  var breakpointList by LatestState<List<LineBreakpoint>>()

  /** Lines with an inter-line breakpoint above them. */
  var interLineLines by LatestState<Set<Int>>()
  var lookup by LatestState<Lookup?>()

  /** The usages popup's search by typing. */
  val usagesSearch = TreeSpeedSearch()
  var areRowsKnown by LatestState<Boolean>()
  var mouseContext by LatestState<KeyContext>()
  var localClipboard by LatestState<(List<MenuEntry>, Boolean) -> List<MenuEntry>>()
  var perform by LatestState<(String) -> Boolean>()
}

/** The main editor on screen, for the main menu and Find Action; empty while there is none. */
class ShownEditor {
  /**
   * Puts the editor's own rows into the backend's main menu; its Cut, Copy and Paste only with
   * `hadFocus`, when the editor had the focus last.
   */
  var menu by
    mutableStateOf<((entries: List<MenuEntry>, hadFocus: Boolean) -> List<MenuEntry>)?>(null)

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

/** The new caret of a click comes back from the session, within a frame or two. */
private const val PRESS_ENDS_MILLIS = 200L
