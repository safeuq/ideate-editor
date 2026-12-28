package io.github.safeuq.ideate.client.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.input.pointer.AwaitPointerEventScope
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.PointerInputChange
import androidx.compose.ui.input.pointer.PointerKeyboardModifiers
import androidx.compose.ui.input.pointer.PointerType
import androidx.compose.ui.input.pointer.changedToDown
import androidx.compose.ui.input.pointer.isPrimaryPressed
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.round
import io.github.safeuq.ideate.client.IdeateBundle
import io.github.safeuq.ideate.client.ui.component.TooltipPanel
import io.github.safeuq.ideate.client.ui.theme.Islands
import io.github.safeuq.ideate.client.ui.theme.LocalClientFonts
import io.github.safeuq.ideate.client.ui.theme.label

/**
 * A value of the variables, or selected text of the editor, on its way to the variables, where it
 * becomes a watch (`XWatchesViewImpl`'s `DnDNativeTarget` part). Positions are px in the window.
 */
class WatchDrag {
  /** The variables on screen: a drop within [bounds] calls [add] with the dragged text. */
  class Target(val bounds: Rect, val add: (text: String) -> Unit)

  internal class Dragged(
    val text: String,
    val iconPath: String?,
    /** Where a drop would change nothing: the value's own row. */
    val own: Rect?,
    val drop: (Target) -> Unit,
  )

  /** Null while no variables show. */
  internal var target: Target? = null

  internal var dragged by mutableStateOf<Dragged?>(null)

  internal var pointer by mutableStateOf(Offset.Zero)

  /** The editor ([InlineValueLinks]) the text would drop in, and the pointer in it, in px. */
  internal var overEditor by mutableStateOf<Pair<InlineValueLinks, Offset>?>(null)

  /** The editors on screen that take part in drags of text. */
  internal val editors = mutableSetOf<InlineValueLinks>()

  /** `XWatchesViewImpl.update`: not on the value itself. */
  internal val reached: Target?
    get() = target?.takeIf {
      it.bounds.contains(pointer) && dragged?.own?.contains(pointer) != true
    }
}

internal val LocalWatchDrag = staticCompositionLocalOf { WatchDrag() }

/** [content] with a [WatchDrag] of its own, whose picture is drawn over it. */
@Composable
internal fun WatchDragArea(content: @Composable () -> Unit) {
  val drag = remember { WatchDrag() }
  CompositionLocalProvider(LocalWatchDrag provides drag) { content() }
  // In the editor a caret shows the place, and the picture would cover the text.
  val dragged = drag.dragged?.takeIf { drag.target != null && drag.overEditor == null } ?: return
  var origin by remember { mutableStateOf(Offset.Zero) }
  Box(Modifier.fillMaxSize().onGloballyPositioned { origin = it.positionInWindow() }) {
    Column(
      Modifier.offset {
        val beside = PICTURE_OFFSET.dp.toPx()
        (drag.pointer - origin + Offset(beside, beside)).round()
      },
      verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
      // DnDAwareTree.createDragImage: the row, a little transparent.
      Row(
        Modifier.alpha(PICTURE_OPACITY).background(Islands.islandBackground),
        horizontalArrangement = Arrangement.spacedBy(Islands.treeTextGap),
        verticalAlignment = Alignment.CenterVertically,
      ) {
        dragged.iconPath
          ?.let { LocalIcons.current.painter(it) }
          ?.let { Image(it, contentDescription = null, Modifier.size(16.dp)) }
        BasicText(
          dragged.text.lineSequence().first().take(MAX_PICTURE_LENGTH),
          style = LocalClientFonts.current.label(),
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
        )
      }
      if (drag.reached != null)
        TooltipPanel(AnnotatedString(IdeateBundle.message("debug.watch.drop")))
    }
  }
}

/**
 * Follows the mouse from [down] until it is let go; [inWindow] turns its position into one in the
 * window. [over] hears of each move of the drag; let go outside the variables, [dropped] gets the
 * place. Without [WatchDrag.dragged] (Escape) the rest of the drag does nothing.
 */
internal suspend fun AwaitPointerEventScope.followToWatches(
  drag: WatchDrag,
  down: PointerInputChange,
  inWindow: (Offset) -> Offset,
  over: (Offset) -> Unit = {},
  dropped: (Offset, PointerKeyboardModifiers) -> Unit = { _, _ -> },
  start: () -> WatchDrag.Dragged?,
) {
  var isStarted = false
  try {
    while (true) {
      val event = awaitPointerEvent(PointerEventPass.Initial)
      // The wheel scrolls the text under the drag.
      if (event.type == PointerEventType.Scroll) continue
      val change = event.changes.firstOrNull { it.id == down.id } ?: break
      drag.pointer = inWindow(change.position)
      if (!isStarted) {
        if (!change.pressed) break
        val moved = (change.position - down.position).getDistance() / density
        if (moved < DRAG_DEAD_ZONE) continue
        drag.dragged = start() ?: break
        isStarted = true
      }
      change.consume()
      val dragged = drag.dragged
      if (dragged != null) over(change.position)
      if (!change.pressed) {
        val target = drag.reached
        if (target != null) dragged?.drop?.invoke(target)
        else if (dragged != null) dropped(change.position, event.keyboardModifiers)
        break
      }
    }
  } finally {
    drag.dragged = null
    drag.overEditor = null
  }
}

/**
 * `XDebuggerTreePanel`'s `DnDSource`: a row that the mouse drags; [start] gives what it holds, null
 * when it can't be dragged. A finger scrolls the tree.
 */
internal fun Modifier.dragsToWatches(
  key: Any,
  drag: WatchDrag,
  start: (own: Rect) -> WatchDrag.Dragged?,
): Modifier = composed {
  var bounds by remember { mutableStateOf(Rect.Zero) }
  // Not the bounds' corner: those are cut where the row is scrolled out of the tree.
  var origin by remember { mutableStateOf(Offset.Zero) }
  val currentStart by rememberUpdatedState(start)
  onGloballyPositioned {
      bounds = it.boundsInWindow()
      origin = it.positionInWindow()
    }
    .pointerInput(key, drag) {
      awaitEachGesture {
        val down =
          awaitPointerEvent(PointerEventPass.Initial).changes.firstOrNull { it.changedToDown() }
            ?: return@awaitEachGesture
        if (down.type != PointerType.Mouse || !currentEvent.buttons.isPrimaryPressed)
          return@awaitEachGesture
        followToWatches(drag, down, { origin + it }) { currentStart(bounds) }
      }
    }
}

/** `DragSource.getDragThreshold`. */
private const val DRAG_DEAD_ZONE = 5f

/** The picture is beside the pointer, so that the row under it stays visible. */
private const val PICTURE_OFFSET = 8
private const val PICTURE_OPACITY = .7f
private const val MAX_PICTURE_LENGTH = 100
