package io.github.safeuq.ideate.client.android

import android.app.Activity
import android.graphics.Rect
import android.view.WindowInsets
import io.github.safeuq.ideate.client.connect.AndroidWindow
import io.github.safeuq.ideate.client.connect.WindowBounds
import io.github.safeuq.ideate.client.connect.androidWindow

/**
 * This activity's window on Android's desktop; null when it is full screen or in a split screen.
 */
internal fun Activity.desktopWindow(): AndroidWindow? {
  val insets = window.decorView.rootWindowInsets ?: return null
  val display = windowManager.maximumWindowMetrics
  val bars = display.windowInsets.getInsetsIgnoringVisibility(WindowInsets.Type.systemBars())
  return androidWindow(
    isInMultiWindowMode,
    insets.getInsets(WindowInsets.Type.captionBar()).top,
    // The window's mode is only in the configuration's text, whose format Android doesn't promise.
    // When it isn't there the window counts as not free, and the caption bar decides.
    freeform = "mWindowingMode=freeform" in resources.configuration.toString(),
    windowManager.currentWindowMetrics.bounds.toWindowBounds(),
    display.bounds.toWindowBounds(),
    resources.configuration.densityDpi,
    bars.top,
    bars.bottom,
  )
}

private fun Rect.toWindowBounds() = WindowBounds(left, top, width(), height())

internal fun WindowBounds.toRect() = Rect(x, y, x + width, y + height)
