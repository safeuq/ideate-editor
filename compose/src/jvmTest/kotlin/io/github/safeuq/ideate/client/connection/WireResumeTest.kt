package io.github.safeuq.ideate.client.connection

import com.jetbrains.rd.framework.FrameworkMarshallers
import com.jetbrains.rd.framework.IdKind
import com.jetbrains.rd.framework.Identities
import com.jetbrains.rd.framework.Protocol
import com.jetbrains.rd.framework.RdId
import com.jetbrains.rd.framework.Serializers
import com.jetbrains.rd.framework.UnsafeBuffer
import com.jetbrains.rd.framework.base.static
import com.jetbrains.rd.framework.impl.RdSignal
import com.jetbrains.rd.util.lifetime.LifetimeDefinition
import com.jetbrains.rd.util.threading.SingleThreadScheduler
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import java.nio.ByteBuffer
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.atomic.AtomicInteger
import kotlin.concurrent.thread
import kotlin.random.Random
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * A [SplitWire] keeps its frames over a dropped connection (issue 516), against a host on a real
 * local socket whose bytes go through a relay that can cut them anywhere.
 */
class WireResumeTest {
  private val host = FakeHost()
  private val closedWith = CopyOnWriteArrayList<Throwable?>()
  private lateinit var wire: SplitWire
  private val lifetime = LifetimeDefinition()
  private val scheduler = SingleThreadScheduler(lifetime, "wire-resume-test")

  /** What the host sends, as an rd signal delivers it. */
  private val hostSignal = RdSignal(FrameworkMarshallers.Int)
  private val hostSent = CopyOnWriteArrayList<Int>()

  @AfterTest
  fun stop() {
    wire.close()
    host.close()
    lifetime.terminate()
  }

  private fun start(limit: Long = Long.MAX_VALUE) {
    wire =
      SplitWire(
        host.connect(received = null),
        unconfirmedLimitBytes = limit,
        retryMillis = 5,
        resume = host::connect,
        onClosed = closedWith::add,
      )
    val protocol =
      Protocol("Test", Serializers(), Identities(IdKind.Client), scheduler, wire, lifetime)
    scheduler.queue {
      hostSignal.static(HOST_SIGNAL).preBind(lifetime, protocol, "hostSignal")
      hostSignal.bind()
      hostSignal.advise(lifetime) { hostSent += it }
    }
    scheduler.flush()
    wire.start()
  }

  private fun send(number: Int, size: Int = 8) =
    wire.send(RdId(CLIENT_ID)) { buffer ->
      buffer.writeInt(number)
      repeat((size - 4) / 4) { buffer.writeInt(Random.nextInt()) }
    }

  private fun waitFor(what: String, condition: () -> Boolean) {
    val deadline = System.nanoTime() + 10_000_000_000
    while (!condition()) {
      check(System.nanoTime() < deadline) { "Not within 10 s: $what (closed with $closedWith)" }
      Thread.sleep(2)
    }
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/516
   *
   * The relay cuts after a random number of bytes, again and again: at the start of the handshake,
   * inside a frame, between a frame and its confirmation. Every frame still arrives once and in
   * order.
   */
  @Test
  fun noFrameIsLostOrDoubledWhereverTheConnectionIsCut() {
    val random = Random(516)
    host.cutAfter = { random.nextInt(300, 6_000) }
    start()
    val count = 400
    for (number in 1..count) {
      send(number, size = random.nextInt(2, 60) * 4)
      if (number % 7 == 0) Thread.sleep(1)
    }
    host.cutAfter = { Int.MAX_VALUE }
    waitFor("frame $count at the host, has ${host.got.size}") { host.got.size >= count }
    assertEquals((1..count).toList(), host.got.toList())
    assertTrue(host.connections.get() > 5, "only ${host.connections.get()} connections")
    assertEquals(emptyList(), closedWith.toList())
  }

  /** Bug: https://github.com/safeuq/ideate-editor/issues/516 */
  @Test
  fun theHostsFramesArriveOnceOverADrop() {
    start()
    (1..5).forEach(host::send)
    waitFor("5 frames") { hostSent.size == 5 }
    // The host sends the ones that arrived again too.
    host.resendsAll = true
    host.cut()
    waitFor("the second connection") { host.connections.get() == 2 }
    (6..8).forEach(host::send)
    waitFor("8 frames") { hostSent.size >= 8 }
    assertEquals((1..8).toList(), hostSent.toList())
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/516
   *
   * The backend has no wire for us any more: one closed session, no more tries, so the caller can
   * connect from the start.
   */
  @Test
  fun aBackendWithoutOurWireEndsIt() {
    start()
    send(1)
    waitFor("frame 1") { host.got.size == 1 }
    host.forgetWire()
    host.cut()
    waitFor("the end") { closedWith.isNotEmpty() }
    Thread.sleep(50)
    assertEquals(listOf("The backend no longer has our wire"), closedWith.map { it?.message })
    assertEquals(2, host.connections.get())
  }

  /** Bug: https://github.com/safeuq/ideate-editor/issues/516 */
  @Test
  fun aBackendThatMissesAConfirmedFrameEndsTheWire() {
    start()
    (1..3).forEach { send(it) }
    waitFor("3 frames") { host.got.size == 3 }
    host.send(1) // confirms our 3 frames
    waitFor("the host's frame") { hostSent.size == 1 }
    host.pretendReceived = 1
    host.cut()
    waitFor("the end") { closedWith.isNotEmpty() }
    assertTrue(closedWith.single() is WireMismatchException, "$closedWith")
  }

  /** Bug: https://github.com/safeuq/ideate-editor/issues/516 */
  @Test
  fun tooMuchWaitingForTheBackendEndsTheWire() {
    start(limit = 1_000)
    host.refuse = true
    host.cut()
    waitFor("the drop") { !wire.connected.value }
    repeat(3) { send(it, size = 200) }
    assertEquals(emptyList(), closedWith.toList())
    repeat(3) { send(it, size = 200) }
    assertEquals(1, closedWith.size)
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/516
   *
   * Another client took the backend over: that is no drop, nothing is resumed.
   */
  @Test
  fun aWireTheBackendEndsIsNotResumed() {
    start()
    host.terminateWire()
    waitFor("the end") { closedWith.isNotEmpty() }
    Thread.sleep(50)
    assertEquals(listOf("Backend terminated the wire"), closedWith.map { it?.message })
    assertEquals(1, host.connections.get())
  }

  /** Bug: https://github.com/safeuq/ideate-editor/issues/516 */
  @Test
  fun anIntendedEndTellsTheBackendAndIsNotResumed() {
    start()
    wire.terminate()
    waitFor("the backend's end") { host.terminated }
    Thread.sleep(50)
    assertEquals(listOf<Throwable?>(null), closedWith.toList())
    assertEquals(1, host.connections.get())
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/516
   *
   * Quit, Back or Close and Stop while the connection is down ends the tries.
   */
  @Test
  fun anEndDuringTheDropStopsTheTries() {
    start()
    host.refuse = true
    host.cut()
    waitFor("some tries") { host.refused.get() > 2 }
    wire.terminate()
    Thread.sleep(30)
    val tries = host.refused.get()
    Thread.sleep(50)
    assertEquals(tries, host.refused.get())
    assertEquals(listOf<Throwable?>(null), closedWith.toList())
  }
}

private const val CLIENT_ID = 1_000L
private const val HOST_SIGNAL = 200
private const val NO_CONTEXTS: Short = 0

/** The backend's side of the wire, written from docs/split-protocol.md, not with our processor. */
private class FakeHost {
  private val server = ServerSocket(0, 50, InetAddress.getLoopbackAddress())
  val connections = AtomicInteger()
  val refused = AtomicInteger()
  /** The first int of each message frame that came in, duplicates dropped by number. */
  val got = CopyOnWriteArrayList<Int>()
  @Volatile var cutAfter: () -> Int = { Int.MAX_VALUE }
  @Volatile var refuse = false
  @Volatile var resendsAll = false
  @Volatile var pretendReceived: Int? = null
  @Volatile var terminated = false
  @Volatile private var hasWire = false
  private var received = 0
  private var readByClient = 0
  private val sent = mutableListOf<Int>()
  private var frames: FrameChannel? = null
  private var current: Socket? = null

  init {
    thread(isDaemon = true) {
      while (true) {
        val socket = runCatching { server.accept() }.getOrNull() ?: return@thread
        runCatching { serve(socket) }
        runCatching { socket.close() }
      }
    }
  }

  fun connect(received: Int?): Connection {
    if (refuse) {
      refused.incrementAndGet()
      throw IOException("refused")
    }
    val socket = CuttingSocket(server.localPort, cutAfter())
    return Connection.overSocket(socket, connections.get(), received) {}
  }

  private fun serve(socket: Socket) {
    val channel = FrameChannel(socket.inputStream, socket.outputStream)
    fun system() = channel.read() as Frame.System
    check(system().status == WireStatus.TRANSPORT_INDEX)
    channel.writeSystem(WireStatus.TRANSPORT_ACCEPTANCE, byteArrayOf(1))
    val exists = system().data.single() == 1.toByte()
    channel.writeSystem(WireStatus.WIRE_EXIST, byteArrayOf(if (hasWire) 1 else 0))
    connections.incrementAndGet()
    if (!exists || !hasWire)
      synchronized(this) {
        received = 0
        sent.clear()
      }
    channel.writeSystem(WireStatus.ACCEPTED)
    check(system().status == WireStatus.ACCEPTED)
    hasWire = true
    val confirmed = pretendReceived ?: received
    channel.writeSystem(
      WireStatus.CURRENT_CONFIRMED_FRAME_ACK,
      ByteBuffer.allocate(4).putInt(confirmed).array(),
    )
    val clientHas = ByteBuffer.wrap(system().data).getInt()
    synchronized(this) {
      current = socket
      for (number in (if (resendsAll) 1 else clientHas + 1)..sent.size) write(channel, number)
      frames = channel
    }
    try {
      while (true) {
        when (val frame = channel.read()) {
          is Frame.Ping -> Unit
          is Frame.System -> terminated = frame.status == WireStatus.FORCE_TERMINATE_WIRE
          is Frame.Message -> {
            if (frame.sequence <= received) continue
            check(frame.sequence == received + 1) { "gap: $frame after $received" }
            received = frame.sequence
            val buffer = UnsafeBuffer(frame.payload)
            val id = RdId.read(buffer)
            check(buffer.readShort() == NO_CONTEXTS)
            // The protocol sends frames of its own too.
            if (id == RdId(CLIENT_ID)) got += buffer.readInt()
          }
        }
      }
    } finally {
      synchronized(this) { frames = null }
    }
  }

  private fun write(channel: FrameChannel, number: Int) =
    UnsafeBuffer(ByteArray(64)).use { buffer ->
      RdId(HOST_SIGNAL.toLong()).write(buffer)
      buffer.writeShort(NO_CONTEXTS)
      buffer.writeInt(sent[number - 1])
      channel.writeMessage(number, received, buffer.getArray(), buffer.position)
    }

  @Synchronized
  fun send(value: Int) {
    sent += value
    frames?.let { runCatching { write(it, sent.size) } }
  }

  fun terminateWire() {
    while (frames == null) Thread.sleep(1)
    frames!!.writeSystem(WireStatus.FORCE_TERMINATE_WIRE, ByteArray(4))
  }

  fun forgetWire() {
    hasWire = false
  }

  fun cut() {
    while (current == null) Thread.sleep(1)
    current?.close()
  }

  fun close() = server.close()
}

/** A socket that closes itself after [limit] more bytes in either direction, mid-frame or not. */
private class CuttingSocket(port: Int, private val limit: Int) :
  Socket(InetAddress.getLoopbackAddress(), port) {
  private val passed = AtomicInteger()

  private fun pass(count: Int): Int {
    val left = limit - passed.getAndAdd(count)
    if (left < count)
      thread(isDaemon = true) {
        Thread.sleep(1)
        close()
      }
    return left.coerceIn(0, count)
  }

  override fun getOutputStream(): OutputStream {
    val out = super.getOutputStream()
    return object : OutputStream() {
      override fun write(b: Int) = write(byteArrayOf(b.toByte()), 0, 1)

      override fun write(b: ByteArray, off: Int, len: Int) {
        val allowed = pass(len)
        out.write(b, off, allowed)
        if (allowed < len) throw IOException("cut")
      }

      override fun flush() = out.flush()
    }
  }

  override fun getInputStream(): InputStream {
    val input = super.getInputStream()
    return object : InputStream() {
      override fun read(): Int = throw UnsupportedOperationException()

      override fun read(b: ByteArray, off: Int, len: Int): Int {
        val count = input.read(b, off, len)
        if (count <= 0) return count
        val allowed = pass(count)
        if (allowed == 0) throw IOException("cut")
        return allowed
      }
    }
  }
}
