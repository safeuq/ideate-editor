package io.github.safeuq.ideate.client.ui.lux

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.absoluteOffset
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import io.github.safeuq.ideate.client.session.LuxDialog
import io.github.safeuq.ideate.client.session.PopupRow
import io.github.safeuq.ideate.client.ui.component.ArrowButton
import kotlin.math.roundToInt

/** What a dialog's surface and the row cut out of it ([DialogButtonRow]) share. */
internal class DialogParts(val input: DialogRowInput) {
  var frame by mutableStateOf<LuxFrame?>(null)
  val focus = FocusRequester()
}

/** The content's part above [height] pixels: it keeps its size, the rest isn't shown. */
internal fun Modifier.cutBelow(height: Float) =
  clipToBounds().layout { measurable, _ ->
    val placeable = measurable.measure(Constraints())
    layout(placeable.width, minOf(placeable.height, height.roundToInt())) { placeable.place(0, 0) }
  }

/**
 * [row] of [dialog] in a window too narrow for the dialog: its buttons cut out of the backend's
 * picture, as the stacked Build window does ([LuxCell]), and an arrow button with a list of those
 * that don't fit.
 */
@Composable
internal fun DialogButtonRow(dialog: LuxDialog, row: DialogRow, parts: DialogParts, fit: Float) {
  val frame = parts.frame ?: return
  val input = parts.input
  // With other buttons, or none, an open list is out of date.
  DisposableEffect(row.hidden.map { it.copy(focused = false) }) {
    onDispose { input.listOpen.value = false }
  }
  LuxScale {
    Box(Modifier.fillMaxWidth().height((row.rest.height * fit).dp)) {
      if (row.rest.width > 0f) Cut(dialog, frame, row.rest, 0f, parts, fit)
      for (piece in row.pieces) Cut(dialog, frame, piece.source, piece.left, parts, fit)
      row.arrowLeft?.let { left ->
        val density = LocalDensity.current
        CompositionLocalProvider(
          LocalDensity provides Density(density.density * fit, density.fontScale),
        ) {
          ArrowButton(
            row.hidden.map { cell ->
              PopupRow(null, cell.text, enabled = cell.enabled, onChoose = { input.press(cell) })
            },
            Modifier.absoluteOffset((left + BUTTON_INSET).dp, BUTTON_INSET.dp),
            input.listOpen,
            focusShown = row.hidden.any { it.focused },
          )
        }
      }
    }
  }
}

/** The part [source] of the dialog's picture, [left] from the window's edge, with its pointer. */
@Composable
private fun Cut(
  dialog: LuxDialog,
  frame: LuxFrame,
  source: Rect,
  left: Float,
  parts: DialogParts,
  fit: Float,
) {
  val density = LocalDensity.current.density
  Canvas(
    Modifier.absoluteOffset((left * fit).dp, 0.dp)
      .size((source.width * fit).dp, (source.height * fit).dp)
      .luxPointer(
        dialog,
        fit,
        parts.input::send,
        parts.focus,
        IntOffset(source.left.roundToInt(), source.top.roundToInt()),
      ),
  ) {
    frame.painted
    drawImage(
      frame.bitmap,
      IntOffset((source.left * density).roundToInt(), (source.top * density).roundToInt()),
      IntSize((source.width * density).roundToInt(), (source.height * density).roundToInt()),
      dstSize = IntSize(size.width.roundToInt(), size.height.roundToInt()),
    )
  }
}
