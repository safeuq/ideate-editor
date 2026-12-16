package io.github.safeuq.ideate.client.connect

import io.github.safeuq.ideate.client.ui.dialog.MessageKind
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull

/** A connect error never shows a join token, as the link field doesn't. */
class ConnectErrorMaskTest {
  private val first = "1988c27d-0f3e-4d6a-9a43-5c1d2b7e8f90"
  private val second = "77aa01bc-5e2f-4b3c-8d1a-0e9f8c7b6a54"

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/466
   *
   * A link pasted inside another made `Illegal character in fragment at index 161: tcp://…#jt=…`,
   * and the error dialog showed both links with their tokens in clear.
   */
  @Test
  fun aMalformedLinksErrorMasksEveryToken() {
    val controller = testConnectController()
    controller.connectLink(
      "tcp://127.0.0.1:6030#jt=$first&p=IUtcp://127.0.0.1:6030#jt=$second&p=IU&fp=A7FD8A50",
      openFile = null,
    )
    val text = assertNotNull(controller.screenState().message).text
    assertFalse(first in text || second in text, "a token in the error: $text")
    assertFalse(first.take(8) in text || second.take(8) in text, "part of a token in: $text")
  }

  /** Bug: https://github.com/safeuq/ideate-editor/issues/466 */
  @Test
  fun everyTokenInAMessageIsDots() {
    assertEquals(
      "a tcp://h:1#jt=${"•".repeat(first.length)}&p=IU b tcp://h:2#jt=${"•".repeat(second.length)}",
      ConnectMessage("a tcp://h:1#jt=$first&p=IU b tcp://h:2#jt=$second", MessageKind.ERROR).text,
    )
  }
}
