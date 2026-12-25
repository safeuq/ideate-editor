package io.github.safeuq.ideate.client.session

import com.jetbrains.codeWithMe.model.HyperLinkEvent
import com.jetbrains.codeWithMe.model.NewNotificationModel
import com.jetbrains.codeWithMe.model.NewNotificationsModel
import com.jetbrains.codeWithMe.model.RdNotificationDisplayType
import com.jetbrains.ide.model.notifications.RdNotificationEntryType
import com.jetbrains.rd.ide.model.ActionBaseModel
import com.jetbrains.rd.ide.model.ActionRegistrationModel
import com.jetbrains.rd.ide.model.IconModel
import com.jetbrains.rd.util.lifetime.Lifetime
import com.jetbrains.rd.util.lifetime.isAlive
import java.net.URI
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

/**
 * One notification as a balloon shows it (`Notification` and its `BalloonLayoutData`), e.g. "Build
 * completed successfully in 1 sec, 838 ms" of the group Compiler.
 */
class NotificationBalloon(
  /** One balloon per group: a newer one takes the older one's place. */
  val groupId: String,
  val type: Type,
  /** HTML, as [content]; either can be empty. */
  val title: String,
  val content: String,
  /** The notification's own icon, instead of its [type]'s. */
  val iconPath: String? = null,
  val actions: List<Action> = emptyList(),
  /** How long it stays; null: until it is closed. */
  var fadeoutMillis: Long? = FADEOUT_MILLIS,
  /** A click on a link in the text, with its address as written. */
  val onLink: (String) -> Unit = {},
  /** The user closed it, or its time was over. */
  val onClosed: () -> Unit = {},
  /** The group's name in the settings, e.g. "Compiler". */
  val groupTitle: String = groupId,
  /** Tells the backend that the user ended the notification. */
  val onExpire: () -> Unit = {},
) {
  enum class Type {
    INFORMATION,
    WARNING,
    ERROR,
  }

  class Action(val text: String, val run: () -> Unit)

  companion object {
    /** `notifyByBalloon`: a BALLOON and a STICKY_BALLOON. */
    const val FADEOUT_MILLIS = 10_000L
    const val STICKY_FADEOUT_MILLIS = 300_000L
  }
}

/** `ActionPlaces.NOTIFICATION`. */
internal const val NOTIFICATION_PLACE = "Notification"

/** The balloons on screen, oldest first (`BalloonLayoutImpl`). Any thread. */
class BalloonLayout {
  /** [more]: how many of its group it took the place of (`MergeInfo.count`). */
  class Shown(val balloon: NotificationBalloon, val more: Int)

  private val mutableBalloons = MutableStateFlow<List<Shown>>(emptyList())
  val balloons: StateFlow<List<Shown>> = mutableBalloons.asStateFlow()

  /** `add`: in the place of its group's balloon, else as the newest; the oldest goes for it. */
  fun add(balloon: NotificationBalloon) = mutableBalloons.update { shown ->
    val merged = shown.indexOfFirst { it.balloon.groupId == balloon.groupId }
    if (merged < 0) shown.takeLast(VISIBLE_COUNT - 1) + Shown(balloon, more = 0)
    else shown.toMutableList().also { it[merged] = Shown(balloon, it[merged].more + 1) }
  }

  fun remove(balloon: NotificationBalloon) = mutableBalloons.update { shown ->
    shown.filter { it.balloon !== balloon }
  }

  /** `closeAll`: Alt and a click on a close button. */
  fun closeAll() = mutableBalloons.update { emptyList() }

  companion object {
    /** `ide.notification.visible.count`. */
    const val VISIBLE_COUNT = 2
  }
}

/**
 * The backend's notifications as balloons and as entries of the Notifications tool window:
 * JetBrains Client's `ThinClientNotificationsHost`, and
 * `NotificationsManagerImpl.showNotificationInner` for which of them get a balloon. Called on the
 * protocol thread. Titles and messages never go to the log.
 */
internal class BackendNotifications(
  /** This connection; a reconnect makes another. */
  private val connection: Any,
  private val layout: BalloonLayout,
  private val notifications: NotificationsModel,
  /** Whether a notification of this project (null: of none) belongs to this session. */
  private val isShownProject: (projectId: Any?) -> Boolean,
  private val iconPath: (IconModel) -> String?,
  /** Keeps the backend's made-up ids alive ([BackendActionIds.registerActions]). */
  private val registerActions: (List<ActionRegistrationModel>) -> Unit,
  /** `NotificationTimestampModelProvider`: the action finds its notification by the id. */
  private val runAction: (actionId: String, notificationId: Int) -> Unit,
  private val onRd: (() -> Unit) -> Unit,
  private val log: (String) -> Unit,
) {
  fun bind(lifetime: Lifetime, model: NewNotificationsModel) {
    model.notificationsGroups.view(lifetime) { groupLifetime, id, group ->
      notifications.addGroup(group)
      groupLifetime.onTermination { notifications.removeGroup(id) }
    }
    var isReplay = true
    model.notifications.view(lifetime) { notificationLifetime, id, notification ->
      show(notificationLifetime, id, notification, isReplay) {
        // doSendExpirationEvents: without it a cleared one comes back after a reconnect.
        onRd {
          if (notificationLifetime.isAlive) {
            notification.isExpired.set(true)
            model.notifications.remove(id)
          }
        }
      }
    }
    isReplay = false
  }

  private fun show(
    lifetime: Lifetime,
    id: Int,
    model: NewNotificationModel,
    isReplay: Boolean,
    onExpire: () -> Unit,
  ) {
    if (!isShownProject(model.projectId) || model.isExpired.value) return
    if (notifications.isTurnedOff(model.notificationGroupId)) return
    val group = notifications.groups.value[model.notificationGroupId]
    val configuration = NotificationsConfiguration.state
    val settings = group?.let(configuration::settingsOf) ?: NotificationSettings()
    val display = settings.displayType
    val fadeout =
      fadeoutOf(display, model.suppressShowingPopup).takeIf { configuration.showBalloons }
    log(
      "Notification of ${model.notificationGroupId}: $display, suppressed " +
        "${model.suppressShowingPopup}, time ${model.timestamp}",
    )
    val isNew = isNew(model, connection, isReplay)
    val isLogged = settings.isShouldLog
    if (!isLogged && fadeout == null) return onExpire()
    if (!isLogged && !isNew) return
    registerActions(model.actions)
    val balloon =
      NotificationBalloon(
        model.notificationGroupId,
        when (model.type) {
          RdNotificationEntryType.ERROR -> NotificationBalloon.Type.ERROR
          RdNotificationEntryType.WARN -> NotificationBalloon.Type.WARNING
          else -> NotificationBalloon.Type.INFORMATION
        },
        model.title,
        model.message,
        model.icon?.let(iconPath),
        // `Notification.fire`: the backend's own handler expires the notification if it wants to.
        model.actions.mapNotNull { action ->
          (action as? ActionBaseModel)?.let {
            NotificationBalloon.Action(it.presentation.text.orEmpty()) {
              onRd { runAction(it.actionId, id) }
            }
          }
        },
        fadeout,
        onLink = { address ->
          onRd {
            if (lifetime.isAlive) model.messageHyperlinkActivated.fire(linkEvent(address))
          }
        },
        groupTitle = group?.title ?: model.notificationGroupId,
        onExpire = onExpire,
      )
    if (isLogged)
      notifications.add(
        balloon,
        model.timestamp ?: System.currentTimeMillis(),
        model.isSuggestionType,
        model.isImportantSuggestion,
        isNew,
      )
    if (fadeout != null && isNew) layout.add(balloon)
    // Expired there, or removed: it is over here too. Closing the balloon says nothing to the
    // backend, as in the client: BalloonImpl.hide(ok = true) doesn't expire the notification.
    model.isExpired.advise(lifetime) { if (it) notifications.expire(balloon) }
    lifetime.onTermination { notifications.expire(balloon) }
  }
}

/**
 * The notifications already shown, and through which connection. A backend sends its old ones again
 * to each new connection, e.g. one fired at 14:49:36, before the connection, came at 14:49:54.
 */
private val shownThrough =
  object : LinkedHashMap<List<Any?>, Any>() {
    override fun removeEldestEntry(eldest: Map.Entry<List<Any?>, Any>) = size > 500
  }

/**
 * Whether to show [model]: not again after a reconnect, nor in a project opened later ([isReplay]:
 * it was there before this session). One of no project shows in every open project.
 */
private fun isNew(model: NewNotificationModel, connection: Any, isReplay: Boolean): Boolean =
  synchronized(shownThrough) {
    val key = listOf(model.notificationGroupId, model.timestamp, model.title, model.message)
    val before = shownThrough[key]
    if (before != null && (before !== connection || isReplay)) return false
    shownThrough[key] = connection
    true
  }

/**
 * How long a balloon of a group with [display] stays; null for none. TOOL_WINDOW is shown as an
 * ordinary balloon: Ideate has no balloon at a tool window's button (docs/deviations.md, D63).
 */
internal fun fadeoutOf(display: RdNotificationDisplayType, isSuppressed: Boolean): Long? =
  when {
    isSuppressed || display == RdNotificationDisplayType.NONE -> null
    display == RdNotificationDisplayType.STICKY_BALLOON -> NotificationBalloon.STICKY_FADEOUT_MILLIS
    else -> NotificationBalloon.FADEOUT_MILLIS
  }

/** Swing's `HyperlinkEvent`: the URL when [address] is one, and the address as written. */
internal fun linkEvent(address: String): HyperLinkEvent =
  HyperLinkEvent(runCatching { URI(address).toURL().toString() }.getOrNull(), address)
