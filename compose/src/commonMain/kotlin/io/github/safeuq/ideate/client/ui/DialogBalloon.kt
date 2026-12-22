package io.github.safeuq.ideate.client.ui

import androidx.compose.foundation.layout.padding
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.dp

/**
 * A dialog-mode balloon (`PopupFactoryImpl.createDialogBalloonBuilder`, `BalloonImpl`): [fill] with
 * a 1 px [border], `DIALOG_ARC` corners and a top/bottom pointer, then the content panel's insets
 * (8 on the sides, 5 plus the pointer at its end, both measured). [pointerAtBottom] is
 * `Balloon.Position.above` (the rename balloon over a tab), else `below` (the breakpoint editor
 * under its line).
 */
internal fun Modifier.dialogBalloon(fill: Color, border: Color, pointerAtBottom: Boolean = false) =
  drawBehind {
    val shape =
      balloonShape(POINTER_LENGTH.toPx(), POINTER_WIDTH.toPx(), ARC.toPx(), pointerAtBottom)
    drawPath(shape, fill)
    drawPath(shape, border, style = Stroke(1.dp.toPx()))
  }
  .padding(
    start = 8.dp,
    top = if (pointerAtBottom) 5.dp else POINTER_LENGTH + 5.dp,
    end = 8.dp,
    bottom = if (pointerAtBottom) POINTER_LENGTH + 5.dp else 5.dp,
  )

/** `BalloonImpl.DIALOG_TOPBOTTOM_POINTER_LENGTH` and `_WIDTH`, and `DIALOG_ARC`. */
private val POINTER_LENGTH = 16.dp
private val POINTER_WIDTH = 24.dp
private val ARC = 6.dp

/**
 * The balloon's outline (`BalloonImpl.Below.getPointingShape`, and `Above`'s mirror of it): the
 * pointer's tip at the top centre, or the bottom centre with [pointerAtBottom], and the body with
 * quadratic corners of [arc].
 */
private fun DrawScope.balloonShape(
  pointerLength: Float,
  pointerWidth: Float,
  arc: Float,
  pointerAtBottom: Boolean,
) =
  Path().apply {
    val right = size.width
    val centre = right / 2
    val top = if (pointerAtBottom) 0f else pointerLength
    val bottom = if (pointerAtBottom) size.height - pointerLength else size.height
    moveTo(arc, top)
    if (!pointerAtBottom) {
      lineTo(centre - pointerWidth / 2, top)
      lineTo(centre, 0f)
      lineTo(centre + pointerWidth / 2, top)
    }
    lineTo(right - arc, top)
    quadraticTo(right, top, right, top + arc)
    lineTo(right, bottom - arc)
    quadraticTo(right, bottom, right - arc, bottom)
    if (pointerAtBottom) {
      lineTo(centre + pointerWidth / 2, bottom)
      lineTo(centre, size.height)
      lineTo(centre - pointerWidth / 2, bottom)
    }
    lineTo(arc, bottom)
    quadraticTo(0f, bottom, 0f, bottom - arc)
    lineTo(0f, top + arc)
    quadraticTo(0f, top, arc, top)
    close()
  }
