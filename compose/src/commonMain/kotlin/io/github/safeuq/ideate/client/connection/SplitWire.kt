package io.github.safeuq.ideate.client.connection

import com.jetbrains.rd.framework.AbstractBuffer
import com.jetbrains.rd.framework.RdId
import com.jetbrains.rd.framework.UnsafeBuffer
import com.jetbrains.rd.framework.base.WireBase
import java.io.IOException
import java.net.SocketTimeoutException
import java.nio.ByteBuffer
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlin.concurrent.thread

/**
 * rd wire over an accepted [Connection]: each rd message travels in one message frame `seq ||
 * lastReceivedSeq || RdId || message context || body` (docs/split-protocol.md, "Where rd starts").
 *
 * When the connection drops, the wire stays and gets a new one, as
 * `SecureWireOverStreamTransport.replaceTransport`: the models live on, and what the backend didn't
 * get is sent again (docs/plans/ijent.md, issue 516). Only when that can't work does the wire end
 * ([onClosed]), and the caller connects from the start.
 */
class SplitWire(
  @Volatile private var connection: Connection,
  /**
   * False while the app is in the background: nothing is checked then. The phone may freeze the app
   * for minutes, which looks like a silent backend, and nobody is looking at the screen anyway.
   */
  private val inForeground: () -> Boolean = { true },
  /** The most bytes kept for the backend while there is no connection; beyond it the wire ends. */
  private val unconfirmedLimitBytes: Long = UNCONFIRMED_LIMIT_BYTES,
  private val retryMillis: Long = RETRY_INTERVAL_MILLIS,
  /**
   * Opens a new connection for this wire, given the number of the last frame that came in: an
   * [IOException] means try again later, anything else that the wire can't be resumed.
   */
  private val resume: (received: Int) -> Connection,
  private val onClosed: (Throwable?) -> Unit,
) : WireBase() {
  private val messages = ServiceMessageProcessor()

  /** Counted down when the wire is closed, which also ends the wait for the next try. */
  private val closing = CountDownLatch(1)
  private val closed
    get() = closing.count == 0L

  /** When something last came in, or the app was last seen in the background. */
  @Volatile private var lastActivityMillis = System.currentTimeMillis()

  /**
   * Starts the reader and ping threads. Call once the rd protocol exists (it starts message
   * delivery itself).
   */
  fun start() {
    use(connection)
    thread(name = "split-wire-reader", isDaemon = true) {
      while (!closed) {
        val failure = runCatching { readFrames() }.exceptionOrNull() ?: continue
        // An IOException is the connection's; anything else (the backend ended the wire, a lost
        // frame) can't be resumed.
        if (failure is IOException) reconnect() else close(failure)
      }
    }
    thread(name = "split-wire-pings", isDaemon = true) {
      while (!closed) {
        val current = connection
        // The reader then sees the closed connection.
        if (connected.value)
          runCatching { current.frames.writePing() }.onFailure { current.close() }
        // The idle time starts again when the app is back.
        if (!inForeground()) lastActivityMillis = System.currentTimeMillis()
        closing.await(PING_INTERVAL_MILLIS, TimeUnit.MILLISECONDS)
      }
    }
  }

  private fun use(next: Connection) {
    next.socket.soTimeout = IDLE_TIMEOUT_MILLIS
    lastActivityMillis = System.currentTimeMillis()
    messages.attach(next)
    connected.set(true)
  }

  /**
   * Gets a new connection, trying every [retryMillis] with no end, as JetBrains Client
   * (`rdct.connection.rd.retries.count` = -1); in the background it waits. Runs on the reader
   * thread, so no frame of the old connection can come in between.
   */
  private fun reconnect() {
    messages.detach()
    connection.close()
    if (closed) return
    connected.set(false)
    while (!closed) {
      if (inForeground()) {
        try {
          val next = resume(messages.received)
          synchronized(closing) {
            connection = next
            // Closed meanwhile: the backend must not keep the wire.
            if (closed) return forceTerminate(next)
          }
          return use(next)
        } catch (failure: IOException) {
          connection.close()
          messages.detach()
          if (isBackendRestart(failure.toString())) return close(failure)
        } catch (failure: Exception) {
          return close(failure)
        }
      }
      closing.await(retryMillis, TimeUnit.MILLISECONDS)
    }
  }

  override fun send(id: RdId, writer: (AbstractBuffer) -> Unit) {
    require(!id.isNull) { "rd id must not be null" }
    if (closed) return
    // Array-backed, so getArray() can hand the bytes to the frame writer (a native-memory buffer
    // can't).
    UnsafeBuffer(ByteArray(256)).use { buffer ->
      id.write(buffer)
      contexts.writeCurrentMessageContext(buffer)
      writer(buffer)
      // ponytail: writes on the caller's thread; move to a send queue if a slow network stalls the
      // rd scheduler.
      try {
        messages.send(buffer.getArray().copyOf(buffer.position))
      } catch (_: IOException) {
        // The frame is kept, and the reader sees the closed connection.
        connection.close()
      }
    }
    if (!connected.value && messages.unconfirmedBytes > unconfirmedLimitBytes)
      close(IllegalStateException("More than $unconfirmedLimitBytes bytes wait for the backend"))
  }

  private fun readFrames() {
    while (!closed) {
      val frame =
        try {
          connection.frames.read()
        } catch (timeout: SocketTimeoutException) {
          // The 15 s ran out while the app was away, or since it came back: keep waiting.
          if (System.currentTimeMillis() - lastActivityMillis < IDLE_TIMEOUT_MILLIS) continue
          throw IOException("Nothing received for ${IDLE_TIMEOUT_MILLIS / 1000} s", timeout)
        }
      lastActivityMillis = System.currentTimeMillis()
      when (frame) {
        is Frame.Ping -> Unit
        is Frame.System ->
          when (frame.status) {
            WireStatus.FORCE_TERMINATE_WIRE -> error("Backend terminated the wire")
            else -> Unit // e.g. a late JOIN_PIN; nothing to do once connected
          }
        is Frame.Message -> {
          if (!messages.receive(frame)) continue
          val buffer = UnsafeBuffer(frame.payload)
          val id = RdId.read(buffer)
          messageBroker.dispatch(id, buffer, null)
        }
      }
    }
  }

  /**
   * Ends the session on purpose: tells the backend to drop this wire (`FORCE_TERMINATE_WIRE`,
   * reason `ConnectionDeclineReason.None` = 0), then closes. Without it the backend keeps the wire
   * for a resume and declines this client's next connection once.
   */
  fun terminate() = end(null) { forceTerminate(connection) }

  private fun forceTerminate(connection: Connection) {
    runCatching {
      connection.frames.writeSystem(
        WireStatus.FORCE_TERMINATE_WIRE,
        ByteBuffer.allocate(4).putInt(0).array(),
      )
    }
    connection.close()
  }

  fun close(failure: Throwable? = null) = end(failure) { connection.close() }

  /** [closed] is set first: the reader must not take an intended end for a dropped connection. */
  private fun end(failure: Throwable?, closeConnection: () -> Unit) {
    synchronized(closing) {
      if (closed) return
      closing.countDown()
    }
    // First, so the session says "connection lost" before `connected = false`.
    onClosed(failure)
    connected.set(false)
    closeConnection()
  }

  companion object {
    /** `rdct.wire.storage.wire.buffer.size.bytes`. */
    const val UNCONFIRMED_LIMIT_BYTES = 104_857_600L

    private const val PING_INTERVAL_MILLIS = 1_000L
    private const val IDLE_TIMEOUT_MILLIS = 15_000

    /** `rdct.connection.retries.delayInSeconds`. */
    private const val RETRY_INTERVAL_MILLIS = 4_000L
  }
}
