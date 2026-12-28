package io.github.safeuq.ideate.client.ui

import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.click
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performMouseInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import com.jetbrains.rd.ide.model.RdFileEditorCompositeId
import com.jetbrains.rd.ide.model.RdFileIdNew
import com.jetbrains.rd.ide.model.RdProjectId
import io.github.safeuq.ideate.client.session.EditorFile
import io.github.safeuq.ideate.client.session.EditorScheme
import io.github.safeuq.ideate.client.session.Lookup
import io.github.safeuq.ideate.client.session.LookupItem
import io.github.safeuq.ideate.client.session.QuickDocumentation
import io.github.safeuq.ideate.client.session.SessionState
import io.github.safeuq.ideate.client.session.TextStyle
import io.github.safeuq.ideate.client.testing.FakeBackend
import io.github.safeuq.ideate.client.testing.ResizableWindow
import io.github.safeuq.ideate.client.testing.addSolution
import io.github.safeuq.ideate.client.testing.answerFileOpen
import io.github.safeuq.ideate.client.testing.expectEditorSchemes
import io.github.safeuq.ideate.client.testing.openDocument
import io.github.safeuq.ideate.client.testing.sendEditorSchemes
import io.github.safeuq.ideate.client.testing.setCompositeEditor
import io.github.safeuq.ideate.client.testing.showUi
import io.github.safeuq.ideate.client.testing.testFonts
import io.github.safeuq.ideate.client.ui.theme.LocalClientFonts
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull

/**
 * The documentation of the symbol the mouse rests on.
 *
 * Bug: https://github.com/safeuq/ideate-editor/issues/714
 */
@OptIn(ExperimentalTestApi::class)
class HoverDocumentationTest {
  private val scheme =
    EditorScheme(
      "Test",
      listOf(mapOf("TEXT" to TextStyle(foreground = 0xFFBCBEC4, background = 0xFF1E1F22))),
      listOf(mapOf("CARET_ROW_COLOR" to 0xFF26282E)),
      emptyMap(),
    )
  private val asked = mutableListOf<Int?>()
  private var page by mutableStateOf<Int?>(null)
  private var lookup by mutableStateOf<Lookup?>(null)
  private var hasReadOnlyHint by mutableStateOf(false)
  private val owners = PopupOwners()

  private fun show(test: ComposeUiTest.() -> Unit) {
    val file =
      EditorFile("/A.java", "aSymbolWithALongName()\n\n", emptyList(), emptyList(), editable = true)
    val actions =
      EditorActions(
        {},
        {},
        { _, _, _ -> },
        {},
        {},
        hoverDocumentation = {
          asked += it
          page = it
        },
      )
    showUi(
      400,
      200,
      {
        CompositionLocalProvider(
          LocalClientFonts provides testFonts,
          LocalPopupOwners provides owners,
        ) {
          EditorView(
            file,
            scheme,
            actions,
            Modifier.size(400.dp, 200.dp).testTag("editor"),
            lookup = lookup,
            closeReadOnlyHint = { hasReadOnlyHint = false }.takeIf { hasReadOnlyHint },
            hoverDocumentation =
              page?.let { offset ->
                { BasicText("page at $offset", Modifier.size(80.dp, 40.dp).testTag("page")) }
              },
          )
        }
      },
    ) {
      mainClock.autoAdvance = false
      // The first event inside the editor isn't a move yet.
      restAt("editor", 380f, 190f, milliseconds = 100)
      test()
    }
  }

  /** The mouse goes there, in dp, and rests. */
  private fun ComposeUiTest.restAt(tag: String, x: Float, y: Float, milliseconds: Long = 1500) {
    onNodeWithTag(tag).performMouseInput { moveTo(Offset(x * density, y * density)) }
    mainClock.advanceTimeBy(milliseconds)
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/714
   *
   * It is asked for once, with the symbol's start, after the mouse rested. It stays while the mouse
   * is over it and after a click in it; a click in the editor closes it.
   */
  @Test
  fun theMouseOnASymbolShowsItsPage() = show {
    restAt("editor", 100f, 10f, milliseconds = 100)
    assertEquals(emptyList(), asked)
    restAt("editor", 104f, 10f)
    assertEquals(listOf<Int?>(0), asked)
    onNodeWithText("page at 0").assertExists()

    restAt("page", 5f, 5f)
    onNodeWithText("page at 0").assertExists()
    onNodeWithTag("page").performMouseInput { click(Offset(5f, 5f)) }
    restAt("editor", 380f, 190f)
    onNodeWithText("page at 0").assertExists()

    onNodeWithTag("editor").performMouseInput { click(Offset(380f * density, 190f * density)) }
    mainClock.advanceTimeBy(500)
    onNodeWithText("page at 0").assertDoesNotExist()
    assertEquals(listOf(0, null), asked)
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/947
   *
   * With the completion list open the mouse shows no page over it, and after it only once it moves.
   */
  @Test
  fun anOpenCompletionListKeepsThePageAway() = show {
    lookup = Lookup("/A.java", emptyList(), 0, "", true, null)
    mainClock.advanceTimeBy(100)
    restAt("editor", 100f, 10f)
    lookup = null
    mainClock.advanceTimeBy(1500)
    assertEquals(emptyList(), asked)
    restAt("editor", 104f, 10f)
    assertEquals(listOf<Int?>(0), asked)
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/954
   *
   * Escape closes it. When a popup goes, the window reports a move at the place where the mouse
   * rests: only another place shows the page again.
   */
  @Test
  fun afterEscapeItWaitsForAMove() = show {
    onNodeWithTag("editor").performMouseInput { click(Offset(100f * density, 10f * density)) }
    restAt("editor", 104f, 10f)
    assertEquals(listOf<Int?>(0), asked)
    onNodeWithTag("editor").performKeyInput { pressKey(Key.Escape) }
    restAt("editor", 104f, 10f)
    assertEquals(listOf(0, null), asked)
    restAt("editor", 100f, 10f)
    assertEquals(listOf(0, null, 0), asked)
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/1029
   *
   * A window that opens closes it, also after a click in it, and the one the mouse still waits for.
   * It comes back once the mouse moves.
   */
  @Test
  fun aDialogClosesIt() = show {
    fun openDialog() {
      owners.settle(SessionState(cannotFindFile = "File.java"), emptyList())
      mainClock.advanceTimeBy(1500)
      owners.settle(SessionState(), emptyList())
      mainClock.advanceTimeBy(1500)
    }
    restAt("editor", 100f, 10f)
    onNodeWithTag("page").performMouseInput { click(Offset(5f, 5f)) }
    assertEquals(listOf<Int?>(0), asked)
    openDialog()
    onNodeWithText("page at 0").assertDoesNotExist()
    assertEquals(listOf(0, null), asked)

    restAt("editor", 104f, 10f, milliseconds = 100)
    openDialog()
    assertEquals(listOf(0, null), asked)
    restAt("editor", 100f, 10f)
    assertEquals(listOf(0, null, 0), asked)
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/1029
   *
   * "File is read-only" goes too.
   */
  @Test
  fun aDialogClosesTheReadOnlyHint() = show {
    hasReadOnlyHint = true
    mainClock.advanceTimeBy(100)
    assertEquals(true, hasReadOnlyHint)
    owners.settle(SessionState(cannotFindFile = "File.java"), emptyList())
    mainClock.advanceTimeBy(100)
    assertEquals(false, hasReadOnlyHint)
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/714
   *
   * Without a click it closes soon after the mouse left the symbol and the popup.
   */
  @Test
  fun itClosesWhenTheMouseLeaves() = show {
    restAt("editor", 100f, 10f)
    restAt("editor", 380f, 190f)
    onNodeWithText("page at 0").assertDoesNotExist()
    assertEquals(listOf(0, null), asked)
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/714
   *
   * The page can go by a click in it, to the tool window: the next move shows it again.
   */
  @Test
  fun theMouseWorksAfterThePageWentElsewhere() = show {
    restAt("editor", 100f, 10f)
    restAt("page", 5f, 5f)
    onNodeWithTag("page").performMouseInput { click(Offset(5f, 5f)) }
    page = null
    mainClock.advanceTimeBy(500)
    restAt("editor", 100f, 10f)
    restAt("editor", 104f, 10f)
    onNodeWithText("page at 0").assertExists()
  }

  /** Bug: https://github.com/safeuq/ideate-editor/issues/714 */
  @Test
  fun aSymbolIsAnIdentifierOrOneCharacter() {
    val text = "a.count1 (b)"
    assertEquals(
      listOf(0..0, 1..1, 2..7, 2..7, null, 9..9, null),
      listOf(0, 1, 2, 7, 8, 9, 12).map { HoverContext.wordAt(text, it) },
    )
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/941
   *
   * Another window takes the focus: the completion list closes, also while the mouse's page is up,
   * which never has the focus itself. Through the whole screen, as the pane tells the editor which
   * popup is at the caret.
   */
  @Test
  fun anotherWindowClosesTheCompletionListUnderThePage() =
    FakeBackend().use { fake ->
      val path = "/work/alpha/File.java"
      lateinit var project: RdProjectId
      lateinit var composite: RdFileEditorCompositeId
      fake.backend { protocol ->
        protocol.expectEditorSchemes()
        val solution = protocol.addSolution(1, "/work/alpha")
        solution.isLoaded.set(true)
        project = solution.projectId
        composite = protocol.answerFileOpen(project, path, 1, 1)
      }
      fake.settle()
      val session = fake.session("/work/alpha", initialFile = path)
      fake.settle()
      fake.backend { protocol ->
        protocol.sendEditorSchemes()
        protocol.openDocument(
          project,
          path,
          "text",
          fileId = RdFileIdNew(1, 1, 0),
          withCaret = true,
        )
        protocol.setCompositeEditor(composite, 1)
      }
      fake.settle()
      var isWindowFocused by mutableStateOf(true)
      showUi(
        1200,
        900,
        {
          CompositionLocalProvider(LocalClientFonts provides testFonts) {
            ResizableWindow(DpSize(1200.dp, 900.dp), isWindowFocused) {
              val state = session.state.collectAsState().value
              val page = QuickDocumentation(path, isHover = true)
              ClientScreen(state.copy(quickDocumentation = page), session)
            }
          }
        },
      ) {
        // Not a click: its caret step waits for an answer, and the list for that.
        session.selectEditor(path, requestFocus = true)
        fake.settle()
        waitForIdle()
        session.complete()
        fake.settle()
        val item = LookupItem("one", "one", "one", "", "", null, false, false)
        fake.client { session.showLookup(Lookup(path, listOf(item), 0, "", true, null, "list")) }
        waitForIdle()
        assertNotNull(session.state.value.lookup)
        isWindowFocused = false
        waitForIdle()
        fake.settle()
        assertNull(session.state.value.lookup)
      }
    }
}
