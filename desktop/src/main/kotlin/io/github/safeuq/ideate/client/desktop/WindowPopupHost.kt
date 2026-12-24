package io.github.safeuq.ideate.client.desktop

import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.currentCompositionLocalContext
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.awt.ComposeDialog
import androidx.compose.ui.awt.awtEventOrNull
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.PointerEvent
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.round
import androidx.compose.ui.unit.roundToIntRect
import androidx.compose.ui.window.PopupPositionProvider
import io.github.safeuq.ideate.client.ui.DropDownPosition
import io.github.safeuq.ideate.client.ui.component.LocalPopupHost
import io.github.safeuq.ideate.client.ui.component.PopupFrame
import io.github.safeuq.ideate.client.ui.component.PopupHost
import io.github.safeuq.ideate.client.ui.component.PopupPlacement
import io.github.safeuq.ideate.client.ui.component.RoomLimit
import io.github.safeuq.ideate.client.ui.component.isPlainPress
import java.awt.AWTEvent
import java.awt.Component
import java.awt.Dialog
import java.awt.Rectangle
import java.awt.Toolkit
import java.awt.Window
import java.awt.event.AWTEventListener
import java.awt.event.MouseEvent
import java.awt.event.WindowEvent
import java.awt.event.WindowFocusListener
import javax.swing.RootPaneContainer
import javax.swing.SwingUtilities
import kotlin.math.ceil
import kotlin.math.roundToInt

/**
 * Each popup in its own borderless window owned by [owner], as IntelliJ's popups are, so a menu
 * near the window's edge goes past it (docs/intellij-look.md section 24). The popup's
 * [PopupPositionProvider] works in the screen's usable area (no menu bar, no Dock): `windowSize` is
 * that area and the anchor is placed in it, so the providers' "keep inside the window" keeps the
 * popup on screen. Content is measured against that area too, not against the window.
 *
 * Example, 2x screen of 1512 × 982 points with a 33 point menu bar, window content at (200, 100): a
 * menu asked for at (40, 600) in the window gets anchor `(400 + 80, 134 + 1200)` px and
 * `windowSize` `3024 × 1898` px.
 *
 * A popup opened from inside a popup (a submenu) is owned by that popup's window, so its anchor is
 * measured from there. [parentPopups] are the popup windows it was opened from, outermost first; a
 * click on one of them closes only this popup, a click anywhere else also runs [closeParents], as
 * IntelliJ's `WizardPopup` closes its parent chain.
 */
class WindowPopupHost(
  private val owner: Window,
  private val parentPopups: List<Window> = emptyList(),
  private val closeParents: () -> Unit = {},
) : PopupHost {
  override val framesPopups = true

  /** The open popups that belong to a button ([DropDownPosition]) of [owner]. */
  private val openPopups = mutableListOf<ButtonPopup>()

  /** The button of the popup that closed last because [owner] got the focus, and when, in ms. */
  private var closedByFocus: Pair<IntRect, Long>? = null

  /**
   * [owner]'s content. A plain left press on a button whose popup is open closes the popup and goes
   * no further, as IntelliJ's `StackingPopupDispatcherImpl.needStopFurtherEventProcessing`: the
   * click would open it again. The press may come just after the popup closed because it lost the
   * focus to [owner]; `PopupState.isRecentlyHidden`'s 200 ms tell that from a later click.
   */
  @Composable
  override fun Content(content: @Composable () -> Unit) {
    var layer by remember { mutableStateOf<LayoutCoordinates?>(null) }
    Box(
      Modifier.onPlaced { layer = it }
        .pointerInput(this) {
          awaitPointerEventScope {
            while (true) {
              val event = awaitPointerEvent(PointerEventPass.Initial)
              if (event.type != PointerEventType.Press || !closesPopup(event, layer)) continue
              event.changes.forEach { it.consume() }
              do {
                val next = awaitPointerEvent(PointerEventPass.Initial)
                next.changes.forEach { it.consume() }
              } while (next.changes.any { it.pressed })
            }
          }
        },
      propagateMinConstraints = true,
    ) {
      content()
    }
  }

  private fun closesPopup(event: PointerEvent, layer: LayoutCoordinates?): Boolean {
    val closed = closedByFocus
    closedByFocus = null
    if (!isPlainPress(event)) return false
    val change = event.changes.first()
    val point = (layer?.localToWindow(change.position) ?: return false).round()
    val open = openPopups.lastOrNull { it.button()?.contains(point) == true }
    open?.dismiss?.invoke()
    val pressed = event.awtEventOrNull?.`when` ?: System.currentTimeMillis()
    return open != null ||
      closed != null && closed.first.contains(point) && pressed - closed.second < RECENTLY_HIDDEN
  }

  // setContent's key listeners are experimental in Compose 1.12.
  @OptIn(ExperimentalComposeUiApi::class)
  @Composable
  override fun Show(
    position: PopupPositionProvider,
    onDismissRequest: (() -> Unit)?,
    focusable: Boolean,
    frame: PopupFrame?,
    content: @Composable () -> Unit,
  ) {
    val locals = currentCompositionLocalContext
    val currentContent by rememberUpdatedState(content)
    val currentDismiss by rememberUpdatedState(onDismissRequest)
    val currentPosition by rememberUpdatedState(position)
    val currentFrame by rememberUpdatedState(frame)
    // The layout this popup is called in, in the owner window's px, as Compose's Popup anchors.
    var anchor by remember { mutableStateOf<IntRect?>(null) }
    var contentSize by remember { mutableStateOf<IntSize?>(null) }
    val buttonPopup = remember {
      ButtonPopup(
        {
          when (val place = currentPosition) {
            is DropDownPosition -> place.button ?: anchor
            is PopupPlacement -> place.button
            else -> null
          }
        },
      ) {
        currentDismiss?.invoke()
      }
    }
    Layout(
      content = {},
      modifier =
        Modifier.onGloballyPositioned { coordinates ->
          anchor = popupAnchor(coordinates.parentLayoutCoordinates ?: coordinates)
        },
    ) { _, _ ->
      layout(0, 0) {}
    }
    val dialog =
      remember(focusable) {
        ComposeDialog(owner, Dialog.ModalityType.MODELESS).apply {
          isUndecorated = true
          isTransparent = true
          isResizable = false
          type = Window.Type.POPUP
          focusableWindowState = focusable
        }
      }
    val framed =
      remember(dialog) {
        if (frame == null) null else FramedPopup(dialog, owner) { currentFrame!! }
      }
    DisposableEffect(dialog) {
      dialog.setContent(
        onPreviewKeyEvent = { false },
        onKeyEvent = { event ->
          // Escape closes the popup, as Compose's Popup does (dismissOnBackPress).
          val escape = event.type == KeyEventType.KeyDown && event.key == Key.Escape
          if (escape) currentDismiss?.invoke()
          escape && currentDismiss != null
        },
      ) {
        val childHost =
          WindowPopupHost(dialog, parentPopups + dialog) {
            if (currentFrame?.pinned != true) currentDismiss?.invoke()
            closeParents()
          }
        CompositionLocalProvider(locals) {
          CompositionLocalProvider(LocalPopupHost provides childHost) {
            val limit = screenArea(owner)
            // Measured against the screen, not the dialog's current size, which starts at 1 × 1.
            Layout(
              { childHost.Content(currentContent) },
              framed?.let { Modifier.framed(it) } ?: Modifier,
            ) { measurables, _ ->
              val constraints =
                framed?.size(this)?.let { Constraints.fixed(it.width, it.height) }
                  ?: Constraints(maxWidth = limit.width, maxHeight = limit.height)
              val placeables = measurables.map { it.measure(constraints) }
              val width = placeables.maxOfOrNull { it.width } ?: 0
              val height = placeables.maxOfOrNull { it.height } ?: 0
              contentSize = IntSize(width, height)
              layout(width, height) { placeables.forEach { it.place(0, 0) } }
            }
          }
        }
      }
      // A click outside (the owner, another app) takes the focus away and closes the popup.
      val focusListener =
        object : WindowFocusListener {
          override fun windowGainedFocus(event: WindowEvent) = Unit

          override fun windowLostFocus(event: WindowEvent) {
            val opposite = event.oppositeWindow
            if (opposite != null && isOwnedBy(opposite, dialog)) return
            if (currentFrame?.pinned == true) return
            if (opposite === owner)
              closedByFocus = buttonPopup.button()?.let { it to System.currentTimeMillis() }
            currentDismiss?.invoke()
            if (opposite == null || opposite !in parentPopups) closeParents()
          }
        }
      dialog.addWindowFocusListener(focusListener)
      // A popup that never takes the focus (the usages list after a ⌘-click) never loses it
      // either, so a press anywhere outside it closes it, as IntelliJ's popups with
      // cancelOnClickOutside (IdePopupManager on MOUSE_PRESSED).
      val pressListener = AWTEventListener { event ->
        if (focusable || event.id != MouseEvent.MOUSE_PRESSED) return@AWTEventListener
        val source = event.source as? Component ?: return@AWTEventListener
        val window = source as? Window ?: SwingUtilities.getWindowAncestor(source)
        if (window == null || !isOwnedBy(window, dialog)) currentDismiss?.invoke()
      }
      Toolkit.getDefaultToolkit().addAWTEventListener(pressListener, AWTEvent.MOUSE_EVENT_MASK)
      openPopups += buttonPopup
      dialog.setSize(1, 1)
      dialog.isVisible = true
      onDispose {
        openPopups -= buttonPopup
        Toolkit.getDefaultToolkit().removeAWTEventListener(pressListener)
        dialog.removeWindowFocusListener(focusListener)
        // A submenu that closes gives the keys back to its parent menu, not to the main window
        // (which would close the parent as a click outside it).
        if (parentPopups.isNotEmpty() && dialog.isFocused) owner.toFront()
        dialog.dispose()
      }
    }
    LaunchedEffect(dialog, anchor, contentSize, currentPosition, frame?.pinned) {
      val anchorInWindow = anchor ?: return@LaunchedEffect
      val size = contentSize ?: return@LaunchedEffect
      if (framed?.staysInPlace() == true) return@LaunchedEffect
      val bounds = popupBounds(owner, anchorInWindow, size, currentPosition)
      if (bounds.height * owner.graphicsConfiguration.defaultTransform.scaleX < size.height - 1)
        framed?.openWith(bounds.size)
      dialog.bounds = bounds
    }
  }
}

/** A popup that belongs to a button; [button]: its place in the owner window, px. */
private class ButtonPopup(val button: () -> IntRect?, val dismiss: () -> Unit)

/** `PopupState.isRecentlyHidden`, in ms. */
private const val RECENTLY_HIDDEN = 200L

/**
 * The bounds of a popup's parent layout in its window's px. `boundsInWindow` is 0, 0 for a layout
 * without a size, which still has a place (issue 515: the list of a header's hidden tabs).
 */
internal fun popupAnchor(parent: LayoutCoordinates): IntRect {
  val bounds = parent.boundsInWindow()
  return if (bounds.isEmpty) IntRect(parent.positionInWindow().round(), parent.size)
  else bounds.roundToIntRect()
}

/**
 * Where a popup of [size] px goes on screen, in AWT points: [position] gets [anchorInWindow] moved
 * into the screen's usable area and that area's size, both in px.
 */
internal fun popupBounds(
  owner: Window,
  anchorInWindow: IntRect,
  size: IntSize,
  position: PopupPositionProvider,
): Rectangle {
  val area = usableScreen(owner)
  val scale = owner.graphicsConfiguration.defaultTransform.scaleX
  val origin =
    (owner as? RootPaneContainer)?.contentPane?.locationOnScreen ?: owner.locationOnScreen
  val shiftX = ((origin.x - area.x) * scale).roundToInt()
  val shiftY = ((origin.y - area.y) * scale).roundToInt()
  val anchor = anchorInWindow.translate(shiftX, shiftY)
  val screen = IntSize((area.width * scale).roundToInt(), (area.height * scale).roundToInt())
  val mostHeight = (position as? RoomLimit)?.mostHeight(anchor, screen) ?: size.height
  val height = minOf(size.height, mostHeight)
  val placed =
    position.calculatePosition(
      anchor,
      screen,
      LayoutDirection.Ltr,
      IntSize(size.width, height),
    )
  return Rectangle(
    area.x + (placed.x / scale).roundToInt(),
    area.y + (placed.y / scale).roundToInt(),
    ceil(size.width / scale).toInt(),
    ceil(height / scale).toInt(),
  )
}

/** The usable part of [window]'s screen (no menu bar, no Dock), in AWT points. */
internal fun usableScreen(window: Window): Rectangle {
  val configuration = window.graphicsConfiguration
  val screen = configuration.bounds
  val insets = Toolkit.getDefaultToolkit().getScreenInsets(configuration)
  return Rectangle(
    screen.x + insets.left,
    screen.y + insets.top,
    screen.width - insets.left - insets.right,
    screen.height - insets.top - insets.bottom,
  )
}

/** [usableScreen]'s size in px, the most a popup's content may take. */
private fun screenArea(window: Window): IntSize {
  val area = usableScreen(window)
  val scale = window.graphicsConfiguration.defaultTransform.scaleX
  return IntSize((area.width * scale).roundToInt(), (area.height * scale).roundToInt())
}

private fun isOwnedBy(window: Window, owner: Window): Boolean {
  var current: Window? = window
  while (current != null) {
    if (current === owner) return true
    current = current.owner
  }
  return false
}
