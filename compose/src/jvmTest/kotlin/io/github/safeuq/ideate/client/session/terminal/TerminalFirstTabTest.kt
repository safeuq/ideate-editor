package io.github.safeuq.ideate.client.session.terminal

import com.jetbrains.rd.util.lifetime.LifetimeDefinition
import com.jetbrains.rd.util.reactive.ExecutionOrder
import com.jetbrains.rd.util.reactive.IScheduler
import java.util.concurrent.CompletableFuture
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicReference
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

/**
 * A new tab while IJent's deploy hasn't ended: JetBrains Client's `createTerminalView` shows the
 * tab with its empty terminal at once and starts the shell once the machine is there
 * (docs/plans/ijent.md, step 7).
 *
 * Bug: https://github.com/safeuq/ideate-editor/issues/492
 */
class TerminalFirstTabTest {
  private val lifetime = LifetimeDefinition()
  private val logLines = LinkedBlockingQueue<String>()
  private val tabs = AtomicReference<List<TerminalTabState>>(emptyList())
  /** What the sessions queue for the rd thread: here, only the classic session's start. */
  private val queued = LinkedBlockingQueue<() -> Unit>()
  private val outcome = CompletableFuture<IjentMachine?>()
  private val sessions =
    TerminalSessions(
      object : IScheduler {
        override fun queue(action: () -> Unit) {
          queued += action
        }

        override val isActive: Boolean
          get() = true

        override fun flush() {}

        override val executionOrder: ExecutionOrder
          get() = ExecutionOrder.Sequential
      },
      { edit -> tabs.updateAndGet(edit) },
      { line -> logLines += line },
      measured = null,
      ijentMachine = { outcome },
    )

  @AfterTest
  fun stop() {
    lifetime.terminate()
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/492
   *
   * The tab shows at once, named "Remote", with an empty screen, and nothing starts yet.
   */
  @Test
  fun theTabShowsWhileIjentDeploys() {
    val id = sessions.open(lifetime)
    assertEquals(listOf(TerminalTabState(id, "Remote", TerminalScreen.EMPTY)), tabs.get())
    Thread.sleep(200)
    assertTrue(logLines.isEmpty())
    assertTrue(queued.isEmpty())
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/492
   *
   * A second tab while the first one waits takes the next free name.
   */
  @Test
  fun aSecondWaitingTabIsRemoteTwo() {
    sessions.open(lifetime)
    sessions.open(lifetime)
    assertEquals(listOf("Remote", "Remote (2)"), tabs.get().map { it.title })
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/492
   *
   * The deploy ends without a machine: the waiting tab goes, and a classic session opens in its
   * place, which the log says.
   */
  @Test
  fun withoutIjentTheTabOpensAClassicSession() {
    sessions.open(lifetime)
    outcome.complete(null)
    assertEquals(
      "IJent: not connected, the terminal opens a classic session",
      logLines.poll(5, TimeUnit.SECONDS),
    )
    assertNotNull(queued.poll(5, TimeUnit.SECONDS))
    assertEquals(emptyList(), tabs.get())
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/492
   *
   * A tab closed while it waits goes at once, and nothing starts when the deploy ends.
   */
  @Test
  fun aTabClosedWhileItWaitsStartsNothing() {
    val id = sessions.open(lifetime)
    sessions.close(id)
    assertEquals(emptyList(), tabs.get())
    outcome.complete(null)
    Thread.sleep(300)
    assertTrue(logLines.isEmpty())
    assertTrue(queued.isEmpty())
  }
}
