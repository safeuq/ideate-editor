package io.github.safeuq.ideate.client.connect

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain

@OptIn(ExperimentalCoroutinesApi::class)
class ConnectingUntilAcceptedTest {
  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/145
   *
   * A link's session stays pending, with the progress popup on the connect screen, until the
   * backend accepts it; it was shown as the session (and the editor window opened) at once.
   */
  @Test
  fun aSessionIsNotShownBeforeTheBackendAccepts() = connectingToALink { controller ->
    assertNull(controller.session)
    val opening = assertNotNull(controller.screenState().opening)
    assertEquals(true, opening.cancellable)
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/148
   *
   * The handshake popup reads as JetBrains Client's: "Establishing connection", "Performing
   * handshake with remote host".
   */
  @Test
  fun theHandshakePopupIsNamedAsTheClients() = connectingToALink { controller ->
    val opening = assertNotNull(controller.screenState().opening)
    assertEquals("Establishing connection", opening.title)
    assertEquals("Performing handshake with remote host", opening.detail)
  }

  /** Connects to a link nothing answers (port 1), so the handshake never ends, then [check]s. */
  private fun connectingToALink(check: (ConnectController) -> Unit) {
    Dispatchers.setMain(StandardTestDispatcher())
    val controller = testConnectController()
    try {
      controller.connectLink("tcp://127.0.0.1:1#jt=e29d662f&fp=A7FD8A50", openFile = null)
      check(controller)
    } finally {
      controller.close()
      Dispatchers.resetMain()
    }
  }
}
