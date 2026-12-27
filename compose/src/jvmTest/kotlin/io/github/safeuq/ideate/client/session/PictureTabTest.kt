package io.github.safeuq.ideate.client.session

import com.jetbrains.codeWithMe.model.navigationBarModel
import com.jetbrains.codeWithMe.model.vfsModel
import com.jetbrains.ide.model.uiautomation.BeneluxView
import com.jetbrains.rd.ide.model.ActionTimestampSetModel
import com.jetbrains.rd.ide.model.FileEditorTimestampModel
import com.jetbrains.rd.ide.model.LxPanel
import com.jetbrains.rd.ide.model.RdFileEditorCompositeId
import com.jetbrains.rd.ide.model.RdFileEditorId
import com.jetbrains.rd.ide.model.RdProjectId
import com.jetbrains.rd.ide.model.VirtualFileTimestampModel
import com.jetbrains.rd.ide.model.fileEditorsModel
import com.jetbrains.rd.util.lifetime.Lifetime
import io.github.safeuq.ideate.client.testing.FakeBackend
import io.github.safeuq.ideate.client.testing.addComposite
import io.github.safeuq.ideate.client.testing.addLuxPanel
import io.github.safeuq.ideate.client.testing.addSolution
import io.github.safeuq.ideate.client.testing.answerBreadcrumbs
import io.github.safeuq.ideate.client.testing.answerFileOpen
import io.github.safeuq.ideate.client.testing.openDocument
import io.github.safeuq.ideate.client.testing.setCompositeEditor
import io.github.safeuq.ideate.client.testing.solutionFor
import java.util.concurrent.CopyOnWriteArrayList
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * The tab of a picture, for which the backend sends an `images` editor without content and no text
 * control.
 */
class PictureTabTest {
  private val fakeBackend = FakeBackend()
  private val projectId = RdProjectId("p-alpha")
  private val selections = mutableListOf<RdFileEditorId?>()

  @AfterTest fun closeBackend() = fakeBackend.close()

  private fun openPicture(path: String = PATH, length: Long = 3): ClientSession {
    fakeBackend.backend { protocol ->
      protocol.addSolution(1, "/work/alpha")
      protocol.solutionFor(projectId).fileEditorsModel.selectionChanged.advise(Lifetime.Eternal) {
        selections += it.newEditorId
      }
      protocol.vfsModel.getContent.set { _ -> byteArrayOf(1, 2, 3) }
    }
    fakeBackend.settle()
    val session = fakeBackend.session("/work/alpha").also { fakeBackend.settle() }
    open(session, path, index = 1, length)
    return session
  }

  private fun open(session: ClientSession, path: String, index: Int, length: Long = 3) {
    lateinit var composite: RdFileEditorCompositeId
    fakeBackend.backend {
      composite = it.answerFileOpen(projectId, path, backendId = 7, index, length)
    }
    session.open(path)
    fakeBackend.settle()
    fakeBackend.backend { it.setCompositeEditor(composite, index, "images") }
    fakeBackend.settle()
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/768
   *
   * A picture gets a selected tab with its bytes, and the backend hears of its `images` editor.
   */
  @Test
  fun aPictureGetsATab() {
    val state = openPicture().state.value
    assertEquals(listOf(PATH), state.editors.map { it.path })
    assertEquals(PATH, state.selectedEditor)
    assertContentEquals(
      byteArrayOf(1, 2, 3),
      assertIs<PictureFile.Loaded>(state.pictures[PATH]).data,
    )
    assertEquals("images", selections.last()?.providerId)
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/768
   *
   * Closing its tab leaves nothing behind, and it opens again.
   */
  @Test
  fun aPictureClosesAndOpensAgain() {
    val session = openPicture()
    session.closeEditor(PATH)
    fakeBackend.settle()
    assertTrue(session.state.value.editors.isEmpty())
    assertTrue(session.state.value.pictures.isEmpty())
    open(session, PATH, index = 2)
    assertEquals(PATH, session.state.value.selectedEditor)
    assertIs<PictureFile.Loaded>(session.state.value.pictures[PATH])
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/937
   *
   * The backend closes the picture in front, e.g. its file was deleted: it hears of the tab that is
   * in front then.
   */
  @Test
  fun theNextTabIsSelectedWhenTheBackendClosesThePicture() {
    val session = openPicture()
    val other = "/work/alpha/other.png"
    lateinit var composite: RdFileEditorCompositeId
    fakeBackend.backend {
      composite = it.answerFileOpen(projectId, other, 8, 2, 3, known = mutableMapOf(PATH to 7))
    }
    session.open(other)
    fakeBackend.settle()
    fakeBackend.backend { it.setCompositeEditor(composite, 2, "images") }
    fakeBackend.settle()
    assertEquals(other, session.state.value.selectedEditor)
    fakeBackend.backend {
      it.solutionFor(projectId).fileEditorsModel.backendDeferredComposites.remove(composite)
    }
    fakeBackend.settle()
    assertEquals(PATH, session.state.value.selectedEditor)
    assertEquals(1, selections.last()?.compositeId?.index)
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/768
   *
   * A picture over the limit says so and isn't read.
   */
  @Test
  fun aHugePictureIsTooLarge() {
    val picture = openPicture(length = 3_000_000).state.value.pictures[PATH]
    assertEquals(PictureFile.TooLarge(3_000_000), picture)
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/768
   *
   * An SVG has a text control and opens as text.
   */
  @Test
  fun anSvgIsNoPictureTab() {
    val path = "/work/alpha/circle.svg"
    assertFalse(path in openPicture(path).state.value.pictures)
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/773
   *
   * An SVG that comes back in the background after a restart is seen by the backend until its text
   * has come, or the file would have no tab. Only then its panel is shown: earlier the text never
   * comes, and without it the backend refuses Backspace. The panel gets no size, so that nothing is
   * painted for it.
   */
  @Test
  fun anSvgInTheBackgroundIsSeenUntilItsTextComes() {
    val path = "/work/alpha/circle.svg"
    val session = openPicture("/work/alpha/one.png")
    lateinit var composite: RdFileEditorCompositeId
    lateinit var panel: LxPanel
    val seen = CopyOnWriteArrayList<Boolean>()
    val shown = CopyOnWriteArrayList<Boolean>()
    fakeBackend.backend {
      composite = it.answerFileOpen(projectId, path, backendId = 8, index = 2)
      it.addComposite(composite.fileId, composite)
      it
        .solutionFor(projectId)
        .fileEditorsModel
        .backendDeferredComposites[composite]!!
        .model
        .advise(Lifetime.Eternal) { model ->
          model.visible.advise(Lifetime.Eternal) { v -> seen += v }
        }
      panel = it.addLuxPanel(5)
      panel.visible.advise(Lifetime.Eternal) { v -> shown += v }
    }
    fakeBackend.settle()
    fakeBackend.backend { it.setCompositeEditor(composite, 2, "images", BeneluxView(5)) }
    fakeBackend.settle()
    assertEquals("/work/alpha/one.png", session.state.value.selectedEditor)
    assertEquals(true, seen.last(), "$seen")
    assertFalse(true in shown, "The panel was shown before its text came: $shown")

    fakeBackend.backend { it.openDocument(projectId, path, "<svg/>", fileId = composite.fileId) }
    fakeBackend.settle()
    assertEquals("/work/alpha/one.png", session.state.value.selectedEditor)
    assertEquals(false, seen.last(), "$seen")
    assertEquals(true, shown.last(), "$shown")
    fakeBackend.backend { assertNull(panel.size.valueOrNull) }
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/768
   *
   * After a reconnect the old picture stays until the new session has read it.
   */
  @Test
  fun aPictureIsHandedOver() {
    val old = PictureFile.Loaded(byteArrayOf(1))
    val new = PictureFile.Loaded(byteArrayOf(2))
    val previous = SessionState().withPicture(PATH) { 0 }.copy(pictures = mapOf(PATH to old))
    val loading = SessionState(project = ProjectState(projectName = "demo")).withPicture(PATH) { 0 }
    val waiting = handOver(previous, loading, emptySet())
    assertEquals(old, waiting.shown.pictures[PATH])
    assertFalse(waiting.done)
    val ready = handOver(previous, loading.copy(pictures = mapOf(PATH to new)), emptySet())
    assertEquals(new, ready.shown.pictures[PATH])
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/768
   *
   * The status bar's breadcrumbs are asked for the picture, instead of staying on the file before.
   */
  @Test
  fun theBreadcrumbsFollowThePicture() {
    openPicture()
    val asked = CopyOnWriteArrayList<ActionTimestampSetModel>()
    fakeBackend.backend { protocol ->
      val solution = protocol.solutionFor(projectId)
      answerBreadcrumbs(solution, "alpha", "picture.png", asked = asked)
      solution.navigationBarModel.updateNavBar.fire(Unit)
    }
    fakeBackend.settle()
    val editors = asked.last().models.filterIsInstance<FileEditorTimestampModel>()
    assertEquals(listOf("images"), editors.map { it.fileEditorId.providerId })
    // Without the file the real backend answers with no crumbs.
    val files = asked.last().models.filterIsInstance<VirtualFileTimestampModel>()
    assertEquals(editors.map { it.fileEditorId.compositeId.fileId }, files.map { it.fileId })
  }

  private companion object {
    const val PATH = "/work/alpha/picture.png"
  }
}
