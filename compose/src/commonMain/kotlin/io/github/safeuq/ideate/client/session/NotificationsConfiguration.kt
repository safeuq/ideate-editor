package io.github.safeuq.ideate.client.session

import com.jetbrains.codeWithMe.model.RdNotificationDisplayType
import com.jetbrains.codeWithMe.model.RdNotificationGroupModel
import io.github.safeuq.ideate.client.connect.StoredText
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/** What a notification group does (`NotificationSettings`): its balloon, and its entry. */
@Serializable
data class NotificationSettings(
  val displayType: RdNotificationDisplayType = RdNotificationDisplayType.BALLOON,
  /** It gets an entry in the Notifications tool window. */
  val isShouldLog: Boolean = true,
)

/** The group's own settings (`getDefaultSettings`), which it has until the user changes them. */
val RdNotificationGroupModel.defaultSettings: NotificationSettings
  get() = NotificationSettings(displayType, isLogBeDefault)

/**
 * What the user chose on the Notifications page. [settings] has only the groups that differ from
 * their default, by id, e.g. `Compiler` to a sticky balloon.
 */
@Serializable
data class NotificationsState(
  val showBalloons: Boolean = true,
  val settings: Map<String, NotificationSettings> = emptyMap(),
) {
  fun settingsOf(group: RdNotificationGroupModel) = settings[group.id] ?: group.defaultSettings

  /** `changeSettings`: the default isn't kept. */
  fun with(group: RdNotificationGroupModel, changed: NotificationSettings) =
    copy(
      settings =
        if (changed == group.defaultSettings) settings - group.id
        else settings + (group.id to changed),
    )
}

/**
 * IntelliJ's `NotificationsConfigurationImpl`, saved as `notifications.json` in Ideate's own
 * folder. The backend isn't told, and sends each group's default, not what the user set there
 * (docs/deviations.md, D76).
 */
object NotificationsConfiguration {
  /** Where the state goes after each change. Set once at startup. */
  @Volatile var storage: StoredText? = null

  @Volatile
  var state = NotificationsState()
    private set

  private val json = Json { ignoreUnknownKeys = true }

  /** [text] is what [storage] had. A damaged one gives the defaults. */
  fun loadState(text: String?) {
    state =
      text?.let { runCatching { json.decodeFromString<NotificationsState>(it) }.getOrNull() }
        ?: NotificationsState()
  }

  fun apply(changed: NotificationsState) {
    state = changed
    storage?.write(json.encodeToString(changed))
  }
}
