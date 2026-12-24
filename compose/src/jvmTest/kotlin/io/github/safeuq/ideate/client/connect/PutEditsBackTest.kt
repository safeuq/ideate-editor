package io.github.safeuq.ideate.client.connect

import io.github.safeuq.ideate.client.connection.ClientCertificate
import io.github.safeuq.ideate.client.session.LostEdit
import io.github.safeuq.ideate.client.session.PutBack
import io.github.safeuq.ideate.client.testing.FakeBackend
import io.github.safeuq.ideate.client.testing.addSolution
import java.io.File
import java.nio.file.Files
import java.util.concurrent.CopyOnWriteArrayList
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain

/** Kept edits and the connections they go back over (docs/plans/unconfirmed-edits.md). */
@OptIn(ExperimentalCoroutinesApi::class)
class PutEditsBackTest {
  private val fakeBackend = FakeBackend()
  private val folder: File = Files.createTempDirectory("kept-edits").toFile()
  /** Each file asked for, and whether a merge was allowed. */
  private val asked = CopyOnWriteArrayList<Pair<String, Boolean>>()
  private var answer: suspend () -> PutBack = { PutBack.Done(3) }
  /** Completed once the backend has saved the file. */
  private var saved = CompletableDeferred(Unit)

  @BeforeTest
  fun start() {
    Dispatchers.setMain(Dispatchers.Default.limitedParallelism(1))
    fakeBackend.backend {
      it.addSolution(1, "/work/demo").isLoaded.set(true)
      it.addSolution(2, "/work/beta").isLoaded.set(true)
    }
    fakeBackend.settle()
  }

  @AfterTest
  fun stop() {
    fakeBackend.close()
    Dispatchers.resetMain()
    folder.deleteRecursively()
  }

  private fun onMain(action: () -> Unit) = runBlocking(Dispatchers.Main) { action() }

  private fun edit(address: String, name: String = "Main.java") =
    KeptEdit(
      address,
      "/work/demo/$name",
      "a",
      "a b",
      null,
      "/work/demo",
      listOf(LostEdit(name, 1, "b")),
    )

  private fun keep(vararg edits: KeptEdit) {
    KeptEdits(folder).write(edits.toList())
  }

  private fun stored() = KeptEdits(folder).read()

  private fun controller() =
    testConnectController(storedKeptEdits = KeptEdits(folder)).also { controller ->
      controller.newSession = { link, _, _, _, _, _, _, onAccepted ->
        onAccepted(ClientCertificate.create(link, "test"))
        fakeBackend.session("/work/demo")
      }
      controller.putBack = { _, edit, mayMerge ->
        asked += edit.path to mayMerge
        answer()
      }
      controller.awaitSaved = { _, _ -> saved.await() }
    }

  /** Connects over a join link and, as the screen does, says that the project is loaded. */
  private fun ConnectController.connect() {
    onMain { connectLink("tcp://127.0.0.1:1#jt=e29d662f&fp=A7FD8A50", openFile = null) }
    waitUntil("loaded") { isAccepted && session?.state?.value?.loaded == true }
    onMain { putEditsBack() }
    onMain {}
  }

  private fun waitUntil(what: String, condition: () -> Boolean) {
    val deadline = System.nanoTime() + 10_000_000_000
    while (!condition()) {
      assertTrue(System.nanoTime() < deadline, "Not $what")
      Thread.sleep(10)
    }
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/689
   *
   * A join link's address can be another machine's next time: the same path there gets nothing
   * until Restore, which counts once and never merges.
   */
  @Test
  fun overAJoinLinkNothingGoesBackBeforeRestore() {
    keep(edit("link:127.0.0.1:1"))
    val controller = controller()
    controller.connect()
    assertEquals(emptyList(), asked.toList())
    assertEquals(1, controller.editsToDecide.size)

    onMain { controller.restoreEdits() }
    waitUntil("put back") { controller.keptEdits.isEmpty() }
    assertEquals(listOf("/work/demo/Main.java" to false), asked.toList())
    assertEquals(emptyList(), stored())
    waitUntil("told") { controller.session!!.balloons.balloons.value.isNotEmpty() }
    val balloon = controller.session!!.balloons.balloons.value.single().balloon
    assertContains(balloon.content, ">Main.java</a>")
    controller.close()
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/689
   *
   * Restore before connecting waits for the project, also over the next start; an SSH host's edits
   * don't go into the same path of another machine, and OK doesn't delete them.
   */
  @Test
  fun editsWaitForTheirOwnMachine() {
    keep(edit("link:127.0.0.1:1"), edit("ssh:me@mac.local", "notes.md"))
    val before = controller()
    assertEquals(listOf("Main.java"), before.editsToDecide.keys.map { it.edits.single().file })
    assertEquals("…/demo", before.restoredLaterIn(before.editsToDecide.keys))
    onMain {
      before.restoreEdits()
      before.lostEditsRead()
    }
    assertEquals(emptyMap(), before.editsToDecide)
    assertEquals(2, before.waitingEdits.size)
    before.close()

    val controller = controller()
    controller.connect()
    waitUntil("put back") { controller.keptEdits.size == 1 }
    assertEquals(listOf("/work/demo/Main.java" to false), asked.toList())
    assertEquals(listOf("ssh:me@mac.local"), stored().map { it.address })
    onMain { controller.discardEdits() }
    assertEquals(emptyList(), stored())
    controller.close()
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/689
   *
   * An SSH host's edits go back by themselves, each project's once it is shown, also when it isn't
   * the one the connection was opened with.
   */
  @Test
  fun eachProjectOfAHostGetsItsEdits() {
    val address = "ssh:me@mac.local"
    keep(edit(address), edit(address, "notes.md").copy(project = "/work/beta"))
    val controller = controller()
    onMain {
      controller.connectSsh(
        "tcp://127.0.0.1:1#jt=e29d662f&fp=A7FD8A50",
        "/work/demo",
        "me@mac.local",
        tunnel = null,
      )
    }
    waitUntil("loaded") {
      controller.isAccepted && controller.session?.state?.value?.loaded == true
    }
    onMain { controller.putEditsBack() }
    waitUntil("put back") { controller.keptEdits.size == 1 }
    assertEquals(listOf("/work/demo/Main.java" to true), asked.toList())

    onMain { controller.showProject("/work/beta") }
    waitUntil("beta shown") {
      val state = controller.session!!.state.value
      state.shownProject == "/work/beta" && state.loaded
    }
    onMain { controller.putEditsBack() }
    waitUntil("put back in beta") { controller.keptEdits.isEmpty() }
    controller.close()
  }

  /** [outcome] at each connection: OK closes the message and nothing else, Discard deletes. */
  private fun okKeepsTheCopy(outcome: PutBack) {
    val kept = edit("ssh:me@mac.local")
    keep(kept)
    answer = { outcome }
    val controller = controller()
    for (connection in 1..2) {
      onMain {
        controller.connectSsh(
          "tcp://127.0.0.1:1#jt=e29d662f&fp=A7FD8A50",
          "/work/demo",
          "me@mac.local",
          tunnel = null,
        )
      }
      waitUntil("loaded") {
        controller.isAccepted && controller.session?.state?.value?.loaded == true
      }
      onMain { controller.putEditsBack() }
      waitUntil("answered") { controller.editsToDecide == mapOf(kept to outcome) }
      assertEquals(emptyList(), controller.waitingEdits)
      onMain { controller.lostEditsRead() }
      // The screen asks again whenever the shown project's state changes.
      onMain { controller.putEditsBack() }
      onMain {}
      assertEquals(emptyMap(), controller.editsToDecide)
      assertEquals(connection, asked.size)
      assertEquals(listOf(kept), stored())
      onMain { controller.leave() }
      assertEquals(emptyMap(), controller.editsToDecide)
      assertEquals(listOf(kept), controller.waitingEdits)
    }
    onMain { controller.discardEdits() }
    assertEquals(emptyList(), stored())
    controller.close()
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/689
   *
   * OK deleted the kept copy, also text the message never showed.
   */
  @Test fun okKeepsWhatIsInConflict() = okKeepsTheCopy(PutBack.Conflict("x"))

  /** Bug: https://github.com/safeuq/ideate-editor/issues/689 */
  @Test fun okKeepsWhatHasNoFile() = okKeepsTheCopy(PutBack.Missing)

  /** Bug: https://github.com/safeuq/ideate-editor/issues/689 */
  @Test fun okKeepsWhatIsReadOnly() = okKeepsTheCopy(PutBack.ReadOnly)

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/689
   *
   * OK on the connect page counts for the next connection too; the one after it asks again.
   */
  @Test
  fun aLinksEditsAreAskedAboutOncePerConnection() {
    keep(edit("link:127.0.0.1:1"))
    val controller = controller()
    assertEquals(1, controller.editsToDecide.size)
    onMain { controller.lostEditsRead() }
    assertEquals(1, controller.waitingEdits.size)
    controller.connect()
    assertEquals(emptyMap(), controller.editsToDecide)
    onMain { controller.leave() }
    controller.connect()
    assertEquals(1, controller.editsToDecide.size)
    assertEquals(emptyList(), asked.toList())
    controller.close()
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/689
   *
   * The connection ends before the backend confirmed: nothing is deleted, and the user is asked
   * again.
   */
  @Test
  fun anUnansweredRestoreIsAskedAgain() {
    keep(edit("link:127.0.0.1:1"))
    answer = { CompletableDeferred<PutBack>().await() }
    val controller = controller()
    controller.connect()
    onMain { controller.restoreEdits() }
    waitUntil("asked") { asked.isNotEmpty() }
    assertEquals(emptyMap(), controller.editsToDecide)
    onMain { controller.leave() }
    waitUntil("asked again") { controller.editsToDecide.size == 1 }
    assertEquals(listOf(false), stored().map { it.restore })
    controller.close()
  }

  /** [outcome]'s copy goes once its file is saved, not before. */
  private fun theCopyStaysUntilTheFileIsSaved(outcome: PutBack) {
    keep(edit("link:127.0.0.1:1"))
    answer = { outcome }
    saved = CompletableDeferred()
    val controller = controller()
    controller.connect()
    onMain { controller.restoreEdits() }
    waitUntil("asked") { asked.isNotEmpty() }
    // Whenever the project's state changes the screen asks again: it must not go in twice.
    repeat(3) { onMain { controller.putEditsBack() } }
    assertEquals(1, asked.size)
    assertEquals(1, stored().size)
    assertEquals(emptyMap(), controller.editsToDecide)

    saved.complete(Unit)
    waitUntil("deleted") { controller.keptEdits.isEmpty() }
    onMain {}
    assertEquals(emptyList(), stored())
    controller.close()
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/722
   *
   * The backend confirmed the text and was killed before it saved: the text was nowhere any more.
   */
  @Test
  fun theCopyOfWhatWentInStaysUntilTheFileIsSaved() =
    theCopyStaysUntilTheFileIsSaved(PutBack.Done(3))

  /** Bug: https://github.com/safeuq/ideate-editor/issues/722 */
  @Test
  fun theCopyOfWhatWasThereStaysUntilTheFileIsSaved() =
    theCopyStaysUntilTheFileIsSaved(PutBack.Already)

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/722
   *
   * The connection ends before the save: the copy is tried again at the next one.
   */
  @Test
  fun anUnsavedEditGoesBackAgain() {
    keep(edit("link:127.0.0.1:1"))
    saved = CompletableDeferred()
    val controller = controller()
    controller.connect()
    onMain { controller.restoreEdits() }
    waitUntil("told") { controller.session!!.balloons.balloons.value.isNotEmpty() }
    onMain { controller.leave() }
    waitUntil("asked again") { controller.editsToDecide.size == 1 }
    assertEquals(1, stored().size)
    controller.close()
  }
}
