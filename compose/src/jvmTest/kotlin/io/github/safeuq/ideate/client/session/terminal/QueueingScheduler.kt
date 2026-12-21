package io.github.safeuq.ideate.client.session.terminal

import com.jetbrains.rd.util.reactive.ExecutionOrder
import com.jetbrains.rd.util.reactive.IScheduler
import java.util.concurrent.BlockingQueue

/** The rd thread for terminal tests: what the sessions queue goes into [queued], unrun. */
internal class QueueingScheduler(private val queued: BlockingQueue<() -> Unit>) : IScheduler {
  override fun queue(action: () -> Unit) {
    queued += action
  }

  override val isActive: Boolean
    get() = true

  override fun flush() {}

  override val executionOrder: ExecutionOrder
    get() = ExecutionOrder.Sequential
}
