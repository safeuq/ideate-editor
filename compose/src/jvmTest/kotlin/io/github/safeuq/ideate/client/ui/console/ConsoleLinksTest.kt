package io.github.safeuq.ideate.client.ui.console

import androidx.compose.foundation.layout.size
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.MouseButton
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.click
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performMouseInput
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.rightClick
import androidx.compose.ui.unit.dp
import io.github.safeuq.ideate.client.session.ConsoleText
import io.github.safeuq.ideate.client.session.EditorScheme
import io.github.safeuq.ideate.client.session.Highlight
import io.github.safeuq.ideate.client.session.TextStyle
import io.github.safeuq.ideate.client.testing.showUi
import io.github.safeuq.ideate.client.testing.testFonts
import io.github.safeuq.ideate.client.ui.theme.LocalClientFonts
import kotlin.test.Test
import kotlin.test.assertEquals

/** Links in a console's text, as IntelliJ's `EditorHyperlinkSupport`. */
@OptIn(ExperimentalTestApi::class)
class ConsoleLinksTest {
  private val link = 0xFF0000FF
  private val followed = 0xFFFF0000
  private val scheme =
    EditorScheme(
      "Test",
      listOf(
        mapOf(
          "TEXT" to TextStyle(foreground = 0xFFFFFFFF, background = 0xFF000000),
          "FOLLOWED_HYPERLINK_ATTRIBUTES" to TextStyle(background = followed),
        ),
      ),
      emptyList(),
      emptyMap(),
    )

  /** Two lines of 20 characters, each a link but for its last 10; the plain text has a colour. */
  private val console =
    ConsoleText(
      "Main.java:Main.java:\nMain.java:Main.java:\n",
      listOf(
        Highlight(1, 0, 10, 1, TextStyle(background = link), link = true),
        Highlight(2, 21, 31, 1, TextStyle(background = link), link = true),
        Highlight(3, 31, 41, 1, TextStyle(background = 0xFF00FF00)),
      ),
    )

  private fun withConsole(
    console: ConsoleText = this.console,
    check: ComposeUiTest.(clicked: List<Long>) -> Unit,
  ) {
    val clicked = mutableListOf<Long>()
    showUi(
      400,
      100,
      {
        CompositionLocalProvider(LocalClientFonts provides testFonts) {
          ConsoleEditor(
            "g1",
            console,
            scheme,
            Modifier.size(400.dp, 100.dp).testTag("console"),
            followLink = { clicked += it },
          )
        }
      },
    ) {
      check(clicked)
    }
  }

  /** A point in the first (or with [last] the last) line of the area drawn in [color]. */
  private fun ComposeUiTest.spotOf(color: Long, last: Boolean = false): Offset {
    val pixels = onNodeWithTag("console").captureToImage().toPixelMap()
    fun columns(y: Int) =
      (0 until pixels.width).filter { x -> pixels[x, y].value shr 32 == color.toULong() }
    val rows = (0 until pixels.height).filter { y -> columns(y).size > 20 }
    val row = if (last) rows.last() - 5 else rows.first() + 5
    return columns(row).let { Offset((it.first() + it.last()) / 2f, row.toFloat()) }
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/494
   *
   * A left click or a tap on a link follows it; a middle or right click, or a click on other text,
   * doesn't.
   */
  @Test
  fun aClickFollowsTheLink() = withConsole { clicked ->
    val first = spotOf(link)
    val plain = spotOf(0xFF00FF00)
    val node = onNodeWithTag("console")
    node.performMouseInput { click(plain) }
    waitForIdle()
    assertEquals(emptyList(), clicked)
    node.performMouseInput { click(first) }
    waitForIdle()
    assertEquals(listOf(1L), clicked)
    node.performTouchInput { click(first) }
    waitForIdle()
    assertEquals(listOf(1L, 1L), clicked)
    node.performMouseInput { click(first, MouseButton.Tertiary) }
    node.performMouseInput { rightClick(first) }
    waitForIdle()
    assertEquals(listOf(1L, 1L), clicked)
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/494
   *
   * A drag that starts on a link selects text and follows nothing.
   */
  @Test
  fun aDragFollowsNothing() = withConsole { clicked ->
    val first = spotOf(link)
    onNodeWithTag("console").performMouseInput {
      moveTo(first)
      press()
      moveBy(Offset(25f, 0f))
      release()
    }
    waitForIdle()
    assertEquals(emptyList(), clicked)
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/494
   *
   * The link followed last looks followed; the one before gets its own look back.
   */
  @Test
  fun onlyTheLastLinkLooksFollowed() = withConsole {
    val first = spotOf(link)
    val second = spotOf(link, last = true)
    val node = onNodeWithTag("console")
    node.performMouseInput { click(first) }
    waitForIdle()
    assertEquals(first.y, spotOf(followed).y)
    node.performMouseInput { click(second) }
    waitForIdle()
    assertEquals(second.y, spotOf(followed, last = true).y)
    assertEquals(first.y, spotOf(link).y)
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/506
   *
   * Two links on the same text, as a stack trace's `Main.java:9` has: the first is followed and is
   * the one that shows, so the text looks followed. A longer link behind them stays behind.
   */
  @Test
  fun theFirstOfTwoEqualLinksIsFollowedAndShows() {
    val equalLinks =
      listOf(
        Highlight(1, 0, 10, 1, TextStyle(background = link), link = true),
        Highlight(2, 0, 10, 1, TextStyle(background = link), link = true),
        Highlight(3, 0, 20, 1, TextStyle(background = 0xFF00FF00), link = true),
      )
    withConsole(ConsoleText("Main.java:Main.java:\n", equalLinks)) { clicked ->
      val first = spotOf(link)
      onNodeWithTag("console").performMouseInput { click(first) }
      waitForIdle()
      assertEquals(listOf(1L), clicked)
      assertEquals(first, spotOf(followed))
    }
  }
}
