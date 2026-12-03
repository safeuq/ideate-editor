package io.github.safeuq.ideate.client.testing

import com.jetbrains.rd.framework.AbstractBuffer
import com.jetbrains.rd.framework.RdId
import com.jetbrains.rd.framework.UnsafeBuffer
import com.jetbrains.rd.framework.base.WireBase
import java.util.concurrent.atomic.AtomicLong

/**
 * One side of a wire between two rd protocols in one process: what this side sends, the other side
 * receives as bytes (docs/plans/protocol-replay-tests.md, phase 1). The bytes go to the other
 * side's message broker at once, as SplitWire's reader thread hands them over; the broker queues
 * each message on the scheduler of the model it is for, so each protocol's handlers run on its own
 * rd thread as in the app. Queueing the dispatch itself as well, as the plan first said, made the
 * handlers run a step after a [FakeBackend.settle] marker.
 */
internal class PairedWire : WireBase() {
  lateinit var counterpart: PairedWire

  /** Messages this side has sent, for [FakeBackend.settle]. */
  val sent = AtomicLong()

  init {
    connected.set(true)
  }

  override fun send(id: RdId, writer: (AbstractBuffer) -> Unit) {
    val buffer = UnsafeBuffer(ByteArray(256))
    // As SplitWire.send does.
    contexts.writeCurrentMessageContext(buffer)
    writer(buffer)
    val bytes = buffer.getArray().copyOf(buffer.position)
    sent.incrementAndGet()
    counterpart.receive(id, bytes)
  }

  private fun receive(id: RdId, bytes: ByteArray) =
    messageBroker.dispatch(id, UnsafeBuffer(bytes), null)
}
