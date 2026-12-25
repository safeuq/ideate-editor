package io.github.safeuq.ideate.client.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.input.pointer.AwaitPointerEventScope
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerInputChange
import androidx.compose.ui.input.pointer.PointerKeyboardModifiers
import androidx.compose.ui.input.pointer.PointerType
import androidx.compose.ui.input.pointer.changedToDown
import androidx.compose.ui.input.pointer.isPrimaryPressed
import androidx.compose.ui.input.pointer.isSecondaryPressed
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import io.github.safeuq.ideate.client.IdeateBundle
import io.github.safeuq.ideate.client.ui.component.TooltipPanel
import io.github.safeuq.ideate.client.ui.theme.Islands
import kotlin.math.roundToInt

/** A bar on screen: its rectangle and where its first button starts, both in dp from the root. */
data class DropBar(
  val bounds: Rect,
  val start: Float,
  val vertical: Boolean,
  val top: List<Place>,
  val foot: List<Place>,
)

/**
 * The menu of [window]'s button; null: of ⋯. Opened at [position] in dp from the root; null: by a
 * finger, in the middle.
 */
data class ButtonMenu(
  val window: ToolWindow?,
  val position: Offset?,
  /** The bar's own menu, opened where it has no button. */
  val ofBar: Boolean = false,
)

/**
 * Dragging a tool window's button, as IntelliJ's `ToolWindowDragHelper`: the bars and panes tell
 * where they are, [move] finds the target, and the release calls [onDrop] with it. Released outside
 * every target nothing changes (IntelliJ would make the window float, which Ideate doesn't have;
 * docs/deviations.md D35). All positions are in dp from the root.
 */
class ToolWindowDrag {
  /** The dragged window; null: no drag. */
  var window by mutableStateOf<ToolWindow?>(null)
    private set

  var pointer by mutableStateOf(Offset.Zero)
    private set

  /** Where the dragged window would land; null: nowhere, it goes back. */
  var drop by mutableStateOf<ToolWindowDrop?>(null)
    private set

  /** Where the pointer holds the button, from the button's top left. */
  var grab = Offset.Zero
    private set

  /** The picture's top left in the button: it is drawn without the icon padding. */
  var inset = Offset.Zero
    private set

  /** The bar ⋯ would move to while it is dragged; null: it isn't. */
  var moreSide by mutableStateOf<Side?>(null)
    private set

  /** The open menu of a button: a right click, or a long press that a drag may still follow. */
  var menu by mutableStateOf<ButtonMenu?>(null)

  val isActive
    get() = window != null || moreSide != null

  var onDrop: (ToolWindow, ToolWindowDrop) -> Unit = { _, _ -> }
  var onMoreDrop: (Side) -> Unit = {}
  /** The menu of a window's button; null: of ⋯. */
  var menuEntries: (ToolWindow?) -> List<MenuEntry> = { emptyList() }
  /** The menu of a side bar where it has no button (`ResizeStripeManager`). */
  var barMenuEntries: () -> List<MenuEntry> = { emptyList() }
  var buttons = ToolWindowButtons(emptyMap(), emptyList())
  /** The open windows; their rectangles are in [windowBounds]. */
  var open: Map<Place, ToolWindow> = emptyMap()
  /** The panes between the bars; null where the bars are the only target (the phone layouts). */
  var panes: Rect? = null
  val windowBounds = mutableMapOf<String, Rect>()
  val buttonBounds = mutableMapOf<String, Rect>()
  /** Where ⋯ is; null: it can't be dragged. */
  var moreBounds: Rect? = null
  /** The whole screen's width. */
  var width = 0f
  val bars = mutableMapOf<Any, DropBar>()

  /** How long [window]'s button is along its bar; longer with its name. */
  fun lengthOf(window: ToolWindow): Float {
    val button = buttonBounds[window.id] ?: return Islands.stripeButtonLength.value
    return if (bars.values.any { it.vertical }) button.height else button.width
  }

  /** `paintDraggingButton`: the dragged button without its icon padding, and without its name. */
  fun pictureSize(): Size {
    val button = window?.let { buttonBounds[it.id] } ?: moreBounds
    val width = if (bars.values.any { it.vertical }) button?.width else null
    val padding = Islands.stripeHighlightStart + Islands.stripeHighlightEnd
    return Size(
      (width ?: Islands.stripeButtonWidth.value) - padding.value,
      (window?.let(::lengthOf) ?: Islands.stripeButtonLength.value) -
        Islands.stripeHighlightTop.value * 2,
    )
  }

  fun windowAt(position: Offset): ToolWindow? =
    buttons.byPlace.values.flatten().firstOrNull { buttonBounds[it.id]?.contains(position) == true }

  fun start(window: ToolWindow, grab: Offset, inset: Offset) {
    menu = null
    this.window = window
    this.grab = grab
    this.inset = inset
  }

  fun startMore(grab: Offset, inset: Offset) {
    menu = null
    moreSide = buttons.moreSide
    this.grab = grab
    this.inset = inset
  }

  fun move(position: Offset) {
    pointer = position
    // ToolWindowDragHelper.relocate: the half of the window the pointer is in.
    if (moreSide != null) moreSide = if (position.x > width / 2) Side.RIGHT else Side.LEFT
    val window = window ?: return
    drop = target(window, position)
  }

  /** Lets go: the drop, if there is one. */
  fun finish() {
    val dragged = window
    val target = drop
    val side = moreSide
    cancel()
    if (side != null && side != buttons.moreSide) onMoreDrop(side)
    if (dragged != null && target != null) onDrop(dragged, target)
  }

  /** Escape, or the drag's bar left the screen: the button goes back. */
  fun cancel() {
    window = null
    drop = null
    moreSide = null
  }

  /** The panes as drop areas, or null while they aren't one. */
  fun paneAreas(): PaneAreas? = panes?.let { panes ->
    PaneAreas(
      panes,
      open.mapNotNull { (place, window) -> windowBounds[window.id]?.let { place to it } }.toMap(),
    )
  }

  private fun target(window: ToolWindow, position: Offset): ToolWindowDrop? {
    val bar = bars.values.firstOrNull { it.bounds.contains(position) }
    if (bar != null) return barTarget(bar, window, position)
    val own = buttons.byPlace.entries.firstOrNull { window in it.value }?.key ?: window.place
    val place = paneAreas()?.placeAt(position, own.side) ?: return null
    // Last in its new group; on its own place it stays where it is among the buttons. The gap
    // opens on the bar for a drop on the panes too (processDropButton).
    val group = buttons.byPlace[place].orEmpty()
    val before = group.getOrNull(group.indexOf(window) + 1).takeIf { place == own }
    val foot = bars.values.any { place in it.foot }
    val drawn = (group - window).let { if (foot) it.asReversed() else it }
    val index =
      if (before != null) drawn.indexOf(before) + (if (foot) 1 else 0)
      else if (foot) 0 else drawn.size
    return ToolWindowDrop(place, before, index)
  }

  // StripeV2.containsPoint: a side bar's upper half is its top buttons', the foot takes
  // DROP_SIDE_WIDTH (the default size of a window) from below, or its buttons and a bit more. In
  // between, on a high window, is no target.
  private fun barTarget(bar: DropBar, window: ToolWindow, position: Offset): ToolWindowDrop? {
    val length = lengthOf(window)
    // The dragged button's own start, not the pointer: the gap then opens under the button.
    val along = if (bar.vertical) position.y - grab.y else position.x - grab.x
    if (bar.foot.isEmpty() || position.y < bar.bounds.center.y)
      return buttons.section(bar.top, window).dropAt(along - bar.start, length, ::lengthOf)
    val section = buttons.section(bar.foot, window, fromTheFoot = true)
    val height = section.groups.flatMap { it.second }.map(::lengthOf).sum()
    val zone = maxOf(DROP_SIDE_WIDTH, height + DROP_FOOT_EXTRA)
    if (position.y < bar.bounds.bottom - zone) return null
    // The foot already has the gap: it starts one button higher.
    return section.dropAt(along - (bar.bounds.bottom - height - length), length, ::lengthOf)
  }
}

/**
 * The buttons a bar draws for [places] while [dragged] is off it. A side's two halves are both
 * there, also an empty one; the phone's bar with all six places leaves empty ones out.
 */
fun ToolWindowButtons.section(
  places: List<Place>,
  dragged: ToolWindow,
  fromTheFoot: Boolean = false,
): BarSection {
  val groups = places.map { place ->
    val others = byPlace[place].orEmpty() - dragged
    place to if (fromTheFoot) others.asReversed() else others
  }
  val filled = groups.filter { it.second.isNotEmpty() }
  return BarSection(if (places.size > 2 && filled.isNotEmpty()) filled else groups, fromTheFoot)
}

internal fun Rect.toDp(density: Density) =
  Rect(
    left / density.density,
    top / density.density,
    right / density.density,
    bottom / density.density,
  )

/**
 * Follows the mouse, or a finger after its long press, from [down] until it is let go: past the
 * dead zone [start] is called and the button's own click is off (a finger's is off at once). The
 * system taking the touch away (the app goes to the background) ends the drag without a drop.
 * [inRoot] turns this element's pixels into dp from the root.
 */
private suspend fun AwaitPointerEventScope.dragToolWindow(
  drag: ToolWindowDrag,
  down: PointerInputChange,
  inRoot: (Offset) -> Offset,
  start: () -> Unit,
) =
  followDrag(
    down,
    start,
    move = { drag.move(inRoot(it)) },
    finish = { drag.finish() },
    cancel = drag::cancel,
  )

/**
 * The gesture of [dragToolWindow] for anything that is dragged; [move] gets the pointer in this
 * element's pixels. [cancel] always comes last once [start] was called.
 */
internal suspend fun AwaitPointerEventScope.followDrag(
  down: PointerInputChange,
  start: () -> Unit,
  move: (Offset) -> Unit,
  finish: (PointerKeyboardModifiers) -> Unit,
  cancel: () -> Unit,
) {
  val byTouch = down.type == PointerType.Touch
  val deadZone = if (byTouch) viewConfiguration.touchSlop else DRAG_DEAD_ZONE * density
  var started = false
  try {
    while (true) {
      val event = awaitPointerEvent(PointerEventPass.Initial)
      val change = event.changes.firstOrNull { it.id == down.id } ?: break
      // Compose tells a cancelled touch as a release that is already consumed.
      if (!change.pressed && change.isConsumed) break
      if (!started && (change.position - down.position).getDistance() >= deadZone) {
        started = true
        start()
      }
      if (byTouch) change.consume()
      if (started) {
        change.consume()
        move(change.position)
      }
      if (!change.pressed) {
        if (started) finish(event.keyboardModifiers)
        break
      }
    }
  } finally {
    if (started) cancel()
  }
}

/**
 * Drags [window] by its header (`ide.tool.window.header.dnd`, on by default). The header's buttons
 * and tabs take their own press, so a drag starts on the title or the free room only.
 */
internal fun Modifier.dragsWindow(drag: ToolWindowDrag, window: ToolWindow): Modifier = composed {
  var origin by remember { mutableStateOf(Offset.Zero) }
  val density = LocalDensity.current
  onGloballyPositioned { origin = it.positionInRoot() / density.density }
    .pointerInput(drag, window.id) {
      awaitEachGesture {
        val down = awaitFirstDown()
        if (down.type != PointerType.Mouse || !currentEvent.buttons.isPrimaryPressed)
          return@awaitEachGesture
        dragToolWindow(drag, down, { origin + it / density.density }) {
          // ToolWindowDragHelper.startDrag: a quarter of the picture.
          val inset = pictureInset(vertical = true, mirrored = false)
          val quarter = (Islands.stripeButtonLength - Islands.stripeHighlightTop * 2).value / 4
          drag.start(window, inset + Offset(quarter, quarter), inset)
        }
      }
    }
}

/**
 * Tells [drag] about this bar and starts drags of its buttons, before the buttons see the mouse.
 */
internal fun Modifier.dragsButtons(
  drag: ToolWindowDrag,
  vertical: Boolean,
  mirrored: Boolean,
  top: List<Place>,
  foot: List<Place>,
  scrolled: () -> Int,
): Modifier = composed {
  val key = remember { Any() }
  val density = LocalDensity.current
  DisposableEffect(drag) {
    onDispose { drag.bars.remove(key) }
  }
  onGloballyPositioned { coordinates ->
      val bounds = coordinates.boundsInRoot().toDp(density)
      val inset = if (vertical) bounds.top + Islands.stripeTopInset.value else bounds.left
      drag.bars[key] = DropBar(bounds, inset - scrolled() / density.density, vertical, top, foot)
    }
    .pointerInput(drag, vertical, mirrored) {
      awaitEachGesture {
        // Not awaitFirstDown: on the desktop it sees the primary button only.
        val down =
          awaitPointerEvent(PointerEventPass.Initial).changes.firstOrNull { it.changedToDown() }
            ?: return@awaitEachGesture
        val bar = drag.bars[key]?.bounds?.topLeft ?: return@awaitEachGesture
        fun inRoot(position: Offset) = bar + position / density.density
        val at = inRoot(down.position)
        val inset = pictureInset(vertical, mirrored)
        val window = drag.windowAt(at)
        val more = drag.moreBounds?.takeIf { drag.buttons.more.isNotEmpty() && it.contains(at) }
        val button = window?.let { drag.buttonBounds[it.id] } ?: more
        if (button == null) {
          val asks =
            currentEvent.buttons.isSecondaryPressed ||
              down.type == PointerType.Touch && isLongPress(down)
          if (!vertical || !asks) return@awaitEachGesture
          down.consume()
          val position = at.takeIf { down.type != PointerType.Touch }
          drag.menu = ButtonMenu(null, position, ofBar = true)
          consumeUntilUp()
          return@awaitEachGesture
        }
        val grab = at - button.topLeft
        fun start() =
          if (window != null) drag.start(window, grab, inset) else drag.startMore(grab, inset)
        if (currentEvent.buttons.isSecondaryPressed) {
          down.consume()
          drag.menu = ButtonMenu(window, at)
          consumeUntilUp()
        } else if (down.type == PointerType.Mouse && currentEvent.buttons.isPrimaryPressed)
          dragToolWindow(drag, down, ::inRoot, ::start)
        else if (down.type == PointerType.Touch && isLongPress(down)) {
          // Lifted now the menu stays; moved on it closes and the button is dragged.
          drag.menu = ButtonMenu(window, position = null)
          dragToolWindow(drag, down, ::inRoot, ::start)
        }
      }
    }
}

/** MouseDragHelper.DRAG_START_DEADZONE, and `ide.new.tool.window.start.drag.deadzone`. */
private const val DRAG_DEAD_ZONE = 7f

/** The highlight's place in the button: the picture is the button without its icon padding. */
private fun pictureInset(vertical: Boolean, mirrored: Boolean): Offset {
  val along = Islands.stripeHighlightTop.value
  val edge = Islands.stripeHighlightStart.value
  val inner = Islands.stripeHighlightEnd.value
  return if (vertical) Offset(if (mirrored) inner else edge, along) else Offset(along, inner)
}

/**
 * Over the screen while a button is dragged: the target's area, the button's picture under the
 * pointer (`createStripeButtonDragImage`, `THUMB_OPACITY`) and "Move To Left Top" beside it.
 */
@Composable
internal fun ToolWindowDragOverlay(drag: ToolWindowDrag) {
  val density = LocalDensity.current
  drag.menu?.let { menu ->
    MenuAt(
      menu.position?.let { it * density.density },
      { if (menu.ofBar) drag.barMenuEntries() else drag.menuEntries(menu.window) },
      close = { drag.menu = null },
    )
  }
  if (!drag.isActive) return
  var origin by remember { mutableStateOf(Offset.Zero) }
  fun px(position: Offset) =
    with(density) {
      IntOffset(
        ((position.x - origin.x) * this.density).roundToInt(),
        ((position.y - origin.y) * this.density).roundToInt(),
      )
    }
  Box(
    Modifier.fillMaxSize()
      .onGloballyPositioned { origin = it.positionInRoot() / density.density }
      // The dragging pointer went down on the bar: a press here is a second finger's.
      .pointerInput(drag) {
        awaitEachGesture {
          awaitFirstDown().consume()
          drag.cancel()
        }
      },
  ) {
    val place = drag.drop?.place
    place
      ?.let { drag.paneAreas()?.target(it) }
      ?.let { area ->
        Box(
          Modifier.offset { px(area.topLeft) }
            .size(area.width.dp, area.height.dp)
            .background(Islands.color("ToolWindow.DragAndDrop.areaBackground")),
        )
      }
    // ⋯: the third of the window on its new side.
    drag.moreSide?.let { side ->
      Box(
        Modifier.align(if (side == Side.LEFT) Alignment.CenterStart else Alignment.CenterEnd)
          .fillMaxHeight()
          .fillMaxWidth(1f / 3)
          .background(Islands.color("ToolWindow.DragAndDrop.areaBackground")),
      )
    }
    val picture = drag.pictureSize()
    val at = drag.pointer - drag.grab + drag.inset
    Box(
      Modifier.offset { px(at) }
        .size(picture.width.dp, picture.height.dp)
        .alpha(PICTURE_OPACITY)
        .background(Islands.color("ToolWindow.Button.DragAndDrop.buttonFloatingBackground")),
      contentAlignment = Alignment.Center,
    ) {
      (drag.window?.icon ?: MORE_ICON.takeIf { drag.moreSide != null })
        ?.let { LocalIcons.current.painter(stripeIconPath(it, tint = null)) }
        ?.let { Image(it, contentDescription = null, Modifier.size(Islands.stripeIcon)) }
    }
    if (place != null) {
      // Beside the picture, on the side of the screen's middle.
      val onRight = "LEFT" in place.name
      Layout({ TooltipPanel(AnnotatedString(moveToTitle(place))) }) { measurables, constraints ->
        val tooltip = measurables.single().measure(Constraints())
        val left = px(at)
        val gap = TOOLTIP_GAP.dp.roundToPx()
        layout(constraints.maxWidth, constraints.maxHeight) {
          tooltip.place(
            if (onRight) left.x + picture.width.dp.roundToPx() + gap
            else left.x - gap - tooltip.width,
            left.y + (picture.height.dp.roundToPx() - tooltip.height) / 2,
          )
        }
      }
    }
  }
}

private const val PICTURE_OPACITY = .85f
private const val TOOLTIP_GAP = 10

/** `getDropTooltipTitle`: the menu's name and the place's, e.g. "Move To Left Top". */
private fun moveToTitle(place: Place): String {
  val name =
    when (place) {
      Place.LEFT_TOP -> IdeateBundle.message("toolwindow.move.to.left.top")
      Place.LEFT_BOTTOM -> IdeateBundle.message("toolwindow.move.to.left.bottom")
      Place.BOTTOM_LEFT -> IdeateBundle.message("toolwindow.move.to.bottom.left")
      Place.BOTTOM_RIGHT -> IdeateBundle.message("toolwindow.move.to.bottom.right")
      Place.RIGHT_TOP -> IdeateBundle.message("toolwindow.move.to.right.top")
      Place.RIGHT_BOTTOM -> IdeateBundle.message("toolwindow.move.to.right.bottom")
    }
  return IdeateBundle.message("toolwindow.move.to") + " " + name
}
