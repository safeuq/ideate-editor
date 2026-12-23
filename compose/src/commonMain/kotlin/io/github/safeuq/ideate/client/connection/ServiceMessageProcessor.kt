package io.github.safeuq.ideate.client.connection

import java.io.IOException

/**
 * The message frames of one wire across its connections, as JetBrains Client's
 * `ServiceMessageProcessor`: numbers what is sent and keeps each frame until the other side has
 * confirmed it, so that a new connection can send the rest again (`resendUnconfirmedFrames`); and
 * tells which received frames are new.
 */
internal class ServiceMessageProcessor {
  private var sent = 0
  private val unconfirmed = ArrayDeque<Frame.Message>()

  /** Null while there is no connection: frames are only kept then. */
  private var frames: FrameChannel? = null

  /** The number of the last frame that came in (`confirmedFrameNumber`). */
  @Volatile
  var received = 0
    private set

  /** `getUnconfirmedFramesBufferSize`. */
  var unconfirmedBytes = 0L
    @Synchronized get
    private set

  /**
   * Uses [connection] from now on. First everything the other side doesn't have yet is sent again,
   * before any new frame can go out.
   *
   * @throws WireMismatchException when the two sides don't agree on what was sent
   */
  @Synchronized
  fun attach(connection: Connection) {
    val confirmed = connection.confirmedByBackend
    val oldestKept = unconfirmed.firstOrNull()?.sequence ?: (sent + 1)
    if (confirmed > sent || confirmed < oldestKept - 1)
      throw WireMismatchException(
        "The backend has our frames up to #$confirmed; we sent #$sent and kept from #$oldestKept on",
      )
    confirm(confirmed)
    for (frame in unconfirmed) write(connection.frames, frame)
    frames = connection.frames
  }

  @Synchronized
  fun detach() {
    frames = null
  }

  /**
   * Sends [payload], or keeps it for the next [attach] when there is no connection.
   *
   * @throws IOException when the connection fails; the frame is kept
   */
  @Synchronized
  fun send(payload: ByteArray) {
    val frame = Frame.Message(++sent, 0, payload)
    unconfirmed += frame
    unconfirmedBytes += payload.size
    val open = frames ?: return
    try {
      write(open, frame)
    } catch (failure: IOException) {
      frames = null
      throw failure
    }
  }

  private fun write(channel: FrameChannel, frame: Frame.Message) =
    channel.writeMessage(frame.sequence, received, frame.payload, frame.payload.size)

  /**
   * Takes an incoming [frame]: false for one that already came (it was sent again after a
   * reconnect).
   *
   * @throws WireMismatchException when a frame before it is missing. JetBrains Client only logs
   *   this; the models would be wrong from here on, so a full reconnect is better.
   */
  fun receive(frame: Frame.Message): Boolean {
    confirm(frame.lastReceivedSequence)
    if (frame.sequence <= received) return false
    if (frame.sequence != received + 1)
      throw WireMismatchException("Got frame #${frame.sequence} after #$received")
    received = frame.sequence
    return true
  }

  @Synchronized
  private fun confirm(sequence: Int) {
    while (unconfirmed.isNotEmpty() && unconfirmed.first().sequence <= sequence) unconfirmedBytes -=
      unconfirmed.removeFirst().payload.size
  }
}

/** The two sides of a wire no longer fit together: only a new wire helps. */
internal class WireMismatchException(message: String) : IllegalStateException(message)
