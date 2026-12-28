package io.github.safeuq.ideate.client.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.isFocused
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performMouseInput
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.rightClick
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.dp
import io.github.safeuq.ideate.client.session.BreakpointSettings
import io.github.safeuq.ideate.client.session.BreakpointType
import io.github.safeuq.ideate.client.session.BreakpointsDialogState
import io.github.safeuq.ideate.client.session.BreakpointsState
import io.github.safeuq.ideate.client.session.EditorFile
import io.github.safeuq.ideate.client.session.EditorScheme
import io.github.safeuq.ideate.client.session.LineBreakpoint
import io.github.safeuq.ideate.client.session.MasterBreakpoint
import io.github.safeuq.ideate.client.session.ProjectBreakpoint
import io.github.safeuq.ideate.client.session.SessionState
import io.github.safeuq.ideate.client.session.TextStyle
import io.github.safeuq.ideate.client.testing.showUi
import io.github.safeuq.ideate.client.testing.testFonts
import io.github.safeuq.ideate.client.ui.theme.Islands
import io.github.safeuq.ideate.client.ui.theme.LocalClientFonts
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlinx.serialization.json.JsonPrimitive

/** The Breakpoints dialog (issue 538): when it saves, and what Remove leaves alone. */
@OptIn(ExperimentalTestApi::class)
class BreakpointsDialogTest {
  private fun breakpoint(name: String, time: Long, line: Int = 0, isDefault: Boolean = false) =
    ProjectBreakpoint(
      LineBreakpoint(
        JsonPrimitive(name),
        if (line < 0) "" else "/Main.java",
        line,
        enabled = true,
        temporary = false,
        generalDescription = "Line breakpoint",
        typeId = "line",
      ),
      displayText = name,
      shortText = name,
      isDefault = isDefault,
      group = null,
      description = null,
      timestamp = time,
      expressions = true,
    )

  private val saved = mutableListOf<Pair<String, BreakpointSettings>>()
  private val removed = mutableListOf<String>()
  private val masters = mutableListOf<MasterBreakpoint?>()
  private val added = mutableListOf<String>()
  private val moved = mutableListOf<Pair<List<String>, String?>>()
  private val described = mutableListOf<Pair<String, String>>()
  private var defaultGroup: String? = "unset"
  private val previews = mutableListOf<String>()
  private var readable = true
  private var closed = 0
  private var shown by mutableStateOf(true)
  private var session by mutableStateOf(SessionState())
  private var state by
    mutableStateOf(
      BreakpointsState(
        breakpointsDialog = BreakpointsDialogState(open = true),
        projectBreakpoints =
          listOf(
              breakpoint("first", 3),
              breakpoint("second", 2),
              breakpoint("always", 9, line = -1, isDefault = true),
            )
            .associateBy { it.key },
      ),
    )

  private fun key(name: String) = JsonPrimitive(name).toString()

  private fun showDialog(test: ComposeUiTest.() -> Unit) =
    showUi(
      1000,
      700,
      {
        CompositionLocalProvider(
          LocalClientFonts provides testFonts,
          LocalDialog provides
            { _, _, _, dialog ->
              Box(Modifier.size(1000.dp, 700.dp)) { dialog() }
            },
        ) {
          if (shown)
            BreakpointsDialog(
              session.copy(breakpoints = state),
              BreakpointsDialogActions(
                enable = { _, _ -> },
                save = { key, settings, master ->
                  saved += key to settings
                  masters += master
                },
                add = { typeId, onAdded ->
                  added += typeId
                  val new = breakpoint("new", 1)
                  state =
                    state.copy(projectBreakpoints = state.projectBreakpoints + (new.key to new))
                  onAdded(new.key)
                },
                move = { keys, group -> moved += keys to group },
                setDefaultGroup = { defaultGroup = it },
                describe = { key, description -> described += key to description },
                remove = { keys ->
                  removed += keys
                  state = state.copy(projectBreakpoints = state.projectBreakpoints - keys.toSet())
                },
                groupByFile = {},
                show = {},
                close = { closed++ },
              ),
              filePreview = {
                previews += it
                EditorFile(it, "one\ntwo", emptyList(), emptyList()).takeIf { readable }
              },
            ) { _, _, _ ->
              null
            }
        }
      },
      test,
    )

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/757
   *
   * The tree has the focus from the start: Down goes to the next breakpoint without a click.
   */
  @Test
  fun theArrowKeysWorkFromTheStart() {
    state = state.copy(breakpointsDialog = state.breakpointsDialog.copy(initial = key("first")))
    showDialog {
      onRoot().performKeyInput { pressKey(Key.DirectionDown) }
      waitForIdle()
      onNodeWithText("Remove once hit").performClick()
      waitForIdle()
      onNodeWithText("Done").performClick()
      waitForIdle()
    }
    assertEquals(listOf(key("first"), key("second")), saved.map { it.first })
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/538
   *
   * The fields go to the backend when another row is selected and when the dialog closes, each to
   * the breakpoint they belong to.
   */
  @Test
  fun fieldsAreSavedOnAnotherRowAndOnClose() {
    state = state.copy(breakpointsDialog = state.breakpointsDialog.copy(initial = key("first")))
    showDialog {
      onNodeWithText("Stack trace").performClick()
      waitForIdle()
      onNodeWithText("second").performClick()
      waitForIdle()
      assertEquals(listOf(key("first")), saved.map { it.first })
      assertTrue(saved[0].second.logStack)
      onNodeWithText("Remove once hit").performClick()
      waitForIdle()
      onNodeWithText("Done").performClick()
      waitForIdle()
    }
    assertEquals(listOf(key("first"), key("second")), saved.map { it.first })
    assertTrue(saved[1].second.temporary)
    assertEquals(false, saved[1].second.logStack)
    assertEquals(1, closed)
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/588
   *
   * The dialog no longer blocks, so it can be asked for again on another breakpoint while open, and
   * it can go without being closed (another project's tab): neither loses what was edited.
   */
  @Test
  fun askedForAgainItSelectsTheBreakpointAndNothingEditedIsLost() {
    state = state.copy(breakpointsDialog = state.breakpointsDialog.copy(initial = key("first")))
    showDialog {
      onNodeWithText("Stack trace").performClick()
      waitForIdle()
      state =
        state.copy(
          breakpointsDialog = state.breakpointsDialog.copy(initial = key("second"), asked = 1),
        )
      waitForIdle()
      assertEquals(listOf(key("first")), saved.map { it.first })
      assertTrue(saved[0].second.logStack)
      onNodeWithText("Remove once hit").performClick()
      waitForIdle()
      shown = false
      waitForIdle()
    }
    assertEquals(listOf(key("first"), key("second")), saved.map { it.first })
    assertTrue(saved[1].second.temporary)
    assertEquals(0, closed)
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/538
   *
   * A program that pauses changes the breakpoints' icons while the dialog is open: what was edited
   * stays, and closing still saves it.
   */
  @Test
  fun aChangeFromTheBackendKeepsWhatWasEdited() {
    state = state.copy(breakpointsDialog = state.breakpointsDialog.copy(initial = key("first")))
    showDialog {
      onNodeWithText("Stack trace").performClick()
      waitForIdle()
      val first = state.projectBreakpoints.getValue(key("first"))
      state =
        state.copy(
          projectBreakpoints =
            state.projectBreakpoints +
              (first.key to first.copy(fields = first.fields.copy(sessionIcon = "valid.svg"))),
        )
      waitForIdle()
      onNodeWithText("Done").performClick()
      waitForIdle()
    }
    assertTrue(saved.single().second.logStack)
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/538
   *
   * Remove takes the selected breakpoint without saving it and goes to the next; one that is always
   * there can't be removed.
   */
  @Test
  fun removeGoesToTheNextAndLeavesADefaultOne() {
    state = state.copy(breakpointsDialog = state.breakpointsDialog.copy(initial = key("first")))
    showDialog {
      onNodeWithContentDescription("Remove").assertIsEnabled().performClick()
      waitForIdle()
      assertEquals(listOf(key("first")), removed)
      assertEquals(0, onAllNodesWithText("first").fetchSemanticsNodes().size)
      onNodeWithText("second, Line breakpoint").assertExists()
      onNodeWithText("always").performClick()
      waitForIdle()
      onNodeWithContentDescription("Remove").assertIsNotEnabled()
      assertEquals(listOf(key("second")), saved.map { it.first })
    }
  }

  private fun type(id: String, title: String, canAdd: Boolean) =
    BreakpointType(
      id,
      0,
      title,
      null,
      null,
      null,
      null,
      null,
      suspendThread = true,
      temporary = true,
      panels = setOf("SUSPEND_POLICY", "ACTIONS", "DEPENDENCY"),
      canAdd = canAdd,
    )

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/538
   *
   * Add lists only the types that can be added this way, saves what was edited, and selects the new
   * breakpoint.
   */
  @Test
  fun addSavesAndSelectsTheNewOne() {
    state =
      state.copy(
        breakpointsDialog = state.breakpointsDialog.copy(initial = key("first")),
        breakpointTypes =
          listOf(type("line", "Lines", canAdd = false), type("field", "Fields", canAdd = true)),
      )
    showDialog {
      onNodeWithContentDescription("Add").performClick()
      waitForIdle()
      // Only the tree's group row.
      assertEquals(1, onAllNodesWithText("Lines").fetchSemanticsNodes().size)
      onNodeWithText("Fields").performClick()
      waitForIdle()
      onNodeWithText("new, Line breakpoint").assertExists()
    }
    assertEquals(listOf("field"), added)
    assertEquals(key("first"), saved.first().first)
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/538
   *
   * "Disable until" starts at none, takes another breakpoint, and is saved with the fields.
   */
  @Test
  fun aBreakpointWaitsForAnother() {
    state = state.copy(breakpointsDialog = state.breakpointsDialog.copy(initial = key("first")))
    showDialog {
      onNodeWithText("Leave enabled").assertIsNotEnabled()
      onNodeWithTag("masterBreakpoint").performClick()
      waitForIdle()
      // The tree's row, then the list's.
      onAllNodesWithText("second")[1].performClick()
      waitForIdle()
      onNodeWithText("Leave enabled").assertIsEnabled().performClick()
      waitForIdle()
      onNodeWithText("Done").performClick()
      waitForIdle()
    }
    assertEquals(listOf<MasterBreakpoint?>(MasterBreakpoint(key("second"), true)), masters)
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/692
   *
   * The list of "Disable until" has the newest first and those always there (timestamp 0) last. A
   * disabled one is grey, in the closed box too, but not while it is the selected row.
   */
  @Test
  fun theListOfDisableUntilIsAsIntelliJs() {
    val always = breakpoint("always", 0, line = -1, isDefault = true)
    val second = state.projectBreakpoints.getValue(key("second"))
    val off = second.copy(fields = second.fields.copy(enabled = false), description = "mine")
    state =
      state.copy(
        breakpointsDialog = state.breakpointsDialog.copy(initial = key("first")),
        projectBreakpoints =
          (state.projectBreakpoints.values + listOf(always, off, breakpoint("third", 5)))
            .associateBy { it.key },
      )
    showDialog {
      fun colourOf(text: String): Color {
        val layouts = mutableListOf<TextLayoutResult>()
        // The tree's row, then the list's or the box's.
        onAllNodesWithText(text)[1].performSemanticsAction(SemanticsActions.GetTextLayoutResult) {
          it(layouts)
        }
        return layouts.single().layoutInput.style.color
      }
      onNodeWithTag("masterBreakpoint").performClick()
      waitForIdle()
      val names = listOf("third", "second (mine)", "always")
      val tops = names.map {
        onAllNodesWithText(it)[1].fetchSemanticsNode().positionInRoot.y
      }
      assertEquals(tops.sorted(), tops)
      assertEquals(Islands.text, colourOf("third"))
      assertEquals(Islands.textSecondary, colourOf("second (mine)"))
      // The first place only tells where the mouse is (issue 1119).
      onAllNodesWithText("second (mine)")[1].performMouseInput {
        moveTo(center)
        moveBy(Offset(3f, 0f))
      }
      waitForIdle()
      assertEquals(Islands.text, colourOf("second (mine)"))
      onAllNodesWithText("second (mine)")[1].performClick()
      waitForIdle()
      assertEquals(Islands.textSecondary, colourOf("second (mine)"))
    }
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/538
   *
   * The menu moves a breakpoint to a group that is there or a new one, and edits its description; a
   * group's own row has Set as Default.
   */
  @Test
  fun theMenuGroupsAndDescribes() {
    val second = state.projectBreakpoints.getValue(key("second")).copy(group = "mine")
    state = state.copy(projectBreakpoints = state.projectBreakpoints + (second.key to second))
    showDialog {
      fun menu(row: String, vararg items: String) {
        onAllNodesWithText(row)[0].performMouseInput { rightClick() }
        waitForIdle()
        items.forEach {
          onNodeWithText(it).performClick()
          waitForIdle()
        }
      }
      menu("first", "Move to Group")
      onAllNodesWithText("mine")[1].performClick()
      waitForIdle()
      menu("first", "Move to Group", "Create New…")
      onNode(hasSetTextAction() and isFocused()).performTextInput("other")
      waitForIdle()
      onNodeWithText("OK").performClick()
      waitForIdle()
      menu("first", "Edit Description")
      onNode(hasSetTextAction() and isFocused()).performTextInput("why")
      waitForIdle()
      onNodeWithText("OK").performClick()
      waitForIdle()
      menu("mine", "Set as Default")
    }
    assertEquals(
      listOf(listOf(key("first")) to "mine", listOf(key("first")) to "other"),
      moved.toList(),
    )
    assertEquals(listOf(key("first") to "why"), described.toList())
    assertEquals("mine", defaultGroup)
  }

  private val scheme =
    EditorScheme(
      "Test",
      listOf(mapOf("TEXT" to TextStyle(foreground = 0xFFBCBEC4, background = 0xFF1E1F22))),
      listOf(emptyMap()),
      emptyMap(),
    )

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/538
   *
   * The source shows for a file that is open, and a line past its end (the text changed) shows
   * none.
   */
  @Test
  fun theSourceShowsForAnOpenFile() {
    assertEquals(4, offsetOfLine("one\ntwo", 1))
    assertEquals(null, offsetOfLine("one\ntwo", 2))
    state = state.copy(breakpointsDialog = state.breakpointsDialog.copy(initial = key("first")))
    session =
      SessionState(
        scheme = scheme,
        editors = listOf(EditorFile("/Main.java", "one\ntwo", emptyList(), emptyList())),
      )
    showDialog {
      onNodeWithTag("breakpointSource").assertExists()
      onNodeWithText("always").performClick()
      waitForIdle()
      onNodeWithTag("breakpointSource").assertDoesNotExist()
    }
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/596
   *
   * A breakpoint whose file has no tab showed no source: only the open tabs' text was used. Now the
   * file is read; a breakpoint without a line has none to read.
   */
  @Test
  fun theSourceShowsForAFileWithoutATab() {
    state = state.copy(breakpointsDialog = state.breakpointsDialog.copy(initial = key("always")))
    session = SessionState(scheme = scheme)
    showDialog {
      assertEquals(emptyList(), previews)
      onNodeWithText("first").performClick()
      waitForIdle()
      onNodeWithTag("breakpointSource").assertExists()
      assertEquals(listOf("/Main.java"), previews)
    }
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/596
   *
   * A file that can't be read says so, instead of an empty source.
   */
  @Test
  fun aFileThatCannotBeReadSaysSo() {
    readable = false
    state = state.copy(breakpointsDialog = state.breakpointsDialog.copy(initial = key("first")))
    session = SessionState(scheme = scheme)
    showDialog {
      onNodeWithText("This file can't be shown").assertExists()
      onNodeWithTag("breakpointSource").assertDoesNotExist()
    }
  }
}
