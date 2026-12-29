package io.github.safeuq.ideate.client.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.PointerType
import androidx.compose.ui.input.pointer.isCtrlPressed
import androidx.compose.ui.input.pointer.isMetaPressed
import androidx.compose.ui.input.pointer.isPrimaryPressed
import androidx.compose.ui.input.pointer.isShiftPressed
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalViewConfiguration
import kotlin.time.TimeMark
import kotlin.time.TimeSource

/**
 * The chosen [rows] of a list with `ListSelectionModel.MULTIPLE_INTERVAL_SELECTION`. [lead] is the
 * row chosen last, from which the arrow keys go; a range starts at [anchor].
 */
internal data class RowSelection(
  val lead: Int = 0,
  val anchor: Int = lead,
  val rows: Set<Int> = setOf(lead),
) {
  /** Shift+click or a drag: the rows from [anchor] to [row]. */
  fun upTo(row: Int) = RowSelection(row, anchor, (minOf(anchor, row)..maxOf(anchor, row)).toSet())

  /** ⌘+click or Ctrl+click: [row] is added, or taken out. */
  fun toggled(row: Int) = RowSelection(row, row, if (row in rows) rows - row else rows + row)

  /** `DefaultListSelectionModel.insertIndexInterval`: a new row at [at] moves the ones below it. */
  fun afterInsert(at: Int): RowSelection {
    fun moved(row: Int) = if (row >= at) row + 1 else row
    return RowSelection(moved(lead), moved(anchor), rows.mapTo(mutableSetOf(), ::moved))
  }
}

/**
 * `BasicTableUI.Handler` for a list of [count] rows: a press with Shift, ⌘ or Ctrl changes the
 * selection and is no click for the row; a mouse dragged with its button down chooses a range.
 */
// shortcut: a finger chooses one row; it needs a gesture that doesn't scroll the list.
internal fun Modifier.selectsRows(
  listState: LazyListState,
  count: Int,
  selection: () -> RowSelection,
  onSelect: (RowSelection) -> Unit,
): Modifier = composed {
  val rowCount by rememberUpdatedState(count)
  val current by rememberUpdatedState(selection)
  val select by rememberUpdatedState(onSelect)
  /** From the list's start, which is its lower edge with `reverseLayout`. */
  fun fromStart(y: Float) =
    if (listState.layoutInfo.reverseLayout) listState.layoutInfo.viewportSize.height - y else y
  fun rowAt(y: Float): Int? {
    val visible = listState.layoutInfo.visibleItemsInfo
    if (visible.isEmpty()) return null
    val place = fromStart(y) + listState.layoutInfo.viewportStartOffset
    return visible.firstOrNull { place >= it.offset && place < it.offset + it.size }?.index
  }
  /** Above or below the list, the next row there: choosing it scrolls the list. */
  fun rowNear(y: Float): Int? {
    val visible = listState.layoutInfo.visibleItemsInfo
    if (visible.isEmpty()) return null
    val near =
      rowAt(y) ?: if (fromStart(y) <= 0f) visible.first().index - 1 else visible.last().index + 1
    return near.coerceIn(0, rowCount - 1)
  }
  pointerInput(listState) {
    awaitPointerEventScope {
      var dragsFrom: Int? = null
      while (true) {
        val event = awaitPointerEvent(PointerEventPass.Initial)
        val change = event.changes.first()
        when (event.type) {
          PointerEventType.Press -> {
            dragsFrom = null
            val row = rowAt(change.position.y) ?: continue
            val isMouse = change.type == PointerType.Mouse
            if (isMouse && !event.buttons.isPrimaryPressed) continue
            val keys = event.keyboardModifiers
            val chosen =
              when {
                keys.isShiftPressed -> current().upTo(row)
                if (IS_MAC) keys.isMetaPressed else keys.isCtrlPressed -> current().toggled(row)
                else -> null
              }
            if (chosen != null) {
              change.consume()
              select(chosen)
            }
            if (isMouse) dragsFrom = row
          }
          PointerEventType.Move -> {
            val from = dragsFrom ?: continue
            val row = rowNear(change.position.y) ?: continue
            val before = current()
            // The first move out of the pressed row starts the range there.
            if (before.lead == from && row == from) continue
            val start =
              if (before.lead in before.rows && before.anchor == from) before
              else RowSelection(from)
            if (start.upTo(row) != before) select(start.upTo(row))
          }
          PointerEventType.Release -> dragsFrom = null
        }
      }
    }
  }
}

/**
 * `combinedClickable` holds a click back until it can't be a double click any more; a ⌘+click on
 * another row in that time would be undone by it. Here the first click acts at once, as in a
 * `JTable`, and a second one in time runs [onDoubleClick]. [key] is what the row shows.
 */
internal fun Modifier.clicksAtOnce(
  key: Any,
  onDoubleClick: (() -> Unit)?,
  onClick: () -> Unit,
): Modifier = composed {
  val interval = LocalViewConfiguration.current.doubleTapTimeoutMillis
  val lastClick = remember(key) { arrayOf<TimeMark?>(null) }
  // Without Compose's own shade under the mouse, which a `JTable` has none of.
  clickable(interactionSource = null, indication = null) {
    val isSecond = lastClick[0]?.let { it.elapsedNow().inWholeMilliseconds <= interval } == true
    lastClick[0] = if (isSecond) null else TimeSource.Monotonic.markNow()
    if (isSecond && onDoubleClick != null) onDoubleClick() else onClick()
  }
}
