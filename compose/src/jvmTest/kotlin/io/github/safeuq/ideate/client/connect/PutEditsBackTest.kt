package io.github.safeuq.ideate.client.connect

import com.intellij.diff.util.Side
import io.github.safeuq.ideate.client.IdeateBundle
import io.github.safeuq.ideate.client.connection.ClientCertificate
import io.github.safeuq.ideate.client.session.CreatedFile
import io.github.safeuq.ideate.client.session.FileNow
import io.github.safeuq.ideate.client.session.LostEdit
import io.github.safeuq.ideate.client.session.PutBack
import io.github.safeuq.ideate.client.session.Restored
import io.github.safeuq.ideate.client.session.UnconfirmedFile
import io.github.safeuq.ideate.client.session.restoredEdits
import io.github.safeuq.ideate.client.session.sha256
import io.github.safeuq.ideate.client.testing.FakeBackend
import io.github.safeuq.ideate.client.testing.MemoryText
import io.github.safeuq.ideate.client.testing.addSolution
import io.github.safeuq.ideate.client.ui.MergeWork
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
import kotlinx.serialization.json.Json

/** Kept edits and the connections they go back over (docs/plans/unconfirmed-edits.md). */
@OptIn(ExperimentalCoroutinesApi::class)
class PutEditsBackTest {
  private val fakeBackend = FakeBackend()
  private val folder: File = Files.createTempDirectory("kept-edits").toFile()
  /** Each file asked for, and whether a merge was allowed. */
  private val asked = CopyOnWriteArrayList<Pair<String, Boolean>>()
  private var answer: suspend () -> PutBack = { PutBack.Done(3) }
  /** Completed once the backend has saved the file, or failed to. */
  private var saved = CompletableDeferred<PutBack>(PutBack.Already)
  private var file: FileNow = FileNow.Text("a", "a", isWritable = true)
  /** What the user's answer to "Clear Read-Only Status" comes to. */
  private var becomesWritable = false
  private val created = CopyOnWriteArrayList<Pair<String, String>>()
  private var creating = CreatedFile.THERE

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

  /** Read where they are written: a file that is being replaced can't be read. */
  private fun stored() = runBlocking(Dispatchers.Main) { KeptEdits(folder).read() }

  private fun controller(stored: StoredText? = null) =
    testConnectController(stored, KeptEdits(folder)).also { controller ->
      controller.newSession = { link, _, _, _, _, _, _, onAccepted ->
        onAccepted(ClientCertificate.create(link, "test"))
        fakeBackend.session("/work/demo")
      }
      controller.putBack = { _, edit, mayMerge ->
        asked += edit.path to mayMerge
        answer()
      }
      controller.awaitSaved = { _, _, onWritten ->
        saved.await().also { if (it == PutBack.Already) onWritten() }
      }
      controller.fileNow = { _, _ -> file }
      controller.makeWritable = { _, _ -> becomesWritable }
      controller.createFile = { _, path, project ->
        created += path to project
        creating
      }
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

  /** The merge window, once its texts are compared. */
  private fun ConnectController.merge(): MergeWork {
    waitUntil("in the merge window") { merges.size == 1 }
    onMain {}
    return merges.single().second.also { runBlocking { it.compare() } }
  }

  private val MergeWork.result
    get() = round!!.editor.session.text

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/727
   *
   * A join link's address can be another machine's next time: the same path there gets nothing
   * before Apply, and the merge window says why it asks.
   */
  @Test
  fun overAJoinLinkNothingGoesInBeforeApply() {
    keep(edit("link:127.0.0.1:1").copy(savedHash = sha256("a")))
    val controller = controller()
    controller.connect()
    val work = controller.merge()
    assertEquals(emptyList(), asked.toList())
    assertEquals(IdeateBundle.message("merge.other.computer"), work.note)
    assertEquals(null, work.failure)
    // The file is as it was: its text on the left, the result has the change already.
    assertEquals("a" to "a b", work.round!!.left.text to work.result)

    onMain { controller.applyMerge(work, work.result) }
    waitUntil("saved") { stored().isEmpty() }
    assertEquals(listOf("/work/demo/Main.java" to false), asked.toList())
    assertEquals(emptyList(), controller.merges)
    controller.close()
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/727
   *
   * What is on disk already needs no window, also over a join link. In the open tab alone it isn't
   * safe yet, and one character less is another text.
   */
  @Test
  fun onlyWhatIsOnDiskNeedsNoWindow() {
    val kept = edit("link:127.0.0.1:1").copy(savedHash = sha256("a"))
    keep(kept)
    file = FileNow.Text("a b", "a b", isWritable = true)
    val controller = controller()
    controller.connect()
    waitUntil("deleted") { stored().isEmpty() }
    assertEquals(emptyList(), controller.merges)
    controller.close()

    for ((text, onDisk) in listOf("a b" to "a", "a " to "a ")) {
      keep(kept)
      file = FileNow.Text(text, onDisk, isWritable = true)
      val next = controller()
      next.connect()
      next.merge()
      assertEquals(listOf(kept), stored(), "'$text', on disk '$onDisk'")
      next.close()
    }
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/727
   *
   * The open tab has the kept text, the file doesn't: Apply has nothing to change, but the copy
   * stays until that is saved.
   */
  @Test
  fun whatOnlyTheTabHasIsStillSaved() {
    keep(edit("link:127.0.0.1:1").copy(savedHash = sha256("a")))
    file = FileNow.Text("a b", "a", isWritable = true)
    saved = CompletableDeferred()
    answer = { PutBack.Already }
    val controller = controller()
    controller.connect()
    val work = controller.merge()
    onMain { controller.applyMerge(work, work.result) }
    waitUntil("asked") { asked.isNotEmpty() }
    assertEquals(1, stored().size)
    saved.complete(PutBack.Already)
    waitUntil("saved") { stored().isEmpty() }
    controller.close()
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/727
   *
   * `X` was confirmed and never on disk. The result must not start without it, as if someone had
   * deleted it.
   */
  @Test
  fun aLineThatWasNeverSavedIsNoDeletion() {
    val kept = edit("link:127.0.0.1:1").copy(base = "X\n1", result = "X\n1\nc")
    keep(kept.copy(savedHash = sha256("1")))
    file = FileNow.Text("1", "1", isWritable = true)
    val controller = controller()
    controller.connect()
    assertContains(controller.merge().result, "X")
    controller.close()
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/689
   *
   * An SSH host's edits don't go into the same path of another machine, and wait there.
   */
  @Test
  fun editsWaitForTheirOwnMachine() {
    val kept = edit("ssh:me@mac.local", "notes.md")
    keep(kept)
    val controller = controller()
    controller.connect()
    assertEquals(emptyList(), asked.toList())
    assertEquals(emptyList(), controller.merges)
    assertEquals(listOf(kept), stored())
    assertEquals(listOf(kept), controller.screenState().keptEdits)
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
      state.project.shownProject == "/work/beta" && state.loaded
    }
    onMain { controller.putEditsBack() }
    waitUntil("put back in beta") { controller.keptEdits.isEmpty() }
    controller.close()
  }

  private fun ConnectController.connectOverSsh() {
    onMain {
      connectSsh(
        "tcp://127.0.0.1:1#jt=e29d662f&fp=A7FD8A50",
        "/work/demo",
        "me@mac.local",
        tunnel = null,
      )
    }
    waitUntil("loaded") { isAccepted && session?.state?.value?.loaded == true }
    onMain { putEditsBack() }
  }

  /** [outcome] at each connection: closing the window keeps the text, once per connection. */
  private fun closingKeepsTheCopy(outcome: PutBack, check: (MergeWork) -> Unit) {
    val kept = edit("ssh:me@mac.local").copy(savedHash = sha256("a"))
    keep(kept)
    answer = { outcome }
    val controller = controller()
    for (connection in 1..2) {
      controller.connectOverSsh()
      val work = controller.merge()
      assertEquals(null, work.note)
      check(work)
      onMain { controller.closeMerge(work) }
      // The screen asks again whenever the shown project's state changes.
      onMain { controller.putEditsBack() }
      onMain {}
      assertEquals(emptyList(), controller.merges)
      assertEquals(connection, asked.size)
      assertEquals(listOf(kept), stored())
      onMain { controller.leave() }
      assertEquals(listOf(kept), controller.screenState().keptEdits)
    }
    controller.close()
  }

  /** Bug: https://github.com/safeuq/ideate-editor/issues/727 */
  @Test
  fun aDeletedFileShowsTheKeptText() {
    file = FileNow.Missing
    closingKeepsTheCopy(PutBack.Missing) { work ->
      assertTrue(work.isDeleted)
      assertEquals("" to "a b", work.round!!.left.text to work.result)
    }
  }

  /** Bug: https://github.com/safeuq/ideate-editor/issues/727 */
  @Test
  fun aReadOnlyFileShowsBothTexts() {
    file = FileNow.Text("a", "a", isWritable = false)
    closingKeepsTheCopy(PutBack.ReadOnly) { work ->
      assertEquals(IdeateBundle.message("merge.read.only", "Main.java"), work.failure)
      assertEquals("a" to "a b", work.round!!.left.text to work.result)
    }
  }

  /** Bug: https://github.com/safeuq/ideate-editor/issues/727 */
  @Test
  fun aRefusedEditShowsBothTexts() =
    closingKeepsTheCopy(PutBack.Refused) { work ->
      assertEquals(IdeateBundle.message("merge.refused"), work.failure)
    }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/727
   *
   * A file that can't be read has no text for the window: the notification has the kept one.
   */
  @Test
  fun aFileThatCannotBeReadIsToldOfOnce() {
    val kept = edit("ssh:me@mac.local")
    keep(kept)
    answer = { PutBack.Refused }
    file = FileNow.Unreadable
    val controller = controller()
    controller.connectOverSsh()
    waitUntil("told") { controller.session!!.balloons.balloons.value.isNotEmpty() }
    onMain { controller.putEditsBack() }
    onMain {}
    assertEquals(1, asked.size)
    onMain { controller.session!!.balloons.balloons.value.single().balloon.actions.single().run() }
    assertEquals(listOf(kept), controller.shownText!!.kept)
    onMain { controller.discard(controller.shownText!!) }
    assertEquals(emptyList(), stored())
    controller.close()
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/727
   *
   * Apply asks for a read-only file to be made writable. After a No the window stays, with the
   * reason, and the text stays kept.
   */
  @Test
  fun applyAsksToMakeTheFileWritable() {
    keep(edit("ssh:me@mac.local").copy(savedHash = sha256("a")))
    file = FileNow.Text("a", "a", isWritable = false)
    // Asked at the connection, at each Apply, and again once the file is writable.
    answer = { if (asked.size == 4) PutBack.Done(0) else PutBack.ReadOnly }
    val controller = controller()
    controller.connectOverSsh()
    val work = controller.merge()
    onMain { controller.applyMerge(work, work.result) }
    waitUntil("refused") { asked.size == 2 && !work.isApplying }
    assertEquals(IdeateBundle.message("merge.read.only", "Main.java"), work.failure)
    assertEquals(work, controller.merges.single().second)
    assertEquals(1, stored().size)

    becomesWritable = true
    onMain { controller.applyMerge(work, work.result) }
    waitUntil("saved") { stored().isEmpty() }
    assertEquals(emptyList(), controller.merges)
    controller.close()
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/727
   *
   * Apply makes an empty file and puts the text in as any other edit. While something is in the way
   * the window stays open and says so.
   */
  @Test
  fun applyCreatesADeletedFileAgain() {
    keep(edit("ssh:me@mac.local"))
    file = FileNow.Missing
    answer = { PutBack.Missing }
    val controller = controller()
    controller.connectOverSsh()
    val work = controller.merge()
    for ((outcome, key) in
      listOf(
        CreatedFile.NAME_TAKEN to IdeateBundle.message("merge.name.taken", "Main.java"),
        CreatedFile.NO_FOLDER to IdeateBundle.message("merge.no.folder", "Main.java"),
        CreatedFile.FAILED to IdeateBundle.message("merge.not.created", "Main.java"),
      )) {
      creating = outcome
      onMain { controller.applyMerge(work, work.result) }
      waitUntil("refused") { work.failure == key && !work.isApplying }
      assertTrue(work.isDeleted)
      assertEquals(1, asked.size)
      assertEquals("" to "a b", stored().single().let { it.base to it.result })
    }

    creating = CreatedFile.THERE
    answer = { PutBack.Done(0) }
    onMain { controller.applyMerge(work, work.result) }
    waitUntil("saved") { stored().isEmpty() }
    assertEquals("/work/demo/Main.java" to "/work/demo", created.last())
    assertEquals(4, created.size)
    controller.close()
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/727
   *
   * The connection drops after the empty file was made and before the text was in it: it is still
   * kept, and goes into the empty file at the next connection, as the user applied it. A file that
   * has any text by then gets nothing: the merge window opens.
   */
  @Test
  fun anEmptyFileGetsItsTextAtTheNextConnection() {
    keep(edit("ssh:me@mac.local"))
    file = FileNow.Missing
    answer = { PutBack.Missing }
    val controller = controller()
    controller.connectOverSsh()
    val work = controller.merge()
    answer = { CompletableDeferred<PutBack>().await() }
    onMain { controller.applyMerge(work, work.result) }
    waitUntil("sent") { asked.size == 2 }
    onMain { controller.leave() }
    val kept = stored().single()
    assertEquals(listOf("", "a b", sha256("")), listOf(kept.base, kept.result, kept.savedHash))
    assertTrue(
      restoredEdits("", kept.base, kept.result, kept.savedHash) is Restored.Changes,
    )
    for (now in listOf("a", "c", "a b c", "c\na b")) assertEquals(
      Restored.Conflict,
      restoredEdits(now, kept.base, kept.result, kept.savedHash),
      now,
    )
    answer = { PutBack.Conflict("c") }
    file = FileNow.Text("c", "c", isWritable = true)
    controller.connectOverSsh()
    val again = controller.merge()
    assertEquals("c", again.round!!.left.text)
    onMain { controller.closeMerge(again) }
    assertEquals(listOf(kept), stored())
    onMain { controller.leave() }

    answer = { PutBack.Done(0) }
    controller.connectOverSsh()
    waitUntil("put back") { stored().isEmpty() }
    controller.close()
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/727
   *
   * A folder with the file's name is read as an empty text, so the file is looked at again.
   */
  @Test
  fun aFolderWithTheFilesNameCountsAsADeletedFile() {
    keep(edit("ssh:me@mac.local"))
    file = FileNow.Missing
    answer = { PutBack.Conflict("") }
    val controller = controller()
    controller.connectOverSsh()
    assertTrue(controller.merge().isDeleted)
    controller.close()
  }

  /** Bug: https://github.com/safeuq/ideate-editor/issues/727 */
  @Test
  fun aFileThatStaysDeletedDropsTheKeptText() {
    keep(edit("ssh:me@mac.local"))
    file = FileNow.Missing
    answer = { PutBack.Missing }
    val controller = controller()
    controller.connectOverSsh()
    val work = controller.merge()
    onMain { controller.keepDeleted(work) }
    assertEquals(emptyList(), stored())
    assertEquals(emptyList(), controller.merges)
    assertEquals(emptyList(), created.toList())
    controller.close()
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/727
   *
   * The file is deleted while the user merges: the result so far is what Apply creates it with.
   */
  @Test
  fun aFileDeletedDuringTheMergeCanStillBeCreated() {
    keep(edit("ssh:me@mac.local"))
    answer = { PutBack.Conflict("a c") }
    val controller = controller()
    controller.connectOverSsh()
    val work = controller.merge()
    onMain { work.round!!.act { acceptAll(Side.RIGHT) } }
    answer = { PutBack.Missing }
    onMain { controller.applyMerge(work, work.result) }
    waitUntil("deleted") { work.isDeleted && !work.isApplying }
    assertEquals("" to "a b", work.round!!.left.text to work.result)
    assertEquals(emptyList(), created.toList())
    assertEquals(1, stored().size)
    controller.close()
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/727
   *
   * Text that is only kept as it was typed can't go into the file: one notification per connection
   * shows it, and it stays until it is discarded.
   */
  @Test
  fun typedTextAloneIsShownInANotification() {
    val text = LostEdit("Main.java", 1, "a very", shortened = true)
    val store = MemoryText(Json.encodeToString(listOf(text)))
    val controller = controller(store)
    assertEquals(listOf(text), controller.screenState().lostEdits)
    for (connection in 1..2) {
      controller.connect()
      onMain { controller.putEditsBack() }
      val balloon = controller.session!!.balloons.balloons.value.single().balloon
      assertEquals(
        IdeateBundle.message("connect.kept.edits.shortened", "Main.java"),
        balloon.content,
      )
      onMain { balloon.actions.single().run() }
      assertEquals(listOf(text), controller.shownText!!.typed)
      onMain { controller.session!!.balloons.remove(balloon) }
      onMain { controller.putEditsBack() }
      assertEquals(emptyList(), controller.session!!.balloons.balloons.value.toList())
      if (connection == 1) onMain { controller.leave() }
    }
    onMain { controller.discard(controller.shownText!!) }
    assertEquals(emptyList(), controller.screenState().lostEdits)
    controller.close()
  }

  /** Bug: https://github.com/safeuq/ideate-editor/issues/689 */
  @Test
  fun anUnansweredPutBackIsTriedAgain() {
    keep(edit("ssh:me@mac.local"))
    answer = { CompletableDeferred<PutBack>().await() }
    val controller = controller()
    for (connection in 1..2) {
      controller.connectOverSsh()
      waitUntil("asked") { asked.size == connection }
      onMain { controller.leave() }
    }
    assertEquals(1, stored().size)
    controller.close()
  }

  /** [outcome]'s copy goes once its file is saved, not before. */
  private fun theCopyStaysUntilTheFileIsSaved(outcome: PutBack) {
    keep(edit("ssh:me@mac.local"))
    answer = { outcome }
    saved = CompletableDeferred()
    val controller = controller()
    controller.connectOverSsh()
    waitUntil("asked") { asked.isNotEmpty() }
    // Whenever the project's state changes the screen asks again: it must not go in twice.
    repeat(3) { onMain { controller.putEditsBack() } }
    assertEquals(1, asked.size)
    assertEquals(1, stored().size)
    assertEquals(emptyList(), controller.merges)

    saved.complete(PutBack.Already)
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
   * The backend took the text but couldn't write the file: the merge window opens, and Apply tries
   * once more.
   */
  @Test
  fun aFailedSaveOpensTheMergeWindow() {
    val kept = edit("ssh:me@mac.local").copy(savedHash = sha256("a"))
    keep(kept)
    saved = CompletableDeferred(PutBack.ReadOnly)
    file = FileNow.Text("a", "a", isWritable = false)
    val controller = controller()
    controller.connectOverSsh()
    val work = controller.merge()
    assertEquals(IdeateBundle.message("merge.read.only", "Main.java"), work.failure)
    assertEquals(listOf(kept), stored())
    // Fails again: the window is still there.
    onMain { controller.applyMerge(work, work.result) }
    waitUntil("failed again") { asked.size == 2 && !work.isApplying }
    assertEquals(work, controller.merges.single().second)
    saved = CompletableDeferred(PutBack.Already)
    onMain { controller.applyMerge(work, work.result) }
    waitUntil("saved") { stored().isEmpty() }
    assertEquals(3, asked.size)
    controller.close()
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/722
   *
   * The connection ends before the save: the copy is tried again at the next one.
   */
  @Test
  fun anUnsavedEditGoesBackAgain() {
    keep(edit("ssh:me@mac.local"))
    saved = CompletableDeferred()
    val controller = controller()
    controller.connectOverSsh()
    waitUntil("told") { controller.session!!.balloons.balloons.value.isNotEmpty() }
    onMain { controller.leave() }
    controller.connectOverSsh()
    waitUntil("asked again") { asked.size == 2 }
    assertEquals(1, stored().size)
    controller.close()
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/690
   *
   * Edits in the same places open the merge window. Its result goes into the file only while that
   * still has the text it was merged with; else the merge goes on with the new one.
   */
  @Test
  fun aConflictIsMergedAndTheResultGoesIntoTheFile() {
    keep(edit("ssh:me@mac.local"))
    val controller = controller()
    val sent = CopyOnWriteArrayList<List<Any?>>()
    controller.putBack = { _, edit, mayMerge ->
      sent += listOf(edit.base, edit.result, edit.savedHash, mayMerge)
      answer()
    }
    answer = { PutBack.Conflict("a c") }
    controller.connectOverSsh()
    waitUntil("in conflict") { controller.merges.size == 1 }
    val work = controller.merges.single().second
    runBlocking { work.compare() }
    onMain { work.round!!.act { accept(0, Side.LEFT) } }
    onMain { work.round!!.act { accept(0, Side.RIGHT) } }
    // While the user merges, the same edit isn't tried again.
    onMain { controller.putEditsBack() }
    onMain {}
    assertEquals(1, sent.size)

    answer = { PutBack.Conflict("a d") }
    onMain { controller.applyMerge(work, work.round!!.editor.session.text) }
    waitUntil("in a new round") { work.isNewRound && !work.isApplying }
    // The result is kept from here on, not the text from before the merge.
    assertEquals("a c" to "a c\na b", stored().single().let { it.base to it.result })
    assertEquals(listOf<Any?>("a c", "a c\na b", null, false), sent.last())
    assertEquals("a d", work.round!!.left.text)
    assertEquals("a c\na b", work.round!!.right.text)
    assertEquals(1, stored().size)

    answer = { PutBack.ReadOnly }
    onMain { controller.applyMerge(work, "a d e") }
    waitUntil("refused") { work.failure != null && !work.isApplying }
    assertEquals(1, stored().size)

    // The backend has it, but not on disk yet: the result is still kept, once.
    saved = CompletableDeferred()
    answer = { PutBack.Done(0) }
    onMain { controller.applyMerge(work, "a d e") }
    waitUntil("applied") { sent.size == 4 }
    onMain { controller.putEditsBack() }
    onMain {}
    assertEquals(4, sent.size)
    assertEquals("a d" to "a d e", stored().single().let { it.base to it.result })
    saved.complete(PutBack.Already)
    waitUntil("saved") { stored().isEmpty() }
    controller.close()
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/690
   *
   * Closed without Apply, the edit stays kept and nobody is asked again over this connection. The
   * next one opens the window again, and a merge that is open when it ends goes on.
   */
  @Test
  fun aMergeThatIsClosedKeepsTheEdit() {
    keep(edit("ssh:me@mac.local"))
    val controller = controller()
    answer = { PutBack.Conflict("a c") }
    controller.connectOverSsh()
    waitUntil("in conflict") { controller.merges.size == 1 }
    val work = controller.merges.single().second
    onMain { controller.closeMerge(work) }
    onMain { controller.putEditsBack() }
    onMain {}
    assertEquals(emptyList(), controller.merges)
    assertEquals(1, asked.size)
    assertEquals(1, stored().size)

    onMain { controller.leave() }
    controller.connectOverSsh()
    waitUntil("in conflict again") { controller.merges.size == 1 }
    val open = controller.merges.single().second
    runBlocking { open.compare() }
    onMain { open.round!!.act { acceptAll(Side.RIGHT) } }
    onMain { controller.leave() }
    controller.connectOverSsh()
    onMain {}
    assertEquals(2, asked.size)
    assertEquals("a b", controller.merges.single().second.round!!.editor.session.text)
    onMain { controller.discardEdits() }
    assertEquals(emptyList(), controller.merges)
    controller.close()
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/690
   *
   * The connection drops after Apply and before the backend confirmed it: the result goes back at
   * the next one, once, and the text from before the merge is gone.
   */
  @Test
  fun aResultThatWasAppliedButNotConfirmedComesBack() {
    keep(edit("ssh:me@mac.local"))
    val controller = controller()
    val sent = CopyOnWriteArrayList<Pair<String, String>>()
    controller.putBack = { _, edit, _ ->
      sent += edit.base to edit.result
      answer()
    }
    answer = { PutBack.Conflict("a c") }
    controller.connectOverSsh()
    waitUntil("in conflict") { controller.merges.size == 1 }
    val work = controller.merges.single().second
    runBlocking { work.compare() }
    answer = { CompletableDeferred<PutBack>().await() }
    onMain { controller.applyMerge(work, "a b c") }
    waitUntil("sent") { sent.size == 2 }
    // Also what the next start finds.
    assertEquals("a c" to "a b c", stored().single().let { it.base to it.result })
    assertEquals(listOf("b "), stored().single().edits.map { it.text })

    answer = { PutBack.Done(0) }
    onMain { controller.leave() }
    assertEquals(emptyList(), controller.merges)
    controller.connectOverSsh()
    waitUntil("put back") { stored().isEmpty() }
    assertEquals(listOf("a" to "a b", "a c" to "a b c", "a c" to "a b c"), sent.toList())
    controller.close()
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/690
   *
   * The backend confirmed the result and was killed before it saved: the result goes back.
   */
  @Test
  fun aResultThatWasConfirmedButNotSavedComesBack() {
    keep(edit("ssh:me@mac.local"))
    val controller = controller()
    answer = { PutBack.Conflict("a c") }
    controller.connectOverSsh()
    waitUntil("in conflict") { controller.merges.size == 1 }
    val work = controller.merges.single().second
    runBlocking { work.compare() }
    saved = CompletableDeferred()
    answer = { PutBack.Done(0) }
    onMain { controller.applyMerge(work, "a b c") }
    waitUntil("confirmed") { asked.size == 2 }
    onMain { controller.leave() }
    assertEquals("a c" to "a b c", stored().single().let { it.base to it.result })

    saved = CompletableDeferred(PutBack.Already)
    controller.connectOverSsh()
    waitUntil("put back") { stored().isEmpty() }
    assertEquals(3, asked.size)
    controller.close()
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/690
   *
   * Accept Left takes the file as it is: that is the user's choice to drop what was typed, and
   * there is nothing to send.
   */
  @Test
  fun takingTheFilesSideDropsTheKeptText() {
    keep(edit("ssh:me@mac.local"))
    val controller = controller()
    answer = { PutBack.Conflict("a c") }
    controller.connectOverSsh()
    waitUntil("in conflict") { controller.merges.size == 1 }
    val work = controller.merges.single().second
    runBlocking { work.compare() }
    onMain { work.round!!.act { acceptAll(Side.LEFT) } }
    onMain { controller.applyMerge(work, "a c") }
    assertEquals(emptyList(), controller.merges)
    assertEquals(emptyList(), stored())
    assertEquals(1, asked.size)
    controller.close()
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/982
   *
   * Edits that waited for the user's answer about a file outside the project and can't be sent: the
   * merge window opens and nothing goes into the file by itself, also not after it was closed.
   */
  @Test
  fun refusedEditsOpenTheMergeWindow() {
    val controller = controller()
    controller.connect()
    val path = "/library/Main.java"
    file = FileNow.Text("a", "a", isWritable = true)
    controller.session!!
      .connection
      .editsRefused(UnconfirmedFile(path, 0, emptyList(), "a", "a b", sha256("a"), "/work/demo"))
    val work = controller.merge()
    assertEquals(path, work.path)
    assertEquals("a" to "a b", work.round!!.left.text to work.result)
    assertEquals(IdeateBundle.message("merge.refused"), work.failure)
    onMain { controller.closeMerge(work) }
    onMain { controller.putEditsBack() }
    onMain {}
    assertEquals(emptyList(), asked.toList())
    assertEquals(listOf(path), stored().map { it.path })
    controller.close()
  }
}
