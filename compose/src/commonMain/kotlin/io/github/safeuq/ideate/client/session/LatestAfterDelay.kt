package io.github.safeuq.ideate.client.session

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * IntelliJ's `DebouncedUpdates.forScope(scope, name, delay).runLatest(run)` in its default throttle
 * mode (ide-core DebouncedUpdates.kt:62): the first [queue] starts the timer, later ones during the
 * wait only replace the item, and after [delayMillis] [run] gets the latest. E.g. with 1000 ms,
 * `queue("a")` at 0 ms and `queue("b")` at 400 ms run `b` once at 1000 ms.
 *
 * Not thread-safe: call [queue] from the UI thread only (the Settings window's input handler does).
 */
class LatestAfterDelay<T>(
  private val scope: CoroutineScope,
  private val delayMillis: Long,
  private val run: (T) -> Unit,
) {
  private var latest: T? = null
  private var waiting: Job? = null

  fun queue(item: T) {
    latest = item
    if (waiting?.isActive == true) return
    waiting = scope.launch {
      delay(delayMillis)
      @Suppress("UNCHECKED_CAST") run(latest as T)
    }
  }
}
