package io.github.safeuq.ideate.client.connect

import kotlin.math.min

/**
 * A window on Android's desktop, in pixels. [display] is its display's size and density, e.g.
 * `2560x1600@320`: a tablet and an external screen keep their places apart. [default] is where a
 * project without a place of its own opens on it.
 */
data class AndroidWindow(
  val bounds: WindowBounds,
  val display: String,
  val maximized: Boolean,
  val default: WindowBounds,
)

/**
 * The [AndroidWindow] of an app window at [bounds], or null when it isn't one: full screen, or half
 * of a split screen, which is in multi-window mode too but has no [captionBar] and isn't
 * [freeform]. A free window can be without a caption bar inset: Samsung's Android 14 draws the bar
 * outside the app. [display] has its origin at 0, 0; [barsTop] and [barsBottom] are the status bar
 * and the taskbar on it. Maximized is all of the display between them, e.g. (0, 48) to (2560, 1488)
 * of 2560 × 1600.
 */
fun androidWindow(
  multiWindow: Boolean,
  captionBar: Int,
  freeform: Boolean,
  bounds: WindowBounds,
  display: WindowBounds,
  density: Int,
  barsTop: Int,
  barsBottom: Int,
): AndroidWindow? {
  if (!multiWindow || (captionBar == 0 && !freeform)) return null
  // IdeProjectFrameAllocator.setDefaultSize: at most 1400 × 1000, in the middle.
  fun pixels(dp: Int) = dp * density / 160
  val free = display.height - barsTop - barsBottom
  val width = min(pixels(1400), display.width - pixels(20))
  val height = min(pixels(1000), free - pixels(40))
  return AndroidWindow(
    bounds,
    "${display.width}x${display.height}@$density",
    maximized = bounds.width >= display.width && bounds.height >= free,
    default =
      WindowBounds((display.width - width) / 2, barsTop + (free - height) / 2, width, height),
  )
}

/**
 * The editor window's place on Android's desktop, one per project and display. The app can only ask
 * for a place when it starts the window ([launchBounds]); the system takes the size and often puts
 * the window elsewhere. So the place it has once it has settled is not the user's: only a change
 * after that is saved.
 */
class AndroidWindowPlace(private val store: WindowBoundsStore, private val opened: OpenedAs) {
  private var known: AndroidWindow? = null

  /**
   * The window has stopped moving, or is going away; it shows the project [id] in the folder
   * [path]. A maximized window keeps the place it had before.
   */
  fun settled(window: AndroidWindow?, id: String?, path: String?) {
    if (window == null) return
    if (id != null) store.showed(opened.address, path, id)
    if (window.maximized) return
    val before = known
    if (before == null || before.display != window.display) {
      known = window
      return
    }
    if (id == null || window == before) return
    known = window
    store.saveProject(key(id, window), window.bounds)
  }

  companion object {
    /**
     * Where the project that [opened] showed last was left, on the display [from] is on. The
     * default for one without a place: Samsung would open it where the last project's window was.
     */
    fun launchBounds(
      store: WindowBoundsStore,
      opened: OpenedAs,
      from: AndroidWindow?,
    ): WindowBounds? {
      if (from == null) return null
      return store.expected(opened)?.let { store.project(key(it, from)) } ?: from.default
    }

    private fun key(id: String, window: AndroidWindow) = "$id@${window.display}"
  }
}
