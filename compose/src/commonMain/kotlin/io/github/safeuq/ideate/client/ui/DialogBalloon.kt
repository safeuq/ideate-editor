package io.github.safeuq.ideate.client.ui

import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.shadow.Shadow
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalGraphicsContext
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.offset
import androidx.compose.ui.window.PopupPositionProvider
import io.github.safeuq.ideate.client.ui.component.AppPopup
import io.github.safeuq.ideate.client.ui.component.LinePlacement
import io.github.safeuq.ideate.client.ui.component.LocalDock
import io.github.safeuq.ideate.client.ui.component.dockedFrame
import io.github.safeuq.ideate.client.ui.theme.Islands
import kotlin.math.ceil

/**
 * A dialog-mode balloon (`PopupFactoryImpl.createDialogBalloonBuilder`, `BalloonImpl`): [fill] with
 * a 1 px [border], `DIALOG_ARC` corners and a top/bottom pointer, then the content panel's insets
 * (8 on the sides, 5 plus the pointer at its end, both measured). [pointerAtBottom] is
 * `Balloon.Position.above` (the rename balloon over a tab), else `below` (the breakpoint editor
 * under its line). A plain balloon has a smaller pointer and [arc]; [pointerX] is the pointer's tip
 * in px, null for the middle. Docked ([LocalDock]) it is a [dockedFrame] without a pointer.
 *
 * Its shadow goes past its bounds, so a balloon in a popup needs [BalloonPopup].
 */
@Composable
internal fun Modifier.dialogBalloon(
  fill: Color,
  border: Color,
  pointerAtBottom: Boolean = false,
  pointerLength: Dp = POINTER_LENGTH,
  pointerWidth: Dp = POINTER_WIDTH,
  arc: Dp = ARC,
  pointerX: Float? = null,
): Modifier {
  LocalDock.current?.let {
    return dockedFrame(it, fill, Islands.popupBorder).padding(8.dp, 5.dp)
  }
  val shadows = LocalGraphicsContext.current.shadowContext
  val shape =
    remember(pointerLength, pointerWidth, arc, pointerAtBottom, pointerX) {
      BalloonShape(pointerLength, pointerWidth, arc, pointerAtBottom, pointerX)
    }
  return drawWithCache {
      val unit = shadowUnit()
      val outline = shape.createOutline(size, layoutDirection, this).path
      val shadow =
        shadows.createDropShadowPainter(
          shape,
          Shadow((BLUR_RADIUS * unit).toDp(), Color.Black, alpha = SHADOW_OPACITY),
        )
      // ShadowBorderPainter.createShadow: the whole component, with its insets, gets 12 px wider.
      val insets = SHADOW_INSETS.toPx()
      val scale = 1 + SHADOW_SIZE * unit / (size.width + 2 * insets)
      onDrawBehind {
        withTransform(
          {
            translate(-5 * unit, 2 * unit)
            scale(scale, scale, Offset(-insets, -insets))
          },
        ) {
          with(shadow) { draw(size) }
        }
        drawPath(outline, fill)
        drawPath(outline, border, style = Stroke(1.dp.toPx()))
      }
    }
    .padding(
      start = 8.dp,
      top = if (pointerAtBottom) 5.dp else pointerLength + 5.dp,
      end = 8.dp,
      bottom = if (pointerAtBottom) pointerLength + 5.dp else 5.dp,
    )
}

/** `BalloonImpl.DIALOG_TOPBOTTOM_POINTER_LENGTH` and `_WIDTH`, and `DIALOG_ARC`. */
private val POINTER_LENGTH = 16.dp
private val POINTER_WIDTH = 24.dp
private val ARC = 6.dp

/**
 * `ide.balloon.shadow.size` 24: the insets around a balloon, and half of it in
 * `ShadowBorderPainter.createShadow`, there in the screen's own pixels.
 */
private val SHADOW_INSETS = 24.dp
private const val SHADOW_SIZE = 12
private const val SHADOW_OPACITY = .2f

/** The blur radius with the spread of `ShadowBorderPainter.blurAlpha`'s average over 24 px. */
private const val BLUR_RADIUS = 11

/** The farthest a shadow goes past its balloon: 12 px wider, 2 px lower, half of the blur's 24. */
private const val SHADOW_REACH = 26

/**
 * The size of one of the shadow's pixels: a screen's, up to 2x; on a denser one as big as there.
 */
private fun Density.shadowUnit() = maxOf(1f, density / 2)

/**
 * An [AppPopup] for a [dialogBalloon], with room for the shadow around it, but not beyond its
 * pointer's tip, which the shadow does not reach. [position] places the balloon itself, which
 * leaves that room to the window's edges too (`BalloonImpl.getUpdatedBounds`). A press in the room
 * is one outside the balloon. Docked ([LocalDock]) there is no shadow and no room.
 *
 * shortcut: that press closes the balloon but does not reach what is under it, as it does in
 * IntelliJ; draw the shadow in the owner's window when that is missed.
 */
@Composable
internal fun BalloonPopup(
  position: PopupPositionProvider,
  onDismissRequest: (() -> Unit)? = null,
  focusable: Boolean = true,
  docks: Boolean = false,
  pointerAtBottom: () -> Boolean = { false },
  content: @Composable () -> Unit,
) {
  val room = with(LocalDensity.current) { ceil(SHADOW_REACH * shadowUnit()).toInt() }
  val dismiss by rememberUpdatedState(onDismissRequest)
  val belowLine = position as? LinePlacement
  val beside = BesideShadow(belowLine?.elsewhere ?: position, room, pointerAtBottom)
  AppPopup(
    belowLine?.copy(elsewhere = beside) ?: beside,
    onDismissRequest,
    focusable,
    docks = docks,
  ) {
    if (LocalDock.current != null) return@AppPopup content()
    Box(
      Modifier.pointerInput(room) {
          awaitEachGesture {
            val press = awaitFirstDown(requireUnconsumed = false).position
            val top = if (pointerAtBottom()) room else 0
            val balloon =
              Rect(
                Offset(room.toFloat(), top.toFloat()),
                Size(size.width - 2f * room, size.height.toFloat() - room),
              )
            if (press !in balloon) dismiss?.invoke()
          }
        }
        .layout { measurable, constraints ->
          val balloon = measurable.measure(constraints.offset(-2 * room, -room))
          layout(balloon.width + 2 * room, balloon.height + room) {
            balloon.place(room, if (pointerAtBottom()) room else 0)
          }
        },
    ) {
      content()
    }
  }
}

/** [position] for a balloon with [room] px at its sides and at the end without the pointer. */
internal data class BesideShadow(
  val position: PopupPositionProvider,
  val room: Int,
  val pointerAtBottom: () -> Boolean,
) : PopupPositionProvider {
  override fun calculatePosition(
    anchorBounds: IntRect,
    windowSize: IntSize,
    layoutDirection: LayoutDirection,
    popupContentSize: IntSize,
  ): IntOffset {
    // The balloon's place in the window without the room.
    val place =
      position.calculatePosition(
        anchorBounds.translate(-room, -room),
        IntSize(windowSize.width - 2 * room, windowSize.height - 2 * room),
        layoutDirection,
        IntSize(popupContentSize.width - 2 * room, popupContentSize.height - room),
      )
    // Asked after that: placing the balloon turns its pointer.
    return place + IntOffset(0, if (pointerAtBottom()) 0 else room)
  }
}

/**
 * The balloon's outline (`BalloonImpl.Below.getPointingShape`, and `Above`'s mirror of it): the
 * pointer's tip at [pointerX] on the top, or on the bottom with [pointerAtBottom], and the body
 * with quadratic corners of [arc].
 */
private class BalloonShape(
  private val pointerLength: Dp,
  private val pointerWidth: Dp,
  private val arc: Dp,
  private val pointerAtBottom: Boolean,
  private val pointerX: Float?,
) : Shape {
  override fun createOutline(size: Size, layoutDirection: LayoutDirection, density: Density) =
    with(density) {
      Outline.Generic(
        balloonPath(
          size,
          pointerLength.toPx(),
          pointerWidth.toPx(),
          arc.toPx(),
          pointerAtBottom,
          pointerX ?: (size.width / 2),
        ),
      )
    }
}

private fun balloonPath(
  size: Size,
  pointerLength: Float,
  pointerWidth: Float,
  arc: Float,
  pointerAtBottom: Boolean,
  pointerX: Float,
) =
  Path().apply {
    val right = size.width
    // The pointer starts after the corner's curve.
    val side = minOf(arc + pointerWidth / 2, right / 2)
    val centre = pointerX.coerceIn(side, right - side)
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
