package io.github.safeuq.ideate.client.session

import io.github.safeuq.ideate.client.testing.FakeBackend
import io.github.safeuq.ideate.client.testing.addSolution
import io.github.safeuq.ideate.client.testing.openDocument
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** [ClientSession.toggleInEditor]. */
class ToggleInEditorTest {
  private val fakeBackend = FakeBackend()

  @AfterTest fun closeBackend() = fakeBackend.close()

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/1102
   *
   * Show Line Numbers changes the selected editor only, and a second time turns it back.
   */
  @Test
  fun `a switch is for the selected editor only`() {
    fakeBackend.backend { protocol ->
      val projectId = protocol.addSolution(1, "/home/demo").projectId
      protocol.openDocument(projectId, "/home/demo/A.java", "class A {}\n")
      protocol.openDocument(projectId, "/home/demo/B.java", "class B {}\n")
    }
    fakeBackend.settle()
    val session = fakeBackend.session("/home/demo")
    fakeBackend.settle()
    val id = EditorSwitch.LINE_NUMBERS.actionId
    fun toggled(): Map<Boolean, Map<EditorSwitch, Boolean>> {
      assertTrue(session.toggleInEditor(id))
      fakeBackend.settle()
      val state = session.state.value
      return state.editors.associate { (it.path == state.selectedEditor) to it.switches }
    }
    assertEquals(
      mapOf(true to mapOf(EditorSwitch.LINE_NUMBERS to false), false to emptyMap()),
      toggled(),
    )
    assertEquals(
      mapOf(true to mapOf(EditorSwitch.LINE_NUMBERS to true), false to emptyMap()),
      toggled(),
    )
    assertFalse(session.toggleInEditor("ReformatCode"))
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/1148
   *
   * A font size is for one editor only, until it is taken away.
   */
  @Test
  fun `a font size is for one editor only`() {
    fakeBackend.backend { protocol ->
      val projectId = protocol.addSolution(1, "/home/demo").projectId
      protocol.openDocument(projectId, "/home/demo/A.java", "class A {}\n")
      protocol.openDocument(projectId, "/home/demo/B.java", "class B {}\n")
    }
    fakeBackend.settle()
    val session = fakeBackend.session("/home/demo")
    fakeBackend.settle()
    val (first, second) = session.state.value.editors.map { it.path }
    fun sizesAfter(size: Float?): Map<String, Float?> {
      session.setFontSize(first, size)
      fakeBackend.settle()
      return session.state.value.editors.associate { it.path to it.fontSize }
    }
    assertEquals(mapOf(first to 15f, second to null), sizesAfter(15f))
    assertEquals(mapOf(first to null, second to null), sizesAfter(null))
  }
}
