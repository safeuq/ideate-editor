package io.github.safeuq.ideate.client.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.click
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performMouseInput
import androidx.compose.ui.test.requestFocus
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.unit.dp
import io.github.safeuq.ideate.client.session.ClientSession
import io.github.safeuq.ideate.client.session.DoNotAskNotifications
import io.github.safeuq.ideate.client.session.NotificationBalloon
import io.github.safeuq.ideate.client.session.RefusedPort
import io.github.safeuq.ideate.client.testing.FakeBackend
import io.github.safeuq.ideate.client.testing.showUi
import io.github.safeuq.ideate.client.testing.testFonts
import io.github.safeuq.ideate.client.ui.theme.LocalClientFonts
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** The balloons on screen, their place and their time. */
@OptIn(ExperimentalTestApi::class)
class NotificationBalloonsUiTest {
  private fun balloon(
    group: String,
    content: String = "",
    actions: List<NotificationBalloon.Action> = emptyList(),
    onLink: (String) -> Unit = {},
  ) =
    NotificationBalloon(
      group,
      NotificationBalloon.Type.WARNING,
      "$group title",
      content,
      actions = actions,
      onLink = onLink,
    )

  private fun show(
    width: Int = 1000,
    isNarrow: Boolean = false,
    check: ComposeUiTest.(ClientSession) -> Unit,
  ) =
    FakeBackend().use { fakeBackend ->
      val session = fakeBackend.session("/work/alpha")
      showUi(
        width,
        700,
        {
          CompositionLocalProvider(LocalClientFonts provides testFonts) {
            // The system's status bar, as on a phone.
            Box(Modifier.size(width.dp, 700.dp).padding(top = 24.dp)) {
              BasicTextField("", {}, Modifier.testTag("editor").size(100.dp))
              NotificationBalloons(
                session,
                Rect(40f, 40f, width.toFloat(), 670f),
                isNarrow,
                caretRow = { null },
              )
            }
          }
        },
      ) {
        check(session)
      }
    }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/664
   *
   * 370 wide with the shadow, in the corner above the status bar, the newer one on top; ten seconds
   * long, but not while the mouse is over it. The keys stay where they were. The layer starts below
   * the system's status bar, which once put the balloons over the tool window bar.
   */
  @Test
  fun balloonsStackInTheCornerAndFade() = show { session ->
    onNodeWithTag("editor").requestFocus()
    session.balloons.add(balloon("First"))
    session.balloons.add(balloon("Second"))
    waitForIdle()
    val balloons = onAllNodesWithTag("notification-balloon")
    balloons.assertCountEquals(2)
    val first = balloons[0].getBoundsInRoot()
    val second = balloons[1].getBoundsInRoot()
    assertEquals(630.dp to 1000.dp, first.left to first.right)
    assertEquals(670.dp, first.bottom)
    assertEquals(first.top, second.bottom)
    onNodeWithTag("editor").assertIsFocused()
    balloons[0].performMouseInput { moveTo(center) }
    mainClock.advanceTimeBy(11_000)
    waitForIdle()
    assertEquals(listOf("First title"), session.balloons.balloons.value.map { it.balloon.title })
    onNodeWithContentDescription("Close.", substring = true).performClick()
    waitForIdle()
    balloons.assertCountEquals(0)
    onNodeWithTag("editor").assertIsFocused()
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/664
   *
   * On a phone only the newest shows, with a margin. A long text is cut until the arrow is clicked,
   * and an action runs.
   */
  @Test
  fun aPhoneShowsOneAndALongTextOpens() =
    show(width = 400, isNarrow = true) { session ->
      var ran = 0
      session.balloons.add(balloon("First"))
      session.balloons.add(
        balloon(
          "Second",
          (1..8).joinToString("<br>") { "Line $it" },
          listOf(NotificationBalloon.Action("Run it") { ran++ }),
        ),
      )
      waitForIdle()
      val shown = onAllNodesWithTag("notification-balloon")
      shown.assertCountEquals(1)
      val before = shown[0].getBoundsInRoot()
      assertTrue(before.right <= 400.dp && before.left >= 40.dp, "$before")
      onNodeWithText("Run it").performClick()
      assertEquals(1, ran)
      onNodeWithContentDescription("Expand").performClick()
      waitForIdle()
      val after = shown[0].getBoundsInRoot()
      assertTrue(after.bottom - after.top > before.bottom - before.top + 50.dp, "$before, $after")
    }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/664
   *
   * Above the bottom, unless the caret's row is there; the oldest without room isn't shown.
   */
  @Test
  fun theCaretsRowStaysFree() {
    val area = Rect(0f, 100f, 400f, 500f)
    assertEquals(listOf<Int?>(400, 350), balloonTops(listOf(100, 50), area, null))
    assertEquals(listOf<Int?>(400, 350), balloonTops(listOf(100, 50), area, 300f..320f))
    assertEquals(listOf<Int?>(150, 100), balloonTops(listOf(100, 50), area, 480f..500f))
    assertEquals(listOf<Int?>(null, 200), balloonTops(listOf(200, 300), area, null))
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/673
   *
   * A balloon had no ⋯. "Don't Show Again" closes it and its group shows no more. "For This
   * Project" isn't offered here, since the test's session doesn't know its host.
   */
  @Test
  fun theDotsTurnTheGroupOff() = show { session ->
    session.notifications.notify(balloon("Same"))
    waitForIdle()
    onNodeWithContentDescription("Turn off").performClick()
    waitForIdle()
    onNodeWithText("Don’t Show Again For This Project").assertDoesNotExist()
    onNodeWithText("Don’t Show Again").performClick()
    waitForIdle()
    onNodeWithTag("notification-balloon").assertDoesNotExist()
    session.notifications.notify(balloon("Same"))
    waitForIdle()
    onNodeWithTag("notification-balloon").assertDoesNotExist()
    DoNotAskNotifications.loadState(null)
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/687
   *
   * "2 more" was only text; a click asks for the Notifications tool window.
   */
  @Test
  fun nMoreOpensTheWindow() = show { session ->
    repeat(3) { session.balloons.add(balloon("Same")) }
    waitForIdle()
    onNodeWithText("2 more").performClick()
    waitForIdle()
    assertEquals("Notifications", session.state.value.toolWindowsState.showRequest?.windowId)
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/664
   *
   * A link tells its address and opens nothing itself; a picture isn't loaded.
   */
  @Test
  fun linksOnlyTellTheirAddress() {
    val clicked = mutableListOf<String>()
    val text =
      balloonText(
        "See <a href=\"#open\">this</a><p/><img src=\"http://x.example/a.png\">",
        Color.Blue,
      ) {
        clicked += it
      }
    val link = text.getLinkAnnotations(0, text.length).single().item as LinkAnnotation.Clickable
    link.linkInteractionListener!!.onClick(link)
    assertEquals(listOf("#open"), clicked)
    assertTrue(text.text.startsWith("See this\n"), text.text)
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/607
   *
   * One balloon for every refused port, each with its reason; it stays until it is closed.
   */
  @Test
  fun refusedPortsStayUntilClosed() {
    var closed = 0
    val balloon =
      refusedPortsBalloon(
        listOf(
          RefusedPort(3000, RefusedPort.Reason.DENIED_BEFORE),
          RefusedPort(3001, RefusedPort.Reason.NOT_ASKED),
        ),
      ) {
        closed++
      }
    assertTrue("3000" in balloon.content && "3001" in balloon.content, balloon.content)
    show { session ->
      session.balloons.add(balloon)
      waitForIdle()
      mainClock.advanceTimeBy(600_000)
      assertEquals(0, closed)
      onNodeWithContentDescription("Close.", substring = true).performClick()
      waitForIdle()
      assertEquals(1, closed)
      onAllNodesWithTag("notification-balloon").assertCountEquals(0)
    }
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/664
   *
   * A click on Close with Alt held closes every balloon.
   */
  @Test
  fun closeWithAltClosesAll() = show { session ->
    onNodeWithTag("editor").requestFocus()
    repeat(2) { session.balloons.add(balloon("Number $it")) }
    waitForIdle()
    onNodeWithTag("editor").performKeyInput { keyDown(Key.AltLeft) }
    onAllNodesWithContentDescription("Close.", substring = true)[0].performMouseInput { click() }
    waitForIdle()
    onAllNodesWithTag("notification-balloon").assertCountEquals(0)
  }
}
