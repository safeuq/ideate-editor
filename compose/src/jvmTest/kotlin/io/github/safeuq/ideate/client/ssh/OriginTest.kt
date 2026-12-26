package io.github.safeuq.ideate.client.ssh

import io.github.safeuq.ideate.client.connection.JoinLink
import io.github.safeuq.ideate.client.testing.LocalSshServer
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** What "Always Allow for This Backend" recognizes a host's account by. */
class OriginTest {
  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/907
   *
   * Every connection to the host gives the same origin, with the name of the login. With another
   * host key it is another one, also when the user accepted that key.
   */
  @Test
  fun theHostKeyAndTheLoginMakeTheOrigin() =
    LocalSshServer().use { server ->
      val origin = server.origin()
      assertTrue(Regex("ssh:SHA256:[A-Za-z0-9+/]{43}:.+").matches(origin))
      assertTrue(origin.endsWith(":" + System.getProperty("user.name")))
      assertEquals(origin, server.origin())

      server.stop()
      server.changeHostKey()
      server.start()
      assertNotEquals(origin, server.origin())
    }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/907
   *
   * Anybody can write a link: whatever its text says, it has no origin.
   */
  @Test
  fun aLinksTextHasNoOrigin() {
    val link = JoinLink.parse("tcp://127.0.0.1:5990#jt=made-up&fp=AB&origin=ssh:SHA256:made-up:me")
    assertNull(link.origin)
  }
}
