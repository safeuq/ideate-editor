package io.github.safeuq.ideate.client.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.lazy.LazyListItemInfo
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.input.pointer.AwaitPointerEventScope
import androidx.compose.ui.input.pointer.PointerEvent
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.PointerInputChange
import androidx.compose.ui.input.pointer.PointerType
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.round
import androidx.compose.ui.window.PopupPositionProvider
import io.github.safeuq.ideate.client.session.EditorFile
import io.github.safeuq.ideate.client.session.InlineValue
import io.github.safeuq.ideate.client.session.QuickValue
import io.github.safeuq.ideate.client.ui.component.PopupPlacement
import kotlin.math.roundToInt

/**
 * The values behind an editor's lines as links, `InlineDebugRenderer`'s `EditorMouseEvent` part.
 * One object with the [values], as each variable of [EditorView] counts ([EditorHover]'s file).
 */
class InlineValueLinks(
  values: Map<Int, List<InlineValue>> = emptyMap(),
  /** A click on the cross of an inline watch's value, given its [InlineValue.row]. */
  private val remove: (value: Int) -> Unit = {},
  /** The field of [fieldLine], this wide. */
  private val field: @Composable (width: Dp) -> Unit = {},
  /** The value of an expression in the text; here, as it needs no variable of [EditorView]. */
  val quick: QuickValueTips = QuickValueTips(),
  /** The popup for a click on a value, given its [InlineValue.row] and its line of the file. */
  private val popup:
    @Composable
    (value: Int, line: Int, position: PopupPositionProvider, close: () -> Unit) -> Unit =
    { _, _, _, _ ->
    },
) {
  /** The line with the field for an inline watch's expression. */
  var fieldLine by mutableStateOf<Int?>(null)

  /** The button that runs the program to the line under the mouse; here for the same reason. */
  internal val runToCursor = RunToCursorButton()

  /** Null where nothing can be dragged to the watches; here for the same reason as [quick]. */
  internal var watchDrag: WatchDrag? = null

  /** By line of the file. */
  var values by mutableStateOf(values)

  /** The visual row and the [InlineValue.row] of the value under the mouse. */
  internal var hovered by mutableStateOf<Pair<Int, Int>?>(null)
    private set

  /** The clicked value's [InlineValue.row], its line of the file and where its popup goes. */
  private var opened by mutableStateOf<Triple<Int, Int, PopupPositionProvider>?>(null)

  /** Where the values were drawn, by visual row. */
  internal val placed = HashMap<Int, List<PlacedInlineValue>>()

  internal fun hover(
    event: PointerEvent,
    listState: LazyListState,
    scroll: SidewaysScroll,
    metrics: EditorMetrics,
    offsetAt: (Offset) -> Int?,
  ) {
    val change = event.changes.first()
    val offset = if (quick.ask == null) null else offsetAt(change.position)
    quick.hover(event, offset) {
      val item =
        listState.layoutInfo.visibleItemsInfo.first {
          change.position.y >= it.offset && change.position.y < it.offset + it.size
        }
      PopupPlacement(
        IntOffset(change.position.x.roundToInt(), item.offset + item.size),
        metrics.lineHeight.roundToInt(),
      )
    }
    val isOver = change.type == PointerType.Mouse && event.type != PointerEventType.Exit
    hovered =
      if (!isOver) null
      else
        valueAt(change.position, listState, scroll, metrics)?.let { (item, placed) ->
          item.index to placed.value.row
        }
  }

  /**
   * `InlineDebugRenderer.onClick`: the value's popup, at its left edge and below its line, or the
   * cross behind an inline watch's.
   */
  internal fun click(
    position: Offset,
    listState: LazyListState,
    scroll: SidewaysScroll,
    metrics: EditorMetrics,
  ): Boolean {
    val (item, placed) = valueAt(position, listState, scroll, metrics) ?: return false
    if (placed.value.isWatch && position.x + scroll.x >= placed.textEnd) {
      remove(placed.value.row)
      return true
    }
    val left = placed.start - INLINE_VALUE_INSET * metrics.charWidth - scroll.x
    val line = values.entries.first { (_, shown) -> shown.any { it === placed.value } }.key
    opened =
      Triple(
        placed.value.row,
        line,
        PopupPlacement(
          IntOffset(left.roundToInt(), item.offset + item.size),
          metrics.lineHeight.roundToInt(),
        ),
      )
    return true
  }

  /** The value behind a line's end at [position], and the row it is in. */
  private fun valueAt(
    position: Offset,
    listState: LazyListState,
    scroll: SidewaysScroll,
    metrics: EditorMetrics,
  ): Pair<LazyListItemInfo, PlacedInlineValue>? {
    if (position.x < metrics.gutterWidth) return null
    val item =
      listState.layoutInfo.visibleItemsInfo.firstOrNull {
        position.y >= it.offset + it.size - metrics.lineHeight && position.y < it.offset + it.size
      } ?: return null
    val x = position.x + scroll.x
    return placed[item.index]?.firstOrNull { x >= it.left && x < it.right }?.let { item to it }
  }

  /**
   * The clicked value's popup, and the field in its line, which [reveal] brings into view; it goes
   * from [fieldAt] to the right edge. New [values] are under the mouse only after it moves.
   */
  @Composable
  internal fun Popup(reveal: suspend (line: Int) -> Unit, fieldAt: (line: Int) -> Rect?) {
    LaunchedEffect(values) { hovered = null }
    val currentReveal by rememberUpdatedState(reveal)
    LaunchedEffect(fieldLine) { fieldLine?.let { currentReveal(it) } }
    opened?.let { (value, line, position) -> popup(value, line, position) { opened = null } }
    val place = fieldLine?.let(fieldAt) ?: return
    val size = with(LocalDensity.current) { place.size.toDpSize() }
    // InplaceEditor.setInplaceEditorBounds: a field higher than the line is centred on it.
    Box(
      Modifier.offset { place.topLeft.round() }.size(size).wrapContentHeight(unbounded = true),
    ) {
      field(size.width)
    }
  }
}

/**
 * The links of the file at [path]. They stay while [popup] changes, as it does with each caret
 * move: the click that opens a popup moves the caret too.
 */
@Composable
internal fun rememberInlineValueLinks(
  path: String,
  values: Map<Int, List<InlineValue>>,
  remove: (value: Int) -> Unit = {},
  fieldLine: Int? = null,
  field: @Composable (width: Dp) -> Unit = {},
  /** Null without a paused program, whose [frame] it is. */
  askQuick: AskQuickValue? = null,
  frame: Any? = null,
  runToCursor: RunToCursorActions? = null,
  quickPopup:
    @Composable
    (value: QuickValue, position: PopupPositionProvider, close: () -> Unit) -> Unit =
    { _, _, _ ->
    },
  popup:
    @Composable
    (value: Int, line: Int, position: PopupPositionProvider, close: () -> Unit) -> Unit,
): InlineValueLinks {
  val latestPopup by rememberUpdatedState(popup)
  val latestField by rememberUpdatedState(field)
  val latestRemove by rememberUpdatedState(remove)
  val latestQuickPopup by rememberUpdatedState(quickPopup)
  val links =
    remember(path) {
      InlineValueLinks(
        remove = { latestRemove(it) },
        field = { latestField(it) },
        quick =
          QuickValueTips { value, position, close -> latestQuickPopup(value, position, close) },
      ) { value, line, position, close ->
        latestPopup(value, line, position, close)
      }
    }
  links.values = values
  links.watchDrag = LocalWatchDrag.current
  links.fieldLine = fieldLine
  links.quick.ask = askQuick
  links.quick.frame = frame
  LaunchedEffect(links, frame, runToCursor?.executionLine, runToCursor == null) {
    links.runToCursor.update(runToCursor)
  }
  return links
}

/** For an editor without a paused program. */
internal val noInlineValues = InlineValueLinks()

/**
 * `EditorImpl.runMouseDraggedCommand`: from [offset] in the selection of [file] the mouse drags the
 * text; false when it is to select. Only while the variables show, as text can't be dropped in the
 * editor yet.
 */
internal suspend fun AwaitPointerEventScope.dragsSelection(
  links: InlineValueLinks,
  down: PointerInputChange,
  file: EditorFile,
  offset: Int,
  origin: Offset,
): Boolean {
  val drag = links.watchDrag?.takeIf { it.target != null } ?: return false
  if (offset < file.selectionStart || offset >= file.selectionEnd) return false
  val text = file.text.substring(file.selectionStart, file.selectionEnd)
  followToWatches(drag, down, { origin + it }) {
    WatchDrag.Dragged(text, iconPath = null, own = null) { it.add(text) }
  }
  return true
}
