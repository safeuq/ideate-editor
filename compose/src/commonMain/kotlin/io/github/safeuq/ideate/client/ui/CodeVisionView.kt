package io.github.safeuq.ideate.client.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.FirstBaseline
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInParent
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.safeuq.ideate.client.IdeateBundle
import io.github.safeuq.ideate.client.session.CodeVisionEntry
import io.github.safeuq.ideate.client.session.Highlight
import io.github.safeuq.ideate.client.ui.component.AppPopup
import io.github.safeuq.ideate.client.ui.component.PopupPlacement
import io.github.safeuq.ideate.client.ui.component.htmlText
import io.github.safeuq.ideate.client.ui.theme.Islands
import io.github.safeuq.ideate.client.ui.theme.LocalClientFonts
import kotlin.math.roundToInt
import kotlinx.coroutines.delay

/** The entries that show, by place, so that the editor's own menu leaves them alone. */
internal class CodeVisionBounds {
  private val places = mutableMapOf<Long, LayoutCoordinates>()

  /** How wide (px) the entries behind a row's text are; the values of a paused program follow. */
  val widthsBehind = mutableStateMapOf<Int, Int>()

  /** How wide (px) the entries above a row's text are: a selection covers them. */
  val widthsAbove = mutableStateMapOf<Int, Int>()

  fun set(id: Long, coordinates: LayoutCoordinates?) {
    if (coordinates == null) places.remove(id) else places[id] = coordinates
  }

  /** [point] in px of the window. */
  fun contain(point: Offset): Boolean =
    places.values.any { it.isAttached && it.boundsInWindow().contains(point) }
}

/** The column the entries above a line start at: that of its first letter. */
internal fun visionColumn(line: String) = maxOf(0, line.indexOfFirst { it != ' ' && it != '\t' })

/** What the entries of an editor have in common. */
internal class CodeVisionStyle(
  val foreground: Color,
  /** `HintUtil.getSize`: one less than the editor's font size; also the gap between two entries. */
  val fontSize: Float,
  /** From the row's top to the text's baseline, px. */
  val baseline: Float,
)

/**
 * The entries of one line side by side: IntelliJ's `CodeVisionListPainter`, and for the pointer
 * `CodeVisionInlayRendererBase`. A click runs an entry ([clicked] with null), a right click or a
 * long press opens its menu (`CodeVisionContextPopup`), whose rows give [clicked] their action. The
 * place it gets is where the press was, from the row's top left. Without [clicked] they are only
 * drawn.
 */
@Composable
internal fun CodeVisionRow(
  entries: List<Highlight>,
  style: CodeVisionStyle,
  names: Map<String, String>,
  bounds: CodeVisionBounds,
  clicked: ((Highlight, place: Offset, actionId: String?) -> Unit)?,
  modifier: Modifier = Modifier,
) {
  Row(modifier, Arrangement.spacedBy(style.fontSize.dp)) {
    for (highlight in entries) {
      val entry = highlight.codeVision ?: continue
      if (clicked == null) {
        CodeVisionText(entry.copy(zombie = true), style) {}
        continue
      }
      val press = remember(highlight.id) { Press() }
      ContextMenuArea(
        entries = {
          menuOf(entry, names[entry.providerId].orEmpty()) { clicked(highlight, press.place, it) }
        },
        opensMenu = { !entry.zombie },
        modifier =
          Modifier.onGloballyPositioned {
              bounds.set(highlight.id, it)
              press.entry = it.positionInParent()
            }
            .pointerInput(press) {
              awaitPointerEventScope {
                while (true) {
                  val event = awaitPointerEvent(PointerEventPass.Initial)
                  if (event.type == PointerEventType.Press)
                    press.inEntry = event.changes.first().position
                }
              }
            },
      ) {
        CodeVisionText(entry, style) { clicked(highlight, press.place, null) }
      }
      DisposableEffect(highlight.id) { onDispose { bounds.set(highlight.id, null) } }
    }
  }
}

/** Where an entry was last pressed: `codeVisionEntryMouseEventKey`. */
private class Press {
  var entry = Offset.Zero
  var inEntry = Offset.Zero
  val place
    get() = entry + inEntry
}

@Composable
private fun CodeVisionText(entry: CodeVisionEntry, style: CodeVisionStyle, onClick: () -> Unit) {
  val interaction = remember { MutableInteractionSource() }
  val hovered by interaction.collectIsHoveredAsState()
  var tooltipShown by remember { mutableStateOf(false) }
  LaunchedEffect(hovered) {
    tooltipShown = false
    if (!hovered || entry.tooltip.isBlank()) return@LaunchedEffect
    delay(TOOLTIP_DELAY)
    tooltipShown = true
  }
  val active = hovered && !entry.zombie
  var size by remember { mutableStateOf(IntRect.Zero) }
  Row(
    if (entry.zombie) Modifier
    else
      Modifier.onGloballyPositioned { size = IntRect(IntOffset.Zero, it.size) }
        .hoverable(interaction)
        .pointerHoverIcon(PointerIcon.Hand)
        // The keys stay with the editor.
        .focusProperties { canFocus = false }
        .clickable(interaction, indication = null, onClick = onClick),
    Arrangement.spacedBy(ICON_GAP),
    Alignment.CenterVertically,
  ) {
    entry.iconPaths
      .firstOrNull()
      ?.let { LocalIcons.current.painter(it) }
      ?.let { icon ->
        Image(icon, null, Modifier.size(style.fontSize.dp))
      }
    BasicText(
      entry.text,
      Modifier.fillMaxHeight().layout { measurable, constraints ->
        val text = measurable.measure(constraints.copy(minWidth = 0, minHeight = 0))
        val top = style.baseline.roundToInt() - text[FirstBaseline]
        layout(text.width, constraints.maxHeight) { text.place(0, top) }
      },
      TextStyle(
        if (active) Islands.link else style.foreground,
        style.fontSize.sp,
        fontFamily = LocalClientFonts.current.ui,
        textDecoration = if (active) TextDecoration.Underline else null,
      ),
      softWrap = false,
      maxLines = 1,
    )
    if (tooltipShown)
      AppPopup(PopupPlacement(IntOffset(size.width / 2, size.height / 2), 0), focusable = false) {
        StripeMarksTooltip(listOf(htmlText(entry.tooltip)))
      }
  }
}

private fun menuOf(entry: CodeVisionEntry, name: String, chosen: (String) -> Unit) =
  (entry.actions +
      CodeVisionEntry.Action(IdeateBundle.message("codeVision.hide", name), "!Hide") +
      CodeVisionEntry.Action(IdeateBundle.message("codeVision.hide.all"), "!HideAll") +
      CodeVisionEntry.Action(
        IdeateBundle.message("codeVision.configure"),
        CodeVisionEntry.SETTINGS,
      ))
    .map { action ->
      val id = action.id
      MenuItem(action.text, enabled = id != null, onClick = { if (id != null) chosen(id) })
    }

/** `CodeVisionTheme.iconGap`. */
private val ICON_GAP = 2.dp

/** `CodeVisionInlayRendererBase.initialize`, ms. */
private const val TOOLTIP_DELAY = 1000L
