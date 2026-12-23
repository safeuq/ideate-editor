package io.github.safeuq.ideate.client.session

import com.jetbrains.codeWithMe.model.PortStrategy
import com.jetbrains.codeWithMe.model.RdConnectionDestinationInputShutdown
import com.jetbrains.codeWithMe.model.RdConnectionDestinationOutputShutdown
import com.jetbrains.codeWithMe.model.RdConnectionEvent
import com.jetbrains.codeWithMe.model.RdConnectionOpened
import com.jetbrains.codeWithMe.model.RdConnectionReady
import com.jetbrains.codeWithMe.model.RdConnectionTraffic
import com.jetbrains.codeWithMe.model.RdForwardedPortDescriptor
import com.jetbrains.codeWithMe.model.RdPortDirectionType
import com.jetbrains.codeWithMe.model.RdPortId
import com.jetbrains.codeWithMe.model.RdPortStateFailed
import com.jetbrains.codeWithMe.model.RdPortStateListening
import com.jetbrains.codeWithMe.model.RdPortType
import com.jetbrains.codeWithMe.model.RdSocketAddress
import com.jetbrains.codeWithMe.model.portForwardingModel
import com.jetbrains.rd.util.reactive.adviseOn
import com.jetbrains.rd.util.threading.SynchronousScheduler
import io.github.safeuq.ideate.client.testing.FakeBackend
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import java.util.UUID
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals
import kotlin.test.assertNotNull

/**
 * The client side of the backend's port forwarding, as JetBrains Client's
 * ThinClientPortForwardingManager and ServerSocketWrapper (docs/plans/ijent.md, step 1).
 */
class PortForwardingTest {
  private val fakeBackend = FakeBackend()

  @AfterTest fun closeBackend() = fakeBackend.close()

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/492
   *
   * The backend forwards its IJent port as `{NON_USER_TCP, DIRECT, REASSIGN_WHEN_BUSY}`. With the
   * backend on this machine that port is taken, so the client listens on another one, reports it in
   * `frontendPortStates`, and carries a connection's bytes both ways in the order the live run
   * showed: Opened, Ready, traffic, shutdown.
   */
  @Test
  fun aForwardedPortCarriesBytesBothWays() {
    val busy = ServerSocket(0, 50, InetAddress.getLoopbackAddress())
    val portId = RdPortId(busy.localPort, UUID.randomUUID())
    val states = LinkedBlockingQueue<Any>()
    val events = LinkedBlockingQueue<RdConnectionEvent>()
    val toDestination = LinkedBlockingQueue<RdConnectionTraffic>()
    fakeBackend.backend { protocol ->
      val model = protocol.portForwardingModel
      model.frontendPortStates.adviseOn(protocol.lifetime, SynchronousScheduler) { event ->
        event.newValueOpt?.let { states += it }
      }
      model.connectionEvents.scheduler = SynchronousScheduler
      model.connectionEvents.advise(protocol.lifetime) { events += it }
      model.trafficToDestination.scheduler = SynchronousScheduler
      model.trafficToDestination.advise(protocol.lifetime) { toDestination += it }
      model.ports[portId] =
        RdForwardedPortDescriptor(
          portId,
          RdPortType.NON_USER_TCP,
          RdPortDirectionType.DIRECT,
          busy.localPort,
          PortStrategy.REASSIGN_WHEN_BUSY,
          emptyList(),
          RdSocketAddress("127.0.0.1", busy.localPort),
        )
    }

    val listening = assertNotNull(states.poll(5, TimeUnit.SECONDS) as? RdPortStateListening)
    assertNotEquals(busy.localPort, listening.socketAddress.port)
    Socket(InetAddress.getLoopbackAddress(), listening.socketAddress.port).use { socket ->
      val opened = assertNotNull(events.poll(5, TimeUnit.SECONDS) as? RdConnectionOpened)
      assertEquals(socket.localPort, opened.clientInitiatedPortNumber)
      val key = opened.key
      fakeBackend.backend { protocol ->
        protocol.portForwardingModel.connectionEvents.fire(RdConnectionReady(key))
      }

      socket.getOutputStream().write("ping".toByteArray())
      val sent = assertNotNull(toDestination.poll(5, TimeUnit.SECONDS))
      assertEquals(key, sent.key)
      assertEquals(0, sent.counter)
      assertEquals("ping", String(sent.bytes))

      fakeBackend.backend { protocol ->
        val model = protocol.portForwardingModel
        model.trafficToListener.fire(RdConnectionTraffic(key, 0, "pong".toByteArray()))
        // As SocketWrapperForPort when its socket ends.
        model.connectionEvents.fire(RdConnectionDestinationInputShutdown(key))
        model.connectionEvents.fire(RdConnectionDestinationOutputShutdown(key))
      }
      socket.soTimeout = 5000
      assertEquals("pong", String(socket.getInputStream().readBytes()))
    }
    busy.close()
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/618
   *
   * Others could reach a port that listens on `0.0.0.0` or on a name, which may be any address. The
   * client opens none, also not another port in its place, and says why (docs/deviations.md D51).
   */
  @Test
  fun anAddressOthersCanReachIsRefused() {
    for (address in listOf("0.0.0.0", "::", "", "192.0.2.1", "localhost.example.com")) {
      val failed = assertNotNull(stateOf(address) as? RdPortStateFailed, address)
      assertContains(failed.failedReason.orEmpty(), "only on this device, not on $address")
    }
  }

  /** Bug: https://github.com/safeuq/ideate-editor/issues/618 */
  @Test
  fun thisDevicesOwnAddressesAreServed() {
    for (address in listOf("127.0.0.1", "::1", "localhost")) {
      val listening = assertNotNull(stateOf(address) as? RdPortStateListening, address)
      val loopback = if (address == "::1") address else "127.0.0.1"
      Socket(loopback, listening.socketAddress.port).close()
    }
  }

  /** The client's state for a forward the backend asks for at [networkInterface]. */
  private fun stateOf(networkInterface: String): Any? {
    val freePort = ServerSocket(0).use { it.localPort }
    val portId = RdPortId(FORWARDED_PORT, UUID.randomUUID())
    val states = LinkedBlockingQueue<Any>()
    fakeBackend.backend { protocol ->
      val model = protocol.portForwardingModel
      model.frontendPortStates.adviseOn(protocol.lifetime, SynchronousScheduler) { event ->
        if (event.key == portId) event.newValueOpt?.let { states += it }
      }
      model.ports[portId] =
        RdForwardedPortDescriptor(
          portId,
          RdPortType.NON_USER_TCP,
          RdPortDirectionType.DIRECT,
          FORWARDED_PORT,
          PortStrategy.REASSIGN_WHEN_BUSY,
          emptyList(),
          RdSocketAddress(networkInterface, freePort),
        )
    }
    return states.poll(5, TimeUnit.SECONDS)
  }

  private companion object {
    /** The backend's port; nothing connects to it here. */
    const val FORWARDED_PORT = 3000
  }
}
