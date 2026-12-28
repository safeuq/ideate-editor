package io.github.safeuq.ideate.client.session

import com.jetbrains.rd.ide.model.RdApplyPatchRequest
import com.jetbrains.rd.ide.model.RdCallEditorActionRequest
import com.jetbrains.rd.ide.model.RdCmdItem
import com.jetbrains.rd.ide.model.RdFileEditorCompositeId
import com.jetbrains.rd.ide.model.RdFileEditorId
import com.jetbrains.rd.ide.model.RdFileIdOld
import com.jetbrains.rd.ide.model.RdPatch
import com.jetbrains.rd.ide.model.RdProjectId
import com.jetbrains.rd.ide.model.RdRequest
import com.jetbrains.rd.ide.model.documentsOperationModel
import com.jetbrains.rd.ide.model.requestResponseModel
import com.jetbrains.rd.ide.model.solutionModel
import io.github.safeuq.ideate.client.testing.FakeBackend
import io.github.safeuq.ideate.client.testing.addComposite
import io.github.safeuq.ideate.client.testing.addSolution
import io.github.safeuq.ideate.client.testing.openDocument
import io.github.safeuq.ideate.client.testing.setCompositeEditor
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.atomic.AtomicInteger
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * Real [ClientSession]s with their real `createModels`, on a fake backend in the test's process
 * (docs/plans/protocol-replay-tests.md, phase 1).
 */
class FakeBackendTest {
  private val fakeBackend = FakeBackend()

  @AfterTest fun closeBackend() = fakeBackend.close()

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/290
   *
   * One session makes its models on a silent backend.
   */
  @Test
  fun oneSessionMakesItsModelsOnASilentBackend() {
    val session = fakeBackend.session("/work/alpha")
    fakeBackend.settle()
    assertNull(session.state.value.connectionState.startFailure)
    assertNull(session.state.value.connectionState.failure)
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/128
   *
   * Two projects share one backend connection; row 118 part 2: before 9e3ddd1 the second session's
   * createModels failed (row 114).
   */
  @Test
  fun twoProjectsOnOneConnectionBothMakeTheirModels() {
    fakeBackend.backend { protocol ->
      protocol.addSolution(1, "/work/alpha")
      protocol.addSolution(2, "/work/beta")
    }
    fakeBackend.settle()
    val alpha = fakeBackend.session("/work/alpha")
    val beta = fakeBackend.session("/work/beta")
    fakeBackend.settle()
    for (session in listOf(alpha, beta)) {
      assertNull(session.state.value.connectionState.startFailure)
      assertNull(session.state.value.connectionState.failure)
      assertEquals(
        setOf("/work/alpha", "/work/beta"),
        session.state.value.project.openProjects.map { it.hostPath }.toSet(),
      )
    }
    assertEquals("/work/alpha", alpha.state.value.project.shownProject)
    assertEquals("/work/beta", beta.state.value.project.shownProject)
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/131
   *
   * A project closed while it shared the connection marks its session closed and drops its tree, so
   * the project opened again gets a new session whose tree rows expand.
   */
  @Test
  fun aClosedProjectsSessionIsNotUsedAgain() {
    fakeBackend.backend { protocol ->
      protocol.addSolution(1, "/work/alpha")
      protocol.addSolution(2, "/work/beta")
    }
    fakeBackend.settle()
    val alpha = fakeBackend.session("/work/alpha")
    val beta = fakeBackend.session("/work/beta")
    fakeBackend.settle()
    assertFalse(alpha.projectClosed, "alpha closed before its project was")
    fakeBackend.backend { protocol -> protocol.solutionModel.solutions.remove(1) }
    fakeBackend.settle()
    assertTrue(alpha.projectClosed, "alpha's session still counts as open")
    assertFalse(beta.projectClosed, "beta closed with alpha")
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/239
   *
   * Row 144: the backend stopping ended every project; the shown one switched to another.
   */
  @Test
  fun theConnectionEndingDoesNotSwitchProjects() {
    fakeBackend.backend { protocol ->
      protocol.addSolution(1, "/work/alpha")
      protocol.addSolution(2, "/work/beta")
    }
    fakeBackend.settle()
    val switches = CopyOnWriteArrayList<String>()
    val alpha = fakeBackend.session("/work/alpha") { switches += it }
    val beta = fakeBackend.session("/work/beta") { switches += it }
    fakeBackend.settle()
    assertEquals("/work/beta", beta.state.value.project.shownProject)
    fakeBackend.close()
    assertEquals(emptyList(), switches.toList())
    assertNull(alpha.state.value.connectionState.failure)
    assertNull(beta.state.value.connectionState.failure)
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/998
   *
   * Work that queues its next step each time, and sends nothing, is waited for to its end: a click
   * on a file takes three such steps before the client asks the backend for it.
   */
  @Test
  fun settleWaitsForWorkThatQueuesMore() {
    val done = AtomicInteger()
    fakeBackend.backend { protocol ->
      fun step() {
        Thread.sleep(1)
        if (done.incrementAndGet() < 50) protocol.scheduler.queue(::step)
      }
      protocol.scheduler.queue(::step)
    }
    fakeBackend.settle()
    assertEquals(50, done.get())
  }

  /** The patch an edit request carries, null for requests that are not edits. */
  private fun patchOf(request: RdRequest): RdPatch? =
    when (request) {
      is RdApplyPatchRequest -> request.patch
      is RdCallEditorActionRequest -> request.speculativePatch
      else -> null
    }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/223
   *
   * Bug: https://github.com/safeuq/ideate-editor/issues/234
   *
   * Row 113, the protocol-level version of [TwoCompositesTest]. The order is the row 112 record in
   * docs/plans/typing-out-of-step.md, addendum "a second composite for one file held every action
   * (row 112)": Main.java was open at connect as composite 24 with its model (`text-editor#24`),
   * then the backend made a second composite 29 for the same file, its text control came, then
   * composite 29's model with `text-editor#29`. The caret move after that must name the newest
   * composite, not the recorded one.
   *
   * The assertion reads what the client sends, not what it shows: the backend side of
   * `requestsWithTime` collects the requests, and the file editor id rides on every edit patch's
   * commandStart and commandFinish undo meta (`RdUndoMeta` -> `RdFileEditorIdStrict`). At least one
   * request must name `text-editor#29` and none may name `text-editor#24`; with `recordComposite`
   * back to `putIfAbsent` (undoing 5ac8641) the session built for composite 29 names #24 instead —
   * known at once from composite 24's model — so the caret move names #24 and this test fails.
   */
  @Test
  fun aSecondCompositeForOneFileIsUsed() {
    val projectId = RdProjectId("p-alpha")
    val fileId = RdFileIdOld("file", "Main.java")
    fun composite(index: Int) = RdFileEditorCompositeId(fileId, "c", index, projectId)
    val newestEditorId = RdFileEditorId(composite(29), "text-editor", 29)

    fakeBackend.backend { protocol ->
      protocol.addSolution(1, "/work/alpha")
      // Row 112: Main.java open at connect, restored as composite 24 with its model.
      protocol.addComposite(fileId, composite(24))
      protocol.setCompositeEditor(composite(24), 24)
    }
    fakeBackend.settle()
    val session = fakeBackend.session("/work/alpha")
    fakeBackend.settle()
    assertNull(session.state.value.connectionState.startFailure)
    assertNull(session.state.value.connectionState.failure)

    val requests = CopyOnWriteArrayList<RdRequest>()
    fakeBackend.backend { protocol ->
      protocol.documentsOperationModel.requestResponseModel.requestsWithTime.advise(
        protocol.lifetime,
      ) {
        requests += it.requests.map { holder -> holder.request }
      }
      protocol.addComposite(fileId, composite(29))
      protocol.openDocument(projectId, "/demo/Main.java", "class Main {}")
      protocol.setCompositeEditor(composite(29), 29)
    }
    fakeBackend.settle()

    session.moveCaret(3)
    fakeBackend.settle()

    val namedEditorIds = namedEditorIds(requests)
    assertTrue(
      namedEditorIds.isNotEmpty(),
      "No request named a file editor id: the caret move never reached the backend",
    )
    assertEquals(listOf(newestEditorId), namedEditorIds)
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/290
   *
   * Bug: https://github.com/safeuq/ideate-editor/issues/234
   *
   * Bug: https://github.com/safeuq/ideate-editor/issues/281
   *
   * Row 101, the protocol-level version of FileEditorIdTest: tabs reopened together, Main.java in
   * composite 3 whose text editor the backend names `text-editor#2` (2a8a6b0). The order: the
   * deferred composite and the document come with no model, so the client only has the guess
   * `text-editor#3` from the composite's index; the user's caret move arrives before the model.
   * Before 2a8a6b0 the move went out at once naming #3 — the failing-first run below shows it. Now
   * the action is held until `FileEditorCompositeModel.editors` gives #2, then goes out
   * naming #2; #3 never appears.
   */
  @Test fun actionsWaitForTheFileEditorId() = actionNames("Main.java", "text-editor")

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/739
   *
   * An SVG has no text editor of its own, only `images#2`. With the guess `text-editor#3` the
   * backend refused Backspace in it, and the text came back.
   */
  @Test fun actionsInAnSvgNameItsPictureEditor() = actionNames("circle.svg", "images")

  private fun actionNames(fileName: String, provider: String) {
    val projectId = RdProjectId("p-alpha")
    val fileId = RdFileIdOld("file", fileName)
    fun composite(index: Int) = RdFileEditorCompositeId(fileId, "c", index, projectId)
    val backendEditorId = RdFileEditorId(composite(3), provider, 2)

    fakeBackend.backend { protocol -> protocol.addSolution(1, "/work/alpha") }
    fakeBackend.settle()
    val session = fakeBackend.session("/work/alpha")
    fakeBackend.settle()
    assertNull(session.state.value.connectionState.startFailure)
    assertNull(session.state.value.connectionState.failure)

    val requests = CopyOnWriteArrayList<RdRequest>()
    fakeBackend.backend { protocol ->
      protocol.documentsOperationModel.requestResponseModel.requestsWithTime.advise(
        protocol.lifetime,
      ) {
        requests += it.requests.map { holder -> holder.request }
      }
      protocol.addComposite(fileId, composite(3))
      protocol.openDocument(projectId, "/demo/$fileName", "class Main {}")
    }
    fakeBackend.settle()

    session.moveCaret(3)
    fakeBackend.settle()
    assertEquals(
      emptyList(),
      namedEditorIds(requests),
      "The caret move went out before the composite's model named its text editor",
    )

    fakeBackend.backend { protocol -> protocol.setCompositeEditor(composite(3), 2, provider) }
    fakeBackend.settle()
    assertEquals(
      listOf(backendEditorId),
      namedEditorIds(requests),
      "The held caret move must go out naming the model's $provider#2; #3 is only the guess",
    )
  }

  /** The file editor ids the given requests name, each once, in order. */
  private fun namedEditorIds(requests: List<RdRequest>): List<RdFileEditorId?> =
    requests
      .mapNotNull(::patchOf)
      .flatMap { patch -> patch.changes.filterIsInstance<RdCmdItem>() }
      .flatMap { item -> item.descriptor.commandMeta }
      .mapNotNull { meta -> meta.fileEditorId }
      .map { strict -> strict.id }
      .distinct()
}
