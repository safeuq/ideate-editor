package io.github.safeuq.ideate.client.session

import com.jetbrains.rd.util.lifetime.LifetimeDefinition
import com.jetbrains.rd.util.lifetime.isAlive
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

/** Row 144: a dying connection ends every project's lifetime; that is no close to switch from. */
class ShownProjectClosedTest {
  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/239
   *
   * A closed project switches to one still open.
   */
  @Test
  fun aClosedProjectSwitchesToOneStillOpen() {
    assertEquals(
      "/r/alpha",
      projectAfterShownClosed(true, listOf("/r/beta", "/r/alpha"), "/r/beta"),
    )
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/239
   *
   * A dying connection switches nowhere.
   */
  @Test
  fun aDyingConnectionSwitchesNowhere() {
    // The connection's lifetime is the solution lifetimes' parent, as in BackendConnection.
    val connection = LifetimeDefinition()
    val solution = connection.createNested()
    var switchTo: String? = "unset"
    solution.onTermination {
      switchTo =
        projectAfterShownClosed(connection.isAlive, listOf("/r/beta", "/r/alpha"), "/r/beta")
    }
    connection.terminate()
    assertNull(switchTo)
  }
}
