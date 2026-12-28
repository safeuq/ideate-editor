package io.github.safeuq.ideate.client.testing

import com.jetbrains.rd.framework.IProtocol
import com.jetbrains.rd.framework.IdKind
import com.jetbrains.rd.framework.Identities
import com.jetbrains.rd.framework.Protocol
import com.jetbrains.rd.framework.Serializers
import com.jetbrains.rd.util.lifetime.LifetimeDefinition
import com.jetbrains.rd.util.lifetime.LifetimeStatus
import com.jetbrains.rd.util.reactive.IScheduler
import com.jetbrains.rd.util.threading.SingleThreadScheduler
import fleet.rpc.client.proxy.ServiceProxy
import io.github.safeuq.ideate.client.connect.StoredText
import io.github.safeuq.ideate.client.connection.JoinLink
import io.github.safeuq.ideate.client.kernel.SearchKernel
import io.github.safeuq.ideate.client.session.BackendConnection
import io.github.safeuq.ideate.client.session.ClientSession
import io.github.safeuq.ideate.client.session.OpenEditors
import io.github.safeuq.ideate.client.session.ProtocolMarshallers
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlin.concurrent.thread

/**
 * A second rd protocol in the test's process that the test drives as the backend (`IdKind.Server`,
 * the same marshallers), joined to a real client [BackendConnection] by a [PairedWire]. Sessions
 * made by [session] run their real `createModels` against it (docs/plans/protocol-replay-tests.md,
 * phase 1). Both sides use a real [SingleThreadScheduler], as the app does: a session also calls
 * into rd from its own timer threads.
 */
internal class FakeBackend : AutoCloseable {
  private val backendLifetime = LifetimeDefinition()
  private val clientWire = PairedWire()
  private val backendWire = PairedWire()
  private val backendScheduler = SingleThreadScheduler(backendLifetime, "fake-backend")
  private val link = JoinLink("127.0.0.1", 1, "token", "AB", "tcp://127.0.0.1:1")

  /** The client's connection, shared by every session made by [session]. */
  val connection = BackendConnection(link, null, { true }, {})
  private val clientScheduler = SingleThreadScheduler(connection.lifetime, "rd")
  private val backendProtocol: IProtocol
  private val sessions = mutableListOf<ClientSession>()

  init {
    clientWire.counterpart = backendWire
    backendWire.counterpart = clientWire
    backendProtocol =
      Protocol(
        "FakeBackend",
        Serializers(ProtocolMarshallers),
        Identities(IdKind.Server),
        backendScheduler,
        backendWire,
        backendLifetime,
      )
    // "c": the client id the scenes' own text controls carry (BackendScenes.openDocument).
    connection.openOn(clientWire, clientScheduler, "c", onReady = {})
  }

  /**
   * Runs [action] on the backend's scheduler, as the backend's own code would, and waits for it.
   */
  fun backend(action: (IProtocol) -> Unit) =
    runOn("backend", backendScheduler) {
      action(backendProtocol)
    }

  /**
   * Runs [action] on the client's rd thread, where a session's models and e.g. RemoteSettings are
   * used, and waits for it.
   */
  fun client(action: () -> Unit) = runOn("client", clientScheduler, action)

  private fun runOn(side: String, scheduler: IScheduler, action: () -> Unit) {
    var failure: Throwable? = null
    val done = CountDownLatch(1)
    scheduler.queue {
      try {
        action()
      } catch (thrown: Throwable) {
        failure = thrown
      } finally {
        done.countDown()
      }
    }
    check(done.await(SETTLE_SECONDS, TimeUnit.SECONDS)) { "The $side's scheduler did not run" }
    failure?.let { throw it }
  }

  /**
   * A session for [project] (null: the welcome project) on this connection, started: its connect
   * thread has handed `createModels` to the rd thread when this returns. [initialFile] and
   * [savedEditors] are a reconnect's: the file to open and the tabs saved last time. [services]
   * answers the calls of the session's [SearchKernel], e.g. the debugger's; null: nobody does.
   */
  fun session(
    project: String?,
    initialFile: String? = null,
    savedEditors: OpenEditors.Slot? = null,
    exitChoices: StoredText? = null,
    services: ServiceProxy? = null,
    onProjectSwitch: (String) -> Unit = {},
  ): ClientSession {
    val session =
      ClientSession(
        link,
        initialFile = initialFile,
        savedEditors = savedEditors,
        project = project,
        onProjectSwitch = onProjectSwitch,
        sharedConnection = connection,
        exitChoices = exitChoices,
        startKernel =
          if (services == null) SearchKernel::start
          else
            { _, _, _, kernelProjectId, _, log ->
              SearchKernel.answeredBy(services, kernelProjectId, log)
            },
      )
    sessions += session
    session.start()
    // start() connects on a thread of its own; settle() can only see work once it is queued.
    Thread.getAllStackTraces()
      .keys
      .filter { it.name == "client-session-connect" }
      .forEach { it.join(TimeUnit.SECONDS.toMillis(SETTLE_SECONDS)) }
    return session
  }

  /**
   * The connection drops ([down]) or is back, as SplitWire says it. Messages still pass; the
   * backend answers only what a test scripts anyway.
   */
  fun connectionDown(down: Boolean) {
    clientWire.connected.set(!down)
    settle()
  }

  /**
   * Runs [input] while the client's scheduler is busy: what it queues there waits until the end.
   */
  fun whileClientIsBusy(input: () -> Unit) {
    val isBusy = CountDownLatch(1)
    val inputDone = CountDownLatch(1)
    val busy = thread {
      client {
        isBusy.countDown()
        inputDone.await(10, TimeUnit.SECONDS)
      }
    }
    isBusy.await(10, TimeUnit.SECONDS)
    try {
      input()
    } finally {
      inputDone.countDown()
    }
    busy.join()
  }

  /**
   * Waits until both sides have nothing left to do: a marker queued on the backend, then on the
   * client, repeated until two whole rounds in a row pass with no message sent by either wire and
   * nothing queued behind either marker: a handler may queue more work of its own, step by step,
   * before it sends. Fails after 5 s, naming the side that was still busy.
   *
   * Bug: https://github.com/safeuq/ideate-editor/issues/998
   */
  fun settle() {
    val deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(SETTLE_SECONDS)
    var quietRounds = 0
    while (quietRounds < 2) {
      val backendBefore = backendWire.sent.get()
      val clientBefore = clientWire.sent.get()
      val backendHasMore = drain("backend", backendScheduler, deadline)
      val clientHasMore = drain("client", clientScheduler, deadline)
      val backendBusy = backendHasMore || backendWire.sent.get() != backendBefore
      val clientBusy = clientHasMore || clientWire.sent.get() != clientBefore
      quietRounds = if (backendBusy || clientBusy) 0 else quietRounds + 1
      check(System.nanoTime() < deadline) {
        val busy = listOfNotNull("backend".takeIf { backendBusy }, "client".takeIf { clientBusy })
        "Not settled after $SETTLE_SECONDS s: the ${busy.joinToString(" and ")} kept working"
      }
    }
  }

  /**
   * As [settle], with what [session] does [delayMillis] or less after the last input. Its timer has
   * one thread and keeps the order, so what was put off runs before the marker, also when the
   * machine is busy and both run late.
   *
   * Bug: https://github.com/safeuq/ideate-editor/issues/995
   */
  fun settleAfter(session: ClientSession, delayMillis: Long) {
    settle()
    session.markupTimer
      .schedule({}, delayMillis, TimeUnit.MILLISECONDS)
      .get(delayMillis + TimeUnit.SECONDS.toMillis(SETTLE_SECONDS), TimeUnit.MILLISECONDS)
    settle()
  }

  /** Waits for what [scheduler] has queued; true when that queued more. */
  private fun drain(side: String, scheduler: SingleThreadScheduler, deadline: Long): Boolean {
    val reached = CountDownLatch(1)
    var hasMore = false
    scheduler.queue {
      // The marker itself still counts as one.
      hasMore = scheduler.tasksInQueue.get() > 1
      reached.countDown()
    }
    val left = deadline - System.nanoTime()
    check(left > 0 && reached.await(left, TimeUnit.NANOSECONDS)) {
      "Not settled after $SETTLE_SECONDS s: the $side's scheduler was still busy"
    }
    return hasMore
  }

  /**
   * Ends the backend and the client's connection, as when the backend stops, and waits until the
   * connection's lifetime has finished terminating: `isAlive` is already false while its
   * termination actions (a solution's end, a project switch) still run.
   */
  override fun close() {
    backendLifetime.terminate()
    connection.close()
    val deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(SETTLE_SECONDS)
    while (connection.lifetime.status != LifetimeStatus.Terminated) {
      check(System.nanoTime() < deadline) { "The connection did not end in $SETTLE_SECONDS s" }
      Thread.sleep(10)
    }
    sessions.forEach { it.stop() }
  }

  private companion object {
    const val SETTLE_SECONDS = 5L
  }
}
