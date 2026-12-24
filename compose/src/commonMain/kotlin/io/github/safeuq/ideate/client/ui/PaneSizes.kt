package io.github.safeuq.ideate.client.ui

import androidx.compose.runtime.MutableState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.unit.DpSize
import io.github.safeuq.ideate.client.ui.component.LEAST_PANE
import io.github.safeuq.ideate.client.ui.component.squeezed
import kotlin.math.floor

/** An area of tool windows with a size of its own; [COMPACT] is the one of a phone sideways. */
internal enum class Pane {
  LEFT,
  RIGHT,
  BOTTOM,
  COMPACT,
}

/**
 * The size in dp each area should have, as `ThreeComponentsSplitter.firstSize` and `lastSize`: a
 * resize of the window leaves it, and so does too little room, which only shows the area smaller.
 * Example: the left pane is 300 in a window of 1200; at 1600 it is still 300 and the editor has the
 * 400 more.
 *
 * A size comes from the saved share once (`ToolWindowPane.setWeight`: the window's size × weight,
 * whole dp), when an area opens or gets another [weights]. [saveShown] then keeps the shares equal
 * to the screen. Sizes are those of IntelliJ's components, half an island gap larger than the
 * painted island on both sides (see [io.github.safeuq.ideate.client.ui.component.ThreePanes]).
 */
internal class PaneSizes(private val saved: MutableState<PaneWeights>) {
  private var wanted by mutableStateOf<Map<Pane, Float>>(emptyMap())
  private val ofOtherProjects = mutableMapOf<String, Map<Pane, Float>>()

  /** The shares of the window, as saved. A share set here is a new size for its area. */
  var weights: PaneWeights
    get() = saved.value
    set(value) {
      wanted = wanted.filterKeys { value.of(it) == saved.value.of(it) }
      saved.value = value
    }

  private var density = 0f

  /**
   * At another [density] (Zoom IDE) every area takes its size from its share again, which the zoom
   * leaves alone: as many pixels as before, as in IntelliJ, and no share grows by rounding.
   * Example: 300 dp of 1200 are 240 dp of the 960 there are at 125 %.
   */
  fun follow(density: Float) {
    if (density == this.density) return
    this.density = density
    wanted = emptyMap()
    ofOtherProjects.clear()
  }

  /** The size [pane] should have in [window], header, bars and status bar included. */
  fun wanted(pane: Pane, window: DpSize): Float = wanted[pane] ?: fromShare(pane, window)

  private fun fromShare(pane: Pane, window: DpSize): Float =
    floor(window.along(pane).toDouble() * weights.of(pane)).toFloat().coerceAtLeast(LEAST_PANE)

  /** A drag, Stretch, or Maximize. */
  fun resize(pane: Pane, size: Float) {
    wanted = wanted + (pane to size.coerceAtLeast(LEAST_PANE))
  }

  /** The next size comes from the saved share again. */
  fun forget(pane: Pane) {
    wanted = wanted - pane
  }

  /** The sizes of [previous] are put away, and [project] gets the ones it had before, if any. */
  fun changeProject(previous: String?, project: String) {
    if (previous != null && previous != project) ofOtherProjects[previous] = wanted
    wanted = ofOtherProjects.remove(project).orEmpty()
  }

  /**
   * Saves the shares of the areas on screen, squeezed ones too
   * (`ToolWindowManagerDecorators.movedOrResized`). Example: 300 in 1200 is saved as 300.5 / 1200
   * (`ToolWindowManagerImpl.getAdjustedRatio`), so that rounding down gives 300 again.
   *
   * An area shown for the first time only takes its size, and a share that gives the size on screen
   * stays as it is, so the start writes nothing.
   *
   * Deviation D53 (docs/deviations.md): IntelliJ's share goes stale when only the other dimension
   * of the pane changes.
   */
  fun saveShown(shown: Map<Pane, Float>, window: DpSize) {
    val before = wanted
    wanted = shown.keys.associateWith { wanted(it, window) } + before
    var next = saved.value
    for ((pane, size) in shown) {
      if (pane !in before || size == fromShare(pane, window)) continue
      val total = window.along(pane)
      val share = size / total
      next = next.with(pane, share + ((size + 1) / total - share) / 2)
    }
    saved.value = next
  }

  /**
   * The sizes on screen of [open], in dp: [room] is the panes' and the editor's together (`null`
   * before it was measured, then nothing).
   */
  fun shown(open: Set<Pane>, window: DpSize, room: DpSize?): Map<Pane, Float> {
    if (room == null) return emptyMap()
    fun size(pane: Pane) = if (pane in open) wanted(pane, window) else 0f
    val (left, right) = squeezed(size(Pane.LEFT), size(Pane.RIGHT), room.width.value)
    val (_, bottom) = squeezed(0f, size(Pane.BOTTOM), room.height.value)
    val (compact, _) = squeezed(size(Pane.COMPACT), 0f, room.width.value)
    return mapOf(
        Pane.LEFT to left,
        Pane.RIGHT to right,
        Pane.BOTTOM to bottom,
        Pane.COMPACT to compact,
      )
      .filterKeys { it in open }
  }
}

private fun DpSize.along(pane: Pane) = if (pane == Pane.BOTTOM) height.value else width.value

private fun PaneWeights.of(pane: Pane) =
  when (pane) {
    Pane.LEFT -> left
    Pane.RIGHT -> right
    Pane.BOTTOM -> bottom
    Pane.COMPACT -> compact
  }

private fun PaneWeights.with(pane: Pane, weight: Float) =
  when (pane) {
    Pane.LEFT -> copy(left = weight)
    Pane.RIGHT -> copy(right = weight)
    Pane.BOTTOM -> copy(bottom = weight)
    Pane.COMPACT -> copy(compact = weight)
  }
