package io.github.safeuq.ideate.client.ui

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.isFocused
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.withKeyDown
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import io.github.safeuq.ideate.client.session.DebugState
import io.github.safeuq.ideate.client.session.DebugValue
import io.github.safeuq.ideate.client.session.DebugVariables
import io.github.safeuq.ideate.client.session.SessionState
import io.github.safeuq.ideate.client.session.ValueStyle
import io.github.safeuq.ideate.client.session.ValueText
import io.github.safeuq.ideate.client.session.ValueTree
import io.github.safeuq.ideate.client.session.ViewedText
import io.github.safeuq.ideate.client.session.containerId
import io.github.safeuq.ideate.client.testing.showUi
import io.github.safeuq.ideate.client.testing.testFonts
import io.github.safeuq.ideate.client.ui.component.DialogFrame
import io.github.safeuq.ideate.client.ui.component.WindowKeys
import io.github.safeuq.ideate.client.ui.theme.LocalClientFonts
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlinx.coroutines.flow.flowOf
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject

@OptIn(ExperimentalTestApi::class)
class InspectDialogTest {
  private fun value(id: Int, name: String, parent: Int? = null) =
    DebugValue(
      id,
      parent,
      DebugValue.Place.VALUE,
      name,
      listOf(ValueText(name, ValueStyle.NAME)),
      container = containerId("XValueId", buildJsonObject { put("uid", JsonPrimitive(id)) }),
      hasChildren = true,
    )

  private fun tree(root: String, child: String): ValueTree {
    val rows = listOf(value(0, root), value(1, child, parent = 0)).associateBy { it.id }
    val variables =
      DebugVariables(JsonNull, rows = rows, expanded = setOf(0), selected = 0, nextId = 2)
    return ValueTree(variables) { _, _ -> }
  }

  /**
   * The menu of a value had no Inspect…. The window's toolbar makes a value inside it the root, and
   * Back and Forward, or Alt with the arrows, go through the roots.
   *
   * Bug: https://github.com/safeuq/ideate-editor/issues/863
   */
  @Test
  fun aValueInsideBecomesTheRoot() {
    val asked = mutableListOf<Int>()
    var closed = 0
    showUi(
      800,
      600,
      {
        CompositionLocalProvider(LocalClientFonts provides testFonts) {
          InspectDialog(
            "point",
            tree("point", "corner"),
            null,
            { flowOf() },
            inside = { row, _ ->
              asked += row
              tree("corner", "x")
            },
            close = { closed++ },
            actionsOf = { ValueActions() },
            window =
              DialogFrame(
                DpSize(200.dp, 150.dp),
                null,
                onClosed = {},
                toFront = 0,
                WindowKeys({ false }, { false }),
              ),
          )
        }
      },
    ) {
      waitForIdle()
      fun button(name: String) = onNodeWithContentDescription(name)
      onNodeWithText("Inspect 'point'").assertExists()
      onNode(isFocused() and hasAnyAncestor(hasTestTag("inspectTree"))).assertExists()
      button("Set As Root").assertIsNotEnabled()
      button("Back").assertIsNotEnabled()
      onNodeWithText("corner").performClick()
      waitForIdle()
      button("Set As Root").assertIsEnabled().performClick()
      waitForIdle()
      assertEquals(listOf(1), asked)
      onNodeWithText("x").assertExists()
      onNodeWithText("point").assertDoesNotExist()
      button("Forward").assertIsNotEnabled()
      button("Back").performClick()
      waitForIdle()
      onNodeWithText("point").assertExists()
      onNode(isFocused() and hasAnyAncestor(hasTestTag("inspectTree"))).assertExists()
      onNodeWithTag("inspectTree").performKeyInput {
        withKeyDown(Key.AltLeft) { pressKey(Key.DirectionRight) }
      }
      waitForIdle()
      onNodeWithText("x").assertExists()
      onNodeWithTag("inspectTree").performKeyInput { pressKey(Key.Escape) }
      assertEquals(1, closed)
      onNodeWithTag("inspectTree").performKeyInput { pressKey(Key.Enter) }
      assertEquals(1, closed, "Enter in the tree closes the window")
      onNodeWithText("Close").performClick()
      assertEquals(2, closed, "no way to close it by mouse")
    }
  }

  /**
   * A value that can't be had in a later pause looked current: a line says that it is old, and what
   * asks the backend about it is off.
   *
   * Bug: https://github.com/safeuq/ideate-editor/issues/863
   */
  @Test
  fun aLineSaysThatTheValuesAreOld() {
    val tree = tree("point", "corner")
    showUi(
      800,
      600,
      {
        CompositionLocalProvider(LocalClientFonts provides testFonts) {
          InspectDialog("point", tree, null, { flowOf() }, { _, _ -> null }, {}, { ValueActions() })
        }
      },
    ) {
      waitForIdle()
      val line = "These values are from an earlier pause of the program."
      onNodeWithText(line).assertDoesNotExist()
      onNodeWithText("corner").performClick()
      waitForIdle()
      onNodeWithContentDescription("Set As Root").assertIsEnabled()
      tree.setPast(true)
      waitForIdle()
      onNodeWithText(line).assertExists()
      onNodeWithText("corner").assertExists()
      onNodeWithContentDescription("Set As Root").assertIsNotEnabled()
    }
  }

  /**
   * A new root goes after the one that shows, before those that Forward leads to; there is room for
   * 11 besides the first.
   *
   * Bug: https://github.com/safeuq/ideate-editor/issues/863
   */
  @Test
  fun theHistoryHasAnEnd() {
    val three = TreeHistory(0).adding(1).adding(2)
    assertEquals(TreeHistory(listOf(0, 1, 3, 2), 2), three.back().adding(3))
    val full = (1..HISTORY_SIZE).fold(TreeHistory(0)) { history, item -> history.adding(item) }
    assertEquals(TreeHistory((0..10) + 99, 11), full.adding(99))
    assertEquals(full, full.forward())
  }

  /**
   * View Text had one window, and a second one took its place together with what was typed. Now
   * each belongs to the window of the system it was opened in.
   *
   * Bug: https://github.com/safeuq/ideate-editor/issues/863
   */
  @Test
  fun everyValueWindowShowsOnce() {
    val windows = listOf(ViewedText("one", null), ViewedText("one", null))
    val state = SessionState(debug = DebugState(valueWindows = windows))
    val owners = PopupOwners()
    owners.settle(state, emptyList())
    assertEquals(windows, owners.shownIn(null, state).debug.valueWindows)
    assertEquals(emptyList(), owners.shownIn(7, state).debug.valueWindows)
  }
}
