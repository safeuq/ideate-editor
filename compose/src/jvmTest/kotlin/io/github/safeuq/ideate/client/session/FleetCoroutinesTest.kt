package io.github.safeuq.ideate.client.session

import kotlin.test.Test
import kotlin.test.assertTrue
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.channels.SendChannel

class FleetCoroutinesTest {
  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/366
   *
   * JetBrains' Fleet jars (RpcClient, Transactor) are built against kotlinx-coroutines 1.11 and
   * call `SendChannel.close`'s default-argument bridge, `close$default`, which 1.9 lacks. The
   * module's coroutines must have it, or those calls throw NoSuchMethodError on background threads.
   */
  @Test
  fun fleetsCloseCallResolves() {
    val channel = Channel<Int>()
    SendChannel::class
      .java
      .getMethod(
        "close\$default",
        SendChannel::class.java,
        Throwable::class.java,
        Int::class.javaPrimitiveType,
        Any::class.java,
      )
      .invoke(null, channel, null, 1, null)
    assertTrue(channel.isClosedForSend)
  }
}
