package io.github.safeuq.ideate.client.ui.lux

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color

/** One painted thing of a panel, in the backend's pixels. */
internal data class Painted(
  val bounds: Rect,
  /** The button's cell: its rectangle and the 3 around it for the focus ring. Null: no button. */
  val button: DialogCell? = null,
)

/** One button as `DarculaButtonUI` painted it. */
internal data class DialogCell(
  val bounds: Rect,
  val default: Boolean = false,
  val enabled: Boolean = true,
  val focused: Boolean = false,
  val text: String = "",
)

/**
 * What stands in a dialog, known by its painting: the buttons by the theme colours only
 * `DarculaButtonUI` and `DarculaButtonPainter` use, and where anything else is. See [LuxHandles].
 */
class LuxButtons {
  private val things = mutableListOf<Painted>()

  /** As of the last painted batch. */
  internal var shown by mutableStateOf<List<Painted>>(emptyList())
    private set

  /** Goes up with each batch that painted more than a blinking caret. */
  internal var paints by mutableIntStateOf(0)
    private set

  /**
   * How wide the dialog was when it was last painted from its top left corner: a new size shows
   * here once the backend has painted it.
   */
  internal var paintedWidth by mutableFloatStateOf(0f)
    private set

  /** The colour of the whole dialog, e.g. an alert's own; null until it is painted. */
  internal var background by mutableStateOf<Color?>(null)
    private set

  private var backgroundWidth = 0f

  /** How much of the dialog [background] fills. */
  private var filled = 0f
  private var moreThanCaret = false

  // A disabled button has no fill: its text is painted before its border.
  private var lastText: Pair<Rect, String>? = null

  /** The batch is painted. */
  internal fun publish() {
    if (shown != things) shown = things.toList()
    if (moreThanCaret) paints++
    moreThanCaret = false
    if (backgroundWidth > 0f) paintedWidth = backgroundWidth
    backgroundWidth = 0f
  }

  /** [bounds] was painted in the theme colour [color], cut to [clip]; in the backend's pixels. */
  internal fun painted(
    kind: Kind,
    bounds: Rect,
    clip: Rect?,
    color: String?,
    text: String = "",
    fill: Color? = null,
  ) {
    val visible = clip?.intersect(bounds) ?: bounds
    if (visible.width < 0 || visible.height < 0) return
    if (visible.width > CARET_REPAINT) moreThanCaret = true
    // Round for a window that paints its own corners.
    if (kind == Kind.BACKGROUND || kind == Kind.ROUND)
      if (bounds.left <= 0f && bounds.top <= 0f)
        backgroundWidth = maxOf(backgroundWidth, bounds.right)
    if (kind == Kind.BACKGROUND) {
      // The largest from the corner: the panels in the dialog have fills too, the last one shows.
      val area = bounds.width * bounds.height
      if (fill != null && bounds.left <= 0f && bounds.top <= 0f && area >= filled) {
        filled = area
        background = fill
      }
      if (!visible.isEmpty) things.removeAll { visible.covers(it.bounds) }
      return
    }
    if (kind == Kind.TEXT) lastText = bounds to text
    val cell = bounds.inflate(BUTTON_INSET).let { clip?.intersect(it) ?: it }
    val default = color == "Button.default.startBackground"
    if (kind == Kind.ROUND && (default || color == "Button.startBackground"))
      return put(DialogCell(cell, default))
    if (kind == Kind.SHAPE && color == "Button.disabledBorderColor" && bounds.height >= 20f)
      return put(
        DialogCell(
          cell,
          enabled = false,
          text = lastText?.takeIf { cell.covers(it.first) }?.second.orEmpty(),
        ),
      )
    val place = things.indexOfLast { it.button?.bounds?.covers(visible) == true }
    val button = things.getOrNull(place)?.button
    when {
      button == null ->
        // Painted again without a background, it is the same thing.
        if (things.none { it.button == null && it.bounds == visible }) things += Painted(visible)
      kind == Kind.TEXT ->
        things[place] = Painted(button.bounds, button.copy(text = button.text + text))
      color in FOCUS_COLORS -> things[place] = Painted(button.bounds, button.copy(focused = true))
    }
  }

  private fun put(cell: DialogCell) {
    things.removeAll { cell.bounds.covers(it.bounds) }
    things += Painted(cell.bounds, cell)
  }

  internal enum class Kind {
    /** An opaque rectangle: what stood there is gone. */
    BACKGROUND,
    ROUND,
    SHAPE,
    TEXT,
  }
}

private fun Rect.covers(other: Rect) =
  left <= other.left + 0.5f &&
    top <= other.top + 0.5f &&
    right >= other.right - 0.5f &&
    bottom >= other.bottom - 0.5f

/** `DarculaButtonPainter.paintBorder` of a button with the focus: its ring, its border. */
private val FOCUS_COLORS =
  setOf(
    "Component.focusColor",
    "Button.default.focusColor",
    "Button.focusedBorderColor",
    "Button.default.focusedBorderColor",
  )

/** Wider than what a text field repaints around its blinking caret, narrower than a focus ring. */
private const val CARET_REPAINT = 12f

/** `DarculaButtonPainter.getBorderInsets`. */
internal const val BUTTON_INSET = 3f

/** `DialogWrapper.layoutButtonsPanel`: 12 between two buttons, 3 of it in each cell. */
private const val BUTTON_GAP = 6f

/** `Component.arrowAreaWidth` 28 and the 3 on each side. */
internal const val ARROW_CELL = 34f

/** A button of the bottom row, or one with its arrow (`JBOptionButton`), now [left] in the row. */
internal data class DialogPiece(val source: Rect, val left: Float)

/**
 * The bottom row placed anew: [top] is where it starts in the dialog, [rest] what stands left of
 * the buttons (help, check boxes), [pieces] the buttons that stay, [arrowLeft] the arrow's cell and
 * [hidden] the buttons in its list.
 */
internal data class DialogRow(
  val top: Float,
  val rest: Rect,
  val pieces: List<DialogPiece>,
  val arrowLeft: Float?,
  val hidden: List<DialogCell>,
)

/**
 * The bottom row of a dialog [width] by [height] in [room], all in the backend's pixels, e.g.
 * Update Project, 594 wide, in 529: `? [ ] Don't show again v Cancel OK`. Null when it isn't
 * recognised as `DialogWrapper.createSouthPanel`'s or doesn't fit even so: the dialog stays as it
 * is then.
 */
internal fun dialogRow(
  painted: List<Painted>,
  width: Float,
  height: Float,
  room: Float,
): DialogRow? {
  // Laid out narrower, the backend doesn't paint over what stood further right or below.
  val things = painted.filter {
    it.bounds.right <= width + 0.5f && it.bounds.bottom <= height + 0.5f
  }
  val cells = things.mapNotNull { it.button }
  val lowest = cells.maxOfOrNull { it.bounds.bottom } ?: return null
  val row = cells.filter { it.bounds.bottom == lowest }.sortedBy { it.bounds.left }
  val top = row.first().bounds.top
  if (row.any { it.bounds.top != top } || height - lowest > BOTTOM_MARGIN) return null
  val others = things.filter { it.button == null || it.button !in row }.map { it.bounds }
  if (others.any { it.top < top - 0.5f && it.bottom > top + 0.5f }) return null
  val restEnd = others.filter { it.top >= top - 0.5f }.maxOfOrNull { it.right } ?: 0f
  if (restEnd > row.first().bounds.left + 0.5f) return null

  // Two cells that touch are one JBOptionButton.
  val units = mutableListOf<List<DialogCell>>()
  for (cell in row) {
    val previous = units.lastOrNull()
    if (previous != null && cell.bounds.left - previous.last().bounds.right < 1f)
      units[units.lastIndex] = previous + cell
    else units += listOf(cell)
  }
  fun List<DialogCell>.box() = Rect(first().bounds.left, top, last().bounds.right, lowest)
  // Within a group the gap is always BUTTON_GAP. Left of the last wider one are the left-side
  // actions: it is 20 in Update Project, 12 in Run/Debug Configurations.
  val split =
    (1..units.lastIndex).lastOrNull {
      units[it].box().left - units[it - 1].box().right > BUTTON_GAP + 3f
    } ?: 0
  val main = units.drop(split)
  val defaults = units.filter { unit -> unit.any { it.default } }
  val default =
    when {
      defaults.size == 1 -> main.indexOf(defaults.single())
      defaults.size > 1 -> return null
      // Disabled it has no colour of its own. Cancel never is, so this isn't sortActionsOnMac's.
      main.first().none { it.enabled } -> 0
      main.last().none { it.enabled } -> main.lastIndex
      else -> return null
    }
  // DialogWrapper.sortActionsOnMac: Cancel first, the default last. Elsewhere: default, Cancel, …
  val cancel =
    when {
      default < 0 -> return null
      main.size == 1 -> null
      default == main.lastIndex -> 0
      default == 0 -> 1
      else -> return null
    }
  // An option button stays, its own list couldn't be reached; and so does one without a name.
  val mayHide =
    (units.take(split).reversed() +
        main.filterIndexed { index, _ -> index != default && index != cancel }.reversed())
      .filter { it.size == 1 && it.single().text.isNotBlank() }
      .toMutableList()
  val margin = width - units.last().box().right
  val hidden = mutableSetOf<List<DialogCell>>()
  /** The row from left to right; null is the arrow: left of Cancel on a Mac, else right of it. */
  fun shown(): List<List<DialogCell>?> {
    if (hidden.isEmpty()) return units
    val arrow = split + if (cancel == 1) 2 else 0
    return (units.take(arrow) + listOf(null) + units.drop(arrow)).filter { it !in hidden }
  }
  fun List<DialogCell>?.width() = this?.box()?.width ?: ARROW_CELL
  fun needed(): Float {
    val buttons = shown()
    val gaps = BUTTON_GAP * (buttons.size - 1)
    val left = if (restEnd > 0f) restEnd + BUTTON_GAP else margin
    return left + buttons.map { it.width() }.sum() + gaps + margin
  }
  while (needed() > room) hidden += mayHide.removeFirstOrNull() ?: return null
  var right = room - margin
  var arrowLeft: Float? = null
  val pieces = mutableListOf<DialogPiece>()
  for (unit in shown().reversed()) {
    val left = right - unit.width()
    if (unit == null) arrowLeft = left else pieces.add(0, DialogPiece(unit.box(), left))
    right = left - BUTTON_GAP
  }
  return DialogRow(
    top,
    Rect(0f, top, restEnd, height),
    pieces,
    arrowLeft,
    units.filter { it in hidden }.flatten(),
  )
}

/**
 * Whether [room] shows all of a dialog [width] by [height] that is wider than that: its bottom row
 * placed anew, and nothing else reaching further right. In 502, a phone's: Update Project, 594
 * wide, does; Tag with a long path, 665 wide, doesn't, for its text fields go on to its edge.
 */
internal fun fitsWithMovedButtons(
  painted: List<Painted>,
  width: Float,
  height: Float,
  room: Float,
): Boolean {
  val row = dialogRow(painted, width, height, room) ?: return false
  return painted.none {
    // As in dialogRow: what is further right than the dialog is from before it was narrower.
    it.bounds.right > room + 0.5f &&
      it.bounds.right <= width + 0.5f &&
      it.bounds.top < row.top - 0.5f
  }
}

/** `DialogWrapper`'s south panel has 8 under its buttons; anything much higher isn't it. */
private const val BOTTOM_MARGIN = 24f
