package io.github.safeuq.ideate.client.testing

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.painter.ColorPainter
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.runDesktopComposeUiTest
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.DpRect
import io.github.safeuq.ideate.client.ui.IconProvider
import io.github.safeuq.ideate.client.ui.LocalIcons
import io.github.safeuq.ideate.client.ui.theme.ClientFonts

/**
 * Shared setup for Compose UI tests of the client's composables (issue 365). Reuse these rather
 * than writing another `runDesktopComposeUiTest` wrapper.
 */

/** Fonts for tests: the platform's monospace and sans serif, no bundled font files. */
val testFonts = ClientFonts(FontFamily.Monospace, FontFamily.SansSerif)

/**
 * Shows [content] in a [width] × [height] dp window, with every icon a red square (no icon files in
 * tests), waits until it is idle, then runs [check].
 */
@OptIn(ExperimentalTestApi::class)
fun showUi(
  width: Int,
  height: Int,
  content: @Composable () -> Unit,
  check: ComposeUiTest.() -> Unit,
) {
  // The UI test runs inside runTest, which by default fails on any uncaught exception in the JVM,
  // also one a kernel test's background coroutine left later (fleet's RpcClient and Transactor
  // throw NoSuchMethodError against coroutines 1.9.0). kotlinx-coroutines-test's own switch for
  // that, catchNonTestRelatedExceptions, is internal in 1.9.0, so it is set through its setter.
  Class.forName("kotlinx.coroutines.test.TestScopeKt")
    .getMethod("setCatchNonTestRelatedExceptions", Boolean::class.javaPrimitiveType)
    .invoke(null, false)
  runDesktopComposeUiTest(width, height) {
    setContent {
      CompositionLocalProvider(LocalIcons provides IconProvider { ColorPainter(Color.Red) }) {
        content()
      }
    }
    waitForIdle()
    check()
  }
}

/** The bounds, in dp of the window, of the node showing [text]. */
@OptIn(ExperimentalTestApi::class)
fun ComposeUiTest.boundsOfText(text: String): DpRect = onNodeWithText(text).getBoundsInRoot()

/** The bounds, in dp of the window, of the node tagged [tag]. */
@OptIn(ExperimentalTestApi::class)
fun ComposeUiTest.boundsOfTag(tag: String): DpRect = onNodeWithTag(tag).getBoundsInRoot()
