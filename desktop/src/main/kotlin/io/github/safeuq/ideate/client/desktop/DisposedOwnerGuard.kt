package io.github.safeuq.ideate.client.desktop

import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.window.DefaultWindowExceptionHandlerFactory
import androidx.compose.ui.window.WindowExceptionHandler
import androidx.compose.ui.window.WindowExceptionHandlerFactory
import java.awt.Window
import java.util.concurrent.atomic.AtomicInteger

/**
 * Row 153: Compose 1.12.2's `CanvasLayersComposeSceneImpl.doMeasureAndLayout` measures a list of
 * owners copied before the loop. When the main owner's measure re-runs a SubcomposeLayout (e.g.
 * ClientScreen's BoxWithConstraints on a resize) and that removes a `Popup`, the popup's owner is
 * disposed mid-loop, and the loop then fails on it with "RootNodeOwner is already disposed".
 * Compose's default handler showed an "Error" dialog for it and closed the window. Only this
 * exception is skipped and logged; the frame is dropped, and the next one measures without that
 * owner. Everything else goes to Compose's default handler.
 *
 * Fixed in Compose 1.13.0 (CMP-10884: the loop skips disposed owners). Remove with the bump to
 * 1.13.0.
 */
@OptIn(ExperimentalComposeUiApi::class)
object DisposedOwnerGuard : WindowExceptionHandlerFactory {
  private val skipped = AtomicInteger()

  override fun exceptionHandler(window: Window) =
    skipDisposedOwner(DefaultWindowExceptionHandlerFactory.exceptionHandler(window))

  fun skipDisposedOwner(fallback: WindowExceptionHandler) = WindowExceptionHandler { throwable ->
    if (isDisposedOwnerInMeasureLoop(throwable))
      System.err.println(
        "ROW153 skipped a frame: RootNodeOwner disposed in Compose's measure loop " +
          "(${skipped.incrementAndGet()} so far)",
      )
    else fallback.onException(throwable)
  }

  fun isDisposedOwnerInMeasureLoop(throwable: Throwable) =
    throwable is IllegalArgumentException &&
      throwable.message == "RootNodeOwner is already disposed" &&
      throwable.stackTrace.any {
        it.className == "androidx.compose.ui.scene.CanvasLayersComposeSceneImpl" &&
          it.methodName == "doMeasureAndLayout"
      }
}
