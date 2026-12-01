package io.github.safeuq.ideate.client.desktop

import java.awt.BasicStroke
import java.awt.Color
import java.awt.Graphics
import java.awt.Graphics2D
import java.awt.Point
import java.awt.RenderingHints
import java.awt.Window
import java.awt.event.ComponentAdapter
import java.awt.event.ComponentEvent
import java.awt.event.WindowAdapter
import java.awt.event.WindowEvent
import java.awt.geom.Ellipse2D
import java.awt.geom.Path2D
import javax.swing.JComponent
import javax.swing.JWindow
import javax.swing.Timer

/**
 * The look and timing of the agent cursor, with no AWT state, so it can be tested. Modelled on
 * cmux-cua's agent cursor: a cyan arrow (#00FFFF at 85 % opacity) with a dark outline.
 */
object AgentCursorLook {
  const val GLIDE_MILLIS = 200L
  const val RIPPLE_MILLIS = 350L
  const val DOUBLE_CLICK_GAP_MILLIS = 120L
  const val DRAG_STEP_MILLIS = 15L
  /**
   * After this long with no action in a window, its overlay is hidden, as cmux removes its cursor.
   */
  const val IDLE_HIDE_MILLIS = 10_000
  val FILL = Color(0, 255, 255, 217)
  val RIGHT_FILL = Color(255, 160, 0, 217)
  val OUTLINE = Color(20, 20, 20, 230)

  /** Arrow outline in points, tip at (0, 0): about 12 × 18 pt. */
  val ARROW: List<Pair<Float, Float>> =
    listOf(0f to 0f, 0f to 17f, 4.5f to 13f, 7.5f to 18f, 10f to 17f, 7f to 12f, 12f to 12f)

  /** The cursor's point [elapsed] ms into a glide from [from] to [to], eased out. */
  fun glide(from: Point, to: Point, elapsed: Long): Point {
    val t = (elapsed.toDouble() / GLIDE_MILLIS).coerceIn(0.0, 1.0)
    val eased = 1 - (1 - t) * (1 - t) * (1 - t)
    return Point(
      (from.x + (to.x - from.x) * eased).toInt(),
      (from.y + (to.y - from.y) * eased).toInt(),
    )
  }

  /** Ripple radius in points and alpha (0..1) [elapsed] ms after the press; null when over. */
  fun ripple(elapsed: Long): Pair<Float, Float>? {
    if (elapsed < 0 || elapsed >= RIPPLE_MILLIS) return null
    val t = elapsed.toFloat() / RIPPLE_MILLIS
    return (2f + 10f * t) to (1f - t) // radius 2..12 pt: a ring 4..24 pt across
  }

  fun arrowPath(x: Float, y: Float): Path2D.Float =
    Path2D.Float().apply {
      ARROW.forEachIndexed { index, (dx, dy) ->
        if (index == 0) moveTo(x + dx, y + dy) else lineTo(x + dx, y + dy)
      }
      closePath()
    }
}

/**
 * A transparent window over [target] that shows where the agent acts (docs/client.md, "agent cursor
 * and click ripple"). It never takes keyboard focus; the agent's own events go straight to
 * components, so it never gets in their way, and screenshots come from the Skia layer, so it never
 * shows in them. Call its methods on the event thread.
 */
class AgentCursorOverlay(val target: Window) : JWindow(target) {
  private var point: Point? = null
  private val ripples = mutableListOf<Pair<Long, Color>>() // start time, tint
  private var glide: Triple<Point, Point, Long>? = null
  val gliding: Boolean
    get() = glide != null

  private var fill = AgentCursorLook.FILL
  private val timer = Timer(15) { tick() }
  // Hidden, the window takes no real clicks at all.
  private val idleTimer =
    Timer(AgentCursorLook.IDLE_HIDE_MILLIS) { isVisible = false }.apply { isRepeats = false }

  init {
    type = Type.POPUP
    focusableWindowState = false
    // A popup shown later stacks above this window, so ComposeWindowInput draws a cursor that
    // falls inside a popup in that popup's overlay.
    background = Color(0, 0, 0, 0)
    rootPane.putClientProperty("apple.awt.windowShadow", false)
    contentPane =
      object : JComponent() {
        override fun paintComponent(graphics: Graphics) = paintCursor(graphics as Graphics2D)
      }
    bounds = target.bounds
    target.addComponentListener(
      object : ComponentAdapter() {
        override fun componentMoved(event: ComponentEvent) = follow()

        override fun componentResized(event: ComponentEvent) = follow()
      },
    )
    target.addWindowListener(
      object : WindowAdapter() {
        override fun windowClosed(event: WindowEvent) = close()
      },
    )
    isVisible = true
  }

  /** Puts the cursor at [to] (window coordinates), gliding there unless [glide] is false. */
  fun moveTo(to: Point, glide: Boolean, rightButton: Boolean = false, from: Point? = point) {
    if (!isVisible) isVisible = true
    idleTimer.restart()
    fill = if (rightButton) AgentCursorLook.RIGHT_FILL else AgentCursorLook.FILL
    this.glide = if (glide && from != null) Triple(from, to, now()) else null
    point = to
    start()
  }

  /** Hides the cursor while another overlay shows it. */
  fun hideCursor() {
    point = null
    glide = null
    ripples.clear()
    repaint()
  }

  fun ripple(delay: Long = 0) {
    ripples += (now() + delay) to fill
    start()
  }

  private fun follow() {
    if (target.isShowing) bounds = target.bounds
  }

  private fun close() {
    idleTimer.stop()
    timer.stop()
    dispose()
  }

  private fun start() {
    if (!timer.isRunning) timer.start()
    repaint()
  }

  private fun tick() {
    val time = now()
    glide?.let { if (time - it.third >= AgentCursorLook.GLIDE_MILLIS) glide = null }
    ripples.removeAll { time - it.first >= AgentCursorLook.RIPPLE_MILLIS }
    if (glide == null && ripples.isEmpty()) timer.stop()
    repaint()
  }

  private fun paintCursor(graphics: Graphics2D) {
    val at = point ?: return
    graphics.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON)
    val time = now()
    for ((started, tint) in ripples) {
      val (radius, alpha) = AgentCursorLook.ripple(time - started) ?: continue
      graphics.color = Color(tint.red, tint.green, tint.blue, (alpha * 255).toInt())
      graphics.stroke = BasicStroke(2f)
      graphics.draw(Ellipse2D.Float(at.x - radius, at.y - radius, radius * 2, radius * 2))
    }
    val shown = glide?.let { AgentCursorLook.glide(it.first, it.second, time - it.third) } ?: at
    val arrow = AgentCursorLook.arrowPath(shown.x.toFloat(), shown.y.toFloat())
    graphics.color = fill
    graphics.fill(arrow)
    graphics.color = AgentCursorLook.OUTLINE
    graphics.stroke = BasicStroke(1.2f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND)
    graphics.draw(arrow)
  }

  private fun now() = System.currentTimeMillis()
}
