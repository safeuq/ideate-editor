package io.github.safeuq.ideate.client.connect

import io.github.safeuq.ideate.client.connection.ClientCertificate
import io.github.safeuq.ideate.client.session.LostEdit
import io.github.safeuq.ideate.client.session.UnconfirmedFile
import io.github.safeuq.ideate.client.testing.FakeBackend
import io.github.safeuq.ideate.client.testing.MemoryText
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.io.PrintStream
import java.nio.file.Files
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import kotlinx.serialization.json.Json

/** The files with unconfirmed edits outlive the app's process, which Android can end. */
@OptIn(ExperimentalCoroutinesApi::class)
class StoredLostEditsTest {
  private val fakeBackend = FakeBackend()
  private val stored = MemoryText()
  @Volatile private var unconfirmed = listOf("Main.java", "notes.md")
  @Volatile private var typed: (() -> List<UnconfirmedFile>)? = null

  @BeforeTest
  fun start() {
    Dispatchers.setMain(Dispatchers.Default.limitedParallelism(1))
    fakeBackend.connection.unconfirmedEdits(fakeBackend.connection.lifetime) {
      typed?.invoke() ?: unconfirmed.map { unconfirmedFile(it, 1) }
    }
  }

  @AfterTest
  fun stop() {
    fakeBackend.close()
    Dispatchers.resetMain()
  }

  private fun onMain(action: () -> Unit) = runBlocking(Dispatchers.Main) { action() }

  private fun editOf(name: String) = LostEdit(name, 7, "typed in $name")

  private fun unconfirmedFile(name: String, request: Long) =
    UnconfirmedFile(
      "/work/$name",
      request,
      listOf(editOf(name)),
      base = "",
      result = "typed in $name",
      savedHash = null,
      project = "/work",
    )

  private fun storedEdits() =
    stored.text?.takeIf { it.isNotEmpty() }?.let { Json.decodeFromString<List<LostEdit>>(it) }

  /** Waits until the text typed in [names] is stored; no names: nothing is. */
  private fun waitForStored(vararg names: String) {
    val expected = names.map(::editOf).ifEmpty { null }
    val deadline = System.nanoTime() + 5_000_000_000
    while (storedEdits() != expected && System.nanoTime() < deadline) Thread.sleep(10)
    assertEquals(expected, storedEdits())
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/530
   *
   * Android ends the app while the connection is down: the next start names the files, until
   * Discard.
   */
  @Test
  fun theNextStartNamesTheFiles() {
    val before = testConnectController(stored)
    before.storeUnconfirmedEdits(fakeBackend.connection)
    waitForStored("Main.java", "notes.md")
    // The process ends: nothing else is called.

    val after = testConnectController(stored)
    assertEquals(listOf(editOf("Main.java"), editOf("notes.md")), after.lostEdits)
    after.discardEdits()
    assertEquals("", stored.text)
    assertEquals(emptyList(), testConnectController(stored).lostEdits)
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
    waitForStored("Main.java", "notes.md")
    unconfirmed = listOf("notes.md")
    waitForStored("notes.md")
    unconfirmed = emptyList()
    waitForStored()
    assertEquals(emptyList(), testConnectController(stored).lostEdits)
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
    waitForStored("Main.java", "notes.md")
    assertTrue(testConnectController(stored).lostEdits.isNotEmpty())
    controller.close()
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/1120
   *
   * Android can end the app as soon as it has left the screen: what was typed a moment ago is on
   * the disk before the screen is saved, and also when saving that fails.
   */
  @Test
  fun typedTextIsStoredBeforeTheScreen() {
    val request = AtomicInteger()
    typed = { listOf(unconfirmedFile("Main.java", request.incrementAndGet().toLong())) }
    var storedBefore: List<LostEdit>? = null
    val screen =
      object : StoredText {
        var text: String? = null

        override fun read() = text

        override fun write(text: String) {
          if (text.isNotEmpty()) {
            storedBefore = storedEdits()
            error("no room")
          }
          this.text = text
        }
      }
    val controller = connected(testConnectController(stored, savedSession = screen))
    onMain {
      assertEquals(null, storedEdits())
      controller.saveScreen()
      assertEquals(listOf(editOf("Main.java")), storedEdits())
    }
    assertEquals(listOf(editOf("Main.java")), storedBefore)
    assertEquals("", screen.text)
    controller.close()
  }

  private fun connected(
    controller: ConnectController = testConnectController(stored),
  ): ConnectController {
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
    assertTrue(testConnectController(stored).lostEdits.isNotEmpty())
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
    typed = { listOf(unconfirmedFile("Main.java", looks.incrementAndGet().toLong())) }
    val controller = connected()
    val deadline = System.nanoTime() + 10_000_000_000
    while (looks.get() < 4 && System.nanoTime() < deadline) {
      assertTrue(stored.text.isNullOrEmpty(), stored.text)
      Thread.sleep(10)
    }
    assertTrue(looks.get() >= 4, "looked ${looks.get()} times")
    typed = null
    waitForStored("Main.java", "notes.md")
    onMain { controller.leave() }
    assertEquals("", stored.text)
    assertEquals(emptyList(), testConnectController(stored).lostEdits)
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
      if (down) waitForStored("Main.java", "notes.md")
      Thread.sleep(300)
      onMain { assertEquals(down, controller.lostEdits.isNotEmpty()) }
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
    waitForStored("Main.java", "notes.md")
    assertTrue(testConnectController(stored).lostEdits.isNotEmpty())
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/530
   *
   * A second loss before Discard keeps the first one's text too, also over the next start.
   */
  @Test
  fun aSecondLossKeepsTheFirst() {
    stored.text = Json.encodeToString(listOf(editOf("first.md")))
    unconfirmed = listOf("Main.java")
    val controller = connected()
    fakeBackend.connectionDown(true)
    waitForStored("first.md", "Main.java")
    onMain { controller.leave() }
    fakeBackend.settle()
    onMain {}
    waitForStored("first.md", "Main.java")
    onMain { assertEquals(listOf(editOf("first.md"), editOf("Main.java")), controller.lostEdits) }
    assertEquals(2, testConnectController(stored).lostEdits.size)
    onMain { controller.discardEdits() }
    assertEquals("", stored.text)
    controller.close()
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/530
   *
   * A stored text that can't be read must not stop the app's start, nor show up in the log.
   */
  @Test
  fun anUnreadableTextIsNotLogged() {
    stored.text = "[{\"file\":\"Main.java\",\"text\":\"my typed te"
    val log = ByteArrayOutputStream()
    val before = System.out
    System.setOut(PrintStream(log))
    try {
      assertEquals(emptyList(), testConnectController(stored).lostEdits)
    } finally {
      System.setOut(before)
    }
    assertContains(log.toString(), "can't be read")
    assertFalse("my typed" in log.toString())
    assertFalse("typed in" in editOf("Main.java").toString())
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/689
   *
   * The files' texts are kept with the address they belong to, over the next start, until Discard.
   */
  @Test
  fun theFilesTextsAreKeptWithTheirAddress() {
    unconfirmed = listOf("Main.java")
    val folder = Files.createTempDirectory("kept-edits").toFile()
    val kept =
      KeptEdit(
        "link:127.0.0.1:1",
        "/work/Main.java",
        "",
        "typed in Main.java",
        null,
        "/work",
        listOf(editOf("Main.java")),
      )
    val controller = connected(testConnectController(stored, KeptEdits(folder)))
    fakeBackend.connectionDown(true)
    val deadline = System.nanoTime() + 5_000_000_000
    while (KeptEdits(folder).read().isEmpty() && System.nanoTime() < deadline) Thread.sleep(10)
    assertEquals(listOf(kept), KeptEdits(folder).read())
    // One of the two stores has it, or the message would show it twice.
    assertTrue(stored.text.isNullOrEmpty())
    onMain { controller.leave() }
    fakeBackend.settle()
    onMain {}
    assertEquals(listOf(kept), KeptEdits(folder).read())
    controller.close()

    val next = testConnectController(stored, KeptEdits(folder))
    assertEquals(listOf(kept), next.screenState().keptEdits)
    onMain { next.discardEdits() }
    assertEquals(emptyList(), folder.listFiles()?.toList())
    next.close()
    folder.delete()
  }
}
