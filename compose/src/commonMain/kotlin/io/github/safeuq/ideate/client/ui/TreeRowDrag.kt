package io.github.safeuq.ideate.client.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerKeyboardModifiers
import androidx.compose.ui.input.pointer.PointerType
import androidx.compose.ui.input.pointer.changedToDown
import androidx.compose.ui.input.pointer.isAltPressed
import androidx.compose.ui.input.pointer.isCtrlPressed
import androidx.compose.ui.input.pointer.isPrimaryPressed
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.findRootCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.round
import androidx.compose.ui.window.PopupPositionProvider
import io.github.safeuq.ideate.client.session.TreeNode
import io.github.safeuq.ideate.client.ui.component.AppPopup
import io.github.safeuq.ideate.client.ui.theme.Islands
import io.github.safeuq.ideate.client.ui.theme.LocalClientFonts
import io.github.safeuq.ideate.client.ui.theme.label
import java.io.File
import kotlin.math.floor
import kotlinx.coroutines.delay

/** What becomes of a tree's rows that the mouse drags. */
class TreeRowDrops(
  /** The rows were let go on the row [target]; [copy]: with the system's copy key held. */
  val onRow: (rows: List<TreeNode>, target: TreeNode, copy: Boolean) -> Unit,
  /** They were let go outside the tree, at [position] in px from the root. */
  val outside: (rows: List<TreeNode>, position: Offset) -> Unit,
  /** Files of this computer were let go on the row [target]. */
  val onFiles: (files: List<File>, target: TreeNode) -> Unit,
)

/**
 * Dragging the selected rows of a tree with the mouse, as JetBrains Client's `DnDClientSource`
 * (`ThinClientDnDSource`) and `DnDClientTarget` (`ThinClientDnDTarget`). A finger scrolls the tree.
 *
 * The gesture belongs to the tree and not to a row: a row that scrolls out of sight is gone.
 *
 * shortcut: the pointer keeps its shape where nothing can be dropped, add it when users miss it.
 */
internal class TreeRowDrag(private val list: LazyListState) {
  var drops: TreeRowDrops? = null

  /** Selects the row [pressed], if it isn't yet, and gives all selected rows. */
  var take: (pressed: Int) -> List<TreeNode> = { emptyList() }
  var nodeOf: (id: Int) -> TreeNode? = { null }

  /** The rows on their way, from top to bottom; empty: none. */
  var rows by mutableStateOf(emptyList<TreeNode>())
    private set

  /** The system's file manager drags files over the tree. */
  private var isUnderFiles by mutableStateOf(false)

  /** In px from the tree's top left corner. */
  var pointer by mutableStateOf(Offset.Zero)
    private set

  private var coordinates: LayoutCoordinates? = null

  private val size
    get() = coordinates?.takeIf { it.isAttached }?.size ?: IntSize.Zero

  private fun isInside(position: Offset) =
    position.x >= 0 && position.y >= 0 && position.x < size.width && position.y < size.height

  /**
   * The row at [y], `TreeUtil`'s closest path: above the first row the first; none below the last.
   */
  private fun rowAt(y: Float) =
    list.layoutInfo.let { layout ->
      layout.visibleItemsInfo.firstOrNull { y < it.offset + it.size - layout.viewportStartOffset }
    }

  /**
   * The row they would drop on. `ThinClientDnDTarget.isApplicableFor`: a single row not on itself;
   * whatever else is wrong with a target, the backend says.
   */
  private val targetRow by derivedStateOf {
    if (rows.isEmpty() && !isUnderFiles || !isInside(pointer)) null
    else rowAt(pointer.y)?.takeIf { it.key != rows.singleOrNull()?.id }
  }

  private fun cancel() {
    rows = emptyList()
  }

  private fun finish(modifiers: PointerKeyboardModifiers) {
    val dragged = rows
    if (dragged.isEmpty()) return
    val target = targetRow?.let { nodeOf(it.key as Int) }
    val drops = checkNotNull(drops) { "Rows dragged in a tree without drops" }
    if (target != null) drops.onRow(dragged, target, copiesRows(modifiers))
    else if (!isInside(pointer))
      coordinates?.takeIf { it.isAttached }?.let { drops.outside(dragged, it.localToRoot(pointer)) }
  }

  /** Files from the file manager are marked and dropped like rows. */
  val files =
    object : FileDropTarget {
      override fun moved(position: Offset) {
        val list = coordinates?.takeIf { it.isAttached } ?: return
        pointer = list.localPositionOf(list.findRootCoordinates(), position)
        isUnderFiles = true
      }

      override fun left() {
        isUnderFiles = false
      }

      override fun dropped(position: Offset, files: List<File>): Boolean {
        moved(position)
        val target = targetRow?.let { nodeOf(it.key as Int) }
        left()
        if (target == null) return false
        drops?.onFiles(files, target) ?: return false
        return true
      }
    }

  /** On the list of the rows. */
  fun gesture(): Modifier =
    Modifier.onGloballyPositioned { coordinates = it }
      .pointerInput(this) {
        awaitEachGesture {
          val down =
            awaitPointerEvent(PointerEventPass.Initial).changes.firstOrNull { it.changedToDown() }
              ?: return@awaitEachGesture
          if (down.type != PointerType.Mouse || !currentEvent.buttons.isPrimaryPressed)
            return@awaitEachGesture
          val pressed = rowAt(down.position.y)?.key as Int? ?: return@awaitEachGesture
          followDrag(
            down,
            start = {
              pointer = down.position
              if (drops != null) rows = take(pressed)
            },
            move = { pointer = it },
            finish = ::finish,
            cancel = ::cancel,
          )
        }
      }
      // DnDEvent.DropTargetHighlightingType.RECTANGLE: as wide as the tree in sight.
      .drawWithContent {
        drawContent()
        val row = targetRow ?: return@drawWithContent
        val top = (row.offset - list.layoutInfo.viewportStartOffset).toFloat()
        val line = 1.dp.toPx()
        drawRect(
          Islands.color("DragAndDrop.rowBackground"),
          Offset(0f, top),
          Size(size.width, row.size.toFloat()),
        )
        drawRect(
          Islands.color("DragAndDrop.borderColor"),
          Offset(line / 2, top + line / 2),
          Size(size.width - line, row.size - line),
          style = Stroke(line),
        )
      }

  /** Around the tree and its search field: Escape ends a drag without a drop. */
  fun escape(): Modifier = Modifier.onPreviewKeyEvent { event ->
    val isEscape =
      rows.isNotEmpty() && event.key == Key.Escape && event.type == KeyEventType.KeyDown
    if (isEscape) cancel()
    isEscape
  }

  /** The picture at the pointer, and `SmoothAutoScroller`: the tree scrolls near its edges. */
  @Composable
  fun Overlay(scroll: SidewaysScroll) {
    if (rows.isEmpty() && !isUnderFiles) return
    val density = LocalDensity.current
    LaunchedEffect(density) {
      while (true) {
        delay(SCROLL_INTERVAL)
        if (isInside(pointer))
          with(density) {
            fun step(steps: Int, at: Float, length: Int) =
              edgeScroll(steps, at.toDp().value, length.toDp().value).dp.toPx()
            scroll.scrollable.dispatchRawDelta(step(3, pointer.x, size.width))
            list.dispatchRawDelta(step(5, pointer.y, size.height))
          }
      }
    }
    val first = rows.firstOrNull() ?: return
    AppPopup(UpLeftOf(pointer), focusable = false) {
      // DnDClientSource.createDraggedImage: a label with the first row's name alone.
      BasicText(
        first.fragments.firstOrNull()?.text.orEmpty(),
        Modifier.alpha(PICTURE_OPACITY).background(Islands.islandBackground),
        style = LocalClientFonts.current.label(),
        maxLines = 1,
      )
    }
  }
}

/** `DnDConstants.ACTION_COPY`: the system's key for it is ⌥ on a Mac, else Ctrl. */
internal fun copiesRows(modifiers: PointerKeyboardModifiers, isMac: Boolean = IS_MAC): Boolean =
  if (isMac) modifiers.isAltPressed else modifiers.isCtrlPressed

/**
 * `SmoothAutoScroller.getDelta`: how far to scroll each 10 ms with the pointer at [value] of
 * [length], faster towards the edge. With 5 [steps]: 0 more than 25 from the edge, 9 at 10, 25 at
 * it.
 */
internal fun edgeScroll(steps: Int, value: Float, length: Float): Int {
  val zone = minOf(steps * SCROLL_MARGIN, length / 2)
  val before = (zone - value) / SCROLL_MARGIN
  val after = (value - (length - zone)) / SCROLL_MARGIN
  return if (before > 0) -floor(before * before).toInt()
  else if (after > 0) floor(after * after).toInt() else 0
}

/** A popup whose bottom right corner is at [point] of its parent. */
private class UpLeftOf(private val point: Offset) : PopupPositionProvider {
  override fun calculatePosition(
    anchorBounds: IntRect,
    windowSize: IntSize,
    layoutDirection: LayoutDirection,
    popupContentSize: IntSize,
  ) =
    anchorBounds.topLeft + point.round() -
      IntOffset(popupContentSize.width, popupContentSize.height)
}

private const val SCROLL_INTERVAL = 10L
private const val SCROLL_MARGIN = 5f
private const val PICTURE_OPACITY = .7f
