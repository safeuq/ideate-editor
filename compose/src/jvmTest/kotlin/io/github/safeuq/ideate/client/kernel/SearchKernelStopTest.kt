package io.github.safeuq.ideate.client.kernel

import com.jetbrains.rd.ide.model.fleetRpcModel
import com.jetbrains.rd.util.lifetime.LifetimeDefinition
import com.jetbrains.rd.util.reactive.ExecutionOrder
import com.jetbrains.rd.util.reactive.IScheduler
import io.github.safeuq.ideate.client.testing.FakeBackend
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.CountDownLatch
import java.util.concurrent.RejectedExecutionException
import java.util.concurrent.TimeUnit
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class SearchKernelStopTest {
  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/547
   *
   * The session stops while a message to the backend is on its way: the rd thread takes nothing any
   * more. An exception nobody catches there ends the whole app on Android.
   */
  @Test
  fun aMessageAfterTheSessionStoppedIsDropped() {
    val fakeBackend = FakeBackend()
    val asked = CountDownLatch(1)
    val stopped =
      object : IScheduler {
        override val isActive = false
        override val executionOrder = ExecutionOrder.Sequential

        override fun queue(action: () -> Unit) {
          asked.countDown()
          throw RejectedExecutionException("rd thread is gone")
        }

        override fun flush() = Unit
      }
    val uncaught = CopyOnWriteArrayList<Throwable>()
    val handler = Thread.getDefaultUncaughtExceptionHandler()
    Thread.setDefaultUncaughtExceptionHandler { _, failure -> uncaught += failure }
    val lifetime = LifetimeDefinition()
    try {
      fakeBackend.backend { protocol ->
        SearchKernel.start(protocol.fleetRpcModel, lifetime, stopped, "project", "context") {}
      }
      assertTrue(asked.await(10, TimeUnit.SECONDS))
      Thread.sleep(300)
      assertEquals(emptyList(), uncaught.toList())
    } finally {
      lifetime.terminate()
      fakeBackend.close()
      Thread.setDefaultUncaughtExceptionHandler(handler)
    }
  }
}
