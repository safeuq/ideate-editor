package io.github.safeuq.ideate.client.session

import com.jetbrains.codeWithMe.model.RdNotificationDisplayType
import com.jetbrains.codeWithMe.model.RdNotificationGroupModel
import io.github.safeuq.ideate.client.connect.StoredText
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * The settings of the notification groups.
 *
 * Bug: https://github.com/safeuq/ideate-editor/issues/750
 */
class NotificationsConfigurationTest {
  private class MemoryText(var text: String? = null) : StoredText {
    override fun read() = text

    override fun write(text: String) {
      this.text = text
    }
  }

  private val layout = BalloonLayout()
  private val model = NotificationsModel(layout)
  private val compiler =
    RdNotificationGroupModel(
      "Compiler",
      RdNotificationDisplayType.BALLOON,
      true,
      null,
      false,
      "Compiler",
    )

  @AfterTest
  fun forget() {
    NotificationsConfiguration.storage = null
    NotificationsConfiguration.loadState(null)
    DoNotAskNotifications.loadState(null)
  }

  private fun balloon(group: String) =
    NotificationBalloon(group, NotificationBalloon.Type.INFORMATION, group, "")

  private fun choose(group: String, type: RdNotificationDisplayType, isShouldLog: Boolean) =
    NotificationsConfiguration.apply(
      NotificationsConfiguration.state.with(
        model.groups.value.getValue(group),
        NotificationSettings(type, isShouldLog),
      ),
    )

  private fun balloons() = layout.balloons.value.map { it.balloon.groupId }

  private fun entries() = model.entries.value.map { it.balloon.groupId }

  /** What equals the group's default isn't kept; a damaged file gives the defaults. */
  @Test
  fun onlyWhatDiffersIsKept() {
    val stored = MemoryText()
    NotificationsConfiguration.storage = stored
    val sticky = NotificationSettings(RdNotificationDisplayType.STICKY_BALLOON, false)
    val changed = NotificationsState().with(compiler, sticky)
    NotificationsConfiguration.apply(changed)
    NotificationsConfiguration.loadState(stored.read())
    assertEquals(changed, NotificationsConfiguration.state)
    assertEquals(sticky, NotificationsConfiguration.state.settingsOf(compiler))
    assertEquals(NotificationsState(), changed.with(compiler, compiler.defaultSettings))
    NotificationsConfiguration.loadState("{")
    assertEquals(NotificationsState(), NotificationsConfiguration.state)
  }

  /** Without balloons, what comes in is still in the window. */
  @Test
  fun balloonsOffLeavesTheEntries() {
    NotificationsConfiguration.apply(NotificationsState(showBalloons = false))
    model.notify(balloon(NotificationsModel.SHORTCUT_CONFLICTS))
    assertEquals(emptyList(), balloons())
    assertEquals(listOf(NotificationsModel.SHORTCUT_CONFLICTS), entries())
  }

  /** A group that is neither shown nor listed is gone, but not the one about the user's text. */
  @Test
  fun theNoticeAboutTheUsersTextIsAlwaysListed() {
    val both = listOf(NotificationsModel.SHORTCUT_CONFLICTS, NotificationsModel.UNCONFIRMED_CHANGES)
    both.forEach { choose(it, RdNotificationDisplayType.NONE, isShouldLog = false) }
    both.forEach { model.notify(balloon(it)) }
    assertEquals(emptyList(), balloons())
    assertEquals(listOf(NotificationsModel.UNCONFIRMED_CHANGES), entries())
    model.turnOff(balloon(NotificationsModel.UNCONFIRMED_CHANGES))
    model.notify(balloon(NotificationsModel.UNCONFIRMED_CHANGES))
    assertEquals(2, entries().size)
    assertEquals(emptyList(), balloons())
  }
}
