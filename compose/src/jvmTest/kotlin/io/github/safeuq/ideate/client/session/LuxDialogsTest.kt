package io.github.safeuq.ideate.client.session

import com.jetbrains.rd.ide.model.LxDialog
import com.jetbrains.rd.ide.model.LxPoint
import com.jetbrains.rd.ide.model.LxRect
import com.jetbrains.rd.ide.model.LxSize
import io.github.safeuq.ideate.client.testing.FakeBackend
import io.github.safeuq.ideate.client.testing.addSolution
import io.github.safeuq.ideate.client.testing.showLuxDialog
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals

/** Backend dialogs over Lux (`LuxDialogs`), on the fake backend. */
class LuxDialogsTest {
  private val fakeBackend = FakeBackend()

  @AfterTest fun closeBackend() = fakeBackend.close()

  private fun session(): ClientSession {
    fakeBackend.backend { protocol -> protocol.addSolution(1, "/work/alpha") }
    fakeBackend.settle()
    return fakeBackend.session("/work/alpha").also { fakeBackend.settle() }
  }

  private fun ClientSession.dialog(id: Int) = state.value.luxDialogs.single { it.id == id }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/56
   *
   * A preferred size that comes after the dialog shows is taken too, and written back as its size:
   * the decompiler's licence dialog grew from 555 × 158 to 555 × 389 and showed its buttons cut
   * off.
   */
  @Test
  fun aDialogFollowsEveryPreferredSize() {
    val session = session()
    lateinit var dialog: LxDialog
    fakeBackend.backend { protocol -> dialog = protocol.showLuxDialog(1, LxSize(555, 158)) }
    fakeBackend.settle()
    fakeBackend.backend { dialog.preferredSize.set(LxSize(555, 389)) }
    fakeBackend.settle()
    assertEquals(555 to 389, session.dialog(1).let { it.width to it.height })
    var backendSize: LxSize? = null
    fakeBackend.backend { backendSize = dialog.size.valueOrNull }
    assertEquals(LxSize(555, 389), backendSize)
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/26
   *
   * The dialog is placed where the backend put it (its popups go at their offset from it, under
   * their combo), and the soft keyboard is for a focused text field only (`inputLocation`).
   */
  @Test
  fun aDialogTakesItsPositionAndTextFocus() {
    val session = session()
    lateinit var dialog: LxDialog
    fakeBackend.backend { protocol -> dialog = protocol.showLuxDialog(1, LxSize(400, 200)) }
    fakeBackend.settle()
    // The backend places the dialog once the client gave it a size, e.g. Rename at (282, 242).
    fakeBackend.backend { dialog.position.set(LxPoint(282.0, 242.0)) }
    fakeBackend.settle()
    assertEquals(282 to 242, session.dialog(1).let { it.x to it.y })
    assertEquals(false, session.dialog(1).acceptsText)
    fakeBackend.backend { dialog.inputLocation.set(LxRect(12, 40, 1, 18)) }
    fakeBackend.settle()
    assertEquals(true, session.dialog(1).acceptsText)
  }
}
