package io.github.safeuq.ideate.client.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import io.github.safeuq.ideate.client.session.BreakpointSettings
import io.github.safeuq.ideate.client.session.BreakpointsDialogState
import io.github.safeuq.ideate.client.session.LineBreakpoint
import io.github.safeuq.ideate.client.session.ProjectBreakpoint
import io.github.safeuq.ideate.client.session.SessionState
import io.github.safeuq.ideate.client.testing.showUi
import io.github.safeuq.ideate.client.testing.testFonts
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
  private var closed = 0
  private var state by
    mutableStateOf(
      SessionState(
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
          LocalDialog provides { _, _, dialog -> Box(Modifier.size(1000.dp, 700.dp)) { dialog() } },
        ) {
          BreakpointsDialog(
            state,
            BreakpointsDialogActions(
              enable = { _, _ -> },
              save = { key, settings -> saved += key to settings },
              remove = { keys ->
                removed += keys
                state = state.copy(projectBreakpoints = state.projectBreakpoints - keys.toSet())
              },
              groupByFile = {},
              show = {},
              close = { closed++ },
            ),
          ) { _, _, _ ->
            null
          }
        }
      },
      test,
    )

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
    }
    assertEquals(listOf(key("second")), saved.map { it.first })
  }
}
