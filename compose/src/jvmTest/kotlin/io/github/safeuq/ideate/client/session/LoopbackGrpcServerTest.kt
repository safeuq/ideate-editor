package io.github.safeuq.ideate.client.session

import io.grpc.InsecureServerCredentials
import java.net.BindException
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.ServerSocket
import kotlin.test.Test
import kotlin.test.assertFailsWith

class LoopbackGrpcServerTest {
  /**
   * Another program's 127.0.0.1 listener can't take the test server's port, so the test's client
   * always reaches the test's server.
   *
   * Bug: https://github.com/safeuq/ideate-editor/issues/499
   */
  @Test
  fun anotherLoopbackListenerCannotTakeTheServersPort() {
    val server = loopbackServerBuilder(InsecureServerCredentials.create()).build().start()
    try {
      ServerSocket().use { other ->
        other.reuseAddress = true
        assertFailsWith<BindException> {
          other.bind(InetSocketAddress(InetAddress.getLoopbackAddress(), server.port))
        }
      }
    } finally {
      server.shutdownNow()
    }
  }
}
