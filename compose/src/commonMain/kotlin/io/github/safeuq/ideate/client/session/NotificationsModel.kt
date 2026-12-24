package io.github.safeuq.ideate.client.session

import java.util.concurrent.atomic.AtomicLong
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.getAndUpdate
import kotlinx.coroutines.flow.update

/** One notification in the Notifications tool window (`NotificationComponent`). */
data class NotificationEntry(
  val serial: Long,
  val balloon: NotificationBalloon,
  /** When it came, in milliseconds since 1970. */
  val timestamp: Long,
  /** It is listed under Suggestions, not in the Timeline. */
  val isSuggestion: Boolean = false,
  val isImportantSuggestion: Boolean = false,
  /** Not read yet: it has a background, and the window's button a dot. */
  val isNew: Boolean = true,
  /** It is over: its links and actions do nothing any more. */
  val isExpired: Boolean = false,
)

/**
 * The notifications of this session, newest first: `ApplicationNotificationsModel` with the lists
 * of `NotificationsPanel` (`NotificationGroupComponent`). Any thread.
 */
class NotificationsModel(
  private val layout: BalloonLayout,
  /** The project shown, for "Don't Show Again For This Project"; null: not known. */
  val project: () -> HostProject? = { null },
) {
  private val serials = AtomicLong()
  private val mutableEntries = MutableStateFlow<List<NotificationEntry>>(emptyList())
  val entries: StateFlow<List<NotificationEntry>> = mutableEntries.asStateFlow()

  /** What the window's Find field looks for; null: the field is hidden. */
  val query = MutableStateFlow<String?>(null)

  /** One of Ideate's own notifications: its balloon and its entry. */
  fun notify(balloon: NotificationBalloon) {
    if (isTurnedOff(balloon.groupId)) return
    layout.add(balloon)
    add(balloon)
  }

  fun add(
    balloon: NotificationBalloon,
    timestamp: Long = System.currentTimeMillis(),
    isSuggestion: Boolean = false,
    isImportantSuggestion: Boolean = false,
    isNew: Boolean = true,
  ) {
    val entry =
      NotificationEntry(
        serials.incrementAndGet(),
        balloon,
        timestamp,
        isSuggestion,
        isImportantSuggestion,
        isNew,
      )
    mutableEntries.update { before ->
      val all = listOf(entry) + before
      // IntelliJ has no limit; the oldest one already read goes first.
      if (all.size <= LIMIT) all else all - (all.lastOrNull { !it.isNew } ?: all.last())
    }
  }

  /**
   * `NotificationComponent.expire`, for a notification that ended: its balloon closes and its
   * suggestion goes, while an entry of the Timeline stays, read.
   */
  fun expire(balloon: NotificationBalloon) {
    layout.remove(balloon)
    mutableEntries.update { before ->
      before.mapNotNull { if (it.balloon === balloon) expired(it) else it }
    }
  }

  /** `Notification.canShowFor`. */
  fun isTurnedOff(groupId: String) = DoNotAskNotifications.isDoNotAsk(groupId, project())

  /**
   * "Don't Show Again" on [balloon] or its entry, for [onlyIn] or everywhere: its group shows no
   * more, and this one ends. Entries of the group that are listed already stay
   * (`Notification.setDoNotAskFor`, `expire`).
   */
  fun turnOff(balloon: NotificationBalloon, onlyIn: HostProject? = null) {
    DoNotAskNotifications.markDoNotAsk(
      DoNotAskGroup(balloon.groupId, balloon.groupTitle, onlyIn),
    )
    balloon.onExpire()
    expire(balloon)
  }

  private fun expired(entry: NotificationEntry): NotificationEntry? =
    if (entry.isSuggestion) null else entry.copy(isNew = false, isExpired = true)

  /** An action of the entry with [serial] runs: `setNew(false)`. */
  fun markRead(serial: Long) = mutableEntries.update { before ->
    before.map { if (it.serial == serial) it.copy(isNew = false) else it }
  }

  /** The window hides: `NotificationContent.markAllRead`. */
  fun markAllRead() = mutableEntries.update { before ->
    if (before.none { it.isNew }) before else before.map { it.copy(isNew = false) }
  }

  /** Mark All Notifications as Read, which expires them: `ActionCenter.expireNotifications`. */
  fun expireAll() = end { entry -> expired(entry) }

  /** The Timeline's "Clear all" link: `clearTimeline`. */
  fun clearTimeline() = end { entry -> entry.takeIf { it.isSuggestion } }

  /** Clear All Notifications: `clearAll`. */
  fun clearAll() = end { null }

  /** Closes the balloons, puts [remaining] in the place of each entry and expires those ended. */
  private fun end(remaining: (NotificationEntry) -> NotificationEntry?) {
    layout.closeAll()
    val before = mutableEntries.getAndUpdate { it.mapNotNull(remaining) }
    before.filter { !it.isExpired && remaining(it) !== it }.forEach { it.balloon.onExpire() }
  }

  private companion object {
    const val LIMIT = 500
  }
}
