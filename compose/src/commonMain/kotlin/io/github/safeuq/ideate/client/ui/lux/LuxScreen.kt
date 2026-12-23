package io.github.safeuq.ideate.client.ui.lux

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.util.concurrent.CopyOnWriteArrayList
import kotlin.math.roundToInt

/**
 * The screen scale reported to the backend (2 on a Retina Mac, density × [luxFactor] on Android).
 * The backend then sends images at this scale and its transforms include it, as for JetBrains
 * Client, which reports its AWT screen's default transform. [LuxPainter] takes it back out.
 */
@Volatile var luxScreenScale: Float = 1f

private val DESKTOP_SCREEN = IntSize(1920, 1200)

/**
 * The screen size reported to the backend, in its pixels. IntelliJ fits every dialog to the screen
 * it shows on (`DialogWrapper.fitToScreen` → `ScreenUtil.fitToScreen`), so on a phone this keeps a
 * dialog such as "Trust and Open Project" no wider than the phone. The desktop keeps 1920 × 1200.
 * shortcut: a later rotation isn't re-sent, only a new scale; send it when a dialog needs it.
 */
@Volatile var luxScreenSize: IntSize = DESKTOP_SCREEN

/**
 * How many dp a backend pixel is: 1, or what Android's font size setting makes of 13 sp, so text in
 * backend panels is as large as Ideate's own (docs/deviations.md D38). Example: 0.9 on a phone set
 * to 90 %. The setting itself isn't used: from Android 14 on large text grows less than small text.
 */
@Volatile
var luxFactor: Float = 1f
  internal set

private val screenListeners = CopyOnWriteArrayList<() -> Unit>()

/** Calls [listener] on every later change of the screen; the result removes it. */
internal fun addLuxScreenListener(listener: () -> Unit): () -> Unit {
  screenListeners += listener
  return { screenListeners -= listener }
}

/**
 * Tells the backend's screen from the device's: [widthDp] × [heightDp] at [density]. Android calls
 * it before a session connects and again when an activity starts over, as after a new font size.
 */
fun setLuxScreen(density: Density, widthDp: Int, heightDp: Int) {
  val scale = luxDensity(density).density
  if (scale == luxScreenScale && luxScreenSize != DESKTOP_SCREEN) return
  luxFactor = scale / density.density
  luxScreenScale = scale
  luxScreenSize = IntSize((widthDp / luxFactor).roundToInt(), (heightDp / luxFactor).roundToInt())
  screenListeners.forEach { it() }
}

/**
 * [density] for what the backend paints: 1 dp is a backend pixel. Of a density made here it is the
 * same one again, so nested Lux content isn't scaled twice.
 */
internal fun luxDensity(density: Density): Density =
  Density(density.density * with(density) { 13.sp.toPx() / 13.dp.toPx() }, fontScale = 1f)

/** A place in the window in dp, as the backend is told it. */
internal fun IntRect.toBackendPixels(): IntRect =
  IntRect(
    (left / luxFactor).roundToInt(),
    (top / luxFactor).roundToInt(),
    (right / luxFactor).roundToInt(),
    (bottom / luxFactor).roundToInt(),
  )

/** [content] in backend pixels as dp: drawing, bounds and pointer positions change together. */
@Composable
internal fun LuxScale(content: @Composable () -> Unit) =
  CompositionLocalProvider(
    LocalDensity provides luxDensity(LocalDensity.current),
    content = content,
  )
