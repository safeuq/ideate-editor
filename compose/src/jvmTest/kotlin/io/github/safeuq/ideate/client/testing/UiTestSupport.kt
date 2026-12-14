package io.github.safeuq.ideate.client.testing

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.painter.ColorPainter
import androidx.compose.ui.graphics.toAwtImage
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.runDesktopComposeUiTest
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.DpRect
import io.github.safeuq.ideate.client.ui.IconProvider
import io.github.safeuq.ideate.client.ui.LocalIcons
import io.github.safeuq.ideate.client.ui.theme.ClientFonts
import java.awt.image.BufferedImage
import java.io.File
import javax.imageio.ImageIO
import kotlin.math.abs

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

/**
 * Compares [node]'s pixels with the stored `screenshots/<name>.png` in compose's jvmTest resources.
 * A pixel differs when a channel is more than [tolerance] (0..255) apart; at most [maxDifferent] of
 * the pixels may differ (font smoothing changes a few edge pixels between runs). On a mismatch the
 * actual image goes to `build/screenshots/<name>.png`. `-PrecordScreenshots=true` writes the stored
 * image instead of comparing; check the written PNG by eye before committing it.
 */
@OptIn(ExperimentalTestApi::class)
fun ComposeUiTest.assertScreenshot(
  name: String,
  node: SemanticsNodeInteraction = onRoot(),
  tolerance: Int = 8,
  maxDifferent: Double = 0.001,
) {
  val actual = node.captureToImage().toAwtImage()
  val stored =
    File(
      requireNotNull(System.getProperty("screenshotDir")) { "screenshotDir is not set" },
      "$name.png",
    )
  if (System.getProperty("recordScreenshots") == "true") {
    stored.parentFile.mkdirs()
    ImageIO.write(actual, "png", stored)
    return
  }
  val expected =
    if (stored.exists()) ImageIO.read(stored)
    else error("No stored screenshot $stored: run with -PrecordScreenshots=true and check it")
  val different = differentPixels(expected, actual, tolerance)
  val allowed = (actual.width * actual.height * maxDifferent).toInt()
  if (different > allowed) {
    val out = File("build/screenshots/$name.png").apply { parentFile.mkdirs() }
    ImageIO.write(actual, "png", out)
    throw AssertionError(
      "Screenshot $name: $different pixels differ (allowed $allowed); actual image in ${out.absolutePath}",
    )
  }
}

/** Pixels whose channels are more than [tolerance] apart; a size change counts every pixel. */
internal fun differentPixels(expected: BufferedImage, actual: BufferedImage, tolerance: Int): Int {
  if (expected.width != actual.width || expected.height != actual.height)
    return actual.width * actual.height
  var count = 0
  for (y in 0 until actual.height) for (x in 0 until actual.width) {
    val a = expected.getRGB(x, y)
    val b = actual.getRGB(x, y)
    if (
      (0..24 step 8).any { shift ->
        abs((a shr shift and 0xFF) - (b shr shift and 0xFF)) > tolerance
      }
    )
      count++
  }
  return count
}
