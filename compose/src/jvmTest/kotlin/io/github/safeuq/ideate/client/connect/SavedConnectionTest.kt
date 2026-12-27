package io.github.safeuq.ideate.client.connect

import io.github.safeuq.ideate.client.connection.ClientCertificate
import io.github.safeuq.ideate.client.session.SavedSession
import io.github.safeuq.ideate.client.testing.FakeBackend
import io.github.safeuq.ideate.client.testing.MemoryText
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain

/** The connection the next start of the app goes back to when its process was ended. */
@OptIn(ExperimentalCoroutinesApi::class)
class SavedConnectionTest {
  private val fakeBackend = FakeBackend()
  private val stored = MemoryText()
  private val controller = testConnectController(savedSession = stored)
  private val first = "tcp://127.0.0.1:1#jt=e29d662f&fp=A7FD8A50"
  private val second = "tcp://127.0.0.1:2#jt=e29d662f&fp=A7FD8A50"

  @BeforeTest
  fun start() {
    Dispatchers.setMain(Dispatchers.Default.limitedParallelism(1))
    controller.newSession = { link, _, _, _, _, _, _, onAccepted ->
      onAccepted(ClientCertificate.create(link, "test"))
      fakeBackend.session(null)
    }
  }

  @AfterTest
  fun stop() {
    controller.close()
    fakeBackend.close()
    Dispatchers.resetMain()
  }

  private fun onMain(action: () -> Unit) = runBlocking(Dispatchers.Main) { action() }

  private fun connect(link: String) {
    val before = controller.session
    onMain { controller.connectLink(link, openFile = null) }
    val deadline = System.nanoTime() + 5_000_000_000
    while (controller.session.let { it == null || it === before } && System.nanoTime() < deadline) {
      Thread.sleep(10)
    }
    // Accepted is one step on the main thread: it is over when the next one runs.
    onMain {}
  }

  private fun savedLink() = SavedSession.decode(stored.text)?.text

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/926
   *
   * Connected to a second backend, the app ended without going to the background. The next start
   * went to the first one, which was gone, and said it was restarted.
   */
  @Test
  fun anotherConnectionReplacesTheSavedOne() {
    connect(first)
    onMain { controller.saveScreen() }
    assertEquals(first, savedLink())
    connect(second)
    assertEquals(null, savedLink())
    assertFalse(testConnectController(savedSession = stored).restoreSaved())
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/926
   *
   * The same connection again: the app can still go back to it.
   */
  @Test
  fun theSameConnectionStaysSaved() {
    connect(first)
    onMain { controller.saveScreen() }
    connect(first)
    assertEquals(first, savedLink())
  }
}
