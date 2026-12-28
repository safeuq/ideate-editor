package io.github.safeuq.ideate.client.session

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.collectAsState
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.platform.ClipboardManager
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.click
import androidx.compose.ui.test.isFocused
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.withKeyDown
import androidx.compose.ui.text.AnnotatedString
import com.jetbrains.rd.ide.model.RdFileEditorCompositeId
import com.jetbrains.rd.ide.model.RdFileIdNew
import com.jetbrains.rd.ide.model.RdProjectId
import io.github.safeuq.ideate.client.IdeateBundle
import io.github.safeuq.ideate.client.connect.ConnectionKind
import io.github.safeuq.ideate.client.testing.FakeBackend
import io.github.safeuq.ideate.client.testing.MemoryText
import io.github.safeuq.ideate.client.testing.addSolution
import io.github.safeuq.ideate.client.testing.answerFileOpen
import io.github.safeuq.ideate.client.testing.expectEditorSchemes
import io.github.safeuq.ideate.client.testing.openDocument
import io.github.safeuq.ideate.client.testing.savedTabs
import io.github.safeuq.ideate.client.testing.sendEditorSchemes
import io.github.safeuq.ideate.client.testing.setCompositeEditor
import io.github.safeuq.ideate.client.testing.showUi
import io.github.safeuq.ideate.client.testing.testFonts
import io.github.safeuq.ideate.client.ui.ClientScreen
import io.github.safeuq.ideate.client.ui.IS_MAC
import io.github.safeuq.ideate.client.ui.MenuItem
import io.github.safeuq.ideate.client.ui.ValueActions
import io.github.safeuq.ideate.client.ui.theme.LocalClientFonts
import io.github.safeuq.ideate.client.ui.treeActions
import java.nio.file.Files
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlinx.coroutines.flow.update
import kotlinx.serialization.json.JsonNull

/** Two texts of the client in a diff tab: Compare Value with Clipboard (issue 863). */
@OptIn(ExperimentalTestApi::class)
class TextDiffTest {
  private val fakeBackend = FakeBackend()

  @AfterTest fun closeBackend() = fakeBackend.close()

  private val scheme =
    EditorScheme(
      "Test",
      listOf(
        mapOf(
          "TEXT" to TextStyle(foreground = 0xFFBCBEC4, background = 0xFF1E1F22),
          "DIFF_MODIFIED" to TextStyle(background = 0xFF2F3E5C),
          "DIFF_INSERTED" to TextStyle(background = 0xFF294436),
          "DIFF_DELETED" to TextStyle(background = 0xFF484A4A),
        ),
      ),
      listOf(emptyMap()),
      emptyMap(),
    )

  private fun compared(left: String, right: String) =
    TextDiff(TextDiff.path(1), "Test", listOf("Left", "Right"), listOf(left, right))

  /** What is marked on each side: the text, and whether it is whole lines. */
  private fun TextDiff.marked() =
    editors(scheme).values.map { file ->
      file.highlights.map { file.text.substring(it.start, it.end) to it.wholeLines }
    }

  /**
   * The lines that differ are marked, and in them the words.
   *
   * Bug: https://github.com/safeuq/ideate-editor/issues/863
   */
  @Test
  fun linesAndWordsThatDifferAreMarked() {
    val diff = compared("one\ntwo red\nthree\nfour", "one\ntwo blue\nthree\nnew\nfour")
    assertEquals(listOf(DiffChange(1, 2, 1, 2), DiffChange(3, 3, 3, 4)), diff.tab().changes)
    assertEquals(
      listOf(
        listOf("two red" to true, "" to true, "red" to false),
        listOf("two blue" to true, "new" to true, "blue" to false),
      ),
      diff.marked(),
    )
    val right = diff.editors(scheme).values.last().highlights
    assertEquals(0xFF294436, right.single { it.start == 19 }.style.background)
    assertEquals(0xFF2F3E5C, right.single { !it.wholeLines }.style.background)
  }

  /**
   * The same texts have no marks; an empty clipboard makes the whole value new.
   *
   * Bug: https://github.com/safeuq/ideate-editor/issues/863
   */
  @Test
  fun equalAndEmptyTexts() {
    assertEquals(emptyList(), compared("a\nb", "a\nb").tab().changes)
    assertEquals(emptyList(), compared("", "").tab().changes)
    val empty = compared("", "a\nb")
    assertEquals(DiffChange(0, 1, 0, 2), empty.tab().changes.single())
    assertEquals("a\nb" to true, empty.marked().last().first())
    assertEquals("a\nb\nc", TextDiff.textOf("a\r\nb\rc"))
  }

  /**
   * Lines without anything in common still show, at any place of the texts.
   *
   * Bug: https://github.com/safeuq/ideate-editor/issues/863
   */
  @Test
  fun changesAtTheEndsOfTheTexts() {
    val diff = compared("x\nsame\n", "same\ny")
    val lines = listOf(3, 2)
    for (change in diff.tab().changes) {
      assertEquals(true, change.end1 <= lines[0] && change.end2 <= lines[1], "$change")
    }
    assertEquals(DiffChange(0, 1, 0, 0), diff.tab().changes.first())
    assertEquals("y" to true, diff.marked().last().last { it.second })
  }

  private val path = "/home/demo/Main.java"
  private lateinit var project: RdProjectId

  private fun sessionWithAFile(slot: OpenEditors.Slot? = null): ClientSession {
    lateinit var composite: RdFileEditorCompositeId
    fakeBackend.backend { protocol ->
      protocol.expectEditorSchemes()
      val solution = protocol.addSolution(1, "/home/demo")
      solution.isLoaded.set(true)
      project = solution.projectId
      composite = protocol.answerFileOpen(project, path, 7, 24)
    }
    fakeBackend.settle()
    val session = fakeBackend.session("/home/demo", initialFile = path, savedEditors = slot)
    fakeBackend.settle()
    fakeBackend.backend { protocol ->
      protocol.openDocument(
        project,
        path,
        "class Main {}",
        fileId = RdFileIdNew(7, 7, 0),
        withCaret = true,
      )
      protocol.setCompositeEditor(composite, 24)
    }
    fakeBackend.settle()
    return session
  }

  private fun ClientSession.compare(clipboard: String, value: String): String {
    val before = state.value.diffs.keys
    compareValueWithClipboard(clipboard, value)
    val deadline = System.nanoTime() + 5_000_000_000
    while (state.value.diffs.keys == before && System.nanoTime() < deadline) Thread.sleep(10)
    fakeBackend.settle()
    return (state.value.diffs.keys - before).single()
  }

  /**
   * The tab opens after the selected one and takes its place; each comparison gets its own. Closing
   * it forgets both texts, and the file is selected again.
   *
   * Bug: https://github.com/safeuq/ideate-editor/issues/863
   */
  @Test
  fun closingTheTabForgetsTheTexts() {
    val session = sessionWithAFile()
    val first = session.compare("from here\r\n", "from there\n")
    val second = session.compare("", "other")
    val state = session.state.value
    assertEquals(listOf(path, first, second), state.editors.map { it.path })
    assertEquals(second, state.selectedEditor)
    assertEquals("Clipboard vs Selected Value", state.editors.last().name)
    val sides = state.diffs.getValue(first).sides
    assertEquals(listOf("From clipboard", "Selected Value"), sides.map { it.title })
    assertEquals(
      listOf("from here\n", "from there\n"),
      sides.map { state.embeddedEditors.getValue(it.key).text },
    )

    session.closeEditor(second)
    session.closeEditor(first)
    fakeBackend.settle()
    val closed = session.state.value
    assertEquals(listOf(path), closed.editors.map { it.path })
    assertEquals(path, closed.selectedEditor)
    assertEquals(emptyMap(), closed.diffs)
    assertEquals(emptyMap(), closed.embeddedEditors)
  }

  /**
   * What is saved for the next start, and what the next session takes over after a lost connection,
   * has the other tabs only: the texts are gone by then.
   *
   * Bug: https://github.com/safeuq/ideate-editor/issues/863
   */
  @Test
  fun onlyTheOtherTabsOutliveTheSession() {
    val slot =
      OpenEditors(
          MemoryText(),
          JetBrainsWorkspace(emptyList(), Files.createTempDirectory("ideate").toFile()),
        )
        .slot("link")
    val session = sessionWithAFile(slot)
    session.compare("secret one", "secret two")
    Thread.sleep(ClientSession.SAVE_DELAY_MS + 500)
    fakeBackend.settle()
    val saved = checkNotNull(slot.savedTabs(project.value))
    assertEquals(listOf(path to true), saved.map { it.path to it.current })

    val shown = session.state.value
    val screen =
      SavedSession(
          ConnectionKind.LINK,
          "tcp://127.0.0.1:1",
          null,
          null,
          "identity",
          "link",
          SavedScreen.of(shown, emptyMap()),
        )
        .encode()
    assertFalse("secret" in screen)
    val restored = checkNotNull(SavedSession.decode(screen)).screen.toState()
    assertEquals(listOf(path) to path, restored.editors.map { it.path } to restored.selectedEditor)

    val next = handOver(shown, SessionState(), emptySet()).shown
    assertEquals(listOf(path) to path, next.editors.map { it.path } to next.selectedEditor)
    assertEquals(listOf(listOf(path)), next.splitters.orderedWindows.map { it.paths })
  }

  /**
   * F7 goes to the next difference on both sides, and nothing can be typed. The colours come with
   * the scheme, also when it arrives after the tab.
   *
   * Bug: https://github.com/safeuq/ideate-editor/issues/863
   */
  @Test
  fun theKeysGoToTheNextDifference() {
    val session = sessionWithAFile()
    val diff = session.compare("a\nsame\nb", "x\nsame\ny")
    fun sides() =
      session.state.value.run {
        diffs.getValue(diff).sides.map { embeddedEditors.getValue(it.key) }
      }
    assertEquals(listOf(0, 0), sides().map { it.highlights.size })
    fakeBackend.backend { it.sendEditorSchemes() }
    fakeBackend.settle()
    assertEquals(listOf(2, 2), sides().map { side -> side.highlights.count { it.wholeLines } })
    val clipboard = FakeClipboard(null)
    showUi(
      1200,
      800,
      {
        CompositionLocalProvider(
          LocalClientFonts provides testFonts,
          LocalClipboardManager provides clipboard,
        ) {
          ClientScreen(session.state.collectAsState().value, session)
        }
      },
    ) {
      waitForIdle()
      onNodeWithText("From clipboard").assertExists()
      onNodeWithText("Selected Value").assertExists()
      // Nobody analyses these texts; the icon said "paused".
      onNodeWithContentDescription(IdeateBundle.message("inspections.widget")).assertDoesNotExist()
      assertEquals(sides().last().path, session.state.value.focusedEmbedded)
      // The rest of the caret's line tells where the caret is.
      onNode(isFocused()).performKeyInput {
        pressKey(Key.F7)
        withKeyDown(Key.ShiftLeft) { pressKey(Key.MoveEnd) }
        withKeyDown(if (IS_MAC) Key.MetaLeft else Key.CtrlLeft) { pressKey(Key.C) }
      }
      waitForIdle()
      assertEquals("y", clipboard.text)
      onNode(isFocused()).performKeyInput { pressKey(Key.A) }
      fakeBackend.settle()
      waitForIdle()
      assertEquals(listOf("a\nsame\nb", "x\nsame\ny"), sides().map { it.text })
    }
  }

  /**
   * The toolbar's arrows go to the next and the previous difference on both sides; one is off when
   * there is none that way from the caret. The focus stays in the text. They work while the program
   * is paused, when F7 is Step Into.
   *
   * Bug: https://github.com/safeuq/ideate-editor/issues/1016
   */
  @Test
  fun theArrowsGoToTheNextDifference() {
    val session = sessionWithAFile()
    fakeBackend.backend { it.sendEditorSchemes() }
    fakeBackend.settle()
    session.compare("same\na\nsame\nb\nsame", "same\nx\nsame\ny\nsame")
    val clipboard = FakeClipboard(null)
    showUi(
      1200,
      800,
      {
        CompositionLocalProvider(
          LocalClientFonts provides testFonts,
          LocalClipboardManager provides clipboard,
        ) {
          ClientScreen(session.state.collectAsState().value, session)
        }
      },
    ) {
      val previous = onNodeWithContentDescription("Previous Difference")
      val next = onNodeWithContentDescription("Next Difference")
      fun lineAtTheCaret(): String? {
        onNode(isFocused()).performKeyInput {
          withKeyDown(Key.ShiftLeft) { pressKey(Key.MoveEnd) }
          withKeyDown(if (IS_MAC) Key.MetaLeft else Key.CtrlLeft) { pressKey(Key.C) }
          pressKey(Key.MoveHome)
        }
        waitForIdle()
        return clipboard.text
      }
      waitForIdle()
      previous.assertIsNotEnabled()
      next.performClick()
      assertEquals("x", lineAtTheCaret())
      previous.assertIsNotEnabled()
      next.performClick()
      assertEquals("y", lineAtTheCaret())
      next.assertIsNotEnabled()
      previous.performTouchInput { click() }
      assertEquals("x", lineAtTheCaret())
      next.assertIsEnabled()
      val programs = fakeBackend.connection.debugSessions.getValue(project.value)
      programs.state.update {
        it.copy(tabs = listOf(DebugTab("1", "Main", paused = true)), selected = "1")
      }
      waitUntil(timeoutMillis = 5_000) { session.state.value.pausedTab != null }
      onNode(isFocused()).performKeyInput { pressKey(Key.F7) }
      assertEquals("x", lineAtTheCaret())
      next.performClick()
      assertEquals("y", lineAtTheCaret())
    }
  }

  private class FakeClipboard(var text: String?) : ClipboardManager {
    var reads = 0

    override fun getText(): AnnotatedString? {
      reads++
      return text?.let(::AnnotatedString)
    }

    override fun setText(annotatedString: AnnotatedString) {
      text = annotatedString.text
    }
  }

  /**
   * The clipboard is read on the click only, and one without a text counts as an empty text. Here
   * for a value that an open window still shows after the program went on.
   *
   * Bug: https://github.com/safeuq/ideate-editor/issues/863
   */
  @Test
  fun theClipboardIsReadOnTheClickOnly() {
    val session = sessionWithAFile()
    val value =
      DebugValue(
        1,
        null,
        DebugValue.Place.VALUE,
        "list",
        listOf(ValueText("1, 2", ValueStyle.PLAIN)),
        raw = "1, 2",
      )
    val tree = ValueTree(DebugVariables(JsonNull, rows = mapOf(1 to value))) { _, _ -> }
    tree.setPast(true)
    val clipboard = FakeClipboard(null)
    lateinit var actions: ValueActions
    showUi(
      400,
      300,
      {
        CompositionLocalProvider(LocalClipboardManager provides clipboard) {
          actions = treeActions(tree, DebugTab("9", "Main"), session.state.value, session)
        }
      },
    ) {
      waitForIdle()
      val entry =
        actions.entries(listOf(value)).filterIsInstance<MenuItem>().single {
          it.label == "Compare Value with Clipboard"
        }
      assertEquals(0, clipboard.reads)
      entry.onClick()
      assertEquals(1, clipboard.reads)
    }
    val deadline = System.nanoTime() + 5_000_000_000
    while (session.state.value.diffs.isEmpty() && System.nanoTime() < deadline) Thread.sleep(10)
    val state = session.state.value
    val texts =
      state.diffs.values.single().sides.map { state.embeddedEditors.getValue(it.key).text }
    assertEquals(listOf("", "1, 2"), texts)
  }
}
