package io.github.safeuq.ideate.client.ui

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.isSpecified
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.PointerType
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.unit.dp
import io.github.safeuq.ideate.client.ui.component.IconButton
import io.github.safeuq.ideate.client.ui.theme.Islands
import kotlinx.coroutines.delay

/**
 * One box of the editor's floating toolbar: [items] are the backend group's actions, for the file
 * tab [path]. [autoHide] is the provider's `autoHideable` (docs/plans/editor-floating-toolbar.md).
 */
/**
 * Whether a pointer event in the editor shows the auto-hiding boxes, as
 * `EditorMouseMotionListener.mouseMoved` does in `EditorFloatingToolbar`.
 *
 * Compose repeats a Move at the same spot when the layout under the pointer changes (the box itself
 * showing or going), so only a move to a new position counts. Deviation D12 (docs/deviations.md): a
 * touch press counts too, since a touch screen sends no moves; a mouse press does not, as in
 * IntelliJ.
 */
internal fun showsFloatingToolbar(
  eventType: PointerEventType,
  pointerType: PointerType?,
  position: Offset?,
  lastPosition: Offset?,
): Boolean =
  when (eventType) {
    PointerEventType.Move -> position != lastPosition
    PointerEventType.Press -> pointerType == PointerType.Touch
    else -> false
  }

data class FloatingToolbar(val path: String, val autoHide: Boolean, val items: List<MenuItem>)

/**
 * IntelliJ's `EditorFloatingToolbar` (`platform/platform-impl/.../editor/toolbar/floating/`): the
 * boxes in a row, 20 dp apart (`FlowLayout(RIGHT, 20, 20)`), placed 40 dp below the editor's top
 * and 40 dp left of the scrollbar by the caller. A box that is not [FloatingToolbar.autoHide] shows
 * while it is in [toolbars]; the others show on each change of [pointerMoves] (a pointer move or a
 * press over the editor) and fade 1500 ms after the last one unless the pointer is over them; a
 * change of [escapes] (Esc in the editor) hides them at once, as `EditorFloatingToolbarComponent`.
 * [pointer] is where the last of those moves was, in the root's pixels.
 */
@Composable
fun EditorFloatingToolbars(
  toolbars: List<FloatingToolbar>,
  pointerMoves: Int,
  escapes: Int,
  modifier: Modifier = Modifier,
  pointer: Offset = Offset.Unspecified,
) {
  if (toolbars.isEmpty()) return
  Row(modifier, horizontalArrangement = Arrangement.spacedBy(20.dp)) {
    toolbars.forEach { toolbar ->
      FloatingToolbarBox(toolbar.autoHide, pointerMoves, escapes, pointer) {
        toolbar.items.forEach { item ->
          val iconPath = item.iconPath ?: return@forEach
          IconButton(
            iconPath,
            item.label,
            item.onClick,
            // ActionToolbarImpl's ActionButtonBorder(2, 1) around a 22 × 22 minimum button.
            Modifier.padding(horizontal = 2.dp, vertical = 1.dp),
            size = 22.dp,
            enabled = item.enabled,
          )
        }
      }
    }
  }
}

/** `AbstractFloatingToolbarComponent` with `TransparentComponentAnimator`'s timings. */
@Composable
private fun FloatingToolbarBox(
  autoHide: Boolean,
  pointerMoves: Int,
  escapes: Int,
  pointer: Offset,
  /** How many keys were typed in the editor: each lets the box fade. */
  keys: Int = 0,
  retentionMillis: Long = RETENTION_TIME_MS,
  content: @Composable RowScope.() -> Unit,
) {
  val interaction = remember { MutableInteractionSource() }
  val hovered by interaction.collectIsHoveredAsState()
  var shown by remember { mutableStateOf(!autoHide) }
  // Esc's hideImmediately: gone at once, no fade, until the next move.
  var hiddenByEscape by remember { mutableStateOf(false) }
  var bounds by remember { mutableStateOf(Rect.Zero) }
  // EditorFloatingToolbarComponent.ignoreMouseMotionRectangle: where the box was when Esc hid it.
  // Moves in there don't show it again, until one outside.
  var ignoredArea by remember { mutableStateOf<Rect?>(null) }
  val opacity by
    animateFloatAsState(
      if (shown) 1f else 0f,
      tween(if (shown) SHOWING_TIME_MS.toInt() else HIDING_TIME_MS.toInt()),
    )
  val visible = !hiddenByEscape && (opacity != 0f || shown)
  if (autoHide) {
    // A move shows it; RETENTION_TIME_MS after the last one it hides, unless held by the pointer.
    LaunchedEffect(pointerMoves, hovered) {
      if (pointerMoves == 0 && !hovered) return@LaunchedEffect
      // Also when only the hover ended, because Esc took the box from under the pointer.
      if (pointer.isSpecified && ignoredArea?.contains(pointer) == true) return@LaunchedEffect
      ignoredArea = null
      shown = true
      hiddenByEscape = false
      if (hovered) return@LaunchedEffect
      delay(SHOWING_TIME_MS + retentionMillis)
      shown = false
    }
    LaunchedEffect(keys) {
      if (keys > 0) shown = false
    }
    LaunchedEffect(escapes) {
      if (escapes == 0) return@LaunchedEffect
      if (visible) ignoredArea = bounds
      shown = false
      hiddenByEscape = true
    }
  }
  if (!visible) return
  Row(
    Modifier.onGloballyPositioned { bounds = it.boundsInRoot() }
      .alpha(opacity)
      .hoverable(interaction)
      .background(
        Islands.color("Toolbar.Floating.background").copy(alpha = BACKGROUND_ALPHA),
        RoundedCornerShape(3.dp),
      )
      // JBUI.CurrentTheme.Toolbar.horizontalToolbarInsets(): insets(5, 7) in the new UI.
      .padding(horizontal = 7.dp, vertical = 5.dp),
    content = content,
  )
}

/**
 * `TextEditorWithPreview.LayoutActionsFloatingToolbar`: without tabs the layout's buttons float at
 * the top right of the editor and its preview. They show when the mouse moves there or a finger
 * touches it (D12), and fade 1400 ms later or as soon as a key is typed.
 */
@Composable
internal fun FloatingPreviewSwitch(
  pointerMoves: () -> Int,
  keys: () -> Int,
  modifier: Modifier,
  content: @Composable () -> Unit,
) =
  Box(modifier) {
    FloatingToolbarBox(
      autoHide = true,
      pointerMoves(),
      escapes = 0,
      Offset.Unspecified,
      keys(),
      retentionMillis = 1400,
    ) {
      content()
    }
  }

/** `TransparentComponentAnimator`'s defaults (FloatingToolbarProvider). */
private const val SHOWING_TIME_MS = 500L
private const val RETENTION_TIME_MS = 1500L
private const val HIDING_TIME_MS = 1000L

/** `JBUI.CurrentTheme.FloatingToolbar.DEFAULT_BACKGROUND_ALPHA` (Popup.DEFAULT_HINT_OPACITY). */
private const val BACKGROUND_ALPHA = 0.55f
