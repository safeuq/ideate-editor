package io.github.safeuq.ideate.client.session

import com.jetbrains.codeWithMe.model.PortForwardingModel
import com.jetbrains.codeWithMe.model.PortStrategy
import com.jetbrains.codeWithMe.model.RdConnectionAcceptedSocketInputShutdown
import com.jetbrains.codeWithMe.model.RdConnectionAcceptedSocketOutputShutdown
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
import com.jetbrains.codeWithMe.model.RdPortState
import com.jetbrains.codeWithMe.model.RdPortStateFailed
import com.jetbrains.codeWithMe.model.RdPortStateListening
import com.jetbrains.codeWithMe.model.RdSocketAddress
import com.jetbrains.rd.util.lifetime.Lifetime
import com.jetbrains.rd.util.lifetime.LifetimeDefinition
import com.jetbrains.rd.util.lifetime.isAlive
import com.jetbrains.rd.util.reactive.IViewableMap
import com.jetbrains.rd.util.reactive.adviseOn
import com.jetbrains.rd.util.threading.SingleThreadScheduler
import com.jetbrains.rd.util.threading.SynchronousScheduler
import java.io.IOException
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.net.Socket
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import kotlin.concurrent.thread

/**
 * JetBrains Client's `ThinClientPortForwardingManager.bindModel` (intellij.platform.frontend.split,
 * com.jetbrains.thinclient.portForwarding) with the dispatch of its
 * `PortForwardingConnectionRouter`: the ports the backend forwards to this machine
 * (`PortForwardingModel`, a root ext of the protocol). For each `DIRECT` port the client listens on
 * 127.0.0.1 ([ServerSocketWrapper]) and carries every connection's bytes through the model. The
 * backend forwards its IJent port this way (docs/plans/ijent.md, step 1): `ports` Add
 * `{NON_USER_TCP, DIRECT, 64019}` → listening on 64023.
 */
internal class ThinClientPortForwardingManager(private val log: (String) -> Unit) {
  private val directPorts = ConcurrentHashMap<RdPortId, ServerSocketWrapper>()

  /** The client port listening for the backend's port [hostPort], or null if there is none yet. */
  fun getPortMapping(hostPort: Int): Int? =
    directPorts.values
      .firstOrNull { it.descriptor.portNumber == hostPort }
      ?.let { (it.currentState as? RdPortStateListening)?.socketAddress?.port }

  fun bindModel(lifetime: Lifetime, model: PortForwardingModel) {
    val scheduler = SingleThreadScheduler(lifetime, "port forwarding")
    // As the router: events and traffic are handed on from the wire's thread to each port's own
    // thread, in the order they came.
    model.connectionEvents.scheduler = SynchronousScheduler
    model.connectionEvents.advise(lifetime) { event -> dispatchEvent(event) }
    model.trafficToListener.scheduler = SynchronousScheduler
    model.trafficToListener.advise(lifetime) { traffic ->
      directPorts[traffic.key.portId]?.enqueue { it.handleTraffic(traffic) }
    }
    val portLifetimes = HashMap<RdPortId, LifetimeDefinition>()
    model.ports.adviseOn(lifetime, scheduler) { event ->
      portLifetimes.remove(event.key)?.terminate()
      if (event is IViewableMap.Event.Remove) return@adviseOn
      val portLifetime = lifetime.createNested()
      portLifetimes[event.key] = portLifetime
      startForwarding(portLifetime, model, event.newValueOpt!!)
    }
  }

  private fun dispatchEvent(event: RdConnectionEvent) {
    // A fired signal reaches this side's own advisers too: only the destination's events are ours.
    if (event !is RdDestinationConnectionEvent) return
    directPorts[event.key.portId]?.enqueue { it.handleEvent(event) }
  }

  private fun startForwarding(
    portLifetime: Lifetime,
    model: PortForwardingModel,
    descriptor: RdForwardedPortDescriptor,
  ) {
    if (descriptor.directionType != RdPortDirectionType.DIRECT) {
      // shortcut: reverse forwarding (`SocketWrapperForPort`) is not built; build it when a
      // backend feature Ideate uses needs a port of this machine.
      return log("Port forwarding: reverse port ${descriptor.portNumber} is not supported")
    }
    log(
      "Port Forwarding. Received new direct forwarding request for address: <${descriptor.desiredSocketAddress}>",
    )
    val portId = descriptor.portId
    val wrapper =
      ServerSocketWrapper(portLifetime, descriptor, model, log) { state ->
        portLifetime.executeIfAlive { model.frontendPortStates[portId] = state }
      }
    directPorts[portId] = wrapper
    portLifetime.onTermination {
      directPorts.remove(portId, wrapper)
      model.frontendPortStates.remove(portId)
    }
    thread(isDaemon = true, name = "port forwarding start ${descriptor.portNumber}") {
      try {
        wrapper.start()
      } catch (failure: Throwable) {
        val message =
          "Failed to process direct port forwarding on frontend. Failed with messages: ${failure.message}"
        log(message)
        portLifetime.executeIfAlive {
          model.frontendPortStates[portId] = RdPortStateFailed(message)
        }
      }
    }
  }
}

/**
 * JetBrains Client's `ServerSocketWrapper` (intellij.platform.split,
 * com.jetbrains.rd.platform.codeWithMe.portForwarding.socket) with the listener's half of its
 * `PortForwardingConnectionRouter.PortChannel`: one forwarded port. Each accepted socket becomes a
 * connection `{portId, uuid}`: `RdConnectionOpened`, then after the backend's `RdConnectionReady`
 * its bytes go out as numbered `trafficToDestination` chunks, and `trafficToListener` chunks are
 * written back to it.
 */
internal class ServerSocketWrapper(
  private val lifetime: Lifetime,
  val descriptor: RdForwardedPortDescriptor,
  private val model: PortForwardingModel,
  private val log: (String) -> Unit,
  private val stateSink: (RdPortState) -> Unit,
) {
  /** The port's own thread, as the router's per-port `SingleThreadScheduler`. */
  private val scheduler =
    SingleThreadScheduler(
      lifetime,
      "Scheduler for port forwarding ${descriptor.portId.hostPortNumber}",
    )
  private val connections = ConcurrentHashMap<String, Connection>()

  /**
   * Connections not yet ready, by id: their client port, to announce again on a new destination.
   */
  private val pendingOpenedConnections = ConcurrentHashMap<String, Int>()

  @Volatile
  var currentState: RdPortState? = null
    private set

  fun enqueue(action: (ServerSocketWrapper) -> Unit) = scheduler.queue { action(this) }

  fun start() {
    val socket = createListeningSocket()
    if (!lifetime.onTerminationIfAlive { socket.close() }) return socket.close()
    log("Started port forwarding session: ${readable(currentState)} -> ${descriptor.portNumber}")
    thread(isDaemon = true, name = "PortForwarder: -> ${descriptor.portNumber}") {
      while (lifetime.isAlive) {
        // close() on the lifetime's end ends accept() with a SocketException.
        val clientSocket =
          try {
            socket.accept()
          } catch (closed: IOException) {
            break
          }
        monitorOneConnection(clientSocket)
      }
      socket.close()
      log("Ended port forwarding: ${readable(currentState)} -> ${descriptor.portNumber}")
    }
  }

  private fun createListeningSocket(): ServerSocket {
    val desired =
      descriptor.desiredSocketAddress ?: RdSocketAddress("127.0.0.1", descriptor.portNumber)
    val address = loopbackAddress(desired.networkInterface)
    if (address == null) {
      val reason = "Ideate listens only on this device, not on ${desired.networkInterface}"
      setState(RdPortStateFailed(reason))
      throw IOException(reason)
    }
    val socket = ServerSocket().apply { reuseAddress = true }
    val listening =
      try {
        socket.bind(InetSocketAddress(address, desired.port), 1000)
        desired
      } catch (busy: IOException) {
        if (descriptor.portStrategy != PortStrategy.REASSIGN_WHEN_BUSY) {
          setState(RdPortStateFailed(busy.message))
          throw busy
        }
        try {
          socket.bind(InetSocketAddress(address, 0), 1000)
        } catch (retry: IOException) {
          setState(RdPortStateFailed(retry.message))
          throw retry
        }
        RdSocketAddress(desired.networkInterface, socket.localPort)
      }
    setState(RdPortStateListening(listening))
    return socket
  }

  private fun setState(state: RdPortState) {
    currentState = state
    stateSink(state)
  }

  private fun monitorOneConnection(clientSocket: Socket) {
    val connectionId = UUID.randomUUID().toString()
    val connectionLifetime = lifetime.createNested()
    val registered = connectionLifetime.onTerminationIfAlive {
      pendingOpenedConnections.remove(connectionId)
      connections.remove(connectionId)
      runCatching { clientSocket.close() }
      model.connectionEvents.fire(RdConnectionClosed(key(connectionId)))
    }
    if (!registered) return clientSocket.close()
    connections[connectionId] = Connection(connectionId, clientSocket, connectionLifetime)
    pendingOpenedConnections[connectionId] = clientSocket.port
    model.connectionEvents.fire(RdConnectionOpened(clientSocket.port, key(connectionId)))
  }

  /** On the port's thread: a destination event for one of its connections. */
  fun handleEvent(event: RdConnectionEvent) {
    if (event is RdPortDestinationAttached) {
      // A new destination has not seen the connections opened before it: announce them again.
      pendingOpenedConnections.forEach { (connectionId, clientPort) ->
        model.connectionEvents.fire(RdConnectionOpened(clientPort, key(connectionId)))
      }
      return
    }
    val connection = connections[event.key.connectionId] ?: return
    when (event) {
      is RdConnectionReady -> {
        pendingOpenedConnections.remove(connection.id)
        connection.startPump()
      }
      is RdConnectionDestinationInputShutdown -> connection.peerInputShutdown()
      is RdConnectionDestinationOutputShutdown -> connection.peerOutputShutdown()
      else -> Unit
    }
  }

  /** On the port's thread: bytes from the destination for one of its connections. */
  fun handleTraffic(traffic: RdConnectionTraffic) {
    val connection = connections[traffic.key.connectionId] ?: return
    try {
      connection.socket.getOutputStream().write(traffic.bytes)
    } catch (failure: IOException) {
      log("Failed to write to client socket. exiting connection, id: ${connection.id}")
      connection.lifetime.terminate()
    }
  }

  private fun key(connectionId: String) = RdConnectionKey(descriptor.portId, connectionId)

  private inner class Connection(
    val id: String,
    val socket: Socket,
    val lifetime: LifetimeDefinition,
  ) {
    /** `createWritingThread`: the accepted socket's bytes to the destination, until its end. */
    fun startPump() =
      thread(isDaemon = true, name = "Port Forwarding connection thread, id: $id") {
        var counter = 0
        val bytes = ByteArray(4096)
        while (lifetime.isAlive) {
          val read =
            try {
              socket.getInputStream().read(bytes)
            } catch (closed: IOException) {
              -1
            }
          if (read <= 0) break
          model.trafficToDestination.fire(
            RdConnectionTraffic(key(id), counter++, bytes.copyOf(read)),
          )
        }
        model.connectionEvents.fire(RdConnectionAcceptedSocketInputShutdown(key(id)))
        if (socket.isClosed)
          model.connectionEvents.fire(RdConnectionAcceptedSocketOutputShutdown(key(id)))
      }

    /** The destination will read no more: nothing more is written to the socket. */
    fun peerInputShutdown() {
      runCatching { socket.shutdownOutput() }
      if (socket.isInputShutdown || socket.isClosed) lifetime.terminate()
    }

    /** The destination will write no more: the socket's reading side ends. */
    fun peerOutputShutdown() {
      runCatching { socket.shutdownInput() }
      if (socket.isOutputShutdown || socket.isClosed) lifetime.terminate()
    }
  }

  private companion object {
    /**
     * The address to listen on for the backend's [networkInterface], null when others could reach
     * it (Deviation D51, docs/deviations.md). The text is compared, never looked up: a name could
     * resolve to any address. `localhost` is the loopback address itself, for the same reason.
     */
    fun loopbackAddress(networkInterface: String): InetAddress? =
      when (networkInterface) {
        "127.0.0.1",
        "::1" -> InetAddress.getByName(networkInterface)
        "localhost" -> InetAddress.getLoopbackAddress()
        else -> null
      }

    /** `PortForwardingUtilsKt.readable`, e.g. `LISTENING - 127.0.0.1:64023`. */
    fun readable(state: RdPortState?) =
      when (state) {
        is RdPortStateListening ->
          "LISTENING - ${state.socketAddress.networkInterface}:${state.socketAddress.port}"
        is RdPortStateFailed -> "FAILED - ${state.failedReason}"
        else -> "NOT INITIALIZED"
      }
  }
}
