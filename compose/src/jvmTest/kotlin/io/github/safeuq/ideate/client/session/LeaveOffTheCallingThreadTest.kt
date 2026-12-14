package io.github.safeuq.ideate.client.session

import io.github.safeuq.ideate.client.connection.JoinLink
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlin.test.Test
import kotlin.test.assertNotSame
import kotlin.test.assertTrue

class LeaveOffTheCallingThreadTest {
  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/94
   *
   * Ending a connection (Back, a reconnect replacing a session) ends its rd lifetime on a thread of
   * its own: rd sends each model's last state as the lifetime ends, and Android refuses network use
   * on the main thread the callers are on (`NetworkOnMainThreadException`).
   */
  @Test
  fun closeEndsTheLifetimeOnAnotherThread() {
    val connection =
      BackendConnection(
        JoinLink("127.0.0.1", 1, "token", "AB", "tcp://127.0.0.1:1"),
        null,
        { true },
        {},
      )
    val ended = CountDownLatch(1)
    var endedOn: Thread? = null
    connection.lifetime.onTermination {
      endedOn = Thread.currentThread()
      ended.countDown()
    }
    connection.close()
    assertTrue(ended.await(5, TimeUnit.SECONDS), "the lifetime did not end")
    assertNotSame(Thread.currentThread(), endedOn, "the lifetime ended on the calling thread")
  }
}
