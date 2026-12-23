package io.github.safeuq.ideate.client.connect

import io.github.safeuq.ideate.client.ui.dialog.MessageKind
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain

/** A link that doesn't connect says why, and where to get a new one. */
class LinkFailedTextTest {
  /** The message on the connect screen after a link failed with [lost], before it was accepted. */
  private fun messageAfter(lost: String): ConnectMessage {
    Dispatchers.setMain(StandardTestDispatcher())
    val controller = testConnectController()
    try {
      controller.connectLink("tcp://127.0.0.1:1#jt=e29d662f&fp=A7FD8A50", openFile = null)
      controller.connectionLost(lost)
      return assertNotNull(controller.screenState().message)
    } finally {
      controller.close()
      Dispatchers.resetMain()
    }
  }

  /** Bug: https://github.com/safeuq/ideate-editor/issues/510 */
  @Test
  fun eachReasonSaysWhatHappenedAndWhereToGetANewLink() {
    val reasons =
      mapOf(
        "java.lang.IllegalStateException: Backend refused the connection: USER_DECLINED" to
          "The IDE Backend at 127.0.0.1:1 declined this link.",
        "javax.net.ssl.SSLHandshakeException: Server fingerprint 0606 does not match fp A7FD" to
          "The IDE Backend at 127.0.0.1:1 was restarted",
        "java.net.ConnectException: Connection refused" to
          "Can't reach an IDE Backend at 127.0.0.1:1.",
      )
    for ((lost, start) in reasons) {
      val message = messageAfter(lost)
      assertEquals(MessageKind.ERROR, message.kind)
      assertTrue(message.text.startsWith(start), message.text)
      assertTrue("on the backend's machine" in message.text, message.text)
    }
  }

  /** Bug: https://github.com/safeuq/ideate-editor/issues/510 */
  @Test
  fun anotherReasonKeepsItsOwnText() {
    assertEquals(
      "Couldn't connect: java.io.EOFException",
      messageAfter("java.io.EOFException").text,
    )
  }
}
