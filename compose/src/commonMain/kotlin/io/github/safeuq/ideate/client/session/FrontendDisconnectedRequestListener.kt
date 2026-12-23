package io.github.safeuq.ideate.client.session

/**
 * Which files show "No connection to IDE Backend. Changes in the document might be lost…", as
 * JetBrains Client's `FrontendDisconnectedRequestListener`: those edited while there is no
 * connection, from [DELAY_MILLIS] after the drop until the connection is back. Used on the rd
 * thread only.
 */
internal class FrontendDisconnectedRequestListener(
  /** Runs the action after so many milliseconds, on the rd thread. */
  private val later: (Long, () -> Unit) -> Unit,
  private val show: (paths: Set<String>) -> Unit,
) {
  private var disconnected = false
  /** The delay of this outage is over. */
  private var showing = false
  /** Counts the changes, so a delay of an earlier outage does nothing. */
  private var change = 0
  private val edited = linkedSetOf<String>()

  fun connectionChanged(isDisconnected: Boolean) {
    if (disconnected == isDisconnected) return
    disconnected = isDisconnected
    showing = false
    edited.clear()
    val current = ++change
    if (isDisconnected)
      later(DELAY_MILLIS) {
        if (change == current) {
          showing = true
          show(edited.toSet())
        }
      }
    else show(emptySet())
  }

  fun edited(path: String) {
    if (disconnected && edited.add(path) && showing) show(edited.toSet())
  }

  private companion object {
    /** `rdclient.disconnected.editor.header.delay.seconds`. */
    const val DELAY_MILLIS = 5_000L
  }
}
