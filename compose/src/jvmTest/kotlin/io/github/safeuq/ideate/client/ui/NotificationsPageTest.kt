package io.github.safeuq.ideate.client.ui

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey
import com.jetbrains.codeWithMe.model.RdNotificationDisplayType
import com.jetbrains.codeWithMe.model.RdNotificationGroupModel
import io.github.safeuq.ideate.client.session.DoNotAskNotifications
import io.github.safeuq.ideate.client.session.NotificationBalloon
import io.github.safeuq.ideate.client.session.NotificationSettings
import io.github.safeuq.ideate.client.session.NotificationsConfiguration
import io.github.safeuq.ideate.client.session.NotificationsModel
import io.github.safeuq.ideate.client.session.SettingsTree
import io.github.safeuq.ideate.client.testing.FakeBackend
import io.github.safeuq.ideate.client.testing.showUi
import io.github.safeuq.ideate.client.testing.testFonts
import io.github.safeuq.ideate.client.ui.theme.LocalClientFonts
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * Settings | Appearance & Behavior | Notifications.
 *
 * Bug: https://github.com/safeuq/ideate-editor/issues/750
 */
@OptIn(ExperimentalTestApi::class)
class NotificationsPageTest {
  private val changes = NotificationsPageChanges()

  @AfterTest
  fun forget() {
    NotificationsConfiguration.loadState(null)
    DoNotAskNotifications.loadState(null)
  }

  private fun group(id: String, isHidden: Boolean = false, toolWindow: String? = null) =
    RdNotificationGroupModel(
      id,
      RdNotificationDisplayType.BALLOON,
      true,
      toolWindow,
      isHidden,
      id,
    )

  private val groups =
    listOf(
      group("Vcs"),
      group("Hidden", isHidden = true),
      group("Build 10", toolWindow = "Build"),
      group("Build 9"),
      group(NotificationsModel.UNCONFIRMED_CHANGES),
    )

  private fun show(
    width: Int = 740,
    initialGroup: String? = null,
    check: ComposeUiTest.() -> Unit,
  ) =
    showUi(
      width,
      640,
      {
        CompositionLocalProvider(LocalClientFonts provides testFonts) {
          NotificationsPage(groups, changes, initialGroup)
        }
      },
      check,
    )

  /** The first group is selected; what is chosen for it counts only after OK or Apply. */
  @Test
  fun choosesTheBalloonAndTheEntryOfAGroup() = show {
    onNodeWithText("Hidden").assertDoesNotExist()
    onNode(rowOf("Build 9")).assertIsSelected()
    onNodeWithText("Balloon").performClick()
    waitForIdle()
    onNodeWithText("Tool window balloon").assertDoesNotExist()
    onNodeWithText("Sticky balloon").performClick()
    waitForIdle()
    onNodeWithText("Show in tool window").performClick()
    waitForIdle()
    assertTrue(changes.isModified)
    assertEquals(emptyMap(), NotificationsConfiguration.state.settings)
    changes.apply()
    assertFalse(changes.isModified)
    assertEquals(
      mapOf(
        "Build 9" to NotificationSettings(RdNotificationDisplayType.STICKY_BALLOON, false),
      ),
      NotificationsConfiguration.state.settings,
    )
  }

  /** Keys and typing move in the list; 9 comes before 10. */
  @Test
  fun theListFollowsKeysAndTyping() = show {
    onNode(rowOf("Build 9")).performClick()
    waitForIdle()
    val list = onNode(hasContentDescription("Notifications"))
    list.performKeyInput { pressKey(Key.DirectionDown) }
    waitForIdle()
    onNode(rowOf("Build 10")).assertIsSelected()
    list.performKeyInput { pressKey(Key.V) }
    waitForIdle()
    onNode(rowOf("Vcs")).assertIsSelected()
  }

  /** Without balloons the popup type is "No popup" and can't be changed. */
  @Test
  fun balloonsOffDisablesThePopupType() = show {
    onNodeWithText("Display balloon notifications").performClick()
    waitForIdle()
    onNodeWithText("No popup").assertIsNotEnabled()
    changes.apply()
    assertFalse(NotificationsConfiguration.state.showBalloons)
  }

  /** Opened for a group; the one about the user's text always has its entry. */
  @Test
  fun opensWithAGroupSelected() =
    show(initialGroup = NotificationsModel.UNCONFIRMED_CHANGES) {
      onNode(rowOf(NotificationsModel.UNCONFIRMED_CHANGES)).assertIsSelected()
      onNodeWithText("Show in tool window").assertIsNotEnabled()
    }

  /** Beside the list, on a phone below it. */
  @Test
  fun theSettingsAreBelowTheListOnAPhone() {
    for (width in listOf(740, 360)) show(width) {
      val list = onNode(hasContentDescription("Notifications")).getBoundsInRoot()
      val label = onNodeWithText("Popup type:").getBoundsInRoot()
      if (width == 740) assertTrue(label.left > list.right && label.top < list.bottom)
      else assertTrue(label.top > list.bottom && label.right < onRoot().getBoundsInRoot().right)
      val title = onNodeWithText("Don't ask again notifications:").getBoundsInRoot()
      assertTrue(title.top > label.bottom)
      assertTrue(title.top > onNodeWithText("Show in tool window").getBoundsInRoot().bottom)
    }
  }

  /** "Settings…" is in the ⋯ menu and opens the page with the group of the notification. */
  @Test
  fun theMenuOpensTheSettingsOfItsGroup() =
    FakeBackend().use { fakeBackend ->
      val session = fakeBackend.session("/work/alpha")
      LastPress.isFinger = true
      try {
        showUi(
          344,
          600,
          {
            CompositionLocalProvider(LocalClientFonts provides testFonts) {
              NotificationsToolWindow(session)
            }
          },
        ) {
          val id = NotificationsModel.SHORTCUT_CONFLICTS
          session.notifications.notify(
            NotificationBalloon(id, NotificationBalloon.Type.WARNING, id, ""),
          )
          waitForIdle()
          onNode(hasContentDescription("Turn off")).performClick()
          waitForIdle()
          onNodeWithText("Settings…").performClick()
          waitForIdle()
          val open = session.state.value.settings
          assertEquals(SettingsTree.NOTIFICATIONS, open?.configurableId)
          assertEquals(id, open?.option)
        }
      } finally {
        LastPress.isFinger = false
      }
    }

  private fun rowOf(title: String) = hasText(title)
}
