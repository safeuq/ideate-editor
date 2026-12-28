package io.github.safeuq.ideate.client.ui.component

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.PointerType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.round
import androidx.compose.ui.window.PopupPositionProvider
import io.github.safeuq.ideate.client.ui.IS_MAC
import io.github.safeuq.ideate.client.ui.theme.Islands
import io.github.safeuq.ideate.client.ui.theme.LocalClientFonts
import io.github.safeuq.ideate.client.ui.theme.uiWrappedText
import kotlinx.coroutines.delay

/** Where [HelpTooltip] sits next to its content (`HelpTooltip.Alignment`). */
enum class TooltipAlignment {
  RIGHT,
  LEFT,
  TOP,
  BOTTOM,

  /** Below the point where the mouse came in, the place of a Swing tooltip. */
  CURSOR,
}

/**
 * IntelliJ's `HelpTooltip` with a title and an optional [shortcut] (`HelpTooltip.kt` in
 * platform-api): shows [title] at once when the mouse is over [content] and hides it when the mouse
 * leaves or presses it (the stripe buttons set both delays to 0). A touch never shows it. No
 * description, link or long press yet.
 */
@Composable
fun HelpTooltip(
  title: String,
  alignment: TooltipAlignment,
  modifier: Modifier = Modifier,
  shortcut: String? = null,
  /** How long the mouse has to stay over [content] first; `ide.tooltip.initialDelay` is 1200. */
  delayMillis: Long = 0,
  /** Off while there is nothing to tell, e.g. a name that is not cut. */
  enabled: Boolean = true,
  content: @Composable () -> Unit,
) {
  val hover = remember { TooltipHover() }
  Box(modifier.tooltipHover(hover)) {
    content()
    HelpTooltip(hover, tooltipText(title, shortcut), alignment, delayMillis, enabled)
  }
}

private fun tooltipText(title: String, shortcut: String?) = buildAnnotatedString {
  append(title)
  // HelpTooltip.getShortcutAsHtml: two spaces, then the shortcut in the muted colour.
  if (shortcut != null)
    withStyle(SpanStyle(color = Islands.tooltipShortcut)) { append("  $shortcut") }
}

/** Where the mouse is, for a [HelpTooltip] that can't wrap its content. */
class TooltipHover {
  /** The point where the mouse came in, null when it isn't over the content. */
  var entered by mutableStateOf<Offset?>(null)
    internal set

  var pressed by mutableStateOf(false)
    internal set
}

/** Tells [hover] about the mouse over this component; a finger changes nothing. */
fun Modifier.tooltipHover(hover: TooltipHover): Modifier =
  pointerInput(hover) {
    awaitPointerEventScope {
      while (true) {
        val event = awaitPointerEvent(PointerEventPass.Initial)
        val mouse = event.changes.all { it.type == PointerType.Mouse }
        when {
          !mouse -> Unit
          event.type == PointerEventType.Enter -> hover.entered = event.changes.first().position
          event.type == PointerEventType.Exit -> {
            hover.entered = null
            hover.pressed = false
          }
          event.type == PointerEventType.Press -> hover.pressed = true
        }
      }
    }
  }

/** The tooltip alone, next to the component it is called in, which has the [tooltipHover]. */
@Composable
fun HelpTooltip(
  hover: TooltipHover,
  text: AnnotatedString,
  alignment: TooltipAlignment,
  delayMillis: Long = 0,
  enabled: Boolean = true,
) {
  val entered = hover.entered
  val hovered = entered != null
  var shown by remember { mutableStateOf(delayMillis == 0L) }
  if (delayMillis > 0)
    LaunchedEffect(hovered) {
      shown = false
      if (hovered) {
        delay(delayMillis)
        shown = true
        if (alignment == TooltipAlignment.CURSOR) {
          delay(TOOLTIP_DISMISS_MILLIS)
          shown = false
        }
      }
    }
  if (enabled && entered != null && shown && !hover.pressed)
    AppPopup(TooltipPosition(alignment, LocalDensity.current, entered), focusable = false) {
      TooltipPanel(text)
    }
}

/** `ide.tooltip.initialReshowDelay`: how long the tooltip of a Swing component waits. */
const val SWING_TOOLTIP_DELAY_MILLIS = 500L

/** `ide.helptooltip.regular.dismissDelay` */
private const val TOOLTIP_DISMISS_MILLIS = 10_000L

// IntelliJ's single-line tooltip: HelpTooltip.smallTextBorderInsets (new UI 8, 12, 9, 12),
// ToolTip.borderCornerRadius 4, ToolTip.background and ToolTip.borderColor = feedback-bg =
// layer-2-bg = gray-40, ToolTip.foreground = text-default, ToolTip.shortcutForeground = text-muted.
// No shadow yet (IntelliJ draws one).
/** The tooltip's box around [text], for tooltips that are not tied to one component. */
@Composable
fun TooltipPanel(text: AnnotatedString) {
  Box(
    Modifier.tooltipBox(Islands.tooltipBackground, Islands.tooltipBackground)
      .padding(start = 12.dp, top = 8.dp, end = 12.dp, bottom = 9.dp),
  ) {
    BasicText(text, style = LocalClientFonts.current.uiWrappedText())
  }
}

/** The hint box shared by tooltips and Parameter Info: 4 dp corners, a 1 dp [border]. */
fun Modifier.tooltipBox(background: Color, border: Color): Modifier {
  val shape = RoundedCornerShape(4.dp)
  return clip(shape).background(background).border(1.dp, border, shape)
}

/**
 * `HelpTooltip.Alignment.getPointFor`: 5 dp off the component, 1 dp along it; for `CURSOR` 17 dp
 * (macOS) or 20 dp below the [mouse], above it if it would cover it.
 */
private class TooltipPosition(
  private val alignment: TooltipAlignment,
  density: Density,
  private val mouse: Offset,
) : PopupPositionProvider {
  // HelpTooltip.mouseCursorOffset
  private val belowMouse = with(density) { (if (IS_MAC) 17.dp else 20.dp).roundToPx() }
  private val gap = with(density) { 5.dp.roundToPx() }
  private val along = with(density) { 1.dp.roundToPx() }

  override fun calculatePosition(
    anchorBounds: IntRect,
    windowSize: IntSize,
    layoutDirection: LayoutDirection,
    popupContentSize: IntSize,
  ): IntOffset {
    val point =
      when (alignment) {
        TooltipAlignment.RIGHT -> IntOffset(anchorBounds.right + gap, anchorBounds.top + along)
        TooltipAlignment.LEFT ->
          IntOffset(anchorBounds.left - popupContentSize.width - gap, anchorBounds.top + along)
        TooltipAlignment.TOP ->
          IntOffset(anchorBounds.left + along, anchorBounds.top - gap - popupContentSize.height)
        TooltipAlignment.BOTTOM -> IntOffset(anchorBounds.left + along, anchorBounds.bottom + gap)
        TooltipAlignment.CURSOR -> {
          val at = anchorBounds.topLeft + mouse.round()
          val below = windowSize.keep(at.x, at.y + belowMouse, popupContentSize)
          if (IntRect(below, popupContentSize).contains(at))
            IntOffset(below.x, at.y - popupContentSize.height - gap)
          else below
        }
      }
    return windowSize.keep(point.x, point.y, popupContentSize)
  }
}
