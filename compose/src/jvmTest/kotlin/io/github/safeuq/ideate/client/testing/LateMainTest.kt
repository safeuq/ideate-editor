package io.github.safeuq.ideate.client.testing

import kotlin.test.Test
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain

@OptIn(ExperimentalCoroutinesApi::class)
class LateMainTest {
  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/542
   *
   * A background thread can still tell a closed controller something after its test has reset Main.
   * Without a real Main dispatcher that threw, and the next `runTest` failed for it
   * (`UncaughtExceptionsBeforeTest`).
   */
  @Test
  fun workForMainAfterATestFailsNoOtherTest() {
    // The first runTest of a JVM turns the collecting of uncaught exceptions on.
    runTest {}
    Dispatchers.setMain(StandardTestDispatcher())
    val closedController = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    closedController.cancel()
    Dispatchers.resetMain()
    runCatching { closedController.launch {} }
    runTest {}
  }
}
