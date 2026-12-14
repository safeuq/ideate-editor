package io.github.safeuq.ideate.client.session

import com.jetbrains.rd.ide.model.RdDocumentId
import com.jetbrains.rd.ide.model.RdProjectId
import com.jetbrains.rd.ide.model.TextControlLocation
import io.github.safeuq.ideate.client.testing.FakeBackend
import io.github.safeuq.ideate.client.testing.addSolution
import io.github.safeuq.ideate.client.testing.addTextControl
import io.github.safeuq.ideate.client.testing.openDocument
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals

/** A file's editor tab next to other text controls on the same document. */
class FileTabTest {
  private val fakeBackend = FakeBackend()

  @AfterTest fun closeBackend() = fakeBackend.close()

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/187
   *
   * A diff of a closed file (Compare on a file with no tab) comes first and takes the document's
   * text; when the file is opened in a tab afterwards, the tab shows that text.
   */
  @Test
  fun aTabOpenedAfterTheDiffGetsTheText() {
    lateinit var project: RdProjectId
    lateinit var document: RdDocumentId
    fakeBackend.backend { protocol ->
      project = protocol.addSolution(1, "/home/demo").projectId
      document =
        protocol.openDocument(
          project,
          "/home/demo/Main.java",
          "class A {}\n",
          TextControlLocation.Diff,
        )
    }
    fakeBackend.settle()
    val session = fakeBackend.session("/home/demo")
    fakeBackend.settle()
    assertEquals(emptyList(), session.state.value.editors.map { it.path }, "tabs for the diff")
    fakeBackend.backend { protocol ->
      protocol.addTextControl(document, project, "editor-tab", TextControlLocation.EditorTab)
    }
    fakeBackend.settle()
    assertEquals(listOf("class A {}\n"), session.state.value.editors.map { it.text })
  }
}
