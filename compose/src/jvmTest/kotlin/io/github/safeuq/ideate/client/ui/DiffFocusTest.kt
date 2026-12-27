package io.github.safeuq.ideate.client.ui

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.click
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performMouseInput
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.dp
import io.github.safeuq.ideate.client.session.DiffChange
import io.github.safeuq.ideate.client.session.DiffSide
import io.github.safeuq.ideate.client.session.DiffTab
import io.github.safeuq.ideate.client.session.UnifiedLineNumbers
import io.github.safeuq.ideate.client.testing.FakeBackend
import io.github.safeuq.ideate.client.testing.addSolution
import io.github.safeuq.ideate.client.testing.boundsOfText
import io.github.safeuq.ideate.client.testing.expectEditorSchemes
import io.github.safeuq.ideate.client.testing.openDocument
import io.github.safeuq.ideate.client.testing.sendEditorSchemes
import io.github.safeuq.ideate.client.testing.showUi
import io.github.safeuq.ideate.client.testing.testFonts
import io.github.safeuq.ideate.client.ui.theme.LocalClientFonts
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals

/** The keyboard focus in a diff's panes. */
@OptIn(ExperimentalTestApi::class)
class DiffFocusTest {
  private val fakeBackend = FakeBackend()

  @AfterTest fun closeBackend() = fakeBackend.close()

  private fun SemanticsNode.all(): List<SemanticsNode> =
    listOf(this) + children.flatMap { it.all() }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/638
   *
   * The backend asks for the focus as it opens a diff, before the sides' texts are there. The right
   * side takes it once it shows; the next file's diff keeps it on the side clicked last.
   *
   * The same after a finger's tap (issue 667), as no keyboard opens in a side (issue 668): never
   * where nothing can be typed, and in a side with the current version (issue 649) only once its
   * text is clicked.
   */
  @Test
  fun `a diff takes the focus once its sides show`() {
    fakeBackend.backend { protocol ->
      protocol.expectEditorSchemes()
      protocol.openDocument(protocol.addSolution(1, "/home/demo").projectId, PATH, "class A {}\n")
    }
    fakeBackend.settle()
    val session = fakeBackend.session("/home/demo")
    fakeBackend.settle()
    fakeBackend.backend { protocol -> protocol.sendEditorSchemes() }
    fakeBackend.settle()
    val cases =
      listOf(
        Triple(false, false, false),
        Triple(true, false, false),
        Triple(true, true, false),
        Triple(true, true, true),
      )
    // The session's count, which only rises: a screen made anew does not answer the last one again.
    var requests by mutableStateOf(0)
    for ((finger, editable, locked) in cases) {
      var keyboards = 0
      var shownFile by mutableStateOf("first")
      var hasTexts by mutableStateOf(false)
      var isDiffShown by mutableStateOf(true)
      showUi(
        1200,
        800,
        {
          CompositionLocalProvider(
            LocalClientFonts provides testFonts,
            LocalEditorTextInput provides
              {
                keyboards++
                Modifier
              },
          ) {
            val state = session.state.collectAsState().value
            val file = state.editors.single().copy(editable = editable)
            val sides =
              listOf("left", "right").map {
                val lock = "expui/general/locked.svg".takeIf { locked }
                DiffSide("The $it side", "$shownFile $it", titleIcon = lock)
              }
            ClientScreen(
              state.copy(
                diffs = if (isDiffShown) mapOf(file.path to DiffTab(sides)) else emptyMap(),
                embeddedEditors = if (hasTexts) sides.associate { it.key to file } else emptyMap(),
                editorFocusRequests = requests,
              ),
              session,
            )
          }
        },
      ) {
        fun settle() {
          mainClock.advanceTimeBy(1_000)
          waitForIdle()
        }
        settle()
        if (finger) onNodeWithText("The left side").performTouchInput { click() }
        else onNodeWithText("The left side").performMouseInput { click() }
        requests++
        settle()
        assertEquals(null, focusedSide(), "no side is there yet")
        hasTexts = true
        settle()
        assertEquals("right", focusedSide(), "finger = $finger")
        assertEquals(0, keyboards)
        val rightTitle = boundsOfText("The right side")
        if (finger)
          for (beforeTitle in 5..60 step 5) {
            onRoot().performTouchInput {
              click(
                Offset((rightTitle.left - beforeTitle.dp).toPx(), rightTitle.bottom.toPx() + 15),
              )
            }
            settle()
          }
        settle()
        assertEquals(0, keyboards, "a finger on a line number")
        val leftTitle = boundsOfText("The left side")
        onRoot().performMouseInput {
          click(Offset(leftTitle.left.toPx() + 150, leftTitle.bottom.toPx() + 60))
        }
        settle()
        assertEquals("left", focusedSide())
        hasTexts = false
        shownFile = "second"
        settle()
        hasTexts = true
        settle()
        assertEquals("left", focusedSide(), "the next file")
        assertEquals(editable && !locked, keyboards > 0, "locked = $locked")
        assertEquals("second left", session.state.value.focusedEmbedded)
        isDiffShown = false
        settle()
        fakeBackend.settle()
        assertEquals(null, session.state.value.focusedEmbedded, "the typing goes to the tab again")
      }
    }
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/796
   *
   * In a Unified diff the soft keyboard opens for a line of the file and goes away with a tap on a
   * deleted line, which takes no letters.
   */
  @Test
  fun `the soft keyboard is there for the file's lines of a Unified diff only`() {
    fakeBackend.backend { protocol ->
      protocol.expectEditorSchemes()
      val text = "int a = 1;\nint b = 10;\nint b = 100;\n"
      protocol.openDocument(protocol.addSolution(1, "/home/demo").projectId, PATH, text)
    }
    fakeBackend.settle()
    val session = fakeBackend.session("/home/demo")
    fakeBackend.settle()
    fakeBackend.backend { protocol -> protocol.sendEditorSchemes() }
    fakeBackend.settle()
    // Line 1, "int b = 10;", is the old revision's.
    val numbers =
      UnifiedLineNumbers(
        left = listOf(DiffChange(0, 2, 0, 2)),
        right = listOf(DiffChange(0, 1, 0, 1), DiffChange(2, 3, 1, 2)),
      )
    showUi(
      1200,
      800,
      {
        CompositionLocalProvider(
          LocalClientFonts provides testFonts,
          LocalEditorTextInput provides { Modifier.testTag("soft keyboard") },
        ) {
          val state = session.state.collectAsState().value
          val file = state.editors.single().copy(editable = true)
          val side = DiffSide("The file", "unified")
          ClientScreen(
            state.copy(
              diffs = mapOf(file.path to DiffTab(listOf(side), unifiedLineNumbers = numbers)),
              embeddedEditors = mapOf(side.key to file),
            ),
            session,
          )
        }
      },
    ) {
      mainClock.advanceTimeBy(1_000)
      waitForIdle()
      val title = boundsOfText("The file")
      fun tap(line: Int): Boolean {
        val middle = title.bottom + FIRST_ROW_MIDDLE + ROW_HEIGHT * line
        onRoot().performTouchInput { click(Offset(title.left.toPx() + 150, middle.toPx())) }
        mainClock.advanceTimeBy(1_000)
        waitForIdle()
        return onAllNodesWithTag("soft keyboard").fetchSemanticsNodes().isNotEmpty()
      }
      assertEquals(listOf(true, false, true), listOf(0, 1, 2).map(::tap))
    }
  }

  private fun ComposeUiTest.focusedSide(): String? {
    val right = boundsOfText("The right side").left
    val left = boundsOfText("The left side").left
    val focused =
      onRoot()
        .fetchSemanticsNode()
        .all()
        .filter { it.config.getOrNull(SemanticsProperties.Focused) == true }
        // The root itself holds the focus while no view has it.
        .map { with(density) { it.boundsInRoot.left.toDp() } }
        .filter { it >= left - TITLE_ICON_ROOM }
    return focused.maxOrNull()?.let { if (it >= right - TITLE_ICON_ROOM) "right" else "left" }
  }

  private companion object {
    const val PATH = "/home/demo/Main.java"
    /** A side starts this much before its title at most: the lock comes first. */
    val TITLE_ICON_ROOM = 40.dp
    val FIRST_ROW_MIDDLE = 24.dp
    val ROW_HEIGHT = 21.dp
  }
}
