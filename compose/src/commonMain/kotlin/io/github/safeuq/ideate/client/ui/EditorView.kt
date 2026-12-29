package io.github.safeuq.ideate.client.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.drag
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.gestures.scrollable
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.DontMemoize
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isCtrlPressed
import androidx.compose.ui.input.key.isMetaPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.key.utf16CodePoint
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.PointerInputChange
import androidx.compose.ui.input.pointer.PointerKeyboardModifiers
import androidx.compose.ui.input.pointer.PointerType
import androidx.compose.ui.input.pointer.areAnyPressed
import androidx.compose.ui.input.pointer.changedToDown
import androidx.compose.ui.input.pointer.isAltPressed
import androidx.compose.ui.input.pointer.isCtrlPressed
import androidx.compose.ui.input.pointer.isMetaPressed
import androidx.compose.ui.input.pointer.isPrimaryPressed
import androidx.compose.ui.input.pointer.isShiftPressed
import androidx.compose.ui.input.pointer.isTertiaryPressed
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.modifier.modifierLocalProvider
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalViewConfiguration
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.platform.ViewConfiguration
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.PopupPositionProvider
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.jetbrains.rd.ide.model.BeHintDisplayFlags
import io.github.safeuq.ideate.client.IdeateBundle
import io.github.safeuq.ideate.client.session.ActionMenus
import io.github.safeuq.ideate.client.session.AddedLogpointBox
import io.github.safeuq.ideate.client.session.BreakpointClick
import io.github.safeuq.ideate.client.session.BreakpointEditorRequest
import io.github.safeuq.ideate.client.session.BreakpointHoverType
import io.github.safeuq.ideate.client.session.BreakpointSettings
import io.github.safeuq.ideate.client.session.BreakpointSpot
import io.github.safeuq.ideate.client.session.Breakpoints
import io.github.safeuq.ideate.client.session.CaretActions
import io.github.safeuq.ideate.client.session.CaretPlace
import io.github.safeuq.ideate.client.session.ChangeLines
import io.github.safeuq.ideate.client.session.ChangeMarkers
import io.github.safeuq.ideate.client.session.CodeVisionLayout
import io.github.safeuq.ideate.client.session.DocumentLines
import io.github.safeuq.ideate.client.session.EditorCaret
import io.github.safeuq.ideate.client.session.EditorFile
import io.github.safeuq.ideate.client.session.EditorFont
import io.github.safeuq.ideate.client.session.EditorKey
import io.github.safeuq.ideate.client.session.EditorKind
import io.github.safeuq.ideate.client.session.EditorScheme
import io.github.safeuq.ideate.client.session.EditorShown
import io.github.safeuq.ideate.client.session.EditorSwitch
import io.github.safeuq.ideate.client.session.ErrorStripe
import io.github.safeuq.ideate.client.session.ExecutionPoint
import io.github.safeuq.ideate.client.session.ExpressionField
import io.github.safeuq.ideate.client.session.FoldRegion
import io.github.safeuq.ideate.client.session.Folding
import io.github.safeuq.ideate.client.session.FontShape
import io.github.safeuq.ideate.client.session.GutterArea
import io.github.safeuq.ideate.client.session.GutterFill
import io.github.safeuq.ideate.client.session.GutterIcon
import io.github.safeuq.ideate.client.session.GutterIcons
import io.github.safeuq.ideate.client.session.Highlight
import io.github.safeuq.ideate.client.session.HoverFix
import io.github.safeuq.ideate.client.session.IndentGuide
import io.github.safeuq.ideate.client.session.InlineHint
import io.github.safeuq.ideate.client.session.InlineValue
import io.github.safeuq.ideate.client.session.InputOrder
import io.github.safeuq.ideate.client.session.InterLineShift
import io.github.safeuq.ideate.client.session.Ligatures
import io.github.safeuq.ideate.client.session.LineAnnotation
import io.github.safeuq.ideate.client.session.LineBreakpoint
import io.github.safeuq.ideate.client.session.LineBreakpointTypes
import io.github.safeuq.ideate.client.session.LineColumns
import io.github.safeuq.ideate.client.session.LineNumeration
import io.github.safeuq.ideate.client.session.LinePlace
import io.github.safeuq.ideate.client.session.Lookup
import io.github.safeuq.ideate.client.session.LookupKey
import io.github.safeuq.ideate.client.session.MainMenuClientItems
import io.github.safeuq.ideate.client.session.MarkKind
import io.github.safeuq.ideate.client.session.ParameterInfoState
import io.github.safeuq.ideate.client.session.ProblemsView
import io.github.safeuq.ideate.client.session.SoftWraps
import io.github.safeuq.ideate.client.session.TextAnnotations
import io.github.safeuq.ideate.client.session.TextDrop
import io.github.safeuq.ideate.client.session.TextDropBetween
import io.github.safeuq.ideate.client.session.TextEffect
import io.github.safeuq.ideate.client.session.TextPlace
import io.github.safeuq.ideate.client.session.UnifiedLineNumbers
import io.github.safeuq.ideate.client.session.UsagesPopup
import io.github.safeuq.ideate.client.session.VisualLines
import io.github.safeuq.ideate.client.session.WATCH_ICON
import io.github.safeuq.ideate.client.session.Whitespaces
import io.github.safeuq.ideate.client.session.at
import io.github.safeuq.ideate.client.session.blockSelection
import io.github.safeuq.ideate.client.session.copiedRanges
import io.github.safeuq.ideate.client.session.copiedText
import io.github.safeuq.ideate.client.session.movedPlace
import io.github.safeuq.ideate.client.session.ofKind
import io.github.safeuq.ideate.client.session.placeOf
import io.github.safeuq.ideate.client.session.touching
import io.github.safeuq.ideate.client.session.with
import io.github.safeuq.ideate.client.session.wordAt
import io.github.safeuq.ideate.client.ui.component.AppPopup
import io.github.safeuq.ideate.client.ui.component.COPY_ACTIONS
import io.github.safeuq.ideate.client.ui.component.CUT_ACTIONS
import io.github.safeuq.ideate.client.ui.component.LinePlacement
import io.github.safeuq.ideate.client.ui.component.LocalDock
import io.github.safeuq.ideate.client.ui.component.LocalWindowTop
import io.github.safeuq.ideate.client.ui.component.ModifierLocalWithKeys
import io.github.safeuq.ideate.client.ui.component.PASTE_ACTIONS
import io.github.safeuq.ideate.client.ui.component.PopupFrame
import io.github.safeuq.ideate.client.ui.component.PopupPlacement
import io.github.safeuq.ideate.client.ui.component.dockedFrame
import io.github.safeuq.ideate.client.ui.component.htmlText
import io.github.safeuq.ideate.client.ui.component.isDockingWindow
import io.github.safeuq.ideate.client.ui.component.isPlainPress
import io.github.safeuq.ideate.client.ui.component.keep
import io.github.safeuq.ideate.client.ui.component.ownsClipboard
import io.github.safeuq.ideate.client.ui.component.softKeyboardHeight
import io.github.safeuq.ideate.client.ui.component.tooltipBox
import io.github.safeuq.ideate.client.ui.dialog.DialogAction
import io.github.safeuq.ideate.client.ui.dialog.MessageDialog
import io.github.safeuq.ideate.client.ui.dialog.MessageKind
import io.github.safeuq.ideate.client.ui.keymap.KeyContext
import io.github.safeuq.ideate.client.ui.keymap.KeyStrokeText
import io.github.safeuq.ideate.client.ui.keymap.KeymapDispatcher
import io.github.safeuq.ideate.client.ui.keymap.KeymapShortcuts
import io.github.safeuq.ideate.client.ui.keymap.MouseStroke
import io.github.safeuq.ideate.client.ui.terminal.MODIFIER_KEYS
import io.github.safeuq.ideate.client.ui.theme.Islands
import io.github.safeuq.ideate.client.ui.theme.LafManager
import io.github.safeuq.ideate.client.ui.theme.LocalClientFonts
import io.github.safeuq.ideate.client.ui.theme.caretBlinking
import io.github.safeuq.ideate.client.ui.theme.changeEditorFontSize
import io.github.safeuq.ideate.client.ui.theme.consoleFont
import io.github.safeuq.ideate.client.ui.theme.editorFont
import io.github.safeuq.ideate.client.ui.theme.editorShown
import io.github.safeuq.ideate.client.ui.theme.label
import io.github.safeuq.ideate.client.ui.theme.ligatureFeatures
import io.github.safeuq.ideate.client.ui.theme.ligatures
import io.github.safeuq.ideate.client.ui.theme.lineNumberFontSizeDelta
import io.github.safeuq.ideate.client.ui.theme.resetEditorFontSize
import io.github.safeuq.ideate.client.ui.theme.uiFontSize
import io.github.safeuq.ideate.client.ui.theme.uiWrappedText
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.roundToInt
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

/**
 * `EditorSettingsExternalizable.tooltipsDelay`: how long the pointer rests before a problem's text
 * shows.
 */
internal const val TOOLTIP_DELAY_MS = 500L

/** Editor geometry in px, following IntelliJ's `EditorView` and `EditorGutterLayout` (New UI). */
internal class EditorMetrics(
  val lineHeight: Float,
  val baseline: Float,
  val caretTop: Float,
  val caretHeight: Float,
  val charWidth: Float,
  val gutterWidth: Float,
  val lineNumbersRight: Float,
  /** A Unified diff's second number column (the right file's), its right edge; else null. */
  val additionalLineNumbersRight: Float?,
  val iconAreaLeft: Float,
  /** The icons area's width in dp ([GutterIcons.iconsAreaWidth]). */
  val iconsAreaWidth: Int = 17,
  /** Breakpoints are drawn and clicked on the line numbers; else in the icons area. */
  val breakpointsOverNumbers: Boolean = true,
  /** The text annotation columns (Git blame), left of the line numbers. */
  val annotationColumns: TextAnnotations.Columns =
    TextAnnotations.Columns(emptyList(), emptyList(), 0f),
  val gutterScale: GutterScale,
) {
  /** The left edge in px of each of a line's [icons] ([GutterIcons.iconLefts]). */
  fun iconLefts(icons: List<GutterIcon>, density: Float): List<Float> =
    // Never null (no line numbers): every editor that draws gutter icons (showGutter) shows line
    // numbers. An editor that hides line numbers must pass null here.
    GutterIcons.iconLefts(
        icons.map { it.alignment },
        gutterScale.iconWidth,
        GUTTER_ICON_GAP,
        iconsAreaWidth,
        ((lineNumbersRight - iconAreaLeft) / density).roundToInt(),
      )
      .map { iconAreaLeft + it * density }
}

/** IntelliJ's GAP_BETWEEN_ICONS. */
internal const val GUTTER_ICON_GAP = 3

/** The keys the completion popup takes while it's shown. */
private val LOOKUP_KEYS = setOf(Key.Escape, Key.DirectionUp, Key.DirectionDown, Key.Enter, Key.Tab)

/** `getWhitespaceSeparatorOffset`: the gutter's border line, 3 dp before its right edge. */
internal const val GUTTER_BORDER_FROM_RIGHT = 3

/**
 * Whether the fold icons of expanded regions are visible: with the pointer over the gutter, or
 * always when "Show folding outline only on hover" is off
 * (`EditorGutterComponentImpl.updateFoldingOutlineVisibility`,
 * EditorGutterComponentImpl.java:488-497).
 */
internal fun foldIconsShown(overGutter: Boolean, onlyOnHover: Boolean): Boolean =
  overGutter || !onlyOnHover

/**
 * The editor's mouse pointer, as IntelliJ: a hand over a link, a gutter icon or a change marker
 * ([hand]), the arrow over the rest of the gutter, the I-beam over the text.
 */
internal fun editorPointerIcon(hand: Boolean, overGutter: Boolean): PointerIcon =
  when {
    hand -> PointerIcon.Hand
    overGutter -> PointerIcon.Default
    else -> PointerIcon.Text
  }

/** The gutter's icon and total width: the icons column's width in dp and the gutter's own. */
/** An embedded editor's gutter (EditorTextField's editor): no columns, a 4 dp inset. */
internal const val EMBEDDED_EDITOR_INSET = 4

internal data class GutterRight(val iconsAreaWidthDp: Int, val gutterWidth: Float)

/**
 * The gutter's right part's width: the icons column, then the columns after it. `x.dp.toPx()` is
 * `x * pixelsPerDp` throughout, `pixelsPerDp` the [Density]'s density.
 */
internal fun gutterRight(
  iconAreaLeft: Float,
  maxGutterIcons: Int,
  gutterIcons: Boolean,
  foldingOutline: Boolean,
  isConsole: Boolean,
  isEmbedded: Boolean,
  gutterGapPx: Float,
  pixelsPerDp: Float,
  scale: GutterScale,
): GutterRight {
  // EditorGutterComponentImpl: 17 (START_ICON_AREA_WIDTH), wider when a line has more icons;
  // 0 when "Show gutter icons" is off, which hides every icon (:1262, :1288).
  val iconsAreaWidthDp =
    if (gutterIcons)
      GutterIcons.iconsAreaWidth(
        maxGutterIcons,
        scale.iconWidth,
        GUTTER_ICON_GAP,
        startWidth = scale.width(17),
      )
    else 0
  val iconsAreaWidth = iconsAreaWidthDp * pixelsPerDp
  // A console (ConsoleViewUtil.setupConsoleEditor: no line numbers, no line markers,
  // folding outline on) keeps only the folding column, empty: the fold icon's 9 + 2 = 11
  // (EditorGutterLayout, getFoldingAreaWidth), text right after it.
  // EditorTextField's editor (the commit message box): no gutter, a small inset.
  val gutterWidth =
    if (isConsole) scale.foldingAreaWidth(true) * pixelsPerDp
    else if (isEmbedded) EMBEDDED_EDITOR_INSET * pixelsPerDp
    else
      iconAreaLeft +
        iconsAreaWidth +
        // The gap after the icons column is 0 with no icons shown (:2180-2186,
        // getGapAfterIconsArea); the gap before them, inside iconAreaLeft, stays.
        (if (gutterIcons) gutterGapPx else 0f) +
        (scale.foldingAreaWidth(foldingOutline) + scale.changesAreaFromRight) * pixelsPerDp
  return GutterRight(iconsAreaWidthDp, gutterWidth)
}

/**
 * The number the gutter shows for a visual row (`EditorSettings.lineNumeration`, LINE_NUMERATION,
 * `EditorSettingsExternalizable.java`:53, 86, 362): the line's own 1-based number (ABSOLUTE), the
 * row's distance to the caret's row with the caret's row at 0 (RELATIVE, IntelliJ
 * RelativeLineHelper.getRelativeLine, RelativeLineHelper.kt:25-55 — visible rows stand in for the
 * fold arithmetic since a collapsed region is one visual row), or the caret's row showing its first
 * line's number and the others their distance (HYBRID, getHybridLine, :25-34).
 */
internal fun displayedLineNumber(
  numeration: LineNumeration,
  row: Int,
  caretRow: Int,
  firstLine: Int,
): Int =
  when (numeration) {
    LineNumeration.ABSOLUTE -> firstLine + 1
    LineNumeration.RELATIVE -> abs(row - caretRow)
    LineNumeration.HYBRID -> if (row == caretRow) firstLine + 1 else abs(row - caretRow)
  }

/**
 * What the editor asks the session to do; the session applies it locally first and syncs it with
 * the backend.
 */
class EditorActions(
  val type: (Char) -> Unit,
  val key: (EditorKey) -> Unit,
  /**
   * New caret offset and selection anchor (equal to the offset when nothing is selected), and the
   * file they are places of: what the view draws is a moment behind what was typed. Null: places in
   * the text after the actions before. The file goes with every action that has places.
   */
  val moveCaret: (Int, Int, EditorFile?) -> Unit,
  val undo: () -> Unit,
  val redo: () -> Unit,
  /** Ctrl+Space. */
  val complete: () -> Unit = {},
  /** Keys for the completion popup while it is open. */
  val lookupKey: (LookupKey) -> Unit = {},
  /** A click or tap on a completion popup row, by item id. */
  val chooseLookupItem: (String) -> Unit = {},
  /** Paste this text (the system clipboard's) through the backend's paste. */
  val paste: (String) -> Unit = {},
  /** The same through the backend's Paste as Plain Text (`EditorPasteSimple`). */
  val pasteSimple: (String) -> Unit = {},
  /** Put this text of one line at the carets as it is; the backend's clipboard stays. */
  val insert: (String) -> Unit = {},
  /** The soft keyboard corrects a word it typed ([EditSession.correct]). */
  val correct: (typed: String, deleted: Int, text: String) -> Unit = { _, _, _ -> },
  /** A suggestion picked on the soft keyboard ([EditSession.replaceWord]). */
  val replaceWord: (shown: String, start: Int, end: Int, replacement: String) -> Unit =
    { _, _, _, _ ->
    },
  /** Text Ideate just copied, for the backend's clipboard. */
  val copied: (String) -> Unit = {},
  /** Ask the backend for the editor's context menu (the caret is already at the click). */
  val openMenu: () -> Unit = {},
  /**
   * Run the first enabled one of these backend actions at the caret, as a shortcut does, e.g.
   * `GotoDeclaration`; the second argument gets whether the backend says one is enabled there, and
   * gives whether to run it still.
   */
  val runAction: (List<String>, (enabled: Boolean) -> Boolean) -> Unit = { _, answered ->
    answered(false)
  },
  /**
   * The range a ⌘-click (Ctrl-click) at this offset would go to, for the underline; null for none.
   */
  val linkAt: (Int, (IntRange?) -> Unit) -> Unit = { _, found -> found(null) },
  /** Keys for the usages popup while it is open. */
  val usagesKey: (LookupKey) -> Unit = {},
  /** A click on a usages popup row, by usage index. */
  val chooseUsage: (Int) -> Unit = {},
  /** A click outside the usages popup. */
  val closeUsages: () -> Unit = {},
  /** Typing found this row of the usages popup. */
  val selectUsage: (Int) -> Unit = {},
  /**
   * Where the caret line's top is: this file's path and dp below the view's top; and the offset in
   * the text of the first row on the screen.
   */
  val caretFromTop: (String, Int, Int) -> Unit = { _, _, _ -> },
  /** Escape, or the caret left the call: close the Parameter Info popup. */
  val closeParameterInfo: () -> Unit = {},
  /** The fix the hover popup offers for the problem at this offset; null for none. */
  val hoverFix: (Int, (HoverFix?) -> Unit) -> Unit = { _, found -> found(null) },
  /** The light bulb's icon for the caret at this offset; null for none. */
  val bulbAt: (Int, (String?) -> Unit) -> Unit = { _, found -> found(null) },
  /**
   * A click on a gutter icon: its backend action ([GutterIcons.gutterActionId]) and the click's
   * point in window dp, sent as the action's mouse event (a navigation icon's list of targets needs
   * it: `NavigateAction` hands `e.getInputEvent()` to the navigation handler).
   */
  val gutterAction: (String, IntOffset) -> Unit = { _, _ -> },
  /** A right click on a gutter icon with a popup group: that group as the context menu. */
  val gutterMenu: (String) -> Unit = {},
  /** The pointer entered (true) or left (false) this gutter icon. */
  val gutterHover: (GutterIcon, Boolean) -> Unit = { _, _ -> },
  /** The tooltip text (HTML) of this gutter icon; null for none. */
  val gutterTooltip: (GutterIcon, (String?) -> Unit) -> Unit = { _, found -> found(null) },
  /** A click or tap on a line marker, e.g. a line's coverage. */
  val gutterFill: (GutterFill) -> Unit = {},
  /**
   * A right click on the gutter off any icon, at [area] on 0-based [line]: IntelliJ's gutter menu.
   */
  val gutterAreaMenu: (area: GutterArea, line: Int) -> Unit = { _, _ -> },
  /** The old text of the change marker of this highlighter id; null when it failed. */
  val changeMarkerOldContent: (Long, (String?) -> Unit) -> Unit = { _, found -> found(null) },
  /** Which of these change popup actions the backend has enabled at the caret. */
  val changeMarkerActionsEnabled: (List<String>, (Set<String>) -> Unit) -> Unit = { _, found ->
    found(emptySet())
  },
  /** Runs a change popup action (Rollback, Show Diff) on the backend at the caret. */
  val changeMarkerAction: (String) -> Unit = {},
  /** The user folded or unfolded regions: highlighter id to expanded. */
  val setFoldsExpanded: (Map<Long, Boolean>) -> Unit = {},
  /** A click on a line's text annotation (Git blame): provider id and line. */
  val annotationAction: (Int, Int) -> Unit = { _, _ -> },
  /** A right click on the annotation column, at this point in window dp. */
  val annotationMenu: (IntOffset) -> Unit = {},
  /** A gutter click that adds or removes a line breakpoint ([Breakpoints.click]). */
  val breakpointClick: (BreakpointClick, EditorFile) -> Unit = { _, _ -> },
  /** Delete to Word Start / End: the action id, the direction, and the camel-words flag. */
  val deleteToWord: (String, Boolean, Boolean) -> Unit = { _, _, _ -> },
  /** Duplicate Line: copies the caret's line, as the session's [EditSession.duplicateLine] does. */
  val duplicateLine: () -> Unit = {},
  /** Delete Line: deletes the caret's line, as the session's [EditSession.deleteLine] does. */
  val deleteLine: () -> Unit = {},
  /**
   * Start New Line: inserts a new line after the caret's line, as the session's
   * [EditSession.startNewLine] does.
   */
  val startNewLine: () -> Unit = {},
  /** Split Line: splits the caret's line, as the session's [EditSession.splitLine] does. */
  val splitLine: () -> Unit = {},
  /** This line's breakpoint types (the backend's `getBreakpointsInfo`), for the hover ghost. */
  val lineTakesBreakpoint: (line: Int, answer: (LineBreakpointTypes) -> Unit) -> Unit =
    { _, answer ->
      answer(LineBreakpointTypes(false, false))
    },
  /**
   * Opens the breakpoint editor balloon on this breakpoint (its key, `XBreakpointId` JSON text).
   */
  val editBreakpoint: (key: String) -> Unit = {},
  /** The balloon's Enabled checkbox on this breakpoint. */
  val breakpointEnabled: (key: String, enabled: Boolean) -> Unit = { _, _ -> },
  /** Closes the balloon, saving these fields (null: nothing to save). */
  val closeBreakpointEditor: (BreakpointSettings?) -> Unit = {},
  /** The logpoint box's typed text for a breakpoint (its key), saved every 500 ms. */
  val saveLogpointExpression: (key: String, text: String, editorKey: String?) -> Unit = { _, _, _ ->
  },
  /**
   * Opens the document of breakpoint [key]'s [field] (ClientSession.openExpressionEditor); onShown
   * gets its embedded editor key, e.g. `kernel:12`.
   */
  val openExpressionEditor:
    (key: String, field: ExpressionField, onShown: (String) -> Unit) -> Unit =
    { _, _, _ ->
    },
  /** Opens the Breakpoints dialog on this breakpoint (its key). */
  val viewBreakpoints: (key: String) -> Unit = {},
  /** Closes a document [openExpressionEditor] showed, by its embedded editor key. */
  val closeExpressionEditor: (editorKey: String) -> Unit = {},
  /** A breakpoint field's recent expressions, newest first (ClientSession.recentExpressions). */
  val recentExpressions: (ExpressionField) -> List<String> = { emptyList() },
  /** Puts this text into an expression document (ClientSession.replaceExpression). */
  val replaceExpression: (editorKey: String, text: String) -> Unit = { _, _ -> },
  /** An embedded editor took (its key) or lost (null) the focus (ClientSession.focusEmbedded). */
  val focusEmbedded: (editorKey: String?) -> Unit = {},
  /** A click on a link of the text ([Highlight.link]), by id; null: such links do nothing. */
  val followLink: ((Long) -> Unit)? = null,
  /** The find bar's Replace: the change and the caret after it. */
  val replaceText: (TextChange, caretAfter: Int, EditorFile) -> Unit = { _, _, _ -> },
  /** The find bar's Replace All. */
  val replaceAll: (ReplaceAll) -> Unit = {},
  /** Keeps Scroll to Results During Typing for the next start. */
  val saveScrollToResults: (Boolean) -> Unit = {},
  /** Shows the file's matches in the Find window (ClientSession.openInFindWindow), else null. */
  val openInFindWindow: ((FindOptions) -> Unit)? = null,
  /** A click is about to move the caret to this offset (ClientSession.leavesFor). */
  val leavesFor: (Int) -> Unit = {},
  /** Every caret's new place, for an editor that can have several; null for one with one caret. */
  val moveCarets: ((List<EditorCaret>, EditorFile) -> Unit)? = null,
  /** Adds or removes carets (ClientSession.caretAction), null as for [moveCarets]. */
  val caretAction: ((actionId: String, offset: Int?, repeated: Boolean, EditorFile) -> Unit)? =
    null,
  /** Deletes what a Cut at several carets just copied (ClientSession.cut). */
  val cutAtCarets: () -> Unit = {},
  /** Selected text dragged to another place (ClientSession.dropText); null: only to the watches. */
  val dropText: ((TextDrop) -> Unit)? = null,
  /** Text dragged here from another file's editor; null where it can't be dropped. */
  val dropFrom: ((TextDropBetween) -> Unit)? = null,
  /**
   * A caret for each range, with it selected (ClientSession.selectRanges); null as [moveCarets].
   */
  val selectRanges: ((List<IntRange>, EditorFile) -> Unit)? = null,
  /** The carets of a rectangle (ClientSession.placeCarets); null as [moveCarets]. */
  val placeCarets: ((List<CaretPlace>, EditorFile) -> Unit)? = null,
  /** Column selection mode on or off (ClientSession.toggleColumnMode); null as [moveCarets]. */
  val toggleColumnMode: ((LineColumns) -> Unit)? = null,
  /** Insert or overwrite (ClientSession.toggleInsertMode); null where nothing is typed. */
  val toggleInsertMode: (() -> Unit)? = null,
  /** More carets above or below in that mode, or fewer (ClientSession.cloneCarets). */
  val cloneCarets: (above: Boolean, times: Int, repeated: Boolean) -> Unit = { _, _, _ -> },
  /**
   * A click on a hint ([InlineHint]) of this highlighter id at this point in window dp: the action
   * of a node of its tree.
   */
  val hintClicked: (InlineHint, Long, action: Int, IntOffset) -> Unit = { _, _, _, _ -> },
  /**
   * The hint's own menu, there too. With an action, that of the part under the finger, the menu
   * starts with an entry for it.
   */
  val hintMenu: (InlineHint, Long, action: Int?, IntOffset) -> Unit = { _, _, _, _ -> },
  /**
   * A click on this Code Vision entry at this point of the editor's content in dp, or with an
   * action on that row of its menu.
   */
  val codeVisionClicked: (Highlight, IntOffset, actionId: String?) -> Unit = { _, _, _ -> },
  /** The tooltip text of a hint that came without one; null for none. */
  val hintTooltip: (InlineHint, Long, (String?) -> Unit) -> Unit = { _, _, found -> found(null) },
  /** To the next (true) or previous change of a diff; false when there is none. */
  val nextDifference: (forward: Boolean) -> Boolean = { false },
  /**
   * The mouse rests on the symbol at this offset: its page comes as the editor's
   * `hoverDocumentation`. Null: the popup closed.
   */
  val hoverDocumentation: (Int?) -> Unit = {},
  /** Makes a key wait for the letters typed before it; null: the text here is drawn at once. */
  val inputOrder: InputOrder? = null,
  /** Gives this editor a font size of its own; null: that of all editors again. */
  val setFontSize: (Float?) -> Unit = {},
)

/** The primary caret's selection, or its place, in this file's own text. */
private val EditorFile.selection
  get() =
    if (selectionStart == selectionEnd) TextRange(caret)
    else TextRange(selectionStart, selectionEnd)

/** The change popup that shows: its range, its top in the view (px), what the backend answered. */
internal data class ChangePopupState(
  val range: ChangeLines,
  val top: Float,
  val oldText: String? = null,
  val enabled: Set<String> = emptySet(),
)

@Composable
fun EditorView(
  file: EditorFile,
  scheme: EditorScheme,
  actions: EditorActions,
  modifier: Modifier = Modifier,
  lookup: Lookup? = null,
  usages: UsagesPopup? = null,
  scroll: SidewaysScroll = remember { SidewaysScroll() },
  /** The Parameter Info popup of this file (Cmd+P), if one is open. */
  parameterInfo: ParameterInfoState? = null,
  /**
   * The backend's context menu (`EditorPopupMenu`), read while the menu shows; null entries show
   * "Loading…". Without it the editor shows its own list.
   */
  backendMenu: (() -> List<MenuEntry>?)? = null,
  /** Gives the text the focus; asked of [modifier], an open find bar's field would take it. */
  textFocus: FocusRequester = remember { FocusRequester() },
  /** Told whether sticky lines show at the top of the view, not under an open find bar. */
  onStickyShown: (Boolean) -> Unit = {},
  /**
   * `CONSOLE` is IntelliJ's console editor (`ConsoleViewUtil.setupConsoleEditor`): no gutter, no
   * caret, no caret row, no typing. Text can still be selected and copied.
   */
  kind: EditorKind = EditorKind.MAIN_EDITOR,
  /**
   * Set to [withLocalClipboard] while this editor shows, so the main menu's Cut, Copy and Paste are
   * Ideate's own too; back to null when it goes.
   */
  shownEditor: ShownEditor? = null,
  /** Grey text shown while the document is empty, e.g. "Commit Message" in the Commit window. */
  hint: String? = null,
  /** The scroll state, when the caller owns it (a diff side, scrolled with the other side). */
  sharedListState: LazyListState? = null,
  /** The files' scroll places, when they outlive this view (the editor tabs). */
  places: EditorPlaces? = null,
  /** A popup that goes under the caret line, e.g. the backend's Alt+Enter list. */
  caretPopup: EditorCaretPopup? = null,
  /** The page of the symbol under the mouse, for the hover popup; `isJoint`: below problems. */
  hoverDocumentation: (@Composable (isJoint: Boolean) -> Unit)? = null,
  /**
   * A Unified diff pane's numbers: the left file's in the primary column and the right file's in a
   * second one, as IntelliJ's `UnifiedDiffViewer` gutter.
   */
  unifiedLineNumbers: UnifiedLineNumbers? = null,
  /** A diff side: its collapsed folds are separators, not placeholders. */
  foldSeparators: FoldSeparators? = null,
  /**
   * A diff's left side (`EditorEx.VERTICAL_SCROLLBAR_LEFT`): its marks are at the left edge and its
   * gutter, [DiffGutter], is not in here but right of it.
   */
  isMirrored: Boolean = false,
  /**
   * Drawn over the text's top right corner (the left one of a mirrored editor), under the find bar
   * (the inspections widget): in IntelliJ it is inside the editor's scroll pane, which starts below
   * `SearchReplaceComponent`.
   */
  topEndOverlay: (@Composable () -> Unit)? = null,
  /** Where the scrollbar's marks begin: under the inspections widget or the status icon. */
  errorStripeTop: Dp = 0.dp,
  /** This file's line breakpoints. */
  breakpoints: List<LineBreakpoint> = emptyList(),
  /** The debugger's current line, when it is in this file. */
  executionPoint: ExecutionPoint? = null,
  /** The variables' values behind this file's lines while the program is paused, by line. */
  inlineValues: InlineValueLinks = noInlineValues,
  /** The open breakpoint editor balloon; it shows here when its breakpoint is in [breakpoints]. */
  breakpointEditor: BreakpointEditorRequest? = null,
  /** The [breakpoints] (keys) whose logpoint "Log:" box shows ([Breakpoints.logpointBoxes]). */
  logpointBoxes: Set<String> = emptySet(),
  /** The last logpoint box that opened; it takes focus when its breakpoint is here. */
  addedLogpointBox: AddedLogpointBox? = null,
  /** False in an editor window beside the current one: [addedLogpointBox] takes no focus there. */
  isCurrentWindow: Boolean = true,
  /** The untabbed documents' editors by embedded editor key (the Log boxes' documents). */
  embeddedEditors: Map<String, EditorFile> = emptyMap(),
  /** The completion popup of one of [embeddedEditors] (its path is the editor's key). */
  embeddedLookup: Lookup? = null,
  /** The text area's background instead of the scheme's, e.g. a Log box field's. */
  background: Long? = null,
  /** Called when the "File is read-only" hint should go; null while it doesn't show. */
  closeReadOnlyHint: (() -> Unit)? = null,
  /** The same for "Not found" of Add Selection for Next Occurrence. */
  closeNotFoundHint: (() -> Unit)? = null,
  /** The backend's balloon at the caret. */
  caretBalloon: CaretBalloon? = null,
  /** Where the file's Code Vision entries go. */
  codeVision: CodeVisionLayout = CodeVisionLayout(),
  /** Replace in Files' preview: the balloon with what the match would become. */
  previewedReplacement: PreviewedReplacement? = null,
  /** The empty lines below the text. */
  emptyLines: Int = kind.emptyLines,
) {
  val isConsole = kind == EditorKind.CONSOLE
  // Breakpoints only in the main editor and a preview (IntelliJ: not in diff or console editors).
  val breakpointsByLine =
    remember(breakpoints, kind) {
      if (kind != EditorKind.MAIN_EDITOR && kind != EditorKind.PREVIEW) emptyMap()
      else breakpoints.associateBy { it.line }
    }
  val latest = remember { EditorLatest() }
  latest.breakpoints = breakpointsByLine
  latest.breakpointList = breakpoints
  // A console, a preview of a text only, and a diff side of an old revision: no typing; text can be
  // selected and copied.
  val isBesideTabs =
    kind == EditorKind.PREVIEW || kind == EditorKind.DIFF_SIDE || kind == EditorKind.DEFINITION
  val readOnly = isConsole || isBesideTabs && !file.editable
  // IntelliJ's hint grey for an empty EditorTextField (Component.infoForeground), from the theme.
  val hintColor = Islands.textSecondary
  // A console and an embedded editor (the commit message box) have no line numbers or icons.
  val showGutter =
    !isMirrored &&
      (kind == EditorKind.MAIN_EDITOR || kind == EditorKind.DIFF_SIDE || kind == EditorKind.PREVIEW)
  // "Show line numbers" off (EditorSettingsExternalizable.java:84) hides the numbers and narrows
  // the gutter; consoles and embedded editors show none either way.
  val shownHere = EditorSwitch.shown(file.switches)
  val showLineNumbers = showGutter && shownHere.lineNumbers
  val fonts = LocalClientFonts.current
  val density = LocalDensity.current
  val measurer = rememberTextMeasurer(cacheSize = 512)
  val lastLines = remember(file.path) { arrayOfNulls<DocumentLines>(1) }
  val lines =
    remember(file.path, file.text) {
      DocumentLines.of(file.text, lastLines[0], file.change).also { lastLines[0] = it }
    }
  val tabSize = file.tabSize
  // Code folding (row 155 group D): the document's lines as visual rows. The list's items are
  // rows; a collapsed region's lines are one row.
  val folds =
    if (
      kind == EditorKind.MAIN_EDITOR || kind == EditorKind.EMBEDDED || kind == EditorKind.DIFF_SIDE
    )
      file.foldRegions
    else emptyList()
  // The rows without soft wraps; an editor that isn't wrapped has only these.
  val unwrapped =
    remember(lines, folds) { lazy { VisualLines(lines.starts, file.text.length, folds) } }
  // "Show code folding outline" off (EditorSettingsExternalizable.java:88): no anchors, so no
  // fold icons are drawn and clicks on the folding column find nothing (EditorGutterComponentImpl
  // :784-786, :2209). Regions stay folded.
  val foldAnchors =
    remember(lines, folds, editorShown.foldingOutline) {
      foldAnchorsShown(editorShown.foldingOutline, folds, lines::lineOf)
    }
  val useLigatures = usesLigatures(ligatures, isConsole)
  val font = fontFor(isConsole, file.fontSize)
  val textStyle =
    remember(fonts, scheme, useLigatures, font) {
      TextStyle(
        fontFamily = fonts.family(font),
        fontSize = font.size.sp,
        color = Color(scheme.foreground),
        fontFeatureSettings = ligatureFeatures(useLigatures),
      )
    }
  val lineNumberStyle =
    remember(fonts, font, lineNumberFontSizeDelta) {
      TextStyle(fontFamily = fonts.family(font), fontSize = lineNumberFontSize(font).sp)
    }

  // Text annotations (row 155 group E): one column per provider, in provider order; a row shows
  // its first line's annotation, as paintAnnotations (getDisplayedLogicalLine).
  val annotationProviders =
    remember(file.annotations) { file.annotations.map { it.providerId }.distinct().sorted() }
  val annotationsByLine =
    remember(file.annotations, annotationProviders) {
      file.annotations
        .groupBy { it.line }
        .mapValues { (_, list) ->
          annotationProviders.map { id -> list.firstOrNull { it.providerId == id } }
        }
    }
  latest.annotationsByLine = annotationsByLine
  // New UI: JBFont.regular() (getFontForText), not the editor font.
  val annotationStyle =
    remember(fonts, uiFontSize) {
      fonts.label(Color.Unspecified)
    }
  val annotationWidths =
    remember(file.annotations, annotationProviders, annotationStyle, measurer) {
      annotationProviders.map { id ->
        file.annotations
          .filter { it.providerId == id && it.text.isNotEmpty() }
          .maxOfOrNull { measurer.measure(it.text, annotationStyle).size.width.toFloat() } ?: 0f
      }
    }
  val gutterIcons =
    remember(file.gutterIcons, breakpointsByLine, lines, shownHere) {
      withBreakpointIcons(file.gutterIcons, breakpointsByLine.values, lines.starts, shownHere)
    }
  // By the rows without soft wraps: the gutter's width decides where lines are wrapped.
  val maxGutterIcons =
    remember(gutterIcons, unwrapped, shownHere.gutterIcons) {
      // LINE_NUMBERS icons sit in the numbers column (isMergedWithLineNumbers) and take no room.
      gutterIconsShown(shownHere.gutterIcons, gutterIcons) {
          unwrapped.value.visualRowOf(it)
        }
        .values
        .maxOfOrNull { icons -> icons.count { it.alignment != GutterIcons.LINE_NUMBERS } }
        .let { it ?: 0 }
        .let { if (kind == EditorKind.DIFF_SIDE) latest.mostIcons(file.path, it) else it }
    }
  val gutterFills = rememberGutterFills(file.highlights, folds, kind)
  val metrics =
    remember(
      textStyle,
      font,
      gutterFills.isEmpty(),
      lines.count,
      density,
      kind,
      unifiedLineNumbers,
      maxGutterIcons,
      annotationWidths,
      showLineNumbers,
      editorShown.foldingOutline,
      shownHere.gutterIcons,
      shownHere.breakpointsOverLineNumbers,
      editorShown.fullLineHeightCaret,
    ) {
      with(density) {
        // IntelliJ's line metrics in whole units (EditorLineMetrics), not Skia's: at size 12 the
        // line is 21 units with the baseline at 15, as JetBrains Client measured (row 156).
        // A density that is not a whole number (the phone, 2.625) gives whole units, not whole
        // pixels, so each value is rounded to a pixel; not compared with IntelliJ there.
        val sample = measurer.measure("0".repeat(100), textStyle)
        val line = EditorLineMetrics.of(font, editorShown.fullLineHeightCaret)
        fun pixels(units: Int) = (units * density.density).roundToInt().toFloat()
        val gutterScale = GutterScale.of(font)
        fun numberWidth(largest: Int) =
          numberColumnWidth(largest, measurer, lineNumberStyle, gutterScale)
        // The line-number column is 0 wide when "Show line numbers" is off, so the gutter
        // narrows as EditorGutterComponentImpl.calcGutterWidth does.
        val lineNumberWidth =
          lineNumberColumnWidth(
            showLineNumbers,
            numberWidth(unifiedLineNumbers?.maxLeft ?: lines.count),
          )
        // IntelliJ's new UI gutter (EditorGutterLayout.createNewUILayout): the empty annotation
        // area and the gap after the VCS markers, the line numbers right-aligned, a gap, the icons
        // (17), a gap, folding 11, the change markers 8, 1. Normal density, two-digit numbers, size
        // 13: 4 + 4 + 14 + 4 + 17 + 4 + 11 + 8 + 1 = 67, text right after; size 20: 95.
        // With annotations the empty area gives way to a gap, the columns, and a gap.
        val annotationColumns =
          TextAnnotations.columns(
            annotationWidths,
            Islands.gutterEmptyAnnotationArea.toPx(),
            Islands.gutterGap.toPx(),
            TextAnnotations.GAP_BETWEEN_ANNOTATIONS.dp.toPx(),
          )
        val numbersLeft = annotationColumns.numbersLeft
        val lineNumbersRight = numbersLeft + lineNumberWidth
        // EditorGutterComponentImpl.paintLineNumbers: the second column after a gap.
        val additionalLineNumbersRight =
          unifiedLineNumbers
            ?.takeIf { showLineNumbers }
            ?.let {
              lineNumbersRight + Islands.gutterGap.toPx() + numberWidth(it.maxRight)
            }
        val iconAreaLeft =
          (additionalLineNumbersRight ?: lineNumbersRight) +
            Islands.gutterGap.toPx() +
            (if (gutterFills.isEmpty()) 0f else gutterScale.fillArea.dp.toPx())
        // EditorGutterComponentImpl: 17 (START_ICON_AREA_WIDTH), wider when a line has more icons;
        // 0 when "Show gutter icons" is off, which hides every icon (:1262, :1288); and the
        // gutter's total width (gutterRight, same file).
        val gutterRight =
          gutterRight(
            iconAreaLeft,
            maxGutterIcons,
            shownHere.gutterIcons,
            editorShown.foldingOutline,
            isConsole,
            kind == EditorKind.EMBEDDED || kind == EditorKind.DEFINITION,
            // getGapAfterIconsArea: only an editor of a file tab (isRealEditor) has it.
            if (kind == EditorKind.DIFF_SIDE) 0f
            else gutterScale.width(Islands.gutterGap.value.toInt()).dp.toPx(),
            density.density,
            gutterScale,
          )
        EditorMetrics(
          lineHeight = pixels(line.lineHeight),
          baseline = pixels(line.baseline),
          caretTop = pixels(line.caretTop),
          caretHeight = pixels(line.caretHeight),
          charWidth = sample.size.width / 100f,
          gutterWidth =
            if (isMirrored) ErrorStripe.THICKNESS.dp.toPx() else gutterRight.gutterWidth,
          lineNumbersRight = lineNumbersRight,
          additionalLineNumbersRight = additionalLineNumbersRight,
          // Icons area (17 px) after the line numbers and their gap.
          iconAreaLeft = iconAreaLeft,
          iconsAreaWidth = gutterRight.iconsAreaWidthDp,
          breakpointsOverNumbers = shownHere.breakpointsAreOverNumbers,
          annotationColumns = annotationColumns,
          gutterScale = gutterScale,
        )
      }
    }
  // The pointer handlers read these here: starting them anew for each new line or gutter mark lost
  // the click or drag in between.
  latest.metrics = metrics
  latest.actions = actions
  latest.readOnly = readOnly
  val longestLine = remember(lines) { lines.longest(wideColumns = 1f) }
  // Measured texts by hint, kept while the fonts stay: a file has hundreds, and typing sends new
  // lists.
  val hintTexts =
    remember(textStyle, fonts, scheme, measurer) {
      HashMap<Triple<String, Boolean, Long?>, TextLayoutResult>()
    }
  // The lists a click opened or closed, by highlighter: they stay so when the backend sends the
  // hint
  // again (InlayPresentationList.updateStateTree).
  val switchedLists = remember(file.path) { mutableStateMapOf<Long, Set<Int>>() }
  // Compared by content once; [Same] does for the rest. A long file has thousands of them.
  val highlights = remember(file.highlights) { file.highlights }
  val sentHints =
    remember(Same(highlights), switchedLists.toMap()) { hintsIn(highlights, switchedLists) }
  fun placedHint(column: Int, highlight: Highlight, hint: InlineHint): PlacedHint {
    val fontSize = if (hint.small) maxOf(1f, font.size - 1f) else font.size.toFloat()
    val text =
      hintTexts.getOrPut(Triple(hint.text, hint.small, highlight.style.foreground)) {
        measurer.measure(
          hint.text,
          TextStyle(
            fontFamily = fonts.ui,
            fontSize = fontSize.sp,
            color = Color(highlight.style.foreground ?: scheme.foreground),
          ),
          softWrap = false,
          maxLines = 1,
        )
      }
    fun dp(pixels: Float) = (pixels / density.density).roundToInt()
    val size =
      HintSize.of(
        hint,
        textWidth = dp(text.size.width.toFloat()),
        fontSize = fontSize,
        lineHeight = dp(metrics.lineHeight),
        lineBaseline = dp(metrics.baseline),
        spaceWidth = maxOf(1, dp(metrics.charWidth)),
      )
    return PlacedHint(
      column,
      hint,
      size.width * density.density,
      size,
      text,
      highlight.style.background,
      highlight.id,
    )
  }

  // Soft wraps (docs/plans/soft-wraps.md). An editor without them does none of the work below.
  val isWrapped =
    remember(file.path, file.softWrap, editorShown.softWraps, longestLine, kind) {
      editorShown.softWraps.isWrapped(
        file.path.substringAfterLast('/'),
        file.softWrap,
        longestLine,
        kind,
      )
    }
  var viewport by remember { mutableStateOf(IntSize.Zero) }
  // The first frame of a wrapped file has the width of the editor shown here last, else no rows.
  // Only to draw them: what scrolls waits for the real size.
  val wrapViewport = if (viewport != IntSize.Zero) viewport else places?.viewport ?: IntSize.Zero
  // The scroll bar's room is left out, shown or not: a width that depended on what wrapping
  // changes would wrap the text again and again. 0: not wrapped, or not laid out yet.
  val wrapWidth =
    if (!isWrapped) 0f
    else
      maxOf(
        0f,
        wrapViewport.width - metrics.gutterWidth - ErrorStripe.THICKNESS * density.density,
      )
  // SoftWrapModelImpl counts whole px: 7 at size 13, where a character is 7.8 wide.
  val wrapSignWidth =
    remember(textStyle, density) {
      floor(measurer.measure(SIGN_BEFORE_WRAP, textStyle).size.width / density.density) *
        density.density
    }
  val hintWidths =
    if (!isWrapped) emptyMap()
    else
      remember(sentHints, metrics, hintTexts) {
        buildMap {
          for (highlight in sentHints) {
            val hint = highlight.hint
            if (hint == null || hint.atLineEnd) continue
            val width = placedHint(0, highlight, hint).width
            put(highlight.start, (get(highlight.start) ?: 0f) + width)
          }
        }
      }
  val wideWidth =
    remember(textStyle, density) {
      lazy {
        "中あ한".maxOf { measurer.measure(it.toString(), textStyle).size.width }.toFloat()
      }
    }
  val lastWraps = remember(file.path) { arrayOfNulls<SoftWraps>(1) }
  val visual =
    remember(
      unwrapped,
      wrapWidth,
      metrics.charWidth,
      wrapSignWidth,
      editorShown.softWraps.indent,
      hintWidths,
      wideWidth,
      tabSize,
    ) {
      if (wrapWidth == 0f) {
        lastWraps[0] = null
        unwrapped.value
      } else {
        val wraps =
          SoftWraps(
            file.text,
            wrapWidth,
            metrics.charWidth,
            wrapSignWidth,
            editorShown.softWraps.indent,
            hintWidths,
            lastWraps[0],
            wideWidth,
            file.change,
            tabSize,
          )
        lastWraps[0] = wraps
        wraps.rows(lines.starts, folds)
      }
    }
  // Every icon of a visual row, in GutterIcons.ordered's order (ClientSession sorts them); an
  // icon on a line hidden in a fold goes to the fold's row, as IntelliJ's gutter.
  val gutterIconsByLine =
    remember(gutterIcons, lines, visual, shownHere.gutterIcons) {
      gutterIconsShown(shownHere.gutterIcons, gutterIcons) { visual.visualRowOf(it) }
    }
  // Read by the pointer handlers, which restart only on a new file, font, density or tab size.
  latest.gutterIcons = gutterIconsByLine
  // VCS change markers (modified, added, deleted lines), only in a file's own editor.
  val changeRanges =
    remember(file.changeMarkers, lines, visual, kind) {
      if (kind != EditorKind.MAIN_EDITOR) emptyList()
      else
        file.changeMarkers
          .map { visual.rowRange(ChangeMarkers.lines(it, lines::lineOf)) }
          .sortedBy { it.line1 }
    }
  latest.changeRanges = changeRanges
  val changeRangesByLine =
    remember(changeRanges) {
      buildMap<Int, MutableList<ChangeLines>> {
        changeRanges.forEach { range ->
          ChangeMarkers.paintedLines(range).forEach { getOrPut(it) { mutableListOf() }.add(range) }
        }
      }
    }
  val hover = remember(file.path) { EditorHover() }
  val press = remember { EditorPress() }
  press.windowTop = LocalWindowTop.current
  val hintsByRow =
    remember(sentHints, visual, metrics, hintTexts) {
      RowHints.byRow(sentHints, visual, ::placedHint)
    }
  // The symbol under the pointer while ⌘ (Ctrl) is held, drawn as IntelliJ's CTRL_CLICKABLE.
  var link by remember(file.path, file.text) { mutableStateOf<IntRange?>(null) }
  hover.Effects(actions, breakpointsByLine, inlineValues.quick)
  val linkStyle =
    remember(scheme) {
      scheme.style(listOf(listOf("CTRL_CLICKABLE"))).let {
        if (it.effect != null) it
        else
          it.copy(
            effect = TextEffect.LINE_UNDERSCORE,
            effectColor = it.foreground ?: scheme.foreground,
          )
      }
    }
  val ownPlaces = remember { EditorPlaces() }
  val place = (places ?: ownPlaces).of(file.path)
  val find = place.find
  val findMatches =
    if (find.open) (find.result as? FindResult.Matches)?.ranges.orEmpty() else emptyList()
  val selectionLow = minOf(file.selectionStart, file.selectionEnd)
  val selectionHigh = maxOf(file.selectionStart, file.selectionEnd)
  val currentMatch = findMatches.indexOf(find.current)
  val foundMarks =
    remember(findMatches, currentMatch, find.excluded, scheme) {
      findMarks(findMatches, currentMatch, find.excluded, scheme)
    }
  val matchFrame = matchFrameInSelection()
  val foundInSelection =
    remember(findMatches, currentMatch, if (find.open) file.carets else emptyList(), matchFrame) {
      findMarksInSelection(findMatches, currentMatch, file.carets, matchFrame)
    }
  val searchHighlights = remember(foundMarks, foundInSelection) { foundMarks + foundInSelection }
  val executionStyle =
    remember(scheme, executionPoint?.isTopFrame) {
      executionPoint?.let {
        val key = if (it.isTopFrame) "EXECUTIONPOINT_ATTRIBUTES" else "NOT_TOP_FRAME_ATTRIBUTES"
        scheme.style(listOf(listOf(key)))
      }
    }
  // The current line's text colour (white in the light scheme); its band is drawn with the row.
  val executionText =
    executionPoint
      ?.takeIf { executionStyle?.foreground != null && it.line in 0 until lines.count }
      ?.let {
        val style = executionStyle!!.copy(background = null)
        Highlight(-2, lines.starts[it.line], lines.end(it.line), EXECUTION_LINE_LAYER, style)
      }
  // AbstractValueHint.showHint: the expression whose value shows.
  val evaluated = inlineValues.quick.evaluated?.takeIf { it.last < file.text.length }
  val evaluatedKey =
    if (evaluated != null && executionPoint?.line == lines.lineOf(evaluated.first))
      "EVALUATED_EXPRESSION_EXECUTION_LINE_ATTRIBUTES"
    else "EVALUATED_EXPRESSION_ATTRIBUTES"
  val shownHighlights =
    remember(
      Same(highlights),
      link ?: inlineValues.quick.link,
      evaluated,
      evaluatedKey,
      inlineValues.smartStep.step,
      linkStyle,
      searchHighlights,
      executionText,
    ) {
      fun over(range: IntRange?, style: io.github.safeuq.ideate.client.session.TextStyle) =
        listOfNotNull(
          range?.let { Highlight(-1, it.first, it.last + 1, Int.MAX_VALUE, style) },
        )
      highlights.with(
        listOfNotNull(executionText) +
          searchHighlights +
          over(evaluated, scheme.style(listOf(listOf(evaluatedKey)))) +
          inlineValues.smartStep.marks(scheme, file.text.length) +
          over(link ?: inlineValues.quick.link, linkStyle),
      )
    }
  // Keyed on the lists, not the file: a caret move must not rebuild them (every line would redraw).
  // A line keeps its previous list when its highlights didn't change, so only lines whose
  // highlighting changed recompose and measure their text again.
  val previousBuckets = remember(lines) { HashMap<Int, List<Highlight>>() }
  val highlightsByLine =
    remember(Same(shownHighlights), lines, executionPoint?.line) {
      HighlightsByLine(shownHighlights, lines, executionPoint?.line, previousBuckets)
    }
  // The mouse handlers outlive a composition.
  latest.hints = hintsByRow
  latest.visual = visual
  latest.file = file
  /** How far (px) [row] is moved right as the part of a line after a soft wrap. */
  fun wrapIndent(row: Int): Float = latest.visual.rows.getOrNull(row)?.wrap?.indent ?: 0f
  fun columnsOf(row: Int): RowColumns =
    RowColumns.of(
      latest.visual.text(row, latest.file.text),
      latest.metrics.charWidth,
      measurer,
      textStyle,
      latest.file.tabSize,
      density,
      wrapIndent(row),
    )
  /**
   * The x (px, from the text's left edge) of a caret at [column] of [row], [CaretMove.hintsPassed].
   */
  fun caretX(row: Int, column: Int, hintsPassed: Int? = null): Float =
    wrapIndent(row) +
      columnsOf(row).x(column) +
      (latest.hints[row]?.caretShift(column, hintsPassed) ?: 0f)
  /** [CaretMove.hintsPassed] of a caret put at [x] px from the text's left edge. */
  fun hintsPassedAt(row: Int, column: Int, x: Float): Int? =
    latest.hints[row]?.passedAt(column, x - wrapIndent(row), columnsOf(row))
  /** The column of [row] at [x] px from the text's left edge, with its fraction. */
  fun columnAtTextX(row: Int, x: Float): Float =
    (latest.hints[row] ?: RowHints.NONE).columnAt(x - wrapIndent(row), columnsOf(row))
  /** The column of [row] at [x] px in the editor, with its fraction. */
  fun columnAt(row: Int, x: Float): Float =
    columnAtTextX(row, x - latest.metrics.gutterWidth + scroll.x)
  // IndentGuideRenderer: a guide is drawn on the lines after its start line and before its end
  // line.
  val guidesByLine =
    remember(file.indentGuides, lines.count, shownHere.indentGuides) {
      // "Show indent guides" off (EditorSettingsExternalizable.java:116): no guides at all.
      indentGuidesShown(shownHere.indentGuides, HashMap<Int, MutableList<IndentGuide>>()) {
        val result = HashMap<Int, MutableList<IndentGuide>>()
        for (guide in file.indentGuides) {
          for (line in guide.startLine + 1 until minOf(guide.endLine, lines.count)) {
            result.getOrPut(line) { mutableListOf() } += guide
          }
        }
        result
      }
    }

  // Caret and selection belong to the session (they are synced with the backend); only the column
  // to keep when
  // moving up and down, and the drag start, live here.
  val caret = file.caret
  val carets = remember(file) { file.carets }
  val memory = remember(file.path) { EditorCaretMemory(addedLogpointBox) }
  memory.keptColumns.typedAt = file.typedAt
  memory.sentMoves.latest(file.movedCarets(actions), file.text)
  val focus = remember(textFocus) { EditorFocus(textFocus) }
  // IntentionsUIImpl.update: only the editor that has the focus (not a Log box in it) shows one.
  // Each window of the system keeps a Compose focus, so the window in use counts too.
  val ownsFocus = isCurrentWindow && focus.focused && !focus.focusInChild
  val windowInfo = LocalWindowInfo.current
  // Asked while drawing, so a change of the focus only draws again.
  val selectionColor =
    remember(scheme, focus, windowInfo, usages == null) {
      { scheme.selectionBackground(usages == null && focus.isSelectionActive(windowInfo)) }
    }
  LaunchedEffect(caret) { memory.bulb = null }
  LaunchedEffect(caret, file.text, Same(highlights), ownsFocus) {
    if (readOnly || !ownsFocus) return@LaunchedEffect
    delay(BULB_DELAY_MILLIS)
    actions.bulbAt(caret) { memory.bulb = it }
  }
  // The lines with a logpoint box above them, and the box an arrow key moves the caret into.
  val logpointBoxLines =
    remember(breakpointsByLine, logpointBoxes) {
      breakpointsByLine.filterValues { it.id.toString() in logpointBoxes }.keys
    }
  LaunchedEffect(addedLogpointBox) {
    if (addedLogpointBox == memory.shownAdded) return@LaunchedEffect
    memory.shownAdded = addedLogpointBox
    if (!isCurrentWindow) return@LaunchedEffect
    val line = breakpoints.firstOrNull { it.id.toString() == addedLogpointBox?.key }?.line
    if (line != null) focus.logpointFocus = LogpointArrows.IntoBox(line, 0)
  }
  // Each file keeps its own scroll position, as each of IntelliJ's tabs does.
  val listState = sharedListState ?: place.listState
  KeyboardWatch(memory)
  // HintManagerImpl.showInformationHint: it goes with any key (onKey), a change of the text or
  // caret, and scrolling.
  if (closeReadOnlyHint != null) {
    HintCloser(listState, scroll, file.text to caret, closeReadOnlyHint)
    ClosesForNewWindow(closeReadOnlyHint)
  }
  // SelectOccurrencesActionHandler.showHint: HIDE_BY_TEXT_CHANGE and HIDE_BY_SCROLLING only.
  if (closeNotFoundHint != null) HintCloser(listState, scroll, file.text, closeNotFoundHint)
  caretBalloon?.onChange?.let {
    CaretBalloonCloser(caretBalloon, it, listState, scroll, file.text, caret)
  }
  val stickyScroll = rememberCoroutineScope()
  // The pointer handlers below live across recompositions; they must read the current text, not the
  // first one.
  latest.lines = lines
  latest.unifiedLineNumbers = unifiedLineNumbers
  // Every line ↔ y goes through it (IntelliJ's EditorCoordinateMapper, issue 460).
  // Logpoints' block inlays (XLogpointEditor) above their rows; none on a line inside a fold.
  val logpointGaps =
    remember(breakpointsByLine, logpointBoxes, visual, metrics.lineHeight, density.density) {
      breakpointsByLine.values
        .filter { it.id.toString() in logpointBoxes && it.line < lines.starts.size }
        .map { visual.visualRowOf(lines.starts[it.line]) to it.line }
        .filter { (row, line) -> visual.lineOfRow(row) == line }
        .associate { (row, _) ->
          row to LogpointBoxLayout.inlayHeight(metrics.lineHeight.roundToInt(), density.density)
        }
    }
  // Code Vision: the entries above a line's first row, and those behind its last.
  val visions =
    remember(Same(highlights), codeVision, visual) {
      VisionRows(highlights, codeVision, lines, visual)
    }
  val visionBounds = remember { CodeVisionBounds() }
  // What stands above a row, both kinds together.
  val rowGaps =
    remember(logpointGaps, visions.above, metrics.lineHeight) {
      (logpointGaps.keys + visions.above).associateWith { row ->
        val vision = if (row in visions.above) metrics.lineHeight.roundToInt() else 0
        (logpointGaps[row] ?: 0) + vision
      }
    }
  latest.rowGaps = rowGaps
  // The inter-line ghost opens a gap: the number above moves up and the one below down, 300 ms
  // EASE_IN_OUT both ways; another gap starts from 0 (EditorGutterComponentImpl
  // .updateInterLineShiftState → InterLineShiftAnimationImpl.startShift / stopShift).
  val interLineTarget =
    hover.breakpointGhost
      ?.takeIf { it.type == BreakpointHoverType.INTER_LINE_ONLY && it.line < lines.starts.size }
      ?.let { ghost ->
        val rowBelow = visual.visualRowOf(lines.starts[ghost.line])
        val extraSpace = (rowGaps[rowBelow] ?: 0).toFloat()
        InterLineShift(
          rowBelow,
          Breakpoints.interLineShift(metrics.lineHeight, metrics.baseline, extraSpace),
        )
      }
  val interLineShiftPx = remember(file.path) { Animatable(0f) }
  var interLineRowBelow by remember(file.path) { mutableStateOf<Int?>(null) }
  LaunchedEffect(interLineTarget) {
    val spec = tween<Float>(INTER_LINE_SHIFT_MS, easing = CubicBezierEasing(.42f, 0f, .58f, 1f))
    if (interLineTarget == null || interLineTarget.shift == 0f) {
      interLineShiftPx.animateTo(0f, spec)
      interLineRowBelow = null
      return@LaunchedEffect
    }
    if (interLineRowBelow != interLineTarget.rowBelow) interLineShiftPx.snapTo(0f)
    interLineRowBelow = interLineTarget.rowBelow
    interLineShiftPx.animateTo(interLineTarget.shift, spec)
  }
  // Lines with an inter-line breakpoint above them: no inter-line ghost there (the provider's
  // `availableFor`: XBreakpointUIUtil.findBreakpoint(…, INTER_LINE) == null).
  val interLineLines =
    remember(breakpoints) {
      breakpoints.filter { it.placement == "INTER_LINE" }.mapTo(HashSet()) { it.line }
    }
  latest.interLineLines = interLineLines
  val lineHeightPx = metrics.lineHeight.roundToInt()
  val roomBelow =
    roomBelowText(
      emptyLines,
      kind.hasSpaceAtBottom && editorShown.spaceAtBottom,
      lineHeightPx,
      wrapViewport.height,
    )
  val mapper =
    remember(lineHeightPx, visual.rowCount, rowGaps, roomBelow) {
      EditorCoordinateMapper(lineHeightPx, visual.rowCount, rowGaps, roomBelow)
    }
  latest.mapper = mapper
  /**
   * The [entries] above the text of [row], or behind it, [left] px from the text's left edge
   * (`BlockCodeVisionInlayRenderer`, `InlineCodeVisionInlayRenderer`). In a pinned line they are
   * only drawn: `StickyLineComponent` prints the editor's line, a click belongs to the line.
   */
  val visionRow:
    @Composable
    (
      row: Int,
      entries: List<Highlight>,
      left: Float,
      above: Boolean,
      selected: SelectedRow?,
      isPinned: Boolean,
    ) -> Unit =
    { row, entries, left, above, selected, isPinned ->
      val style =
        CodeVisionStyle(
          Color(
            scheme.style(listOf(listOf("INLAY_TEXT_WITHOUT_BACKGROUND"))).foreground
              ?: scheme.foreground,
          ),
          maxOf(1f, font.size - 1f),
          metrics.baseline,
        )
      val height = metrics.lineHeight.roundToInt()
      CodeVisionRow(
        entries,
        style,
        codeVision.names,
        visionBounds,
        if (isPinned) null
        else
          { entry, place, action ->
            val y = latest.mapper.visualLineToY(row) - if (above) height else 0
            val point = Offset(left + place.x, y + place.y) / density.density
            // Up, Down, Enter and Escape for the list a click may open.
            focus.focusRequester.requestFocus()
            actions.codeVisionClicked(
              entry,
              IntOffset(point.x.roundToInt(), point.y.roundToInt()),
              action,
            )
          },
        Modifier.layout { measurable, constraints ->
            val placeable = measurable.measure(Constraints.fixed(constraints.maxWidth, height))
            // Behind the text: over the row just drawn, without a height of its own.
            layout(placeable.width, if (above) height else 0) {
              placeable.place(0, if (above) 0 else -height)
            }
          }
          .padding(start = with(density) { metrics.gutterWidth.toDp() })
          .clipToBounds()
          .drawBehind {
            val color = if (selected == null) null else selectionColor()
            if (selected != null && color != null)
              translate(left = -scroll.x) { drawSelectedRow(selected, color, metrics.lineHeight) }
          }
          .offset { IntOffset((left - scroll.x).roundToInt(), 0) }
          .wrapContentWidth(Alignment.Start, unbounded = true)
          .onSizeChanged {
            (if (above) visionBounds.widthsAbove else visionBounds.widthsBehind)[row] = it.width
          },
      )
    }
  latest.foldAnchors = foldAnchors
  latest.lookup = lookup

  // IntelliJ hides the completion popup when the editor stops showing (LookupImpl's hideNotify).
  // The
  // popup is a window of its own, so on a phone held upright it would float over the tool window
  // page the pager slid to; the editor loses focus then, and with it the popup. Tapping a popup row
  // doesn't take focus, so choosing an item still works. Another window with the focus, such as a
  // popup's, closes it too (AbstractPopup.Canceller, IdePopupManager). Quick Documentation with the
  // focus leaves the list open (LookupPopupContext).
  val takesKeys = focus.focused && windowInfo.isWindowFocused
  val isDocking = isDockingWindow()
  LaunchedEffect(takesKeys) {
    if (takesKeys || lookup == null) return@LaunchedEffect
    // In a turned tablet's new layout the view gets the focus back within a frame.
    withFrameNanos {}
    if (focus.focused && windowInfo.isWindowFocused) return@LaunchedEffect
    if (caretPopup?.isText != true || !isDocking && !caretPopup.isFocused)
      actions.lookupKey(LookupKey.CANCEL)
  }

  // A step over a hint or a wrap moves the caret too, but not its offset.
  LaunchedEffect(carets, memory.keptColumns.sides, focus.focused, caretBlinking) {
    focus.caretOn = true
    // Caret blinking off (IS_CARET_BLINKING): the caret stays on, no loop
    // (EditorSettingsExternalizable.java:80).
    if (!caretBlinking.blinking) return@LaunchedEffect
    while (focus.focused) {
      delay(caretBlinking.periodMillis)
      // Blinking off: the caret stays on (caretOnAfter); on: it toggles.
      focus.caretOn = caretOnAfter(caretBlinking.blinking, focus.caretOn)
    }
  }

  // The view stays where it is when the rows change because of soft wraps (a new width, "Soft-Wrap"
  // switched) or folds (the imports of a file just opened), or when code vision comes or goes above
  // lines, also while the user types, and when the text changes away from the caret (a file changed
  // on disk; EditorImpl.beforeChangedUpdate): the caret's row if it is in the view. Else the top
  // row (EditorScrollingPositionKeeper, which FoldingModelImpl uses too), or the middle one when
  // only code vision changed (CodeVisionVisualVerticalPositionKeeper). A view built anew keeps the
  // top one (a phone turned). Its first layout doesn't know the width yet and has fewer rows, so
  // the list's own place is lost there.
  val placeAtStart =
    remember(listState) {
      arrayOf<Pair<Int, Int>?>(
        listState.firstVisibleItemIndex to listState.firstVisibleItemScrollOffset,
      )
    }
  SideEffect {
    if (isWrapped && (viewport == IntSize.Zero || wrapWidth == 0f)) return@SideEffect
    val rowsBefore = place.rows
    val atStart = placeAtStart[0]
    val rows = ShownRows(file.text, caret, folds, visual, visions, mapper)
    place.rows = rows
    placeAtStart[0] = null
    if (rowsBefore == null) return@SideEffect
    val isTextSame = rowsBefore.text == file.text
    if (rowsBefore.visual === visual && rowsBefore.visions.above == visions.above) return@SideEffect
    if (
      !isTextSame &&
        !rows.hasOtherFoldsOrVisionsThan(rowsBefore) &&
        rowsBefore.isChangedAtCaret(file.text, file.change, caret)
    )
      return@SideEffect
    val before = rowsBefore.visual
    val (top, topOffset) =
      atStart ?: (listState.firstVisibleItemIndex to listState.firstVisibleItemScrollOffset)
    if (top >= before.rowCount) return@SideEffect
    // Typing moves the caret itself: its old place is the one that stays.
    val caretBefore = if (isTextSame) caret else rowsBefore.caret
    val shown = listState.layoutInfo.visibleItemsInfo
    val isCaretShown = atStart == null && shown.any { it.index == before.visualRowOf(caretBefore) }
    val kept =
      when {
        isCaretShown -> caretBefore
        before === visual && shown.isNotEmpty() -> before.row(shown[shown.size / 2].index).start
        else -> before.row(top).start
      }
    val fromTop =
      rowsBefore.mapper.visualLineToY(before.visualRowOf(kept)) -
        rowsBefore.mapper.scrollY(top, topOffset)
    val keptNow = if (isTextSame) kept else rowsBefore.offsetIn(file.text, file.change, kept)
    val (row, offset) =
      mapper.scrollPosition(mapper.visualLineToY(visual.visualRowOf(keptNow)) - fromTop)
    if (row != listState.firstVisibleItemIndex || offset != listState.firstVisibleItemScrollOffset)
      listState.requestScrollToItem(row, offset)
  }

  // The caret was put back (a reopened file) or the backend moved it (navigation, e.g. a symbol
  // chosen in Search Everywhere): centre its line, as IntelliJ's navigation does. The backend sends
  // no scroll message for it. A reopened file with a saved scroll position puts the caret line
  // back that far below the top instead.
  latest.areRowsKnown = !isWrapped || viewport != IntSize.Zero && wrapWidth > 0f
  LaunchedEffect(file.path, file.caretToShow) {
    if (file.caretToShow == 0) return@LaunchedEffect
    // Shown before this view was built, or before another tab was selected.
    if (places != null && place.caretShown == file.caretToShow) return@LaunchedEffect
    // A file opened by the navigation itself has no layout yet.
    val height = snapshotFlow {
      if (latest.areRowsKnown) listState.layoutInfo.viewportSize.height else 0
    }
      .first { it > 0 }
    place.caretShown = file.caretToShow
    place.caretScrolledTo = caret
    val lineHeight = mapper.lineHeight
    val fromTop = file.caretFromTop
    if (file.caretMakeVisible) {
      val row = latest.visual.visualRowOf(caret)
      val layout = listState.layoutInfo
      val shown = layout.visibleItemsInfo.firstOrNull { it.index == row }
      if (
        shown != null &&
          shown.offset >=
            layout.viewportStartOffset +
              memory.stickyHeightAt(
                latest.mapper.scrollY(
                  listState.firstVisibleItemIndex,
                  listState.firstVisibleItemScrollOffset,
                ),
              ) &&
          shown.offset + shown.size <= layout.viewportEndOffset
      )
        return@LaunchedEffect
    }
    // requestScrollToItem: this can run inside a layout (another tab selected), where scrollToItem,
    // which lays out at once, throws.
    if (fromTop == null) {
      listState.requestScrollToItem(
        maxOf(0, latest.visual.visualRowOf(caret) - height / lineHeight / 2),
      )
    } else {
      // Not counted in lines: texts above lines between the caret and the view take room too.
      val caretTop = latest.mapper.visualLineToY(latest.visual.visualRowOf(caret))
      val (row, offset) =
        latest.mapper.scrollPosition(maxOf(0, caretTop - (fromTop * density.density).roundToInt()))
      listState.requestScrollToItem(restoredRow(row, offset, lineHeight), 0)
    }
  }

  // Tell the session where the caret line is, to save it with the tab (IntelliJ's
  // `relative-caret-position`). It can be above or below the view.
  LaunchedEffect(file.path, lines) {
    snapshotFlow {
      if (listState.layoutInfo.visibleItemsInfo.isEmpty()) return@snapshotFlow null
      val caretTop =
        latest.mapper.visualLineToY(latest.visual.visualRowOf(latest.file.caret)) -
          latest.mapper.scrollY(
            listState.firstVisibleItemIndex,
            listState.firstVisibleItemScrollOffset,
          )
      (caretTop / density.density).roundToInt()
    }
      .collect { fromTop ->
        place.caretRow =
          fromTop?.let { it * density.density }?.let { it..(it + latest.mapper.lineHeight) }
        if (fromTop != null && !readOnly) {
          val rows = latest.visual
          val top = rows.row(listState.firstVisibleItemIndex.coerceAtMost(rows.rowCount - 1)).start
          actions.caretFromTop(file.path, fromTop, top)
        }
      }
  }

  // Keep the caret's line on screen: after typing or arrows past an edge, and when the view gets
  // shorter
  // (on Android the soft keyboard takes the lower half of the screen).
  val caretLine = lines.lineOf(caret)
  val isBeforeWrap = memory.keptColumns.isBeforeWrap(file.primaryCaret)
  val caretRow = visual.visualRowOf(caret, isBeforeWrap)
  val caretsByRow =
    remember(carets, visual, memory.keptColumns.sides) {
      carets.groupBy { memory.keptColumns.rowOf(it, visual) }
    }
  // One value for the layout: each value that it captures needs two registers (issue 706).
  val marks =
    remember(
      Same(highlightsByLine),
      Same(breakpointsByLine),
      Same(annotationsByLine),
      Same(gutterIconsByLine),
      Same(changeRangesByLine),
      Same(guidesByLine),
      Same(hintsByRow),
      Same(caretsByRow),
      Same(foldAnchors),
      Same(logpointGaps),
      Same(visions),
      Same(rowGaps),
      Same(gutterFills),
      Same(visual),
    ) {
      EditorLineMarks(
        highlightsByLine,
        breakpointsByLine,
        annotationsByLine,
        gutterIconsByLine,
        changeRangesByLine,
        guidesByLine,
        hintsByRow,
        caretsByRow,
        foldAnchors,
        logpointGaps,
        visions,
        rowGaps,
        gutterFills.associate { visual.visualRowOf(it.start) to it.gutterFill!! },
      )
    }
  latest.gutterFills = marks.gutterFills
  // The caret's column in the drawn row: past a placeholder on a folded row it differs from the
  // offset in the line.
  val caretColumn = visual.columnOf(caretRow, caret)
  val caretHintsPassed = memory.keptColumns.hintsPassed(file.primaryCaret)
  // IntelliJ expands a collapsed region the caret moves into (FoldingModelImpl's caret listener).
  LaunchedEffect(carets, folds) {
    if (!readOnly)
      actions.setFoldsExpanded(
        carets.fold(emptyMap()) { all, each -> all + Folding.toExpandForCaret(folds, each.offset) },
      )
  }
  // By the rows without soft wraps: a caret out of view isn't followed when only the wraps change.
  val followedRow = if (isWrapped) unwrapped.value.visualRowOf(caret) else caretRow
  // What a popup below its line needs of the editor doesn't count as view.
  fun coveredNow() =
    memory.linePopups
      .minOfOrNull { it.top }
      ?.let {
        (press.topInMainWindow + viewport.height - it).coerceIn(0, viewport.height)
      } ?: 0
  val covered = coveredNow()
  // Also room for the last line to go up until the popup below it fits.
  val roomUnderText =
    remember(density, memory, roomBelow) {
      object : PaddingValues by PaddingValues() {
        override fun calculateBottomPadding() =
          with(density) { maxOf(roomBelow, coveredNow()).toDp() }
      }
    }
  val viewportHeight = viewport.height - covered
  // The place of a popup that belongs to [row]: right below it on a small screen.
  fun belowRow(
    elsewhere: PopupPositionProvider,
    row: Int,
    scrolls: Boolean = true,
    leastRoom: Int? = null,
    isSteady: Boolean = false,
  ): LinePlacement {
    val top = press.topInMainWindow
    val scrolled =
      mapper.scrollY(listState.firstVisibleItemIndex, listState.firstVisibleItemScrollOffset)
    val (start, end) = mapper.visualLineToYRange(row)
    val fiveRows = with(density) { FIVE_ROWS.roundToPx() }
    return LinePlacement(
      elsewhere,
      top + start - scrolled..top + end - scrolled,
      top + viewport.height,
      (top + mapper.lineHeight).takeIf { scrolls },
      leastRoom ?: fiveRows,
      fiveRows,
      isSteady,
    )
  }
  LaunchedEffect(followedRow, caret, isBeforeWrap, viewportHeight, focus.focused) {
    val caretNow = FollowedCaret(followedRow, caret, isBeforeWrap)
    if (place.caretFollowed == null) place.caretFollowed = caretNow
    // No line fits while a soft keyboard slides over the whole view: scrolled now, the caret's line
    // would count as out of view from then on.
    if (viewportHeight < mapper.lineHeight) return@LaunchedEffect
    // A docked popup may have taken the focus.
    if ((readOnly || !focus.focused) && covered == 0) return@LaunchedEffect
    if (caret == memory.caretLeftOutOfView && covered == 0) return@LaunchedEffect
    memory.caretLeftOutOfView = -1
    // The rows of a new width are laid out first, and the view is put back to its place first: this
    // effect can start before the SideEffect above. The list also can't scroll into the room for a
    // docked popup before that is laid out.
    if (isWrapped || place.rows?.visual !== visual || covered > 0) withFrameNanos {}
    val heightBefore = memory.heightFollowed.takeIf { it > 0 } ?: viewport.height
    memory.heightFollowed = viewportHeight
    val isMoved = place.caretFollowed != caretNow
    place.caretFollowed = caretNow
    // The scroll above to a caret put back or moved by the backend may still be to be laid out.
    val isScrolledTo = place.caretScrolledTo == caret
    place.caretScrolledTo = -1
    val isClicked = memory.caretClicked == caret
    // The focus comes before the click's caret: the old one isn't followed any more.
    val isClickPending = memory.caretClicked >= 0 && caret == memory.caretBeforeClick
    if (isClickPending && !isClicked && covered == 0) return@LaunchedEffect
    if (caret != memory.caretBeforeClick) memory.caretClicked = -1
    if (isScrolledTo) return@LaunchedEffect
    // A click never scrolls; a finger's does, as the soft keyboard may cover the line next.
    if (isMoved && isClicked && !press.fingerPress && covered == 0) return@LaunchedEffect
    // The line of a popup that a click opened away from the caret.
    val shownRow =
      memory.linePopups.lastOrNull()?.row?.coerceAtMost(visual.rowCount - 1) ?: caretRow
    // Only the height or the focus changed: a caret that was out of view stays there, unless a
    // docked popup belongs to its line.
    val scrollY =
      mapper.scrollY(listState.firstVisibleItemIndex, listState.firstVisibleItemScrollOffset)
    val caretTop = mapper.visualLineToY(shownRow) - scrollY
    // The sticky lines hide what is under them (`ScrollingModelImpl.stickyPanelAdjust`).
    val sticky = memory.stickyHeightAt(scrollY)
    val wasInView = caretTop >= sticky && caretTop + mapper.lineHeight <= heightBefore
    if (!isMoved && !wasInView && covered == 0) return@LaunchedEffect
    // Rows that changed may still be to be laid out, so the layout can't tell this.
    val lineHeight = mapper.lineHeight
    // The lines next to one that a key moved the caret to stay visible too, when the view has room
    // (`ScrollPositionCalculatorImpl.getVerticalOffset`, `verticalScrollOffset` of 1). With soft
    // wraps that is the start of the line before and the first row of the line after.
    val shownLine = visual.lineOfRow(shownRow)
    val rowAbove = visual.rowOfLine(visual.lineOfRow(visual.rowOfLine(shownLine) - 1))
    val rowBelow = (visual.lastRowOfLine(shownLine) + 1).coerceAtMost(visual.rowCount - 1)
    val roomAbove = mapper.visualLineToY(shownRow) - mapper.visualLineToY(rowAbove)
    val roomBelow = mapper.visualLineToY(rowBelow) - mapper.visualLineToY(shownRow)
    val isMovedByKey = isMoved && !isClicked && covered == 0
    val viewHeight = viewportHeight - sticky
    val hasRoom = roomAbove + lineHeight + roomBelow <= viewHeight
    if (isMovedByKey && !hasRoom && viewHeight >= lineHeight) {
      // The middle, or a third of the view when the line above fits there.
      val third = viewHeight / 3
      val middle = if (third > roomAbove) third else (viewHeight - lineHeight) / 2
      listState.scrollToItem(shownRow, -(sticky + middle))
      return@LaunchedEffect
    }
    val above = if (isMovedByKey && hasRoom) roomAbove else 0
    val below = if (isMovedByKey && hasRoom) roomBelow else 0
    if (caretTop >= sticky + above && caretTop + lineHeight + below <= viewportHeight)
      return@LaunchedEffect
    val layout = listState.layoutInfo
    val item = layout.visibleItemsInfo.firstOrNull { it.index == shownRow }
    val roomAtTop = maxOf(memory.stickyHeightOver(scrollY + caretTop), sticky + above)
    when {
      item == null && shownRow < listState.firstVisibleItemIndex ->
        listState.scrollToItem(shownRow, -roomAtTop)
      // In one step: the last row can't go to the view's top, and a step back from there would be
      // too far.
      item == null ->
        listState.scrollToItem(
          shownRow,
          -(layout.viewportEndOffset - covered - layout.viewportStartOffset - lineHeight - below),
        )
      item.offset < layout.viewportStartOffset + sticky + above ->
        listState.scrollBy((caretTop - roomAtTop).toFloat())
      item.offset + item.size + below > layout.viewportEndOffset - covered ->
        listState.scrollBy(
          (item.offset + item.size + below - layout.viewportEndOffset + covered).toFloat(),
        )
    }
  }

  // A console follows its output while the view is at the end (IntelliJ's caret-at-end scrolling);
  // scrolled up to read, it stays where it is. Read once a scroll ends, not on every layout, since
  // new lines make the view "not at the end" until it has scrolled down to them.
  var atEnd by remember { mutableStateOf(true) }
  if (isConsole) {
    LaunchedEffect(listState) {
      snapshotFlow { listState.isScrollInProgress }
        .collect { scrolling -> if (!scrolling) atEnd = !listState.canScrollForward }
    }
    // requestScrollToItem, not scrollToItem: that one measures the list at once, inside the effect,
    // which can run while Compose applies changes ("pending composition has not been applied", seen
    // in the live Build tree test when a step's console appears). This one scrolls at the next
    // layout.
    LaunchedEffect(visual.rowCount) {
      if (atEnd) listState.requestScrollToItem(visual.rowCount - 1)
    }
  }

  // In columns; a Chinese, Japanese or Korean character is wider than one.
  val longestWithValues =
    remember(
      metrics.charWidth,
      wideWidth,
      tabSize,
      inlineValues.values,
      lines,
      if (isWrapped) visual else null,
      if (inlineValues.values.isEmpty()) null else visionBounds.widthsBehind.toMap(),
    ) {
      val wideColumns = wideWidth.value / metrics.charWidth
      val withValues =
        inlineValues.values
          .filterKeys { it < lines.count }
          .maxOfOrNull { (line, values) ->
            val vision =
              visual
                .lastRowOfLine(line)
                .takeIf { visions.isAfter(it) }
                ?.let { visionBounds.widthsBehind[it] } ?: 0
            val texts =
              values.sumOf {
                inlineText(it).length + INLINE_VALUE_GAP + if (it.isWatch) INLINE_ICON_GAP else 0
              } + ceil(vision / metrics.charWidth).toInt()
            if (!isWrapped) lines.columns(line, wideColumns, tabSize) + texts
            else {
              val row = visual.row(visual.lastRowOfLine(line))
              ceil((row.wrap?.indent ?: 0f) / metrics.charWidth).toInt() + row.length + texts
            }
          }
      // `EditorView.getPreferredSize`: with virtual space also a caret behind a line's end.
      val withCarets =
        carets
          .filter { it.past > 0 }
          .maxOfOrNull {
            val row = visual.visualRowOf(it.offset)
            val x = columnsOf(row).x(visual.columnOf(row, it.offset) + it.past)
            ceil(x / metrics.charWidth).toInt()
          }
      // A wrapped line fits; only what stands after it can reach further.
      val longest = if (isWrapped) 0 else lines.longest(wideColumns, tabSize)
      maxOf(longest, withValues ?: 0, withCarets ?: 0)
    }
  // In px, what the hints add to the longest line. 0 or less: a longer line without hints
  // decides.
  val widestHints =
    remember(hintsByRow, visual, longestWithValues, metrics, tabSize) {
      if (isWrapped) 0f
      else
        hintsByRow.maxOfOrNull { (row, hints) ->
          val end = visual.columnOf(row, visual.row(row).end)
          val tabs = visual.text(row, file.text).count { it == '\t' }
          val columns = end + tabs * (tabSize - 1).coerceAtLeast(0)
          hints.textShift(end) - (longestWithValues - columns) * metrics.charWidth
        } ?: 0f
    }
  LaunchedEffect(longestWithValues, widestHints, viewport.width, metrics) {
    // Room for the widest line plus two columns, like IntelliJ's scrolling past the longest line.
    scroll.max =
      maxOf(
        0f,
        (longestWithValues + 2) * metrics.charWidth + maxOf(0f, widestHints) -
          (viewport.width - metrics.gutterWidth),
      )
    scroll.x = scroll.x.coerceIn(0f, scroll.max)
  }
  LaunchedEffect(file.path) { scroll.x = 0f }
  // Once the editor is gone (its last tab closed), nothing is left to scroll: the phone's page
  // swiper, which asks this scroll before it turns a page, must not keep the old line's room.
  DisposableEffect(scroll) { onDispose { scroll.fit(0f, 0f) } }
  LaunchedEffect(caret, caretHintsPassed, file.caretPast, viewport.width, focus.focused) {
    if (readOnly || !focus.focused || viewport.width == 0) return@LaunchedEffect
    val caretX = caretX(caretRow, caretColumn + file.caretPast, caretHintsPassed)
    val textWidth = viewport.width - metrics.gutterWidth
    scroll.x =
      when {
        caretX < scroll.x -> caretX
        caretX > scroll.x + textWidth - 2 * metrics.charWidth ->
          caretX - textWidth + 2 * metrics.charWidth
        else -> scroll.x
      }.coerceIn(0f, scroll.max)
  }

  // IntelliJ's IndentsModel.getCaretIndentGuide plus IndentGuideRenderer.isCaretOnGuide: the guide
  // at the caret's column whose block holds the caret is drawn in the selected color.
  val caretGuide =
    remember(file.indentGuides, caret, lines, shownHere.indentGuides) {
      // No guides shown: no caret guide either (IndentsModel.getCaretIndentGuide).
      indentGuidesShown(shownHere.indentGuides, null) {
        val column = caret - lines.starts[caretLine]
        file.indentGuides.firstOrNull { guide ->
          val firstNonSpace =
            (lines.starts[guide.startLine] until lines.end(guide.startLine)).firstOrNull {
              file.text[it] != ' ' && file.text[it] != '\t'
            } ?: lines.starts[guide.startLine]
          val end =
            if (guide.endLine < lines.count) lines.starts[guide.endLine] else file.text.length
          column == guide.indentLevel && caret >= firstNonSpace && caret < end
        }
      }
    }

  latest.searchHighlights = searchHighlights
  val stripeTop = with(density) { errorStripeTop.toPx() }
  latest.stripeTop = stripeTop
  fun errorStripe(trackHeight: Float, minMarkHeight: Float) =
    latest.errorStripe.update(
      latest.file.highlights,
      latest.searchHighlights,
      latest.visual,
      latest.mapper,
      trackHeight - stripeTop,
      minMarkHeight,
      stripeTop,
    )

  /** Where the carets are for the next move: also after the moves that aren't drawn yet. */
  fun caretsNow(): List<EditorCaret> =
    memory.sentMoves.latest(latest.file.movedCarets(latest.actions), latest.file.text)

  /** The primary one of [caretsNow]. */
  fun caretNow(): EditorCaret =
    caretsNow().let { carets -> carets.find { it.id == latest.file.caretId } ?: carets.last() }

  /**
   * The end of the selection that stays when it is extended; the caret when nothing is selected.
   */
  fun selectionAnchor(): Int = caretNow().anchor

  /** Puts the primary caret, the only one left then, at [offset], with the text to [anchor]. */
  fun select(offset: Int, anchor: Int = offset) {
    val moved = EditorCaret(caretNow().id, offset, minOf(offset, anchor), maxOf(offset, anchor))
    memory.sentMoves.sent(listOf(moved))
    latest.actions.moveCaret(offset, anchor, latest.file)
  }

  /** Moves the primary caret; it is the only one left then. */
  fun moveTo(move: CaretMove, anchor: Int?) {
    memory.keptColumns.settle(latest.file.carets)
    val target = move.offset.coerceIn(0, latest.file.text.length)
    memory.keptColumns.moved(latest.file.primaryCaret.id, target, move)
    val placeCarets = latest.actions.placeCarets
    if (move.past > 0 && placeCarets != null) {
      memory.sentMoves.clear()
      placeCarets(listOf(CaretPlace(target, anchor ?: target, move.past)), latest.file)
    } else select(target, anchor ?: target)
  }

  /** As a click does, which Recent Locations counts, unlike a key. */
  fun clickTo(move: CaretMove) {
    memory.caretClicked = move.offset
    memory.caretBeforeClick = caretNow().offset
    latest.actions.leavesFor(move.offset)
    moveTo(move, anchor = null)
  }

  /**
   * A click at [position] on a mark at the right edge (`EditorMarkupModelImpl.doClick`): the caret
   * goes to the nearest mark's highlighter and that line is centred. False when it is on none.
   */
  fun clickMark(position: Offset, size: IntSize): Boolean {
    val minMarkHeight = with(density) { ErrorStripe.MIN_MARK_HEIGHT.dp.toPx() }
    val stripeLeft = size.width - with(density) { ErrorStripe.THICKNESS.dp.toPx() }
    if (latest.readOnly || position.x < stripeLeft) return false
    val spots = errorStripe(size.height.toFloat(), minMarkHeight).spots
    val mark = ErrorStripe.nearest(spots, position.y, minMarkHeight) ?: return false
    clickTo(CaretMove(mark.offset))
    val linesInView = (size.height / latest.metrics.lineHeight).toInt()
    stickyScroll.launch {
      val row = latest.visual.visualRowOf(mark.offset)
      listState.scrollToItem(maxOf(0, row - linesInView / 2))
    }
    return true
  }

  fun moveTo(offset: Int, extend: Boolean) =
    moveTo(CaretMove(offset), if (extend) selectionAnchor() else null)

  /** Moves every caret, as `EditorActionHandler.ForEachCaret` does. */
  fun moveEach(extend: Boolean, move: (EditorCaret) -> CaretMove) {
    val now = latest.file
    val moveCarets = latest.actions.moveCarets
    memory.keptColumns.settle(now.movedCarets(latest.actions))
    val moved =
      caretsNow().map { caret ->
        val to = move(caret)
        val target = to.offset.coerceIn(0, now.text.length)
        val anchor = if (extend) caret.anchor else target
        memory.keptColumns.moved(caret.id, target, to)
        EditorCaret(
          caret.id,
          target,
          minOf(anchor, target),
          maxOf(anchor, target),
          to.past,
          if (extend) caret.anchorPast else to.past,
        )
      }
    memory.sentMoves.sent(moved)
    if (moveCarets != null && (moved.size > 1 || now.columnMode)) moveCarets(moved, now)
    else moved.single().let { latest.actions.moveCaret(it.offset, it.anchor, now) }
  }

  /**
   * Applies fold [changes], first moving a caret that a collapse hides to the region's start
   * ([Folding.caretAfterCollapse]), so the caret effect does not expand it again.
   */
  fun foldKeepingCaret(changes: Map<Long, Boolean>) {
    val now = latest.file
    fun after(caret: EditorCaret) =
      Folding.caretAfterCollapse(now.foldRegions, changes, caret.offset)
    if (now.carets.any { after(it) != null })
      moveEach(extend = false) { CaretMove(after(it) ?: it.offset) }
    latest.actions.setFoldsExpanded(changes)
  }

  /**
   * Typed characters. ponytail: key events, no IME; Android needs an InputConnection for its soft
   * keyboard.
   */
  fun typeCharacter(event: KeyEvent): Boolean {
    val character = event.utf16CodePoint
    // Arrow and function keys report private-use or non-character codes (e.g. U+FFFF); those aren't
    // text.
    val isText =
      !Character.isISOControl(character) &&
        character != 0xFFFF &&
        Character.getType(character) != Character.PRIVATE_USE.toInt()
    if (!file.editable || event.isMetaPressed || event.isCtrlPressed || !isText) return false
    memory.lastAction.id = null
    actions.type(character.toChar())
    return true
  }

  val clipboard = LocalClipboardManager.current

  fun copy() {
    val copiedText = copiedText(latest.file.text, caretsNow())
    if (copiedText.isEmpty()) return
    clipboard.setText(AnnotatedString(copiedText))
    actions.copied(copiedText)
  }

  fun paste() {
    clipboard.getText()?.text?.takeIf { it.isNotEmpty() }?.let(actions.paste)
  }

  fun pasteSimple() {
    clipboard.getText()?.text?.takeIf { it.isNotEmpty() }?.let(actions.pasteSimple)
  }

  fun cut() {
    val now = latest.file
    val carets = caretsNow()
    copy()
    memory.sentMoves.clear()
    if (carets.size > 1 || carets.single().run { past > 0 || anchorPast > 0 })
      return actions.cutAtCarets()
    val range = copiedRanges(now.text, carets).values.single()
    if (range.isEmpty()) return
    actions.moveCaret(range.last + 1, range.first, now)
    actions.key(EditorKey.BACKSPACE)
  }

  // The soft keyboard's side of the same edits (Android); read at call time, so always current.
  // The local copy/cut/paste are reached through these, since the object's own members share names.
  val copySelection = { latest.perform("\$Copy") }
  val cutSelection = { latest.perform("\$Cut") }
  val pasteFromClipboard = { paste() }
  val usagesKeys = usages?.let {
    UsagesKeys(latest.usagesSearch, { clipboard.getText()?.text }, actions.usagesKey)
  }
  val keyboardTarget =
    object : EditorTextTarget {
      // Not from `latest`, which is the new file for the old target too.
      override val file = file.path

      // As the tap itself, which leaves the focus there (D41).
      // "2 usages" is a button.
      override fun opensKeyboardAt(position: Offset) =
        position.x >= latest.metrics.gutterWidth &&
          !visionBounds.contain(press.editorOrigin + position)

      override fun type(character: Char) {
        if (latest.file.editable) actions.type(character)
      }

      // Like a hardware Enter: with the completion popup open it takes the selected item.
      override fun enter() {
        if (latest.lookup?.isShown == true) actions.lookupKey(LookupKey.ACCEPT)
        else if (latest.file.editable) actions.key(EditorKey.ENTER)
      }

      override fun backspace() {
        if (latest.file.editable) actions.key(EditorKey.BACKSPACE)
      }

      override fun delete() {
        if (latest.file.editable) actions.key(EditorKey.DELETE)
      }

      override fun paste(text: String) {
        if (latest.file.editable && text.isNotEmpty()) actions.paste(text)
      }

      // A word is typed letter by letter, as EditorImpl.replaceInputMethodText does. Anything else
      // stays in one piece: typed, "foo(" would get a second bracket and an emoji is two
      // characters.
      override fun insert(text: String) {
        if (!latest.file.editable) return
        if (text.all { it.isLetterOrDigit() || it == '_' || it == ' ' }) text.forEach(actions.type)
        else actions.insert(text)
      }

      override fun correct(typed: String, deleted: Int, text: String) {
        if (latest.file.editable) actions.correct(typed, deleted, text)
      }

      override fun replaceWord(shown: String, word: TextRange, replacement: String) =
        actions.replaceWord(shown, word.min, word.max, replacement)

      override fun shownText(): ShownText? {
        val shown = latest.file
        val isPlain = shown.otherCarets.isEmpty() && shown.primaryCaret.past == 0
        return ShownText(shown.text, shown.selection).takeIf { shown.editable && isPlain }
      }

      override fun pasteClipboard() {
        if (latest.file.editable) pasteFromClipboard()
      }

      override fun copy() {
        copySelection()
      }

      override fun cut() {
        if (latest.file.editable) cutSelection()
      }

      override fun selectAll() = select(latest.file.text.length, 0)

      override fun undo() = actions.undo()

      override fun redo() = actions.redo()

      override fun textBeforeCaret(count: Int): String {
        val shown = latest.file
        val start = shown.selection.min
        return shown.text.substring(maxOf(0, start - count), start)
      }

      override fun textAfterCaret(count: Int): String {
        val shown = latest.file
        val end = shown.selection.max
        return shown.text.substring(end, minOf(shown.text.length, end + count))
      }

      override fun selection() = latest.file.selection

      override fun selectedText(): String {
        val shown = latest.file
        return shown.text.substring(shown.selection.min, shown.selection.max)
      }
    }

  /**
   * Selects [range] and scrolls its line into view when it isn't fully shown. With Search In
   * Selection the selection stays, as it is the scope (`SelectionManager.updateSelection`).
   */
  fun showMatch(range: IntRange) {
    find.current = range
    if (!find.inSelection) select(range.last + 1, range.first)
    val row = latest.visual.visualRowOf(range.first)
    val layout = listState.layoutInfo
    val item = layout.visibleItemsInfo.firstOrNull { it.index == row }
    if (
      item == null ||
        item.offset < layout.viewportStartOffset ||
        item.offset + item.size > layout.viewportEndOffset
    ) {
      val shown = layout.visibleItemsInfo.size
      stickyScroll.launch { listState.scrollToItem(maxOf(0, row - shown / 2)) }
    }
    val (startX, endX) =
      matchXs(latest.visual, row, range, columnsOf(row), latest.hints[row] ?: RowHints.NONE)
    scroll.x =
      sidewaysScrollToShow(
        scroll.x,
        startX,
        endX,
        viewport.width - metrics.gutterWidth - ErrorStripe.THICKNESS * density.density,
        scroll.max,
      )
  }

  /**
   * ⌘F and ⌘R: EditorSearchSession opens with the one-line selection, else the last query. ⌘F on a
   * bar with its replace row hides that row (SwitchToFind), ⌘R shows it (SwitchToReplace). ⌘R with
   * several lines selected searches in them for a new query (`FindUtil.configureFindModel`).
   */
  fun openFind(replace: Boolean) {
    val now = latest.file
    val low = minOf(now.selectionStart, now.selectionEnd)
    val high = maxOf(now.selectionStart, now.selectionEnd)
    val selected = now.text.substring(low, high)
    find.inSelection = replace && '\n' in selected
    find.current = null
    find.startSelection = (low until high).takeIf { low < high }
    val query = if (find.inSelection) "" else findBarOpenQuery(selected, lastFindOptions.query)
    find.options = find.options.copy(query = query)
    find.origin = low
    find.searched = null
    find.replaceOpen = replace
    find.open = true
    find.focusAgainIn = null
    find.focusRequests++
  }

  /**
   * Enter / ↓ / ⌘G and Shift+Enter / ↑ / ⇧⌘G: the next match after the selection, or the one before
   * it, wrapping at the ends. With the bar closed, the last query runs again.
   */
  fun findStep(forward: Boolean) {
    if (find.options.query.isEmpty()) find.options = lastFindOptions
    val now = latest.file
    val result = findIn(now, find)
    find.result = result
    find.resultIn = now.text
    val ranges = (result as? FindResult.Matches)?.ranges ?: return
    if (ranges.isEmpty()) return
    val from = find.current.takeIf { find.inSelection }
    val low = from?.first ?: minOf(now.selectionStart, now.selectionEnd)
    val high =
      when {
        from != null -> from.last + 1
        find.inSelection -> low
        else -> maxOf(now.selectionStart, now.selectionEnd)
      }
    showMatch(nextMatch(ranges, low, high, forward))
  }

  /** Find Next and Find Previous, which can go on from an occurrence ([lastOccurrence]). */
  fun findNext(forward: Boolean) {
    val occurrence = lastOccurrence.takeUnless { find.open } ?: return findStep(forward)
    val now = latest.file
    val ranges = (findAll(now.text, occurrence) as? FindResult.Matches)?.ranges.orEmpty()
    if (ranges.isNotEmpty())
      showMatch(nextMatch(ranges, now.selectionStart, now.selectionEnd, forward))
  }

  /**
   * `FindUtil.findWordAtCaret`: the next or previous place with the selected text, or with the word
   * around the caret; case-sensitive, also inside longer words. Find Next goes on with it.
   *
   * shortcut: goes on from the other end at once, as Find Next does here; IntelliJ first shows a
   * hint. Upgrade together with Find Next.
   */
  fun findWordAtCaret(forward: Boolean) {
    val now = latest.file
    val low = minOf(now.selectionStart, now.selectionEnd)
    val high = maxOf(now.selectionStart, now.selectionEnd)
    val word =
      if (low < high) now.text.substring(low, high)
      else now.text.substring(wordAt(now.text, now.caret) ?: return)
    val options = FindOptions(word, matchCase = true)
    lastOccurrence = options
    lastFindOptions = lastFindOptions.copy(query = word)
    if (find.open) {
      find.options = find.options.copy(query = word)
      // The bar shows the word's matches and leaves the selection to this action.
      find.searched = find.options
    }
    val ranges = (findAll(now.text, options) as? FindResult.Matches)?.ranges.orEmpty()
    // Backwards the word that ends at the caret doesn't count (`FindManagerBase.doFindString`).
    val before = if (low < high) low else now.caret - 1
    if (ranges.isNotEmpty()) showMatch(nextMatch(ranges, before, maxOf(high, now.caret), forward))
  }

  /**
   * EditorSearchSession.selectAllOccurrences and `close`: a caret at every match. The view stays,
   * or shows the next match when typing the query didn't (Scroll to Results During Typing off).
   */
  fun selectAllMatches(select: (List<IntRange>, EditorFile) -> Unit) {
    val now = latest.file
    val ranges = (findIn(now, find) as? FindResult.Matches)?.ranges.orEmpty()
    if (ranges.isEmpty()) return
    memory.sentMoves.clear()
    memory.caretLeftOutOfView = ranges.last().last + 1
    select(ranges, now)
    val next = ranges.firstOrNull { it.last + 1 >= now.caret }
    if (!scrollToResults && next != null) {
      val row = latest.visual.visualRowOf(next.last + 1)
      val shown = listState.layoutInfo.visibleItemsInfo.size
      stickyScroll.launch { listState.scrollToItem(maxOf(0, row - shown / 2)) }
    }
    find.open = false
    focus.refocusAfterFind++
  }

  /**
   * Replace: LivePreviewController.performReplace on the current match, wherever the caret is, then
   * the next one is selected.
   */
  fun replaceCurrent() {
    val now = latest.file
    if (!now.editable) return
    val low = minOf(now.selectionStart, now.selectionEnd)
    val high = maxOf(now.selectionStart, now.selectionEnd)
    val options = find.options
    val ranges = (findIn(now, find) as? FindResult.Matches)?.ranges.orEmpty()
    val range = currentAfterSearch(ranges, find.current, now.caret) ?: return
    val replacement =
      when (
        val built = replacementFor(now.text, range, options, find.replacement, find.preserveCase)
      ) {
        is Replacement.Text -> built.value
        is Replacement.Malformed -> {
          focus.replaceError = built.message
          return
        }
      }
    val change =
      trimmedChange(now.text, range.first, range.last + 1, replacement)
        ?: return showMatch(nextMatch(ranges, range.first, range.last + 1, forward = true))
    val end = range.first + replacement.length
    // The search after the change selects the first match from here.
    find.origin = end
    find.searched = null
    actions.moveCaret(range.last + 1, range.last + 1, now)
    actions.replaceText(change, end, now)
    find.current = null
    if (find.inSelection)
      actions.moveCaret(high + replacement.length - (range.last + 1 - range.first), low, null)
  }

  /**
   * Replace All over every match that isn't excluded. The session makes the changes: only it knows
   * the lines of a Unified diff that take none.
   */
  fun replaceEvery() {
    val now = latest.file
    if (!now.editable) return
    val ranges = (findIn(now, find) as? FindResult.Matches)?.ranges.orEmpty()
    val excluded = movedRanges(find.excluded, find.excludedIn, now.text)
    val replacements =
      (ranges - excluded).map { range ->
        when (
          val built =
            replacementFor(now.text, range, find.options, find.replacement, find.preserveCase)
        ) {
          is Replacement.Text -> range to built.value
          is Replacement.Malformed -> {
            focus.replaceError = built.message
            return
          }
        }
      }
    val low = minOf(now.selectionStart, now.selectionEnd)
    val high = maxOf(now.selectionStart, now.selectionEnd)
    actions.replaceAll(
      ReplaceAll(now.text, replacements, if (find.inSelection) low to high else null),
    )
  }

  /** ExcludeAction.onClick: excludes the current match, or takes it back in, and goes on. */
  fun excludeCurrent() {
    val now = latest.file
    val range = find.current ?: return
    val excluded = movedRanges(find.excluded, find.excludedIn, now.text)
    find.excluded = if (range in excluded) excluded - setOf(range) else excluded + setOf(range)
    find.excludedIn = now.text
    findStep(forward = true)
  }

  /**
   * Search In Selection (`FindModel.setGlobal`): on, it searches in the selection the bar was
   * opened with, and a query taken from that selection is cleared.
   */
  fun toggleInSelection() {
    find.inSelection = !find.inSelection
    find.current = null
    find.searched = null
    if (!find.inSelection) return
    val text = latest.file.text
    val start = find.startSelection?.takeIf { it.last < text.length }
    if (start != null && text.substring(start) == find.options.query)
      find.options = find.options.copy(query = "")
    val caret = find.origin.coerceIn(0, text.length)
    select(start?.let { it.last + 1 } ?: caret, start?.first ?: caret)
  }

  /**
   * The editor actions Ideate runs itself, by the id the keymap gives the key (IntelliJ's
   * `EditorActionHandler`s). Others, e.g. `GotoDeclaration`, go to the backend. So does
   * `EditorDuplicate` with a selection or a collapsed fold on the line. The console takes only the
   * moves, `$Copy` and `$SelectAll`. An edit in a read-only file is taken and does nothing, as
   * before keymaps.
   */
  /**
   * Adds or removes carets; false in an editor that has only one. [repeated]: right after one of
   * [CaretActions.SELECT_ACTIONS].
   */
  fun caretAction(actionId: String, offset: Int? = null, repeated: Boolean = false): Boolean {
    val run = latest.actions.caretAction ?: return false
    if (actionId == "SelectNextOccurrence") {
      val now = latest.file
      if (!repeated) memory.lastAction.wholeWords = false
      if (now.selectionStart < now.selectionEnd)
        lastOccurrence =
          FindOptions(
            now.text.substring(now.selectionStart, now.selectionEnd),
            matchCase = true,
            wholeWords = memory.lastAction.wholeWords,
          )
      else memory.lastAction.wholeWords = true
    }
    memory.sentMoves.clear()
    run(actionId, offset, repeated, latest.file)
    return true
  }

  /** The columns of a whole document line, without hints and wraps. */
  val uncachedMeasurer = rememberTextMeasurer(cacheSize = 0)
  val lineColumns =
    remember(metrics.charWidth, uncachedMeasurer, textStyle, tabSize, density) {
      MeasuredColumns(metrics.charWidth, uncachedMeasurer, textStyle, tabSize, density)
    }

  fun linePlaceOf(offset: Int, past: Int = 0): LinePlace =
    latest.lines.placeOf(TextPlace(offset, past), lineColumns)

  /** The carets of the rectangle between [start] and [end]. */
  fun rectangle(start: LinePlace, end: LinePlace): List<CaretPlace> {
    val lines = latest.lines
    val columnMode = latest.file.columnMode
    return blockSelection(start, end, columnMode) { lines.at(it, lineColumns, columnMode) }
  }

  /** Where the selection of [caret] starts that a rectangle from there goes on with. */
  fun anchorPlace(caret: EditorCaret) = linePlaceOf(caret.anchor, caret.anchorPast)

  /** What an action does only in column selection mode; false: the same as always. */
  fun columnModeAction(actionId: String, repeatedClone: Boolean): Boolean {
    val carets = latest.file.carets
    // MoveCaretUpOrDownWithSelectionHandler, PageUpWithSelectionAction, PageDownWithSelectionAction
    fun clone(above: Boolean, times: Int = 1) {
      memory.sentMoves.clear()
      actions.cloneCarets(above, times, repeatedClone)
    }
    // TextStartWithSelectionAction, TextEndWithSelectionAction.
    fun selectTo(place: LinePlace) {
      val from = if (carets.first().id == latest.file.caretId) carets.last() else carets.first()
      memory.sentMoves.clear()
      actions.placeCarets?.invoke(rectangle(anchorPlace(from), place), latest.file)
    }
    val pageRows = (viewport.height / metrics.lineHeight).toInt()
    when (actionId) {
      "EditorUpWithSelection",
      "EditorCloneCaretAbove" -> clone(above = true)
      "EditorDownWithSelection",
      "EditorCloneCaretBelow" -> clone(above = false)
      "EditorPageUpWithSelection" -> clone(above = true, pageRows)
      "EditorPageDownWithSelection" -> clone(above = false, pageRows)
      "EditorTextStartWithSelection" -> selectTo(LinePlace(0, 0))
      "EditorTextEndWithSelection" -> selectTo(linePlaceOf(latest.file.text.length))
      else -> return false
    }
    return true
  }

  /** ← and → with virtual space (`CaretImpl.moveCaretRelatively`); null: as always. */
  // The hints at the line's end come first.
  fun virtualSideMove(caret: EditorCaret, right: Boolean, extend: Boolean): CaretMove? {
    val atLineEnd = latest.file.text.getOrElse(caret.offset) { '\n' } == '\n'
    val row = latest.visual.visualRowOf(caret.offset)
    val column = latest.visual.columnOf(row, caret.offset)
    val hints = latest.hints[row]?.stopsAt(column) ?: 0
    val passed =
      memory.keptColumns.hintsPassed(caret) ?: latest.hints[row]?.passedByDefault(column) ?: 0
    return when {
      caret.hasSelection && !extend ->
        if (right) CaretMove(caret.selectionEnd, past = caret.endPast)
        else CaretMove(caret.selectionStart, past = caret.startPast)
      right && atLineEnd && (extend || caret.past > 0 || passed == hints) ->
        CaretMove(caret.offset, past = caret.past + 1)
      !right && caret.past > 0 ->
        CaretMove(
          caret.offset,
          past = caret.past - 1,
          hintsPassed = hints.takeIf { caret.past == 1 && !extend && hints > 0 },
        )
      else -> null
    }
  }

  /**
   * Shows the change popup of [range] with its top at [top] (px in the view), as
   * `FrontendVcsGutterMarkRenderer.showHintAt`: the old text from the backend (none for an added
   * range). The caret goes to [row], one of the range's, so the backend's Rollback and Show Diff
   * (`LineStatusActionBase`, which take the range at the caret) act on it.
   */
  fun showChange(range: ChangeLines, top: Float, row: Int = range.line1) {
    hover.changePopup = ChangePopupState(range, top)
    val offset =
      latest.lines.starts[latest.visual.lineOfRow(row).coerceAtMost(latest.lines.count - 1)]
    select(offset)
    if (range.hasOldText) {
      latest.actions.changeMarkerOldContent(range.marker.id) { text ->
        hover.changePopup = hover.changePopup?.takeIf { it.range == range }?.copy(oldText = text)
      }
    }
    latest.actions.changeMarkerActionsEnabled(
      listOf(ChangeMarkers.ROLLBACK_ACTION, ChangeMarkers.SHOW_DIFF_ACTION),
    ) { enabled ->
      hover.changePopup = hover.changePopup?.takeIf { it.range == range }?.copy(enabled = enabled)
    }
  }

  /** The view's place for [row] with `ScrollType.CENTER`; null before the first layout. */
  fun placeWithCentered(row: Int): Pair<Int, Int>? {
    val layout = listState.layoutInfo
    if (layout.visibleItemsInfo.isEmpty()) return null
    val height = layout.viewportEndOffset - layout.viewportStartOffset
    // shortcut: the "vertical scroll offset" setting is fixed at its default 1; read editor.xml
    // when someone changes it.
    return latest.mapper.scrollPosition(centerScrollY(row, height, latest.mapper, scrollOffset = 1))
  }

  /**
   * Next / Previous Change, from the keys, the main menu and the popup's arrows, as JetBrains
   * Client's `FrontendShowChangeMarkerAction`: the caret goes to [range]'s last line, which scrolls
   * there (`LineStatusMarkerRendererWithPopup.moveToRange`), then the popup shows under it.
   */
  fun showChangeAt(range: ChangeLines) {
    val row = if (range.isEmpty) range.line2 else range.line2 - 1
    val (item, offset) = placeWithCentered(row) ?: return
    stickyScroll.launch {
      listState.scrollToItem(item, offset)
      val scrolled =
        latest.mapper.scrollY(
          listState.firstVisibleItemIndex,
          listState.firstVisibleItemScrollOffset,
        )
      showChange(range, (latest.mapper.visualLineToYRange(row)[1] - scrolled).toFloat(), row)
    }
  }

  val lifecycle = LocalLifecycleOwner.current.lifecycle

  fun performEditorAction(actionId: String): Boolean {
    val isTaken =
      inlineValues.smartStep.takes(actionId) { offset ->
        val row = latest.visual.visualRowOf(offset)
        row to caretX(row, latest.visual.columnOf(row, offset))
      }
    if (isTaken) return true
    val order = actions.inputOrder
    if (
      order != null &&
        !readOnly &&
        waitsForText(
          order,
          latest,
          actionId,
          lifecycle,
          actions,
          clipboard,
          editorShown.camelWords,
          editorShown.smartHome,
        )
    )
      return true
    val repeatedClone = memory.lastAction.id in CLONE_CARET_ACTIONS
    val repeatedSelect = memory.lastAction.id in CaretActions.SELECT_ACTIONS
    memory.lastAction.id = actionId
    if (latest.file.columnMode && columnModeAction(actionId, repeatedClone)) return true
    if (
      (latest.file.otherCarets.isNotEmpty() || latest.file.caretPast != latest.file.anchorPast) &&
        actionId in setOf("EditorEscape", "EditorSwapSelectionBoundaries") &&
        caretAction(actionId)
    )
      return true
    // The logpoint actions are the client's own (intellij.debugger.logpoints.frontend).
    if (kind == EditorKind.MAIN_EDITOR && actionId == "AddLogpoint") {
      val selection =
        latest.file.text.substring(
          minOf(latest.file.selectionStart, latest.file.selectionEnd),
          maxOf(latest.file.selectionStart, latest.file.selectionEnd),
        )
      actions.breakpointClick(
        Breakpoints.addLogpoint(lines.lineOf(caret), latest.breakpointList, selection),
        latest.file,
      )
      return true
    }
    // ToggleLineBreakpointAction and the temporary one: once per line with a caret.
    val isTemporary = actionId == "ToggleTemporaryLineBreakpoint"
    if (kind == EditorKind.MAIN_EDITOR && (isTemporary || actionId == "ToggleLineBreakpoint")) {
      latest.file.carets
        .map { lines.lineOf(it.offset) }
        .distinct()
        .forEach { line ->
          val existing = Breakpoints.onLineAt(line, latest.breakpointList)
          actions.breakpointClick(
            Breakpoints.click(GutterArea.LINE_NUMBERS, line, existing, alt = isTemporary),
            latest.file,
          )
        }
      return true
    }
    if (kind == EditorKind.MAIN_EDITOR && actionId == "EditLogpoint") {
      // isEnabled: only with a logpoint above the caret's line.
      val logpoint = Breakpoints.logpointAt(lines.lineOf(caret), latest.breakpointList)
      logpoint?.let { actions.editBreakpoint(it.id.toString()) }
      return logpoint != null
    }
    LogpointArrows.intoBox(
        actionId,
        latest.file.text,
        caret,
        latest.file.selectionStart != latest.file.selectionEnd,
        logpointBoxLines,
      )
      ?.let {
        focus.logpointFocus = it
        return true
      }
    val line = lines.lineOf(caret)
    // Up and down go by visual rows: a collapsed region is one row.
    val row = memory.keptColumns.rowOf(caretNow(), visual)
    val geometry =
      RowGeometry(::caretX, { row, x -> columnAtTextX(row, x).roundToInt() }, ::hintsPassedAt)
    // Column selection mode has virtual space, so every column can be reached on every line and
    // none has to be kept.
    fun aimedX(caret: EditorCaret) =
      if (!latest.file.columnMode) memory.keptColumns.of(caret, visual, geometry)
      else {
        val caretRow = memory.keptColumns.rowOf(caret, visual)
        val column = visual.columnOf(caretRow, caret.offset) + caret.past
        caretX(caretRow, column, memory.keptColumns.hintsPassed(caret).takeIf { caret.past == 0 })
      }
    fun CaretMove.withVirtualSpace(): CaretMove {
      if (!latest.file.columnMode || keptX == null || beforeWrap) return this
      val reachedRow = visual.visualRowOf(offset)
      val reached = visual.row(reachedRow)
      if (offset != reached.end) return this
      val column = columnAtTextX(reachedRow, keptX).roundToInt()
      return copy(past = maxOf(0, column - reached.length))
    }
    // With a selection the plain arrow starts at the selection's edge and keeps its column,
    // IntelliJ's moveToOffset reset (MoveCaretUpOrDownHandler.java:25-33).
    fun upOrDown(upward: Boolean, extend: Boolean) =
      moveEach(extend) {
        verticalArrowTarget(
            visual,
            file.text.length,
            it.offset,
            if (extend) it.offset else it.selectionStart,
            if (extend) it.offset else it.selectionEnd,
            aimedX(it),
            upward,
            memory.keptColumns.isBeforeWrap(it),
            geometry,
          )
          .withVirtualSpace()
      }
    // Page Up / Page Down (EditorActionUtil.moveCaretPageUp :811-818, moveCaretPageDown
    // :820-829): a page is whole visible rows, the scroll moves one page and the caret keeps its
    // column, clamped to the first / last row.
    fun page(down: Boolean, extend: Boolean) {
      val layout = listState.layoutInfo
      // No laid-out row yet means no page size; the key does nothing until the list is measured.
      if (layout.visibleItemsInfo.isEmpty()) return
      val pageRows = (layout.viewportEndOffset - layout.viewportStartOffset) / mapper.lineHeight
      val emptyRows = mapper.roomBelow / mapper.lineHeight
      val move =
        pageMove(
          row,
          visual.rowCount,
          listState.firstVisibleItemIndex,
          pageRows,
          down,
          emptyRows,
        )
      // Scroll first, then move the caret, so the caret-follow effect finds the caret already
      // shown. At once: the next key must not come before this one's move.
      stickyScroll.launch(start = CoroutineStart.UNDISPATCHED) {
        listState.scrollToItem(move.firstVisibleRow)
        moveEach(extend) {
          val from = memory.keptColumns.rowOf(it, visual)
          val to = pageMove(from, visual.rowCount, move.firstVisibleRow, pageRows, down).caretRow
          rowMove(visual, to, aimedX(it), geometry).withVirtualSpace()
        }
      }
    }
    // Page Top / Page Bottom (EditorActionUtil.moveCaretPageTop :892-904,
    // moveCaretPageBottom :907-920): the view does not scroll; the caret goes to a row and keeps
    // its visual column.
    fun pageEdge(bottom: Boolean, extend: Boolean) {
      val layout = listState.layoutInfo
      // No laid-out row yet means no row height; the key does nothing until the list is measured.
      if (layout.visibleItemsInfo.isEmpty()) return
      val height = layout.viewportEndOffset - layout.viewportStartOffset
      val scrollY =
        mapper.scrollY(listState.firstVisibleItemIndex, listState.firstVisibleItemScrollOffset)
      val target =
        if (bottom) pageBottomRow(scrollY, height, mapper) else pageTopRow(scrollY, height, mapper)
      // The caret keeps its visual column (moveToVisualPosition with the caret's column).
      moveEach(extend) {
        val from = memory.keptColumns.rowOf(it, visual)
        val x = wrapIndent(from) + columnsOf(from).x(visual.columnOf(from, it.offset))
        val column = columnsOf(target).at(x - wrapIndent(target)).roundToInt()
        val offset = visual.offsetAt(target, maxOf(0, column))
        CaretMove(offset, beforeWrap = visual.isBeforeWrap(target, offset))
      }
    }
    // Scroll Up / Scroll Down (ScrollUpAction.java:22 and ScrollDownAction, via
    // EditorActionUtil.scrollRelatively) move the view one row, the caret does not move.
    fun scrollLines(lines: Int) {
      // No laid-out row yet means no row height; the key does nothing until the list is measured.
      if (listState.layoutInfo.visibleItemsInfo.isEmpty()) return
      stickyScroll.launch { listState.scrollBy((lines * mapper.lineHeight).toFloat()) }
    }
    // Scroll to Center (ScrollToCenterAction.java:32, ScrollPositionCalculatorImpl :120-147 and
    // :186-188, in HomeKey.kt): the caret's row lands mid-view, clamped to the content.
    fun scrollToCenter() {
      // No laid-out row yet means no row height; the key does nothing until the list is measured.
      val (item, offset) = placeWithCentered(row) ?: return
      stickyScroll.launch { listState.scrollToItem(item, offset) }
    }
    // EditorActionUtil.moveCaretToTextEnd, TextEndWithSelectionAction: the last row lands mid-view,
    // or as far up as the empty lines below it allow.
    fun textEnd(extend: Boolean) {
      val end = latest.file.text.length
      val (item, offset) = placeWithCentered(visual.rowCount - 1) ?: return moveTo(end, extend)
      // Scrolled first, as in [page].
      stickyScroll.launch(start = CoroutineStart.UNDISPATCHED) {
        listState.scrollToItem(item, offset)
        moveTo(end, extend)
      }
    }
    // ⌘- / ⌘= and the Folding menu, run here as JetBrains Client does (its own folding model).
    fun fold(changes: Map<Long, Boolean>) = foldKeepingCaret(changes)
    // IntelliJ's smart Home (EditorActionUtil.moveCaretToLineStart, in HomeKey.kt).
    fun lineStart(extend: Boolean) =
      moveEach(extend) {
        val shownRow = visual.row(memory.keptColumns.rowOf(it, visual))
        val isWrappedRow = shownRow.wrap != null
        // moveCaretToStartOfSoftWrappedLine: first the row's own start.
        // shortcut: the place left of the row's indent, where IntelliJ stops in between, is left
        // out; add it when typing there should make a line break of the wrap.
        if (isWrappedRow && (it.offset > shownRow.start || !editorShown.smartHome))
          return@moveEach CaretMove(shownRow.start)
        val caretLine = if (isWrappedRow) shownRow.firstLine else lines.lineOf(it.offset)
        val column =
          homeColumn(
            { lineIndex -> file.text.substring(lines.starts[lineIndex], lines.end(lineIndex)) },
            caretLine,
            it.offset - lines.starts[caretLine],
            editorShown.smartHome,
          )
        CaretMove(lines.starts[caretLine] + column)
      }
    // IntelliJ's End (EditorActionUtil.moveCaretToLineEnd, in HomeKey.kt); both actions pass the
    // same ignoreTrailingWhitespace as LineEndAction.java:22 and
    // LineEndWithSelectionAction.java:30.
    fun lineEnd(extend: Boolean) =
      moveEach(extend) {
        val lineStartOf = { offset: Int -> lines.starts[lines.lineOf(offset)] }
        val move =
          lineEndMove(
            visual,
            file.text,
            lineStartOf,
            memory.keptColumns.rowOf(it, visual),
            it.offset,
          )
        // Behind the hints there: the last column of the row.
        val endRow = visual.visualRowOf(move.offset, move.beforeWrap)
        val stops = latest.hints[endRow]?.stopsAt(visual.columnOf(endRow, move.offset)) ?: 0
        if (stops > 0) move.copy(hintsPassed = stops) else move
      }
    // IntelliJ's Left/Right (MoveCaretLeftOrRightHandler): with the caret inside the selection, the
    // arrow goes to its edge.
    fun leftOrRight(right: Boolean, extend: Boolean = false) =
      moveEach(extend) {
        if (latest.file.columnMode)
          virtualSideMove(it, right, extend)?.let { move ->
            return@moveEach move
          }
        val edge =
          if (extend) null
          else leftRightTarget(it.offset, it.selectionStart, it.selectionEnd, right)
        val beforeWrap = memory.keptColumns.isBeforeWrap(it)
        fun hintsAt(offset: Int): Int {
          val hintsRow = visual.visualRowOf(offset)
          return latest.hints[hintsRow]?.stopsAt(visual.columnOf(hintsRow, offset)) ?: 0
        }
        when {
          edge == it.offset -> CaretMove(edge, hintsPassed = memory.keptColumns.hintsPassed(it))
          edge != null -> CaretMove(edge)
          extend -> sideMoveSelecting(visual, it, beforeWrap, right, ::hintsAt)
          else -> {
            val hintsRow = visual.visualRowOf(it.offset)
            val passed =
              memory.keptColumns.hintsPassed(it)
                ?: latest.hints[hintsRow]?.passedByDefault(visual.columnOf(hintsRow, it.offset))
                ?: 0
            sideMove(visual, it.offset, beforeWrap, right, passed, ::hintsAt)
          }
        }
      }
    // Next/Previous Word run here as in JetBrains Client (NextPrevWordHandler.java:42-47).
    // Word moves jump over collapsed folds as EditorActionUtil.moveToNextCaretStop does
    // (:676-705, :770-794); the "DifferentHumpsMode" ids use the opposite of the setting
    // (NextPrevWordHandler.java:42-46).
    fun word(forward: Boolean, extend: Boolean, otherHumps: Boolean = false) =
      moveEach(extend) {
        val camelWords = editorShown.camelWords != otherHumps
        CaretMove(wordMoveTarget(file.text, it.offset, camelWords, folds, forward))
      }
    when (actionId) {
      "EditorLeft" -> leftOrRight(right = false)
      "EditorLeftWithSelection" -> leftOrRight(right = false, extend = true)
      "EditorRight" -> leftOrRight(right = true)
      "EditorRightWithSelection" -> leftOrRight(right = true, extend = true)
      "EditorUp" -> upOrDown(upward = true, extend = false)
      "EditorUpWithSelection" -> upOrDown(upward = true, extend = true)
      "EditorDown" -> upOrDown(upward = false, extend = false)
      "EditorDownWithSelection" -> upOrDown(upward = false, extend = true)
      "EditorPageUp" -> page(down = false, extend = false)
      "EditorPageUpWithSelection" -> page(down = false, extend = true)
      "EditorPageDown" -> page(down = true, extend = false)
      "EditorPageDownWithSelection" -> page(down = true, extend = true)
      "EditorMoveToPageTop" -> pageEdge(bottom = false, extend = false)
      "EditorMoveToPageTopWithSelection" -> pageEdge(bottom = false, extend = true)
      "EditorMoveToPageBottom" -> pageEdge(bottom = true, extend = false)
      "EditorMoveToPageBottomWithSelection" -> pageEdge(bottom = true, extend = true)
      "EditorScrollUp" -> scrollLines(-1)
      "EditorScrollDown" -> scrollLines(1)
      "EditorScrollToCenter" -> scrollToCenter()
      // EditorSwapSelectionBoundaries (Emacs C-x X; SwapSelectionBoundariesAction.Handler): the
      // caret goes to the other end of the selection and the old caret becomes the anchor, so the
      // same range stays selected.
      "EditorSwapSelectionBoundaries" ->
        caretNow().let { now ->
          swappedCaret(now.offset, now.selectionStart, now.selectionEnd)?.let {
            select(it, now.offset)
          }
        }
      // EditorEscape (EscapeAction.java:27-57): the selection drops and the caret stays; not an
      // edit, so it sits outside the editable check. null means no selection — the key goes on
      // to the backend. The change popup, usages, Parameter Info and the lookup take Escape
      // before the keymap; this branch only runs when none of those is open.
      "EditorEscape" ->
        caretNow()
          .let { escapeCaret(it.offset, it.selectionStart, it.selectionEnd) }
          ?.let { select(it) } ?: return false
      "EditorLineStart" -> lineStart(false)
      "EditorLineStartWithSelection" -> lineStart(true)
      "EditorLineEnd" -> lineEnd(false)
      "EditorLineEndWithSelection" -> lineEnd(true)
      "EditorNextWord" -> word(forward = true, extend = false)
      "EditorNextWordWithSelection" -> word(forward = true, extend = true)
      "EditorPreviousWord" -> word(forward = false, extend = false)
      "EditorPreviousWordWithSelection" -> word(forward = false, extend = true)
      "EditorNextWordInDifferentHumpsMode" ->
        word(forward = true, extend = false, otherHumps = true)
      "EditorNextWordInDifferentHumpsModeWithSelection" ->
        word(forward = true, extend = true, otherHumps = true)
      "EditorPreviousWordInDifferentHumpsMode" ->
        word(forward = false, extend = false, otherHumps = true)
      "EditorPreviousWordInDifferentHumpsModeWithSelection" ->
        word(forward = false, extend = true, otherHumps = true)
      "CollapseRegion" -> fold(Folding.collapseAt(folds, line, lines::lineOf))
      "ExpandRegion" -> fold(Folding.expandAt(folds, line, lines::lineOf))
      "ExpandCollapseToggleAction" -> fold(Folding.toggleAt(folds, caret, lines::lineOf))
      "CollapseAllRegions" -> fold(Folding.all(folds, expanded = false))
      "ExpandAllRegions" -> fold(Folding.all(folds, expanded = true))
      "CollapseRegionRecursively" ->
        fold(Folding.recursively(folds, caret, expanded = false, lines::lineOf))
      "ExpandRegionRecursively" ->
        fold(Folding.recursively(folds, caret, expanded = true, lines::lineOf))
      in EXPAND_TO_LEVEL ->
        fold(Folding.toLevel(folds, EXPAND_TO_LEVEL.getValue(actionId), caret, lines::lineOf))
      in EXPAND_ALL_TO_LEVEL ->
        fold(Folding.toLevel(folds, EXPAND_ALL_TO_LEVEL.getValue(actionId), null, lines::lineOf))
      in FONT_SIZE_ACTIONS ->
        changeFontSize(actionId, fontFor(isConsole, latest.file.fontSize).size, actions.setFontSize)
      "VcsShowNextChangeMarker" -> ChangeMarkers.next(latest.changeRanges, row)?.let(::showChangeAt)
      "VcsShowPrevChangeMarker" ->
        ChangeMarkers.previous(latest.changeRanges, row)?.let(::showChangeAt)
      "EditorAddCaretPerSelectedLine",
      "SelectNextOccurrence",
      "UnselectPreviousOccurrence",
      "SelectAllOccurrences" -> return caretAction(actionId, repeated = repeatedSelect)
      "EditorToggleColumnMode" -> {
        memory.sentMoves.clear()
        (actions.toggleColumnMode ?: return false)(lineColumns)
      }
      "EditorToggleInsertState" -> (actions.toggleInsertMode ?: return false)()
      "EditorTextStart" -> moveTo(0, false)
      "EditorTextStartWithSelection" -> moveTo(0, true)
      "EditorTextEnd" -> textEnd(extend = false)
      "EditorTextEndWithSelection" -> textEnd(extend = true)
      "\$Copy" -> copy()
      "\$SelectAll" -> select(file.text.length, 0)
      "Find" -> openFind(replace = false)
      "Replace" -> openFind(replace = file.editable && !readOnly)
      "FindNext" -> findNext(forward = true)
      "FindPrevious" -> findNext(forward = false)
      "FindWordAtCaret" -> findWordAtCaret(forward = true)
      "FindPrevWordAtCaret" -> findWordAtCaret(forward = false)
      "NextDiff" -> return actions.nextDifference(true)
      "PreviousDiff" -> return actions.nextDifference(false)
      else -> {
        if (readOnly) return false
        val editable = file.editable
        // Ideate's own versions of these know one caret; the backend's run at every caret.
        if (file.otherCarets.isNotEmpty() && actionId in ONE_CARET_ACTIONS) return false
        when (actionId) {
          "EditorEnter" -> if (editable) actions.key(EditorKey.ENTER)
          "EditorBackSpace" -> if (editable) actions.key(EditorKey.BACKSPACE)
          "EditorDelete" -> if (editable) actions.key(EditorKey.DELETE)
          // Delete to Word Start / End (DeleteToWordBoundaryHandler.java:37-60); the
          // InDifferentHumpsMode ids flip the camel flag (myNegateCamelMode).
          "EditorDeleteToWordStart" ->
            if (editable) actions.deleteToWord(actionId, true, editorShown.camelWords)
          "EditorDeleteToWordStartInDifferentHumpsMode" ->
            if (editable) actions.deleteToWord(actionId, true, !editorShown.camelWords)
          "EditorDeleteToWordEnd" ->
            if (editable) actions.deleteToWord(actionId, false, editorShown.camelWords)
          "EditorDeleteToWordEndInDifferentHumpsMode" ->
            if (editable) actions.deleteToWord(actionId, false, !editorShown.camelWords)
          // EditorDuplicate (DuplicateAction.java:46-81), only without a selection: IntelliJ
          // selects the copy, and the local edit path cannot set a selection; and a collapsed
          // fold touching the line widens it over folds (EditorUtil.java:590-640). Both go
          // to the backend.
          "EditorDuplicate" -> {
            if (
              latest.file.selectionStart != latest.file.selectionEnd ||
                duplicatedLine(file.text, caret, folds) == null
            )
              return false
            if (editable) actions.duplicateLine()
          }
          // EditorDeleteLine (DeleteLineAction.java:37-100): null means a collapsed fold
          // touches the line (EditorUtil.java:695-740) or a tab stands where a visual
          // column would expand, and the backend does those.
          "EditorDeleteLine" -> {
            if (
              deletedLines(
                file.text,
                caret,
                latest.file.selectionStart,
                latest.file.selectionEnd,
                folds,
              ) == null
            )
              return false
            if (editable) actions.deleteLine()
          }
          // EditorStartNewLine (StartNewLineAction.java:28-38): an edit, so it needs editable.
          "EditorStartNewLine" -> if (editable) actions.startNewLine()
          // EditorSplitLine (SplitLineAction.executeWriteAction): a selection goes to the
          // backend, whose Enter handler would delete it and whose caret markers we lack.
          "EditorSplitLine" -> {
            if (latest.file.selectionStart != latest.file.selectionEnd) return false
            if (editable) actions.splitLine()
          }
          "\$Cut" -> if (editable) cut()
          "\$Paste" -> if (editable) paste()
          "EditorPasteSimple" -> if (editable) pasteSimple()
          "\$Undo" -> if (editable) actions.undo()
          "\$Redo" -> if (editable) actions.redo()
          "CodeCompletion" -> if (editable) actions.complete()
          else -> return false
        }
      }
    }
    return true
  }

  val keyContext =
    object : KeyContext {
      override val editableText = file.editable && !readOnly

      override fun perform(actionId: String) = performEditorAction(actionId)

      // The console has no backend editor to run actions in.
      override fun runOnBackend(actionIds: List<String>, answered: (enabled: Boolean) -> Boolean) {
        if (readOnly) answered(false) else actions.runAction(actionIds, answered)
      }
    }

  /**
   * What Escape and Android's Back close first: the hints over the editor, which leave it the
   * focus. ParameterInfoController closes its hint on Escape after the lookup's own Escape.
   */
  val hoverPopupOpen =
    hover.hoverShown?.problems?.isNotEmpty() == true || hoverDocumentation != null
  val closeHint: (() -> Unit)? =
    when {
      hoverPopupOpen -> {
        { hover.closePopup(actions) }
      }
      hover.changePopup != null -> {
        { hover.changePopup = null }
      }
      usages != null && latest.usagesSearch.text != null -> latest.usagesSearch::close
      usages != null -> {
        { actions.usagesKey(LookupKey.CANCEL) }
      }
      // Before the completion list, which the documentation of a suggestion covers.
      memory.hasUnfocusedPopup -> caretPopup?.onDismiss
      lookup?.isShown == true -> {
        { actions.lookupKey(LookupKey.CANCEL) }
      }
      parameterInfo != null -> actions.closeParameterInfo
      caretBalloon?.onEscape != null -> caretBalloon.onEscape
      else -> null
    }
  LocalBackHandler.current(closeHint != null) { closeHint?.invoke() }

  fun onKey(event: KeyEvent): Boolean {
    val key = event.key
    // Android sends the key first, then calls the handler above: a hint the key closed would leave
    // the handler nothing, and Back would go on to the window.
    if (key == Key.Back) return false
    // Typing on in a read-only file shows it again.
    if (key !in MODIFIER_KEYS) {
      closeReadOnlyHint?.invoke()
      caretBalloon?.onKey?.invoke()
      hover.hintTooltip = null
      inlineValues.quick.closeTip()
      hover.closePopup(actions)
      if (key == Key.Escape && hoverPopupOpen) return true
    }
    // LookupActionHandler.doExecute: a list that isn't shown closes, and the key does what it does
    // without one.
    if (lookup?.isShown == false && key in LOOKUP_KEYS) actions.lookupKey(LookupKey.CANCEL)
    if (key == Key.Escape && closeHint != null) {
      closeHint()
      return true
    }
    // A shortcut goes on to the window's root, which runs it without the editor's context.
    if (usagesKeys != null) return usagesKeys.key(event)
    if (lookup?.isShown == true) {
      when (key) {
        Key.DirectionUp -> {
          actions.lookupKey(LookupKey.UP)
          return true
        }
        Key.DirectionDown -> {
          actions.lookupKey(LookupKey.DOWN)
          return true
        }
        Key.Enter,
        Key.Tab -> {
          actions.lookupKey(LookupKey.ACCEPT)
          return true
        }
      }
    }
    return KeymapDispatcher.dispatch(event, keyContext) || typeCharacter(event)
  }
  // The mouse handlers outlive a composition.
  latest.mouseContext = keyContext

  /** The hint under [position] and the px from its left edge; null at once in a row without. */
  fun hintAt(position: Offset): Pair<PlacedHint, Float>? {
    if (position.x < latest.metrics.gutterWidth) return null
    val item =
      listState.layoutInfo.visibleItemsInfo.firstOrNull {
        // The line is at the bottom of its item, under a logpoint's gap.
        position.y >= it.offset + it.size - latest.metrics.lineHeight &&
          position.y < it.offset + it.size
      } ?: return null
    val hints = latest.hints[item.index] ?: return null
    val x = position.x - latest.metrics.gutterWidth + scroll.x - wrapIndent(item.index)
    return hints.hintAt(x, columnsOf(item.index))
  }

  /** Whether [position] is on a line's characters, not in the empty space after or below them. */
  fun overText(position: Offset): Boolean {
    val item =
      listState.layoutInfo.visibleItemsInfo.firstOrNull {
        position.y >= it.offset && position.y < it.offset + it.size
      } ?: return false
    // EditorUtil.isPointOverText.
    if (hintAt(position) != null) return false
    val column = columnAt(item.index, position.x)
    return column >= 0 && column < latest.visual.text(item.index, latest.file.text).length
  }

  /**
   * The gutter icon under [position] and the top-right corner of its line's icon cell (px), where
   * its tooltip goes: the icon itself, not the gap after it. With [breakpoint] only a breakpoint's,
   * else any but that.
   */
  fun gutterIconHit(position: Offset, breakpoint: Boolean = false): Pair<GutterIcon, Offset>? {
    if (!showGutter) return null
    val item =
      listState.layoutInfo.visibleItemsInfo.firstOrNull {
        position.y >= it.offset && position.y < it.offset + it.size
      } ?: return null
    val icons = latest.gutterIcons[item.index] ?: return null
    val lefts = latest.metrics.iconLefts(icons, density.density).map { it / density.density }
    val index =
      GutterIcons.iconIndexAt(
        lefts.map { it.roundToInt() },
        latest.metrics.gutterScale.iconWidth,
        position.x / density.density,
      ) ?: return null
    if ((icons[index].id == BREAKPOINT_ICON) != breakpoint) return null
    return icons[index] to
      Offset(
        (lefts[index] + latest.metrics.gutterScale.iconWidth + 4) * density.density,
        item.offset.toFloat(),
      )
  }

  fun gutterIconAt(position: Offset): GutterIcon? = gutterIconHit(position)?.first

  /** The text annotation under [position] and the top-right corner of its cell (px). */
  fun annotationHit(position: Offset): Pair<LineAnnotation, Offset>? {
    if (!showGutter) return null
    val columns = latest.metrics.annotationColumns
    val column = columns.columnAt(position.x) ?: return null
    val item =
      listState.layoutInfo.visibleItemsInfo.firstOrNull {
        position.y >= it.offset && position.y < it.offset + it.size
      } ?: return null
    val annotation =
      latest.annotationsByLine[latest.visual.lineOfRow(item.index)]?.getOrNull(column)
        ?: return null
    return annotation to
      Offset(columns.lefts[column] + columns.widths[column], item.offset.toFloat())
  }

  fun rowAt(position: Offset) =
    listState.layoutInfo.visibleItemsInfo
      .firstOrNull { position.y >= it.offset && position.y < it.offset + it.size }
      ?.index

  /** The region whose fold anchor is under [position]: the folding column of its start row. */
  fun foldAnchorAt(position: Offset): FoldRegion? {
    if (!showGutter) return null
    val scale = latest.metrics.gutterScale
    val left = latest.metrics.gutterWidth - scale.foldingFromRight * density.density
    if (
      position.x < left ||
        position.x >= left + scale.foldingAreaWidth(outlineShown = true) * density.density
    )
      return null
    val row = rowAt(position) ?: return null
    return latest.foldAnchors[latest.visual.lineOfRow(row)]?.takeIf {
      latest.visual.visualRowOf(it.start) == row
    }
  }

  /** The collapsed region whose placeholder is under [position]. */
  fun placeholderAt(position: Offset): FoldRegion? {
    val row = rowAt(position) ?: return null
    val column = columnAt(row, position.x)
    if (column < 0) return null
    return latest.visual.placeholderAt(row, column.toInt())
  }

  /**
   * The change marker under [position]: in the marker column (IntelliJ's `isInsideMarkerArea`, the
   * gutter's last 8 + 1 before its edge, 8 with the font) and `isBlockUnderY`.
   */
  fun changeAt(position: Offset): ChangeLines? {
    if (!showGutter || latest.changeRanges.isEmpty()) return null
    val scale = latest.metrics.gutterScale
    val areaLeft = latest.metrics.gutterWidth - scale.changesAreaFromRight * density.density
    if (position.x <= areaLeft || position.x > areaLeft + scale.changesArea * density.density)
      return null
    val first = listState.layoutInfo.visibleItemsInfo.firstOrNull() ?: return null
    // The ranges are in visual rows (VisualLines.rowRange).
    val y = latest.mapper.scrollY(first.index, -first.offset) + position.y
    return ChangeMarkers.at(latest.changeRanges, y, latest.mapper)
  }

  /**
   * The line marker under [position]: between the line numbers' and the icons' left edge, as wide
   * as the room for it (`EditorGutterComponentImpl.getActiveRendererByMouseEvent`).
   */
  fun gutterFillAt(position: Offset): GutterFill? {
    if (!showGutter) return null
    val left = latest.metrics.iconAreaLeft - latest.metrics.gutterScale.fillArea * density.density
    if (position.x <= left || position.x >= latest.metrics.iconAreaLeft) return null
    return latest.gutterFills[rowAt(position) ?: return null]
  }

  fun rightClickAt(position: Offset): GutterIcons.RightClick =
    GutterIcons.rightClickMenu(
      gutterIconAt(position),
      showGutter && position.x < latest.metrics.gutterWidth,
    )

  /** Whether [position] is in the line numbers column and not on an icon there. */
  fun overLineNumbers(position: Offset): Boolean =
    showGutter &&
      position.x >= latest.metrics.annotationColumns.numbersLeft &&
      position.x < latest.metrics.lineNumbersRight &&
      gutterIconAt(position) == null

  /**
   * Whether a breakpoint click at [position] is possible: the main editor's line numbers, or its
   * icons area off any icon ([GutterArea]).
   */
  fun breakpointAreaAt(position: Offset): GutterArea =
    when {
      kind != EditorKind.MAIN_EDITOR || !showGutter || gutterIconAt(position) != null ->
        GutterArea.OTHER
      else ->
        Breakpoints.areaAt(
          position.x,
          latest.metrics.annotationColumns.numbersLeft,
          latest.metrics.lineNumbersRight,
          latest.metrics.iconAreaLeft,
          latest.metrics.iconAreaLeft + latest.metrics.iconsAreaWidth * density.density,
        )
    }

  /**
   * [breakpointAreaAt] for a click or the hover icon: not the line numbers when breakpoints aren't
   * over them (`FrontendXLineBreakpointVisualizationManager.isInsideClickableGutterArea`).
   */
  fun breakpointPressAreaAt(position: Offset): GutterArea =
    breakpointAreaAt(position).takeIf {
      it != GutterArea.LINE_NUMBERS || latest.metrics.breakpointsOverNumbers
    } ?: GutterArea.OTHER

  /**
   * The line (or the place between two lines) under [position] for breakpoints, with the pointer's
   * [modifiers] ([Breakpoints.spotAt]); null off the rows.
   */
  fun breakpointSpotAt(
    position: Offset,
    modifiers: PointerKeyboardModifiers?,
    onLine: Boolean = false,
  ): BreakpointSpot? {
    val visible = listState.layoutInfo.visibleItemsInfo
    fun rowAt(y: Float) = visible.firstOrNull { y >= it.offset && y < it.offset + it.size }
    val item = rowAt(position.y) ?: return null
    val line = latest.visual.lineOfRow(item.index)
    val textTop = item.offset + (latest.rowGaps[item.index] ?: 0)
    val below = rowAt(position.y + latest.metrics.lineHeight)
    val shift = modifiers?.isShiftPressed == true
    val onlyShift = modifiers?.isOnlyShift == true
    return Breakpoints.spotAt(
      y = position.y - textTop,
      line = line,
      lineCount = latest.lines.count,
      lineHeight = latest.metrics.lineHeight,
      ascent = latest.metrics.baseline,
      extraSpaceBelow = below?.let { latest.rowGaps[it.index] }?.toFloat() ?: 0f,
      onlyShift = onlyShift,
      onLineModifier =
        onLine ||
          if (IS_MAC) modifiers?.isMetaPressed == true else modifiers?.isCtrlPressed == true,
      interLineAvailable = { it !in latest.interLineLines },
    )
  }

  /** [position] in the editor (px) as a point in the window (dp). */
  fun windowPoint(position: Offset): IntOffset =
    ((press.editorOrigin + position) / density.density).let {
      IntOffset(it.x.roundToInt(), it.y.roundToInt())
    }

  /** The place of a caret at [position], as a click there puts it. */
  fun placeAt(position: Offset): CaretMove {
    val visible = listState.layoutInfo.visibleItemsInfo
    val item = visible.firstOrNull { position.y >= it.offset && position.y < it.offset + it.size }
    val line = item?.index ?: if (position.y < 0) 0 else latest.visual.rowCount - 1
    val column = columnAt(line, position.x).roundToInt().coerceAtLeast(0)
    val offset = latest.visual.offsetAt(line, column)
    if (System.getenv("CLIENT_EDIT_DEBUG") != null)
      println(
        "[edit] pointer $position -> line ${line + 1} column $column offset $offset (first visible item offset ${visible.firstOrNull()?.offset})",
      )
    val textX = position.x - latest.metrics.gutterWidth + scroll.x
    return CaretMove(
      offset,
      beforeWrap = latest.visual.isBeforeWrap(line, offset),
      hintsPassed = hintsPassedAt(line, latest.visual.columnOf(line, offset), textX),
    )
  }

  fun offsetAt(position: Offset): Int = placeAt(position).offset

  fun isOverText(position: Offset): Boolean =
    position.x >= latest.metrics.gutterWidth &&
      position.x < listState.layoutInfo.viewportSize.width &&
      position.y >= 0 &&
      position.y < listState.layoutInfo.viewportSize.height

  /** The top left corner of a caret put at [position], in the editor in px. */
  fun caretCornerAt(position: Offset): Offset? {
    val place = placeAt(position)
    val row = latest.visual.visualRowOf(place.offset)
    val item = listState.layoutInfo.visibleItemsInfo.firstOrNull { it.index == row } ?: return null
    return Offset(
      latest.metrics.gutterWidth - scroll.x +
        caretX(row, latest.visual.columnOf(row, place.offset), place.hintsPassed),
      item.offset + (latest.rowGaps[row] ?: 0) + latest.metrics.caretTop,
    )
  }

  /**
   * The line and column under [position], also past the line's end (`EditorImpl.getTargetPosition`
   * without `trimToLineWidth`).
   */
  fun linePlaceAt(position: Offset): LinePlace {
    val caret = placeAt(position)
    val place = linePlaceOf(caret.offset)
    val row = latest.visual.visualRowOf(caret.offset, caret.beforeWrap)
    // The room behind a row that goes on in the next one is no place of its own.
    if (caret.offset != latest.visual.row(row).end || caret.beforeWrap) return place
    val past = columnAt(row, position.x).roundToInt() - latest.visual.row(row).length
    return place.copy(column = place.column + maxOf(0, past))
  }

  /** [placeAt] for a click, which in column selection mode can be behind the line's end. */
  fun clickedPlaceAt(position: Offset): CaretMove {
    val place = placeAt(position)
    if (!latest.file.columnMode) return place
    return place.copy(past = linePlaceAt(position).column - linePlaceOf(place.offset).column)
  }

  /**
   * A click with Shift extends the selection; in column selection mode the rectangle
   * (`EditorImpl.processMousePressed`, its `oldBlockStart`).
   */
  fun extendTo(position: Offset) {
    val placeCarets = latest.actions.placeCarets
    if (latest.file.columnMode && placeCarets != null) {
      memory.sentMoves.clear()
      placeCarets(
        rectangle(anchorPlace(latest.file.carets.first()), linePlaceAt(position)),
        latest.file,
      )
    } else moveTo(placeAt(position), selectionAnchor())
  }

  /**
   * A left click on a hint (`DefaultInlayInteractionHandler.handleLeftClick`): opens or closes the
   * list there, or with ⌘ (Ctrl) runs the action. True when it ran one.
   */
  fun clickHint(position: Offset): Boolean {
    val (placed, x) = hintAt(position) ?: return false
    val part = placed.partAt(x, density.density) ?: return false
    part.list?.let { list ->
      val switched = switchedLists[placed.id].orEmpty()
      switchedLists[placed.id] = if (list in switched) switched - list else switched + list
    }
    if (part.action == null || !press.controlPress) return false
    latest.actions.hintClicked(placed.hint, placed.id, part.action, windowPoint(position))
    return true
  }

  /**
   * `IdeMouseEventDispatcher`: moves the caret to [position] and runs the active keymap's action
   * for the click just made there. False without an enabled one, and the click goes on as usual.
   */
  fun runMouseShortcut(position: Offset): Boolean {
    val stroke = press.mousePresses.stroke ?: return false
    if (position.x < latest.metrics.gutterWidth) return false
    val place = placeAt(position)
    if (
      "EditorAddOrRemoveCaret" in KeymapShortcuts.mouseActionIds(stroke) &&
        caretAction("EditorAddOrRemoveCaret", place.offset)
    ) {
      memory.keptColumns.adding(place, latest.file.carets)
      focus.focusRequester.requestFocus()
      return true
    }
    val placeCarets = latest.actions.placeCarets
    if (
      "EditorCreateRectangularSelection" in KeymapShortcuts.mouseActionIds(stroke) &&
        placeCarets != null
    ) {
      memory.sentMoves.clear()
      placeCarets(
        rectangle(anchorPlace(latest.file.carets.first()), linePlaceAt(position)),
        latest.file,
      )
      focus.focusRequester.requestFocus()
      return true
    }
    if (KeymapDispatcher.mouseActionIds(stroke).isEmpty()) return false
    focus.focusRequester.requestFocus()
    clickTo(place)
    return KeymapDispatcher.dispatch(stroke, latest.mouseContext)
  }

  /** The mouse at [position] gives this editor the focus (`EditorImpl.MyMouseAdapter`). */
  fun isOnSelection(position: Offset): Boolean {
    val offset = offsetAt(position)
    return position.x >= latest.metrics.gutterWidth &&
      latest.file.carets.any { it.hasSelection && offset in it.selectionStart..it.selectionEnd }
  }

  fun focusAt(position: Offset) {
    focus.textClicked =
      latest.unifiedLineNumbers?.let { it.right(latest.lines.lineOf(offsetAt(position))) != null }
        ?: true
    focus.focusRequester.requestFocus()
  }

  /**
   * The drags of the keymap that make several carets (`EditorImpl.processMouseDragged`, its
   * multiCaretSelection): a rectangle, one more rectangle beside the carets there are, or one more
   * caret with its selection. In column selection mode every drag selects a rectangle, except the
   * one after a press that added a caret. The result is called for each move with the keys held
   * then, which can change during the drag; false when they are for none of these.
   */
  fun caretsDrag(down: Offset): (position: Offset, modifiers: Int) -> Boolean {
    val placeCarets = latest.actions.placeCarets
    val button = press.mousePresses.stroke?.button
    if (placeCarets == null || button == null || down.x < latest.metrics.gutterWidth) {
      return { _, _ -> false }
    }
    fun idsWith(modifiers: Int) = KeymapShortcuts.mouseActionIds(MouseStroke(button, modifiers, 1))
    fun adds(ids: Collection<String>) =
      "EditorAddOrRemoveCaret" in ids || "EditorAddRectangularSelectionOnMouseDrag" in ids
    val pressedOffset = offsetAt(down)
    val pressedText = latest.file.text
    fun placeNow(offset: Int) = movedPlace(pressedText, latest.file.text, offset)
    val pressModifiers = checkNotNull(press.mousePresses.stroke).modifiers
    val before =
      if (adds(idsWith(pressModifiers)))
        latest.file.carets.map { CaretPlace(it.offset, it.anchor, it.past, it.anchorPast) }
      else emptyList()
    val columnMode = latest.file.columnMode && button != RIGHT_BUTTON && before.isEmpty()
    val clicked = linePlaceAt(down)
    val pressed =
      if (columnMode && pressModifiers == KeyStrokeText.SHIFT)
        anchorPlace(latest.file.carets.first())
      else clicked
    var last = clicked
    return { position, modifiers ->
      val ids = idsWith(modifiers)
      val replaces = columnMode || "EditorCreateRectangularSelectionOnMouseDrag" in ids
      val target = linePlaceAt(position)
      // A drag after the press on a caret, which takes that one away, is ignored.
      val ignored = !replaces && before.any { it.offset == pressedOffset }
      if ((replaces || adds(ids)) && !ignored && target != last) {
        if (last == clicked) focus.focusRequester.requestFocus()
        memory.sentMoves.clear()
        placeCarets(
          before.map { it.copy(offset = placeNow(it.offset), anchor = placeNow(it.anchor)) } +
            if (replaces || "EditorAddRectangularSelectionOnMouseDrag" in ids)
              rectangle(pressed, target)
            else listOf(CaretPlace(offsetAt(position), placeNow(pressedOffset))),
          latest.file,
        )
      }
      last = target
      replaces || adds(ids)
    }
  }

  /**
   * The link of the text under [position] that a plain click follows; of several the shortest, then
   * the leftmost (`EditorHyperlinkSupport.findLinkAt`, `choosePreferredLink`), then the one on top.
   */
  fun textLinkAt(position: Offset): Highlight? {
    if (
      latest.actions.followLink == null ||
        position.x < latest.metrics.gutterWidth ||
        !overText(position)
    )
      return null
    val offset = offsetAt(position)
    return latest.file.highlights
      .touching(offset, offset)
      .asReversed()
      .filter { it.link && offset >= it.start && offset < it.end }
      .minWithOrNull(compareBy({ it.end - it.start }, { it.start }))
  }

  /**
   * A left click at [position] with [modifiers]: adds or removes the breakpoint of its line, or
   * between the lines (FrontendXLineBreakpointVisualizationManager.mouseClicked's
   * `yToLogicalLineWithInterLineDetection`). With [onLine] always its line: a finger can't hover,
   * so nothing would show it that it is between two (D41).
   */
  fun breakpointClickAt(
    position: Offset,
    modifiers: PointerKeyboardModifiers? = null,
    onLine: Boolean = false,
  ) {
    val line = latest.lines.lineOf(offsetAt(position))
    val area = breakpointPressAreaAt(position)
    val spot = breakpointSpotAt(position, modifiers, onLine)
    val existing = latest.breakpoints[line]
    // A logpoint's icon on its block inlay: a click on it removes it, as on any breakpoint icon.
    val onLogpointIcon = spot == null && existing != null && existing.placement == "INTER_LINE"
    latest.actions.breakpointClick(
      if (spot == null && !onLogpointIcon) BreakpointClick.None
      else
        Breakpoints.click(
          area,
          spot?.line ?: line,
          when {
            spot == null -> existing
            spot.betweenLines -> null
            else -> Breakpoints.onLineAt(spot.line, latest.breakpointList)
          },
          betweenLines = spot?.betweenLines == true,
          shift = modifiers?.isShiftPressed == true,
          alt = modifiers?.isAltPressed == true,
        ),
      latest.file,
    )
  }

  // IntelliJ's editor context menu (EditorPopupMenu), what Ideate can do enabled, the rest greyed
  // out (docs/intellij-look.md, section 13). Shortcuts are the active keymap's.
  fun keymapShortcut(actionId: String) = ActionMenus.shortcutText(actionId)

  fun columnModeItem() =
    MenuItem(
      IdeateBundle.message("editor.menu.column.selection"),
      keymapShortcut("EditorToggleColumnMode"),
      checked = latest.file.columnMode,
    ) {
      performEditorAction("EditorToggleColumnMode")
    }

  fun menu(): List<MenuEntry> {
    val current = latest.file
    val hasSelection = current.selectionStart != current.selectionEnd
    if (readOnly)
      return listOf(
        MenuItem(
          IdeateBundle.message("editor.menu.copy"),
          keymapShortcut("\$Copy"),
          enabled = hasSelection,
          iconPath = "expui/general/copy.svg",
          onClick = ::copy,
        ),
      )
    val cut =
      MenuItem(
        IdeateBundle.message("editor.menu.cut"),
        keymapShortcut("\$Cut"),
        enabled = current.editable,
        iconPath = "expui/general/cut.svg",
        onClick = ::cut,
      )
    val copy =
      MenuItem(
        IdeateBundle.message("editor.menu.copy"),
        keymapShortcut("\$Copy"),
        iconPath = "expui/general/copy.svg",
        onClick = ::copy,
      )
    val paste =
      MenuItem(
        IdeateBundle.message("editor.menu.paste"),
        keymapShortcut("\$Paste"),
        enabled = current.editable,
        iconPath = "expui/general/paste.svg",
        onClick = ::paste,
      )
    if (isBesideTabs) return listOf(cut, copy, paste)
    return listOf(
      MenuItem(
        IdeateBundle.message("editor.menu.show.context.actions"),
        keymapShortcut("ShowIntentionActions"),
        iconPath = "expui/codeInsight/intentionBulb.svg",
      ) {
        actions.runAction(listOf("ShowIntentionActions")) { true }
      },
      SubMenu(
        IdeateBundle.message("editor.menu.copy.paste.special"),
        listOf(
          MenuItem(IdeateBundle.message("editor.copy.absolute.path"), keymapShortcut("CopyPaths")) {
            clipboard.setText(AnnotatedString(current.path))
          },
          MenuItem(IdeateBundle.message("editor.copy.file.name")) {
            clipboard.setText(AnnotatedString(current.name))
          },
          MenuItem(
            IdeateBundle.message("editor.menu.copy.reference"),
            keymapShortcut("CopyReference"),
            enabled = false,
          ),
          MenuSeparator,
          MenuItem(IdeateBundle.message("editor.menu.copy.plain.text"), enabled = hasSelection) {
            copy()
          },
          MenuItem(IdeateBundle.message("editor.menu.copy.rich.text"), enabled = false),
          MenuSeparator,
          MenuItem(
            IdeateBundle.message("editor.menu.paste.from.history"),
            keymapShortcut("PasteMultiple"),
            enabled = false,
          ),
          MenuItem(
            IdeateBundle.message("editor.menu.paste.plain.text"),
            keymapShortcut("EditorPasteSimple"),
            enabled = current.editable,
            onClick = ::pasteSimple,
          ),
        ),
      ),
      cut,
      copy,
      paste,
      columnModeItem(),
      MenuSeparator,
      MenuItem(
        IdeateBundle.message("editor.menu.find.usages"),
        keymapShortcut("FindUsages"),
        enabled = false,
      ),
      SubMenu(IdeateBundle.message("editor.menu.go.to"), emptyList(), enabled = false),
      SubMenu(IdeateBundle.message("editor.menu.folding"), emptyList(), enabled = false),
      SubMenu(IdeateBundle.message("editor.menu.refactor"), emptyList(), enabled = false),
      MenuItem(
        IdeateBundle.message("editor.menu.generate"),
        keymapShortcut("Generate"),
        enabled = false,
      ),
      MenuSeparator,
      MenuItem(
        IdeateBundle.message("editor.menu.run"),
        keymapShortcut("RunClass"),
        enabled = false,
        iconPath = "expui/run/run.svg",
      ),
      MenuItem(
        IdeateBundle.message("editor.menu.debug"),
        keymapShortcut("DebugClass"),
        enabled = false,
        iconPath = "expui/run/debug.svg",
      ),
      SubMenu(IdeateBundle.message("editor.menu.more.run.debug"), emptyList(), enabled = false),
      MenuSeparator,
      SubMenu(IdeateBundle.message("editor.open.in"), emptyList(), enabled = false),
      SubMenu(IdeateBundle.message("editor.menu.local.history"), emptyList(), enabled = false),
      SubMenu(IdeateBundle.message("editor.menu.git"), emptyList(), enabled = false),
      MenuSeparator,
      MenuItem(IdeateBundle.message("editor.menu.compare.clipboard"), enabled = false),
    )
  }

  /**
   * The backend's items, with its Cut, Copy and Paste replaced by Ideate's own: those go through
   * the system clipboard and the clipboard sync (docs/edit-protocol.md, "Paste and the clipboard").
   * Without [hadFocus] those three stay the backend's.
   */
  fun withLocalClipboard(
    entries: List<MenuEntry>,
    hadFocus: Boolean = true,
  ): List<MenuEntry> = entries.map { entry ->
    when (entry) {
      is MenuItem ->
        if (!hadFocus && entry.id in CLIPBOARD_ACTIONS) entry
        else
          when (entry.id) {
            "\$Cut",
            "EditorCut" -> entry.copy(enabled = latest.file.editable, onClick = ::cut)
            "\$Copy",
            "EditorCopy" -> entry.copy(enabled = true, onClick = ::copy)
            "\$Paste",
            "EditorPaste" -> entry.copy(enabled = latest.file.editable, onClick = ::paste)
            "EditorPasteSimple" ->
              entry.copy(enabled = latest.file.editable, onClick = ::pasteSimple)
            // In JetBrains Client a frontend action; the backend would switch its own setting.
            "ToggleScrollToResultsDuringTypingAction" ->
              scrollToResultsItem(actions.saveScrollToResults)
            // The main menu's rows ([MainMenuClientItems]).
            null ->
              when (entry.label) {
                columnModeItem().label -> columnModeItem()
                IdeateBundle.message("find.in.selection") ->
                  if (find.open) inSelectionItem(find, ::toggleInSelection) else entry
                else -> entry
              }
            else -> entry
          }
      is SubMenu -> entry.copy(entries = withLocalClipboard(entry.entries, hadFocus))
      MenuSeparator,
      is MenuHeading -> entry
    }
  }

  /**
   * The backend leaves Column Selection Mode out, as `ToggleColumnModeAction` is a frontend action.
   * `EditorPopupMenu` has it below Copy / Paste Special.
   */
  fun withColumnMode(entries: List<MenuEntry>): List<MenuEntry> {
    val above = entries.indexOfFirst { it is SubMenu && it.id == "Copy.Paste.Special" }
    return if (above < 0) entries
    else entries.take(above + 1) + columnModeItem() + entries.drop(above + 1)
  }

  /** The backend leaves out the frontend actions of Folding too, e.g. Expand All. */
  fun withFolding(entries: List<MenuEntry>): List<MenuEntry> = entries.map {
    if (it is SubMenu && it.id == MainMenuClientItems.FOLDING_GROUP)
      MainMenuClientItems.withFoldingRows(it) { actionId -> performEditorAction(actionId) }
    else it
  }

  latest.localClipboard = ::withLocalClipboard
  // Not `::performEditorAction`: such references are equal whatever they captured, so the state
  // would keep the first one, with the first text.
  latest.perform = { performEditorAction(it) }
  actions.inputOrder?.let { WaitingKeys(it, latest, file.changes) }
  if (shownEditor != null)
    DisposableEffect(shownEditor) {
      shownEditor.menu = { entries, hadFocus -> latest.localClipboard(entries, hadFocus) }
      shownEditor.perform = { actionId -> latest.perform(actionId) }
      onDispose {
        shownEditor.menu = null
        shownEditor.perform = null
      }
    }

  // IntelliJ's console color key; schemes without it use the editor's background.
  val background =
    background
      ?: if (isConsole) scheme.color("CONSOLE_BACKGROUND_KEY") ?: scheme.background
      else scheme.background

  // Search again 100 ms after the query or a toggle changes (selecting the first match from where
  // the search started) and after the document changes (keeping the selection).
  val scopeKeys =
    if (find.options.context == SearchContext.ANYWHERE) null else file.comments to file.strings
  val scopeSelection = if (find.inSelection) selectionLow until selectionHigh else null
  LaunchedEffect(find, find.open, find.options, file.text, scopeKeys, scopeSelection) {
    if (!find.open) return@LaunchedEffect
    find.startSelection =
      find.startSelection?.let {
        movedRanges(setOf(it), find.excludedIn, latest.file.text).singleOrNull()
      }
    find.excluded = movedRanges(find.excluded, find.excludedIn, latest.file.text)
    find.excludedIn = latest.file.text
    // At once after ⌘F and Replace, which select a match.
    if (find.searched != null) delay(100)
    val options = find.options
    // Off the UI thread over the text as it is now; the rest stays on the UI thread. A tab or bar
    // closed meanwhile cancels this effect, and withContext then throws instead of returning.
    val searchedFile = latest.file
    val result = withContext(Dispatchers.Default) { findIn(searchedFile, find) }
    find.result = result
    find.resultIn = searchedFile.text
    if (options.query.isNotEmpty()) {
      lastFindOptions = options
      lastOccurrence = null
    }
    val ranges = (result as? FindResult.Matches)?.ranges.orEmpty()
    if (find.searched == options) {
      find.current = currentAfterSearch(ranges, find.current, latest.file.caret)
      return@LaunchedEffect
    }
    // Between a replacement and the selection put back round it there is no scope to search in.
    if (find.inSelection && selectionLow == selectionHigh) return@LaunchedEffect
    val show = scrollToResults || find.searched == null
    find.searched = options
    find.current = ranges.getOrNull(currentIndex(ranges, find.origin))
    if (show) find.current?.let(::showMatch)
  }
  // SearchResults.caretPositionChanged: a match the caret comes to is the current one.
  LaunchedEffect(find, file.caret) {
    if (file.carets.size == 1) matchAt(findMatches, file.caret)?.let { find.current = it }
  }

  // Esc in the find bar: the editor takes the focus back once the bar has left the layout (asked
  // while the focused field is still there, the request is lost).
  LaunchedEffect(focus.refocusAfterFind) {
    if (focus.refocusAfterFind > 0) focus.focusRequester.requestFocus()
  }

  OwnMethodColumn(modifier) {
    if (find.open)
      FindBar(
        find,
        matchCount = findMatches.size,
        currentMatch = currentMatch,
        onStep = ::findStep,
        onClose = {
          find.open = false
          focus.refocusAfterFind++
        },
        modifier = Modifier.onFocusChanged { focus.inFindBar = it.hasFocus },
        replace =
          if (file.editable && !readOnly)
            ReplaceActions(::replaceCurrent, ::replaceEvery, ::excludeCurrent)
          else null,
        onToggleInSelection = ::toggleInSelection,
        onScrollToResults = actions.saveScrollToResults,
        onSelectAll = actions.selectRanges?.let { select -> { selectAllMatches(select) } },
        onOpenInWindow = actions.openInFindWindow?.let { open -> { open(find.options) } },
        noSelection = find.inSelection && selectionLow == selectionHigh,
        manyLinesSelected =
          file.text.indexOf('\n', selectionLow).let { it in selectionLow until selectionHigh },
      )
    focus.replaceError?.let { message ->
      val ok = DialogAction(IdeateBundle.message("dialog.ok")) { focus.replaceError = null }
      MessageDialog(
        title = IdeateBundle.message("find.replace.error"),
        message = message,
        kind = MessageKind.ERROR,
        actions = listOf(ok),
        onCancel = { focus.replaceError = null },
        focused = ok,
      )
    }
    ExactTouchBox(Modifier.weight(1f)) {
      ContextMenuArea(
        entries = {
          if (backendMenu == null) menu()
          else
            backendMenu()?.let { withLocalClipboard(it) }?.let(::withColumnMode)?.let(::withFolding)
        },
        modifier =
          Modifier.fillMaxSize()
            .onSizeChanged {
              viewport = it
              places?.viewport = it
            }
            .onGloballyPositioned {
              press.editorOrigin = it.positionInWindow()
              place.top = press.editorOrigin.y
            },
        // In the gutter the menu (an icon's group or IntelliJ's gutter menu) shows at
        // gutterMenuAnchor, at the press point also on touch; the editor's menu shows here.
        opensMenu = { position ->
          !visionBounds.contain(press.editorOrigin + position) &&
            rightClickAt(position) == GutterIcons.RightClick.EDITOR_MENU &&
            hintAt(position)?.first?.hint?.kind != InlineHint.Kind.DECLARATIVE
        },
        // Like IntelliJ: a right click outside the selection moves the caret there first.
        onOpen = onOpen@{ position, byTouch ->
            // The entry opens its own menu.
            if (visionBounds.contain(press.editorOrigin + position)) return@onOpen
            val icon = gutterIconAt(position)
            // The annotation column has its own menu (IntelliJ's ANNOTATIONS_AREA popup).
            if (metrics.annotationColumns.columnAt(position.x) != null) {
              actions.annotationMenu(windowPoint(position))
              return@onOpen
            }
            // A breakpoint's right-click action is its editor balloon
            // (EditBreakpointAction.ContextAction).
            if (
              breakpointPressAreaAt(position) == GutterArea.LINE_NUMBERS ||
                gutterIconHit(position, breakpoint = true) != null
            ) {
              latest.breakpoints[latest.lines.lineOf(offsetAt(position))]?.let {
                actions.editBreakpoint(it.id.toString())
                return@onOpen
              }
            }
            when (rightClickAt(position)) {
              GutterIcons.RightClick.ICON_ACTION ->
                GutterIcons.gutterClickAction(icon!!, rightButton = true)?.let {
                  actions.gutterAction(it, windowPoint(position))
                }
              GutterIcons.RightClick.ICON_MENU -> {
                actions.gutterMenu(GutterIcons.gutterActionId(GutterIcons.POPUP_GROUP, icon!!.id))
                press.gutterMenuAnchor = position
              }
              GutterIcons.RightClick.NOTHING -> {}
              GutterIcons.RightClick.GUTTER_MENU -> {
                actions.gutterAreaMenu(
                  breakpointAreaAt(position),
                  latest.lines.lineOf(offsetAt(position)),
                )
                press.gutterMenuAnchor = position
              }
              GutterIcons.RightClick.EDITOR_MENU -> {
                val place = clickedPlaceAt(position)
                val offset = place.offset
                val current = latest.file
                val start = minOf(current.selectionStart, current.selectionEnd)
                val end = maxOf(current.selectionStart, current.selectionEnd)
                if (start == end || offset !in start..end) clickTo(place)
                // The backend opens a declarative hint's own menu as a popup.
                val hint = hintAt(position)
                if (hint?.first?.hint?.kind == InlineHint.Kind.DECLARATIVE) {
                  val (placed, x) = hint
                  // A finger has no Cmd or Ctrl for [clickHint]. A part that opens a list has its
                  // tap.
                  val pressed = if (byTouch) placed.partAt(x, density.density) else null
                  val action = pressed?.takeIf { it.list == null }?.action
                  actions.hintMenu(placed.hint, placed.id, action, windowPoint(position))
                } else actions.openMenu()
              }
            }
            if (icon != null) {
              hover.tooltipHiddenFor = icon.id
              hover.gutterTooltip = null
            }
          },
      ) {
        press.gutterMenuAnchor?.let { anchor ->
          MenuAt(anchor, { backendMenu?.invoke() }, atAnchorOnPhone = true) {
            press.gutterMenuAnchor = null
          }
        }
        val breakpointBackground =
          remember(scheme) { scheme.style(listOf(listOf("BREAKPOINT_ATTRIBUTES"))).background }
        val caretRowShown = kind != EditorKind.EMBEDDED && kind != EditorKind.DEFINITION
        // Whether the rows show the caret's row at all.
        val caretInRows = !readOnly || isBesideTabs
        // DiffUtil turns the diff editors' caret row off.
        fun hasCaretBand(row: Int) =
          caretRowShown && kind != EditorKind.DIFF_SIDE && caretInRows && row == caretRow
        fun hintsPassed(row: Int): Map<Int, Int> =
          if (row !in marks.hintsByRow) emptyMap()
          else
            marks.caretsByRow[row]
              .orEmpty()
              .mapNotNull { caret ->
                memory.keptColumns.hintsPassed(caret)?.let {
                  visual.columnOf(row, caret.offset) to it
                }
              }
              .toMap()
        // EditorImpl.shouldUseNewSelection. Kept while nothing it is made of changes: a new one
        // lays the list out again, and a balloon at a row, which follows the layout, then draws the
        // editor again, for ever.
        val selectedRows =
          remember(
            marks,
            visual,
            lines,
            carets,
            metrics,
            wrapSignWidth,
            measurer,
            textStyle,
            tabSize,
            file.columnMode,
            Islands.isIslands,
          ) {
            if (!Islands.isIslands || file.columnMode || carets.none { it.hasSelection }) null
            else {
              // A row is asked for by its neighbours too, and a tab is enough to have it measured.
              val columns = HashMap<Int, RowColumns>()
              fun columnsAt(row: Int) = columns.getOrPut(row) { columnsOf(row) }
              fun hintsAt(row: Int) = marks.hintsByRow[row] ?: RowHints.NONE
              SelectedRows(
                carets,
                visual,
                // shortcut: a digit's width, IntelliJ takes the M's; when the font may be
                // proportional.
                metrics.charWidth,
                wrapSignWidth,
                caretX = { row, column ->
                  wrapIndent(row) +
                    columnsAt(row).x(column) +
                    hintsAt(row).caretShift(column, hintsPassed(row)[column])
                },
                textEnd = { row ->
                  val end = visual.row(row).length
                  wrapIndent(row) + columnsAt(row).x(end) + hintsAt(row).textShift(end)
                },
                hasGapAbove = { it in marks.rowGaps },
                // shortcut: a logpoint's box has no selection of its own; when it is asked for.
                visionEnd = { row ->
                  visionBounds.widthsAbove[row]
                    ?.takeIf {
                      marks.visions.entriesAbove(row).isNotEmpty() && row !in marks.logpointGaps
                    }
                    ?.let {
                      it + columnsAt(row).x(visionColumn(lines.text(visual.row(row).firstLine)))
                    }
                },
              )
            }
          }
        // By line, for the wrapped lines in the view: one long line can have 20,000 highlights, too
        // many for each of its rows to go through.
        val highlightsOfRows =
          remember(marks.highlightsByLine, visual) { HashMap<Int, List<List<Highlight>>>() }
        fun rowHighlights(row: Int): List<Highlight> {
          val visualRow = visual.row(row)
          val line = visualRow.firstLine
          fun ofLines() =
            if (visualRow.lastLine == line) marks.highlightsByLine[line]
            else marks.highlightsByLine.of(line..visualRow.lastLine)
          if (visualRow.wrap == null && !visualRow.endsWithWrap) return ofLines()
          val rows = visual.rowOfLine(line)..visual.lastRowOfLine(line)
          return highlightsOfRows
            .getOrPut(line) { splitByRow(ofLines(), visual, rows) }[row - rows.first]
        }
        /** Where the entries behind the text of [row] start, px from the text's left edge. */
        fun visionLeft(row: Int): Float {
          val end = visual.columnOf(row, visual.row(row).end)
          val hints = marks.hintsByRow[row] ?: RowHints.NONE
          val textEnd = wrapIndent(row) + columnsOf(row).x(end) + hints.textShift(end)
          return textEnd + metrics.charWidth + VISION_MARGIN * density.density
        }
        LazyColumn(
          state = listState,
          contentPadding = roomUnderText,
          modifier =
            Modifier.fillMaxSize()
              .touchPan(listState, scroll)
              .scrollable(scroll.scrollable, Orientation.Horizontal, reverseDirection = true)
              .background(Color(background))
              .drawWithContent {
                clipRect {
                  for (item in listState.layoutInfo.visibleItemsInfo) {
                    if (item.index >= visual.rowCount) continue
                    val visualRow = visual.row(item.index)
                    val breakpoint = marks.breakpointsByLine[visualRow.firstLine]
                    val isExecuted =
                      executionPoint != null &&
                        executionPoint.line in visualRow.firstLine..visualRow.lastLine
                    drawRowBackgrounds(
                      // The line is at the bottom of its item, under a logpoint's gap.
                      top = item.offset + item.size - metrics.lineHeight,
                      height = metrics.lineHeight,
                      highlights = rowHighlights(item.index),
                      caretRowColor =
                        if (hasCaretBand(item.index)) scheme.color("CARET_ROW_COLOR") else null,
                      // None for a disabled breakpoint or one that does not suspend.
                      breakpointColor =
                        executionStyle?.background?.takeIf { isExecuted }
                          ?: breakpointBackground.takeIf {
                            showGutter && breakpoint != null && Breakpoints.paintsLine(breakpoint)
                          },
                      gutterWidth = metrics.gutterWidth,
                      left = if (isMirrored) metrics.gutterWidth else 0f,
                      hasGutter = showGutter,
                      row = visualRow,
                    )
                  }
                }
                drawContent()
                // EditorPainter.paintPlaceholderText: one line, cut where the editor ends.
                if (hint != null && latest.file.text.isEmpty())
                  drawText(
                    measurer,
                    hint,
                    topLeft = Offset(metrics.gutterWidth, metrics.caretTop),
                    style = textStyle.copy(color = hintColor),
                    overflow = TextOverflow.Ellipsis,
                    maxLines = 1,
                  )
                if (isMirrored)
                  scale(scaleX = -1f, scaleY = 1f) {
                    drawErrorStripe(
                      errorStripe(size.height, ErrorStripe.MIN_MARK_HEIGHT.dp.toPx()).painted,
                    )
                  }
                if (!showGutter) return@drawWithContent
                // The gutter's border line, the editor's full height (New UI,
                // EditorGutterComponentImpl.paint): 1 px in the scheme's INDENT_GUIDE color at
                // getWhitespaceSeparatorOffset() = gutter width - 3, over the caret row.
                scheme.color("INDENT_GUIDE")?.let { separatorColor ->
                  val separatorX =
                    metrics.gutterWidth - GUTTER_BORDER_FROM_RIGHT.dp.toPx() + 0.5.dp.toPx()
                  drawLine(
                    Color(separatorColor),
                    Offset(separatorX, 0f),
                    Offset(separatorX, size.height),
                    strokeWidth = 1.dp.toPx(),
                  )
                }
                drawErrorStripe(
                  errorStripe(size.height, ErrorStripe.MIN_MARK_HEIGHT.dp.toPx()).painted,
                )
              }
              .focusRequester(focus.focusRequester)
              .onFocusChanged {
                focus.focused = it.hasFocus
                focus.focusInChild = it.hasFocus && !it.isFocused
              }
              // The main editor puts its own into the menu itself ([withLocalClipboard]).
              .then(
                if (shownEditor != null) Modifier
                else {
                  val isEditable = file.editable && !readOnly
                  Modifier.ownsClipboard(
                    cut = ::cut.takeIf { isEditable },
                    copy = ::copy,
                    paste = ::paste.takeIf { isEditable },
                  )
                },
              )
              // No keyboard on a phone where nothing can be typed.
              .then(
                if (isBesideTabs && (readOnly || !focus.textClicked)) Modifier
                else LocalEditorTextInput.current(usagesKeys ?: keyboardTarget),
              )
              .focusable()
              .onPreviewKeyEvent { event ->
                if (event.type == KeyEventType.KeyDown) inlineValues.runToCursor.hide()
                if (inlineValues.cancelsDrag(event)) return@onPreviewKeyEvent true
                if (focus.focusInChild) return@onPreviewKeyEvent false
                // Letting go of ⌘ (Ctrl) drops the underline, as in IntelliJ.
                if (event.type == KeyEventType.KeyUp && !showsLink(modifiersOf(event))) {
                  link = null
                  hover.hintLink = null
                }
                if (
                  event.type == KeyEventType.KeyUp && modifiersOf(event) and KeyStrokeText.ALT == 0
                )
                  inlineValues.quick.dropLink()
                event.type == KeyEventType.KeyDown && onKey(event)
              }
              .pointerHoverIcon(
                editorPointerIcon(
                  hand =
                    link != null ||
                      inlineValues.quick.link != null ||
                      hover.hintLink != null ||
                      press.overTextLink ||
                      inlineValues.hovered != null ||
                      press.overGutterIcon ||
                      hover.hoveredChange != null ||
                      hover.breakpointGhost != null,
                  overGutter = press.overGutter,
                ),
              )
              .pointerInput(file.path, textStyle, density, tabSize) {
                // ⌘ (Ctrl) held over a symbol: ask the backend for its range and underline it.
                // Starts
                // on
                // the next pointer move after the key goes down.
                awaitPointerEventScope {
                  var asked = -1
                  var ghostAsked: GhostAsk? = null
                  while (true) {
                    val event = awaitPointerEvent(PointerEventPass.Initial)
                    val change = event.changes.first()
                    press.overGutter = change.position.x < latest.metrics.gutterWidth
                    press.overTextLink =
                      event.type != PointerEventType.Exit && textLinkAt(change.position) != null
                    inlineValues.hover(event, listState, scroll, latest.metrics) {
                      if (it.x >= latest.metrics.gutterWidth && overText(it)) offsetAt(it) else null
                    }
                    if (kind == EditorKind.MAIN_EDITOR)
                      inlineValues.runToCursor.hover(
                        event,
                        listState,
                        latest.metrics.gutterWidth,
                        latest.metrics.charWidth,
                      ) {
                        latest.runToCursorPlace(it, latest.metrics, density.density, ::columnsOf)
                      }
                    hover.hoveredChange =
                      if (event.type == PointerEventType.Exit) null
                      else changeAt(change.position)?.marker?.id
                    val iconUnder = if (press.overGutter) gutterIconHit(change.position) else null
                    val annotationUnder =
                      if (press.overGutter && event.type != PointerEventType.Exit)
                        annotationHit(change.position)
                      else null
                    if (annotationUnder?.first != hover.hoveredAnnotation?.first) {
                      hover.hoveredAnnotation = annotationUnder
                    }
                    // TextAnnotationGutterProvider.getCursor: the hand (ThinClient's provider).
                    press.overGutterIcon =
                      iconUnder?.first?.let(GutterIcons::showsHand) == true ||
                        annotationUnder != null
                    hover.tooltipHiddenFor =
                      GutterIcons.tooltipHiddenAfterMove(
                        hover.tooltipHiddenFor,
                        iconUnder?.first?.id,
                      )
                    if (
                      (event.type == PointerEventType.Move ||
                        event.type == PointerEventType.Exit) &&
                        iconUnder?.first?.id != hover.hoveredGutterIcon?.first?.id
                    ) {
                      hover.hoveredGutterIcon = iconUnder
                    }
                    if (event.type == PointerEventType.Scroll) {
                      wheelStrokeOf(event)?.let {
                        KeymapDispatcher.dispatch(it, latest.mouseContext)
                      }
                    }
                    if (event.type == PointerEventType.Release && focus.pressedOnInactive)
                      stickyScroll.launch { focus.endPressOnInactive { latest.file.carets } }
                    // detectTapGestures below has the left button only.
                    if (
                      event.type == PointerEventType.Release &&
                        (press.mousePresses.stroke?.button ?: 1) in 2..3 &&
                        press.mousePresses.isClick(change.position, viewConfiguration)
                    ) {
                      // Else the window runs it a second time (`runsMouseShortcuts`).
                      if (runMouseShortcut(change.position)) change.consume()
                    }
                    if (event.type == PointerEventType.Press) {
                      val stroke = press.mousePresses.pressed(event, viewConfiguration)
                      memory.lastAction.id = null
                      hover.closePopup(latest.actions)
                      // A side button runs its action when pressed, the others when let go.
                      if (stroke != null && stroke.button > 3) {
                        change.consume()
                        KeymapDispatcher.dispatch(stroke, latest.mouseContext)
                        continue
                      }
                      press.fingerPress = change.type == PointerType.Touch
                      press.shiftPress = event.keyboardModifiers.isOnlyShift
                      press.controlPress = event.keyboardModifiers.runsHintAction
                      press.middlePress =
                        event.buttons.isTertiaryPressed ||
                          (event.buttons.isPrimaryPressed && event.keyboardModifiers.isAltPressed)
                      focus.pressedOnInactive =
                        change.type == PointerType.Mouse &&
                          !focus.isSelectionActive(windowInfo) &&
                          isOnSelection(change.position)
                      // The other buttons focus the editor too; the left one's click is below.
                      if (change.type == PointerType.Mouse && !event.buttons.isPrimaryPressed) {
                        focusAt(change.position)
                        // The menu can take the release.
                        if (focus.pressedOnInactive)
                          stickyScroll.launch { focus.endPressOnInactive { latest.file.carets } }
                      }
                    }
                    // Only moves and a real leave count: when a popup layer opens (this fragment
                    // itself), Compose sends an Exit and an Enter at a position the pointer is not
                    // at,
                    // and the fragment must not close because it appeared.
                    val leftEditor =
                      event.type == PointerEventType.Exit &&
                        (change.position.x !in 0f..size.width.toFloat() ||
                          change.position.y !in 0f..size.height.toFloat())
                    // A new spot under the pointer (a line, or between two lines), or other
                    // modifiers, drops the ghost and asks for the line's breakpoint types
                    // (BreakpointPromoterEditorListener.mouseMoved → XDebuggerLineChangeHandler);
                    // a late answer for another spot is dropped. The Exit a popup's opening sends
                    // is no move.
                    val modifiers = event.keyboardModifiers
                    val ghostAsk =
                      if (event.type == PointerEventType.Exit && !leftEditor) ghostAsked
                      else if (
                        change.type == PointerType.Mouse &&
                          !leftEditor &&
                          breakpointPressAreaAt(change.position) == GutterArea.LINE_NUMBERS
                      )
                        breakpointSpotAt(change.position, modifiers)?.let {
                          GhostAsk(it, modifiers.isShiftPressed, modifiers.isAltPressed)
                        }
                      else null
                    if (ghostAsk != ghostAsked) {
                      ghostAsked = ghostAsk
                      hover.breakpointGhost = null
                      if (ghostAsk != null) {
                        val at = change.position
                        latest.actions.lineTakesBreakpoint(ghostAsk.spot.line) { types ->
                          if (types.any && ghostAsked == ghostAsk) {
                            val type =
                              Breakpoints.hoverType(
                                ghostAsk.spot.betweenLines,
                                types.interLine,
                                ghostAsk.shift,
                                ghostAsk.alt,
                              )
                            hover.breakpointGhost = BreakpointGhost(ghostAsk.spot.line, at, type)
                          }
                        }
                      }
                    }
                    if (event.type == PointerEventType.Move || leftEditor) {
                      val onStripe =
                        !latest.readOnly &&
                          kind == EditorKind.MAIN_EDITOR &&
                          change.type == PointerType.Mouse &&
                          !leftEditor &&
                          change.position.x >= size.width - ErrorStripe.THICKNESS.dp.toPx() &&
                          latest.lines.count > 0
                      var fragment: Pair<Int, Float>? = null
                      var marks: Pair<List<Highlight>, Float>? = null
                      if (onStripe) {
                        val y = change.position.y
                        val lineRow =
                          ErrorStripe.lineAt(
                            y - latest.stripeTop,
                            latest.mapper,
                            size.height - latest.stripeTop,
                          )
                        val visible = listState.layoutInfo.visibleItemsInfo
                        val line = latest.visual.lineOfRow(lineRow)
                        val outOfView =
                          lineRow < (visible.firstOrNull()?.index ?: 0) ||
                            lineRow > (visible.lastOrNull()?.index ?: 0)
                        if (outOfView) fragment = line to y
                        else {
                          val minMarkHeight = ErrorStripe.MIN_MARK_HEIGHT.dp.toPx()
                          val spots = errorStripe(size.height.toFloat(), minMarkHeight).spots
                          val nearest = ErrorStripe.nearest(spots, y, minMarkHeight)
                          if (nearest != null) {
                            val highlights =
                              ErrorStripe.near(spots, y, minMarkHeight)
                                .mapNotNull { spot ->
                                  latest.file.highlights.firstOrNull {
                                    it.start == spot.offset && it.errorStripeColor == spot.color
                                  }
                                }
                                .distinct()
                            marks = highlights to (nearest.top + nearest.bottom) / 2
                          }
                        }
                      }
                      hover.stripeLine = fragment
                      hover.stripeMarks = marks
                    }
                    // None with a completion list open
                    // (EditorMouseHoverPopupManager.isPopupDisabled).
                    if (hover.moved(event.type, change.position))
                      hover.hovered =
                        if (
                          latest.lookup != null ||
                            change.type != PointerType.Mouse ||
                            event.type != PointerEventType.Move ||
                            press.overGutter ||
                            !overText(change.position)
                        )
                          null
                        else {
                          val offset = offsetAt(change.position)
                          val problems = ProblemsView.problemsAt(latest.file.highlights, offset)
                          // EditorMouseHoverPopupManager.getTargetOffset: no key or button is down.
                          val isPlain =
                            isPlainPress(event) && !event.buttons.areAnyPressed && !latest.readOnly
                          val word =
                            if (isPlain) HoverContext.wordAt(latest.file.text, offset) else null
                          if (problems.isEmpty() && word == null) null
                          else HoverContext(problems, word, change.position)
                        }
                    val hint =
                      if (change.type != PointerType.Mouse || event.type == PointerEventType.Exit)
                        null
                      else hintAt(change.position)
                    if (hint?.first?.id != hover.hoveredHint?.first?.id)
                      hover.hoveredHint = hint?.let { it.first to change.position }
                    hover.hintLink =
                      hint
                        ?.takeIf { modifiers.runsHintAction }
                        ?.let { (placed, x) ->
                          placed.partAt(x, density.density)?.action?.let {
                            HoveredHint(placed.id, it)
                          }
                        }
                    val held = hint == null && showsLink(modifiersOf(modifiers))
                    if (
                      !held ||
                        change.type != PointerType.Mouse ||
                        event.type == PointerEventType.Exit
                    ) {
                      asked = -1
                      link = null
                      continue
                    }
                    val offset = offsetAt(change.position)
                    if (offset == asked || link?.contains(offset) == true) continue
                    asked = offset
                    latest.actions.linkAt(offset) { range -> if (asked == offset) link = range }
                  }
                }
              }
              .pointerInput(file.path, textStyle, density, tabSize) {
                // On tap, not on press: a swipe that starts on the editor (phone portrait) must not
                // focus it and open the keyboard. A tap that only stops a fling doesn't move the
                // caret.
                var stoppedScroll = false
                detectTapGestures(
                  onPress = {
                    stoppedScroll =
                      listState.isScrollInProgress || scroll.scrollable.isScrollInProgress
                  },
                  onTap = { position ->
                    if (stoppedScroll) return@detectTapGestures
                    // A click on a change marker shows its popup under the clicked line
                    // (LineStatusMarkerPopupService.showPopupAt); any other click closes it.
                    hover.changePopup = null
                    if (clickHint(position)) {
                      // The press moves the caret first (EditorImpl), then the hint gets its click.
                      focus.focusRequester.requestFocus()
                      clickTo(clickedPlaceAt(position))
                      return@detectTapGestures
                    }
                    if (runMouseShortcut(position)) return@detectTapGestures
                    if (inlineValues.click(position, listState, scroll, latest.metrics)) {
                      // A finger's click leaves the focus: the keyboard would cover the popup.
                      if (!press.fingerPress) focus.focusRequester.requestFocus()
                      clickTo(clickedPlaceAt(position))
                      return@detectTapGestures
                    }
                    // A text annotation: the provider's action (Git blame: the commit), as
                    // EditorGutterComponentImpl's click on the ANNOTATIONS_AREA (doAction).
                    val annotation = annotationHit(position)?.first
                    if (annotation != null) {
                      hover.hoveredAnnotation = null
                      hover.gutterTooltip = null
                      latest.actions.annotationAction(annotation.providerId, annotation.line)
                      return@detectTapGestures
                    }
                    // A fold anchor or a placeholder: fold or unfold, the caret stays.
                    val foldTarget = foldAnchorAt(position) ?: placeholderAt(position)
                    if (foldTarget != null) {
                      foldKeepingCaret(
                        Folding.toggle(latest.file.foldRegions, foldTarget, !foldTarget.expanded),
                      )
                      return@detectTapGestures
                    }
                    val changed = changeAt(position)
                    if (changed != null) {
                      val item =
                        listState.layoutInfo.visibleItemsInfo.firstOrNull {
                          position.y >= it.offset && position.y < it.offset + it.size
                        }
                      focus.focusRequester.requestFocus()
                      showChange(changed, (item?.let { it.offset + it.size } ?: 0).toFloat())
                      return@detectTapGestures
                    }
                    // A line's coverage: its hint opens, the caret stays (doAction).
                    val fill = gutterFillAt(position)
                    if (fill != null) {
                      if (!press.fingerPress) focus.focusRequester.requestFocus()
                      latest.actions.gutterFill(fill)
                      return@detectTapGestures
                    }
                    // A press focuses the editor, in the gutter too (EditorImpl.MyMouseAdapter); a
                    // finger's in the gutter doesn't, as the keyboard would cover the code (D41).
                    val onBreakpoint =
                      !press.middlePress && breakpointPressAreaAt(position) != GutterArea.OTHER
                    if (!press.fingerPress || position.x >= latest.metrics.gutterWidth)
                      focusAt(position)
                    // The icons area off an icon: a breakpoint, the caret stays (EditorImpl doesn't
                    // move it in the line markers area). A finger on a line number too; the mouse
                    // has its own handler there, which takes the press.
                    if (onBreakpoint) {
                      breakpointClickAt(position, onLine = press.fingerPress)
                      return@detectTapGestures
                    }
                    if (clickMark(position, size)) return@detectTapGestures
                    // A gutter icon's left click runs its action; the caret stays (JetBrains
                    // Client).
                    val icon = gutterIconAt(position)
                    if (icon != null && press.middlePress) {
                      GutterIcons.middleClickAction(icon)?.let {
                        latest.actions.gutterAction(it, windowPoint(position))
                      }
                      return@detectTapGestures
                    }
                    if (icon != null) {
                      val action = GutterIcons.gutterClickAction(icon, rightButton = false)
                      if (action?.endsWith(GutterIcons.POPUP_GROUP) == true) {
                        latest.actions.gutterMenu(action)
                        press.gutterMenuAnchor = position
                      } else action?.let { latest.actions.gutterAction(it, windowPoint(position)) }
                      if (action != null) {
                        hover.tooltipHiddenFor = icon.id
                        hover.gutterTooltip = null
                      }
                      return@detectTapGestures
                    }
                    // Shift alone extends the selection (EditorImpl.processMousePressed).
                    if (press.shiftPress) extendTo(position) else clickTo(clickedPlaceAt(position))
                    if (overText(position) && inlineValues.smartStep.click(offsetAt(position)))
                      return@detectTapGestures
                    textLinkAt(position)?.let { latest.actions.followLink?.invoke(it.id) }
                  },
                )
              }
              .pointerInput(file.path, textStyle, density, tabSize) {
                // Drag to select with a mouse only: on touch a drag scrolls, and selecting there
                // moved
                // the caret to where a scroll started.
                awaitEachGesture {
                  // Not awaitFirstDown, which has no middle button.
                  var down: PointerInputChange
                  do down = awaitPointerEvent().changes.first() while (!down.changedToDown())
                  if (down.type != PointerType.Mouse) return@awaitEachGesture
                  val modifiers = currentEvent.keyboardModifiers
                  val primaryButton = currentEvent.buttons.isPrimaryPressed
                  val selectCarets = caretsDrag(down.position)
                  if (!primaryButton) {
                    drag(down.id) { change ->
                      val held = modifiersOf(currentEvent.keyboardModifiers)
                      if (selectCarets(change.position, held)) change.consume()
                    }
                    return@awaitEachGesture
                  }
                  if (overLineNumbers(down.position)) {
                    // A click on a line number selects the line, a drag line by line, ⇧-click
                    // from the selection's anchor line (EditorImpl, LINE_NUMBERS_AREA).
                    down.consume()
                    focus.focusRequester.requestFocus()
                    val now = latest.file
                    val anchorOffset =
                      if (now.selectionStart == now.caret) now.selectionEnd else now.selectionStart
                    val pressLine =
                      if (modifiers.isShiftPressed) latest.lines.lineOf(anchorOffset)
                      else latest.lines.lineOf(offsetAt(down.position))
                    fun selectTo(position: Offset) {
                      val (from, to) =
                        GutterIcons.lineNumberSelection(
                          pressLine,
                          latest.lines.lineOf(offsetAt(position)),
                          latest.lines.starts.asList(),
                          latest.file.text.length,
                        )
                      select(to, from)
                    }
                    // New UI with breakpoints over the line numbers (EditorImpl,
                    // clickOnBreakpointOverLineNumbers): the press selects nothing, a drag selects
                    // lines from the press, a click without a drag toggles the breakpoint; with
                    // Shift too (a logging one, or between the lines).
                    if (
                      primaryButton &&
                        breakpointPressAreaAt(down.position) == GutterArea.LINE_NUMBERS
                    ) {
                      var dragged = false
                      drag(down.id) { change ->
                        change.consume()
                        dragged = true
                        selectTo(change.position)
                      }
                      if (!dragged) breakpointClickAt(down.position, modifiers)
                      return@awaitEachGesture
                    }
                    selectTo(down.position)
                    drag(down.id) { change ->
                      change.consume()
                      selectTo(change.position)
                    }
                    return@awaitEachGesture
                  }
                  if (startsTextDrag(modifiers) && dragsSelection(inlineValues, down))
                    return@awaitEachGesture
                  memory.dragAnchor =
                    if (modifiers.isOnlyShift) selectionAnchor() else offsetAt(down.position)
                  // Letters typed before the press can be drawn during the drag.
                  val pressedText = latest.file.text
                  var isFirstMove = true
                  drag(down.id) { change ->
                    change.consume()
                    // Before the selection, which goes to the editor with the focus.
                    if (isFirstMove) focusAt(down.position)
                    isFirstMove = false
                    val held = modifiersOf(currentEvent.keyboardModifiers)
                    if (!selectCarets(change.position, held)) {
                      moveTo(
                        placeAt(change.position),
                        movedPlace(pressedText, latest.file.text, memory.dragAnchor),
                      )
                    }
                  }
                }
              },
        ) {
          items(visual.rowCount) { row ->
            // The width a line is wrapped at isn't known in the first frame. Without this it would
            // show, and lay out, the whole line once: 200,000 characters of a very long one.
            if (isWrapped && wrapViewport == IntSize.Zero) {
              Spacer(Modifier.height(with(density) { metrics.lineHeight.toDp() }))
              return@items
            }
            // A row is a document line, or with collapsed regions the lines they join.
            val visualRow = visual.row(row)
            val line = visualRow.firstLine
            // Plain values, and only for the lines they concern: lines whose parameters don't
            // change
            // are skipped when the caret blinks, moves or the selection changes.
            val selections =
              remember(carets, visual, lines, row) {
                carets
                  .filter {
                    it.hasSelection &&
                      it.selectionStart <= visualRow.end &&
                      it.selectionEnd >= visualRow.start
                  }
                  .ifEmpty { emptyList() }
              }
            val lineGuides = marks.guidesByLine[line].orEmpty()
            // For EditorLine's lambda: with all marks in it, each caret move would draw every row.
            val hasVisionAfter = marks.visions.isAfter(row)
            val separated = foldSeparators?.let {
              visualRow.pieces.firstNotNullOfOrNull { it.region }
            }
            if (foldSeparators != null && separated != null) {
              SeparatorRow(
                visualRow,
                separated,
                foldSeparators,
                label = { text ->
                  val style = scheme.style(listOf(listOf("INLINE_PARAMETER_HINT")))
                  val hint = Highlight(separated.id, separated.start, separated.start, 0, style)
                  val placed = placedHint(0, hint, InlineHint(text, InlineHint.Kind.PLAIN))
                  placed.text to placed.background
                },
                scheme,
                metrics.lineHeight,
                textLeft = { metrics.gutterWidth - scroll.x },
                gutterWidth = metrics.gutterWidth,
                waveLeft = if (isMirrored) metrics.gutterWidth else 0f,
              )
              return@items
            }
            // What belongs to the line, not to its text, is drawn once: on the first row of a
            // wrapped line, or behind the last.
            val startsLine = visualRow.wrap == null
            // A logpoint's block inlay sits in its line's item, above the line (issue 460).
            val logpointGap = marks.logpointGaps[row] ?: 0
            val logpoint = marks.breakpointsByLine[line]?.takeIf { logpointGap > 0 }
            if (logpoint != null) {
              val lineText = lines.text(line)
              val indent = lineText.length - lineText.trimStart().length
              LogpointGap(
                logpointGap,
                LocalIcons.current.painter(Breakpoints.iconPath(logpoint)),
                metrics,
                showGutter,
              ) { availableWidth ->
                val boxX = metrics.gutterWidth + columnsOf(row).x(indent)
                val logEditorKey =
                  expressionDocument(logpoint.id.toString(), ExpressionField.LOGPOINT, actions)
                val logDocument = logEditorKey?.let(embeddedEditors::get)
                with(density) {
                  LogpointBox(
                    expression = Breakpoints.settingsOf(logpoint).logExpression,
                    textStyle = textStyle,
                    fieldHeight = metrics.lineHeight.toDp(),
                    editorBackground = Color(background),
                    onSave = { text ->
                      actions.saveLogpointExpression(logpoint.id.toString(), text, logEditorKey)
                    },
                    editor =
                      if (logEditorKey == null || logDocument == null) null
                      else
                        LogpointBoxEditor(
                          logDocument.text,
                          logDocument.selectionStart,
                          logDocument.selectionEnd,
                          moveCaret = { offset ->
                            // The caret move goes to the focused embedded editor's session.
                            actions.focusEmbedded(logEditorKey)
                            actions.moveCaret(offset, offset, logDocument)
                          },
                        ) { fieldModifier ->
                          ExpressionEditor(
                            logEditorKey,
                            logDocument,
                            scheme,
                            actions,
                            embeddedLookup,
                            fieldModifier,
                            hint = IdeateBundle.message("logpoint.placeholder"),
                            background = logpointFieldBackground(LafManager.currentTheme.isDark),
                          )
                        },
                    onEscape = { remove ->
                      focus.focusRequester.requestFocus()
                      if (remove)
                        actions.breakpointClick(BreakpointClick.Remove(logpoint), latest.file)
                    },
                    focusRequest = focus.logpointFocus?.takeIf { it.line == logpoint.line }?.column,
                    onFocusTaken = { focus.logpointFocus = null },
                    onArrow = { key, fieldCaret, length ->
                      val target =
                        LogpointArrows.outOfBox(key, fieldCaret, length, file.text, logpoint.line)
                      if (target != null) {
                        moveTo(target, false)
                        focus.focusRequester.requestFocus()
                      }
                      target != null
                    },
                    modifier =
                      Modifier.padding(
                          start = boxX.toDp(),
                          top = LogpointBoxLayout.INLAY_INSET.dp,
                        )
                        .width(
                          LogpointBoxLayout.width(
                              (availableWidth - boxX - ErrorStripe.THICKNESS.dp.toPx())
                                .toDp()
                                .value - LogpointBoxLayout.RIGHT_GAP,
                            )
                            .dp,
                        ),
                  )
                }
              }
            }
            val entriesAbove = marks.visions.entriesAbove(row)
            if (entriesAbove.isNotEmpty()) {
              visionRow(
                row,
                entriesAbove,
                columnsOf(row).x(visionColumn(lines.text(line))),
                true,
                selectedRows?.ofVisions(row),
                false,
              )
            }
            EditorLine(
              line = line,
              lines = lines,
              font = font,
              highlights = rowHighlights(row),
              guides = lineGuides,
              selectedGuideLevel = caretGuide?.takeIf { it in lineGuides }?.indentLevel ?: -1,
              gutterIcons = marks.gutterIconsByLine[row].orEmpty(),
              changeMarkers = marks.changeRangesByLine[row].orEmpty(),
              gutterFill = marks.gutterFills[row],
              annotations =
                if (startsLine) marks.annotationsByLine[line].orEmpty() else emptyList(),
              annotationStyle = annotationStyle,
              row = row,
              hoveredChange = hover.hoveredChange,
              scheme = scheme,
              metrics = metrics,
              mapper = mapper,
              measurer = measurer,
              textStyle = textStyle,
              tabSize = tabSize,
              lineNumberStyle = lineNumberStyle,
              unifiedLineNumbers = unifiedLineNumbers,
              // EditorUtil.isBlockLikeCaret: overwrite mode shows the other shape.
              blockCaret = editorShown.blockCaret == file.insertMode,
              displayedNumber =
                if (!isWrapped) displayedLineNumber(editorShown.lineNumeration, row, caretRow, line)
                else
                  displayedLineNumber(
                    editorShown.lineNumeration,
                    unwrapped.value.rowOfLine(line),
                    followedRow,
                    line,
                  ),
              // The sticky-line call site below keeps the default (absolute): a sticky line's
              // gutter number is the line's own, as IntelliJ's strategy sees only the editor's
              // own settings there.
              // The sticky-line call site below keeps the default (off): a sticky line's line is
              // drawn without whitespace marks, as in IntelliJ the strategy only sees the editor's
              // own settings.
              whitespaces = shownHere.whitespaces,
              caretRowShown = caretRowShown,
              hasCaretBand = hasCaretBand(row),
              isCaretLine = caretInRows && caretLine in visualRow.firstLine..visualRow.lastLine,
              // EditorImpl.isCaretShown asks isEditorInputFocusOwner. Under a popup that has the
              // focus, a window of its own, the editor keeps its Compose focus. It also keeps it
              // under the usages, which have the keys.
              caretColumns =
                if (
                  !readOnly &&
                    ownsFocus &&
                    windowInfo.isWindowFocused &&
                    usagesKeys == null &&
                    focus.caretOn
                )
                  marks.caretsByRow[row]?.map { visualRow.columnOf(it.offset) + it.past }.orEmpty()
                else emptyList(),
              hintsPassed = hintsPassed(row),
              showGutter = showGutter,
              showLineNumbers = showLineNumbers,
              selections = selections,
              selected = selectedRows?.ofText(row),
              selectionColor = selectionColor,
              scroll = scroll,
              rowPart = visualRow.takeIf { it.isFolded || it.wrap != null || it.endsWithWrap },
              foldAnchor = marks.foldAnchors[line]?.takeIf { visual.visualRowOf(it.start) == row },
              foldAnchorShown =
                foldIconsShown(press.overGutter, editorShown.foldingOutlineOnlyOnHover),
              hints = marks.hintsByRow[row] ?: RowHints.NONE,
              hintLink =
                hover.hintLink?.takeIf { link ->
                  marks.hintsByRow[row]?.hints.orEmpty().any { it.id == link.id }
                },
              linkColor = Color(linkStyle.foreground ?: scheme.foreground),
              inlineValues =
                if (visualRow.endsWithWrap) emptyList()
                else inlineValues.values[visualRow.lastLine].orEmpty(),
              hoveredInlineValue = inlineValues.hovered?.takeIf { it.first == row }?.second,
              onInlineValuesPlaced = { inlineValues.placed[row] = it },
              visionWidth = {
                if (hasVisionAfter) visionBounds.widthsBehind[row] else null
              },
              isExecutionLine = executionPoint?.line == visualRow.lastLine,
              breakpoint = marks.breakpointsByLine[line].takeIf { startsLine },
              breakpointGhost =
                hover.breakpointGhost?.takeIf { startsLine && it.line == line }?.type,
              wrapSignWidth = wrapSignWidth,
              logpointGap = logpointGap,
              gutterShift = {
                interLineRowBelow?.let {
                  InterLineShift(it, interLineShiftPx.value.roundToInt().toFloat()).forRow(row)
                } ?: 0f
              },
            )
            if (hasVisionAfter) {
              visionRow(row, marks.visions.entriesAfter(row), visionLeft(row), false, null, false)
            }
          }
        }
        // Sticky lines (IntelliJ's StickyLinesPanel): the start lines of the scopes the top of the
        // view
        // is in, pinned over the text, with a border line and a shadow under them.
        val stickyAt =
          remember(file.stickyRanges, visual, mapper, viewportHeight, editorShown) {
            { scrollY: Int ->
              stickyPanelShown(
                editorShown.stickyLines,
                // In rows, as the list scrolls; the pinned line is drawn from its row's first line.
                stickyScopesAt(
                  file.stickyRanges,
                  scrollY,
                  mapper,
                  visual,
                  editorShown.stickyLinesLimit,
                ),
                scrollY.toFloat(),
                mapper,
                viewportHeight.toFloat(),
                limit = editorShown.stickyLinesLimit,
              )
            }
          }
        val sticky by
          remember(stickyAt) {
            derivedStateOf {
              stickyAt(
                mapper.scrollY(
                  listState.firstVisibleItemIndex,
                  listState.firstVisibleItemScrollOffset,
                ),
              )
            }
          }
        memory.stickyHeightAt = { stickyAt(it).height.roundToInt() }
        val stickyShown = sticky.lines.isNotEmpty()
        val stickyAtTop = stickyShown && !find.open
        DisposableEffect(stickyAtTop) {
          onStickyShown(stickyAtTop)
          onDispose { onStickyShown(false) }
        }
        if (stickyShown) {
          val stickyBackground = scheme.stickyLinesBackground
          // StickyLineColors: STICKY_LINES_BORDER_COLOR, else RIGHT_MARGIN_COLOR, else the
          // background.
          val borderColor =
            Color(
              scheme.color("STICKY_LINES_BORDER_COLOR")
                ?: scheme.color("RIGHT_MARGIN_COLOR")
                ?: scheme.background,
            )
          // Dark schemes: a shadow of 0.25 line heights, black at alpha 32 fading out.
          val shadowHeight = (metrics.lineHeight * 0.25f).toInt().toFloat()
          with(density) {
            OwnMethodBox(Modifier.fillMaxWidth().height(sticky.height.toDp()).clipToBounds()) {
              sticky.lines.forEachIndexed { row, pinned ->
                val line = pinned.scope.primaryLine
                val pinnedLine = visual.lineOfRow(line)
                // It moves with each scroll and edit; the click in between counts.
                val shown by rememberUpdatedState(pinned)
                OwnMethodBox(
                  Modifier.offset(y = pinned.y.toDp())
                    .fillMaxWidth()
                    .height(metrics.lineHeight.toDp())
                    .background(stickyBackground)
                    .drawBehind {
                      drawRowBackgrounds(0f, size.height, marks.highlightsByLine[pinnedLine])
                    }
                    .pointerInput(Unit) {
                      // StickyLineComponent: a click puts the caret at the scope's name and scrolls
                      // it into view, here just under the pinned lines above it.
                      detectTapGestures {
                        if (clickMark(it + Offset(0f, shown.y), viewport)) return@detectTapGestures
                        val target = shown.scope.navigateOffset
                        select(target)
                        stickyScroll.launch {
                          listState.scrollToItem(maxOf(0, shown.scope.primaryLine - row))
                          // Focus only once the session has the new caret: gaining focus scrolls to
                          // the caret, which would still be the old one.
                          withTimeoutOrNull(1_000) {
                            snapshotFlow { latest.file.caret }.first { it == target }
                          }
                          focus.focusRequester.requestFocus()
                        }
                      }
                    },
                ) {
                  EditorLine(
                    line = pinnedLine,
                    lines = lines,
                    font = font,
                    highlights = marks.highlightsByLine[pinnedLine],
                    guides = marks.guidesByLine[pinnedLine].orEmpty(),
                    selectedGuideLevel = -1,
                    gutterIcons = marks.gutterIconsByLine[line].orEmpty(),
                    changeMarkers = marks.changeRangesByLine[line].orEmpty(),
                    gutterFill = marks.gutterFills[line],
                    hints = marks.hintsByRow[line] ?: RowHints.NONE,
                    row = line,
                    scheme = scheme,
                    metrics = metrics,
                    mapper = mapper,
                    measurer = measurer,
                    textStyle = textStyle,
                    tabSize = tabSize,
                    lineNumberStyle = lineNumberStyle,
                    unifiedLineNumbers = unifiedLineNumbers,
                    isCaretLine = false,
                    rowPart = visual.row(line).takeIf { it.endsWithWrap },
                    caretColumns = emptyList(),
                    showGutter = showGutter,
                    showLineNumbers = showLineNumbers,
                    // SelectionModelImpl.getTextAttributes: never the focused one's colour here.
                    selections = remember(carets) { carets.filter { it.hasSelection } },
                    selected = selectedRows?.ofText(line),
                    selectionColor = { scheme.selectionBackground(isActive = false) },
                    isPinned = true,
                    scroll = scroll,
                  )
                  val visions = marks.visions.entriesAfter(line)
                  if (visions.isNotEmpty())
                    // [visionRow] goes over the row above it.
                    OwnMethodBox(Modifier.offset(y = metrics.lineHeight.toDp())) {
                      visionRow(line, visions, visionLeft(line), false, null, true)
                    }
                }
              }
            }
            // StickyLineShadowBorder: LineBorder(1), one IntelliJ pixel as the gutter's line.
            EditorBorder(borderColor, Modifier.offset(y = sticky.height.toDp()))
            Box(
              Modifier.offset(y = sticky.height.toDp() + 1.dp)
                .fillMaxWidth()
                .height(shadowHeight.toDp())
                .background(
                  Brush.verticalGradient(listOf(Color(0, 0, 0, 32), Color(0, 0, 0, 0))),
                ),
            )
            // The marks at the right edge belong to the scroll bar, which is over the panel.
            if (showGutter)
              Spacer(
                Modifier.fillMaxSize().drawBehind {
                  clipRect(bottom = sticky.height + 1.dp.toPx() + shadowHeight) {
                    drawErrorStripe(
                      errorStripe(size.height, ErrorStripe.MIN_MARK_HEIGHT.dp.toPx()).painted,
                    )
                  }
                },
              )
          }
        }
        // ReplacementBalloonPositionTracker: under the match's last line, halfway between the x of
        // its start and its end, while its start is in view (SearchResults.insideVisibleArea).
        @Composable
        fun ReplacementAt(match: IntRange, replacement: String, isAbove: Boolean) {
          val items = listState.layoutInfo.visibleItemsInfo
          val startRow = visual.visualRowOf(match.first)
          val endRow = visual.visualRowOf(match.last + 1)
          val startItem = items.firstOrNull { it.index == startRow } ?: return
          val startX = caretX(startRow, visual.columnOf(startRow, match.first)) - scroll.x
          if (startItem.offset < 0 || startX < 0 || metrics.gutterWidth + startX >= viewport.width)
            return
          val endX = caretX(endRow, visual.columnOf(endRow, match.last + 1)) - scroll.x
          val endItem = items.firstOrNull { it.index == endRow }
          ReplacementPreview(
            replacement,
            IntOffset(
              (metrics.gutterWidth + (startX + endX) / 2).roundToInt(),
              endItem?.let { if (isAbove) it.offset else it.offset + it.size } ?: viewport.height,
            ),
            textStyle,
            isAbove,
          )
        }
        @Composable
        fun CurrentReplacement() {
          if (previewedReplacement != null)
            return ReplacementAt(
              previewedReplacement.match,
              previewedReplacement.text,
              previewedReplacement.isAbove,
            )
          if (!file.editable || readOnly) return
          val replacement =
            remember(
              find.current,
              find.open,
              find.replaceOpen,
              find.options,
              find.searched,
              find.result,
              find.resultIn,
              find.replacement,
              find.preserveCase,
              file.text,
            ) {
              replacementPreview(find, file.text)
            } ?: return
          ReplacementAt(find.current ?: return, replacement, isAbove = false)
        }
        CurrentReplacement()
        // The completion popup sits under the caret line, its item text lined up with the first
        // letter
        // of the prefix.
        lookup
          ?.takeIf { it.isShown }
          ?.let { current ->
            val caretItem =
              listState.layoutInfo.visibleItemsInfo.firstOrNull { it.index == caretRow }
                ?: return@let
            val prefixColumn = caretColumn - current.prefix.length
            val textOffset = with(density) { LOOKUP_PREFIX_INSET.toPx() }
            val x =
              (metrics.gutterWidth + caretX(caretRow, prefixColumn) - scroll.x - textOffset)
                .roundToInt()
                .coerceAtLeast(0)
            memory.lookupPlace.offset = IntOffset(x, caretItem.offset + caretItem.size)
            memory.lookupPlace.lineHeight = caretItem.size
            val placement =
              belowRow(
                memory.lookupPlace,
                caretRow,
                leastRoom = Int.MAX_VALUE,
                isSteady = true,
              )
            AppPopup(placement, focusable = false, docks = true) {
              LinePopupContent(memory, placement, caretRow) {
                Box(
                  Modifier.onSizeChanged { memory.lookupHeight = it.height },
                  propagateMinConstraints = true,
                ) {
                  LookupInRoom(memory.lookupPlace) {
                    LookupPopup(current, actions.chooseLookupItem)
                  }
                }
              }
            }
          }
        // Parameter Info sits above the line of the call's argument range, at its first column,
        // like
        // IntelliJ's hint; under the line, or the completion list, when there is no room above.
        parameterInfo?.let { current ->
          val parameterRow = visual.visualRowOf(current.from)
          val item =
            listState.layoutInfo.visibleItemsInfo.firstOrNull { it.index == parameterRow }
              ?: return@let
          val x =
            (metrics.gutterWidth +
                caretX(parameterRow, visual.columnOf(parameterRow, current.from)) - scroll.x)
              .roundToInt()
              .coerceAtLeast(0)
          AppPopup(
            parameterInfoPlace(
              IntOffset(x, item.offset),
              item.size,
              windowAround(press),
              memory.lookupPlace.takeIf { lookup?.isShown == true },
            ),
            focusable = false,
          ) {
            ParameterInfoPopup(current)
          }
        }
        // HintManagerImpl.getHintPosition: over or under the caret's line, at the caret.
        @Composable
        fun CaretHint(text: String, above: Boolean) {
          val item =
            listState.layoutInfo.visibleItemsInfo.firstOrNull { it.index == caretRow } ?: return
          val x =
            (metrics.gutterWidth + caretX(caretRow, caretColumn, caretHintsPassed) - scroll.x)
              .roundToInt()
              .coerceAtLeast(0)
          val y = if (above) item.offset else item.offset + item.size
          AppPopup(
            PopupPlacement(IntOffset(x, y), item.size, above, window = windowAround(press)),
            focusable = false,
          ) {
            InformationHint(AnnotatedString(text))
          }
        }
        // PopupFactoryImpl.guessBestPopupLocation: over the caret's line; with the caret out of
        // view
        // a third in from the left, halfway down.
        @Composable
        fun BalloonAtCaret(balloon: CaretBalloon) {
          val look = EditorTextLook(scheme, textStyle, metrics.lineHeight, windowAround(press))
          val gutterLine = balloon.gutterLine
          val shownRow =
            if (gutterLine == null) caretRow
            else visual.visualRowOf(lines.starts[gutterLine.coerceIn(lines.starts.indices)])
          val item = listState.layoutInfo.visibleItemsInfo.firstOrNull { it.index == shownRow }
          if (gutterLine != null) {
            // LocalHintManager.showGutterHint. Out of view: "Next" is still scrolling to the line.
            if (item == null) return
            val x = with(density) { balloon.gutterOffset.dp.roundToPx() }
            return balloon.at(IntOffset(x, item.offset), item.size, look)
          }
          if (item == null)
            return balloon.at(IntOffset(viewport.width / 3, viewport.height / 2), 0, look)
          val x = metrics.gutterWidth + caretX(caretRow, caretColumn, caretHintsPassed) - scroll.x
          balloon.at(IntOffset(x.roundToInt().coerceAtLeast(0), item.offset), item.size, look)
        }
        caretBalloon?.let { BalloonAtCaret(it) }
        if (closeReadOnlyHint != null)
          CaretHint(IdeateBundle.message("editing.read.only.file.hint"), above = true)
        if (closeNotFoundHint != null)
          CaretHint(
            IdeateBundle.message("select.next.occurence.not.found.message"),
            above = false,
          )
        // PresentationFactory.showTooltip: over the hint's line, at the pointer.
        hover.hintTooltip?.let { (position, text) ->
          val item =
            listState.layoutInfo.visibleItemsInfo.firstOrNull {
              position.y >= it.offset && position.y < it.offset + it.size
            } ?: return@let
          HintCloser(listState, scroll, file.text) { hover.hintTooltip = null }
          AppPopup(
            PopupPlacement(
              IntOffset(position.x.roundToInt(), item.offset),
              item.size,
              above = true,
            ),
            focusable = false,
          ) {
            InformationHint(htmlText(text), PaddingValues(6.dp, 6.dp, 6.dp, 5.dp))
          }
        }
        // Problems' texts under the line the pointer rests on — all of them, most severe first.
        // The value under the pointer comes instead of them (ValueLookupManager.doShowHint).
        // None over the caret's popup (EditorMouseHoverPopupManager.isAnotherPopupFocused).
        // The documentation of the symbol is below them, or alone (EditorHoverInfo).
        val shownHover =
          hover.hoverShown?.takeIf { caretPopup == null && !inlineValues.quick.coversHover }
        shownHover?.let { context ->
          val highlights = context.problems
          val page = hoverDocumentation?.takeIf { context.word != null }
          HintCloser(listState, scroll, file.text to caret) { hover.closePopup(actions) }
          if (highlights.isEmpty() && page == null) return@let
          val item =
            listState.layoutInfo.visibleItemsInfo.firstOrNull {
              context.at.y >= it.offset && context.at.y < it.offset + it.size
            } ?: return@let
          val word = context.word
          // HoverDocPopupLocationProviderImpl: where the symbol starts, if that is in this row.
          val x =
            if (
              highlights.isEmpty() && word != null && visual.visualRowOf(word.first) == item.index
            )
              metrics.gutterWidth - scroll.x +
                caretX(item.index, visual.columnOf(item.index, word.first))
            else context.at.x
          // It can go without the pointer: its page moved to the tool window, or another popup
          // came.
          DisposableEffect(context) {
            // After a value that failed it comes back (XValueHint.errorOccurred).
            onDispose {
              if (hover.hoverShown === context && !inlineValues.quick.coversHover)
                hover.closePopup(actions)
            }
          }
          val texts = highlights.map { highlight ->
            val info = highlight.info ?: return@map AnnotatedString("")
            info.toolTip?.let(::htmlText) ?: AnnotatedString(info.description.orEmpty())
          }
          AppPopup(
            // The mouse only rests there: the code must not scroll by itself.
            belowRow(
              PopupPlacement(IntOffset(x.roundToInt(), item.offset + item.size), item.size),
              item.index,
              scrolls = false,
            ),
            focusable = false,
            docks = true,
          ) {
            if (highlights.isEmpty()) {
              Box(Modifier.hoverPopup(hover)) { page?.invoke(false) }
              return@AppPopup
            }
            val first = highlights.first()
            var fix by remember(first.id) { mutableStateOf<HoverFix?>(null) }
            LaunchedEffect(first.id) { actions.hoverFix(first.start) { fix = it } }
            ProblemHoverPanel(
              texts,
              fix,
              onFix = { actionId ->
                hover.closePopup(actions)
                select(first.start)
                actions.runAction(listOf(actionId)) { true }
              },
              onMoreActions = {
                hover.closePopup(actions)
                select(first.start)
                actions.runAction(listOf("ShowIntentionActions")) { true }
              },
              Modifier.hoverPopup(hover),
              page?.let { { it(true) } },
            )
          }
        }
        CompositionLocalProvider(
          LocalValuePopupPlace provides
            { elsewhere, popup ->
              val row =
                inlineValues.openedLine?.let(visual::lastRowOfLine)
                  ?: inlineValues.quick.evaluated?.let { visual.visualRowOf(it.first) }
                  ?: caretRow
              val placement = belowRow(elsewhere, row)
              popup(placement) { LinePopupContent(memory, placement, row, it) }
            },
        ) {
          inlineValues.quick.Tips(listState, scroll, file.text, scheme) {
            listState.layoutInfo.visibleItemsInfo
              .firstOrNull { it.index == caretRow }
              ?.let {
                val x =
                  metrics.gutterWidth + caretX(caretRow, caretColumn, caretHintsPassed) - scroll.x
                PopupPlacement(
                  IntOffset(x.roundToInt(), it.offset + it.size),
                  metrics.lineHeight.roundToInt(),
                )
              }
          }
          // InlineWatchInplaceEditor.getEditorBounds: from the caret to the right edge.
          inlineValues.Popup(
            reveal = { line ->
              val folded = Folding.toExpandForCaret(latest.file.foldRegions, lines.starts[line])
              if (folded.isNotEmpty()) {
                actions.setFoldsExpanded(folded)
                snapshotFlow { latest.visual.isHidden(line) }.first { !it }
                // The list has the new rows, and has kept its place among them, after a frame.
                withFrameNanos {}
              }
              val shown = listState.layoutInfo.visibleItemsInfo
              val row = latest.visual.lastRowOfLine(line)
              // The outer rows can be cut off.
              if (shown.drop(1).dropLast(1).none { it.index == row })
                listState.scrollToItem(maxOf(0, row - shown.size / 2))
            },
          ) { line ->
            val row = if (line == caretLine) caretRow else visual.lastRowOfLine(line)
            val item = listState.layoutInfo.visibleItemsInfo.firstOrNull { it.index == row }
            val x =
              if (row == caretRow) caretX(row, caretColumn, caretHintsPassed)
              else caretX(row, visual.text(row, file.text).length)
            val leastWidth = with(density) { 200.dp.toPx() }
            val left =
              (metrics.gutterWidth + x - scroll.x)
                .coerceAtMost(viewport.width - leastWidth)
                .coerceAtLeast(metrics.gutterWidth)
            item?.let {
              val bottom = (it.offset + it.size).toFloat()
              Rect(left, bottom - metrics.lineHeight, viewport.width.toFloat(), bottom)
            }
          }
        }
        // A gutter icon's tooltip, right of the icon, its top at the line's top (showToolTip's
        // atRight).
        hover.changePopup?.let { popup ->
          val range = popup.range
          val previous = ChangeMarkers.previous(changeRanges, range.line1)
          val next = ChangeMarkers.next(changeRanges, range.line1)
          val oldText = popup.oldText
          val buttons =
            listOf(
              ChangePopupButton("expui/general/up.svg", "Previous Change", previous != null) {
                previous?.let(::showChangeAt)
              },
              ChangePopupButton("expui/general/down.svg", "Next Change", next != null) {
                next?.let(::showChangeAt)
              },
              ChangePopupButton(
                "expui/vcs/revert.svg",
                "Rollback Lines",
                ChangeMarkers.ROLLBACK_ACTION in popup.enabled,
              ) {
                hover.changePopup = null
                actions.changeMarkerAction(ChangeMarkers.ROLLBACK_ACTION)
              },
              ChangePopupButton(
                "expui/vcs/diff.svg",
                "Show Diff",
                ChangeMarkers.SHOW_DIFF_ACTION in popup.enabled,
              ) {
                hover.changePopup = null
                actions.changeMarkerAction(ChangeMarkers.SHOW_DIFF_ACTION)
              },
              // CopyLineStatusRangeAction (IntelliJ's own popup; the client leaves it out).
              ChangePopupButton("expui/general/copy.svg", "Copy", oldText != null) {
                oldText?.let { clipboard.setText(AnnotatedString(it)) }
              },
            )
          val x = metrics.gutterWidth - with(density) { CHANGE_POPUP_TEXT_INSET.toPx() }
          // Below the last changed line, or the clicked one with that out of view. A deletion has
          // no lines: the one it is painted over.
          val row =
            remember(range) {
              val last =
                (if (range.isEmpty) range.line2 else range.line2 - 1).coerceIn(
                  0,
                  visual.rowCount - 1,
                )
              val visible = listState.layoutInfo.visibleItemsInfo
              visible.firstOrNull { it.index == last }?.index
                ?: visible.firstOrNull { popup.top <= it.offset + it.size }?.index
                ?: caretRow
            }
          val placement =
            belowRow(
              PopupPlacement(
                IntOffset(x.roundToInt(), popup.top.roundToInt()),
                metrics.lineHeight.roundToInt(),
              ),
              row,
            )
          AppPopup(placement, focusable = false, docks = true) {
            LinePopupContent(memory, placement, row) {
              ChangeMarkerPopup(
                buttons,
                ChangeMarkers.popupRows(range, oldText),
                scheme,
                textStyle,
                metrics.lineHeight,
              )
            }
          }
        }
        // Below the breakpoint's line number, as the balloon's Position.below at the line numbers'
        // centre and the line's middle.
        breakpointEditor?.let { request ->
          val edited = breakpoints.firstOrNull { it.id.toString() == request.key } ?: return@let
          val row =
            visual.visualRowOf(
              lines.starts.getOrElse(edited.line) {
                return@let
              },
            )
          val itemNow = listState.layoutInfo.visibleItemsInfo.firstOrNull { it.index == row }
          // The keyboard its fields open can put the line out of view until it is scrolled back.
          val firstItem = remember(request) { itemNow }
          val item = itemNow ?: firstItem.takeIf { isDockingWindow() } ?: return@let
          val numbersCentre = (metrics.annotationColumns.numbersLeft + metrics.lineNumbersRight) / 2
          // The fields as last edited: a close from outside saves them, as BreakpointEditor's
          // saveProperties runs on every close (Done, Escape, a click outside).
          val latest = remember(request) { arrayOfNulls<BreakpointSettings>(1) }
          val plainFolds = remember(scheme) { scheme.withPlainFolds() }
          val placement =
            belowRow(
              PopupPlacement(
                // Balloon.Position.below: the pointer's tip at this point, the balloon centred on
                // it.
                IntOffset(
                  (numbersCentre - with(density) { BREAKPOINT_BALLOON_WIDTH.toPx() } / 2)
                    .roundToInt(),
                  item.offset + item.size / 2,
                ),
                item.size,
              ),
              row,
              // All of it: its fields and Done are at its end.
              leastRoom = Int.MAX_VALUE,
            )
          BalloonPopup(
            placement,
            onDismissRequest = { actions.closeBreakpointEditor(latest[0]) },
            docks = true,
          ) {
            LinePopupContent(memory, placement, row) {
              BreakpointEditorBalloon(
                edited,
                request.logging,
                onEnabled = { actions.breakpointEnabled(request.key, it) },
                onDone = actions.closeBreakpointEditor,
                onMore = {
                  actions.closeBreakpointEditor(it)
                  actions.viewBreakpoints(request.key)
                },
                onChange = { latest[0] = it },
                expressionEditor = { field ->
                  val editorKey = expressionDocument(request.key, field, actions)
                  val document = editorKey?.let(embeddedEditors::get)
                  if (editorKey == null || document == null) null
                  else
                    BreakpointFieldEditor(
                      editorKey,
                      document.text,
                      lookupShown = embeddedLookup?.path == editorKey,
                      hasError = hasError(document.highlights),
                      lineHeight = with(density) { metrics.lineHeight.toDp() },
                      recentExpressions = { actions.recentExpressions(field) },
                      replaceText = { actions.replaceExpression(editorKey, it) },
                    ) { fieldModifier, fieldBackground, expanded ->
                      ExpressionEditor(
                        editorKey,
                        document.copy(
                          foldRegions = if (expanded) emptyList() else foldNewLines(document.text),
                        ),
                        plainFolds,
                        actions,
                        embeddedLookup,
                        fieldModifier,
                        background = fieldBackground,
                      )
                    }
                },
              )
            }
          }
        }
        hover.gutterTooltip?.let { (position, text) ->
          AppPopup(
            PopupPlacement(
              IntOffset(position.x.roundToInt(), position.y.roundToInt()),
              metrics.lineHeight.roundToInt(),
            ),
            focusable = false,
          ) {
            StripeMarksTooltip(listOf(htmlText(text)))
          }
        }
        hover.stripeShown?.let { (line, y) ->
          // EditorFragmentRenderer: from PREVIEW_LINES above the line, at most 2 × PREVIEW_LINES
          // lines, left of the stripe, centred on the pointer.
          val firstLine = maxOf(0, line - FRAGMENT_LINES)
          val lastLine = minOf(lines.count - 1, line + FRAGMENT_LINES)
          val shownLines = minOf(2 * FRAGMENT_LINES, lastLine - firstLine).coerceAtLeast(1)
          val height = shownLines * metrics.lineHeight
          val width = viewport.width - with(density) { ErrorStripe.THICKNESS.dp.toPx() }
          AppPopup(
            PopupPlacement(IntOffset(0, (y - height / 2).roundToInt()), 0),
            focusable = false,
          ) {
            EditorFragment(
              file,
              lines,
              scheme,
              metrics,
              {
                RowColumns.of(
                  lines.text(it),
                  metrics.charWidth,
                  measurer,
                  textStyle,
                  tabSize,
                  density,
                )
              },
              firstLine,
              shownLines,
              width,
              height,
              font,
            )
          }
        }
        hover.stripeMarks?.let { (highlights, y) ->
          val texts = highlights.mapNotNull { highlight ->
            val info = highlight.info ?: return@mapNotNull null
            info.toolTip?.let(::htmlText)
              ?: info.description?.takeIf { it.isNotBlank() }?.let(::AnnotatedString)
          }
          if (texts.isEmpty()) return@let
          val stripeLeft = viewport.width - with(density) { ErrorStripe.THICKNESS.dp.toPx() }
          AppPopup(LeftOfStripe(stripeLeft.roundToInt(), y.roundToInt()), focusable = false) {
            StripeMarksTooltip(texts)
          }
        }
        // The backend's popups placed in the editor (Alt+Enter's list): under the caret line, at
        // the
        // caret, as IntelliJ's guessBestPopupLocation; with the caret out of view a third in from
        // the left, halfway down.
        if (caretPopup != null && caretPopup.isText && lookup != null && !isDocking)
          LookupDocumentation(
            memory.lookupPlace,
            caretPopup.isFocused,
            caretPopup.onDismiss,
            caretPopup.content,
          )
        else
          caretPopup?.let { popup ->
            val caretItem =
              listState.layoutInfo.visibleItemsInfo.firstOrNull { it.index == caretRow }
            val x =
              (metrics.gutterWidth + caretX(caretRow, caretColumn, caretHintsPassed) - scroll.x)
                .roundToInt()
                .coerceAtLeast(0)
            val atCaret =
              if (caretItem == null)
                PopupPlacement(IntOffset(viewport.width / 3, viewport.height / 2), 0)
              else PopupPlacement(IntOffset(x, caretItem.offset + caretItem.size), caretItem.size)
            // On a small screen it covers the completion list.
            val placement =
              belowRow(atCaret, caretRow, leastRoom = Int.MAX_VALUE, isSteady = lookup != null)
            CaretPopup(
              memory,
              placement,
              close = popup.onDismiss,
              isText = popup.isText,
              frame = popup.frame,
              shownFor = file.text to caret,
            ) {
              LinePopupContent(memory, placement, caretRow) {
                val least =
                  if (lookup == null || LocalDock.current == null) 0 else memory.lookupHeight
                Box(
                  Modifier.heightIn(min = with(density) { least.toDp() }),
                  propagateMinConstraints = true,
                ) {
                  popup.content()
                }
              }
            }
          }
        // IntentionHintComponent.getPositionMultiLine: at the text area's left, 6 dp in (the
        // panel's border); the line's top and height give the icon's top ([bulbTop]).
        memory.bulb?.let { path ->
          val item =
            listState.layoutInfo.visibleItemsInfo.firstOrNull { it.index == caretRow } ?: return@let
          val text = lines.text(caretLine)
          val indent =
            text.indexOfFirst { !it.isWhitespace() }.let { if (it < 0) text.length else it }
          val border = with(density) { 6.dp.toPx() }
          val icon = with(density) { 16.dp.toPx() }
          // On another line while a program is paused, whose button for Run to Cursor is there.
          val shift =
            if (inlineValues.runToCursor.actions == null) 0f
            else with(density) { RunToCursorButton.BULB_SHIFT.dp.toPx() }
          val textLeft = columnsOf(visual.visualRowOf(lines.starts[caretLine])).x(indent)
          val roomLeft = shift == 0f && textLeft - scroll.x > icon + 2 * border
          // A logpoint's box (a block inlay) sits in the item above the line's text.
          val inlay = (marks.rowGaps[caretRow] ?: 0).toFloat()
          val y = bulbTop(item.offset + inlay, metrics.lineHeight, roomLeft, icon, border, inlay)
          // Not a popup: on a phone that stayed over the tool window that covers the editor.
          LocalIcons.current.painter(path)?.let { painter ->
            Image(
              painter,
              contentDescription = IdeateBundle.message("editor.menu.show.context.actions"),
              modifier =
                Modifier.offset {
                    IntOffset((metrics.gutterWidth + border + shift).roundToInt(), y.roundToInt())
                  }
                  .size(16.dp)
                  // The keys stay with the editor.
                  .focusProperties { canFocus = false }
                  .clickable { actions.runAction(listOf("ShowIntentionActions")) { true } },
            )
          }
        }
        inlineValues.TakesDrops(
          SelectionDrag(
            { latest.file },
            { press.editorOrigin },
            // Compose doesn't see what the local functions use, and would keep the last file's.
            @DontMemoize { position -> position.takeIf(::isOverText)?.let(::offsetAt) },
            { focus.focusRequester.requestFocus() },
            latest.actions.dropText.takeIf { !latest.readOnly },
            latest.actions.dropFrom.takeIf { !latest.readOnly },
          ),
        )
        inlineValues.DropCaret(
          metrics.caretHeight,
          Color(scheme.color("CARET_COLOR") ?: scheme.foreground),
          @DontMemoize { caretCornerAt(it) },
        )
        inlineValues.runToCursor.Button(metrics.gutterWidth, scheme) { row ->
          listState.layoutInfo.visibleItemsInfo
            .firstOrNull { it.index == row }
            ?.let {
              val size = with(density) { RunToCursorButton.SIZE.dp.toPx() }
              it.offset + (marks.rowGaps[row] ?: 0) + (metrics.lineHeight - size) / 2
            }
        }
        // The usages popup opens under the caret line, at the caret, or where a click asked for it
        // (`FrontendShowUsagesManager.getPopupLocation`).
        usages?.let { current ->
          val place = current.place
          var row = caretRow
          val placement =
            if (place != null) {
              val scrolled =
                mapper.scrollY(
                  listState.firstVisibleItemIndex,
                  listState.firstVisibleItemScrollOffset,
                )
              val x = metrics.gutterWidth + place.x * density.density - scroll.x
              val y = place.y * density.density - scrolled
              row =
                mapper
                  .yToVisualLine((place.y * density.density).roundToInt())
                  .coerceIn(0, visual.rowCount - 1)
              PopupPlacement(IntOffset(x.roundToInt(), y.roundToInt()), 0)
            } else {
              val caretItem =
                listState.layoutInfo.visibleItemsInfo.firstOrNull { it.index == caretRow }
                  ?: return@let
              val x =
                (metrics.gutterWidth + caretX(caretRow, caretColumn, caretHintsPassed) - scroll.x)
                  .roundToInt()
                  .coerceAtLeast(0)
              PopupPlacement(IntOffset(x, caretItem.offset + caretItem.size), caretItem.size)
            }
          EditorUsagesPopup(
            memory,
            belowRow(placement, row),
            row,
            current,
            latest.usagesSearch,
            actions,
          )
        }
      }
      if (topEndOverlay != null)
        Box(
          Modifier.align(if (isMirrored) Alignment.TopStart else Alignment.TopEnd),
          contentAlignment = Alignment.TopEnd,
        ) {
          topEndOverlay()
        }
    }
  }
}

/** Keeps [EditorCaretMemory.isKeyboardOpen]. */
@Composable
private fun KeyboardWatch(memory: EditorCaretMemory) {
  val isShown = softKeyboardHeight() > 0
  val isFocused = LocalWindowInfo.current.isWindowFocused
  var wasShown by remember { mutableStateOf(false) }
  LaunchedEffect(memory, isShown, isFocused) {
    // Only a keyboard that goes while the window has the focus was closed by the user.
    if (isFocused && (isShown || wasShown)) memory.isKeyboardOpen = isShown
    wasShown = isFocused && isShown
  }
}

/**
 * The popup at the caret. One that [isText], Quick Documentation, is as wide as a small screen:
 * right below the line. Opened with the soft keyboard open it leaves the editor the focus, or
 * Android would close the keyboard, and closes when [shownFor] changes (deviation D100).
 */
@Composable
private fun CaretPopup(
  memory: EditorCaretMemory,
  position: LinePlacement,
  close: () -> Unit,
  isText: Boolean,
  frame: PopupFrame?,
  shownFor: Any,
  content: @Composable () -> Unit,
) {
  val docks = isText && isDockingWindow()
  val leavesFocus = remember(isText) { docks && memory.isKeyboardOpen }
  if (leavesFocus) {
    DisposableEffect(memory) {
      memory.hasUnfocusedPopup = true
      onDispose { memory.hasUnfocusedPopup = false }
    }
    ChangeCloser(shownFor, close)
  }
  AppPopup(
    position,
    close,
    focusable = !leavesFocus,
    frame = frame,
    docks = isText,
    content = content,
  )
}

/** The usages popup, below the [row] of the caret or of the click that asked for it. */
@Composable
private fun EditorUsagesPopup(
  memory: EditorCaretMemory,
  placement: LinePlacement,
  row: Int,
  usages: UsagesPopup,
  search: TreeSpeedSearch,
  actions: EditorActions,
) {
  ClosesForNewWindow(actions.closeUsages)
  AppPopup(placement, onDismissRequest = actions.closeUsages, focusable = false, docks = true) {
    LinePopupContent(memory, placement, row) { UsagesPopupView(usages, search, actions) }
  }
}

/**
 * The [content] of a popup at a [placement] below [row]. On a small screen it tells the editor
 * through [memory] what room it needs, so that the row is scrolled up when there is less.
 */
@Composable
private fun LinePopupContent(
  memory: EditorCaretMemory,
  placement: LinePlacement,
  row: Int,
  content: @Composable () -> Unit,
) {
  val dock = LocalDock.current
  var height by remember { mutableIntStateOf(0) }
  if (dock != null && height > 0 && placement.scrolls(dock.bottom)) {
    val popup =
      LinePopup(row, placement.bottom(height, dock.bottom) - minOf(height, placement.leastRoom))
    DisposableEffect(memory, popup) {
      memory.linePopups += popup
      onDispose { memory.linePopups -= popup }
    }
  }
  Box(
    // The line stays where it is when a steady popup gets lower, also at the end of a file.
    Modifier.onSizeChanged {
      height = if (placement.isSteady) maxOf(height, it.height) else it.height
    },
    propagateMinConstraints = true,
  ) {
    content()
  }
}

/**
 * A [Box] whose [content] is a method of its own. Compose's Box is inline: each one, with its
 * content, adds about 20 registers to the function around it (EditorViewState.kt says why they
 * count).
 */
@Composable
private fun OwnMethodBox(modifier: Modifier, content: @Composable BoxScope.() -> Unit) {
  Box(modifier, content = content)
}

/**
 * An [OwnMethodBox] in which a touch counts only where it is. Compose gives everything smaller than
 * 48 dp on Android the touches beside it too, so a hint ("2 usages", 16 dp high) took the taps on
 * the text above and below it.
 */
@Composable
private fun ExactTouchBox(modifier: Modifier, content: @Composable BoxScope.() -> Unit) {
  val platform = LocalViewConfiguration.current
  val exact =
    remember(platform) {
      object : ViewConfiguration by platform {
        override val minimumTouchTargetSize = DpSize.Zero
      }
    }
  CompositionLocalProvider(LocalViewConfiguration provides exact) {
    Box(modifier, content = content)
  }
}

/** The same for a [Column]. */
@Composable
private fun OwnMethodColumn(modifier: Modifier, content: @Composable ColumnScope.() -> Unit) {
  Column(modifier, content = content)
}

/** `StickyLineColors`: STICKY_LINES_BACKGROUND, else the editor's background. */
internal val EditorScheme.stickyLinesBackground: Color
  get() = Color(color("STICKY_LINES_BACKGROUND") ?: background)

/** `DeclarativeInlayEditorMouseListener.isControlDown`: Ctrl, on a Mac ⌘ too. */
private val PointerKeyboardModifiers.runsHintAction
  get() = isCtrlPressed || IS_MAC && isMetaPressed

/** Calls [close] when the editor scrolls or [shownFor] changes. */
@Composable
internal fun HintCloser(
  listState: LazyListState,
  scroll: SidewaysScroll,
  shownFor: Any,
  close: () -> Unit,
) {
  val closeNow by rememberUpdatedState(close)
  LaunchedEffect(Unit) {
    snapshotFlow {
        listOf(listState.firstVisibleItemIndex, listState.firstVisibleItemScrollOffset, scroll.x)
      }
      .drop(1)
      .collect { closeNow() }
  }
  ChangeCloser(shownFor, close)
}

/**
 * A balloon that points at the caret: [at] draws it with its tip at a place in the editor, or lower
 * by the line's height when it goes under the line. [onKey]: a key was pressed in the editor.
 */
class CaretBalloon(
  val onKey: () -> Unit,
  /** It takes Escape and Android's Back for itself; null: they do what they do without it. */
  val onEscape: (() -> Unit)? = null,
  /** The editor changed as a hint's flag says: its text, its caret or what it scrolled to. */
  val onChange: ((BeHintDisplayFlags) -> Unit)? = null,
  /** The line at whose gutter it stands, [gutterOffset] dp from its left; null: at the caret. */
  val gutterLine: Int? = null,
  val gutterOffset: Int = 0,
  val at: @Composable (tip: IntOffset, lineHeight: Int, look: EditorTextLook) -> Unit,
)

/**
 * How the editor writes, for a piece of text in a hint, and where its window's top and bottom are,
 * from the editor's top. [lineHeight] and [window] in px.
 */
class EditorTextLook(
  val scheme: EditorScheme,
  val textStyle: TextStyle,
  val lineHeight: Float,
  val window: IntRange,
)

/**
 * The window's top and bottom, px from the editor's top (`HintManagerImpl.getExternalComponent`).
 */
@Composable
private fun windowAround(press: EditorPress): IntRange {
  val editorTop = press.editorOrigin.y.roundToInt()
  return -editorTop..LocalWindowInfo.current.containerSize.height - editorTop
}

/** The listeners of `LocalHintManager`: tells [onChange] what changed since [balloon] came. */
@Composable
private fun CaretBalloonCloser(
  balloon: CaretBalloon,
  onChange: (BeHintDisplayFlags) -> Unit,
  listState: LazyListState,
  scroll: SidewaysScroll,
  text: Any,
  caret: Any,
) =
  key(balloon) {
    ChangeCloser(text) { onChange(BeHintDisplayFlags.HideByTextChange) }
    ChangeCloser(caret) { onChange(BeHintDisplayFlags.HideByCaretMove) }
    HintCloser(listState, scroll, Unit) { onChange(BeHintDisplayFlags.HideByScrolling) }
  }

/** Calls [close] when [shownFor] changes. */
@Composable
private fun ChangeCloser(shownFor: Any, close: () -> Unit) {
  val first = remember { shownFor }
  LaunchedEffect(shownFor) { if (shownFor != first) close() }
}

/** `EditorLastActionTracker`: the action before, null after typing or a mouse press. */
internal class LastAction {
  var id: String? = null

  /** `SelectOccurrencesActionHandler.WHOLE_WORDS`. */
  var wholeWords = false
}

/** The match after a selection that ends at [high], or before one that starts at [low]. */
private fun nextMatch(ranges: List<IntRange>, low: Int, high: Int, forward: Boolean): IntRange =
  if (forward) ranges[currentIndex(ranges, high)]
  else ranges.lastOrNull { it.last + 1 <= low } ?: ranges.last()

private const val RIGHT_BUTTON = 3

/** The rows [EditorView] puts its own clipboard behind. */
private val CLIPBOARD_ACTIONS = CUT_ACTIONS + COPY_ACTIONS + PASTE_ACTIONS

/** `ExpandToLevel1Action` … `ExpandToLevel5Action`, with their level. */
private val EXPAND_TO_LEVEL = (1..5).associateBy { "ExpandToLevel$it" }

/** `ExpandAllToLevel1Action` … `ExpandAllToLevel5Action`. */
private val EXPAND_ALL_TO_LEVEL = (1..5).associateBy { "ExpandAllToLevel$it" }

/** The edits [EditSession] has only for one caret. */
private val ONE_CARET_ACTIONS =
  setOf("EditorDuplicate", "EditorDeleteLine", "EditorStartNewLine", "EditorSplitLine")

/**
 * The colour of the character over a block caret: white on a dark caret colour, else black, as
 * `EditorCaretPainter.paintCaretText` picks it (`EditorCaretPainter.java`:190, `CARET_LIGHT`
 * Gray._255 and `CARET_DARK` Gray._0 at :42-43) through `ColorUtil.isDark`, whose threshold is
 * `(getLuminance(c) + 0.05) / 0.05 < 4.5`.
 */
internal fun caretTextColor(caretColor: Long): Long =
  if ((EditorScheme.relativeLuminance(caretColor) + 0.05) / 0.05 < 4.5) 0xFFFFFFFF else 0xFF000000

/** The block caret's rectangle: its edges and whether the character under it is redrawn. */
internal data class BlockCaret(
  val left: Float,
  val top: Float,
  val width: Float,
  val height: Float,
  val redrawsCharacter: Boolean,
)

/**
 * The block caret's rectangle, `EditorCaretPainter.paintCaretBlock`
 * (`EditorCaretPainter.java`:251): a filled rectangle from the caret's column to the next column
 * (caretWidth, `EditorCaretMutator.kt`:389-405); at the end of the line the next column is virtual
 * space, one plain space wide, and no character is redrawn under it.
 */
internal fun blockCaret(
  caretColumn: Int,
  lineLength: Int,
  columnX: (Int) -> Float,
  charWidth: Float,
  caretTop: Float,
  caretHeight: Float,
): BlockCaret {
  val atLineEnd = caretColumn >= lineLength
  val left = columnX(caretColumn)
  val width = if (atLineEnd) charWidth else columnX(caretColumn + 1) - left
  return BlockCaret(left, caretTop, width, caretHeight, !atLineEnd)
}

/**
 * The sticky lines panel ("Show sticky lines" off, EditorSettingsExternalizable.java:93,
 * `StickyLinesManager.areStickyLinesShown`: the panel is empty) or, on, [stickyPanel]'s result.
 * [scrollY] and [editorHeight] come from the caller: [EditorCoordinateMapper.scrollY] of the list's
 * position, and `viewportHeight.toFloat()`.
 */
internal fun stickyPanelShown(
  stickyLines: Boolean,
  scopes: List<StickyScope>,
  scrollY: Float,
  mapper: EditorCoordinateMapper,
  editorHeight: Float,
  limit: Int,
): StickyPanel =
  if (!stickyLines) StickyPanel.EMPTY
  else stickyPanel(scopes, scrollY, mapper, editorHeight, limit = limit)

/**
 * The fold anchors by start line, or none when "Show code folding outline" is off
 * (EditorSettingsExternalizable.java:88): no anchors, so no fold icons are drawn and clicks on the
 * folding column find nothing (EditorGutterComponentImpl :784-786, :2209). Regions stay folded.
 */
internal fun foldAnchorsShown(
  foldingOutline: Boolean,
  regions: List<FoldRegion>,
  lineOf: (Int) -> Int,
): Map<Int, FoldRegion> = if (foldingOutline) Folding.anchors(regions, lineOf) else emptyMap()

/**
 * Every gutter icon by its visual row, or none when "Show gutter icons" is off
 * (EditorGutterComponentImpl.java:1262): no icons are shown or clickable and nothing widens the
 * icons column (:1288). [rowOf] maps an icon's offset to its row (VisualLines.visualRowOf).
 */
internal fun gutterIconsShown(
  gutterIcons: Boolean,
  icons: List<GutterIcon>,
  rowOf: (Int) -> Int,
): Map<Int, List<GutterIcon>> = if (gutterIcons) icons.groupBy { rowOf(it.offset) } else emptyMap()

/** [GutterIcon.id] of a breakpoint drawn as a gutter icon. */
private const val BREAKPOINT_ICON = -1L

/** Whether a breakpoint takes its line's number's place (`isMergedWithLineNumbers`). */
private val EditorShown.breakpointsAreOverNumbers
  get() = breakpointsOverLineNumbers && lineNumbers

/**
 * [icons] and those of [breakpoints] that aren't over the line numbers: at the icons area's right
 * edge (`XBreakpointUtil`'s renderer, `Alignment.RIGHT`), or first from the left when only the
 * numbers are missing (`EditorGutterComponentImpl.processIconsRowForY`).
 */
internal fun withBreakpointIcons(
  icons: List<GutterIcon>,
  breakpoints: Collection<LineBreakpoint>,
  lineStarts: IntArray,
  shown: EditorShown,
): List<GutterIcon> {
  if (shown.breakpointsAreOverNumbers || breakpoints.isEmpty()) return icons
  val alignment = if (shown.breakpointsOverLineNumbers) GutterIcons.LEFT else GutterIcons.RIGHT
  return icons +
    breakpoints
      .filter { it.placement != "INTER_LINE" && it.line in lineStarts.indices }
      .map {
        GutterIcon(
          lineStarts[it.line],
          listOf(Breakpoints.iconPath(it)),
          id = BREAKPOINT_ICON,
          alignment = alignment,
        )
      }
}

/**
 * The line-number column's width: 0 wide when "Show line numbers" is off
 * (EditorSettingsExternalizable.java:101), so the gutter narrows as
 * EditorGutterComponentImpl.calcGutterWidth does. [numberWidth] is
 * `numberWidth(unifiedLineNumbers?.maxLeft ?: lines.count)`.
 */
internal fun lineNumberColumnWidth(showLineNumbers: Boolean, numberWidth: Float): Float =
  if (showLineNumbers) numberWidth else 0f

/**
 * The "Show indent guides" decision (EditorSettingsExternalizable.java:116) shared by the two
 * remember blocks in EditorView: the guides by line (off: an empty map) and the caret's guide (off:
 * null, IndentsModel.getCaretIndentGuide). [offValue] is what the setting off returns, [on] what it
 * computes when on.
 */
internal fun <T> indentGuidesShown(indentGuides: Boolean, offValue: T, on: () -> T): T =
  if (indentGuides) on() else offValue

/**
 * The caret's state one blink step later: with "Caret blinking" off (IS_CARET_BLINKING,
 * EditorSettingsExternalizable.java:80) it stays on, with it on the caret toggles (the loop's delay
 * of `periodMillis` happens before the step).
 */
internal fun caretOnAfter(blinking: Boolean, wasOn: Boolean): Boolean =
  if (blinking) !wasOn else true

/**
 * A row's backgrounds across its full width, [height] px from [top]: the caret row's band, a
 * breakpoint's line and the whole-line highlights. Painted before any row's content, as
 * `EditorGutterComponentImpl.paintComponent` paints every background before numbers and icons, so
 * what reaches into the next row stays whole (issue 485).
 */
private fun DrawScope.drawRowBackgrounds(
  top: Float,
  height: Float,
  highlights: List<Highlight>,
  caretRowColor: Long? = null,
  breakpointColor: Long? = null,
  gutterWidth: Float = 0f,
  /** Where the blocks start: right of a mirrored side's marks. */
  left: Float = 0f,
  hasGutter: Boolean = false,
  /** The row, for a block's first and last line. */
  row: VisualLines.Row? = null,
) {
  caretRowColor?.let { drawRect(Color(it), Offset(0f, top), Size(size.width, height)) }
  // A breakpoint's line (XBreakpointVisualRepresentation): BREAKPOINT_ATTRIBUTES' background over
  // the text. The debugger's current line takes its place.
  breakpointColor?.let {
    drawRect(Color(it), Offset(gutterWidth, top), Size(size.width - gutterWidth, height))
  }
  // A diff block, and an empty diff block's 2 dp line: at the top of line 0, else on the bottom
  // edge of the line before it (bucketByLine, DiffDrawUtil.getGutterMarkerPaintRange).
  for (highlight in highlights) {
    if (!highlight.wholeLines) continue
    if (highlight.dottedBorder) {
      val isFirstRow = row == null || highlight.start >= row.start
      val isLastRow = row == null || highlight.end <= row.end
      if (!highlight.emptyBlock)
        drawDottedBlock(highlight, left, top, height, isFirstRow, isLastRow)
      else {
        val edge = if (highlight.start == 0) top + 1.dp.toPx() else top + height
        drawDottedBlock(highlight, left, edge, height = 0f)
      }
      continue
    }
    val background = Color(highlight.style.background ?: continue)
    if (!highlight.emptyBlock) {
      // DiffLineMarkerRenderer.paint: up to the gutter's border line in the gutter's own colours.
      val textLeft = if (hasGutter) gutterWidth - GUTTER_BORDER_FROM_RIGHT.dp.toPx() else left
      drawRect(background, Offset(textLeft, top), Size(size.width - textLeft, height))
      if (hasGutter)
        drawGutterBlock(
          highlight,
          Offset(0f, top),
          Size(textLeft, height),
          hasTop = row == null || highlight.start >= row.start,
          hasBottom = row == null || highlight.end <= row.end,
        )
    } else {
      val half = 1.dp.toPx()
      val lineTop = if (highlight.start == 0) top else top + height - half
      drawRect(background, Offset(left, lineTop), Size(size.width - left, 2 * half))
    }
  }
}

@Composable
private fun EditorLine(
  line: Int,
  lines: DocumentLines,
  highlights: List<Highlight>,
  guides: List<IndentGuide>,
  selectedGuideLevel: Int,
  /** [fontFor] of this editor: the console's font when it is a console. */
  font: EditorFont,
  gutterIcons: List<GutterIcon>,
  /** The change markers painted on this line ([ChangeMarkers.paintedLines]). */
  changeMarkers: List<ChangeLines> = emptyList(),
  gutterFill: GutterFill? = null,
  /** The change marker under the mouse pointer, drawn wider. */
  hoveredChange: Long? = null,
  scheme: EditorScheme,
  metrics: EditorMetrics,
  mapper: EditorCoordinateMapper,
  measurer: TextMeasurer,
  textStyle: TextStyle,
  /** [EditorFile.tabSize]. */
  tabSize: Int,
  lineNumberStyle: TextStyle,
  unifiedLineNumbers: UnifiedLineNumbers?,
  /** The primary caret is in the line this row is of, or a part of. */
  isCaretLine: Boolean,
  /** The columns of the carets drawn in this row, of every caret the editor has. */
  caretColumns: List<Int>,
  /** [CaretMove.hintsPassed] of the carets in this row that have one, by column. */
  hintsPassed: Map<Int, Int> = emptyMap(),
  /**
   * False in an embedded box (the commit message): no caret-row band and no brighter line number,
   * as `EditorTextField` sets `setCaretRowShown(false)`.
   */
  caretRowShown: Boolean = true,
  /** The caret row's band is behind this row. */
  hasCaretBand: Boolean = false,
  /** False in a console: no line number, no gutter icon. */
  showGutter: Boolean,
  /** False when "Show line numbers" is off ([editorShown]): no numbers are drawn. */
  showLineNumbers: Boolean,
  /** True when a block caret replaces the bar (`editorShown.blockCaret`). */
  blockCaret: Boolean = false,
  /**
   * The number this row shows ([displayedLineNumber]); null draws the line's own number, 1-based.
   */
  displayedNumber: Int? = null,
  /** Which whitespace marks this line shows ([editorShown]); off by default. */
  whitespaces: Whitespaces = Whitespaces(),
  /** The carets whose selection reaches into this row. */
  selections: List<EditorCaret>,
  /** The selection with round corners; null for the plain one of [selections]. */
  selected: SelectedRow? = null,
  selectionColor: () -> Color?,
  /** One of the lines pinned over the text: a plain selection ends with its text there. */
  isPinned: Boolean = false,
  scroll: SidewaysScroll,
  /** What the row shows when that isn't one whole line: rowPart lines, a part of a wrapped one. */
  rowPart: VisualLines.Row? = null,
  /** The room (px) of the sign before a wrapped row. */
  wrapSignWidth: Float = 0f,
  /** The fold region whose gutter anchor is on this line, if any. */
  foldAnchor: FoldRegion? = null,
  /** The pointer is over the gutter: expanded regions' anchors show (new UI, on hover only). */
  foldAnchorShown: Boolean = false,
  /** The visual row drawn; [changeMarkers] are in rows. */
  row: Int = line,
  /** This line's text annotation per column ([EditorMetrics.annotationColumns]), null for none. */
  annotations: List<LineAnnotation?> = emptyList(),
  annotationStyle: TextStyle = lineNumberStyle,
  /** The boxes inside the row's text: parameter names, inferred types. */
  hints: RowHints = RowHints.NONE,
  /** The action of one of [hints] under the pointer, drawn in [linkColor]. */
  hintLink: HoveredHint? = null,
  linkColor: Color = Color.Unspecified,
  /** Drawn behind the row's end while the program is paused. */
  inlineValues: List<InlineValue> = emptyList(),
  /** The [InlineValue.row] of the one under the pointer. */
  hoveredInlineValue: Int? = null,
  /** Gets the places of [inlineValues] when they are drawn. */
  onInlineValuesPlaced: (List<PlacedInlineValue>) -> Unit = {},
  /** [CodeVisionBounds.widthsBehind] of this row: [inlineValues] come after the entries. */
  visionWidth: () -> Int? = { null },
  /** The debugger's current line is the last of this row: [inlineValues] have another colour. */
  isExecutionLine: Boolean = false,
  /** The line breakpoint on this line, drawn over its number, if any. */
  breakpoint: LineBreakpoint? = null,
  /**
   * The pointer is over this line's number (or the top of it) and the line takes a breakpoint: the
   * ghost icon of this hover type.
   */
  breakpointGhost: BreakpointHoverType? = null,
  /**
   * The height (px) of the logpoint's block inlay above the line ([Breakpoints.canBeLogpoint]), 0
   * for none: [breakpoint]'s icon is drawn on the [LogpointGap] instead of on the line, and the
   * line keeps its number (issue 460).
   */
  logpointGap: Int = 0,
  /**
   * How far (px) this row's line number and gutter icons are moved down, read while drawing: the
   * inter-line hover gap ([InterLineShift.forRow], `getInterLineShiftForVisualLine`).
   */
  gutterShift: () -> Float = { 0f },
) {
  val density = LocalDensity.current
  val lineStart = rowPart?.start ?: lines.starts[line]
  val lineText = remember(lines, line, rowPart) { rowPart?.text(lines.text) ?: lines.text(line) }
  // The drawn column of a document offset, clamped to the row.
  fun column(offset: Int) =
    rowPart?.columnOf(offset)?.coerceIn(0, lineText.length)
      ?: (offset - lineStart).coerceIn(0, lineText.length)
  val rowEnd = rowPart?.end ?: (lineStart + lineText.length)
  val foldedStyle = remember(scheme) { scheme.style(listOf(listOf("FOLDED_TEXT_ATTRIBUTES"))) }
  val innerStyles =
    remember(highlights, rowPart) {
      rowPart?.pieces.orEmpty().mapNotNull { piece ->
        piece.region?.let { innerStyle(it, highlights) }
      }
    }
  val annotated =
    remember(lineText, highlights, rowPart, foldedStyle) {
      if (rowPart == null) styledLine(lineText, lineStart, highlights)
      else
        buildAnnotatedString {
          var fold = 0
          rowPart.pieces.forEach { piece ->
            val region = piece.region
            if (region == null)
              append(
                styledLine(lines.text.substring(piece.start, piece.end), piece.start, highlights),
              )
            else {
              val foreground = innerStyles[fold++].foreground ?: foldedStyle.foreground
              withStyle(SpanStyle(color = foreground?.let { Color(it) } ?: Color.Unspecified)) {
                append(region.placeholder)
              }
            }
          }
        }
    }
  val layout =
    remember(annotated, textStyle, measurer, metrics.charWidth, tabSize, density, rowPart) {
      measurer.measureRow(
        annotated,
        textStyle,
        metrics.charWidth,
        tabSize,
        density,
        rowPart?.wrap?.indent ?: 0f,
      )
    }
  val inlineLayouts =
    remember(inlineValues, hoveredInlineValue, isExecutionLine, scheme, textStyle, measurer) {
      inlineValues.map { value ->
        measurer.measure(
          inlineText(value, scheme, isExecutionLine, value.row == hoveredInlineValue),
          textStyle.copy(
            // InlineDebugRendererBase.getFont: the execution line's style on every line.
            fontStyle = inlineStyle(scheme, true).fontStyle,
            fontWeight = inlineStyle(scheme, true).fontWeight,
          ),
          softWrap = false,
        )
      }
    }
  val signBefore =
    if (isCaretLine && rowPart?.endsWithWrap == true) measurer.measure(SIGN_BEFORE_WRAP, textStyle)
    else null
  val signAfter =
    if (isCaretLine && rowPart?.wrap != null) measurer.measure(SIGN_AFTER_WRAP, textStyle) else null
  fun measureNumber(number: Int?) =
    // A wrapped line has its number on its first row.
    // "Show line numbers" off: neither the left nor the right column is measured, so the
    // drawing loop below skips both.
    if (!showLineNumbers || rowPart?.wrap != null) null
    else number?.let { measurer.measure(AnnotatedString(it.toString()), lineNumberStyle) }
  val lineNumber =
    remember(
      line,
      lineNumberStyle,
      unifiedLineNumbers,
      displayedNumber,
      showLineNumbers,
      rowPart?.wrap,
      measurer,
    ) {
      measureNumber(
        when {
          unifiedLineNumbers != null -> unifiedLineNumbers.left(line)
          displayedNumber != null -> displayedNumber
          else -> line + 1
        },
      )
    }
  val additionalLineNumber =
    remember(line, lineNumberStyle, unifiedLineNumbers, showLineNumbers, measurer) {
      measureNumber(unifiedLineNumbers?.right(line))
    }
  val annotationLayouts =
    remember(annotations, annotationStyle, measurer) {
      annotations.mapIndexedNotNull { column, annotation ->
        annotation?.let {
          Triple(column, it, measurer.measure(AnnotatedString(it.text), annotationStyle))
        }
      }
    }
  val height = with(density) { metrics.lineHeight.toDp() }
  val icons = LocalIcons.current
  // AllIcons.General.LinkDropTriangle; AllIcons.Actions.Close behind an inline watch's.
  val inlineArrow =
    when (inlineValues.firstOrNull { it.row == hoveredInlineValue }?.isWatch) {
      null -> null
      false -> icons.painter("expui/general/chevronDown.svg")
      true -> icons.painter("expui/general/close.svg")
    }
  val watchPainter = if (inlineValues.any { it.isWatch }) icons.painter(WATCH_ICON) else null
  val gutterIconPainters = gutterIcons.map { icons.painter(it.iconPaths.first()) }
  val breakpointPainter =
    breakpoint
      ?.takeIf { logpointGap == 0 && metrics.breakpointsOverNumbers }
      ?.let { icons.painter(Breakpoints.iconPath(it)) }
  // EditorGutterComponentImpl.paintLineNumbers: the hover icon only on a line without one; the
  // inter-line one sits on the line's top edge over anything and keeps the number.
  val interLineGhost = breakpointGhost == BreakpointHoverType.INTER_LINE_ONLY
  val ghostPainter =
    when {
      breakpointGhost == null || interLineGhost || breakpoint != null -> null
      breakpointGhost == BreakpointHoverType.ON_LINE_AS_FALLBACK ->
        icons.painter(Breakpoints.NO_SUSPEND_ICON)
      else -> icons.painter(Breakpoints.HOVER_ICON)
    }
  val interLineGhostPainter =
    if (interLineGhost) icons.painter(Breakpoints.NO_SUSPEND_ICON) else null
  val foldPainter =
    when {
      foldAnchor == null || !showGutter -> null
      !foldAnchor.expanded -> icons.painter("expui/gutter/unfold.svg")
      foldAnchorShown -> icons.painter("expui/gutter/fold.svg")
      else -> null
    }
  // The columns that get a whitespace mark (whitespaceMarks, ui/Whitespaces.kt). The selection
  // arrives as document offsets and becomes columns the way the selection drawing below does
  // (column(maxOf(selectionStart, lineStart)), column(selectionEnd), :2636-2638).
  val whitespaceColumns =
    remember(lineText, whitespaces, selections) {
      if (selections.isEmpty()) lineWhitespaceColumns(lineText, whitespaces, null, null)
      else
        selections
          .flatMap {
            lineWhitespaceColumns(
              lineText,
              whitespaces,
              column(maxOf(it.selectionStart, lineStart)),
              column(minOf(it.selectionEnd, rowEnd)),
            )
          }
          .distinct()
          .sorted()
    }

  Canvas(Modifier.fillMaxWidth().height(height)) {
    val isLineMarked = caretRowShown && isCaretLine
    val wrapIndent = rowPart?.wrap?.indent ?: 0f
    val textLeft = metrics.gutterWidth + wrapIndent
    // Read here, in drawing: scrolling sideways redraws the visible lines without recomposing them.
    val scrollX = scroll.x
    fun plainX(column: Int) =
      textLeft +
        layout.getHorizontalPosition(
          column.coerceIn(0, lineText.length),
          usePrimaryDirection = true,
        ) +
        // A caret or a selection behind the line's end, in column selection mode.
        (column - lineText.length).coerceAtLeast(0) * metrics.charWidth
    // A range runs from x(first column) to endX(column after its last): the hints at its edges
    // are outside it.
    fun x(column: Int) = plainX(column) + hints.textShift(column)
    fun endX(column: Int) = plainX(column) + hints.endShift(column)
    fun caretX(column: Int) = plainX(column) + hints.caretShift(column, hintsPassed[column])
    // The text in parts: each moved right by the hints before it.
    fun drawRowText(color: Color = Color.Unspecified) {
      val top = textTop(metrics.baseline, layout, font)
      if (hints.hints.isEmpty()) {
        drawText(layout, color = color, topLeft = Offset(textLeft, top))
        return
      }
      val cuts = listOf(0) + hints.hints.map { it.column }.filter { it > 0 }.distinct()
      cuts.forEachIndexed { index, from ->
        val next = cuts.getOrNull(index + 1)
        clipRect(
          left = if (from == 0) scrollX else x(from),
          right = next?.let(::endX) ?: (scrollX + size.width),
        ) {
          drawText(layout, color = color, topLeft = Offset(textLeft + hints.textShift(from), top))
        }
      }
    }

    clipRect(left = metrics.gutterWidth) {
      translate(left = -scrollX) {
        fun drawBackgrounds(layers: IntRange) {
          for (highlight in highlights) {
            if (highlight.wholeLines || highlight.layer !in layers) continue
            // IterationState.setAttributesFrom: the caret row covers the layers below its own.
            if (hasCaretBand && highlight.layer < CARET_ROW_LAYER) continue
            val background = highlight.style.background ?: continue
            val from = column(highlight.start)
            val to = column(highlight.end)
            if (to > from)
              drawRect(
                Color(background),
                Offset(x(from), 0f),
                Size(endX(to) - x(from), size.height),
              )
          }
        }
        // Identifier under caret, occurrences, …: under the selection.
        drawBackgrounds(Int.MIN_VALUE until SELECTION_LAYER)
        // Placeholders, under the selection (IterationState).
        val folds = rowPart?.pieces.orEmpty().mapNotNull { it.region }
        val foldColumns = rowPart?.placeholderColumns().orEmpty()
        foldColumns.forEachIndexed { index, columns ->
          val left = x(columns.first)
          val right = endX(columns.last + 1)
          // EditorPainter.paintFoldingBackground: a mark inside gives its colour and a border,
          // unless the whole region is selected.
          val inner =
            innerStyles[index].background?.takeIf {
              selections.none { caret ->
                caret.selectionStart <= folds[index].start && caret.selectionEnd >= folds[index].end
              }
            }
          (inner ?: foldedStyle.background)?.let {
            drawRect(Color(it), Offset(left, 0f), Size(right - left, size.height))
          }
          if (inner != null)
            scheme.color("FOLDED_TEXT_BORDER_COLOR")?.let {
              drawBorder(Color(it), left, right, size.height, 2.dp.toPx())
            }
        }
        // Selection: to the end of the text on the last line, to the right edge on lines it
        // continues
        // past.
        for (caret in if (selected == null) selections else emptyList()) {
          // EditorPainter.paintSelectionOnFirstSoftWrapLineIfNecessary: the place of a soft wrap is
          // on the row after it. One that starts there leaves this row alone, one that ends there
          // goes over the wrap.
          val atWrap = rowPart?.endsWithWrap == true
          if (atWrap && caret.selectionStart == rowEnd && caret.startPast == 0) continue
          val isPastEnd =
            caret.selectionEnd > rowEnd ||
              atWrap && caret.selectionEnd == rowEnd && caret.endPast == 0
          // To the caret's place, so a hint between the caret and the selected text is in it.
          val to =
            if (isPastEnd && !isPinned) size.width + scrollX
            else if (isPastEnd) caretX(column(rowEnd))
            else caretX(column(caret.selectionEnd) + caret.endPast)
          // One that comes over a soft wrap covers the wrapped row's indent too.
          val left =
            if (
              wrapIndent > 0f && caret.selectionStart < lineStart && caret.selectionEnd >= lineStart
            )
              metrics.gutterWidth + scrollX
            else caretX(column(maxOf(caret.selectionStart, lineStart)) + caret.startPast)
          selectionColor()?.let { drawRect(it, Offset(left, 0f), Size(to - left, size.height)) }
        }
        // Search results, matched braces, …: over it.
        drawBackgrounds(SELECTION_LAYER..Int.MAX_VALUE)
        // IterationState: with round corners the selection is over all other backgrounds.
        if (selected != null)
          selectionColor()?.let {
            translate(left = metrics.gutterWidth) {
              drawSelectedRow(selected, it, metrics.lineHeight)
            }
          }
        // Indent guides (IndentGuideRenderer): 1 px at the guide's column, moved left by
        // EditorPainter.getIndentGuideShift = -round(5 × fontSize / 13) / 2, which is 2 px at size
        // 12.
        for (guide in guides) {
          val isSelected = guide.indentLevel == selectedGuideLevel
          // IndentGuideRenderer: beside a wrapped row's text, never through it.
          val guideLeft = guide.indentLevel * metrics.charWidth
          if (rowPart?.wrap != null && !isSelected && wrapIndent < guideLeft) continue
          val key = if (isSelected) "SELECTED_INDENT_GUIDE" else "INDENT_GUIDE"
          val guideColor = scheme.color(key) ?: continue
          val shift = (Math.round(5 * font.size / 13f) / 2).dp.toPx()
          val guideX = metrics.gutterWidth + guideLeft - shift
          drawLine(
            Color(guideColor),
            Offset(guideX, 0f),
            Offset(guideX, size.height),
            strokeWidth = 1.dp.toPx(),
          )
        }

        // EditorPainter: a placeholder's effect is painted as any text's, and so is a mark's in it.
        foldColumns.forEachIndexed { index, columns ->
          for (style in listOf(foldedStyle, innerStyles[index])) {
            val effect = style.effect ?: continue
            val color = Color(style.effectColor ?: continue)
            drawTextEffect(
              effect,
              color,
              x(columns.first),
              endX(columns.last + 1),
              metrics.baseline,
              metrics.lineHeight,
              font,
            )
          }
        }
        drawRowText()
        for (highlight in highlights) drawEffect(highlight, ::column, ::x, ::endX, metrics, font)
        var hintX = 0f
        for (hint in hints.hints) {
          val link = hintLink?.takeIf { it.id == hint.id }?.action
          drawHint(hint, plainX(hint.column) + hintX, link, linkColor)
          hintX += hint.width
        }
        // The signs of the soft wraps, on the caret's line only (isAllSoftWrapsShown is off).
        if (isCaretLine && rowPart != null) {
          // The dark schemes have no such colour; the client's signs are as bright as text there.
          val signColor = Color(scheme.color("SOFT_WRAP_SIGN_COLOR") ?: scheme.foreground)
          // TextBasedSoftWrapPainter: at the bottom of the row, not on the text's baseline.
          fun drawSign(sign: TextLayoutResult, left: Float) =
            drawText(sign, signColor, Offset(left, size.height - sign.size.height))
          signBefore?.let { drawSign(it, x(lineText.length)) }
          signAfter?.let { drawSign(it, textLeft - wrapSignWidth) }
        }
        // InlineDebugRendererBase.paint: a plain space (EditorPainter), then the inlay's own space
        // and twice its margin of a quarter; two spaces and the arrow's place follow the text.
        var valueX =
          x(lineText.length) +
            (1 + INLINE_VALUE_INSET) * metrics.charWidth +
            (visionWidth()?.let { it + 2 * VISION_MARGIN * density.density } ?: 0f)
        val arrowSize = INLINE_ARROW_WIDTH.dp.toPx()
        fun drawIcon(painter: Painter, left: Float) =
          translate(left, (size.height - arrowSize) / 2) {
            with(painter) { draw(Size(arrowSize, arrowSize)) }
          }
        val placed = inlineLayouts.mapIndexed { index, value ->
          val start = valueX
          if (inlineValues[index].isWatch) {
            watchPainter?.let { drawIcon(it, valueX) }
            valueX += arrowSize + metrics.charWidth / 2
          }
          drawText(
            value,
            topLeft = Offset(valueX, textTop(metrics.baseline, value, font)),
          )
          val right = valueX + value.size.width
          if (inlineValues[index].row == hoveredInlineValue)
            inlineArrow?.let { drawIcon(it, right) }
          PlacedInlineValue(inlineValues[index], start, valueX, right, right + arrowSize).also {
            valueX = right + 2 * metrics.charWidth + arrowSize
          }
        }
        onInlineValuesPlaced(placed)

        // The whitespace marks (EditorPainter.paintWhitespace :1007-1100): a dot for a space,
        // a horizontal line for a tab, an outline rectangle for the ideographic space.
        if (whitespaces.shown && whitespaceColumns.isNotEmpty()) {
          val scale = whitespaceScale(font.size)
          val charHeight = metrics.charWidth.roundToInt()
          for (mark in whitespaceColumns) {
            val startX = x(mark)
            val markEnd = endX(mark + 1)
            val color =
              if (lineText[mark] == '\t')
                // TABS falls back to WHITESPACES (EditorColors.java:27-28).
                scheme.color("TABS") ?: scheme.color("WHITESPACES")
              else scheme.color("WHITESPACES")
            val argb = color ?: continue
            when (lineText[mark]) {
              // The marks' geometry (EditorPainter.paintWhitespace :1007-1100) lives in
              // Whitespaces.kt: a dot for a space, a horizontal line for a tab, an outline
              // rectangle for the ideographic space.
              ' ' -> {
                val (dotCenter, radius) =
                  spaceDot(startX, markEnd, size.height, scale, density.density)
                drawCircle(Color(argb), radius, dotCenter)
              }
              '\t' -> {
                val (lineStart, lineEnd, strokeWidth) =
                  tabLine(startX, markEnd, metrics.baseline, charHeight, scale, density.density)
                drawLine(Color(argb), lineStart, lineEnd, strokeWidth = strokeWidth)
              }
              '\u3000' -> {
                val (topLeft, boxSize, strokeWidth) =
                  ideographicBox(
                    startX,
                    markEnd,
                    metrics.baseline,
                    charHeight,
                    scale,
                    density.density,
                  )
                drawRect(
                  color = Color(argb),
                  topLeft = topLeft,
                  size = boxSize,
                  style = Stroke(strokeWidth),
                )
              }
            }
          }
        }

        for (caretColumn in caretColumns) {
          scheme.color("CARET_COLOR")?.let { caretColor ->
            if (blockCaret) {
              // paintCaretBlock (EditorCaretPainter.java:251): a filled rectangle from the
              // caret's column to the next column (caretWidth, EditorCaretMutator.kt:389-405);
              // at the end of the line the next column is virtual space, one plain space wide
              // (blockCaret, same file).
              val block =
                blockCaret(
                  caretColumn,
                  lineText.length,
                  { if (it == caretColumn) caretX(it) else endX(it) },
                  metrics.charWidth,
                  metrics.caretTop,
                  metrics.caretHeight,
                )
              drawRect(
                Color(caretColor),
                Offset(block.left, block.top),
                Size(block.width, block.height),
              )
              if (block.redrawsCharacter) {
                // paintCaretText (:177-214): the character under the caret drawn again on top
                // of the block, in white on a dark caret colour, else black (ColorUtil.isDark).
                clipRect(
                  block.left,
                  block.top,
                  block.left + block.width,
                  block.top + block.height,
                ) {
                  drawRowText(Color(caretTextColor(caretColor)))
                }
              }
            } else {
              drawRect(
                Color(caretColor),
                Offset(caretX(caretColumn), metrics.caretTop),
                Size(2.dp.toPx(), metrics.caretHeight),
              )
            }
          }
        }
      }
    }

    if (!showGutter) return@Canvas
    // Text annotations (paintAnnotations / paintAnnotationLine): the provider's background over
    // the column, the text gap/2 in on the editor's ascent, in its colour or ANNOTATIONS_COLOR.
    annotationLayouts.forEach { (index, annotation, layout) ->
      val left = metrics.annotationColumns.lefts.getOrNull(index) ?: return@forEach
      val width = metrics.annotationColumns.widths[index]
      annotation.background?.let { drawRect(Color(it), Offset(left, 0f), Size(width, size.height)) }
      drawText(
        layout,
        color = Color(annotation.color ?: scheme.color("ANNOTATIONS_COLOR") ?: 0xFF808080),
        topLeft =
          Offset(
            left + TextAnnotations.GAP_BETWEEN_ANNOTATIONS.dp.toPx() / 2,
            // The UI font's own ascent isn't known here: at most one pixel off.
            metrics.baseline - floor(layout.firstBaseline),
          ),
      )
    }
    // Numbers, icons and fold marks move with the inter-line gap; the ghost stays on the edge
    // (paintLineNumbers: `yShifted` for the number, the unshifted `y` for a between-lines icon).
    val scale = metrics.gutterScale
    val iconSize = scale.iconSize.dp.toPx()
    translate(top = gutterShift()) {
      gutterFill?.let {
        drawRect(
          Color(it.color),
          Offset(metrics.iconAreaLeft - scale.fillArea.dp.toPx(), 0f),
          Size(minOf(it.maxWidth, scale.fillArea).dp.toPx(), size.height),
        )
      }
      // Gutter: line number right-aligned on the editor's baseline, brighter on the caret line.
      val numberColor =
        scheme
          .color(if (isLineMarked) "LINE_NUMBER_ON_CARET_ROW_COLOR" else "LINE_NUMBERS_COLOR")
          ?.let { Color(it) } ?: Color.Gray
      for ((number, right) in
        listOf(
          lineNumber to metrics.lineNumbersRight,
          additionalLineNumber to metrics.additionalLineNumbersRight,
        )) {
        if (number == null || right == null) continue
        // New UI, breakpoints over line numbers: the breakpoint's icon hides the number.
        if ((breakpointPainter ?: ghostPainter) != null && right == metrics.lineNumbersRight)
          continue
        drawText(
          number,
          color = numberColor,
          topLeft = Offset(right - number.size.width, textTop(metrics.baseline, number, font)),
        )
      }
      // Gutter icons (e.g. the green run marker), placed by their alignment.
      // The breakpoint (its renderer's alignment is LINE_NUMBERS in the new UI): at the right end
      // of
      // the line numbers column.
      // The hover ghost at the theme's `Breakpoint.iconHoverAlpha` (Islands Dark 0.35).
      (breakpointPainter ?: ghostPainter)?.let { painter ->
        translate(
          metrics.lineNumbersRight - scale.iconWidth.dp.toPx(),
          scale.iconTop.dp.toPx(),
        ) {
          with(painter) {
            draw(
              Size(iconSize, iconSize),
              alpha = if (breakpointPainter != null) 1f else Islands.breakpointHoverAlpha,
            )
          }
        }
      }
      val iconLefts = metrics.iconLefts(gutterIcons, density.density)
      gutterIconPainters.forEachIndexed { index, gutterIcon ->
        if (gutterIcon == null) return@forEachIndexed
        translate(iconLefts[index], scale.iconTop.dp.toPx()) {
          with(gutterIcon) { draw(Size(iconSize, iconSize)) }
        }
      }
      // Fold anchors (EditorGutterComponentImpl.drawFoldingAnchor, new UI): a collapsed region's
      // Unfold icon always, an expanded one's Fold icon only while the pointer is over the gutter.
      foldPainter?.let { painter ->
        val iconSize = scale.foldIconSize.dp.toPx()
        translate(
          metrics.gutterWidth - scale.foldingFromRight.dp.toPx(),
          scale.foldIconTop.dp.toPx(),
        ) {
          with(painter) { draw(Size(iconSize, iconSize)) }
        }
      }
    }
    // The inter-line ghost: 0.75 of the icon, at the column's right end too, centred on the line's
    // top edge (paintLineNumbers: `iconX = offset − width`, `iconY = y − height / 2`).
    interLineGhostPainter?.let { painter ->
      val small = iconSize * Breakpoints.INTER_LINE_ICON_SCALE
      translate(metrics.lineNumbersRight - small, -small / 2) {
        with(painter) { draw(Size(small, small), alpha = Islands.breakpointHoverAlpha) }
      }
    }
    // VCS change markers (LineStatusMarkerDrawUtil.paintChangedLines, new UI): a bar rounded at
    // both ends over the changed lines, a short one across the edge of a deletion, each in the
    // scheme's colour for its kind; the part on this line only.
    if (showGutter && changeMarkers.isNotEmpty()) {
      val unit = 1.dp.toPx()
      val left =
        metrics.gutterWidth - (scale.changesAreaFromRight - ChangeMarkers.LEFT_IN_AREA) * unit
      val width = scale.changeWidth * unit
      val lineTop = mapper.visualLineToY(row).toFloat()
      clipRect(0f, 0f, metrics.gutterWidth, size.height) {
        changeMarkers.forEach { range ->
          val color = scheme.color(ChangeMarkers.colorKey(range.marker.type)) ?: return@forEach
          val extra =
            if (range.marker.id == hoveredChange) ChangeMarkers.HOVER_EXTRA_WIDTH * unit else 0f
          val span = ChangeMarkers.paintedSpan(range, mapper, unit, scale.deletedHalfHeight)
          drawRoundRect(
            Color(color),
            Offset(left - extra, span.start - lineTop),
            Size(width + extra, span.endInclusive - span.start),
            CornerRadius((width + extra) / 2),
          )
        }
      }
    }
  }
}

/**
 * The logpoint's block inlay above its line (`XLogpointEditor`'s panel): [icon] centred over the
 * line numbers column and on the gap's height, as the breakpoint's gutter renderer of an
 * `INTER_LINE` breakpoint, and no line number. [box] gets the width in px and draws the "Log:" box;
 * a click right of the gutter belongs to the box's panel, so it moves no caret.
 */
@Composable
private fun LogpointGap(
  gap: Int,
  icon: Painter?,
  metrics: EditorMetrics,
  showGutter: Boolean,
  box: @Composable (availableWidth: Float) -> Unit,
) {
  val density = LocalDensity.current
  BoxWithConstraints(
    Modifier.fillMaxWidth()
      .height(with(density) { gap.toDp() })
      .drawBehind {
        if (!showGutter || icon == null) return@drawBehind
        val iconSize = metrics.gutterScale.iconSize.dp.toPx()
        translate(
          metrics.lineNumbersRight - metrics.gutterScale.iconWidth.dp.toPx(),
          (size.height - iconSize) / 2,
        ) {
          with(icon) { draw(Size(iconSize, iconSize)) }
        }
      }
      .pointerInput(metrics.gutterWidth) {
        awaitEachGesture {
          val down = awaitFirstDown(requireUnconsumed = false)
          if (down.position.x < metrics.gutterWidth) return@awaitEachGesture
          down.consume()
          waitForUpOrCancellation()?.consume()
        }
      },
  ) {
    box(constraints.maxWidth.toFloat())
  }
}

private fun DrawScope.drawEffect(
  highlight: Highlight,
  column: (Int) -> Int,
  x: (Int) -> Float,
  endX: (Int) -> Float,
  metrics: EditorMetrics,
  font: EditorFont,
) {
  val effect = highlight.style.effect ?: return
  val color = Color(highlight.style.effectColor ?: return)
  val from = column(highlight.start)
  val to = column(highlight.end)
  if (to <= from) return
  drawTextEffect(
    effect,
    color,
    x(from),
    endX(to),
    metrics.baseline,
    metrics.lineHeight,
    font,
  )
}

/** The [highlights] of a line for each of its [rows], in the same order. */
internal fun splitByRow(
  highlights: List<Highlight>,
  visual: VisualLines,
  rows: IntRange,
): List<List<Highlight>> {
  val result = rows.map { mutableListOf<Highlight>() }
  for (highlight in highlights) {
    val first =
      if (highlight.wholeLines) rows.first else visual.visualRowOf(highlight.start).coerceIn(rows)
    val last =
      if (highlight.wholeLines) rows.last
      else visual.visualRowOf(highlight.end, beforeWrap = true).coerceIn(first, rows.last)
    for (row in first..last) result[row - rows.first] += highlight
  }
  return result
}

/**
 * The line's text with colors and font styles of the highlights over it; higher layers paint last
 * and win.
 */
internal fun styledLine(
  lineText: String,
  lineStart: Int,
  highlights: List<Highlight>,
): AnnotatedString {
  // One style per piece of text: of two that overlap, Compose shows the one that starts later, not
  // the one added last.
  val styles = arrayOfNulls<SpanStyle>(lineText.length)
  for (highlight in highlights) {
    val style = highlight.style
    if (style.foreground == null && style.fontType == 0) continue
    val span =
      SpanStyle(
        color = style.foreground?.let { Color(it) } ?: Color.Unspecified,
        fontWeight = if (style.isBold) FontWeight.Bold else null,
        fontStyle = if (style.isItalic) FontStyle.Italic else null,
      )
    val from = maxOf(highlight.start - lineStart, 0)
    val to = minOf(highlight.end - lineStart, lineText.length)
    for (index in from until to) styles[index] = styles[index]?.merge(span) ?: span
  }
  val builder = AnnotatedString.Builder(lineText)
  var from = 0
  while (from < styles.size) {
    var to = from + 1
    while (to < styles.size && styles[to] == styles[from]) to++
    styles[from]?.let { builder.addStyle(it, from, to) }
    from = to
  }
  return builder.toAnnotatedString()
}

/** `InlineCodeVisionInlayRenderer`'s `CodeVisionTheme`: dp on both sides of a row's entries. */
private const val VISION_MARGIN = 5

/** `HighlighterLayer.CARET_ROW` */
private const val CARET_ROW_LAYER = 2000

/** `HighlighterLayer.SELECTION` */
private const val SELECTION_LAYER = 6000

/** The signs at the end of a row before a soft wrap and at the start of the next one. */
private const val SIGN_BEFORE_WRAP = "⤦"
private const val SIGN_AFTER_WRAP = "⤥"

/** `DebuggerColors.EXECUTION_LINE_HIGHLIGHTERLAYER` (`HighlighterLayer.SELECTION - 2`). */
private const val EXECUTION_LINE_LAYER = 5998

/** The debugger's line covers the backgrounds below its layer, e.g. a warning's yellow. */
internal fun onExecutionLine(highlights: List<Highlight>): List<Highlight> = highlights.map {
  if (it.layer < EXECUTION_LINE_LAYER && it.style.background != null)
    it.copy(style = it.style.copy(background = null))
  else it
}

// The loops over all highlights are functions of their own: EditorView is longer than Android's
// compiler takes, so a loop in it runs many times slower (issue 710).

/**
 * The highlights with a [Highlight.gutterFill] that shows: not one inside a collapsed region, but
 * one at its edge (`EditorGutterComponentImpl.isLineMarkerVisible`).
 */
@Composable
private fun rememberGutterFills(
  highlights: List<Highlight>,
  folds: List<FoldRegion>,
  kind: EditorKind,
): List<Highlight> =
  remember(Same(highlights), folds, kind) {
    // shortcut: none in a diff, whose two gutters are as wide as each other; when one is missed.
    if (kind != EditorKind.MAIN_EDITOR) return@remember emptyList()
    val collapsed = folds.filter { !it.expanded }
    highlights.ofKind(MarkKind.GUTTER_FILL).filter { mark ->
      collapsed.none { it.start < mark.start && mark.start < it.end }
    }
  }

/** The hints among [highlights], their lists opened and closed as in [switchedLists]. */
private fun hintsIn(highlights: List<Highlight>, switchedLists: Map<Long, Set<Int>>) =
  highlights.ofKind(MarkKind.HINT).map { highlight ->
    val switched = switchedLists[highlight.id] ?: return@map highlight
    highlight.copy(hint = highlight.hint?.switched(switched))
  }

/** A key of `remember` that is equal only for the same [value], not for one with equal content. */
private class Same(private val value: Any) {
  override fun equals(other: Any?) = other is Same && other.value === value

  override fun hashCode() = 0
}

/**
 * The bulb icon's top, in the editor's visible area, as
 * `IntentionHintComponent.getPositionMultiLine` places its panel ([border], [icon], [border] high):
 * centred in the caret line ([lineTop] is the text's top, under any [inlayAbove] such as a
 * logpoint's box) when the line's text starts right of the panel ([roomLeft]); else above the line
 * and its inlays when that fits under the visible top, else under the line (on line 1 it would
 * otherwise go over the tabs).
 */
internal fun bulbTop(
  lineTop: Float,
  lineHeight: Float,
  roomLeft: Boolean,
  icon: Float,
  border: Float,
  inlayAbove: Float = 0f,
): Float {
  val panel = icon + 2 * border
  // getPositionMultiLine's panelAndInlayHeight, with the block inlays above the caret line.
  val panelAndInlay =
    if (inlayAbove > 0) inlayAbove + lineHeight - (inlayAbove - panel) / 2 else panel
  return when {
    roomLeft -> lineTop + (lineHeight - icon) / 2
    lineTop - panelAndInlay >= 0 -> lineTop - panelAndInlay + border
    else -> lineTop + lineHeight + border
  }
}

/** The least room below its line for a popup there: the usages' title, five rows and scope. */
private val FIVE_ROWS = 180.dp

/** JetBrains Client's wait after a caret stop before it asks for the bulb (traced: 280 ms). */
internal const val BULB_DELAY_MILLIS = 280L

/** How long the problem popup stays after the pointer leaves the problem (into the popup). */
internal const val HOVER_HIDE_DELAY_MS = 300L

/** Tells [hover] when the pointer is over its popup, and that a click keeps the popup open. */
private fun Modifier.hoverPopup(hover: EditorHover) =
  pointerInput(hover) {
    awaitPointerEventScope {
      while (true) {
        when (awaitPointerEvent(PointerEventPass.Initial).type) {
          PointerEventType.Press -> hover.keepsHoverPopup = true
          PointerEventType.Enter -> hover.overHoverPopup = true
          PointerEventType.Exit -> hover.overHoverPopup = false
        }
      }
    }
  }

/**
 * IntelliJ's problem popup (`DaemonTooltipWithActionRenderer`): all problem texts at the pointer,
 * separated by thin lines, then the fix as a link with its shortcut (⌥⇧⏎), as JetBrains Client
 * shows it from `HoverTooltip` (docs/plans/problems-view.md, step C), and "More actions ⌥⏎",
 * Alt+Enter's list at the problem. Below them the symbol's documentation, [page]
 * (`EditorHoverInfo`).
 */
@Composable
internal fun ProblemHoverPanel(
  texts: List<AnnotatedString>,
  fix: HoverFix?,
  onFix: (String) -> Unit,
  onMoreActions: () -> Unit,
  modifier: Modifier = Modifier,
  page: (@Composable () -> Unit)? = null,
) {
  val dock = LocalDock.current
  Column(
    if (dock == null)
      modifier
        .tooltipBox(Islands.tooltipBackground, Islands.tooltipBackground)
        .width(IntrinsicSize.Max)
    else
      modifier
        .fillMaxWidth()
        .dockedFrame(dock, Islands.tooltipBackground, Islands.popupBorder)
        .verticalScroll(rememberScrollState()),
  ) {
    ProblemTexts(texts, fix, onFix, onMoreActions)
    page?.invoke()
  }
}

@Composable
private fun ProblemTexts(
  texts: List<AnnotatedString>,
  fix: HoverFix?,
  onFix: (String) -> Unit,
  onMoreActions: () -> Unit,
) {
  val style = LocalClientFonts.current.label()
  Column(Modifier.padding(start = 12.dp, top = 8.dp, end = 12.dp, bottom = 9.dp)) {
    texts.forEachIndexed { index, text ->
      if (index > 0) {
        // LineTooltipRenderer.colorizeSeparators (LineTooltipRenderer.java:284-299): margin-top 6,
        // a 1 px top line in Tooltip.separatorColor, padding-top 6.
        Box(
          Modifier.padding(vertical = 6.dp)
            .fillMaxWidth()
            .height(1.dp)
            .background(Islands.color("Tooltip.separatorColor")),
        )
      }
      BasicText(text, style = LocalClientFonts.current.uiWrappedText())
    }
    if (fix != null) {
      // On a phone both links rarely fit beside each other; the second then goes under the first.
      FlowRow(Modifier.padding(top = 8.dp), Arrangement.spacedBy(16.dp)) {
        HoverLink(fix.text, if (IS_MAC) "⌥⇧⏎" else "Alt+Shift+Enter", style) { onFix(fix.actionId) }
        HoverLink(
          IdeateBundle.message("editor.more.actions"),
          if (IS_MAC) "⌥⏎" else "Alt+Enter",
          style,
          onMoreActions,
        )
      }
    }
  }
}

@Composable
private fun HoverLink(text: String, shortcut: String, style: TextStyle, onClick: () -> Unit) {
  BasicText(
    buildAnnotatedString {
      withStyle(SpanStyle(color = Islands.link)) { append(text) }
      withStyle(SpanStyle(color = Islands.tooltipShortcut)) { append("  $shortcut") }
    },
    Modifier.pointerHoverIcon(PointerIcon.Hand).clickable(onClick = onClick),
    style = style,
  )
}

/** `EditorFragmentRenderer.PREVIEW_LINES`: lines shown above and below the line. */
private const val FRAGMENT_LINES = 5

/** `EditorFragmentRenderer.show`: the first fragment waits this long, later ones don't. */
internal const val FRAGMENT_DELAY_MS = 300L

/**
 * IntelliJ's editor fragment (`EditorFragmentPreviewPanel`): [shownLines] lines of [file] from
 * [firstLine], drawn by a read-only [EditorView], in a 1 px frame of `CODE_LENS_BORDER_COLOR`. Each
 * problem with a stripe mark gets its text in a small warning-coloured label after the end of its
 * last line, as `paintComponent` draws them.
 */
@Composable
private fun EditorFragment(
  file: EditorFile,
  lines: DocumentLines,
  scheme: EditorScheme,
  metrics: EditorMetrics,
  columnsOf: (line: Int) -> RowColumns,
  firstLine: Int,
  shownLines: Int,
  width: Float,
  height: Float,
  /** [fontFor] of the file's editor: the console's font when it is a console. */
  font: EditorFont,
) {
  val density = LocalDensity.current
  val listState = remember(file.path, firstLine) { LazyListState(firstLine) }
  val start = lines.starts[firstLine]
  val lastLine = firstLine + shownLines - 1
  val end = lines.end(lastLine)
  val border =
    scheme.style(listOf(listOf("CODE_LENS_BORDER_COLOR"))).effectColor?.let(::Color)
      ?: Color(scheme.foreground)
  val labelStyle =
    TextStyle(
      fontFamily = LocalClientFonts.current.family(font),
      fontSize = (font.size * 0.8f).sp,
      color = Islands.text,
    )
  val labelBorder = Color(if (LafManager.currentTheme.isDark) 0xFFC8C8C8 else 0xFF808080)
  // One row of labels per line, in the order the problems start.
  val labels =
    file.highlights
      .ofKind(MarkKind.STRIPE)
      .filter { it.start < end && it.end > start }
      .mapNotNull { highlight ->
        val text = highlight.info?.description?.replace(Regex("\\s+"), " ")
        if (text.isNullOrBlank()) null else lines.lineOf(highlight.end) to (highlight.start to text)
      }
      .filter { (line, _) -> line in firstLine..lastLine }
      .groupBy({ it.first }, { it.second })
      .mapValues { (_, found) -> found.sortedBy { it.first }.map { it.second } }
  Box(
    with(density) { Modifier.size(width.toDp(), height.toDp() + 2.dp) }
      .border(1.dp, border)
      .background(Color(scheme.background))
      .padding(1.dp),
  ) {
    EditorView(
      file.copy(
        path = "stripe-fragment:${file.path}",
        // The fragment shows the lines themselves, no sticky lines over them.
        stickyRanges = emptyList(),
        caret = start,
        selectionStart = start,
        selectionEnd = start,
        caretToShow = 0,
        caretFromTop = null,
      ),
      scheme,
      EditorActions(type = {}, key = {}, moveCaret = { _, _, _ -> }, undo = {}, redo = {}),
      Modifier.fillMaxSize(),
      kind = EditorKind.DIFF_SIDE,
      sharedListState = listState,
    )
    for ((line, texts) in labels) {
      val x = metrics.gutterWidth + columnsOf(line).x(lines.end(line) - lines.starts[line])
      val y = (line - firstLine) * metrics.lineHeight + 1
      Row(
        with(density) {
          Modifier.offset(x.toDp() + 9.dp, y.toDp()).height(metrics.lineHeight.toDp() - 2.dp)
        },
        horizontalArrangement = Arrangement.spacedBy(6.dp),
      ) {
        for (text in texts) {
          BasicText(
            text,
            Modifier.fillMaxHeight()
              .background(
                Islands.color("Notification.ToolWindow.warningBackground"),
                RoundedCornerShape(3.dp),
              )
              .border(1.dp, labelBorder, RoundedCornerShape(3.dp))
              .padding(horizontal = 6.dp)
              .wrapContentHeight(),
            style = labelStyle,
            maxLines = 1,
          )
        }
      }
    }
  }
}

/**
 * The stripe's tooltip place: its right edge at the stripe's left ([right]), its middle at
 * [centreY], kept inside the window.
 */
private class LeftOfStripe(private val right: Int, private val centreY: Int) :
  PopupPositionProvider {
  override fun calculatePosition(
    anchorBounds: IntRect,
    windowSize: IntSize,
    layoutDirection: LayoutDirection,
    popupContentSize: IntSize,
  ) =
    windowSize.keep(
      anchorBounds.left + right - popupContentSize.width,
      anchorBounds.top + centreY - popupContentSize.height / 2,
      popupContentSize,
    )
}

/** `HintUtil.createInformationLabel`: `HintHint.Status.Info`'s colours and insets, bold text. */
@Composable
internal fun InformationHint(
  text: AnnotatedString,
  insets: PaddingValues = PaddingValues(start = 12.dp, top = 12.dp, end = 12.dp, bottom = 14.dp),
  background: Color = Islands.tooltipBackground,
  icon: Painter? = null,
) {
  Row(
    Modifier.tooltipBox(background, background).padding(insets),
    horizontalArrangement = Arrangement.spacedBy(6.dp),
  ) {
    icon?.let { Image(it, null, Modifier.size(16.dp)) }
    BasicText(text, style = LocalClientFonts.current.uiWrappedText(weight = FontWeight.Bold))
  }
}

/**
 * The problems of the stripe marks under the pointer (`LineTooltipRenderer`): each one's tooltip
 * text, a line between them, in the same box as the text hover's.
 */
@Composable
internal fun StripeMarksTooltip(texts: List<AnnotatedString>) {
  val style = LocalClientFonts.current.label()
  Column(
    Modifier.tooltipBox(Islands.tooltipBackground, Islands.tooltipBackground)
      .width(IntrinsicSize.Max)
      .padding(start = 12.dp, top = 8.dp, end = 12.dp, bottom = 9.dp),
  ) {
    texts.forEachIndexed { index, text ->
      if (index > 0)
        Box(
          Modifier.padding(vertical = 6.dp)
            .fillMaxWidth()
            .height(1.dp)
            .background(Islands.separator),
        )
      BasicText(text, style = LocalClientFonts.current.uiWrappedText())
    }
  }
}

/** [textTop] of [text] in the family of [font], at the size of its own style. */
fun textTop(baseline: Float, text: TextLayoutResult, font: EditorFont): Float {
  val input = text.layoutInput
  val fontPixels = with(input.density) { input.style.fontSize.toPx() }
  return textTop(baseline, text.firstBaseline, fontPixels, font.shape)
}

/**
 * Where to draw a text in the font of [shape] so its glyphs sit on [baseline]. Skia draws them at
 * the font's ascent rounded to a pixel, but the layout reports the rounded line height less the
 * descent as [firstBaseline]. At density 2, size 12: reported 24.8, drawn at 24; size 13: 26.2 and
 * 27 (issue 850, JetBrains Mono, measured for the sizes 9 to 20 at five densities).
 */
internal fun textTop(
  baseline: Float,
  firstBaseline: Float,
  fontPixels: Float,
  shape: FontShape = FontShape.JETBRAINS_MONO,
): Float {
  val height = shape.height * fontPixels
  // Half of the font's leading is above the letters, all of it in the reported baseline.
  val ascent = firstBaseline + height - floor(height + 0.5f) - shape.leading * fontPixels / 2
  return baseline - floor(ascent + 0.5f)
}

/** A console draws with the console's ligature flag, every other editor with the editor's. */
internal fun usesLigatures(settings: Ligatures, isConsole: Boolean): Boolean =
  if (isConsole) settings.console else settings.editor

/**
 * The font of an editor: the console's when it is a console ([consoleFont] vs [editorFont]), in the
 * editor's own size when it has one ([ownSize]).
 */
internal fun fontFor(isConsole: Boolean, ownSize: Float? = null): EditorFont {
  val font = if (isConsole) consoleFont else editorFont
  return if (ownSize == null) font else font.copy(size = ownSize)
}

private val FONT_SIZE_ACTIONS =
  setOf(
    "EditorIncreaseFontSize",
    "EditorDecreaseFontSize",
    "EditorIncreaseFontSizeGlobal",
    "EditorDecreaseFontSizeGlobal",
    "EditorResetFontSizeGlobal",
  )

/**
 * `ChangeEditorFontSizeAction` and `ResetFontSizeAction` in an editor of this [size], one step from
 * 8 to 40. A size for all editors takes this editor's own away (`EditorImpl.adjustGlobalFontSize`),
 * not that of the others.
 *
 * shortcut: a console and a diff side have no size of their own, so the first two do nothing there;
 * add it when it is asked for.
 */
private fun changeFontSize(actionId: String, size: Float, setOwnSize: (Float?) -> Unit) {
  if (actionId == "EditorResetFontSizeGlobal") {
    resetEditorFontSize()
    return setOwnSize(null)
  }
  val changed = if ("Increase" in actionId) size + 1 else size - 1
  if (changed !in 8f..40f) return
  if (actionId.endsWith("Global")) {
    changeEditorFontSize(changed)
    setOwnSize(null)
  } else setOwnSize(changed.takeIf { it != editorFont.size })
}

/**
 * A line number column's width in px for numbers up to [largest] (`calcLineNumbersAreaWidth`: the
 * text's width in whole units), at least a breakpoint's icon.
 */
internal fun Density.numberColumnWidth(
  largest: Int,
  measurer: TextMeasurer,
  style: TextStyle,
  scale: GutterScale,
): Float {
  // Not size.width: that is already rounded up to a pixel, which makes 15 of 14.4 at density 2.
  val text = measurer.measure("9".repeat(largest.toString().length), style).getLineRight(0)
  return max(scale.iconWidth, (text / density).roundToInt()).dp.toPx()
}

/**
 * The line number size: the editor's own plain font at `max(1f, size + delta)`
 * (`EditorGutterComponentImpl.java`:885-889), the delta from the advanced setting
 * `editor.gutter.linenumber.font.size.delta`, default -1 ([lineNumberFontSizeDelta]).
 */
internal fun lineNumberFontSize(
  font: EditorFont,
  delta: Int = lineNumberFontSizeDelta,
): Float = max(1f, font.size + delta)

/**
 * The row at the top for a saved place that is [offset] pixels into [row]: the nearer whole line,
 * so that none is cut at the top (the two clients' line heights can differ). Example: 4 px into row
 * 27 with 18 px lines is row 27, 12 px into it row 28.
 */
internal fun restoredRow(row: Int, offset: Int, lineHeight: Int): Int =
  if (offset * 2 > lineHeight) row + 1 else row

/** The hover ghost's [line], the pointer's place [at] (for its tooltip) and its [type]. */
private const val INTER_LINE_SHIFT_MS = 300

internal data class BreakpointGhost(val line: Int, val at: Offset, val type: BreakpointHoverType)

/** What the ghost was last asked for: the [spot] and the modifiers that pick its type. */
private data class GhostAsk(val spot: BreakpointSpot, val shift: Boolean, val alt: Boolean)

/**
 * A breakpoint expression's backend document [document] (its embedded editor key [key]) as an
 * embedded editor, for the Log box and the breakpoint balloon. Keys go to the document while it has
 * the focus; [lookup] shows here only when it is this document's.
 */
@Composable
internal fun ExpressionEditor(
  key: String,
  document: EditorFile,
  scheme: EditorScheme,
  actions: EditorActions,
  lookup: Lookup?,
  modifier: Modifier,
  hint: String? = null,
  background: Long? = null,
  /** Stays the same when the field gets a new document, as Evaluate's does. */
  fieldName: String = key,
) =
  EditorView(
    document,
    scheme,
    EditorActions(
      type = actions.type,
      key = actions.key,
      moveCaret = actions.moveCaret,
      undo = actions.undo,
      redo = actions.redo,
      paste = actions.paste,
      pasteSimple = actions.pasteSimple,
      copied = actions.copied,
      deleteToWord = actions.deleteToWord,
      complete = actions.complete,
      lookupKey = actions.lookupKey,
      chooseLookupItem = actions.chooseLookupItem,
    ),
    modifier.reportsFocus(key, actions.focusEmbedded, fieldName),
    lookup?.takeIf { it.path == key },
    textFocus = rememberFieldFocus(fieldName),
    kind = EditorKind.EMBEDDED,
    hint = hint,
    background = background,
  )

/**
 * Tells [focusEmbedded] when embedded editor [key] takes the focus (its key) and when it loses it
 * (null). A new editor's first event says it has no focus: that one is left out, or it would take
 * the keys from the editor that has them.
 */
@Composable
internal fun Modifier.reportsFocus(
  key: String,
  focusEmbedded: (String?) -> Unit,
  fieldName: String = key,
): Modifier {
  var hadFocus by remember(key) { mutableStateOf(false) }
  val fields = LocalWindowFields.current
  val windowFocus = LocalWindowFocus.current
  fun left() {
    if (windowFocus?.embeddedEditor == key) windowFocus.embeddedEditor = null
  }
  if (windowFocus != null) {
    DisposableEffect(windowFocus, key) { onDispose { left() } }
    // Back from another window, whose editor took the keys meanwhile.
    val isWindowFocused = LocalWindowInfo.current.isWindowFocused
    LaunchedEffect(isWindowFocused) { if (isWindowFocused && hadFocus) focusEmbedded(key) }
  }
  return onFocusChanged { focus ->
      fields?.focusChanged(fieldName, focus.hasFocus)
      if (focus.hasFocus) windowFocus?.embeddedEditor = key else left()
      if (focus.hasFocus) focusEmbedded(key) else if (hadFocus) focusEmbedded(null)
      hadFocus = focus.hasFocus
    }
    .modifierLocalProvider(ModifierLocalWithKeys) {
      { edit ->
        focusEmbedded(key)
        edit()
        if (!hadFocus) focusEmbedded(null)
      }
    }
    .pointerInput(key, windowFocus) {
      if (windowFocus == null) return@pointerInput
      awaitPointerEventScope {
        // A click may come before the window has the focus.
        while (true) {
          val event = awaitPointerEvent(PointerEventPass.Initial)
          if (event.type == PointerEventType.Press && hadFocus) focusEmbedded(key)
        }
      }
    }
}

/**
 * Opens the document of breakpoint [key]'s [field] while its field shows and closes it when the
 * field goes (`XLogpointEditor` creates its `XLogpointExpressionEditor` with the box and disposes
 * it with it; `XLightBreakpointPropertiesPanel.dispose` for the balloon's); the document's embedded
 * editor key once shown, else null. A document shown after the field went is closed at once.
 */
@Composable
internal fun expressionDocument(
  key: String,
  field: ExpressionField,
  actions: EditorActions,
): String? {
  var editorKey by remember(key, field) { mutableStateOf<String?>(null) }
  DisposableEffect(key, field) {
    val lock = Any()
    var shownKey: String? = null
    var gone = false
    actions.openExpressionEditor(key, field) { shown ->
      val keep = synchronized(lock) { (!gone).also { if (it) shownKey = shown } }
      if (keep) editorKey = shown else actions.closeExpressionEditor(shown)
    }
    onDispose {
      synchronized(lock) {
          gone = true
          shownKey
        }
        ?.let(actions.closeExpressionEditor)
    }
  }
  return editorKey
}

/** Shift is held and no other modifier, as IntelliJ asks before it extends a selection. */
private val PointerKeyboardModifiers.isOnlyShift
  get() = isShiftPressed && !isCtrlPressed && !isAltPressed && !isMetaPressed
