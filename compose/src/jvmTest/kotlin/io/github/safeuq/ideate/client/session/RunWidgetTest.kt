package io.github.safeuq.ideate.client.session

import com.jetbrains.rd.ide.model.RdFileEditorCompositeId
import com.jetbrains.rd.ide.model.asyncActionsModel
import io.github.safeuq.ideate.client.testing.FakeBackend
import io.github.safeuq.ideate.client.testing.addSolution
import io.github.safeuq.ideate.client.testing.answerFileOpen
import io.github.safeuq.ideate.client.testing.setCompositeEditor
import java.util.concurrent.atomic.AtomicInteger
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertTrue

/** The run widget ([RunToolbar]) asks the backend for its buttons at the right moments. */
class RunWidgetTest {
  private val fakeBackend = FakeBackend()

  @AfterTest fun closeBackend() = fakeBackend.close()

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/161
   *
   * The run widget follows the selected editor: when the backend makes the editor of a just-opened
   * file (its composite's model arrives), the widget asks for its buttons again, as the earlier
   * answer said "the editor is not in focus".
   */
  @Test
  fun theWidgetAsksAgainWhenTheEditorArrives() {
    val asks = AtomicInteger()
    lateinit var composite: RdFileEditorCompositeId
    fakeBackend.backend { protocol ->
      protocol.asyncActionsModel.expandGroup.set { request ->
        if (request.place == RunToolbar.PLACE) asks.incrementAndGet()
        error("no toolbar in this test")
      }
      val project = protocol.addSolution(1, "/home/demo").projectId
      composite = protocol.answerFileOpen(project, "/home/demo/Main.java", 7, 24)
    }
    fakeBackend.settle()
    val session = fakeBackend.session("/home/demo")
    fakeBackend.settle()
    session.open("/home/demo/Main.java")
    fakeBackend.settle()
    val before = asks.get()
    fakeBackend.backend { protocol -> protocol.setCompositeEditor(composite, 24) }
    fakeBackend.settle()
    assertTrue(
      asks.get() > before,
      "run widget asks: $before before the editor, ${asks.get()} after",
    )
  }
}
