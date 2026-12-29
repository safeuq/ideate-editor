package io.github.safeuq.ideate.client.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.TweenSpec
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.platform.SoftwareKeyboardController
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.constrainHeight
import androidx.compose.ui.unit.constrainWidth
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.roundToIntRect
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.PopupPositionProvider
import io.github.safeuq.ideate.client.IdeateBundle
import io.github.safeuq.ideate.client.session.ActionMenus
import io.github.safeuq.ideate.client.session.BackendToolWindow
import io.github.safeuq.ideate.client.session.DEBUG_WINDOW
import io.github.safeuq.ideate.client.session.DOCUMENTATION_WINDOW
import io.github.safeuq.ideate.client.session.SavedLayout
import io.github.safeuq.ideate.client.session.StripeNames
import io.github.safeuq.ideate.client.session.withDocumentation
import io.github.safeuq.ideate.client.ui.component.AppPopup
import io.github.safeuq.ideate.client.ui.component.Border
import io.github.safeuq.ideate.client.ui.component.DownArrow
import io.github.safeuq.ideate.client.ui.component.HelpTooltip
import io.github.safeuq.ideate.client.ui.component.IconButton
import io.github.safeuq.ideate.client.ui.component.Link
import io.github.safeuq.ideate.client.ui.component.Menu
import io.github.safeuq.ideate.client.ui.component.TooltipAlignment
import io.github.safeuq.ideate.client.ui.component.keep
import io.github.safeuq.ideate.client.ui.theme.Islands
import io.github.safeuq.ideate.client.ui.theme.LocalClientFonts
import io.github.safeuq.ideate.client.ui.theme.UiDensity
import io.github.safeuq.ideate.client.ui.theme.label
import io.github.safeuq.ideate.client.ui.theme.stringWidth
import io.github.safeuq.ideate.client.ui.theme.toolWindowTitle
import io.github.safeuq.ideate.client.ui.theme.uiFontSize
import kotlin.math.ceil
import kotlin.math.roundToInt
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.coroutines.yield

/** A side of the window, as IntelliJ's `ToolWindowAnchor` (top isn't used by the new UI). */
enum class Side {
  LEFT,
  RIGHT,
  BOTTOM,
}

/**
 * Where a tool window goes: its side plus IntelliJ's split flag (`WindowInfo.isSplit`), which puts
 * it in the second half of that side. Left and right split top/bottom, the bottom splits left/right
 * (`ToolWindowAnchor.isSplitVertically`). Declared in the order of the bars' groups.
 */
enum class Place(val side: Side, val split: Boolean) {
  LEFT_TOP(Side.LEFT, false),
  LEFT_BOTTOM(Side.LEFT, true),
  BOTTOM_LEFT(Side.BOTTOM, false),
  BOTTOM_RIGHT(Side.BOTTOM, true),
  RIGHT_TOP(Side.RIGHT, false),
  RIGHT_BOTTOM(Side.RIGHT, true);

  companion object {
    /** `BeToolWindow.position` (LEFT, RIGHT, BOTTOM; TOP goes left) and `sideTool`. */
    fun of(anchor: String, split: Boolean): Place = entries.first { place ->
      place.split == split &&
        place.side ==
          when (anchor) {
            "RIGHT" -> Side.RIGHT
            "BOTTOM" -> Side.BOTTOM
            else -> Side.LEFT
          }
    }
  }
}

/**
 * A tool window button: one of the backend's tool windows ([BackendToolWindow]) or Project and
 * Terminal, which JetBrains Client registers itself. Every one opens: Project and Structure are
 * Ideate's own; a backend window shows the panel, or the toolbar and tree, the backend sends
 * (Build, Gradle), or nothing when it sends neither. Two are the same window when their [id]s are.
 */
class ToolWindow(val id: String, val title: String, val icon: String?, val place: Place) {

  override fun equals(other: Any?) = other is ToolWindow && other.id == id

  override fun hashCode() = id.hashCode()

  companion object {
    val PROJECT = ToolWindow("Project", "Project", "expui/toolwindows/project.svg", Place.LEFT_TOP)
    val STRUCTURE =
      ToolWindow("Structure", "Structure", "expui/toolwindows/structure.svg", Place.LEFT_BOTTOM)
    /** The shell on the backend machine; the client draws it (spec 1), no backend window. */
    val TERMINAL =
      ToolWindow("Terminal", "Terminal", "icons/expui/toolwindow/terminal.svg", Place.BOTTOM_LEFT)
    /**
     * The backend lists it (id `Problems View`); the client draws its content from the editor's
     * highlighters, as JetBrains Client does.
     */
    val PROBLEMS =
      ToolWindow("Problems View", "Problems", "expui/toolwindows/problems.svg", Place.BOTTOM_LEFT)
    /** The frontend's own in JetBrains Client too; [NotificationsToolWindow] draws it. */
    val NOTIFICATIONS =
      ToolWindow(
        "Notifications",
        IdeateBundle.message("toolwindow.stripe.Notifications"),
        "expui/toolwindows/notifications.svg",
        Place.RIGHT_TOP,
      )
    /** The frontend's own too, while it has a page ([withDocumentation]). */
    val DOCUMENTATION =
      ToolWindow(
        DOCUMENTATION_WINDOW,
        IdeateBundle.message("toolwindow.stripe.documentation.v2"),
        "expui/toolwindows/documentation.svg",
        Place.RIGHT_BOTTOM,
      )
  }
}

/**
 * The bar buttons of each [Place], and the rest of the available windows behind the ⋯ button
 * ([more]), which is on the [moreSide] bar, LEFT or RIGHT.
 */
data class ToolWindowButtons(
  val byPlace: Map<Place, List<ToolWindow>>,
  val more: List<ToolWindow>,
  val moreSide: Side = Side.LEFT,
) {
  /** Every available window: those with a button, then those behind ⋯, e.g. Find. */
  val all: List<ToolWindow>
    get() = byPlace.values.flatten() + more
}

/**
 * IntelliJ's new UI default layout (`DefaultToolWindowLayoutBuilderImpl.addPlatformDefaultsV2`):
 * these get a stripe button, in this order; any other window only when the backend asks for one
 * ([BackendToolWindow.onStripe]), else it is under ⋯. JetBrains Client keeps the user's own layout
 * on its side; the backend doesn't send it (docs/tool-windows.md).
 */
private val DEFAULT_LAYOUT =
  listOf(
    // Left
    "Project",
    "Commit",
    "Structure",
    // Bottom
    "Version Control",
    "Problems",
    "Problems View",
    "Terminal",
    "Services",
    // Run, Debug and Build: IntelliJ shows them once used; here whenever the backend lists them
    // (it does after the first run or build), as the other windows. ponytail: the order after
    // Services is a guess; check against IntelliJ's stripe.
    "Run",
    "Debug",
    "Build",
    // Right
    "Notifications",
    "AIAssistant",
    "Database",
    "Gradle",
    "Maven",
  )

/**
 * The buttons for the backend's [windows] plus Project and Terminal. Example: on a Mac backend with
 * no version control, left top: Project; left bottom: Structure; bottom left: Version Control,
 * Problems; right top: AI Chat, Database, Gradle; under ⋯: Coverage, Database Output, Endpoints,
 * Learn, Profiler, …; Commit is unavailable, so nowhere. With [saved] (JetBrains Client's
 * `ToolWindowManager`, IntelliJ's `WindowInfoImpl.anchor`/`side_tool`/`order`), a window the file
 * places takes that place, e.g. `anchor="right" side_tool="true"` puts Structure at RIGHT_BOTTOM;
 * within a place, windows with a saved `order` come first by it (Commit 0, Project 1), the rest
 * after them in DEFAULT_LAYOUT order.
 */
fun toolWindowButtons(
  windows: List<BackendToolWindow>,
  saved: SavedLayout? = null,
): ToolWindowButtons {
  // Structure is the backend's when it lists it (Lux); otherwise Ideate's own tree, as JetBrains
  // Client registers its frontend Structure when the backend's mode is FALLBACK.
  val own =
    listOf(ToolWindow.PROJECT, ToolWindow.TERMINAL, ToolWindow.NOTIFICATIONS) +
      listOfNotNull(ToolWindow.STRUCTURE.takeUnless { structureIsLux(windows) })
  val available =
    (own +
        windows
          .filter { window -> window.available && own.none { it.id == window.id } }
          .map { window ->
            ToolWindow(
              window.id,
              window.title,
              window.iconPath,
              Place.of(window.anchor, window.split),
            )
          })
      // A window JetBrains Client's layout puts on another side goes there (row 76 item 2).
      .map { window ->
        saved
          ?.places
          ?.get(window.id)
          ?.takeIf { it != window.place }
          ?.let {
            ToolWindow(window.id, window.title, window.icon, it)
          } ?: window
      }
  val onStripe = windows.filter { it.onStripe == true }.map { it.id }.toSet()
  // JetBrains Client's layout, as `ToolWindowManagerImpl.isButtonNeeded` reads it: a window listed
  // in the file has its button unless `show_stripe_button="false"` (`WindowInfoImpl`'s default is
  // true; `order` only sorts); an open window always has one. A window the file doesn't list
  // follows DEFAULT_LAYOUT and the backend's onStripe as before.
  val hidden = saved?.hiddenButtons.orEmpty()
  val listed = saved?.places.orEmpty().keys
  val open = saved?.visible.orEmpty()
  val (stripe, more) =
    available.partition {
      it.id in open ||
        if (it.id in listed) it.id !in hidden else it.id in DEFAULT_LAYOUT || it.id in onStripe
    }
  val orders = saved?.orders.orEmpty()
  val ordered =
    stripe.sortedWith(
      compareBy<ToolWindow> { orders[it.id] ?: Int.MAX_VALUE }
        .thenBy { DEFAULT_LAYOUT.indexOf(it.id).let { at -> if (at < 0) Int.MAX_VALUE else at } },
    )
  return ToolWindowButtons(
    byPlace = ordered.groupBy { it.place },
    more = more.sortedBy { it.title.lowercase() },
    moreSide = saved?.moreSide ?: Side.LEFT,
  )
}

/**
 * View | Tool Windows, IntelliJ's `ToolWindowsGroup`: [available] and, in grey, those of the
 * backend's [windows] that aren't yet, e.g. Commit without version control. First the ones with a
 * digit (⌘1, Alt+1) in its order, then the others by their id.
 */
internal fun toolWindowsMenu(
  available: List<ToolWindow>,
  windows: List<BackendToolWindow>,
  activate: (actionId: String) -> Unit,
): List<MenuItem> {
  fun item(id: String, title: String, icon: String?, enabled: Boolean): Pair<String, MenuItem> {
    val actionId = activateToolWindowActionId(id)
    return id to
      MenuItem(title, ActionMenus.shortcutText(actionId), enabled, icon) { activate(actionId) }
  }
  return (available.map { item(it.id, it.title, it.icon, enabled = true) } +
      windows
        .filter { window -> !window.available && available.none { it.id == window.id } }
        .map { item(it.id, it.title, it.iconPath, enabled = false) })
    .sortedWith(
      compareBy<Pair<String, MenuItem>, Char?>(nullsLast()) { toolWindowDigit(it.first) }
        .thenBy(String.CASE_INSENSITIVE_ORDER) { it.first },
    )
    .map { it.second }
}

/**
 * The layout after [window] was shown: its button stays on the bar from now on
 * (ToolWindowManagerImpl.showToolWindowImpl sets `isShowStripeButton = true`), so a window opened
 * from ⋯ keeps its button, e.g. Bookmarks at LEFT_TOP after Project. Its place is listed if it
 * wasn't; no `order` is given, so the button goes after the ordered ones, as the file's
 * `order="-1"` does on the next start.
 */
fun SavedLayout?.shown(window: ToolWindow): SavedLayout {
  val base = this ?: SavedLayout(emptySet(), emptyMap(), emptyMap())
  if (window.id in base.places && window.id !in base.hiddenButtons) return base
  return base.copy(
    places = mapOf(window.id to window.place) + base.places,
    hiddenButtons = base.hiddenButtons - window.id,
  )
}

/**
 * The layout after [window] moved to [place], in front of [before] or last there: Move To and a
 * dragged button. As `DesktopLayout.setAnchor`, the windows of a side share one `order` over both
 * halves, those after the moved one go up by one, and `normalizeOrder` numbers them from 0.
 * Example: Project 0, Commit 1, Structure 2 (split); Commit in front of Project gives Commit 0,
 * Project 1, Structure 2. Windows without a button keep their place in the order; [buttons] gives
 * the shown ones that have no order yet.
 */
fun SavedLayout?.moved(
  buttons: ToolWindowButtons,
  window: ToolWindow,
  place: Place,
  before: ToolWindow? = null,
): SavedLayout {
  val base = this ?: SavedLayout(emptySet(), emptyMap(), emptyMap())
  val ordered =
    base.orders.keys.filter { base.places[it]?.side == place.side }.sortedBy { base.orders[it] }
  val shown =
    Place.entries
      .filter { it.side == place.side }
      .flatMap { buttons.byPlace[it].orEmpty() }
      .map { it.id }
  val side = ((ordered + shown).distinct() - window.id).toMutableList()
  val at = before?.let { side.indexOf(it.id) } ?: -1
  side.add(if (at < 0) side.size else at, window.id)
  return base.copy(
    places = base.places + (window.id to place),
    orders = base.orders + side.withIndex().associate { (order, id) -> id to order },
  )
}

/**
 * The layout after Remove from Sidebar on [window]: no bar button until it is shown again
 * ([shown]), as `ToolWindowManagerImpl.hideToolWindow(removeFromStripe = true)` sets
 * `isShowStripeButton = false`. The window is in ⋯ then. It also stops counting as open: an open
 * window always has a button.
 */
fun SavedLayout?.removedFromSidebar(window: ToolWindow): SavedLayout {
  val base = this ?: SavedLayout(emptySet(), emptyMap(), emptyMap())
  return base.copy(
    visible = base.visible - window.id,
    places = mapOf(window.id to window.place) + base.places,
    hiddenButtons = base.hiddenButtons + window.id,
  )
}

/**
 * Whether the tabs of the window [id] are one drop-down (`WindowInfo.contentUiType` COMBO). When
 * the layout doesn't say, as in `DefaultToolWindowLayoutBuilderImpl`: Project and Notifications
 * are.
 */
fun SavedLayout?.groupsTabs(id: String): Boolean =
  this?.grouped?.get(id) ?: (id == "Project" || id == "Notifications")

/**
 * The layout after Group Tabs was switched on [window] (`ToolWindowManagerImpl.setContentUiType`).
 */
fun SavedLayout?.groupingTabs(window: ToolWindow, grouped: Boolean): SavedLayout {
  val base = this ?: SavedLayout(emptySet(), emptyMap(), emptyMap())
  return base.copy(grouped = base.grouped + (window.id to grouped))
}

/** The layout after ⋯ was moved to the [side] bar (`ToolWindowManagerImpl.setMoreButtonSide`). */
fun SavedLayout?.withMoreOn(side: Side): SavedLayout =
  (this ?: SavedLayout(emptySet(), emptyMap(), emptyMap())).copy(moreSide = side)

/**
 * The group ⋯ closes: the last one of its side's top stripe that has buttons, e.g. LEFT_BOTTOM
 * (Structure) when it has any, else LEFT_TOP. ToolWindowToolbar.initMoreButton adds the More button
 * to the top stripe's parent, after every group of the top stripe.
 */
fun ToolWindowButtons.morePlace(): Place =
  Place.entries
    .filter { it.side == moreSide }
    .let { (first, second) ->
      if (byPlace[second].isNullOrEmpty()) first else second
    }

/** The window's shape, which sets the rules of [ToolWindowState] (docs/mobile-layout.md). */
enum class ScreenLayout {
  /** Phone or tablet held upright: side pages, the editor or the bottom windows in the middle. */
  PORTRAIT,
  /**
   * Desktop, tablet held sideways: bars on both sides; the left pane, the editor and the right pane
   * side by side, with the bottom area under all three, as IntelliJ's default layout.
   */
  WIDE,
  /** Phone held sideways: one bar on the left, the editor and at most one tool window. */
  COMPACT,
}

/**
 * Upright when taller than wide; sideways, a window at least 600 dp tall (Android's tablet line,
 * `sw600dp`) gets the desktop rules, a shorter one the phone's. Measured on the window, so a
 * desktop window or a split-screen app picks its layout from its own size. Examples: a phone 411 ×
 * 891 → portrait; the same phone sideways 891 × 411 → compact; a desktop window 1200 × 800 → wide.
 */
fun screenLayout(widthDp: Float, heightDp: Float) =
  when {
    widthDp < heightDp -> ScreenLayout.PORTRAIT
    heightDp >= 600f -> ScreenLayout.WIDE
    else -> ScreenLayout.COMPACT
  }

/**
 * The window's layout. Not from the room the app gets: the soft keyboard makes that less tall, and
 * another layout would take the focus from the editor being typed in.
 */
@Composable
fun screenLayout(): ScreenLayout {
  val size = LocalWindowInfo.current.containerSize
  return with(LocalDensity.current) {
    screenLayout(size.width.toDp().value, size.height.toDp().value)
  }
}

/** Asks again each frame: a view in a `BoxWithConstraints` is there only once that is measured. */
internal suspend fun FocusRequester.requestWhenShown() {
  withTimeoutOrNull(FOCUS_WAIT_MS) { while (!requestFocus()) withFrameNanos {} }
}

/** Android's soft keyboard; a desktop has none. */
internal class SoftKeyboard(
  private val insets: WindowInsets,
  private val density: Density,
  private val controller: SoftwareKeyboardController?,
  private val platformIsOpen: (() -> Boolean)?,
) {
  val isOpen
    get() = platformIsOpen?.invoke() ?: (insets.getBottom(density) > 0)

  /**
   * Asks for the focus. A view that takes text opens the keyboard with it: one that [wasOpen] false
   * says the user had closed stays closed.
   */
  suspend fun giveFocus(wasOpen: Boolean, hasFocus: () -> Boolean, requestFocus: () -> Unit) {
    requestFocus()
    if (wasOpen) return
    withTimeoutOrNull(FOCUS_WAIT_MS) { snapshotFlow { hasFocus() }.first { it } } ?: return
    yield()
    controller?.hide()
  }
}

@Composable
internal fun rememberSoftKeyboard(): SoftKeyboard {
  val insets = WindowInsets.ime
  val density = LocalDensity.current
  val controller = LocalSoftwareKeyboardController.current
  val platformIsOpen = LocalSoftKeyboardOpen.current
  return remember(insets, density, controller, platformIsOpen) {
    SoftKeyboard(insets, density, controller, platformIsOpen)
  }
}

/**
 * The text fields in the tool windows, by name: a window's own focus request finds only its first
 * view.
 */
internal class WindowFields {
  private val requesters = mutableMapOf<String, FocusRequester>()
  /** The field with the focus. */
  var focused: String? = null
    private set

  /** The field that takes the focus after its window has it. */
  var next by mutableStateOf<String?>(null)

  suspend fun focusNext() {
    val field = next ?: return
    withTimeoutOrNull(FOCUS_WAIT_MS) {
      while (requesters[field]?.requestFocus() != true) withFrameNanos {}
    }
    next = null
  }

  fun focusChanged(field: String, hasFocus: Boolean) {
    if (hasFocus) focused = field else if (focused == field) focused = null
  }

  fun shown(field: String, requester: FocusRequester) {
    requesters[field] = requester
  }

  /** Its view is gone; in a new layout the next one has often come before. */
  fun gone(field: String, requester: FocusRequester) {
    if (requesters[field] !== requester) return
    requesters -= field
    focusChanged(field, false)
  }
}

/** Null outside the tool windows. */
internal val LocalWindowFields = staticCompositionLocalOf<WindowFields?> { null }

/** The focus of the text field [name], which its tool window finds again in a new layout. */
@Composable
internal fun rememberFieldFocus(name: String): FocusRequester {
  val focus = remember(name) { FocusRequester() }
  val fields = LocalWindowFields.current
  DisposableEffect(focus, fields) {
    fields?.shown(name, focus)
    onDispose { fields?.gone(name, focus) }
  }
  return focus
}

/**
 * Gives the view that had the focus in one [screenLayout] the focus in the next: each layout is a
 * tree of its own, and Compose takes the focus from a view that leaves a tree, also from one that
 * moves into the next. IntelliJ has one layout and keeps the focus. [focusedView]: null for none.
 */
@Composable
internal fun KeepFocusInNewLayout(
  keyboard: SoftKeyboard,
  focusedView: () -> Any?,
  hasFocus: () -> Boolean,
  requestFocus: (view: Any) -> Unit,
) {
  val layout = screenLayout()
  // In the composition that makes the new tree, so before the old one is gone.
  val before = remember(layout) { focusedView() }
  val keyboardWasOpen = remember(layout) { keyboard.isOpen }
  LaunchedEffect(layout) {
    if (before == null) return@LaunchedEffect
    // Until the old view's loss of the focus is known.
    withFrameNanos {}
    if (!hasFocus()) keyboard.giveFocus(keyboardWasOpen, hasFocus) { requestFocus(before) }
  }
}

/**
 * The open tool window of each [Place], at most one, as on IntelliJ's stripes. Opening another
 * window of the same place replaces it. The layout adds its own rule:
 * - [ScreenLayout.WIDE]: no more; both side panes and the bottom area can be open together, each
 *   opened or closed on its own.
 * - [ScreenLayout.COMPACT]: no more; the screen shows one window of one side, the others stay open.
 * - [ScreenLayout.PORTRAIT]: no more; the screen shows one page at a time.
 *
 * Every layout keeps the same open windows: Project, Structure and Problems open wide stay open
 * upright and sideways on a phone, whichever of them is on screen.
 */
class ToolWindowState {
  val open = mutableStateMapOf(Place.LEFT_TOP to ToolWindow.PROJECT)
  /** The window each place had last, for a swipe to an empty side page (phone upright). */
  private val last = mutableMapOf(Place.LEFT_TOP to ToolWindow.PROJECT)

  /** By id: [window] may be an older copy with the place it had before a move or a restore. */
  fun isOpen(window: ToolWindow) = open.values.any { it == window }

  /** The open windows as saved: place name to window id, e.g. `{"LEFT_TOP": "Project"}`. */
  fun saved(): Map<String, String> =
    open.entries.associate { (place, window) -> place.name to window.id }

  /** Opens the windows [saved] says, as far as [buttons] has them. */
  fun restore(saved: Map<String, String>, buttons: ToolWindowButtons) {
    val windows = buttons.byPlace.values.flatten() + buttons.more
    open.clear()
    for ((place, id) in saved) windows
      .firstOrNull { it.id == id }
      ?.let { open[Place.valueOf(place)] = it }
  }

  /** Opens [window] at its place; open at another one, it leaves that. */
  fun open(window: ToolWindow) {
    close(window)
    forget(window.id)
    open[window.place] = window
    last[window.place] = window
  }

  fun close(window: ToolWindow) {
    open.entries.firstOrNull { it.value == window }?.let { open.remove(it.key) }
  }

  /** Window [id] no longer exists, or not at its old place: a swipe must not open it there. */
  fun forget(id: String) {
    last.values.removeAll { it.id == id }
  }

  /**
   * The window COMPACT shows for [side]: of the side's open windows, the one first in [recent]
   * (most recently used first, e.g. `["Structure", "Project"]` → Structure), else the top or left
   * half's (`split = false`), else the other; null when the side has nothing open.
   *
   * No [side] saved (first run, or only ever saved wide): the side of the first id in [recent] that
   * is open (e.g. `["Terminal", "Project"]` with both open → BOTTOM), else LEFT when it has a
   * window open, else null (the editor alone).
   */
  fun compactWindow(side: Side?, recent: List<String>): ToolWindow? {
    val shownSide =
      side
        ?: recent
          .firstNotNullOfOrNull { id -> open.values.firstOrNull { it.id == id } }
          ?.place
          ?.side
        ?: Side.LEFT.takeIf { openOn(it).isNotEmpty() }
        ?: return null
    val candidates = openOn(shownSide).sortedBy { it.place.split }
    return candidates.minByOrNull { window ->
      recent.indexOf(window.id).let { if (it < 0) Int.MAX_VALUE else it }
    }
  }

  fun openOn(side: Side): List<ToolWindow> =
    Place.entries.filter { it.side == side }.mapNotNull { open[it] }

  /** Opens [side]'s last windows again, if it has none open; whether there is any now. */
  fun reopen(side: Side): Boolean {
    if (openOn(side).isEmpty())
      Place.entries
        .filter { it.side == side }
        .forEach { place -> last[place]?.let { open[place] = it } }
    return openOn(side).isNotEmpty()
  }

  /** Whether a swipe can show [side]: it has a window open or one to open again. */
  fun canShow(side: Side) =
    Place.entries.any { it.side == side && (open[it] != null || last[it] != null) }
}

/** What a tap on a window's button does: see [barAction]. */
enum class BarAction {
  CLOSE,
  SHOW,
  OPEN,
}

/**
 * The one rule for a window's button, the ⋯ popup and the backend's show request, in every layout:
 * open and on screen → [BarAction.CLOSE]; open but off screen (COMPACT showing Structure while
 * Project is open too, or PORTRAIT on the editor page) → [BarAction.SHOW], never closed; closed →
 * [BarAction.OPEN], which also shows it.
 */
fun barAction(open: Boolean, onScreen: Boolean) =
  when {
    open && onScreen -> BarAction.CLOSE
    open -> BarAction.SHOW
    else -> BarAction.OPEN
  }

/**
 * A tool window bar: the buttons of [top]'s places from the start, separated by lines where a group
 * ends, and [foot]'s places at the far end (IntelliJ's new UI keeps the bottom windows at the foot
 * of each side's bar), there with the first button lowest, as
 * `AbstractDroppableStripe.createButtonLayoutComparator` sorts them: Services, Terminal, Problems,
 * Version Control from the top. ⋯ (windows without a button) closes the left stripe's top part.
 * Scrolls when the buttons don't fit.
 */
@Composable
fun ToolWindowBar(
  buttons: ToolWindowButtons,
  open: Set<ToolWindow>,
  onClick: (ToolWindow) -> Unit,
  vertical: Boolean,
  windowFocused: Boolean,
  modifier: Modifier = Modifier,
  top: List<Place> = Place.entries,
  foot: List<Place> = emptyList(),
  /** The right side's bar: the buttons against the right edge, the highlight mirrored. */
  mirrored: Boolean = false,
  /** The id of the window that has the focus (IntelliJ's ToolWindow.isActive); null: none. */
  active: String? = null,
  /** The dot on a window's icon by the window's id, e.g. green on Debug while a program runs. */
  badges: Map<String, Color> = emptyMap(),
  drag: ToolWindowDrag = remember { ToolWindowDrag() },
  /** A side bar's width with the names under the icons ([StripeNames]); 0: no names. */
  namesWidth: Int = 0,
  /** The bar's inner edge was dragged: its new width. */
  onNamesWidth: (Int) -> Unit = {},
) {
  // ResizeStripeManager.createLayout: a bar without buttons keeps its own width.
  val named = namesWidth > 0 && vertical && buttons.hasButtonsIn(top + foot)
  val across = if (named) stripeButtonWidth(namesWidth) else Islands.stripeButtonWidth
  @Composable
  fun Separator(color: Color = Islands.toolbarSeparator) {
    // Measured against Gateway (2026-11-17): a 1 dp line as long as the highlight and lined up
    // with it, 5 dp from the buttons on either side.
    val length = across - Islands.stripeHighlightStart - Islands.stripeHighlightEnd
    val edge = if (mirrored) Islands.stripeHighlightEnd else Islands.stripeHighlightStart
    Box(
      (if (vertical)
          Modifier.padding(start = edge, end = edge, top = 5.dp, bottom = 5.dp).size(length, 1.dp)
        else
          Modifier.padding(start = 5.dp, end = 5.dp, bottom = Islands.stripeHighlightStart)
            .size(1.dp, length))
        .background(color),
    )
  }

  // One button's length, open for the dragged button ([target]); an empty half shows
  // AbstractDroppableStripe's dashed 30 × 30 box in it.
  @Composable
  fun Gap(target: Boolean, empty: Boolean) {
    val fill = Islands.color("ToolWindow.Button.DragAndDrop.buttonDropBackground")
    val border = Islands.color("ToolWindow.Button.DragAndDrop.buttonDropBorderColor")
    val along =
      drag.window?.takeIf { target }?.let { drag.lengthOf(it).dp } ?: Islands.stripeButtonLength
    Box(
      (if (vertical) Modifier.size(across, along) else Modifier.size(along, across)).drawBehind {
        val start = Islands.stripeHighlightStart.toPx()
        val end = Islands.stripeHighlightEnd.toPx()
        val inset = Islands.stripeHighlightTop.toPx()
        val topLeft =
          if (vertical) Offset(if (mirrored) end else start, inset) else Offset(inset, end)
        val area =
          if (vertical) Size(size.width - start - end, size.height - inset * 2)
          else Size(size.width - inset * 2, size.height - start - end)
        val radius = CornerRadius(Islands.stripeHighlightRadius.toPx())
        if (target) drawRoundRect(fill, topLeft, area, radius)
        if (empty) {
          val box = 30.dp.toPx()
          val dash = PathEffect.dashPathEffect(floatArrayOf(4.dp.toPx(), 4.dp.toPx()))
          drawRect(
            border,
            Offset((size.width - box) / 2, (size.height - box) / 2),
            Size(box, box),
            style = Stroke(1.dp.toPx(), pathEffect = dash),
          )
        }
      },
    )
  }

  val density = LocalDensity.current
  val dragged = drag.window
  val drop = drag.drop
  // The phone's one bar has all the places; ⋯ keeps its spot there.
  val oneBar = Place.LEFT_TOP in top && Place.RIGHT_TOP in top
  val morePlace =
    buttons
      .copy(
        byPlace = buttons.byPlace.mapValues { (_, windows) -> windows.filter { it != dragged } },
        moreSide = if (oneBar) Side.LEFT else buttons.moreSide,
      )
      .morePlace()

  @Composable
  fun Groups(places: List<Place>, fromTheFoot: Boolean = false) {
    var first = true
    // Over these groups both halves show, also an empty one.
    val over = drop != null && drop.place in places
    val drawn = dragged?.let { buttons.section(places, it, fromTheFoot).groups.toMap() }
    for (place in places) {
      val inOrder = buttons.byPlace[place].orEmpty()
      val group =
        if (drawn != null) drawn[place].orEmpty()
        else if (fromTheFoot) inOrder.asReversed() else inOrder
      val withMore = place == morePlace && buttons.more.isNotEmpty()
      val empty = over && drawn?.get(place)?.isEmpty() == true && places.size == 2
      if (group.isEmpty() && !withMore && !empty && drop?.place != place) continue
      if (!first)
        if (over && places.size == 2 && drawn?.values?.any { it.isEmpty() } == true)
          Separator(Islands.color("ToolWindow.Stripe.DragAndDrop.separatorColor"))
        else Separator()
      first = false
      val gapAt = drop?.index?.takeIf { drop.place == place }
      group.forEachIndexed { index, window ->
        if (gapAt == index) Gap(target = true, empty = false)
        Box(
          Modifier.onGloballyPositioned {
            drag.buttonBounds[window.id] = it.boundsInRoot().toDp(density)
          },
        ) {
          StripeButton(
            window.icon,
            window.title,
            window in open,
            window.id == active,
            vertical,
            mirrored,
            badge = badges[window.id],
            across = across,
            name = window.title.takeIf { named },
          ) {
            onClick(window)
          }
        }
      }
      if (gapAt == group.size || empty) Gap(target = gapAt == group.size, empty)
      // While it is dragged, ⋯ keeps its room (MoreSquareStripeButton.paint).
      if (withMore)
        Box(
          Modifier.alpha(if (drag.moreSide == null) 1f else 0f).onGloballyPositioned {
            drag.moreBounds = it.boundsInRoot().toDp(density).takeUnless { oneBar }
          },
        ) {
          MoreButton(buttons.more, onClick, vertical, mirrored, across)
        }
    }
  }

  val scroll = rememberScrollState()
  if (vertical) {
    BoxWithConstraints(
      modifier
        .width(Islands.stripeThickness + across - Islands.stripeButtonWidth)
        .alpha(if (Islands.isIslands && !windowFocused) Islands.inactiveAlpha else 1f)
        .dragsButtons(drag, vertical, mirrored, top, foot) { scroll.value },
    ) {
      Column(
        Modifier.fillMaxWidth().heightIn(min = maxHeight).verticalScroll(scroll),
        verticalArrangement = Arrangement.SpaceBetween,
        // Buttons against the window edge; the bar's extra 3 dp face the islands.
        horizontalAlignment = if (mirrored) Alignment.End else Alignment.Start,
      ) {
        Column(
          Modifier.padding(top = Islands.stripeTopInset),
          horizontalAlignment = if (mirrored) Alignment.End else Alignment.Start,
        ) {
          Groups(top)
        }
        Column(horizontalAlignment = if (mirrored) Alignment.End else Alignment.Start) {
          Groups(foot, fromTheFoot = true)
        }
      }
      if (named) {
        // ResizeStripeManager.mySplitter, over the room between the buttons and the islands.
        val pixels = LocalDensity.current.density
        Box(
          Modifier.align(if (mirrored) Alignment.CenterStart else Alignment.CenterEnd)
            .width(Islands.stripeThickness - Islands.stripeButtonWidth)
            .fillMaxHeight(),
          propagateMinConstraints = true,
        ) {
          Border(
            stacked = false,
            line = Color.Unspecified,
            lineThickness = 0.dp,
            onPress = {
              { delta ->
                val wider = (if (mirrored) -delta else delta) / pixels
                onNamesWidth(stripeNamesWidth(namesWidth + wider.roundToInt()))
              }
            },
            pill = false,
            onTouchDrag = {},
          )
        }
      }
    }
  } else {
    Row(
      modifier
        .height(Islands.stripeThickness)
        .dragsButtons(drag, vertical, mirrored, top + foot, emptyList()) { scroll.value }
        .horizontalScroll(scroll)
        .alpha(if (Islands.isIslands && !windowFocused) Islands.inactiveAlpha else 1f),
      verticalAlignment = Alignment.Bottom,
    ) {
      Groups(top + foot)
    }
  }
}

/**
 * ⋯: a menu of the tool windows that have no button, by name (IntelliJ's `MoreSquareStripeButton`).
 */
@Composable
private fun MoreButton(
  windows: List<ToolWindow>,
  onClick: (ToolWindow) -> Unit,
  vertical: Boolean,
  mirrored: Boolean,
  across: Dp,
) {
  var shown by remember { mutableStateOf(false) }
  Box {
    StripeButton(
      MORE_ICON,
      "More tool windows",
      shown,
      false,
      vertical,
      mirrored,
      across = across,
    ) {
      shown = true
    }
    if (shown)
      DropDownMenu(
        entries =
          windows.map { window ->
            MenuItem(window.title, iconPath = window.icon, onClick = { onClick(window) })
          },
        beside = vertical,
        onDismiss = { shown = false },
        mirrored = mirrored,
      )
  }
}

internal const val MORE_ICON = "expui/general/moreHorizontal.svg"

/**
 * A menu under the composable it is placed in (a Box around the button), or [beside] it on the
 * right ([mirrored]: on the left); moved up or left when there is no room.
 */
@Composable
internal fun DropDownMenu(
  entries: List<MenuEntry>,
  beside: Boolean,
  mirrored: Boolean = false,
  keepsIconColumn: Boolean = false,
  onDismiss: () -> Unit,
) {
  // Submenus beside their parent, except on a phone.
  val phone = isPhoneWindow()
  AppPopup(DropDownPosition(beside, mirrored), onDismissRequest = onDismiss) {
    Menu({ entries }, cascade = !phone, keepsIconColumn = keepsIconColumn, close = onDismiss)
  }
}

/**
 * Under ([beside]: next to) the parent layout, which is the button that opens the popup. A press on
 * that button while the popup is open closes it and is not a click
 * (`StackingPopupDispatcherImpl.needStopFurtherEventProcessing`; `WindowPopupHost`).
 */
class DropDownPosition(
  private val beside: Boolean,
  private val mirrored: Boolean = false,
  /** The button's place in the window, px, when it is not the parent layout. */
  val button: IntRect? = null,
  /** Moves the popup sideways, px. */
  private val offsetX: Int = 0,
  /** Over the button even with room under it. */
  private val above: Boolean = false,
  /** Between the button and the popup, px. */
  private val gap: Int = 0,
) : PopupPositionProvider {
  override fun calculatePosition(
    anchorBounds: IntRect,
    windowSize: IntSize,
    layoutDirection: LayoutDirection,
    popupContentSize: IntSize,
  ): IntOffset {
    val x =
      when {
        beside && mirrored -> anchorBounds.left - popupContentSize.width
        beside -> anchorBounds.right
        else -> anchorBounds.left
      } + offsetX
    var y = if (beside) anchorBounds.top else anchorBounds.bottom + gap
    if (above || y + popupContentSize.height > windowSize.height)
      y = (if (beside) anchorBounds.bottom else anchorBounds.top - gap) - popupContentSize.height
    return windowSize.keep(x, y, popupContentSize)
  }
}

/**
 * IntelliJ's `SquareStripeButton`: the whole button takes taps; a shown window's highlight and the
 * icon sit in the button minus the stripe's icon padding. A horizontal bar (under the islands)
 * turns the left stripe's button on its side: the window edge is at the bottom, the islands at the
 * top.
 */
@Composable
private fun StripeButton(
  iconPath: String?,
  description: String,
  selected: Boolean,
  focused: Boolean,
  vertical: Boolean,
  mirrored: Boolean = false,
  badge: Color? = null,
  across: Dp = Islands.stripeButtonWidth,
  /** Drawn under the icon (`SquareStripeButtonLookHorizontalText`); null: only the icon. */
  name: String? = null,
  onClick: () -> Unit,
) {
  val label = name?.let { stripeName(it, across, mirrored, focused) }
  val along = Islands.stripeButtonLength + (label?.height ?: 0.dp)
  val top = Islands.stripeHighlightTop
  val start = Islands.stripeHighlightStart
  val end = Islands.stripeHighlightEnd
  // IntelliJ's SquareStripeButtonLook: the hover and pressed fills take the selected highlight's
  // place and shape (ActionButton.hoverBackground / pressedBackground), not the whole button.
  val interaction = remember { MutableInteractionSource() }
  val hovered by interaction.collectIsHoveredAsState()
  val pressed by interaction.collectIsPressedAsState()
  // A mouse press is ActionButton's PUSHED state, painted as a shown window's.
  val look = stripeLook(Islands::color, selected || pressed, focused, hovered)
  val icons = LocalIcons.current
  val icon = iconPath?.let { path -> icons.painter(stripeIconPath(path, look.iconTint)) }
  // IntelliJ's SquareStripeButton.getAlignment: the tooltip goes on the side facing the islands; a
  // horizontal bar (IntelliJ's ToolWindowStripeExtension case) puts it above.
  HelpTooltip(
    description,
    when {
      !vertical -> TooltipAlignment.TOP
      mirrored -> TooltipAlignment.LEFT
      else -> TooltipAlignment.RIGHT
    },
  ) {
    Box(
      (if (vertical) Modifier.size(across, along) else Modifier.size(along, across))
        .focusProperties { canFocus = false }
        .clickable(interaction, indication = null, onClick = onClick)
        .drawWithContent {
          drawContent()
          label?.draw?.invoke(this)
        }
        .padding(
          if (vertical && mirrored) PaddingValues(start = end, top = top, end = start, bottom = top)
          else if (vertical) PaddingValues(start = start, top = top, end = end, bottom = top)
          else PaddingValues(start = top, top = end, end = top, bottom = start),
        )
        .background(
          look.fill ?: Color.Transparent,
          RoundedCornerShape(Islands.stripeHighlightRadius),
        )
        .then(
          look.border?.let {
            // paintLookBorder: DarculaUIUtil.LW (1) inside the fill, the same arc.
            Modifier.border(1.dp, it, RoundedCornerShape(Islands.stripeHighlightRadius))
          } ?: Modifier,
        ),
      contentAlignment = Alignment.Center,
    ) {
      icon?.let {
        Image(
          it,
          contentDescription = description,
          modifier =
            Modifier.padding(bottom = label?.height ?: 0.dp)
              .size(Islands.stripeIcon)
              .iconBadge(badge),
        )
      }
    }
  }
}

/**
 * What a button is wide in a bar of [namesWidth] ([StripeNames]): the bar without its 1 dp line.
 */
internal fun stripeButtonWidth(namesWidth: Int): Dp =
  if (namesWidth > 0) (stripeNamesWidth(namesWidth) - 1).dp else Islands.stripeButtonWidth

/** `ResizeStripeManager.checkMinMax`. */
internal fun stripeNamesWidth(width: Int): Int =
  width.coerceIn(if (Islands.density == UiDensity.COMPACT) 33 else 40, 100)

private fun ToolWindowButtons.hasButtonsIn(places: List<Place>) = places.any {
  byPlace[it].orEmpty().isNotEmpty()
}

/** A button's name: the room it adds to the button, and its drawing on the whole button. */
private class StripeName(val height: Dp, val draw: DrawScope.() -> Unit)

/**
 * `SquareStripeButtonLookHorizontalText`: [name] split at its first space into at most two lines, 3
 * under the icon, each centred; two words of the same length start at the same place. A line that
 * doesn't fit fades out over its last 3 dp.
 *
 * shortcut: `stripeShortTitleProvider` ("PR", "Docs") is not sent by the backend, so those two show
 * their whole title; use it if a later protocol has it.
 */
@Composable
private fun stripeName(name: String, across: Dp, mirrored: Boolean, focused: Boolean): StripeName {
  val measurer = rememberTextMeasurer()
  val density = LocalDensity.current.density
  // RelativeFont.TINY: twice smaller by 1.09.
  val style =
    LocalClientFonts.current
      .label()
      .copy(
        fontSize = (uiFontSize / 1.09f / 1.09f).sp,
        color =
          Islands.color(
            if (focused) "ToolWindow.Button.selectedForeground" else "ToolWindow.Button.foreground",
          ),
      )
  val lines =
    name.trim().split(" ", limit = 2).map {
      measurer.measure(it, style, maxLines = 1, softWrap = false)
    }
  // FontMetrics.getHeight rounds the ascent and the descent up, each by itself: 14 at 13.
  val ascent = lines.first().firstBaseline / density
  val lineHeight = ceil(ascent) + ceil(lines.first().size.height / density - ascent)
  val compact = Islands.density == UiDensity.COMPACT
  val padding = if (compact) 4 else 6
  // StripeToolbar.Button.leftStripeTextOffset, rightStripeTextOffset: 2 and -2 with Islands.
  val offset = if (compact || !Islands.isIslands) 0 else if (mirrored) -2 else 2
  val left = (padding + offset) * density
  val room = (across.value - padding * 2) * density
  val top =
    ((Islands.stripeButtonLength + Islands.stripeIcon).value / 2 + STRIPE_NAME_GAP) * density
  return StripeName((STRIPE_NAME_GAP + lineHeight * lines.size).dp) {
    val first = maxOf(0f, (room - lines[0].size.width) / 2)
    lines.forEachIndexed { index, line ->
      val sameLength = index > 0 && line.layoutInput.text.length == lines[0].layoutInput.text.length
      val start = if (sameLength) first else maxOf(0f, (room - line.size.width) / 2)
      val y = top + (index * lineHeight + (lineHeight - line.size.height / density) / 2) * density
      clipRect(left, 0f, left + room, size.height) {
        if (line.size.width <= room) drawText(line, topLeft = Offset(left + start, y))
        else
          drawText(
            line,
            Brush.horizontalGradient(
              0f to style.color,
              1 - 3 * density / room to style.color,
              1 - 3 * density / room to style.color.copy(alpha = style.color.alpha * .6f),
              1f to Color.Transparent,
              endX = room,
            ),
            topLeft = Offset(left, y),
          )
      }
    }
  }
}

private const val STRIPE_NAME_GAP = 3

/** One state of a stripe button as SquareStripeButtonLook paints it; null: not painted. */
data class StripeLook(val fill: Color?, val border: Color?, val iconTint: Color?)

/**
 * SquareStripeButtonLook's getState, paintBackground, paintBorder and paintIcon for a button whose
 * window is [visible] (or pressed), [focused] (ToolWindow.isActive) or [hovered], reading theme
 * keys through [color]. Focused: SELECTED, ToolWindow.Button.selectedBackground, no border, the
 * icon as a stroke icon in selectedForeground. Visible: PUSHED, ActionButton.pressedBackground and
 * pressedBorderColor. Hovered: the base ROLLOVER, hoverBackground and hoverBorderColor. Else none.
 */
fun stripeLook(
  color: (String) -> Color,
  visible: Boolean,
  focused: Boolean,
  hovered: Boolean,
): StripeLook =
  when {
    focused ->
      StripeLook(
        color("ToolWindow.Button.selectedBackground"),
        null,
        color("ToolWindow.Button.selectedForeground"),
      )
    visible ->
      StripeLook(
        color("ActionButton.pressedBackground"),
        color("ActionButton.pressedBorderColor"),
        null,
      )
    hovered ->
      StripeLook(
        color("ActionButton.hoverBackground"),
        color("ActionButton.hoverBorderColor"),
        null,
      )
    else -> StripeLook(null, null, null)
  }

/**
 * The icon a stripe button draws: with a [tint] (a focused button) in that one colour, as
 * SquareStripeButtonLook.paintIcon's toStrokeIcon ([IconJar.STROKE_PREFIX]). A picture (PNG) has no
 * strokes and stays as it is.
 */
internal fun stripeIconPath(path: String, tint: Color?): String =
  if (tint != null && path.endsWith(".svg")) "${IconJar.STROKE_PREFIX}${tint.hex()}/$path" else path

private fun Color.hex() = "%06X".format(toArgb() and 0xFFFFFF)

/**
 * A tool window island: header with the title, then [content]. With [views] the title is a view
 * selector, e.g. "Project ▾" with Project, Packages, Project Files, …: the [title] and a chevron
 * that open the views as a menu (the new UI's `ComboContentLayout`).
 */
@Composable
fun ToolWindowPanel(
  window: ToolWindow,
  /**
   * Whether a line under the header, in ToolWindow.Header.borderColor, sets the title apart from
   * the content; see [headerLineShown] for IntelliJ's rule. The scrolled case (d) is added here:
   * the content reports it through [LocalHeaderScrolled].
   */
  headerLine: Boolean,
  modifier: Modifier = Modifier,
  /** On the header's own row: the drag of the window by its header. */
  headerModifier: Modifier = Modifier,
  /**
   * Null: no title, as in the cells of a split window after its first and for Project's views as
   * tabs (`HIDE_ID_LABEL`).
   */
  title: String? = window.title,
  views: List<MenuEntry>? = null,
  /**
   * Content in the header after the title, taking the room up to the buttons: the Terminal's tabs.
   * It gets whether the window has the focus, IntelliJ's `window.isActive()` that header tabs are
   * painted by, and the header buttons' alpha ([headerButtonsAlpha]) for its own buttons (the
   * Terminal's +, IntelliJ's `tabToolbar`).
   */
  headerContent: (@Composable (isActive: Boolean, buttonsAlpha: Float) -> Unit)? = null,
  /** The header's buttons, left to right, before Hide. */
  actions: List<HeaderAction> = emptyList(),
  /**
   * The ⋮ (Options) menu's items, between [actions] and Hide; none: no ⋮. For a backend window, its
   * gear actions (`BeIdeaToolWindow.additionalGearActions`), which IntelliJ puts first in that
   * menu. ponytail: IntelliJ's own items (View Mode, Move To, Resize, …) are not in it.
   */
  options: List<MenuEntry> = emptyList(),
  /** A backend window's buttons right after the title (`titleActions`), e.g. Bookmarks'. */
  titleButtons: List<MenuEntry> = emptyList(),
  /** A backend window's header toolbar (`headerToolbar`), before ⋮, e.g. Database's. */
  toolbarButtons: List<MenuEntry> = emptyList(),
  /** Hide (IntelliJ's "—" at the header's end); null: no Hide button. */
  onHide: (() -> Unit)? = null,
  /**
   * A press anywhere in the header, its buttons included: activate the window and focus its
   * content, as ToolWindowHeader's mouse listeners do (fireActivated, then requestContentFocus).
   * The buttons don't take the focus themselves (row 124), so without this a header click activated
   * nothing.
   */
  onHeaderPress: () -> Unit = {},
  /** The focus is in another cell of a split window: the buttons show, the tabs stay grey. */
  windowActive: Boolean = false,
  /**
   * IntelliJ's setting `ide.always.show.tool.window.header.icons`, here also on while the screen is
   * used with a finger, which has no hover (docs/deviations.md D129).
   */
  alwaysShowsButtons: Boolean = false,
  content: @Composable () -> Unit,
) {
  val fonts = LocalClientFonts.current
  val scrolled = remember { mutableStateOf(false) }
  val hiddenTabs = remember { HiddenHeaderTabs() }
  // The focus is somewhere in this window: IntelliJ's ToolWindow.isActive().
  var isActive by remember { mutableStateOf(false) }
  val hover = remember { MutableInteractionSource() }
  val windowHovered by hover.collectIsHoveredAsState()
  var narrow by remember { mutableStateOf(false) }
  var optionsShown by remember { mutableStateOf(false) }
  val density = LocalDensity.current
  // InternalDecoratorImpl.updateActiveAndHoverState: the header's buttons show while the window is
  // narrow, hovered, active or has its ⋮ menu open, and fade out otherwise.
  val buttonsAlpha =
    headerButtonsAlpha(
      narrow ||
        alwaysShowsButtons ||
        windowHovered ||
        optionsShown ||
        hiddenTabs.listShown ||
        isActive ||
        windowActive,
    )
  Column(
    modifier
      .onFocusChanged { isActive = it.hasFocus }
      .hoverable(hover)
      .onSizeChanged { narrow = it.width < with(density) { NARROW_WINDOW.toPx() } },
  ) {
    Row(
      Modifier.fillMaxWidth()
        .height(Islands.headerHeight)
        .then(headerModifier)
        .pointerInput(onHeaderPress) {
          // Initial pass, never consumed: the buttons still get their click.
          awaitEachGesture {
            awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
            onHeaderPress()
          }
        }
        .padding(start = if (title == null) 0.dp else Islands.headerLeftInset),
      verticalAlignment = Alignment.CenterVertically,
    ) {
      // The buttons at the end get their room first, as ToolWindowHeader's toolbar in the EAST.
      Row(Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically) {
        // Bold in the new UI (ComboContentLayout: BaseLabel(ui, ExperimentalUI.isNewUI())). Inter
        // has no Bold file; IntelliJ draws bold UI text with Inter SemiBold.
        var viewsShown by remember { mutableStateOf(false) }
        if (title != null)
          // Without tabs beside it the title is cut before the buttons that follow it.
          Box(if (headerContent == null) Modifier.weight(1f, fill = false) else Modifier) {
            Row(
              if (views == null) Modifier
              else
                Modifier.focusProperties { canFocus = false }
                  .clickable { viewsShown = true }
                  .padding(vertical = 4.dp),
              verticalAlignment = Alignment.CenterVertically,
            ) {
              val style = fonts.toolWindowTitle()
              BasicText(
                title,
                Modifier.weight(1f, fill = false).stringWidth(title, style),
                style = style,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
              )
              if (views != null)
                LocalIcons.current.painter("expui/general/chevronDown.svg")?.let {
                  Image(it, null, Modifier.padding(start = 2.dp).size(16.dp))
                }
            }
            if (viewsShown && views != null)
              DropDownMenu(
                views,
                beside = false,
                keepsIconColumn = true,
                onDismiss = { viewsShown = false },
              )
          }
        if (titleButtons.isNotEmpty()) {
          Spacer(Modifier.width(4.dp))
          Box(Modifier.alpha(buttonsAlpha)) { HeaderEntryButtons(titleButtons) }
        }
        if (headerContent != null) {
          Spacer(
            Modifier.width(
              if (title == null) Islands.untitledHeaderTabStart else Islands.headerTitleEndInset,
            ),
          )
          Box(Modifier.weight(1f)) {
            CompositionLocalProvider(LocalHiddenHeaderTabs provides hiddenTabs) {
              headerContent(isActive, buttonsAlpha)
            }
          }
        }
      }
      // `ToolWindowHeader`'s toolbarPanel: hidden buttons leave their room to the tabs, except in a
      // window at the bottom, where it is kept.
      if (buttonsAlpha > 0f || window.place.side == Side.BOTTOM)
        Row(
          Modifier.alpha(buttonsAlpha).padding(end = 6.dp),
          verticalAlignment = Alignment.CenterVertically,
        ) {
          if (hiddenTabs.indices.isNotEmpty())
            IconButton(
              "expui/general/chevronDownLarge.svg",
              IdeateBundle.message("editor.tabs.show.hidden"),
              { hiddenTabs.listShown = true },
              Modifier.padding(end = 2.dp).onGloballyPositioned {
                hiddenTabs.button = it.boundsInWindow().roundToIntRect()
              },
            )
          HeaderEntryButtons(toolbarButtons)
          actions.forEach {
            HeaderActionButton(it)
            // Measured in JetBrains Client: 1×20, 5 after the button and 4 before the next.
            if (it.dividerAfter)
              Box(
                Modifier.padding(start = 3.dp, end = 4.dp)
                  .size(1.dp, 20.dp)
                  .background(Islands.toolbarSeparator),
              )
          }
          if (options.isNotEmpty()) {
            Box {
              IconButton(
                "expui/general/moreVertical.svg",
                IdeateBundle.message("toolwindow.options"),
                { optionsShown = true },
                Modifier.padding(end = 2.dp),
                selected = optionsShown,
              )
              if (optionsShown)
                DropDownMenu(options, beside = false, onDismiss = { optionsShown = false })
            }
          }
          onHide?.let {
            IconButton("expui/general/hide.svg", "Hide", it, Modifier.padding(end = 2.dp))
          }
        }
    }
    if (headerLine || scrolled.value)
      Box(Modifier.fillMaxWidth().height(1.dp).background(Bars.headerBorder))
    Box(Modifier.fillMaxWidth().weight(1f)) {
      CompositionLocalProvider(LocalHeaderScrolled provides scrolled) { content() }
    }
  }
}

/**
 * IntelliJ's rule for the line under a tool window header (new UI,
 * `ToolWindowHeader.paintComponent`), without the scrolled case ([LocalHeaderScrolled]). It is
 * drawn when any of these holds:
 * - [docked at the bottom][bottom] (`anchor == BOTTOM`): Run, Build, Terminal, Problems, Git;
 * - the header shows tabs, more than one [tabCount] (TABBED content, `Run: Main, Slow`);
 * - a [toolbar] sits right under the header (`hasTopToolbar()`, e.g. Gradle);
 * - [portrait]: Ideate's phone held upright, where the window covers the editor.
 *
 * `HIDE_HEADER_BOTTOM_LINE` would switch it off, but nothing in Community sets it.
 */
fun headerLineShown(bottom: Boolean, tabCount: Int, toolbar: Boolean, portrait: Boolean) =
  bottom || tabCount > 1 || toolbar || portrait

/**
 * Set by a tool window's scrolling content to true while it is scrolled away from its top, which
 * IntelliJ shows as a line under the header (`ToolWindowHeader.SCROLLED_STATE`, from
 * `ScrollPaneTracker`). Null outside a [ToolWindowPanel].
 */
val LocalHeaderScrolled = compositionLocalOf<MutableState<Boolean>?> { null }

/** Reports whether [listState] is scrolled away from its first row to [LocalHeaderScrolled]. */
@Composable
fun ReportHeaderScrolled(listState: LazyListState) {
  val scrolled = LocalHeaderScrolled.current ?: return
  val away by
    remember(listState) {
      derivedStateOf {
        listState.firstVisibleItemIndex > 0 || listState.firstVisibleItemScrollOffset > 0
      }
    }
  // After the composition, not during it: writing state while composing recomposes again.
  SideEffect { scrolled.value = away }
  DisposableEffect(Unit) { onDispose { scrolled.value = false } }
}

/**
 * A tool window header button: an icon from the icons jar and its name (IntelliJ's tooltip), e.g.
 * `expui/general/locate.svg`, "Select Opened File". [opensPopup]: a small arrow over the icon
 * (`LayeredIcon.ADD_WITH_DROPDOWN`). [onClick] gets the button's place in the window, dp.
 */
class HeaderAction(
  val iconPath: String,
  val name: String,
  val enabled: Boolean = true,
  val opensPopup: Boolean = false,
  /** A divider between it and the next button. */
  val dividerAfter: Boolean = false,
  val onClick: (IntRect) -> Unit,
)

@Composable
private fun HeaderActionButton(action: HeaderAction) {
  var bounds by remember { mutableStateOf(Rect.Zero) }
  val density = LocalDensity.current.density
  Box(Modifier.padding(end = 2.dp).onGloballyPositioned { bounds = it.boundsInWindow() }) {
    IconButton(
      action.iconPath,
      action.name,
      onClick = {
        action.onClick(
          Rect(bounds.topLeft / density, bounds.bottomRight / density).roundToIntRect(),
        )
      },
      enabled = action.enabled,
    )
    if (action.opensPopup) DownArrow(action.enabled)
  }
}

/**
 * Backend actions as header buttons (`ActionButton`s in the header's toolbar): an item with an icon
 * is a button (faded and inert when disabled, filled when a toggle is on), a group with an icon
 * opens its items below it; items without an icon and separators are left out.
 */
@Composable
private fun HeaderEntryButtons(entries: List<MenuEntry>) {
  for (entry in entries) {
    when (entry) {
      is MenuItem ->
        entry.iconPath?.let { icon ->
          IconButton(
            icon,
            entry.label,
            onClick = entry.onClick,
            modifier = Modifier.padding(end = 2.dp),
            enabled = entry.enabled,
            selected = entry.checked == true,
          )
        }
      is SubMenu ->
        entry.iconPath?.let { icon ->
          var open by remember { mutableStateOf(false) }
          Box {
            IconButton(
              icon,
              entry.label,
              onClick = { if (entry.enabled) open = true },
              modifier = Modifier.padding(end = 2.dp),
              selected = open,
            )
            if (open) DropDownMenu(entry.entries, beside = false, onDismiss = { open = false })
          }
        }
      MenuSeparator,
      is MenuHeading -> Unit
    }
  }
}

/**
 * A tool window's action toolbar from the backend, e.g. Gradle's: IntelliJ's horizontal
 * `ActionToolbarImpl` inside the content, insets 5 top and bottom and 7 at the sides
 * (`ToolBar.horizontalToolbarInsets` in the new UI, the same down a [vertical] one), 22 dp buttons
 * with 16 dp icons, each in an `ActionButtonBorder` of 2 along the toolbar and 1 across it (so 26 ×
 * 24), separators 7 dp wide with a 1 dp line (`MySeparator`). A disabled action is gray and does
 * nothing; a group with an icon (Gradle's settings) opens its items below it. The text goes in the
 * description, as IntelliJ shows it in the tooltip.
 */
@Composable
fun ToolWindowToolbar(
  entries: List<MenuEntry>,
  modifier: Modifier = Modifier,
  /** A strip of buttons top to bottom, e.g. Problems at the bottom (`ProblemsViewPanel`). */
  vertical: Boolean = false,
  /** False inside the » popup: its toolbar shows every entry it is given (`NOWRAP_STRATEGY`). */
  overflow: Boolean = true,
  /**
   * The toolbar's tool window is docked on the right (`ToolWindowAnchor.RIGHT`): the » popup
   * right-aligns at the toolbar's right edge so it grows left toward the editor.
   */
  rightSide: Boolean = false,
  /** Runs after an entry's action, e.g. to close the » popup. */
  onEntryRun: () -> Unit = {},
  /** An item without an icon is a link (`ActionLink`), e.g. Hide Coverage; else it doesn't show. */
  linksShown: Boolean = false,
) {
  if (entries.isEmpty()) return
  val border =
    if (vertical) Modifier.padding(horizontal = 1.dp, vertical = 2.dp)
    else Modifier.padding(horizontal = 2.dp, vertical = 1.dp)
  val items: @Composable () -> Unit = {
    for (entry in entries) {
      when (entry) {
        is MenuItem -> {
          val onClick = {
            entry.onClick()
            onEntryRun()
          }
          val icon = entry.iconPath
          if (icon == null) {
            if (linksShown) Link(entry.label, onClick, enabled = entry.enabled)
            continue
          }
          IconButton(
            icon,
            entry.label,
            onClick,
            border,
            enabled = entry.enabled,
            // A toggle that is on keeps the pressed fill (ActionButton's selected state).
            selected = entry.checked == true,
          )
        }
        is SubMenu -> {
          val icon = entry.iconPath ?: continue
          var open by remember { mutableStateOf(false) }
          Box {
            IconButton(
              icon,
              entry.label,
              onClick = { open = true },
              border,
              enabled = entry.enabled,
            )
            if (entry.hasArrow) DownArrow(entry.enabled)
            if (open) DropDownMenu(entry.entries, beside = false, onDismiss = { open = false })
          }
        }
        MenuSeparator,
        is MenuHeading ->
          Box(
            if (vertical) Modifier.padding(vertical = 3.dp).size(18.dp, 1.dp)
            else Modifier.padding(horizontal = 3.dp).size(1.dp, 18.dp),
          ) {
            Box(Modifier.fillMaxSize().background(Islands.toolbarSeparator))
          }
      }
    }
  }
  // The first entry that didn't fit; entries.size when all fit (IntelliJ's AutoLayoutStrategy).
  var firstHiddenIndex by remember { mutableStateOf(Int.MAX_VALUE) }
  var popupShown by remember { mutableStateOf(false) }
  val expandStrip: @Composable () -> Unit = {
    // ActionToolbarImpl paints `ide/link.svg` at the auto-popup strip's end, centred.
    Box(
      Modifier.focusProperties { canFocus = false }.clickable { popupShown = true },
      contentAlignment = if (vertical) Alignment.BottomCenter else Alignment.CenterEnd,
    ) {
      LocalIcons.current.painter("ide/link.svg")?.let {
        Image(it, IdeateBundle.message("toolwindow.show.hidden.actions"), Modifier.size(12.dp))
      }
    }
  }
  val expandWidth = with(LocalDensity.current) { 12.dp.roundToPx() }
  Box(
    when {
      !overflow -> modifier
      vertical -> modifier.fillMaxHeight()
      else -> modifier.fillMaxWidth()
    },
  ) {
    Layout(
      contents = listOf(items, expandStrip),
      modifier =
        (if (vertical && overflow) Modifier.fillMaxHeight() else Modifier).padding(
          horizontal = 7.dp,
          vertical = 5.dp,
        ),
    ) { (entryMeasurables, stripMeasurables), constraints ->
      val loose = constraints.copy(minWidth = 0, minHeight = 0)
      val placeables = entryMeasurables.map { it.measure(loose) }
      val lengths = placeables.map { if (vertical) it.height else it.width }
      val available = if (vertical) constraints.maxHeight else constraints.maxWidth
      val count =
        if (overflow && available != Constraints.Infinity) fitCount(lengths, available, expandWidth)
        else placeables.size
      firstHiddenIndex = count
      val thickness = placeables.maxOfOrNull { if (vertical) it.width else it.height } ?: 0
      val used = lengths.take(count).sum()
      val strip =
        if (count < placeables.size)
          stripMeasurables
            .first()
            .measure(
              if (vertical) Constraints.fixed(thickness, available - used)
              else Constraints.fixed(available - used, thickness),
            )
        else null
      val width =
        if (vertical) thickness else constraints.constrainWidth(used + (strip?.width ?: 0))
      val height =
        if (vertical) constraints.constrainHeight(used + (strip?.height ?: 0)) else thickness
      layout(width, height) {
        var position = 0
        for (index in 0 until count) {
          val placeable = placeables[index]
          if (vertical) placeable.place((thickness - placeable.width) / 2, position)
          else placeable.place(position, (thickness - placeable.height) / 2)
          position += lengths[index]
        }
        if (vertical) strip?.place(0, position) else strip?.place(position, 0)
      }
    }
    if (popupShown) {
      // Without the focus the popup gets no Back of its own.
      LocalBackHandler.current(true) { popupShown = false }
      AppPopup(
        ExpandPopupPosition(vertical, rightSide),
        onDismissRequest = { popupShown = false },
        focusable = false,
      ) {
        Box(
          Modifier.background(Islands.popupBackground).border(1.dp, Islands.popupBorder),
        ) {
          ToolWindowToolbar(
            // Horizontal: the whole group in one row; vertical: only the hidden ones.
            if (vertical) hiddenEntries(entries, firstHiddenIndex) else entries,
            vertical = vertical,
            overflow = false,
            linksShown = linksShown,
            onEntryRun = {
              popupShown = false
              onEntryRun()
            },
          )
        }
      }
    }
  }
}

/**
 * The entries after the first [shown] ones that have a button (items without an icon show none).
 */
private fun hiddenEntries(entries: List<MenuEntry>, shown: Int): List<MenuEntry> {
  var buttons = 0
  return entries.filter { entry ->
    val hasButton =
      when (entry) {
        is MenuItem -> entry.iconPath != null
        is SubMenu -> entry.iconPath != null
        MenuSeparator,
        is MenuHeading -> true
      }
    if (hasButton) buttons++
    hasButton && buttons > shown
  }
}

/**
 * How many entries of [widths] fit in [available] from the start (IntelliJ's `AutoLayoutStrategy`):
 * every entry but the last must also leave [expandWidth] for the » mark.
 */
internal fun fitCount(widths: List<Int>, available: Int, expandWidth: Int): Int {
  var position = 0
  for ((index, width) in widths.withIndex()) {
    val reserve = if (index == widths.lastIndex) 0 else expandWidth
    if (position + width + reserve > available) return index
    position += width
  }
  return widths.size
}

/**
 * The » popup: horizontal at the toolbar's own place; vertical with its bottom at the toolbar's.
 * When horizontal and `rightSide` is true, the popup's right edge aligns with the toolbar's right
 * edge so it grows to the left toward the editor (`ActionToolbarImpl.showAutoPopup`, IntelliJ 263).
 */
private class ExpandPopupPosition(private val vertical: Boolean, private val rightSide: Boolean) :
  PopupPositionProvider {
  override fun calculatePosition(
    anchorBounds: IntRect,
    windowSize: IntSize,
    layoutDirection: LayoutDirection,
    popupContentSize: IntSize,
  ): IntOffset =
    calculateToolbarPopupPosition(
      anchorBounds,
      windowSize,
      layoutDirection,
      popupContentSize,
      vertical,
      rightSide,
    )
}

/**
 * Positions a toolbar popup so it stays on screen, anchored to the toolbar's bounds.
 *
 * Horizontal: left-aligned by default, or right-aligned when `rightSide` so the popup grows left
 * toward the editor. Vertical: left-aligned, with the popup's bottom at the toolbar's bottom, on
 * either side.
 */
internal fun calculateToolbarPopupPosition(
  anchorBounds: IntRect,
  windowSize: IntSize,
  layoutDirection: LayoutDirection,
  popupContentSize: IntSize,
  vertical: Boolean,
  rightSide: Boolean,
): IntOffset {
  val x =
    if (vertical || !rightSide) anchorBounds.left else anchorBounds.right - popupContentSize.width
  val y = if (vertical) anchorBounds.bottom - popupContentSize.height else anchorBounds.top
  return windowSize.keep(x, y, popupContentSize)
}

/** Colors and fixed sizes of the bars; the sizes that follow the UI density are in [Islands]. */
private object Bars {
  val headerBorder
    get() = Islands.toolWindowBorder // ToolWindow.Header.borderColor
}

/**
 * The entries every window's ⋮ menu and tab menu end with, as in
 * `ToolWindowImpl.GearActionGroup.getChildren`: Group Tabs (`ToggleContentUiTypeAction`), View
 * Mode, Move To, Resize, a separator, Remove from Sidebar (`RemoveStripeButtonAction`).
 */
fun windowMenu(
  place: Place,
  maximized: Boolean,
  onMove: (Place) -> Unit,
  onStretch: (grow: Boolean) -> Unit,
  onMaximize: () -> Unit,
  onRemove: () -> Unit,
  /** Group Tabs' check mark; null for a window that never had two tabs, which has no such item. */
  grouped: Boolean? = null,
  onGroup: (Boolean) -> Unit = {},
  /** [closeAllTabsItem]; null when no tab can be closed. */
  closeAll: MenuItem? = null,
): List<MenuEntry> =
  listOfNotNull(
    closeAll,
    grouped?.let {
      MenuItem(IdeateBundle.message("toolwindow.group.tabs"), checked = it) { onGroup(!it) }
    },
    viewModeMenu,
    moveToMenu(place, onMove),
    resizeMenu(place.side, maximized, onStretch, onMaximize),
    MenuSeparator,
    MenuItem(IdeateBundle.message("toolwindow.remove.from.sidebar"), onClick = onRemove),
  )

/**
 * `TabbedContentAction.CloseAllAction`: closes every tab of [tabs] that can be closed, each as its
 * own Close Tab does; null when there is none (`canCloseAllContents`).
 */
fun closeAllTabsItem(tabs: HeaderTabList?): MenuItem? {
  val closeable = tabs?.names?.indices?.filter(tabs::isCloseable).orEmpty()
  if (tabs == null || closeable.isEmpty()) return null
  return MenuItem(IdeateBundle.message("toolwindow.close.all")) { tabs.onClose(closeable, null) }
}

/** `ToolWindowImpl.HideAction`. */
fun hideWindowItem(onHide: () -> Unit) =
  MenuItem(
    IdeateBundle.message("toolwindow.button.hide"),
    ActionMenus.shortcutText("HideActiveWindow"),
    onClick = onHide,
  )

/**
 * `ToolWindowImpl.HelpAction`, the last row: the page about [windowId] in IntelliJ's help; nothing
 * for a window without a help id. JetBrains Client has one for Project (`HelpID.PROJECT_VIEWS`) and
 * Debug (`DefaultDebugExecutor.getHelpId`).
 *
 * shortcut: the page of the newest version of IntelliJ IDEA, not of the backend's version and
 * product, which Ideate doesn't know; add them to the address when it does.
 */
fun windowHelpRows(windowId: String, open: (String) -> Unit): List<MenuEntry> {
  val helpId =
    when (windowId) {
      ToolWindow.PROJECT.id -> "viewingStructure.projectViews"
      DEBUG_WINDOW -> "debugging.DebugWindow"
      else -> return emptyList()
    }
  return listOf(
    MenuSeparator,
    MenuItem(
      IdeateBundle.message("action.group.help"),
      iconPath = "expui/general/help.svg",
      onClick = { open("https://www.jetbrains.com/help/idea/?$helpId") },
    ),
  )
}

/**
 * The menu of a window's button on the bar, `createPopupGroup` in `SquareStripeButton.kt`: Hide,
 * which takes the button off the bar too, Move To and [showNames] (null on the phone's bar, which
 * has no names).
 */
fun buttonMenu(
  place: Place,
  onHide: () -> Unit,
  onMove: (Place) -> Unit,
  showNames: MenuEntry? = null,
): List<MenuEntry> =
  listOf(
    MenuItem(IdeateBundle.message("toolwindow.button.hide"), onClick = onHide),
    MenuSeparator,
    moveToMenu(place, onMove),
  ) + listOfNotNull(MenuSeparator.takeIf { showNames != null }, showNames)

/** `ToolWindowShowNamesAction`. */
fun showNamesItem(names: StripeNames, onChange: (StripeNames) -> Unit): MenuEntry =
  MenuItem(IdeateBundle.message("toolwindow.show.names"), checked = names.shown) {
    onChange(if (names.shown) StripeNames() else StripeNames.SHOWN)
  }

/** The menu of ⋯, `MoreSquareStripeButton.createPopupGroup`: "Move to Right Side". */
fun moreButtonMenu(side: Side, onMove: (Side) -> Unit): List<MenuEntry> {
  val entry =
    if (side == Side.LEFT)
      MenuItem(IdeateBundle.message("toolwindow.more.move.right")) { onMove(Side.RIGHT) }
    else MenuItem(IdeateBundle.message("toolwindow.more.move.left")) { onMove(Side.LEFT) }
  return listOf(entry)
}

/**
 * IntelliJ's Move To group in a tool window's ⋮ menu (`ToolWindowMoveAction.Group`, New UI: no top
 * places), in its order; the window's own place is greyed out, as `update` disables an applied one.
 */
fun moveToMenu(current: Place, onMove: (Place) -> Unit): SubMenu =
  SubMenu(
    IdeateBundle.message("toolwindow.move.to"),
    listOf(
        Triple(Place.LEFT_TOP, IdeateBundle.message("toolwindow.move.to.left.top"), "LeftTop"),
        Triple(
          Place.LEFT_BOTTOM,
          IdeateBundle.message("toolwindow.move.to.left.bottom"),
          "LeftBottom",
        ),
        Triple(
          Place.BOTTOM_LEFT,
          IdeateBundle.message("toolwindow.move.to.bottom.left"),
          "BottomLeft",
        ),
        Triple(
          Place.BOTTOM_RIGHT,
          IdeateBundle.message("toolwindow.move.to.bottom.right"),
          "BottomRight",
        ),
        Triple(
          Place.RIGHT_BOTTOM,
          IdeateBundle.message("toolwindow.move.to.right.bottom"),
          "RightBottom",
        ),
        Triple(Place.RIGHT_TOP, IdeateBundle.message("toolwindow.move.to.right.top"), "RightTop"),
      )
      .map { (place, label, iconName) ->
        // e.g. expui/actions/moveToLeftTop.svg
        MenuItem(
          label,
          enabled = place != current,
          iconPath = "expui/actions/moveTo$iconName.svg",
        ) {
          onMove(place)
        }
      },
  )

/**
 * IntelliJ's Resize group (`ResizeActionGroup`): Stretch to Left and Right for a window on a side,
 * Top and Bottom for one at the bottom (`ResizeToolWindowAction.update`), then Maximize Tool
 * Window, which reads Restore Tool Window Size while the window is maximized. It has no check mark:
 * `MaximizeToolWindowAction` isn't `Toggleable`. [onStretch] gets true when the window grows: on
 * the left, Stretch to Right; on the right, Stretch to Left; at the bottom, Stretch to Top.
 */
fun resizeMenu(
  side: Side,
  maximized: Boolean,
  onStretch: (grow: Boolean) -> Unit,
  onMaximize: () -> Unit,
): SubMenu {
  fun shortcutOf(action: ToolWindowAction) = ActionMenus.shortcutText(action.actionId)
  val sideways = side != Side.BOTTOM
  return SubMenu(
    IdeateBundle.message("toolwindow.resize"),
    listOf(
      MenuItem(
        IdeateBundle.message("toolwindow.resize.stretch.left"),
        shortcut = shortcutOf(ToolWindowAction.RESIZE_LEFT),
        enabled = sideways,
      ) {
        onStretch(side == Side.RIGHT)
      },
      MenuItem(
        IdeateBundle.message("toolwindow.resize.stretch.right"),
        shortcut = shortcutOf(ToolWindowAction.RESIZE_RIGHT),
        enabled = sideways,
      ) {
        onStretch(side == Side.LEFT)
      },
      MenuItem(
        IdeateBundle.message("toolwindow.resize.stretch.top"),
        shortcut = shortcutOf(ToolWindowAction.RESIZE_UP),
        enabled = !sideways,
      ) {
        onStretch(true)
      },
      MenuItem(
        IdeateBundle.message("toolwindow.resize.stretch.bottom"),
        shortcut = shortcutOf(ToolWindowAction.RESIZE_DOWN),
        enabled = !sideways,
      ) {
        onStretch(false)
      },
      MenuItem(
        if (maximized) IdeateBundle.message("toolwindow.resize.restore")
        else IdeateBundle.message("toolwindow.resize.maximize"),
        shortcut = shortcutOf(ToolWindowAction.MAXIMIZE),
        onClick = onMaximize,
      ),
    ),
  )
}

/**
 * IntelliJ's View Mode group (`TW.ViewModeGroup`): Dock Pinned, Dock Unpinned, Undock, Float,
 * Window, the window's mode checked. Ideate's windows are always docked and pinned, so that one is
 * checked and the others are greyed out (best guess, agreed with fable: Ideate has no floating or
 * separate windows, and no auto-hide).
 */
// ponytail: Dock Unpinned (hide when focus leaves) is the one a phone could use; add it then.
val viewModeMenu: SubMenu =
  SubMenu(
    IdeateBundle.message("toolwindow.view.mode"),
    listOf(
      MenuItem(IdeateBundle.message("toolwindow.view.mode.dock.pinned"), checked = true),
      MenuItem(
        IdeateBundle.message("toolwindow.view.mode.dock.unpinned"),
        enabled = false,
        checked = false,
      ),
      MenuItem(
        IdeateBundle.message("toolwindow.view.mode.undock"),
        enabled = false,
        checked = false,
      ),
      MenuItem(
        IdeateBundle.message("toolwindow.view.mode.float"),
        enabled = false,
        checked = false,
      ),
      MenuItem(
        IdeateBundle.message("toolwindow.view.mode.window"),
        enabled = false,
        checked = false,
      ),
    ),
  )

/** Below this width a window's header buttons always show (InternalDecoratorImpl's `narrow`). */
private val NARROW_WINDOW = 120.dp

/**
 * The header buttons' alpha, fading to [visible] as IntelliJ's `AlphaAnimationContext` does with
 * its `ShowHideAnimator` ([headerFade]).
 */
@Composable
private fun headerButtonsAlpha(visible: Boolean): Float {
  val alpha = remember { Animatable(if (visible) 1f else 0f) }
  LaunchedEffect(visible) {
    alpha.animateTo(if (visible) 1f else 0f, headerFade(visible, alpha.value))
  }
  return alpha.value
}

/**
 * `ShowHideAnimator`'s timing from alpha [from], linear, with the registry defaults: showing takes
 * 130 ms (`ide.animation.showing.duration`, no delay); hiding waits 140 ms
 * (`ide.animation.hiding.delay`), then takes 150 ms (`ide.animation.hiding.duration`). A fade that
 * starts part way takes only the part left, without the delay.
 */
internal fun headerFade(visible: Boolean, from: Float): TweenSpec<Float> =
  when {
    visible -> tween(((1 - from) * 130).roundToInt(), easing = LinearEasing)
    from < 1f -> tween((from * 150).roundToInt(), easing = LinearEasing)
    else -> tween(150, delayMillis = 140, easing = LinearEasing)
  }
