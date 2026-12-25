package io.github.safeuq.ideate.client.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.click
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performMouseInput
import androidx.compose.ui.unit.dp
import io.github.safeuq.ideate.client.testing.showUi
import kotlin.test.Test
import kotlin.test.assertEquals

class RowSelectionTest {
  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/609
   *
   * In Find in Files only one row could be chosen. A drag with the mouse chooses a range, and a
   * click afterwards one row again; with Shift, ⌘ or Ctrl the row's own click doesn't come.
   */
  @Test
  fun theMouseChoosesSeveralRows() {
    var selection by mutableStateOf(RowSelection())
    var clicks = 0
    var opened: Int? = null
    showUi(
      200,
      200,
      {
        val listState = rememberLazyListState()
        LazyColumn(
          Modifier.testTag("list").selectsRows(listState, 9, { selection }) { selection = it },
          listState,
        ) {
          items(9) {
            Box(
              Modifier.fillMaxWidth().height(20.dp).clicksAtOnce(it, { opened = it }) {
                clicks++
                selection = RowSelection(it)
              },
            )
          }
        }
      },
    ) {
      val list = onNodeWithTag("list")
      fun at(row: Int) = Offset(50f, row * 20f + 10f)
      list.performMouseInput {
        moveTo(at(2))
        press()
        moveTo(at(3))
        moveTo(at(5))
        release()
      }
      assertEquals(setOf(2, 3, 4, 5), selection.rows)
      assertEquals(0, clicks)
      // The click isn't held back for a double click: it would undo the ⌘+click after it.
      list.performMouseInput { click(at(1)) }
      assertEquals(setOf(1), selection.rows)
      val toggle = if (IS_MAC) Key.MetaLeft else Key.CtrlLeft
      list.performKeyInput { keyDown(toggle) }
      list.performMouseInput { click(at(4)) }
      list.performKeyInput {
        keyUp(toggle)
        keyDown(Key.ShiftLeft)
      }
      assertEquals(setOf(1, 4), selection.rows)
      list.performMouseInput { click(at(6)) }
      list.performKeyInput { keyUp(Key.ShiftLeft) }
      assertEquals(setOf(4, 5, 6), selection.rows)
      assertEquals(1, clicks)
      assertEquals(null, opened)
      list.performMouseInput {
        click(at(8))
        click(at(8))
      }
      assertEquals(8, opened)
    }
  }
}
