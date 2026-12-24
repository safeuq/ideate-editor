package io.github.safeuq.ideate.client.session

import com.jetbrains.codeWithMe.model.PortStrategy
import com.jetbrains.codeWithMe.model.RdConnectionClosed
import com.jetbrains.codeWithMe.model.RdConnectionDestinationInputShutdown
import com.jetbrains.codeWithMe.model.RdConnectionDestinationOutputShutdown
import com.jetbrains.codeWithMe.model.RdConnectionEvent
import com.jetbrains.codeWithMe.model.RdConnectionKey
import com.jetbrains.codeWithMe.model.RdConnectionOpened
import com.jetbrains.codeWithMe.model.RdConnectionReady
import com.jetbrains.codeWithMe.model.RdConnectionTraffic
import com.jetbrains.codeWithMe.model.RdDestinationConnectionEvent
import com.jetbrains.codeWithMe.model.RdForwardedPortDescriptor
import com.jetbrains.codeWithMe.model.RdPortDestinationAttached
import com.jetbrains.codeWithMe.model.RdPortDirectionType
import com.jetbrains.codeWithMe.model.RdPortId
import com.jetbrains.codeWithMe.model.RdPortType
import com.jetbrains.codeWithMe.model.RdSocketAddress
import com.jetbrains.codeWithMe.model.portForwardingModel
import com.jetbrains.rd.framework.RdTaskResult
import com.jetbrains.rd.util.threading.SynchronousScheduler
import io.github.safeuq.ideate.client.testing.FakeBackend
import java.net.InetAddress
import java.net.ServerSocket
import java.net.SocketTimeoutException
import java.util.UUID
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

/**
 * The backend's programs reach a port of this device only after the user's yes for exactly this
 * port on this connection (issue 607). The backend's side is as `BackendPortForwardingModelHost`
 * and `ServerSocketWrapper` do it.
 */
class ReverseForwardingTest {
  private val fakeBackend = FakeBackend()
  private val portForwarding = fakeBackend.connection.portForwarding
  private val events = LinkedBlockingQueue<RdConnectionEvent>()
  private val toListener = LinkedBlockingQueue<RdConnectionTraffic>()

  /** This device's program. */
  private val server = ServerSocket(0, 50, InetAddress.getLoopbackAddress())
  private val port = server.localPort

  @BeforeTest
  fun listen() {
    fakeBackend.backend { protocol ->
      val model = protocol.portForwardingModel
      model.connectionEvents.scheduler = SynchronousScheduler
      model.connectionEvents.advise(protocol.lifetime) {
        if (it is RdDestinationConnectionEvent) events += it
      }
      model.trafficToListener.scheduler = SynchronousScheduler
      model.trafficToListener.advise(protocol.lifetime) { toListener += it }
    }
  }

  @AfterTest
  fun close() {
    fakeBackend.close()
    server.close()
  }

  /** The backend's `isForwardingConfirmed`; its answer comes in the queue. */
  private fun ask(asked: Int): LinkedBlockingQueue<Boolean> {
    val answers = LinkedBlockingQueue<Boolean>()
    fakeBackend.backend { protocol ->
      protocol.portForwardingModel.askReverseForwardingConfirmation
        .start(protocol.lifetime, asked)
        .result
        .advise(protocol.lifetime) { answers += (it as RdTaskResult.Success).value }
    }
    fakeBackend.settle()
    return answers
  }

  private fun answer(allowed: Boolean) = portForwarding.questions.value.first().answer(allowed)

  private fun allow(asked: Int) {
    val answers = ask(asked)
    answer(true)
    assertEquals(true, answers.poll(5, TimeUnit.SECONDS))
  }

  private fun forward(
    forwarded: Int,
    portId: RdPortId = RdPortId(forwarded, UUID.randomUUID()),
    listener: String = "127.0.0.1",
  ) = portId.also {
    fakeBackend.backend { protocol ->
      protocol.portForwardingModel.ports[portId] =
        RdForwardedPortDescriptor(
          portId,
          RdPortType.TCP,
          RdPortDirectionType.REVERSED,
          forwarded,
          PortStrategy.REASSIGN_WHEN_BUSY,
          emptyList(),
          RdSocketAddress(listener, 0),
        )
    }
    assertIs<RdPortDestinationAttached>(events.poll(5, TimeUnit.SECONDS))
  }

  /** A program on the backend connects to the forwarded port. */
  private fun open(portId: RdPortId, clientPort: Int = 1): RdConnectionKey {
    val key = RdConnectionKey(portId, UUID.randomUUID().toString())
    fakeBackend.backend { protocol ->
      protocol.portForwardingModel.connectionEvents.fire(RdConnectionOpened(clientPort, key))
    }
    return key
  }

  private fun assertRefused(portId: RdPortId) {
    val key = open(portId)
    assertEquals(key, assertIs<RdConnectionDestinationInputShutdown>(nextEvent()).key)
    assertEquals(key, assertIs<RdConnectionDestinationOutputShutdown>(nextEvent()).key)
    server.soTimeout = 200
    assertFailsWith<SocketTimeoutException> { server.accept() }
  }

  private fun assertReported(reason: RefusedPort.Reason) =
    assertEquals(listOf(RefusedPort(port, reason)), portForwarding.refusals.value)

  private fun nextEvent() = assertNotNull(events.poll(5, TimeUnit.SECONDS))

  /** Bug: https://github.com/safeuq/ideate-editor/issues/607 */
  @Test
  fun anAllowedPortCarriesBytesBothWays() {
    allow(port)
    val portId = forward(port)
    val key = open(portId)
    server.soTimeout = 5000
    server.accept().use { program ->
      assertTrue(program.inetAddress.isLoopbackAddress)
      assertEquals(key, assertIs<RdConnectionReady>(nextEvent()).key)
      fakeBackend.backend { protocol ->
        protocol.portForwardingModel.trafficToDestination.fire(
          RdConnectionTraffic(key, 0, "ping".toByteArray()),
        )
      }
      program.soTimeout = 5000
      assertEquals("ping", String(program.getInputStream().readNBytes(4)))
      program.getOutputStream().write("pong".toByteArray())
      val received = assertNotNull(toListener.poll(5, TimeUnit.SECONDS))
      assertEquals("pong", String(received.bytes))
      assertEquals(0, received.counter)
    }
    assertIs<RdConnectionDestinationInputShutdown>(nextEvent())
    assertIs<RdConnectionDestinationOutputShutdown>(nextEvent())
    assertEquals(emptyList(), portForwarding.refusals.value)
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/607
   *
   * The end of the forward ends its open connections and the yes.
   */
  @Test
  fun removingTheForwardEndsItsConnectionsAndTheYes() {
    allow(port)
    val portId = forward(port)
    open(portId)
    server.soTimeout = 5000
    server.accept().use { program ->
      nextEvent()
      fakeBackend.backend { it.portForwardingModel.ports.remove(portId) }
      program.soTimeout = 5000
      assertEquals(-1, program.getInputStream().read())
    }
    assertIs<RdConnectionDestinationInputShutdown>(nextEvent())
    assertIs<RdConnectionDestinationOutputShutdown>(nextEvent())
    assertRefused(forward(port))
    assertReported(RefusedPort.Reason.NOT_ASKED)
  }

  /** Bug: https://github.com/safeuq/ideate-editor/issues/607 */
  @Test
  fun aPortWithoutAQuestionIsRefusedAndSaysSo() {
    assertRefused(forward(port))
    assertReported(RefusedPort.Reason.NOT_ASKED)
  }

  /** Bug: https://github.com/safeuq/ideate-editor/issues/607 */
  @Test
  fun aYesIsForItsPortOnly() {
    allow(port + 1)
    assertRefused(forward(port))
    assertReported(RefusedPort.Reason.NOT_ASKED)
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/607
   *
   * The backend changes a forward the user allowed for another port to this one.
   */
  @Test
  fun aForwardWhosePortChangesNeedsANewYes() {
    allow(port + 1)
    val portId = forward(port + 1)
    forward(port, portId)
    assertRefused(portId)
    assertReported(RefusedPort.Reason.NOT_ASKED)
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/607
   *
   * After a no the port isn't forwarded, also if the backend sends it anyway, and the backend's
   * next question gets a no by itself until the user presses a button in the popup.
   */
  @Test
  fun aNoHoldsUntilTheUserAddsThePort() {
    val answers = ask(port)
    answer(false)
    assertEquals(false, answers.poll(5, TimeUnit.SECONDS))
    assertRefused(forward(port))
    assertReported(RefusedPort.Reason.DENIED_BEFORE)
    portForwarding.closeRefusals()

    assertEquals(false, ask(port).poll(5, TimeUnit.SECONDS))
    assertEquals(emptyList(), portForwarding.questions.value)
    // Told once per port and connection, however often the backend tries.
    assertEquals(emptyList(), portForwarding.refusals.value)

    portForwarding.userAsksForPorts()
    ask(port)
    assertEquals(listOf(port), portForwarding.questions.value.map { it.port })
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/607
   *
   * A click on Deny after Allow, before the dialog is gone, doesn't change the answer.
   */
  @Test
  fun onlyTheFirstAnswerCounts() {
    val answers = ask(port)
    val question = portForwarding.questions.value.first()
    question.answer(true)
    question.answer(false)
    assertEquals(true, answers.poll(5, TimeUnit.SECONDS))
    assertEquals(null, answers.poll(200, TimeUnit.MILLISECONDS))
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/607
   *
   * Nothing listens on the port: the backend's program gets the end of the connection.
   */
  @Test
  fun aPortNobodyListensOnEndsTheConnection() {
    server.close()
    allow(port)
    open(forward(port))
    assertIs<RdConnectionDestinationInputShutdown>(nextEvent())
    assertIs<RdConnectionDestinationOutputShutdown>(nextEvent())
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/607
   *
   * With the backend on this device its listener may be the forwarded port itself; each connection
   * would open the next one.
   */
  @Test
  fun aConnectionFromTheForwardItselfIsRefused() {
    allow(port)
    val portId = forward(port)
    val key = open(portId)
    server.soTimeout = 5000
    server.accept().use { program ->
      assertIs<RdConnectionReady>(nextEvent())
      val loop = open(portId, program.port)
      assertEquals(loop, assertIs<RdConnectionDestinationInputShutdown>(nextEvent()).key)
      assertEquals(loop, assertIs<RdConnectionDestinationOutputShutdown>(nextEvent()).key)
      fakeBackend.backend {
        it.portForwardingModel.connectionEvents.fire(RdConnectionClosed(key))
      }
      program.soTimeout = 5000
      assertEquals(-1, program.getInputStream().read())
    }
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/607
   *
   * A backend that tries again and again while the question is open gets one question.
   */
  @Test
  fun aRetryingBackendAsksOnce() {
    val first = ask(port)
    repeat(3) { assertEquals(false, ask(port).poll(5, TimeUnit.SECONDS)) }
    assertEquals(listOf(port), portForwarding.questions.value.map { it.port })
    answer(false)
    assertEquals(false, first.poll(5, TimeUnit.SECONDS))
    repeat(3) { assertEquals(false, ask(port).poll(5, TimeUnit.SECONDS)) }
    assertEquals(emptyList(), portForwarding.questions.value)
    assertReported(RefusedPort.Reason.DENIED_BEFORE)
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/607
   *
   * The no a second try gets while the question is open doesn't count: after the user's yes the
   * port is forwarded.
   */
  @Test
  fun aSecondTryDoesNotSpoilTheYes() {
    val first = ask(port)
    assertEquals(false, ask(port).poll(5, TimeUnit.SECONDS))
    answer(true)
    assertEquals(true, first.poll(5, TimeUnit.SECONDS))
    val key = open(forward(port))
    server.soTimeout = 5000
    server.accept().close()
    assertEquals(key, assertIs<RdConnectionReady>(nextEvent()).key)
    assertEquals(emptyList(), portForwarding.refusals.value)
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/607
   *
   * A question for another port waits until the first one is answered.
   */
  @Test
  fun anotherPortsQuestionWaits() {
    val first = ask(port)
    val second = ask(port + 1)
    assertEquals(listOf(port, port + 1), portForwarding.questions.value.map { it.port })
    answer(false)
    assertEquals(false, first.poll(5, TimeUnit.SECONDS))
    assertEquals(null, second.poll())
    answer(true)
    assertEquals(true, second.poll(5, TimeUnit.SECONDS))
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/607
   *
   * The backend would listen where others in its network reach this device's port, although the
   * user said yes to the backend's own programs.
   */
  @Test
  fun aListenerOthersCanReachIsRefused() {
    for (address in listOf("0.0.0.0", "::", "127.0.0.1.example.com", "192.0.2.1")) {
      allow(port)
      assertRefused(forward(port, listener = address))
    }
    assertReported(RefusedPort.Reason.NOT_LOOPBACK)
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/607
   *
   * Neither a yes nor a no goes over to the next connection, and no socket stays open.
   */
  @Test
  fun theEndOfTheConnectionEndsEverything() {
    ask(port + 1)
    answer(false)
    allow(port)
    open(forward(port))
    server.soTimeout = 5000
    server.accept().use { program ->
      nextEvent()
      fakeBackend.close()
      program.soTimeout = 5000
      assertEquals(-1, program.getInputStream().read())
    }
    val threads = Thread.getAllStackTraces().keys.map { it.name }
    assertEquals(
      emptyList(),
      threads.filter { it.startsWith("Port forwarding: Connection: $port") },
    )

    ReverseForwardingTest().run {
      listen()
      try {
        ask(this@ReverseForwardingTest.port + 1)
        assertEquals(1, portForwarding.questions.value.size)
        assertRefused(forward(this@ReverseForwardingTest.port))
      } finally {
        close()
      }
    }
  }

  /** Bug: https://github.com/safeuq/ideate-editor/issues/607 */
  @Test
  fun theEndOfTheConnectionTakesTheQuestionAway() {
    ask(port)
    assertEquals(1, portForwarding.questions.value.size)
    fakeBackend.close()
    val deadline = System.currentTimeMillis() + 5_000
    while (
      portForwarding.questions.value.isNotEmpty() && System.currentTimeMillis() < deadline
    ) Thread.sleep(10)
    assertEquals(emptyList(), portForwarding.questions.value)
  }
}
