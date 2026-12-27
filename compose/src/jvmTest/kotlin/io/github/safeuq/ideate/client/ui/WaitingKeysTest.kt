package io.github.safeuq.ideate.client.ui

import androidx.compose.foundation.layout.size
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.platform.ClipboardManager
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.click
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performMouseInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.jetbrains.rd.ide.model.RdFileEditorCompositeId
import com.jetbrains.rd.ide.model.RdFileIdNew
import com.jetbrains.rd.ide.model.RdProjectId
import com.jetbrains.rd.ide.model.RdTypeKeyRequest
import com.jetbrains.rd.ide.model.documentsOperationModel
import com.jetbrains.rd.ide.model.requestResponseModel
import io.github.safeuq.ideate.client.session.ClientSession
import io.github.safeuq.ideate.client.session.EditorFile
import io.github.safeuq.ideate.client.session.EditorKey
import io.github.safeuq.ideate.client.session.EditorScheme
import io.github.safeuq.ideate.client.session.TextStyle
import io.github.safeuq.ideate.client.testing.FakeBackend
import io.github.safeuq.ideate.client.testing.addSolution
import io.github.safeuq.ideate.client.testing.answerFileOpen
import io.github.safeuq.ideate.client.testing.openDocument
import io.github.safeuq.ideate.client.testing.setCompositeEditor
import io.github.safeuq.ideate.client.testing.showUi
import io.github.safeuq.ideate.client.testing.testFonts
import io.github.safeuq.ideate.client.ui.theme.LocalClientFonts
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlin.concurrent.thread
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * Keys pressed before the letters typed ahead of them are drawn, with a real session and editor.
 * [whileBusy] keeps the rd thread busy, as making the state of a very large file does.
 */
class WaitingKeysTest {
  private val fakeBackend = FakeBackend()
  private val path = "/home/demo/Main.java"
  private lateinit var session: ClientSession
  private val typed = CopyOnWriteArrayList<Char>()
  /** The names of all requests, in order. */
  private val sent = CopyOnWriteArrayList<String>()
  private var isOnScreen by mutableStateOf(true)

  private val clipboard =
    object : ClipboardManager {
      var copied: AnnotatedString? = null

      override fun getText() = copied

      override fun setText(annotatedString: AnnotatedString) {
        copied = annotatedString
      }
    }

  private val window =
    object : LifecycleOwner {
      override val lifecycle = LifecycleRegistry.createUnsafe(this)
    }

  private val shownEditor = ShownEditor()

  private val scheme =
    EditorScheme(
      "Test",
      listOf(mapOf("TEXT" to TextStyle(foreground = 0xFFFFFFFF, background = 0xFF000000))),
      listOf(
        mapOf(
          "CARET_COLOR" to 0xFFFF0000,
          "SELECTION_BACKGROUND" to 0xFF00FF00,
          "CARET_ROW_COLOR" to 0xFF0000FF,
        ),
      ),
      emptyMap(),
    )

  @AfterTest fun closeBackend() = fakeBackend.close()

  private fun file() = session.state.value.editors.first { it.path == path }

  private fun openFiles() {
    lateinit var project: RdProjectId
    lateinit var composite: RdFileEditorCompositeId
    fakeBackend.backend { protocol ->
      val solution = protocol.addSolution(1, "/home/demo")
      solution.isLoaded.set(true)
      project = solution.projectId
      composite = protocol.answerFileOpen(project, path, 7, 24)
      protocol.documentsOperationModel.requestResponseModel.requestsWithTime.advise(
        protocol.lifetime,
      ) { requests ->
        sent += requests.requests.map { it.request::class.simpleName.orEmpty() }
        typed += requests.requests.mapNotNull { (it.request as? RdTypeKeyRequest)?.char }
      }
    }
    fakeBackend.settle()
    session = fakeBackend.session("/home/demo", initialFile = path)
    fakeBackend.settle()
    fakeBackend.backend { protocol ->
      protocol.openDocument(project, path, "\n", fileId = RdFileIdNew(7, 7, 0), withCaret = true)
      protocol.setCompositeEditor(composite, 24)
    }
    fakeBackend.settle()
  }

  private fun withEditor(check: ComposeUiTest.() -> Unit) {
    openFiles()
    window.lifecycle.currentState = Lifecycle.State.RESUMED
    showUi(
      400,
      200,
      {
        CompositionLocalProvider(
          LocalClientFonts provides testFonts,
          LocalClipboardManager provides clipboard,
          LocalLifecycleOwner provides window,
        ) {
          val state by session.state.collectAsState()
          val file: EditorFile? = state.editors.firstOrNull { it.path == path }
          if (file != null && isOnScreen)
            EditorView(
              file,
              scheme,
              editorActions(session, path, 0),
              Modifier.size(400.dp, 200.dp).testTag("editor"),
              shownEditor = shownEditor,
            )
        }
      },
    ) {
      onNodeWithTag("editor").performMouseInput { click(Offset(200.dp.toPx(), 5.dp.toPx())) }
      settle()
      check()
    }
  }

  private fun ComposeUiTest.settle() =
    repeat(6) {
      fakeBackend.settle()
      waitForIdle()
    }

  private fun ComposeUiTest.whileBusy(input: () -> Unit) {
    val isBusy = CountDownLatch(1)
    val inputDone = CountDownLatch(1)
    val busy = thread {
      fakeBackend.client {
        isBusy.countDown()
        inputDone.await(10, TimeUnit.SECONDS)
      }
    }
    isBusy.await(10, TimeUnit.SECONDS)
    try {
      input()
    } finally {
      inputDone.countDown()
    }
    busy.join()
  }

  private fun type(text: String) = text.forEach(session::type)

  private fun ComposeUiTest.press(key: Key, modifier: Key? = null) =
    onNodeWithTag("editor").performKeyInput {
      modifier?.let(::keyDown)
      pressKey(key)
      modifier?.let(::keyUp)
    }

  private fun runInEditor(actionId: String) = shownEditor.perform?.invoke(actionId)

  /** Bug: https://github.com/safeuq/ideate-editor/issues/924 — `abcdXef`: Left went from `e`. */
  @Test
  fun leftGoesFromTheLastLetterTyped() = withEditor {
    whileBusy {
      type("abcdef")
      press(Key.DirectionLeft)
      type("X")
    }
    settle()
    assertEquals("abcdeXf\n", file().text)
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/924 — a key held down: all its moves go
   * against one drawing, and the letter after them is behind the last one.
   */
  @Test
  fun severalMovesWaitTogether() = withEditor {
    whileBusy {
      type("123456")
      repeat(3) { press(Key.DirectionLeft) }
      type("V")
    }
    settle()
    assertEquals("123V456\n", file().text)
    assertEquals(4, file().caret)
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/924 — each key waits for its own letters.
   */
  @Test
  fun keysAndLettersInTurn() = withEditor {
    whileBusy {
      type("ab")
      press(Key.DirectionLeft)
      type("X")
      press(Key.DirectionLeft)
      type("Y")
      press(Key.DirectionRight)
      press(Key.DirectionRight)
      type("Z")
    }
    settle()
    assertEquals("aYXbZ\n", file().text)
  }

  /** Bug: https://github.com/safeuq/ideate-editor/issues/924 — Up and Down with Enter before. */
  @Test
  fun upGoesFromTheNewLine() = withEditor {
    whileBusy {
      type("abc")
      session.key(EditorKey.ENTER)
      type("de")
      press(Key.DirectionUp)
      type("X")
    }
    settle()
    assertEquals("abXc\nde\n", file().text)
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/885 — Copy right after a selecting key took
   * the selection drawn before.
   */
  @Test
  fun copyTakesTheNewSelection() = withEditor {
    whileBusy {
      type("abc")
      press(Key.DirectionLeft, Key.ShiftLeft)
      runInEditor("\$Copy")
    }
    settle()
    assertEquals("c", clipboard.copied?.text)
    assertEquals("abc\n", file().text)
  }

  /** Bug: https://github.com/safeuq/ideate-editor/issues/885 — and Cut deleted that older one. */
  @Test
  fun cutTakesTheNewSelection() = withEditor {
    whileBusy {
      type("abc")
      press(Key.DirectionLeft, Key.ShiftLeft)
      runInEditor("\$Cut")
      type("X")
    }
    settle()
    assertEquals("c", clipboard.copied?.text)
    assertEquals("abX", file().text.trimEnd())
  }

  /** Bug: https://github.com/safeuq/ideate-editor/issues/924 — closing the tab loses no letter. */
  @Test
  fun closingRunsWhatWaitsFirst() = withEditor {
    whileBusy {
      type("abc")
      press(Key.DirectionLeft)
      type("X")
      session.closeEditor(path)
    }
    settle()
    assertEquals("abcX".toList(), typed.toList())
    assertEquals(emptyList(), session.state.value.editors.map { it.path })
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/924 — nor does an editor that is hidden.
   */
  @Test
  fun aHiddenEditorDoesNotHoldKeys() = withEditor {
    whileBusy {
      type("abcdef")
      press(Key.DirectionLeft)
      type("X")
      isOnScreen = false
      waitForIdle()
    }
    fakeBackend.settle()
    assertEquals("abcdeXf\n", file().text)
  }

  /** Bug: https://github.com/safeuq/ideate-editor/issues/924 — nor one in the background. */
  @Test
  fun theBackgroundDoesNotHoldKeys() = withEditor {
    whileBusy {
      type("abcdef")
      press(Key.DirectionLeft)
      type("X")
      window.lifecycle.currentState = Lifecycle.State.CREATED
      // From the menu, in a window that isn't drawn.
      press(Key.DirectionLeft)
      type("Y")
    }
    fakeBackend.settle()
    assertEquals("abcdeYXf\n", file().text)
  }

  /** Bug: https://github.com/safeuq/ideate-editor/issues/924 — Undo stays behind the key too. */
  @Test
  fun undoStaysInOrder() = withEditor {
    whileBusy {
      type("abc")
      press(Key.DirectionLeft)
      type("X")
      session.undo()
      type("Y")
    }
    settle()
    assertEquals("abcXY".toList(), typed.toList())
    val order = sent.filter { it == "RdTypeKeyRequest" || it == "RdUndoRedoRequest" }
    assertEquals(List(4) { "RdTypeKeyRequest" } + "RdUndoRedoRequest" + "RdTypeKeyRequest", order)
  }
}
