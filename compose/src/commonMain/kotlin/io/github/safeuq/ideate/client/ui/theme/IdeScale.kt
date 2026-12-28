package io.github.safeuq.ideate.client.ui.theme

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density
import io.github.safeuq.ideate.client.connect.StoredText
import io.github.safeuq.ideate.client.ui.component.LocalDock
import io.github.safeuq.ideate.client.ui.keymap.KeyContext
import io.github.safeuq.ideate.client.ui.keymap.KeymapDispatcher
import io.github.safeuq.ideate.client.ui.lux.zoomLuxScreen
import kotlinx.coroutines.delay

/**
 * Zoom IDE: how large everything in Ideate's windows is, in percent. IntelliJ's
 * `UISettingsUtils.currentIdeScale` with the steps of `IdeScaleTransformer.Settings` and the
 * actions of `ZoomIdeAction.kt`. Kept for this device as text, e.g. `125`; the backend isn't told
 * (deviation D84, docs/deviations.md).
 */
object IdeScale {
  /** `IdeScaleTransformer.Settings.ideScaleOptions`. */
  val STEPS = listOf(70, 80, 90, 100, 110, 125, 150, 175, 200)
  const val DEFAULT = 100

  /** Where the zoom goes after each change. Set once at startup. */
  var storage: StoredText? = null

  var percent by mutableStateOf(DEFAULT)
    private set

  /** Counts the zooms that show the indicator (`IdeScaleIndicatorManager.indicateIfChanged`). */
  var indicated by mutableIntStateOf(0)
    private set

  /** 1.25 at 125 %. */
  val factor
    get() = percent / 100f

  fun zoomTo(step: Int) {
    require(step in STEPS) { "Not a zoom step: $step" }
    if (step == percent) return
    percent = step
    storage?.write(step.toString())
  }

  /** The zoom [actionId] changes to; null for another action, and where IntelliJ disables it. */
  private fun target(actionId: String): Int? =
    when (actionId) {
      "ZoomInIdeAction" -> STEPS.firstOrNull { it > percent }
      "ZoomOutIdeAction" -> STEPS.lastOrNull { it < percent }
      "ResetIdeScaleAction" -> DEFAULT.takeIf { it != percent }
      else -> null
    }

  private fun isZoom(actionId: String) =
    actionId in setOf("ZoomInIdeAction", "ZoomOutIdeAction", "ResetIdeScaleAction")

  /** Whether [actionId] can run now: false for Zoom In at 200 %; true for any other action. */
  fun isOn(actionId: String) = !isZoom(actionId) || target(actionId) != null

  /** Runs [actionId] if it is one of the three; at the last step its key does nothing. */
  fun perform(actionId: String): Boolean {
    target(actionId)?.let {
      zoomTo(it)
      indicated++
    }
    return isZoom(actionId)
  }

  // A text that isn't a step only costs the zoom.
  fun loadState(text: String?) {
    percent = text?.trim()?.toIntOrNull()?.takeIf { it in STEPS } ?: DEFAULT
    zoomLuxScreen(factor)
  }

  /** [event] in a window without a project's keys: true when it zoomed. */
  fun onKey(event: KeyEvent): Boolean = KeymapDispatcher.performOwn(event, Keys)

  private object Keys : KeyContext {
    override val editableText = false

    override fun perform(actionId: String) = IdeScale.perform(actionId)

    override fun runOnBackend(actionIds: List<String>, answered: (enabled: Boolean) -> Boolean) =
      Unit
  }
}

/** The zoomed density of the window this is in; null outside [ZoomedWindow]. */
private val LocalZoomedDensity = staticCompositionLocalOf<Density?> { null }

/** A window's whole [content] at the zoom: 1 dp and 1 sp grow, the window doesn't. */
@Composable
fun ZoomedWindow(content: @Composable () -> Unit) {
  val factor = IdeScale.factor
  // The backend's panels are painted anew once, after the last of several quick steps.
  LaunchedEffect(factor) {
    delay(PANELS_FOLLOW_MS)
    zoomLuxScreen(factor)
  }
  val density = LocalDensity.current
  val zoomed = Density(density.density * factor, density.fontScale)
  CompositionLocalProvider(
    LocalZoomedDensity provides zoomed,
    LocalDensity provides zoomed,
  ) {
    content()
    // Last: hot reload's wrapper takes the size of its first child (issue 832).
    KeepMeasureReads()
  }
}

/**
 * [content] of a `Popup` or `Dialog` at its window's zoom. Android starts these with the device's
 * density again; on the desktop they have the zoomed one already, and this changes nothing. A layer
 * a docked popup opens isn't docked itself ([LocalDock]).
 */
@Composable
fun ZoomedLayer(content: @Composable () -> Unit) =
  CompositionLocalProvider(
    LocalDensity provides (LocalZoomedDensity.current ?: LocalDensity.current),
    LocalDock provides null,
  ) {
    KeepMeasureReads()
    content()
  }

private const val PANELS_FOLLOW_MS = 300L
