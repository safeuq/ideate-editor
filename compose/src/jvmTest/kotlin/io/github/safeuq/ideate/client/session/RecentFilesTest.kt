package io.github.safeuq.ideate.client.session

import com.jetbrains.codeWithMe.model.vfsModel
import com.jetbrains.rd.ide.model.RdFileEditorCompositeId
import com.jetbrains.rd.ide.model.RdFileIdNew
import com.jetbrains.rd.ide.model.RdProjectId
import io.github.safeuq.ideate.client.testing.FakeBackend
import io.github.safeuq.ideate.client.testing.addSolution
import io.github.safeuq.ideate.client.testing.answerFileOpen
import io.github.safeuq.ideate.client.testing.openDocument
import io.github.safeuq.ideate.client.testing.setCompositeEditor
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

/**
 * The lists of Recent Files and the Switcher.
 *
 * Bug: https://github.com/safeuq/ideate-editor/issues/676
 */
class RecentFilesTest {
  private val fakeBackend = FakeBackend()
  private val sent = mutableListOf<JsonObject>()
  private var lists = RecentFileLists()
  private val recentFiles = RecentFiles(sent::add) { lists = it }

  @AfterTest fun closeBackend() = fakeBackend.close()

  private fun id(number: Int) = RdFileIdNew(number, number, 0)

  private fun event(type: String, vararg files: Int, more: String = "") {
    val batch = files.joinToString { file(it) }
    val json = """{"type":"$EVENT.$type","batch":[$batch]$more}"""
    recentFiles.onEvent(OPENED, Json.parseToJsonElement(json).jsonObject)
  }

  private fun file(id: Int) =
    """{"mainText":"File$id.java","statusText":"~/demo","pathText":"","hasProblems":true,
      "iconId":null,"virtualFileId":${virtualFileIdJson(id(id))}}"""

  private fun ids(kind: RecentFileKind) = lists.files(kind).map { it.id }

  private fun requests() = sent.map {
    it.getValue("type").jsonPrimitive.content.substringAfterLast('.') +
      " " +
      it.getValue("filesKind").jsonPrimitive.content
  }

  /** Bug: https://github.com/safeuq/ideate-editor/issues/676 */
  @Test
  fun theBackendsEventsMakeTheList() {
    event("ItemsAdded", 1, 2, 3)
    assertEquals(listOf(1, 2, 3), ids(OPENED))
    event("ItemsAdded", 3, 4)
    assertEquals(listOf(3, 4, 1, 2), ids(OPENED))
    event("ItemsUpdated", 1, 9, more = ""","putOnTop":true""")
    assertEquals(listOf(1, 3, 4, 2), ids(OPENED))
    event("ItemsUpdated", 2, more = ""","putOnTop":false""")
    assertEquals(listOf(1, 3, 4, 2), ids(OPENED))
    event("AllItemsRemoved")
    assertEquals(emptyList(), ids(OPENED))
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/676
   *
   * The file shown last is first, at once and with what the backend said about it.
   */
  @Test
  fun aShownFileGoesOnTop() {
    event("ItemsAdded", 1, 2)
    recentFiles.shown(id(2), "File2.java")
    assertEquals(listOf(2, 1), ids(OPENED))
    assertEquals("~/demo", lists.files(OPENED).first().statusText)
    assertEquals(2, lists.selectedId)
    assertEquals(
      listOf("FetchMetadata RECENTLY_OPENED", "FetchMetadata RECENTLY_OPENED_UNPINNED"),
      requests(),
    )
    recentFiles.shown(id(2), "File2.java")
    assertEquals(2, sent.size)
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/676
   *
   * Bug: https://github.com/safeuq/ideate-editor/issues/997
   *
   * After a reconnect the backend's list comes last, in an order of its own.
   */
  @Test
  fun theShownFileIsFirstInAWholeList() {
    recentFiles.shown(id(2), "File2.java")
    event("AllItemsRemoved")
    event("ItemsAdded", 1, 2, 3)
    assertEquals(listOf(2, 1, 3), ids(OPENED))
    // What the backend says about the shown file alone can come in between, and the history can
    // lack that file.
    for (history in listOf(intArrayOf(1, 2, 3), intArrayOf(1, 3))) {
      event("AllItemsRemoved")
      event("ItemsAdded", 2)
      event("ItemsAdded", *history)
      assertEquals(listOf(2, 1, 3), ids(OPENED))
    }
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/676
   *
   * A closed file leaves the Switcher and stays in Recent Files. With one open file the Switcher
   * shows the recent ones.
   */
  @Test
  fun aClosedFileLeavesOnlyTheSwitcher() {
    for (number in 1..3) recentFiles.shown(id(number), "File$number.java")
    sent.clear()
    recentFiles.closed(id(3))
    assertEquals(listOf(2, 1), ids(UNPINNED))
    assertEquals(listOf(3, 2, 1), ids(OPENED))
    assertEquals(listOf("HideFiles RECENTLY_OPENED_UNPINNED"), requests())
    recentFiles.closed(id(2))
    assertEquals(listOf(3, 2, 1), ids(UNPINNED))
  }

  private fun session(): ClientSession {
    lateinit var project: RdProjectId
    fakeBackend.backend { protocol ->
      val solution = protocol.addSolution(1, "/home/demo")
      solution.isLoaded.set(true)
      project = solution.projectId
    }
    fakeBackend.settle()
    val session = fakeBackend.session("/home/demo")
    fakeBackend.settle()
    for (number in 1..2) {
      lateinit var composite: RdFileEditorCompositeId
      fakeBackend.backend { composite = it.answerFileOpen(project, path(number), number, number) }
      session.openRecentFile(RecentFile(id(number), "File$number.java"))
      fakeBackend.settle()
      fakeBackend.backend {
        it.openDocument(project, path(number), "text", fileId = id(number), withCaret = true)
        it.setCompositeEditor(composite, number)
      }
      fakeBackend.settle()
    }
    return session
  }

  private fun path(number: Int) = "/home/demo/File$number.java"

  private fun ClientSession.names(kind: RecentFileKind) =
    state.value.recentFiles.files(kind).map { it.name }

  /** Bug: https://github.com/safeuq/ideate-editor/issues/676 */
  @Test
  fun theSessionKeepsTheFilesItShows() {
    val session = session()
    assertEquals(path(2), session.state.value.selectedEditor)
    assertEquals(listOf("File2.java", "File1.java"), session.names(UNPINNED))
    session.openRecentFile(session.state.value.recentFiles.files(UNPINNED).last())
    fakeBackend.settle()
    assertEquals(path(1), session.state.value.selectedEditor)
    assertEquals(listOf("File1.java", "File2.java"), session.names(UNPINNED))
  }

  /** Bug: https://github.com/safeuq/ideate-editor/issues/676 */
  @Test
  fun closingAFileInTheListClosesItsTab() {
    val session = session()
    session.closeRecentFile(OPENED, session.state.value.recentFiles.files(OPENED).last())
    fakeBackend.settle()
    assertEquals(listOf(path(2)), session.state.value.editors.map { it.path })
    assertEquals(listOf("File2.java"), session.names(OPENED))
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/676
   *
   * Nothing opens for a file deleted meanwhile, and it leaves the lists.
   */
  @Test
  fun aDeletedFileLeavesTheLists() {
    val session = session()
    val closed = session.state.value.recentFiles.files(OPENED).last()
    session.closeEditor(path(1))
    fakeBackend.backend { it.vfsModel.findFile.set { _ -> null } }
    fakeBackend.settle()
    assertEquals(listOf("File2.java", "File1.java"), session.names(OPENED))
    session.openRecentFile(closed)
    fakeBackend.settle()
    assertEquals(listOf(path(2)), session.state.value.editors.map { it.path })
    assertEquals(listOf("File2.java"), session.names(OPENED))
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/676
   *
   * Without a connection the lists stay, and an open file can still be chosen.
   */
  @Test
  fun theListsStayWithoutAConnection() {
    val session = session()
    fakeBackend.connectionDown(true)
    session.recentFilesOpened()
    session.openRecentFile(session.state.value.recentFiles.files(OPENED).last())
    fakeBackend.settle()
    assertEquals(path(1), session.state.value.selectedEditor)
    assertEquals(listOf("File1.java", "File2.java"), session.names(OPENED))
    assertNull(session.state.value.search)
  }

  private companion object {
    private const val EVENT = "com.intellij.platform.recentFiles.shared.RecentFilesEvent"
    private val OPENED = RecentFileKind.RECENTLY_OPENED
    private val UNPINNED = RecentFileKind.RECENTLY_OPENED_UNPINNED
  }
}
