package io.github.safeuq.ideate.client.session

import com.jetbrains.codeWithMe.model.RdFileProperties
import com.jetbrains.codeWithMe.model.RdFileSnapshot
import com.jetbrains.codeWithMe.model.vfsModel
import com.jetbrains.rd.ide.model.RdFileIdNew
import com.jetbrains.rd.ide.model.RdFileType
import com.jetbrains.rd.ide.model.RdLanguage
import com.jetbrains.rd.ide.model.documentsOperationModel
import com.jetbrains.rd.ide.model.fileEditorsModel
import com.jetbrains.rd.util.lifetime.Lifetime
import io.github.safeuq.ideate.client.kernel.FindInFilesQuery
import io.github.safeuq.ideate.client.kernel.FindInFilesRow
import io.github.safeuq.ideate.client.testing.FakeBackend
import io.github.safeuq.ideate.client.testing.addSolution
import io.github.safeuq.ideate.client.testing.expectEditorSchemes
import io.github.safeuq.ideate.client.testing.sendEditorSchemes
import io.github.safeuq.ideate.client.testing.solutionFor
import io.github.safeuq.ideate.client.ui.FileReplacement
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlinx.coroutines.runBlocking

/** Which file a match of Find in Files belongs to, for its preview, for opening and for Replace. */
class FindResultFileTest {
  private val fakeBackend = FakeBackend()
  private lateinit var session: ClientSession
  private val opened = mutableListOf<String>()

  /** The backend's files by id, all read-only, with "text" in them. */
  private val files =
    mapOf(7 to "/home/me/demo/README.md", 8 to "/home/me/demo/src/Main.java", 9 to "/opt/x/a.txt")

  @AfterTest fun close() = fakeBackend.close()

  private fun start() {
    fakeBackend.backend { protocol ->
      protocol.expectEditorSchemes()
      val projectId = protocol.addSolution(1, "/home/me/demo").projectId
      protocol.vfsModel.findFile.set { asked ->
        val id = (asked.id as? RdFileIdNew)?.backendId
        files.entries.find { it.key == id || it.value == asked.path }?.let(::snapshot)
      }
      protocol.vfsModel.getContent.set { _ -> "text".encodeToByteArray() }
      // No unsaved changes: the backend takes the preview's document away again.
      val documents = protocol.documentsOperationModel.documents
      documents.advise(Lifetime.Eternal) { change ->
        if (change.newValueOpt != null) protocol.scheduler.queue { documents.remove(change.key) }
      }
      protocol.solutionFor(projectId).fileEditorsModel.requestComposite.set { query ->
        opened += query.fileUrl.orEmpty()
        error("No editor in this test")
      }
    }
    fakeBackend.settle()
    session = fakeBackend.session("/home/me/demo")
    fakeBackend.settle()
    fakeBackend.backend { it.sendEditorSchemes() }
    fakeBackend.settle()
  }

  private fun snapshot(file: Map.Entry<Int, String>): RdFileSnapshot {
    val (id, path) = file
    val type = RdFileType("TEXT", "Text", "txt", null, false, false, RdLanguage("TEXT"))
    return RdFileSnapshot(
      RdFileIdNew(id, id, 0),
      RdFileProperties(
        path.substringAfterLast('/'),
        path,
        "file",
        true,
        0,
        0,
        4,
        null,
        false,
        type,
        false,
      ),
    )
  }

  /** `FindInFilesApiImpl`: [shownPath] is made for reading, e.g. "~/demo/README.md". */
  private fun row(id: Int, shownPath: String) =
    FindInFilesRow(
      emptyList(),
      0,
      0,
      4,
      virtualFileIdJson(RdFileIdNew(id, id, 0)),
      shownPath,
      shownPath.substringAfterLast('/'),
      null,
    )

  /**
   * The row's file is found for the preview, for Replace (read-only, so it says that) and Enter.
   */
  private fun check(id: Int, shownPath: String) {
    start()
    val row = row(id, shownPath)
    val path = files.getValue(id)
    runBlocking {
      assertEquals(path, session.findPreview(row)?.path)
      assertEquals(
        FileReplacement.ReadOnly,
        session.replaceInFile(listOf(row), FindInFilesQuery("text", replacement = "new")),
      )
    }
    session.openFindResult(row)
    fakeBackend.settle()
    assertEquals(listOf("file://$path"), opened)
  }

  /**
   * IntelliJ shows a file directly in the project's folder with a path from the home folder. Ideate
   * put the project's folder in front of it, so the preview, Enter and Replace found no file.
   *
   * Bug: https://github.com/safeuq/ideate-editor/issues/730
   */
  @Test fun aFileInTheProjectsFolder() = check(7, "~/demo/README.md")

  /**
   * A file in a folder of the project has a path from the project's folder.
   *
   * Bug: https://github.com/safeuq/ideate-editor/issues/730
   */
  @Test fun aFileInASubFolder() = check(8, "src/Main.java")

  /**
   * A file outside the project whose shown path says nothing about where it is, as a scratch has.
   *
   * Bug: https://github.com/safeuq/ideate-editor/issues/730
   */
  @Test fun aFileOutsideTheProject() = check(9, "Scratches/a.txt")
}
