package io.github.safeuq.ideate.client.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performMouseInput
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.unit.dp
import io.github.safeuq.ideate.client.session.ClientSession
import io.github.safeuq.ideate.client.session.DoNotAskGroup
import io.github.safeuq.ideate.client.session.DoNotAskNotifications
import io.github.safeuq.ideate.client.session.HostProject
import io.github.safeuq.ideate.client.session.NotificationBalloon
import io.github.safeuq.ideate.client.session.NotificationEntry
import io.github.safeuq.ideate.client.testing.FakeBackend
import io.github.safeuq.ideate.client.testing.showUi
import io.github.safeuq.ideate.client.testing.testFonts
import io.github.safeuq.ideate.client.ui.theme.LocalClientFonts
import java.time.LocalDateTime
import java.time.ZoneOffset
import java.util.Locale
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** The Notifications tool window's content and its button's dot. */
@OptIn(ExperimentalTestApi::class)
class NotificationsToolWindowTest {
  private var isShown by mutableStateOf(true)

  @AfterTest
  fun forget() {
    LastPress.isFinger = false
    DoNotAskNotifications.loadState(null)
  }

  private fun balloon(
    title: String,
    type: NotificationBalloon.Type = NotificationBalloon.Type.INFORMATION,
    actions: List<NotificationBalloon.Action> = emptyList(),
  ) = NotificationBalloon(title, type, title, "", actions = actions)

  private fun show(check: ComposeUiTest.(ClientSession) -> Unit) =
    FakeBackend().use { fakeBackend ->
      val session = fakeBackend.session("/work/alpha")
      showUi(
        344,
        600,
        {
          CompositionLocalProvider(LocalClientFonts provides testFonts) {
            Box(Modifier.size(344.dp, 600.dp)) { if (isShown) NotificationsToolWindow(session) }
          }
        },
      ) {
        check(session)
      }
    }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/687
   *
   * Opening the window closes the balloons; the entries stay new while it is open and are read once
   * it is hidden.
   */
  @Test
  fun openingClosesTheBalloonsAndHidingReads() {
    isShown = false
    show { session ->
      session.notifications.notify(balloon("Build failed"))
      isShown = true
      waitForIdle()
      assertEquals(emptyList(), session.balloons.balloons.value)
      onNodeWithText("Build failed").assertExists()
      assertTrue(session.notifications.entries.value.single().isNew)
      isShown = false
      waitForIdle()
      assertEquals(false, session.notifications.entries.value.single().isNew)
    }
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/687
   *
   * Suggestions are above the Timeline and only as high as they need; "Clear all" empties the
   * Timeline, and without any entry the two lines of the empty window show.
   */
  @Test
  fun suggestionsAreAboveTheTimeline() = show { session ->
    onNodeWithText("Suggestions, events,", substring = true).assertExists()
    session.notifications.add(balloon("Enable it?"), isSuggestion = true)
    session.notifications.add(balloon("Build completed"))
    waitForIdle()
    onNodeWithText("Suggestions").assertExists()
    val timeline = onNodeWithText("Timeline").getBoundsInRoot()
    assertTrue(timeline.top in 80.dp..140.dp, "$timeline")
    val entries = onAllNodesWithTag("notification-entry")
    entries.assertCountEquals(2)
    val entry = entries[1].getBoundsInRoot()
    assertEquals(8.dp to 334.dp, entry.left to entry.right)
    onNodeWithText("Clear all").performClick()
    waitForIdle()
    onNodeWithText("Timeline").assertDoesNotExist()
    onNodeWithText("Enable it?").assertExists()
    session.notifications.clearAll()
    waitForIdle()
    onNodeWithText("Suggestions, events,", substring = true).assertExists()
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/687
   *
   * Find looks in titles and actions, in any case; Escape hides it and shows every entry again.
   */
  @Test
  fun findNarrowsTheEntries() = show { session ->
    session.notifications.add(balloon("Build completed"))
    session.notifications.add(
      balloon("Pushed", actions = listOf(NotificationBalloon.Action("View files") {})),
    )
    (notificationsGearMenu(session.notifications).first() as MenuItem).onClick()
    waitForIdle()
    val field = onNode(hasSetTextAction())
    field.performTextInput("FILES")
    mainClock.advanceTimeBy(200)
    waitForIdle()
    onNodeWithText("Pushed").assertExists()
    onAllNodesWithText("Build completed").assertCountEquals(0)
    field.performKeyInput { pressKey(Key.Escape) }
    waitForIdle()
    field.assertDoesNotExist()
    onAllNodesWithTag("notification-entry").assertCountEquals(2)
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/687
   *
   * An action runs and marks its entry as read; once the notification has ended it does nothing.
   * The actions that don't fit are under "More".
   */
  @Test
  fun actionsRunUntilTheNotificationEnds() = show { session ->
    var runs = 0
    val names = listOf("Show the details", "Restart the build", "Open the build settings")
    val failed =
      balloon("Failed", actions = names.map { NotificationBalloon.Action(it) { runs++ } })
    session.notifications.notify(failed)
    waitForIdle()
    onNodeWithText(names[0]).performClick()
    waitForIdle()
    assertEquals(1, runs)
    assertEquals(false, session.notifications.entries.value.single().isNew)
    onNodeWithText(names[2]).assertDoesNotExist()
    onNodeWithText("More").performClick()
    waitForIdle()
    onNodeWithText(names[2]).performClick()
    waitForIdle()
    assertEquals(2, runs)
    session.notifications.expire(failed)
    waitForIdle()
    onNodeWithText(names[0]).performClick()
    assertEquals(2, runs)
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/673
   *
   * An entry's ⋯ shows while the mouse is over it, and always after a finger's touch, for a
   * suggestion too. "Don't Show Again" ends the entry and turns its group off.
   */
  @Test
  fun theDotsTurnAGroupOff() = show { session ->
    val dots = hasContentDescription("Turn off")
    session.notifications.add(balloon("Compiler"))
    session.notifications.add(balloon("Enable it?"), isSuggestion = true)
    waitForIdle()
    onAllNodes(dots).assertCountEquals(0)
    onAllNodesWithTag("notification-entry")[1].performMouseInput { moveTo(center) }
    waitForIdle()
    onAllNodes(dots).assertCountEquals(1)
    // On a suggestion they lie over the entry, and must stay when the mouse goes onto them.
    onAllNodesWithTag("notification-entry")[0].performMouseInput { moveTo(center) }
    waitForIdle()
    // Frame by frame: a button that hides itself under the mouse never lets the window get idle.
    mainClock.autoAdvance = false
    onNode(dots).performMouseInput { moveTo(center) }
    repeat(5) {
      mainClock.advanceTimeByFrame()
      onAllNodes(dots).assertCountEquals(1)
    }
    mainClock.autoAdvance = true
    LastPress.isFinger = true
    waitForIdle()
    onAllNodes(dots).assertCountEquals(2)
    onAllNodes(dots)[1].performClick()
    waitForIdle()
    onNodeWithText("Don’t Show Again").performClick()
    waitForIdle()
    assertEquals(listOf("Compiler"), DoNotAskNotifications.groups.map { it.id })
    onAllNodes(dots).assertCountEquals(1)
    session.notifications.notify(balloon("Compiler"))
    assertEquals(2, session.notifications.entries.value.size)
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/673
   *
   * The settings' page lists what is turned off, with the project it counts for; Remove takes the
   * selected one off.
   */
  @Test
  fun theSettingsPageTurnsAGroupOnAgain() {
    val everywhere = DoNotAskGroup("Vcs", "Version Control")
    val inAlpha =
      DoNotAskGroup("Compiler", "Compiler", HostProject("ssh:me@build.example", "/work/alpha"))
    listOf(everywhere, inAlpha).forEach(DoNotAskNotifications::markDoNotAsk)
    val changes = NotificationsPageChanges()
    showUi(
      600,
      400,
      {
        CompositionLocalProvider(LocalClientFonts provides testFonts) {
          NotificationsPage(emptyList(), changes)
        }
      },
    ) {
      onNodeWithText("Version Control").assertExists()
      onNodeWithText("Compiler (alpha, me@build.example)").performClick()
      waitForIdle()
      onNode(hasContentDescription("Remove")).performClick()
      waitForIdle()
      assertEquals(listOf(everywhere), changes.doNotAskGroups)
      assertEquals(2, DoNotAskNotifications.groups.size)
      changes.apply()
      assertEquals(listOf(everywhere), DoNotAskNotifications.groups)
    }
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/687
   *
   * An unread error makes the dot red, also with newer entries of other kinds; read ones make none.
   */
  @Test
  fun theDotShowsTheWorstUnreadOne() {
    fun entry(type: NotificationBalloon.Type, isNew: Boolean = true, isImportant: Boolean = false) =
      NotificationEntry(
        1,
        balloon("title", type),
        0,
        isImportantSuggestion = isImportant,
        isNew = isNew,
      )
    val info = entry(NotificationBalloon.Type.INFORMATION)
    val error = entry(NotificationBalloon.Type.ERROR)
    assertEquals(null, badgeOf(listOf(error.copy(isNew = false))))
    assertEquals(NotificationsBadge.INFO, badgeOf(listOf(info, error.copy(isNew = false))))
    assertEquals(NotificationsBadge.ERROR, badgeOf(listOf(info, error)))
    assertEquals(
      NotificationsBadge.ERROR,
      badgeOf(listOf(entry(NotificationBalloon.Type.INFORMATION, isImportant = true))),
    )
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/687
   *
   * Today the time, then "Yesterday", also over New Year, then the date.
   */
  @Test
  fun anEntrysTimeGetsShorterWithItsAge() {
    fun millis(year: Int, month: Int, day: Int, hour: Int) =
      LocalDateTime.of(year, month, day, hour, 5).toInstant(ZoneOffset.UTC).toEpochMilli()
    val now = millis(2027, 1, 1, 9)
    fun time(then: Long) = entryTime(then, now, ZoneOffset.UTC, Locale.GERMANY)
    assertEquals("08:05", time(millis(2027, 1, 1, 8)))
    assertEquals("Yesterday", time(millis(2026, 12, 31, 23)))
    assertEquals("30.12.26", time(millis(2026, 12, 30, 23)))
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/687
   *
   * Two actions 50 wide with 16 between them need 116; with less room the last goes under "More".
   */
  @Test
  fun actionsThatDontFitAreCounted() {
    assertEquals(2, fittingActions(listOf(50f, 50f), 16f, 40f, 116f))
    assertEquals(1, fittingActions(listOf(50f, 50f), 16f, 40f, 115f))
    assertEquals(0, fittingActions(listOf(50f, 50f), 16f, 40f, 100f))
    assertEquals(1, fittingActions(listOf(50f), 16f, 40f, 10f))
  }
}
