package io.github.safeuq.ideate.client.session

import io.github.safeuq.ideate.client.connect.StoredText
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals

/** The groups turned off with "Don't Show Again". */
class DoNotAskNotificationsTest {
  private class MemoryText(var text: String? = null) : StoredText {
    override fun read() = text

    override fun write(text: String) {
      this.text = text
    }
  }

  private val alpha = HostProject("ssh:me@build.example", "/work/alpha")
  private var shown: HostProject? = alpha
  private val layout = BalloonLayout()
  private val model = NotificationsModel(layout) { shown }
  private val ended = mutableListOf<String>()

  @AfterTest
  fun forget() {
    DoNotAskNotifications.storage = null
    DoNotAskNotifications.loadState(null)
  }

  private fun balloon(group: String) =
    NotificationBalloon(
      group,
      NotificationBalloon.Type.INFORMATION,
      group,
      "",
      groupTitle = "$group title",
      onExpire = { ended += group },
    )

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/673
   *
   * "For This Project" counts for the same path on the same host only; "Don't Show Again" counts
   * everywhere. A turned-off group gets neither a balloon nor an entry, and the one it was chosen
   * on ends, on the backend too.
   */
  @Test
  fun aTurnedOffGroupShowsNowhere() {
    val first = balloon("Compiler").also(model::notify)
    model.turnOff(first, alpha)
    assertEquals(listOf("Compiler"), ended)
    assertEquals(emptyList(), layout.balloons.value)
    assertEquals(listOf(true), model.entries.value.map { it.isExpired })
    model.notify(balloon("Compiler"))
    assertEquals(1, model.entries.value.size)
    assertEquals(emptyList(), layout.balloons.value)

    val elsewhere =
      listOf(alpha.copy(address = "ssh:me@other.example"), alpha.copy(path = "/work/beta"), null)
    for (project in elsewhere) {
      shown = project
      assertEquals(false, model.isTurnedOff("Compiler"), "$project")
    }
    model.turnOff(balloon("Compiler"))
    for (project in elsewhere + alpha) {
      shown = project
      assertEquals(true, model.isTurnedOff("Compiler"), "$project")
    }
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/673
   *
   * The list outlives a restart, has a group once, and turning one on again leaves the others. A
   * damaged file turns nothing off.
   */
  @Test
  fun theListIsKeptAndCanBeUndone() {
    val stored = MemoryText()
    DoNotAskNotifications.storage = stored
    val everywhere = DoNotAskGroup("Vcs", "Version Control")
    val inAlpha = DoNotAskGroup("Compiler", "Compiler", alpha)
    repeat(2) {
      DoNotAskNotifications.markDoNotAsk(everywhere)
      DoNotAskNotifications.markDoNotAsk(inAlpha)
    }
    DoNotAskNotifications.loadState(stored.read())
    assertEquals(listOf(inAlpha, everywhere), DoNotAskNotifications.groups)
    DoNotAskNotifications.clearDoNotAsk(setOf(inAlpha))
    DoNotAskNotifications.loadState(stored.read())
    assertEquals(listOf(everywhere), DoNotAskNotifications.groups)
    DoNotAskNotifications.loadState("{")
    assertEquals(emptyList(), DoNotAskNotifications.groups)
  }
}
