package io.github.safeuq.ideate.client.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.pointer.PointerEvent
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.PointerType
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import io.github.safeuq.ideate.client.IdeateBundle
import io.github.safeuq.ideate.client.session.EditorScheme
import io.github.safeuq.ideate.client.ui.theme.LafManager
import kotlin.math.roundToInt
import kotlin.math.sqrt

/** What [RunToCursorButton] does in a file while its program is paused. */
class RunToCursorActions(
  /** The line of the file the program is at, for Resume in place of Run to Cursor. */
  val executionLine: Int?,
  /** `RunToCursorService.canRunToCursor`: whether the program can run to this line. */
  val canRunTo: (line: Int, answer: (Boolean) -> Unit) -> Unit,
  val runTo: (line: Int) -> Unit,
  val resume: () -> Unit,
)

/**
 * The button at the start of the line under the mouse that runs the paused program to that line
 * (`InlayRunToCursorEditorListener`). Like [InlineValueLinks], one object for [EditorView].
 */
class RunToCursorButton {
  /** Null without a paused program. */
  var actions by mutableStateOf<RunToCursorActions?>(null)
    internal set

  /** [left] in dp from the text's left edge at no scrolling, the [row] that starts [line]. */
  private data class Shown(val line: Int, val row: Int, val left: Int)

  private var shown by mutableStateOf<Shown?>(null)

  /** The line the button was last asked for: a key hides it there until the mouse goes on. */
  private var askedLine: Int? = null

  /** The last mouse move again, for the program's next stop. */
  private var again: () -> Unit = {}

  /** The program stopped at another place, or goes on. */
  internal fun update(next: RunToCursorActions?) {
    actions = next
    hide()
    askedLine = null
    again()
  }

  /** `HintManager.HIDE_BY_ANY_KEY`. */
  internal fun hide() {
    shown = null
  }

  /**
   * [spaceWidth] in px. A mouse that leaves the editor changes nothing, as in IntelliJ, and so the
   * Exit that comes when a popup opens doesn't either.
   */
  internal fun hover(
    event: PointerEvent,
    listState: LazyListState,
    gutterWidth: Float,
    spaceWidth: Float,
    placeOf: (row: Int) -> RunToCursorPlace?,
  ) {
    val change = event.changes.first()
    if (change.type != PointerType.Mouse || event.type != PointerEventType.Move) return
    val position = change.position
    again = again@{
      val actions = actions ?: return@again hide()
      val row =
        listState.layoutInfo.visibleItemsInfo
          .firstOrNull { position.y >= it.offset && position.y < it.offset + it.size }
          ?.index
      val place =
        row?.takeIf { position.x - gutterWidth <= HOVER_SPACES * spaceWidth }?.let(placeOf)
      if (place?.line == askedLine && place != null) return@again
      hide()
      askedLine = place?.line
      val left = place?.left ?: return@again
      val show = { shown = Shown(place.line, place.row, left) }
      if (place.line == actions.executionLine) show()
      else
        actions.canRunTo(place.line) { can ->
          if (can && askedLine == place.line && this.actions === actions) show()
        }
    }
    again()
  }

  /** The button over the editor's text, [topOf] a row in px or null when it is out of view. */
  @Composable
  internal fun Button(gutterWidth: Float, scheme: EditorScheme, topOf: (row: Int) -> Float?) {
    val actions = actions ?: return
    val shown = shown ?: return
    val top = topOf(shown.row) ?: return
    val isExecutionLine = shown.line == actions.executionLine
    val interaction = remember { MutableInteractionSource() }
    val isHovered by interaction.collectIsHoveredAsState()
    val panel = LafManager.currentTheme.color("Panel.background") ?: Color(scheme.background)
    val hint = scheme.style(listOf(listOf("INLINE_PARAMETER_HINT"))).background?.let(::Color)
    val line = scheme.style(listOf(listOf("EXECUTIONPOINT_ATTRIBUTES"))).takeIf { isExecutionLine }
    val hoverColor = hoverColor(hint ?: panel, line?.background?.let(::Color), shown.left < -MARGIN)
    val stroke =
      line
        ?.let { Color(it.foreground ?: scheme.foreground) }
        ?.takeIf { shown.left >= -MARGIN && isStrokeIcon(hoverColor, panel, it) }
    val icon =
      when {
        !isExecutionLine -> "expui/run/runToCursor.svg"
        stroke == null -> "expui/run/resume.svg"
        else -> "colorize/%06X/expui/run/resume_stroke.svg".format(stroke.toArgb() and 0xFFFFFF)
      }
    val name =
      if (isExecutionLine) IdeateBundle.message("debug.resume")
      else IdeateBundle.message("debug.run.to.cursor")
    Box(
      Modifier.semantics { contentDescription = name }
        .offset { IntOffset((gutterWidth + shown.left.dp.toPx()).roundToInt(), top.roundToInt()) }
        .size(SIZE.dp)
        .background(
          if (isHovered) hoverColor else Color.Transparent,
          RoundedCornerShape(CORNER.dp),
        )
        .hoverable(interaction)
        .pointerHoverIcon(PointerIcon.Default)
        // The keys stay with the editor.
        .focusProperties { canFocus = false }
        .clickable(interaction, indication = null) {
          hide()
          if (isExecutionLine) actions.resume() else actions.runTo(shown.line)
        },
      Alignment.Center,
    ) {
      LocalIcons.current.painter(icon)?.let {
        Image(it, contentDescription = null, Modifier.size(16.dp))
      }
    }
  }

  companion object {
    /** `ACTION_BUTTON_SIZE` in dp. */
    internal const val SIZE = 22

    /** `ACTION_BUTTON_GAP` in dp, left and right of the button. */
    private const val GAP = 2

    /** `SHIFT_FOR_VCS_MARKER` in dp. */
    private const val CHANGE_SHIFT = 10

    /** The button in the text starts this far left of it at most, in dp. */
    private const val MARGIN = 6

    private const val CORNER = 4

    /** `debugger.inlayRunToCursor.hover.area`: how many spaces right of the gutter. */
    private const val HOVER_SPACES = 4

    /** `SHOW_INTENTION_BULB_ON_ANOTHER_LINE` in dp: how far the bulb moves right for the button. */
    internal const val BULB_SHIFT = SIZE + GAP

    /** `HintRenderer.BACKGROUND_ALPHA`. */
    private const val HINT_ALPHA = 0.55f

    /**
     * `InlayRunToCursorEditorListener.showHint`: the button's left edge in dp from the text's, for
     * a line whose text starts [textLeft] dp in ([isChanged]: with a VCS marker); before the text
     * or, without room, in the gutter. Null when the gutter has less than [gutterRoom] dp between
     * the line numbers and the text or the button would be over something there ([isTaken]).
     */
    internal fun leftOf(
      textLeft: Float,
      isChanged: Boolean,
      gutterRoom: Float,
      isTaken: (left: Int) -> Boolean,
    ): Int? {
      val shift = if (isChanged) -2 else -8
      if (textLeft >= if (isChanged) 20 else 16) return shift + GAP
      if (!isChanged && gutterRoom + shift < SIZE) return null
      val left = shift - SIZE - if (isChanged) CHANGE_SHIFT else 0
      return if (isTaken(left)) null else left + GAP
    }

    /** `calculateEffectiveHoverColorAndStroke`. */
    private fun hoverColor(hint: Color, line: Color?, isInGutter: Boolean): Color =
      if (isInGutter || line == null) hint else hint.copy(alpha = HINT_ALPHA).compositeOver(line)

    /** `InlayPopupButtonLook.paintIcon`: the icon in the line's text colour. */
    private fun isStrokeIcon(hover: Color, panel: Color, text: Color) =
      distance(hover, panel) > 50 && distance(hover, text) > 250

    /** `ColorUtil.getColorDistance`. */
    private fun distance(first: Color, second: Color): Double {
      val redMean = (first.red + second.red) / 2.0 * 255
      val red = (first.red - second.red) * 255.0
      val green = (first.green - second.green) * 255.0
      val blue = (first.blue - second.blue) * 255.0
      return sqrt(
        (2 + redMean / 256) * red * red +
          4 * green * green +
          (2 + (255 - redMean) / 256) * blue * blue,
      )
    }
  }
}

/**
 * Where the button of [line] goes: the [row] that starts it, [left] as [RunToCursorButton.leftOf].
 */
internal class RunToCursorPlace(val line: Int, val row: Int, val left: Int?)

/** The place for the visual [row] under the mouse; null for a line without text. */
internal fun EditorLatest.runToCursorPlace(
  row: Int,
  metrics: EditorMetrics,
  density: Float,
  columnsOf: (row: Int) -> RowColumns,
): RunToCursorPlace? {
  val line = visual.lineOfRow(row)
  val start = lines.starts[line]
  val indent = lines.text(line).indexOfFirst { !it.isWhitespace() }
  if (indent < 0) return null
  val firstRow = visual.visualRowOf(start)
  // `hasVcsLineMarker`: in a changed range, or beside removed lines.
  val isChanged = changeRanges.any {
    if (it.isEmpty) it.line1 == firstRow || it.line1 == firstRow + 1
    else firstRow >= it.line1 && firstRow < it.line2
  }
  val icons = metrics.iconLefts(gutterIcons[firstRow].orEmpty(), density)
  val left =
    RunToCursorButton.leftOf(
      columnsOf(firstRow).x(visual.columnOf(firstRow, start + indent)) / density,
      isChanged,
      (metrics.gutterWidth - metrics.lineNumbersRight) / density,
    ) { buttonLeft ->
      val from = metrics.gutterWidth + buttonLeft * density
      foldAnchors[line]?.let { lines.lineOf(it.start) == line } == true ||
        icons.any { it < from + RunToCursorButton.SIZE * density && it + 16 * density > from }
    }
  return RunToCursorPlace(line, firstRow, left)
}
