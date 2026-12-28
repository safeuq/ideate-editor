package io.github.safeuq.ideate.client.testing

import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.test.ExperimentalTestApi
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

class EffectThreadTest {
  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/920
   *
   * After its work in the background an effect went on there, while the test's thread laid out the
   * list it was filling. The list could miss the last row for good.
   */
  @OptIn(ExperimentalTestApi::class)
  @Test
  fun anEffectComesBackToTheTestsThread() {
    val threads = mutableListOf<Thread>()
    showUi(
      100,
      100,
      {
        LaunchedEffect(Unit) {
          threads += Thread.currentThread()
          withContext(Dispatchers.IO) { Thread.sleep(50) }
          threads += Thread.currentThread()
        }
      },
    ) {
      waitUntil(timeoutMillis = 10_000) { threads.size == 2 }
      assertEquals(threads[0], threads[1])
    }
  }
}
