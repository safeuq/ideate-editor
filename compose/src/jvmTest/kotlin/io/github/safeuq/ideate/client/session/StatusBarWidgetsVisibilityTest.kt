package io.github.safeuq.ideate.client.session

import com.jetbrains.ide.model.uiautomation.BeLabel
import com.jetbrains.ide.model.uiautomation.ControlVisibility
import com.jetbrains.rd.ide.model.CustomWidgetModel
import com.jetbrains.rd.ide.model.statusBarModel
import io.github.safeuq.ideate.client.testing.FakeBackend
import io.github.safeuq.ideate.client.testing.addSolution
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals

/** The status bar's widgets that the backend hides and shows. */
class StatusBarWidgetsVisibilityTest {
  private val fakeBackend = FakeBackend()

  @AfterTest fun closeBackend() = fakeBackend.close()

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/774
   *
   * For a picture the backend hides "LF" and leaves its text; the widget goes, and comes back.
   */
  @Test
  fun aHiddenWidgetGoes() {
    val label = BeLabel(false).also { it.text.set("LF") }
    fakeBackend.backend { protocol ->
      protocol.addSolution(1, "/home/demo").statusBarModel.id2Widgets["LineSeparator"] =
        CustomWidgetModel(label, "ANY")
    }
    fakeBackend.settle()
    val session = fakeBackend.session("/home/demo")
    fun shown(visibility: ControlVisibility): List<String?> {
      fakeBackend.backend { label.visible.set(visibility) }
      fakeBackend.settle()
      return session.state.value.statusWidgets.map { it.text }
    }
    assertEquals(listOf<String?>("LF"), shown(ControlVisibility.Visible))
    assertEquals(emptyList(), shown(ControlVisibility.Collapsed))
    assertEquals(listOf<String?>("LF"), shown(ControlVisibility.Visible))
  }
}
