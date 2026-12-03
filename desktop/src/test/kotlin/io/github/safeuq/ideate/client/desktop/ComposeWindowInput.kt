package io.github.safeuq.ideate.client.desktop

import java.awt.Component
import java.awt.Container
import java.awt.Point
import java.awt.Rectangle
import java.awt.Window
import java.awt.event.InputEvent
import java.awt.event.KeyEvent
import java.awt.event.MouseEvent
import java.awt.event.MouseWheelEvent
import javax.swing.SwingUtilities
import kotlin.time.Duration.Companion.seconds
import org.jetbrains.skia.Canvas
import org.jetbrains.skia.EncodedImageFormat
import org.jetbrains.skia.Image
import org.jetbrains.skia.Paint
import org.jetbrains.skia.PaintMode
import org.jetbrains.skia.PaintStrokeJoin
import org.jetbrains.skia.PathBuilder
import org.jetbrains.skiko.SkiaLayer

/** A showing popup window (menu, tooltip, dialog) owned by the main window. */
data class PopupWindow(val window: Window, val bounds: Rectangle)

/**
 * Synthetic input and screenshots for any Compose Desktop [window], with nothing app specific. It
 * never moves the user's cursor (no `java.awt.Robot`: events go straight to the window's Skia
 * components), never takes keyboard focus and needs no macOS permission.
 *
 * Coordinates are in the target window's content, in dp (the main [window] by default; pass a
 * [PopupWindow.window] from [popupWindows] to aim at a popup). It sends `MOUSE_EXITED` and
 * `MOUSE_ENTERED` itself when the pointer changes component, as AWT would. Compose keeps keys only
 * for what has Compose focus: click it first.
 */
class ComposeWindowInput(val window: Window, private val showCursor: Boolean = false) {
  private var hovered: Component? = null
  /** The last point acted on in each window, in content dp, for `screenshots(cursor = true)`. */
  private val lastPoints = mutableMapOf<Window, Point>()
  private val overlays = mutableMapOf<Window, AgentCursorOverlay>()
  private var activeOverlay: AgentCursorOverlay? = null
  private var cursorScreen: Point? = null
  private var pressedButton = MouseEvent.NOBUTTON

  /** The agent cursor's name tag from here on; null for no tag (the caller's `name`). */
  var cursorName: String? = null

  /** The agent cursor's colour from here on; null for the default blue (the caller's `color`). */
  var cursorColor: java.awt.Color? = null

  fun popupWindows(): List<PopupWindow> = onEventThread {
    // Submenus are owned by their parent menu's window, so walk down every level.
    generateSequence(window.ownedWindows.toList()) { level ->
        level.flatMap { it.ownedWindows.toList() }.ifEmpty { null }
      }
      .flatten()
      .filter { it.isShowing && it !is AgentCursorOverlay }
      .map { PopupWindow(it, it.bounds) }
      .toList()
  }

  fun move(x: Int, y: Int, inside: Window = window) {
    sendMouse(inside, MouseEvent.MOUSE_MOVED, x, y)
    showPointer(inside, x, y)
  }

  fun click(
    x: Int,
    y: Int,
    inside: Window = window,
    button: Int = MouseEvent.BUTTON1,
    clicks: Int = 1,
  ) {
    // The events go first and the cursor is only a picture of them played afterwards: a glide
    // wait, or an overlay window shown over an open menu, once let the OS move a menu's hover
    // before the press, closing its submenu (row 108).
    sendMouse(inside, MouseEvent.MOUSE_MOVED, x, y)
    for (count in 1..clicks) {
      // Compose ignores a second press within 40 ms (doubleTapMinTimeMillis) of the first
      // release, so back-to-back pairs were two single taps (row 117). The events carry
      // System.currentTimeMillis(), so the gap shows in their timestamps too.
      if (count > 1) Thread.sleep(AgentCursorLook.DOUBLE_CLICK_GAP_MILLIS)
      sendMouse(inside, MouseEvent.MOUSE_PRESSED, x, y, button, count)
      sendMouse(inside, MouseEvent.MOUSE_RELEASED, x, y, button, count)
      sendMouse(inside, MouseEvent.MOUSE_CLICKED, x, y, button, count)
    }
    val overlay =
      showPointer(inside, x, y, glide = true, rightButton = button == MouseEvent.BUTTON3)
    overlay?.let {
      onEventThread {
        // Ripples start where the glide ends, so the picture still reads glide, then press.
        val start = if (it.gliding) AgentCursorLook.GLIDE_MILLIS else 0
        for (index in 0 until clicks) it.ripple(
          start + index * AgentCursorLook.DOUBLE_CLICK_GAP_MILLIS,
        )
      }
    }
    // A menu the click opens (after a backend round trip) lands under the cursor: for up to 1.5 s,
    // unless the cursor has moved on, move the cursor and a fresh ripple onto it. Does not block.
    if (overlay != null) {
      val rightButton = button == MouseEvent.BUTTON3
      onEventThread {
        var ticks = 0
        javax.swing
          .Timer(50, null)
          .apply {
            addActionListener {
              val owner = overlayTarget(inside, x, y).first
              when {
                activeOverlay !== overlay || ++ticks > 30 -> stop()
                owner !== overlay.target -> {
                  stop()
                  showPointer(inside, x, y, rightButton = rightButton)?.ripple()
                }
              }
            }
          }
          .start()
      }
    }
  }

  fun doubleClick(x: Int, y: Int, inside: Window = window) = click(x, y, inside, clicks = 2)

  fun rightClick(x: Int, y: Int, inside: Window = window) =
    click(x, y, inside, button = MouseEvent.BUTTON3)

  fun drag(fromX: Int, fromY: Int, toX: Int, toY: Int, inside: Window = window) {
    move(fromX, fromY, inside)
    sendMouse(inside, MouseEvent.MOUSE_PRESSED, fromX, fromY, MouseEvent.BUTTON1, 1)
    // ponytail: ten even steps; a real drag's speed is not reproduced.
    for (step in 1..10) {
      val x = fromX + (toX - fromX) * step / 10
      val y = fromY + (toY - fromY) * step / 10
      if (showPointer(inside, x, y) != null) Thread.sleep(AgentCursorLook.DRAG_STEP_MILLIS)
      sendMouse(inside, MouseEvent.MOUSE_DRAGGED, x, y, MouseEvent.BUTTON1)
    }
    sendMouse(inside, MouseEvent.MOUSE_RELEASED, toX, toY, MouseEvent.BUTTON1, 1)
  }

  /** Positive [notches] scroll down, negative up (AWT's `wheelRotation`). */
  fun scroll(x: Int, y: Int, notches: Int, inside: Window = window) {
    move(x, y, inside)
    onEventThread {
      val target = componentAt(inside, x, y)
      val point = SwingUtilities.convertPoint(inside.contentPane(), x, y, target)
      target.dispatchEvent(
        MouseWheelEvent(
          target,
          MouseEvent.MOUSE_WHEEL,
          System.currentTimeMillis(),
          0,
          point.x,
          point.y,
          0,
          false,
          MouseWheelEvent.WHEEL_UNIT_SCROLL,
          3,
          notches,
        ),
      )
    }
  }

  /** Each character as press, typed, release on the window's Skia layer. */
  fun type(text: String, inside: Window = window) {
    lastPoints[inside]?.let { showPointer(inside, it.x, it.y) }
    for (character in text) {
      val keyCode = KeyEvent.getExtendedKeyCodeForChar(character.code)
      sendKey(inside, KeyEvent.KEY_PRESSED, keyCode, character, 0)
      sendKey(inside, KeyEvent.KEY_TYPED, KeyEvent.VK_UNDEFINED, character, 0)
      sendKey(inside, KeyEvent.KEY_RELEASED, keyCode, character, 0)
    }
  }

  /** [modifiers] are `InputEvent.*_DOWN_MASK` values, e.g. `InputEvent.META_DOWN_MASK`. */
  fun press(keyCode: Int, modifiers: Int = 0, inside: Window = window) {
    sendKey(inside, KeyEvent.KEY_PRESSED, keyCode, KeyEvent.CHAR_UNDEFINED, modifiers)
    sendKey(inside, KeyEvent.KEY_RELEASED, keyCode, KeyEvent.CHAR_UNDEFINED, modifiers)
  }

  /**
   * PNG bytes of the main window, then of each showing popup window. A new window has no picture
   * until its first frame, so this waits up to 3 s for every window's.
   */
  fun screenshots(cursor: Boolean = false): List<ByteArray> {
    val deadline = System.nanoTime() + 3.seconds.inWholeNanoseconds
    while (true) {
      onEventThread { pictures(cursor) }
        ?.let {
          return it
        }
      check(System.nanoTime() < deadline) {
        "Timed out after 3s waiting for every window's first frame"
      }
      Thread.sleep(20)
    }
  }

  private fun pictures(cursor: Boolean): List<ByteArray>? =
    (listOf(window) + popupWindows().map { it.window }).map { each ->
      val layer = checkNotNull(skiaLayer(each)) { "No Skia layer in ${each.javaClass.simpleName}" }
      val bitmap = layer.screenshot() ?: return null
      val last = lastPoints[each]
      if (cursor && last != null && layer.width > 0) {
        val at = SwingUtilities.convertPoint(each.contentPane(), last, layer)
        val scale = bitmap.width.toFloat() / layer.width
        drawArrow(Canvas(bitmap), at.x * scale, at.y * scale, scale)
      }
      checkNotNull(Image.makeFromBitmap(bitmap).encodeToData(EncodedImageFormat.PNG)).bytes
    }

  /**
   * Remembers ([x], [y]) as the last point in [inside] and, with [showCursor], moves the agent
   * cursor there: gliding when asked (drawn only, never waited for), except on the first action in
   * a window. Returns the overlay, or null without [showCursor].
   */
  private fun showPointer(
    inside: Window,
    x: Int,
    y: Int,
    glide: Boolean = false,
    rightButton: Boolean = false,
  ): AgentCursorOverlay? {
    lastPoints[inside] = Point(x, y)
    if (!showCursor) return null
    return onEventThread {
      // The click may already have closed the window it went to.
      if (!inside.isShowing) return@onEventThread null
      val (owner, local) = overlayTarget(inside, x, y)
      val overlay =
        overlays[owner]?.takeIf { it.isDisplayable }
          ?: AgentCursorOverlay(owner).also { overlays[owner] = it }
      val origin = owner.locationOnScreen
      // Glide from the last screen point, whichever overlay showed it.
      val from = cursorScreen?.let { Point(it.x - origin.x, it.y - origin.y) }
      activeOverlay?.takeIf { it !== overlay }?.hideCursor()
      // No glide back onto the same point: a double click from two calls shows no motion.
      overlay.moveTo(
        local,
        glide && from != null && from != local,
        rightButton,
        from,
        cursorColor,
        cursorName,
      )
      activeOverlay = overlay
      cursorScreen = Point(origin.x + local.x, origin.y + local.y)
      overlay
    }
  }

  /**
   * The window whose overlay shows the cursor for ([x], [y]) in [inside]'s content, and the point
   * in that window: the topmost other showing popup that holds the point, else [inside] itself.
   */
  private fun overlayTarget(inside: Window, x: Int, y: Int): Pair<Window, Point> {
    val local = SwingUtilities.convertPoint(inside.contentPane(), x, y, inside)
    val origin = inside.locationOnScreen
    val screen = Point(origin.x + local.x, origin.y + local.y)
    val popup =
      popupWindows().lastOrNull { it.window !== inside && it.bounds.contains(screen) }?.window
        ?: return inside to local
    val popupOrigin = popup.locationOnScreen
    return popup to Point(screen.x - popupOrigin.x, screen.y - popupOrigin.y)
  }

  private fun drawArrow(canvas: Canvas, x: Float, y: Float, scale: Float) {
    val builder = PathBuilder()
    AgentCursorLook.POINTER.forEachIndexed { index, (dx, dy) ->
      if (index == 0) builder.moveTo(x + dx * scale, y + dy * scale)
      else builder.lineTo(x + dx * scale, y + dy * scale)
    }
    val path = builder.closePath().detach()
    canvas.drawPath(
      path,
      Paint().apply {
        color = AgentCursorLook.RIM.rgb
        mode = PaintMode.STROKE
        strokeWidth = AgentCursorLook.RIM_WIDTH * scale
        strokeJoin = PaintStrokeJoin.ROUND
        isAntiAlias = true
      },
    )
    canvas.drawPath(
      path,
      Paint().apply {
        color = (cursorColor ?: AgentCursorLook.FILL).rgb
        isAntiAlias = true
      },
    )
  }

  private fun sendMouse(
    inside: Window,
    id: Int,
    x: Int,
    y: Int,
    button: Int = MouseEvent.NOBUTTON,
    clicks: Int = 0,
  ) = onEventThread {
    val target = componentAt(inside, x, y)
    val previous = hovered
    if (previous !== target) {
      if (previous != null) dispatch(previous, MouseEvent.MOUSE_EXITED, inside, x, y, 0, 0)
      dispatch(target, MouseEvent.MOUSE_ENTERED, inside, x, y, 0, 0)
      hovered = target
    }
    if (id == MouseEvent.MOUSE_PRESSED) pressedButton = button
    dispatch(target, id, inside, x, y, button, clicks)
    if (id == MouseEvent.MOUSE_RELEASED) pressedButton = MouseEvent.NOBUTTON
  }

  private fun dispatch(
    target: Component,
    id: Int,
    inside: Window,
    x: Int,
    y: Int,
    button: Int,
    clicks: Int,
  ) {
    val point = SwingUtilities.convertPoint(inside.contentPane(), x, y, target)
    val held = if (pressedButton == MouseEvent.NOBUTTON) 0 else buttonMask(pressedButton)
    val modifiers =
      when (id) {
        MouseEvent.MOUSE_PRESSED -> buttonMask(button)
        MouseEvent.MOUSE_DRAGGED -> held
        else -> 0
      }
    val popupTrigger = button == MouseEvent.BUTTON3 && id == MouseEvent.MOUSE_PRESSED
    target.dispatchEvent(
      MouseEvent(
        target,
        id,
        System.currentTimeMillis(),
        modifiers,
        point.x,
        point.y,
        clicks,
        popupTrigger,
        button,
      ),
    )
  }

  private fun buttonMask(button: Int) =
    when (button) {
      MouseEvent.BUTTON1 -> InputEvent.BUTTON1_DOWN_MASK
      MouseEvent.BUTTON2 -> InputEvent.BUTTON2_DOWN_MASK
      MouseEvent.BUTTON3 -> InputEvent.BUTTON3_DOWN_MASK
      else -> 0
    }

  private fun sendKey(inside: Window, id: Int, keyCode: Int, character: Char, modifiers: Int) =
    onEventThread {
      val found = keyTarget(inside.contentPane())
      // A press that closes its window (Escape, Left in a submenu) takes the key listener with it,
      // so the release has nowhere to go; a real keyboard drops it too (row 163).
      if (found == null && id == KeyEvent.KEY_RELEASED) return@onEventThread
      val target =
        checkNotNull(found) { "No component with a key listener in ${inside.javaClass.simpleName}" }
      target.dispatchEvent(
        KeyEvent(target, id, System.currentTimeMillis(), modifiers, keyCode, character),
      )
    }

  private fun Window.contentPane() = (this as javax.swing.RootPaneContainer).contentPane

  private fun componentAt(inside: Window, x: Int, y: Int): Component {
    val pane = inside.contentPane()
    return SwingUtilities.getDeepestComponentAt(pane, x, y) ?: pane
  }

  /**
   * The component Compose listens for keys on (skiko's `SkiaLayer$1`, the same as for the mouse).
   */
  private fun keyTarget(component: Component): Component? {
    if (component.keyListeners.isNotEmpty()) return component
    if (component !is Container) return null
    for (child in component.components) keyTarget(child)?.let {
      return it
    }
    return null
  }

  private fun skiaLayer(component: Component): SkiaLayer? {
    if (component is SkiaLayer) return component
    if (component !is Container) return null
    for (child in component.components) skiaLayer(child)?.let {
      return it
    }
    return null
  }

  fun <T> onEventThread(action: () -> T): T {
    if (SwingUtilities.isEventDispatchThread()) return action()
    var result: Result<T>? = null
    SwingUtilities.invokeAndWait { result = runCatching(action) }
    return checkNotNull(result).getOrThrow()
  }
}
