package io.github.safeuq.ideate.client.session

/**
 * Tells the backend where its breakpoints are after the text changed, as
 * FrontendXLineBreakpointProxy.positionChanged with its RequestsDebouncer. The backend doesn't move
 * them itself. One request a breakpoint is on its way; what comes meanwhile goes as one after it.
 */
internal class BreakpointMoves(
  private val nextRequestId: () -> Long,
  /**
   * Sends a [Move] of a breakpoint. The answer: true when the backend took it, false when it hasn't
   * the text the line is in yet (`awaitDocumentIsInSyncAndCommitted`), null when the call failed.
   */
  private val send: (key: String, move: Move, answer: (Boolean?) -> Unit) -> Unit,
) {
  /**
   * [line] is the new line for `setLine`; null: the text changed but the line is the same
   * (`updatePosition`). [refusals] counts the answers false.
   */
  class Move(val requestId: Long, val line: Int?, var refusals: Int = 0)

  /** Not taken by the backend yet, by breakpoint key. */
  private val waiting = mutableMapOf<String, Move>()
  private val onTheirWay = mutableSetOf<String>()
  private val newestRequests = mutableMapOf<String, Long>()

  /** Call it before the line changes in the state, so [takesLine] keeps an older one out. */
  @Synchronized
  fun moved(key: String, line: Int?) {
    val move = Move(nextRequestId(), line ?: waiting[key]?.line)
    newestRequests[key] = move.requestId
    waiting[key] = move
    if (onTheirWay.add(key)) sendNext(key)
  }

  /**
   * Whether the line of a state from the backend counts: not one from before our newest move
   * (BreakpointRequestCounter.isSuitableUpdate). [requestId] is that state's.
   */
  @Synchronized
  fun takesLine(key: String, requestId: Long): Boolean =
    key !in waiting && requestId >= (newestRequests[key] ?: 0)

  /** The breakpoint is gone. */
  @Synchronized
  fun forget(key: String) {
    waiting -= key
    newestRequests -= key
  }

  private fun sendNext(key: String) {
    val move = waiting[key]
    if (move == null) onTheirWay -= key else send(key, move) { taken -> answered(key, move, taken) }
  }

  @Synchronized
  private fun answered(key: String, move: Move, taken: Boolean?) {
    if (taken == false) move.refusals++
    else if (waiting[key] === move) {
      waiting -= key
      // The backend's line is the true one then.
      if (taken == null) newestRequests -= key
    }
    sendNext(key)
  }
}
