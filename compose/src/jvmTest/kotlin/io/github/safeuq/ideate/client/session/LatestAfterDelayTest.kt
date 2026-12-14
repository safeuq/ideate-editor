package io.github.safeuq.ideate.client.session

import java.util.concurrent.CopyOnWriteArrayList
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking

/** ConfigurableEditor's re-check queue: the first item starts the wait, the latest one runs. */
class LatestAfterDelayTest {
  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/323
   *
   * The latest item runs once after the delay from the first.
   */
  @Test
  fun theLatestItemRunsOnceAfterTheDelayFromTheFirst() = runBlocking {
    val ran = CopyOnWriteArrayList<String>()
    val queue = LatestAfterDelay<String>(this, 300) { ran += it }
    queue.queue("first")
    delay(100)
    queue.queue("second")
    delay(100)
    // Not restarted by "second": nothing has run yet, then "second" runs at 300 ms.
    assertEquals(emptyList(), ran.toList())
    delay(250)
    assertEquals(listOf("second"), ran.toList())
    queue.queue("third")
    delay(400)
    assertEquals(listOf("second", "third"), ran.toList())
  }
}
