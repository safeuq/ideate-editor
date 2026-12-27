package io.github.safeuq.ideate.client.session

import com.jetbrains.codeWithMe.model.HyperLinkEvent
import com.jetbrains.codeWithMe.model.NewNotificationModel
import com.jetbrains.codeWithMe.model.RdNotificationDisplayType
import com.jetbrains.codeWithMe.model.RdNotificationGroupModel
import com.jetbrains.codeWithMe.model.newNotificationsModel
import com.jetbrains.ide.model.notifications.RdNotificationEntryType
import com.jetbrains.rd.ide.model.ActionBehaviourSpecificationModel
import com.jetbrains.rd.ide.model.ActionModel
import com.jetbrains.rd.ide.model.ActionRegistrationModel
import com.jetbrains.rd.ide.model.NotificationTimestampModel
import com.jetbrains.rd.ide.model.OwnerAccessRequirementsModel
import com.jetbrains.rd.ide.model.PresentationModel
import com.jetbrains.rd.ide.model.RdCallActionRequest
import io.github.safeuq.ideate.client.connection.WireMismatchException
import io.github.safeuq.ideate.client.testing.FakeBackend
import io.github.safeuq.ideate.client.testing.addSolution
import io.github.safeuq.ideate.client.testing.recordActionCalls
import java.util.concurrent.CopyOnWriteArrayList
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** The backend's notifications as balloons. */
class NotificationBalloonsTest {
  private fun notification(
    group: String,
    title: String,
    suppressed: Boolean = false,
    time: Long = 0,
    actions: List<ActionRegistrationModel> = emptyList(),
    isSuggestion: Boolean = false,
  ) =
    NewNotificationModel(
      null,
      title,
      "text",
      RdNotificationEntryType.WARN,
      group,
      false,
      isSuggestion,
      false,
      suppressed,
      null,
      actions,
      null,
      time,
    )

  private fun balloon(group: String) =
    NotificationBalloon(group, NotificationBalloon.Type.INFORMATION, "title", "")

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/664
   *
   * Two at once; a third takes the oldest one's room, one of the same group the older one's place.
   */
  @Test
  fun twoBalloonsAndOneForEachGroup() {
    val layout = BalloonLayout()
    val (first, second, third) = listOf("a", "b", "c").map(::balloon)
    layout.add(first)
    layout.add(second)
    layout.add(third)
    assertEquals(listOf(second, third), layout.balloons.value.map { it.balloon })
    val newer = balloon("b")
    layout.add(newer)
    assertEquals(listOf(newer, third), layout.balloons.value.map { it.balloon })
    assertEquals(listOf(1, 0), layout.balloons.value.map { it.more })
    layout.remove(second)
    assertEquals(2, layout.balloons.value.size)
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/664
   *
   * A group the user turned off on the backend shows none; a sticky one stays five minutes. What
   * ends on the backend closes here, and a clicked link goes to the backend as written.
   */
  @Test
  fun theBackendsNotificationsShowUntilTheyExpire() {
    FakeBackend().use { fakeBackend ->
      val session = fakeBackend.session("/work/alpha")
      fakeBackend.settle()
      val links = mutableListOf<HyperLinkEvent>()
      val sticky = notification("Sticky", "Sticky title")
      val plain = notification("Plain", "Plain title")
      fakeBackend.backend { protocol ->
        val model = protocol.newNotificationsModel
        for ((id, display) in
          listOf(
            "Off" to RdNotificationDisplayType.NONE,
            "Plain" to RdNotificationDisplayType.BALLOON,
            "Sticky" to RdNotificationDisplayType.STICKY_BALLOON,
          )) model.notificationsGroups[id] =
          RdNotificationGroupModel(id, display, false, null, false, id)
        model.notifications[1] = notification("Off", "Off title")
        model.notifications[2] = notification("Plain", "Suppressed title", suppressed = true)
        model.notifications[3] = plain
        model.notifications[4] = sticky
        plain.messageHyperlinkActivated.advise(protocol.lifetime) { links += it }
      }
      fakeBackend.settle()
      val shown = session.balloons.balloons.value.map { it.balloon }
      assertEquals(listOf("Plain title", "Sticky title"), shown.map { it.title })
      assertEquals(listOf<Long?>(10_000, 300_000), shown.map { it.fadeoutMillis })
      assertEquals(NotificationBalloon.Type.WARNING, shown[0].type)
      shown[0].onLink("#open")
      shown[0].onLink("https://www.example.org/a")
      fakeBackend.settle()
      assertEquals(
        listOf(null to "#open", "https://www.example.org/a" to "https://www.example.org/a"),
        links.map { it.url to it.desc },
      )
      fakeBackend.backend { protocol ->
        plain.isExpired.set(true)
        protocol.newNotificationsModel.notifications.remove(4)
      }
      fakeBackend.settle()
      assertEquals(emptyList(), session.balloons.balloons.value)
    }
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/664
   *
   * The backend sends its old notifications to each new connection; what was shown before doesn't
   * come up again, a new one with the same text does.
   */
  @Test
  fun aReconnectShowsNoOldOnes() {
    fun shownFor(vararg times: Long): Int =
      FakeBackend().use { fakeBackend ->
        val session = fakeBackend.session("/work/alpha")
        fakeBackend.settle()
        fakeBackend.backend { protocol ->
          times.forEachIndexed { index, time ->
            protocol.newNotificationsModel.notifications[index] =
              notification("Reconnect $time", "Same title", time = time)
          }
        }
        fakeBackend.settle()
        session.balloons.balloons.value.size
      }
    assertEquals(1, shownFor(101))
    assertEquals(0, shownFor(101))
    assertEquals(1, shownFor(101, 102))
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/587
   *
   * After a cut the backend no longer has the old wire, so a new session starts and gets every
   * notification again with its first values: the one the user has seen stays away, the one fired
   * during the cut shows.
   */
  @Test
  fun aNewSessionAfterARefusedOneShowsOnlyWhatIsNew() {
    fun titles(vararg times: Long, refused: Boolean = false): List<String> =
      FakeBackend().use { fakeBackend ->
        fakeBackend.backend { protocol ->
          times.forEachIndexed { index, time ->
            protocol.newNotificationsModel.notifications[index] =
              notification("Refused $time", "At $time", time = time)
          }
        }
        val session = fakeBackend.session("/work/alpha")
        fakeBackend.settle()
        if (refused) {
          val reason = "The backend no longer has our wire"
          fakeBackend.connection.connectionLost(WireMismatchException(reason)) {}
          fakeBackend.settle()
          assertTrue(reason in session.state.value.connectionState.connectionLost.orEmpty())
        }
        session.balloons.balloons.value.map { it.balloon.title }
      }
    assertEquals(listOf("At 201"), titles(201, refused = true))
    assertEquals(listOf("At 202"), titles(201, 202))
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/687
   *
   * The window lists what its group logs, also without a balloon, newest first. What the user
   * clears ends on the backend too, or it would come back with the next connection.
   */
  @Test
  fun theWindowListsWhatIsLoggedAndClearingEndsItOnTheBackend() {
    FakeBackend().use { fakeBackend ->
      val session = fakeBackend.session("/work/alpha")
      fakeBackend.settle()
      val quiet = notification("Quiet", "Quiet title", time = 301)
      val suggestion = notification("Logged", "A suggestion", time = 302, isSuggestion = true)
      val ended = notification("Logged", "Ends there", time = 303)
      val unlogged = notification("Unlogged", "Unlogged title", time = 304)
      val nowhere = notification("Nowhere", "Nowhere title", time = 305)
      fakeBackend.backend { protocol ->
        val model = protocol.newNotificationsModel
        fun group(id: String, display: RdNotificationDisplayType, isLogged: Boolean) {
          model.notificationsGroups[id] =
            RdNotificationGroupModel(id, display, isLogged, null, false, id)
        }
        group("Quiet", RdNotificationDisplayType.NONE, true)
        group("Logged", RdNotificationDisplayType.BALLOON, true)
        group("Unlogged", RdNotificationDisplayType.BALLOON, false)
        group("Nowhere", RdNotificationDisplayType.NONE, false)
        listOf(quiet, suggestion, ended, unlogged, nowhere).forEachIndexed { index, each ->
          model.notifications[index] = each
        }
      }
      fakeBackend.settle()
      fun titles() = session.notifications.entries.value.map { it.balloon.title }
      assertEquals(listOf("Ends there", "A suggestion", "Quiet title"), titles())
      assertEquals(
        listOf(false, true, false),
        session.notifications.entries.value.map { it.isSuggestion },
      )
      fun left(): Set<Int> {
        val ids = CopyOnWriteArrayList<Int>()
        fakeBackend.backend { ids += it.newNotificationsModel.notifications.keys }
        fakeBackend.settle()
        return ids.toSet()
      }
      assertEquals(setOf(0, 1, 2, 3), left())

      fakeBackend.backend { ended.isExpired.set(true) }
      fakeBackend.settle()
      assertEquals(3, session.notifications.entries.value.size)
      assertTrue(session.notifications.entries.value.first().isExpired)

      session.notifications.clearTimeline()
      fakeBackend.settle()
      assertEquals(listOf("A suggestion"), titles())
      assertTrue(quiet.isExpired.value)
      assertTrue(0 !in left() && 1 in left())
    }
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/687
   *
   * What was seen before a reconnect is in the window again, but as read: no dot on the button.
   */
  @Test
  fun aReconnectListsTheOldOnesAsRead() {
    fun newOnes(vararg times: Long): List<Boolean> =
      FakeBackend().use { fakeBackend ->
        val session = fakeBackend.session("/work/alpha")
        fakeBackend.settle()
        fakeBackend.backend { protocol ->
          times.forEachIndexed { index, time ->
            protocol.newNotificationsModel.notifications[index] =
              notification("Listed again", "Same title", time = time)
          }
        }
        fakeBackend.settle()
        session.notifications.entries.value.map { it.isNew }
      }
    assertEquals(listOf(true), newOnes(401))
    assertEquals(listOf(true, false), newOnes(401, 402))
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/664
   *
   * The backend finds an action's notification by the id in its context; without it, e.g. Git's
   * "Choose upstream branch" fails there with a NullPointerException.
   */
  @Test
  fun anActionRunsWithItsNotification() {
    FakeBackend().use { fakeBackend ->
      val calls = CopyOnWriteArrayList<RdCallActionRequest>()
      fakeBackend.backend { protocol ->
        protocol.addSolution(1, "/work/alpha")
        protocol.recordActionCalls(calls)
      }
      val session = fakeBackend.session("/work/alpha")
      fakeBackend.settle()
      val choose =
        ActionModel(
          PresentationModel(0x3, "Choose upstream branch", null, null, emptyList(), false),
          emptyList(),
          OwnerAccessRequirementsModel(),
          ActionBehaviourSpecificationModel.BackendOnly,
          false,
          false,
          false,
          "d@:249:NotificationAction",
        )
      fakeBackend.backend { protocol ->
        protocol.newNotificationsModel.notifications[17] =
          notification("Actions", "Cannot update", actions = listOf(choose))
      }
      fakeBackend.settle()
      val action = session.balloons.balloons.value.single().balloon.actions.single()
      assertEquals("Choose upstream branch", action.text)
      action.run()
      fakeBackend.settle()
      val context = calls.single().timestampSetModel.models
      assertEquals(
        17,
        context.filterIsInstance<NotificationTimestampModel>().single().notificationId,
      )
    }
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/750
   *
   * The user's settings go before the group's own: a balloon that stays, no balloon, no entry. What
   * gets neither ends on the backend, as in `NotificationsManagerImpl.showNotification`.
   */
  @Test
  fun theUsersSettingsGoBeforeTheGroups() {
    FakeBackend().use { fakeBackend ->
      val session = fakeBackend.session("/work/alpha")
      fakeBackend.settle()
      val ids = listOf("Sticky", "Listed", "Nowhere")
      fakeBackend.backend { protocol ->
        for (id in ids) protocol.newNotificationsModel.notificationsGroups[id] =
          RdNotificationGroupModel(id, RdNotificationDisplayType.BALLOON, true, null, false, id)
      }
      fakeBackend.settle()
      val groups = session.notifications.groups.value
      val chosen =
        listOf(
          NotificationSettings(RdNotificationDisplayType.STICKY_BALLOON, false),
          NotificationSettings(RdNotificationDisplayType.NONE, true),
          NotificationSettings(RdNotificationDisplayType.NONE, false),
        )
      try {
        NotificationsConfiguration.apply(
          ids.zip(chosen).fold(NotificationsState()) { state, (id, settings) ->
            state.with(groups.getValue(id), settings)
          },
        )
        val sent = ids.mapIndexed { index, id -> notification(id, id, time = 400L + index) }
        fakeBackend.backend { protocol ->
          sent.forEachIndexed { index, each ->
            protocol.newNotificationsModel.notifications[index] = each
          }
        }
        fakeBackend.settle()
        val balloon = session.balloons.balloons.value.single().balloon
        assertEquals("Sticky", balloon.title)
        assertEquals(
          fadeoutOf(RdNotificationDisplayType.STICKY_BALLOON, false),
          balloon.fadeoutMillis,
        )
        assertEquals(
          listOf("Listed"),
          session.notifications.entries.value.map { it.balloon.title },
        )
      } finally {
        NotificationsConfiguration.loadState(null)
      }
    }
  }
}
