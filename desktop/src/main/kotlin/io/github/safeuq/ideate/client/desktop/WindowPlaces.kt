package io.github.safeuq.ideate.client.desktop

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.awt.ComposeWindow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.WindowPlacement
import androidx.compose.ui.window.WindowPosition
import androidx.compose.ui.window.WindowState
import io.github.safeuq.ideate.client.connect.OpenedAs
import io.github.safeuq.ideate.client.connect.WindowBounds
import io.github.safeuq.ideate.client.connect.WindowBoundsStore
import io.github.safeuq.ideate.client.session.DockPlace
import io.github.safeuq.ideate.client.ui.PaneWeights
import java.awt.Dimension
import java.awt.GraphicsEnvironment
import java.awt.Point
import java.awt.Rectangle
import java.awt.Toolkit
import kotlin.math.min
import kotlin.math.roundToInt
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop

/** A screen in AWT's points: [all] of it, and the part the menu bar and the Dock leave [free]. */
internal data class Screen(val all: Rectangle, val free: Rectangle)

/** The screens there are now, the main one first. */
internal fun screens(): List<Screen> {
  val environment = GraphicsEnvironment.getLocalGraphicsEnvironment()
  val main = environment.defaultScreenDevice
  return (listOf(main) + environment.screenDevices.filter { it != main }).map { device ->
    val configuration = device.defaultConfiguration
    val insets = Toolkit.getDefaultToolkit().getScreenInsets(configuration)
    val all = configuration.bounds
    Screen(
      all,
      Rectangle(
        all.x + insets.left,
        all.y + insets.top,
        all.width - insets.left - insets.right,
        all.height - insets.top - insets.bottom,
      ),
    )
  }
}

/**
 * `FrameBoundsConverter.convertFromDeviceSpaceAndFitToScreen`: [saved] on the screen its middle is
 * on, no larger than that screen; null when there is no such screen any more, e.g. an external one
 * that was unplugged. [minimum] is a project window's; a dialog has its own.
 */
internal fun fitToScreen(
  saved: WindowBounds,
  screens: List<Screen>,
  minimum: Dimension = Dimension(MIN_WIDTH, MIN_HEIGHT),
): Rectangle? {
  val bounds =
    Rectangle(
      saved.x,
      saved.y,
      maxOf(saved.width, minimum.width),
      maxOf(saved.height, minimum.height),
    )
  val screen = screens.of(bounds) ?: return null
  val left = screen.free.x - TOLERANCE
  val top = screen.free.y - TOLERANCE
  return Rectangle(
    maxOf(bounds.x, left),
    maxOf(bounds.y, top),
    min(bounds.width, screen.free.width + TOLERANCE),
    min(bounds.height, screen.free.height + TOLERANCE),
  )
}

/**
 * `DockManagerImpl.createNewDockContainerFor`: a window for editors of [size] with its middle at
 * [pointer], moved and cut to fit the screen that is on.
 */
internal fun placeAround(pointer: Offset, size: Size, screens: List<Screen>): DockPlace {
  val free =
    (screens.firstOrNull { it.all.contains(pointer.x.toInt(), pointer.y.toInt()) }
        ?: screens.first())
      .free
  val width = min(size.width.roundToInt(), free.width)
  val height = min(size.height.roundToInt() + DOCK_FRAME_HEIGHT, free.height)
  val x = (pointer.x - size.width / 2).roundToInt().coerceIn(free.x, free.x + free.width - width)
  val y = (pointer.y - size.height / 2).roundToInt().coerceIn(free.y, free.y + free.height - height)
  return DockPlace(
    WindowBounds(x, y, width, height),
    WindowBounds(free.x, free.y, free.width, free.height),
  )
}

/** A dock's title bar, status bar and the gap above its editors, as measured on macOS. */
private const val DOCK_FRAME_HEIGHT = 60

/** The project window's size without a saved one (`IdeProjectFrameAllocator.setDefaultSize`). */
private fun defaultEditorSize(screen: Screen) =
  Rectangle(min(1400, screen.free.width - 20), min(1000, screen.free.height - 40))

/** The project window's place without a saved one: the middle of the main screen. */
internal fun defaultEditorBounds(main: Screen) =
  defaultEditorSize(main).apply {
    x = main.free.x + (main.free.width - width) / 2
    y = main.free.y + (main.free.height - height) / 2
  }

/**
 * The welcome window's place without a saved one (`FlatWelcomeFrame.updateComponentsAndResize`).
 */
internal fun defaultConnectionsBounds(main: Screen) =
  Rectangle(
    main.free.x + (main.free.width - 800) / 2,
    main.free.y + (main.free.height - 650) / 3,
    800,
    650,
  )

private fun List<Screen>.of(bounds: Rectangle) = firstOrNull {
  it.all.contains(Point(bounds.x + bounds.width / 2, bounds.y + bounds.height / 2))
}

/**
 * A window that opens at [saved] and knows its place, as `createIdeFrame` and `FrameStateListener`
 * do for the project's frame. [state] is the window's own; [applyTo] follows once the window is on
 * screen, and after each [show].
 */
internal class PlacedWindow(
  saved: WindowBounds?,
  private val screens: () -> List<Screen>,
  private val default: (Screen) -> Rectangle,
  private val onMac: Boolean = System.getProperty("os.name").startsWith("Mac"),
) {
  val state = WindowState()

  /** The bounds the window has, or goes back to when it is neither maximized nor full screen. */
  private var normal = Rectangle()
  private var maximized = false
  /** The sizes [state] can have before the window is maximized or full screen. */
  private var sizesBefore = emptySet<DpSize>()

  /**
   * What the window is about to become (`IdeFrameImpl.isAboutToBeMaximized`): until it is, its
   * bounds are not the user's.
   */
  private var becoming: WindowPlacement? = null

  /** [show] gave the open window these bounds; [applyTo] sets them. */
  private var toApply: Rectangle? = null
  private var fullScreenAsked = false

  /** The place it was opened at. */
  private var opened = WindowBounds(0, 0, 0, 0)

  init {
    show(saved)
    // The window isn't there yet: Compose makes it from the state.
    toApply?.let(::setState)
    toApply = null
    if (becoming == WindowPlacement.Maximized) state.placement = WindowPlacement.Maximized
  }

  internal fun setState(bounds: Rectangle) {
    state.position = WindowPosition(bounds.x.dp, bounds.y.dp)
    state.size = DpSize(bounds.width.dp, bounds.height.dp)
  }

  /**
   * Puts the window at [saved], or at the default place when that is nowhere on today's screens.
   */
  fun show(saved: WindowBounds?) {
    val now = screens()
    normal = saved?.let { fitToScreen(it, now) } ?: default(now.first())
    maximized = saved?.maximized == true
    val fullScreen = saved?.fullScreen == true
    // On macOS setExtendedState(maximized) may un-maximize a frame that is too large already, so
    // createIdeFrame restores only its location then, with the default size.
    val bounds =
      if (maximized && !fullScreen && onMac)
        defaultEditorSize(now.of(normal) ?: now.first()).apply { location = normal.location }
      else normal
    sizesBefore = setOf(state.size, DpSize(bounds.width.dp, bounds.height.dp))
    toApply = bounds
    fullScreenAsked = false
    becoming =
      when {
        fullScreen -> WindowPlacement.Fullscreen
        maximized -> WindowPlacement.Maximized
        else -> null
      }
    opened = WindowBounds(normal.x, normal.y, normal.width, normal.height, maximized, fullScreen)
  }

  /**
   * Puts the [window] on screen where [show] wants it. Not through [state]: an event from the
   * window's opening can arrive in between and set the state back to the first size, and Compose
   * would set the size again after the window was maximized, which undoes that (both seen live). A
   * full-screen window goes there only now, as `updateFullScreenState` after `isVisible`.
   */
  fun applyTo(window: ComposeWindow) = apply(window::setBounds) { window.placement = it }

  internal fun apply(setBounds: (Rectangle) -> Unit, setPlacement: (WindowPlacement) -> Unit) {
    toApply?.let { bounds ->
      toApply = null
      setBounds(bounds)
      if (becoming == null) setState(bounds)
      if (becoming == WindowPlacement.Maximized) setPlacement(WindowPlacement.Maximized)
    }
    if (becoming == WindowPlacement.Fullscreen && !fullScreenAsked) {
      fullScreenAsked = true
      setPlacement(WindowPlacement.Fullscreen)
    }
  }

  /** The window has the place it was given, and isn't on its way to a maximized one any more. */
  val arrived: Boolean
    get() {
      if (becoming != null && state.placement == becoming && state.size !in sizesBefore)
        becoming = null
      return becoming == null && toApply == null
    }

  /** The window didn't get maximized or full screen; from now on its bounds are what they are. */
  fun stopWaiting() {
    becoming = null
  }

  val moved: Boolean
    get() = current() != opened

  /** The place to save (`updateFrameInfo`). Read it when a move has settled, not during one. */
  fun current(): WindowBounds {
    if (!arrived) return opened
    val fullScreen = state.placement == WindowPlacement.Fullscreen
    val position = state.position
    val bounds =
      Rectangle(
        position.x.value.roundToInt(),
        position.y.value.roundToInt(),
        state.size.width.value.roundToInt(),
        state.size.height.value.roundToInt(),
      )
    val screens = screens()
    val screen = screens.of(bounds)
    when (state.placement) {
      WindowPlacement.Floating -> {
        // As large as the whole screen, menu bar included: on its way to or from full screen.
        val switching = screen != null && bounds.contains(screen.all)
        if (!switching && bounds.width >= MIN_SAVED && bounds.height >= MIN_SAVED) {
          normal = bounds
          maximized = false
        }
      }
      WindowPlacement.Maximized -> {
        maximized = true
        // Moved to another screen while maximized (WindowManagerImpl.getNormalFrameBounds).
        val before = screens.of(normal)
        if (before != null && screen != null && before != screen)
          normal = normal.movedAndScaled(before.all, screen.all)
      }
      WindowPlacement.Fullscreen -> {}
    }
    return WindowBounds(normal.x, normal.y, normal.width, normal.height, maximized, fullScreen)
  }

  /** [current] with its screen without the menu bar and the Dock (`updateScreenRectangle`). */
  fun dockPlace(): DockPlace {
    val bounds = current()
    val screen = screens().of(Rectangle(bounds.x, bounds.y, bounds.width, bounds.height))?.free
    return DockPlace(bounds, screen?.let { WindowBounds(it.x, it.y, it.width, it.height) })
  }
}

/**
 * [save] runs once a move or resize of the [window] has settled, and when it closes or the app
 * quits.
 */
@OptIn(FlowPreview::class)
@Composable
internal fun KeepsItsPlace(window: ComposeWindow, place: PlacedWindow, save: () -> Unit) {
  LaunchedEffect(place) {
    while (!window.isShowing) delay(20)
    place.applyTo(window)
    delay(EditorWindowPlace.NAMING_MS * 2)
    place.stopWaiting()
  }
  LaunchedEffect(place) {
    val state = place.state
    snapshotFlow { Triple(state.position, state.size, state.placement) }
      .drop(1)
      .debounce(PaneWeights.SAVE_DELAY_MS)
      .collect { save() }
  }
  DisposableEffect(place) {
    onDispose {
      // The event of a move just before may not have come yet.
      if (place.state.placement == WindowPlacement.Floating) place.setState(window.bounds)
      save()
    }
  }
}

/**
 * [content] once the main window [isShown]. After a restart a dock's window is asked for before
 * that; shown first, it would be behind the main one.
 */
@Composable
internal fun AfterShown(isShown: () -> Boolean, content: @Composable () -> Unit) {
  val shown by
    produceState(isShown()) {
      while (!isShown()) delay(20)
      value = true
    }
  if (shown) content()
}

/** One place per window: a reconnect gives the window another session, not another place. */
@Composable
internal fun rememberEditorPlace(store: WindowBoundsStore, opened: () -> OpenedAs) = remember {
  EditorWindowPlace(store, opened())
}

/**
 * [KeepsItsPlace] for the editor window, which finds its place by the project that [session]
 * [shows].
 */
@Composable
internal fun <Session> KeepsItsPlace(
  window: ComposeWindow,
  place: EditorWindowPlace,
  session: Session,
  shows: (Session) -> Flow<ShownProject>,
) {
  KeepsItsPlace(window, place.window, place::save)
  LaunchedEffect(session) {
    shows(session).distinctUntilChanged().collect { (id, path) ->
      if (id == null) return@collect
      place.shows(id, path)
      if (window.isShowing) place.window.applyTo(window)
    }
  }
}

/** The project's id, null until the backend has named it, and its folder. */
internal data class ShownProject(val id: String?, val path: String?)

/** `ScreenUtil.moveAndScale`. */
private fun Rectangle.movedAndScaled(from: Rectangle, to: Rectangle): Rectangle {
  val across = to.width.toDouble() / from.width
  val down = to.height.toDouble() / from.height
  return Rectangle(
    (to.x + (x - from.x) * across).toInt(),
    (to.y + (y - from.y) * down).toInt(),
    (width * across).toInt(),
    (height * down).toInt(),
  )
}

/**
 * The editor window's place, one per project. IntelliJ makes the frame when it knows the project;
 * Ideate's window opens before the backend has named it, so it opens where the project was that
 * [opened] showed last. When another project turns out to be shown, the window goes to that one's
 * place: once, within [NAMING_MS], and not after the user has moved it. A project shown later in
 * the same window takes the window's place, as in a frame that IntelliJ reuses.
 */
internal class EditorWindowPlace(
  private val store: WindowBoundsStore,
  private val opened: OpenedAs,
  screens: () -> List<Screen> = ::screens,
  private val onMac: Boolean = System.getProperty("os.name").startsWith("Mac"),
  private val clock: () -> Long = { System.nanoTime() / 1_000_000 },
) {
  private val expected = store.expected(opened)
  private val expectedPlace = expected?.let(store::project)

  // Only the address is known: the window gets maximized or full screen once the project is sure,
  // so that it never has to come back from there.
  private val unsure =
    opened.path == null && expectedPlace?.let { it.maximized || it.fullScreen } == true
  val window =
    PlacedWindow(
      if (unsure) expectedPlace?.copy(maximized = false, fullScreen = false) else expectedPlace,
      screens,
      ::defaultEditorBounds,
      onMac,
    )
  private val start = clock()
  private var project: String? = null
  private var placed = false
  private var taken = false

  private val inTime
    get() = clock() - start <= NAMING_MS

  /** The window shows the project [id] in the folder [path]. */
  fun shows(id: String, path: String?) {
    if (placed && id == project) return
    val later = placed && project != null
    project = id
    if (later) {
      taken = true
      store.showed(opened.address, path, id)
      save()
      return
    }
    // A history entry's project can come after another one the backend had open.
    if (opened.path != null && path != opened.path) return
    placed = true
    store.showed(opened.address, path, id)
    if (inTime && !window.moved) {
      val own = store.project(id)
      if (own != null && (unsure || own != expectedPlace)) window.show(own)
    }
  }

  /**
   * Saves the place for the project shown, if the user chose it: nothing is written at the start.
   */
  fun save() {
    val shown = project ?: return
    if (taken || window.moved) store.saveProject(shown, window.current())
  }

  /**
   * Waits until the window has the size the project's tool windows are laid out in, as
   * `ToolWindowPane.setWeight` waits for a frame about to be maximized; at most [NAMING_MS] from
   * the window's opening.
   */
  suspend fun awaitPlace(id: String) {
    while (inTime && !(project == id && window.arrived)) delay(POLL_MS)
  }

  companion object {
    const val NAMING_MS = 2000L
    private const val POLL_MS = 20L
  }
}

// FrameBoundsConverter's MIN_WIDTH and MIN_HEIGHT, and ide.project.frame.screen.bounds.tolerance.
private const val MIN_WIDTH = 350
private const val MIN_HEIGHT = 150
private const val TOLERANCE = 10

/** Smaller bounds are nonsense (`checkForNonsenseBounds`, which only logs them). */
private const val MIN_SAVED = 100
