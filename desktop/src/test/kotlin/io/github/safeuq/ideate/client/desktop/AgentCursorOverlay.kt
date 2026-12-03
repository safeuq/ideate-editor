package io.github.safeuq.ideate.client.desktop

import java.awt.BasicStroke
import java.awt.Color
import java.awt.Font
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
import java.awt.geom.RoundRectangle2D
import javax.swing.JComponent
import javax.swing.JWindow
import javax.swing.Timer

/**
 * The look and timing of the agent cursor, with no AWT state, so it can be tested: a rounded
 * pointer without a tail in the caller's colour (IntelliJ blue #3574F0 when none is given) with a
 * white rim, an optional name tag under it, and on a click the pointer shrinks and a ring leaves
 * it.
 */
object AgentCursorLook {
  const val GLIDE_MILLIS = 200L
  const val RIPPLE_MILLIS = 450L
  const val DOUBLE_CLICK_GAP_MILLIS = 120L
  const val DRAG_STEP_MILLIS = 15L
  /**
   * After this long with no action in a window, its overlay is hidden, as cmux removes its cursor.
   */
  const val IDLE_HIDE_MILLIS = 10_000
  val FILL = Color(53, 116, 240)
  val RIGHT_FILL = Color(255, 160, 0)
  val RIM: Color = Color.WHITE
  val SHADOW = Color(0, 0, 0, 60)
  const val RIM_WIDTH = 3.4f
  const val MAX_LABEL_LENGTH = 24

  /** Pointer outline in points, tip at (0, 0): about 11 × 15.5 pt, drawn with round joins. */
  val POINTER: List<Pair<Float, Float>> = listOf(0f to 0f, 0f to 15.5f, 4.4f to 11.4f, 11f to 11.4f)

  /** The tag's text for the caller's [name]: trimmed, at most 24 characters; null for no tag. */
  fun label(name: String?): String? = name?.trim()?.take(MAX_LABEL_LENGTH)?.ifEmpty { null }

  /** The caller's cursor colour, `#RRGGBB`; null when none was given. */
  fun color(hex: String?): Color? {
    if (hex == null) return null
    require(Regex("#[0-9a-fA-F]{6}").matches(hex)) { "color must be #RRGGBB, got: $hex" }
    return Color(hex.substring(1).toInt(16))
  }

  /** Dark text on a light tag and white text on a dark one. */
  fun labelText(tag: Color): Color =
    if (tag.red * 0.3 + tag.green * 0.59 + tag.blue * 0.11 > 150) Color(17, 17, 17) else Color.WHITE

  /** The cursor's point [elapsed] ms into a glide from [from] to [to], eased out. */
  fun glide(from: Point, to: Point, elapsed: Long): Point {
    val t = (elapsed.toDouble() / GLIDE_MILLIS).coerceIn(0.0, 1.0)
    val eased = 1 - (1 - t) * (1 - t) * (1 - t)
    return Point(
      (from.x + (to.x - from.x) * eased).toInt(),
      (from.y + (to.y - from.y) * eased).toInt(),
    )
  }

  /**
   * The ring's radius in points and alpha (0..1) [elapsed] ms after the press, eased out. The ring
   * leaves a quarter of the way in, while the pointer is at its smallest; null before and after.
   */
  fun ripple(elapsed: Long): Pair<Float, Float>? {
    val t = (elapsed.toFloat() / RIPPLE_MILLIS - 0.25f) / 0.75f
    if (t <= 0 || t >= 1) return null
    val eased = 1 - (1 - t) * (1 - t) * (1 - t)
    return (3f + 13f * eased) to (1f - t) // radius 3..16 pt
  }

  /** The pointer's size [elapsed] ms after the press: down to 82 % and back in the first half. */
  fun pressScale(elapsed: Long): Float {
    val half = RIPPLE_MILLIS / 2f
    if (elapsed < 0 || elapsed >= half) return 1f
    return 1f - 0.18f * Math.sin(Math.PI * elapsed / half).toFloat()
  }

  /** The pointer with its tip at ([x], [y]), [scale]d about the tip. */
  fun pointerPath(x: Float, y: Float, scale: Float = 1f): Path2D.Float =
    Path2D.Float().apply {
      POINTER.forEachIndexed { index, (dx, dy) ->
        if (index == 0) moveTo(x + dx * scale, y + dy * scale)
        else lineTo(x + dx * scale, y + dy * scale)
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
  private var label: String? = null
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

  /**
   * Puts the cursor at [to] (window coordinates), gliding there unless [glide] is false. [color] is
   * the caller's colour (the default blue when null; a right click is always orange) and [name] the
   * tag's text (no tag when null).
   */
  fun moveTo(
    to: Point,
    glide: Boolean,
    rightButton: Boolean = false,
    from: Point? = point,
    color: Color? = null,
    name: String? = null,
  ) {
    if (!isVisible) isVisible = true
    idleTimer.restart()
    fill = if (rightButton) AgentCursorLook.RIGHT_FILL else color ?: AgentCursorLook.FILL
    label = name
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
      val ring = Ellipse2D.Float(at.x - radius, at.y - radius, radius * 2, radius * 2)
      graphics.color = Color(tint.red, tint.green, tint.blue, (alpha * 0.15f * 255).toInt())
      graphics.fill(ring)
      graphics.color = Color(tint.red, tint.green, tint.blue, (alpha * 255).toInt())
      graphics.stroke = BasicStroke(2f)
      graphics.draw(ring)
    }
    val scale = ripples.minOfOrNull { AgentCursorLook.pressScale(time - it.first) } ?: 1f
    val shown = glide?.let { AgentCursorLook.glide(it.first, it.second, time - it.third) } ?: at
    val x = shown.x.toFloat()
    val y = shown.y.toFloat()
    val rim = BasicStroke(AgentCursorLook.RIM_WIDTH, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND)
    // Java2D has no blurred shadow: the rim's shape again, 1 pt lower and mostly transparent.
    graphics.color = AgentCursorLook.SHADOW
    graphics.stroke = rim
    graphics.draw(AgentCursorLook.pointerPath(x, y + 1, scale))
    val pointer = AgentCursorLook.pointerPath(x, y, scale)
    graphics.color = AgentCursorLook.RIM
    graphics.draw(pointer)
    graphics.color = fill
    graphics.stroke = BasicStroke(1.2f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND)
    graphics.fill(pointer)
    graphics.draw(pointer)
    label?.let { paintLabel(graphics, it, x + 9, y + 14) }
  }

  /** The name tag: a 14 pt high pill in the cursor's colour, its left top at ([x], [y]). */
  private fun paintLabel(graphics: Graphics2D, text: String, x: Float, y: Float) {
    graphics.setRenderingHint(
      RenderingHints.KEY_TEXT_ANTIALIASING,
      RenderingHints.VALUE_TEXT_ANTIALIAS_ON,
    )
    graphics.font = Font(Font.SANS_SERIF, Font.BOLD, 9)
    val metrics = graphics.fontMetrics
    val width = metrics.stringWidth(text) + 10f
    graphics.color = AgentCursorLook.SHADOW
    graphics.fill(RoundRectangle2D.Float(x, y + 1, width, 14f, 14f, 14f))
    graphics.color = fill
    graphics.fill(RoundRectangle2D.Float(x, y, width, 14f, 14f, 14f))
    graphics.color = AgentCursorLook.labelText(fill)
    graphics.drawString(text, x + 5, y + (14 - metrics.height) / 2f + metrics.ascent)
  }

  private fun now() = System.currentTimeMillis()
}
