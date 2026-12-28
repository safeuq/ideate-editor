package io.github.safeuq.ideate.client.ui.popup

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import com.jetbrains.ide.model.uiautomation.BeComboBox
import com.jetbrains.ide.model.uiautomation.BeContextAction
import com.jetbrains.ide.model.uiautomation.BeContextActionBehavior
import com.jetbrains.ide.model.uiautomation.BeContextActionShortcut
import com.jetbrains.ide.model.uiautomation.BeControl
import com.jetbrains.ide.model.uiautomation.BeDynamicControlContainer
import com.jetbrains.ide.model.uiautomation.BeEditorImpl
import com.jetbrains.ide.model.uiautomation.BeGrid
import com.jetbrains.ide.model.uiautomation.BeLabel
import com.jetbrains.ide.model.uiautomation.BeStyleControl
import com.jetbrains.ide.model.uiautomation.BeTextBoxSettings
import com.jetbrains.ide.model.uiautomation.UpdateSourceTrigger
import com.jetbrains.rd.ide.model.ActionReferenceModel
import com.jetbrains.rd.ide.model.BeAbstractPopup
import com.jetbrains.rd.ide.model.KernelAwareTextControlId
import com.jetbrains.rd.ide.model.RdCallActionRequest
import com.jetbrains.rd.ide.model.RdDocumentIdWithFileId
import com.jetbrains.rd.ide.model.RdFileIdOld
import com.jetbrains.rd.ide.model.RdProjectId
import com.jetbrains.rd.ide.model.TextControlLocation
import io.github.safeuq.ideate.client.connect.StoredText
import io.github.safeuq.ideate.client.connect.WindowBoundsStore
import io.github.safeuq.ideate.client.session.ClientSession
import io.github.safeuq.ideate.client.session.EditorFile
import io.github.safeuq.ideate.client.session.EditorScheme
import io.github.safeuq.ideate.client.session.PopupCode
import io.github.safeuq.ideate.client.session.TextStyle
import io.github.safeuq.ideate.client.testing.FakeBackend
import io.github.safeuq.ideate.client.testing.addSolution
import io.github.safeuq.ideate.client.testing.diffGrid
import io.github.safeuq.ideate.client.testing.diffGridItems
import io.github.safeuq.ideate.client.testing.recordActionCalls
import io.github.safeuq.ideate.client.testing.showBackendPopup
import io.github.safeuq.ideate.client.testing.showUi
import io.github.safeuq.ideate.client.testing.testFonts
import io.github.safeuq.ideate.client.ui.LocalWindowBounds
import io.github.safeuq.ideate.client.ui.component.PopupFrame
import io.github.safeuq.ideate.client.ui.theme.LocalClientFonts
import java.util.concurrent.CopyOnWriteArrayList
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals

/** Quick Definition's popup ([CodePopupView]), sent as the real backend sends it. */
@OptIn(ExperimentalTestApi::class)
class CodePopupTest {
  private val fakeBackend = FakeBackend()
  private val calls = CopyOnWriteArrayList<RdCallActionRequest>()
  private val ran
    get() = calls.map { it.actionId }

  private lateinit var popup: BeAbstractPopup
  private lateinit var header: BeGrid
  private lateinit var editor: BeDynamicControlContainer

  @AfterTest fun closeBackend() = fakeBackend.close()

  private fun label(name: String) = BeLabel(false).apply { text.set(name) }

  private fun result(name: String) =
    diffGrid(label(name), BeStyleControl(label("module"))) as BeControl

  private fun editorOf(name: String, projectId: RdProjectId) =
    BeEditorImpl(
      KernelAwareTextControlId(
        name,
        RdDocumentIdWithFileId(RdFileIdOld("file", name)),
        0,
        TextControlLocation.Custom,
        "c",
        projectId,
      ),
    )

  /** A session with the popup over the source of "Shape", the only result so far. */
  private fun session(): ClientSession {
    fakeBackend.backend { protocol ->
      protocol.recordActionCalls(calls)
      val project = protocol.addSolution(1, "/work/alpha").projectId
      header = diffGrid(label("Shape"), label("module"))
      editor = BeDynamicControlContainer()
      editor.content.set(BeStyleControl(editorOf("shape", project)))
      val content = BeContextActionBehavior(diffGrid(header, BeStyleControl(editor)))
      fun action(id: String, vararg keys: String) =
        content.actions.add(
          BeContextAction(ActionReferenceModel(id), BeContextActionShortcut(null, keys.toList())),
        )
      action("EditSource", "meta pressed DOWN", "pressed F4", "pressed ENTER")
      action("Before", "pressed LEFT")
      action("After", "pressed RIGHT")
      popup = protocol.showBackendPopup(7, project, BeStyleControl(content), null, resizable = true)
    }
    fakeBackend.settle()
    val session = fakeBackend.session("/work/alpha")
    fakeBackend.settle()
    fakeBackend.backend { popup.loaded.fire(Unit) }
    fakeBackend.settle()
    return session
  }

  private fun code(session: ClientSession) =
    session.state.value.backendPopups.single().items.single() as PopupCode

  private fun await(what: String, condition: () -> Boolean) {
    val deadline = System.nanoTime() + 5_000_000_000
    while (!condition()) {
      check(System.nanoTime() < deadline) { "never: $what" }
      Thread.sleep(5)
    }
  }

  /** The backend found more: the header becomes a combo box, whose elements come one by one. */
  private fun moreResults(session: ClientSession): BeComboBox {
    val combo = BeComboBox(BeTextBoxSettings(UpdateSourceTrigger.TextChanged))
    fakeBackend.backend {
      header.items.set(diffGridItems(BeStyleControl(combo)))
      for (name in listOf("Shape", "Circle", "Square")) combo.values.add(result(name))
      combo.selectedIndex.set(0)
    }
    fakeBackend.settle()
    await("three results") { code(session).results.size == 3 }
    return combo
  }

  private fun show(session: ClientSession, test: ComposeUiTest.() -> Unit) {
    val scheme =
      EditorScheme(
        "Test",
        listOf(mapOf("TEXT" to TextStyle(foreground = 0xFFBCBEC4, background = 0xFF1E1F22))),
        listOf(emptyMap()),
        emptyMap(),
      )
    val text =
      listOf("shape", "circle").associate {
        "kernel:$it" to EditorFile(it, "source of $it", emptyList(), emptyList(), editable = true)
      }
    showUi(
      800,
      600,
      {
        val state by session.state.collectAsState()
        CompositionLocalProvider(LocalClientFonts provides testFonts) {
          Box(Modifier.fillMaxSize()) {
            BackendPopups(state.backendPopups, session, Modifier.fillMaxSize(), text, scheme)
          }
        }
      },
    ) {
      waitForIdle()
      test()
    }
  }

  /** An open list has a root of its own. */
  private fun ComposeUiTest.press(key: Key) {
    onAllNodes(isRoot()).onLast().performKeyInput { pressKey(key) }
    waitForIdle()
    fakeBackend.settle()
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/1047
   *
   * The popup holds the element's source, not only its module's name; a combo box takes the
   * header's place when the backend finds more, and the source follows it.
   */
  @Test
  fun thePopupHoldsTheSource() {
    val session = session()
    val code = code(session)
    assertEquals("kernel:shape", code.editorKey)
    assertEquals("Shape" to "module", code.header?.let { it.text to it.location?.text })
    val combo = moreResults(session)
    assertEquals(null, code.header)
    assertEquals(listOf("Shape", "Circle", "Square"), code.results.map { it.text })
    assertEquals(0, code.selected)
    session.popupChooseResult(code, 1)
    fakeBackend.settle()
    assertEquals(1, combo.selectedIndex.value, "the backend is told")
    fakeBackend.backend { editor.content.set(editorOf("circle", RdProjectId("p-alpha"))) }
    fakeBackend.settle()
    assertEquals("kernel:circle", code.editorKey)
    // The backend wraps the rows after the first choice.
    fakeBackend.backend {
      combo.values.clear()
      combo.values.add(BeStyleControl(result("Square")))
    }
    fakeBackend.settle()
    await("one row") { code.results.size == 1 }
    assertEquals("Square" to "module", code.results.single().let { it.text to it.location?.text })
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/1047
   *
   * F4 and Enter open the element. Right and Left choose the next and the one before, round at both
   * ends; with one element they move the caret. Escape closes the popup.
   */
  @Test
  fun itsKeysRunItsActions() {
    val session = session()
    show(session) {
      onNodeWithText("Shape").assertExists()
      press(Key.DirectionRight)
      press(Key.F4)
      await("Edit Source") { ran == listOf("EditSource") }
      val combo = moreResults(session)
      waitForIdle()
      press(Key.DirectionRight)
      await("the next one") { combo.selectedIndex.value == 1 }
      press(Key.DirectionLeft)
      press(Key.DirectionLeft)
      await("the last one") { combo.selectedIndex.value == 2 }
      press(Key.Enter)
      await("Enter") { ran == listOf("EditSource", "EditSource") }
      press(Key.Escape)
      waitUntil { session.state.value.backendPopups.isEmpty() }
    }
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/1047
   *
   * Down opens the combo box's list, Enter there shows the chosen element's source.
   */
  @Test
  fun theListIsOpenedWithDown() {
    val session = session()
    val combo = moreResults(session)
    show(session) {
      onNodeWithText("Circle").assertDoesNotExist()
      press(Key.DirectionDown)
      onNodeWithText("Circle").assertExists()
      press(Key.DirectionDown)
      press(Key.Enter)
      await("the second") { combo.selectedIndex.value == 1 }
      assertEquals(emptyList(), ran)
    }
  }

  /**
   * A changed size was forgotten: the next popup opened at 600 x 400 again. The three kinds share
   * one size, which each project has for itself.
   *
   * Bug: https://github.com/safeuq/ideate-editor/issues/1055
   */
  @Test
  fun theNextPopupOpensWithTheChangedSize() {
    val popup = session().state.value.backendPopups.single()
    val storage =
      object : StoredText {
        var text: String? = null

        override fun read() = text

        override fun write(text: String) {
          this.text = text
        }
      }
    var project by mutableStateOf("mac:alpha")
    var opening by mutableStateOf(0)
    var frame: PopupFrame? = null
    showUi(
      800,
      600,
      {
        // A new store each time, as after a restart.
        key(opening) {
          CompositionLocalProvider(LocalWindowBounds provides WindowBoundsStore(storage)) {
            frame = codePopupFrame(popup, project)
          }
        }
      },
    ) {
      fun openAgain() {
        opening++
        waitForIdle()
      }
      waitForIdle()
      assertEquals(DpSize(600.dp, 400.dp), frame?.size)
      frame!!.onResized(DpSize(700.dp, 500.dp))
      openAgain()
      assertEquals(DpSize(700.dp, 500.dp), frame?.size)
      project = "mac:beta"
      openAgain()
      assertEquals(DpSize(600.dp, 400.dp), frame?.size)
    }
  }
}
