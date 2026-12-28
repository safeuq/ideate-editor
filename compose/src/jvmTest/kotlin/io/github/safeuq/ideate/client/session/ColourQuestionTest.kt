package io.github.safeuq.ideate.client.session

import com.jetbrains.rd.ide.model.AbstractColor
import com.jetbrains.rd.ide.model.ColorChooserParam
import com.jetbrains.rd.ide.model.ColorChooserSession
import com.jetbrains.rd.ide.model.ColorPickerType
import com.jetbrains.rd.ide.model.colorChooserModel
import io.github.safeuq.ideate.client.testing.FakeBackend
import io.github.safeuq.ideate.client.testing.addSolution
import java.util.concurrent.CopyOnWriteArrayList
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals

/** The backend's questions for a colour (docs/plans/colour-chooser.md). */
class ColourQuestionTest {
  private val fakeBackend = FakeBackend()

  @AfterTest fun close() = fakeBackend.close()

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/1048
   *
   * "Choose color" on a colour in HTML left the backend's event thread waiting for an answer that
   * never came, so nothing could be edited until the backend was started again.
   */
  @Test
  fun `a question for a colour is answered as cancelled`() {
    val answers = CopyOnWriteArrayList<Pair<ColorPickerType, AbstractColor?>>()
    fakeBackend.backend { protocol ->
      protocol.addSolution(1, "/home/demo")
      protocol.colorChooserModel
    }
    fakeBackend.settle()
    fakeBackend.session("/home/demo")
    fakeBackend.settle()

    fakeBackend.backend { protocol ->
      ColorPickerType.entries.forEach { type ->
        val question =
          ColorChooserSession(null, ColorChooserParam("Choose Color", null, false, false, type))
        question.closed.advise(protocol.lifetime) { answers += type to it }
        protocol.colorChooserModel.colorChooserSessions.add(question)
      }
    }
    fakeBackend.settle()

    assertEquals(ColorPickerType.entries.map { it to null }, answers.toList())
  }
}
