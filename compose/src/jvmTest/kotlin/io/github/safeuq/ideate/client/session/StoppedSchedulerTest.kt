package io.github.safeuq.ideate.client.session

import com.jetbrains.rd.util.lifetime.LifetimeDefinition
import com.jetbrains.rd.util.threading.SingleThreadScheduler
import kotlin.test.Test
import kotlin.test.assertEquals

/** A tap after the session stopped, e.g. while Ideate reconnects, is dropped, not thrown. */
class StoppedSchedulerTest {
  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/77
   *
   * A tap after the session stopped, e.g. while reconnecting, is dropped and logged rather than
   * thrown as "Task … rejected from … [Terminated …]".
   *
   * Bug: https://github.com/safeuq/ideate-editor/issues/239
   *
   * Bug: https://github.com/safeuq/ideate-editor/issues/312
   *
   * An action after the session stopped is dropped and logged; the caller answers for it.
   */
  @Test
  fun anActionAfterTheSessionStoppedIsDroppedAndLogged() {
    val lifetime = LifetimeDefinition()
    val scheduler = SingleThreadScheduler(lifetime, "rd-test")
    lifetime.terminate()
    val logged = mutableListOf<String>()
    var ran = false
    // False: the caller answers for the dropped action (row 137).
    assertEquals(false, scheduler.queueUnlessStopped(logged::add) { ran = true })
    assertEquals(false, ran)
    assertEquals(listOf("Session stopped; dropped an action"), logged)
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/300
   *
   * Row 151: an action that throws on the rd thread is answered for too, once.
   */
  @Test
  fun anActionThatThrowsIsDropped() {
    val lifetime = LifetimeDefinition()
    val scheduler = SingleThreadScheduler(lifetime, "rd-test")
    val drops = java.util.concurrent.LinkedBlockingQueue<String>()
    try {
      scheduler.queueOrDrop({}, { drops += "failed: ${it.message}" }, { drops += "dropped" }) {
        error("no project")
      }
      assertEquals("failed: no project", drops.poll(2, java.util.concurrent.TimeUnit.SECONDS))
      assertEquals("dropped", drops.poll(2, java.util.concurrent.TimeUnit.SECONDS))
    } finally {
      lifetime.terminate()
    }
  }
}
