package io.github.safeuq.ideate.client.connect

import io.github.safeuq.ideate.client.connection.ClientCertificate
import io.github.safeuq.ideate.client.testing.FakeBackend
import io.github.safeuq.ideate.client.testing.MemoryText
import java.io.IOException
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain

/** The files with unconfirmed edits outlive the app's process, which Android can end. */
@OptIn(ExperimentalCoroutinesApi::class)
class StoredLostEditsTest {
  private val fakeBackend = FakeBackend()
  private val stored = MemoryText()
  @Volatile private var unconfirmed = listOf("Main.java", "notes.md")
  @Volatile private var typed: (() -> List<String>)? = null

  @BeforeTest
  fun start() {
    Dispatchers.setMain(Dispatchers.Default.limitedParallelism(1))
    fakeBackend.connection.unconfirmedEdits(fakeBackend.connection.lifetime) {
      typed?.invoke() ?: unconfirmed
    }
  }

  @AfterTest
  fun stop() {
    fakeBackend.close()
    Dispatchers.resetMain()
  }

  private fun onMain(action: () -> Unit) = runBlocking(Dispatchers.Main) { action() }

  private fun waitForStored(text: String) {
    val deadline = System.nanoTime() + 5_000_000_000
    while (stored.text != text && System.nanoTime() < deadline) Thread.sleep(10)
    assertEquals(text, stored.text)
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/530
   *
   * Android ends the app while the connection is down: the next start names the files, until OK.
   */
  @Test
  fun theNextStartNamesTheFiles() {
    val before = testConnectController(stored)
    before.storeUnconfirmedEdits(fakeBackend.connection)
    waitForStored("Main.java\nnotes.md")
    // The process ends: nothing else is called.

    val after = testConnectController(stored)
    val message = assertNotNull(after.lostEdits)
    assertEquals("Changes Lost", message.title)
    assertContains(message.text, "Main.java\nnotes.md")
    after.lostEditsRead()
    assertNull(testConnectController(stored).lostEdits)
    before.close()
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/530
   *
   * The connection comes back and the backend confirms the edits: there is nothing to tell.
   */
  @Test
  fun confirmedEditsAreForgotten() {
    val controller = testConnectController(stored)
    controller.storeUnconfirmedEdits(fakeBackend.connection)
    waitForStored("Main.java\nnotes.md")
    unconfirmed = listOf("notes.md")
    waitForStored("notes.md")
    unconfirmed = emptyList()
    waitForStored("")
    assertNull(testConnectController(stored).lostEdits)
    controller.close()
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/530
   *
   * The connection is lost for good in the background, and Android ends the app before the message
   * was read: the next start shows it.
   */
  @Test
  fun aMessageNobodyReadIsShownAgain() {
    val controller = testConnectController(stored)
    controller.newSession = { link, _, _, _, _, _, _, onAccepted ->
      onAccepted(ClientCertificate.create(link, "test"))
      fakeBackend.session(null)
    }
    onMain { controller.connectLink("tcp://127.0.0.1:1#jt=e29d662f&fp=A7FD8A50", openFile = null) }
    val deadline = System.nanoTime() + 5_000_000_000
    while (controller.session == null && System.nanoTime() < deadline) Thread.sleep(10)
    fakeBackend.connection.connectionLost(IOException("gone")) {}
    fakeBackend.settle()
    onMain {
      controller.connectionLost("gone")
      controller.saveScreen()
    }
    Thread.sleep(300)
    assertEquals("Main.java\nnotes.md", stored.text)
    assertNotNull(testConnectController(stored).lostEdits)
    controller.close()
  }

  private fun connected(): ConnectController {
    val controller = testConnectController(stored)
    controller.newSession = { link, _, _, _, _, _, _, onAccepted ->
      onAccepted(ClientCertificate.create(link, "test"))
      fakeBackend.session(null)
    }
    onMain { controller.connectLink("tcp://127.0.0.1:1#jt=e29d662f&fp=A7FD8A50", openFile = null) }
    val deadline = System.nanoTime() + 5_000_000_000
    while (controller.session == null && System.nanoTime() < deadline) Thread.sleep(10)
    return controller
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/530
   *
   * The connection drops and the app ends while it is in front, e.g. killed: the next start names
   * the files.
   */
  @Test
  fun aCrashWhileDisconnectedNamesTheFiles() {
    unconfirmed = emptyList()
    val controller = connected()
    fakeBackend.connectionDown(true)
    unconfirmed = listOf("Main.java")
    waitForStored("Main.java")
    assertNotNull(testConnectController(stored).lostEdits)
    controller.close()
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/530
   *
   * With the connection up, an edit that is confirmed soon is never stored; one that waits is, and
   * leaving, which sends it, forgets it.
   */
  @Test
  fun onlyEditsThatWaitAreStoredWhileConnected() {
    val looks = AtomicInteger()
    typed = { listOf("File${looks.incrementAndGet()}.java") }
    val controller = connected()
    val deadline = System.nanoTime() + 10_000_000_000
    while (looks.get() < 4 && System.nanoTime() < deadline) {
      assertTrue(stored.text.isNullOrEmpty(), stored.text)
      Thread.sleep(10)
    }
    assertTrue(looks.get() >= 4, "looked ${looks.get()} times")
    typed = null
    waitForStored("Main.java\nnotes.md")
    onMain { controller.leave() }
    assertEquals("", stored.text)
    assertNull(testConnectController(stored).lostEdits)
    controller.close()
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/548
   *
   * Leaving the session while disconnected ends the edits it still held: they are named. With the
   * connection up the backend gets them, and nothing is said.
   */
  @Test
  fun leavingWhileDisconnectedNamesTheFiles() {
    for (down in listOf(false, true)) {
      val controller = testConnectController(stored)
      controller.newSession = { link, _, _, _, _, _, _, onAccepted ->
        onAccepted(ClientCertificate.create(link, "test"))
        fakeBackend.session(null)
      }
      onMain {
        controller.connectLink("tcp://127.0.0.1:1#jt=e29d662f&fp=A7FD8A50", openFile = null)
      }
      val deadline = System.nanoTime() + 5_000_000_000
      while (controller.session == null && System.nanoTime() < deadline) Thread.sleep(10)
      fakeBackend.connectionDown(down)
      onMain { controller.leave() }
      if (down) waitForStored("Main.java\nnotes.md")
      Thread.sleep(300)
      onMain { assertEquals(down, controller.lostEdits != null) }
      controller.close()
    }
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/548
   *
   * Quitting the desktop app while disconnected: the next start names the files.
   */
  @Test
  fun quittingWhileDisconnectedNamesTheFilesAtTheNextStart() {
    val controller = testConnectController(stored)
    controller.newSession = { link, _, _, _, _, _, _, onAccepted ->
      onAccepted(ClientCertificate.create(link, "test"))
      fakeBackend.session(null)
    }
    onMain { controller.connectLink("tcp://127.0.0.1:1#jt=e29d662f&fp=A7FD8A50", openFile = null) }
    val deadline = System.nanoTime() + 5_000_000_000
    while (controller.session == null && System.nanoTime() < deadline) Thread.sleep(10)
    fakeBackend.connectionDown(true)
    val exited = CountDownLatch(1)
    onMain { controller.quit { exited.countDown() } }
    assertTrue(exited.await(10, TimeUnit.SECONDS))
    assertEquals("Main.java\nnotes.md", stored.text)
    assertNotNull(testConnectController(stored).lostEdits)
  }
}
