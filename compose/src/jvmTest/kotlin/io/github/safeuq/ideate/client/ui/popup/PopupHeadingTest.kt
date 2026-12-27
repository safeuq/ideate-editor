package io.github.safeuq.ideate.client.ui.popup

import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.isFocused
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import io.github.safeuq.ideate.client.session.PopupList
import io.github.safeuq.ideate.client.session.PopupRow
import io.github.safeuq.ideate.client.session.RowDetail
import io.github.safeuq.ideate.client.session.RowInsets
import io.github.safeuq.ideate.client.session.TextFragment
import io.github.safeuq.ideate.client.testing.boundsOfText
import io.github.safeuq.ideate.client.testing.showUi
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** The headings above groups of rows in a list popup (GroupHeaderSeparator). */
@OptIn(ExperimentalTestApi::class)
class PopupHeadingTest {
  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/122
   *
   * As IntelliJ's GroupHeaderSeparator: the first row's heading has no line, only its caption 3 dp
   * down (Popup.separatorLabelInsets); a later heading has the 1 dp line with 4 dp above and below
   * it (Popup.separatorInsets), then the caption 3 dp under that.
   */
  @Test
  fun onlyALaterHeadingHasALine() {
    val list =
      PopupList(
        listOf(
          PopupRow(null, "Run", header = "Configuration"),
          PopupRow(null, "Edit", header = "Other"),
        ),
        listPopup = true,
      )
    showUi(300, 300, { PopupListView(list) {} }) {
      assertEquals(3.dp, boundsOfText("Configuration").top, "the first heading")
      assertEquals(
        12.dp,
        boundsOfText("Other").top - boundsOfText("Run").bottom,
        "a later heading",
      )
    }
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/577
   *
   * Live Templates' +: JetBrains Client ends the numbers 33 px and starts the texts 50 px from the
   * popup's left edge, which is 8 px (its inset) more than here.
   */
  @Test
  fun aNumberHasAColumnBeforeTheText() {
    val insets = RowInsets(left = 16)
    val list =
      PopupList(
        listOf(
          PopupRow(null, "Live Template", insets = insets, number = "1"),
          PopupRow(null, "Template Group", insets = insets, number = "2"),
        ),
        listPopup = true,
      )
    showUi(300, 300, { PopupListView(list) {} }) {
      fun left(text: String) =
        onNodeWithText(text, useUnmergedTree = true).getUnclippedBoundsInRoot().left
      assertEquals(18.dp, left("1"), "the number")
      assertEquals(42.dp, left("Live Template"), "the first text")
      assertEquals(42.dp, left("Template Group"), "the second text")
    }
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/973
   *
   * Go to Test's list: every module's name ends at the same place, before the row's end where its
   * icon is, and stays whole in a window too narrow for the text.
   */
  @Test
  fun aModulesNameIsAtTheRowsEnd() {
    fun row(name: String, module: String) =
      PopupRow(
        null,
        name,
        fragments = listOf(TextFragment(name, 0, null)),
        location = RowDetail(module, "expui/nodes/module.svg"),
      )
    val list =
      PopupList(listOf(row("ShapeTest", "shapes"), row("ShapeSidesTest", "app")), listPopup = true)
    for (width in listOf(300, 120)) showUi(width, 300, { PopupListView(list) {} }) {
      fun bounds(text: String) =
        onNodeWithText(text, useUnmergedTree = true).getUnclippedBoundsInRoot()
      assertEquals(bounds("shapes").right, bounds("app").right, "at $width")
      assertTrue(bounds("ShapeSidesTest").right <= bounds("app").left, "at $width")
      assertEquals(width.dp - 8.dp - 16.dp - 6.dp, bounds("app").right, "the icon's place")
    }
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/874
   *
   * New Scratch File's keys end where the widest row ends, 6 behind the longest text at least, and
   * stay whole in a window too narrow for the text.
   */
  @Test
  fun anActionsKeysAreAtTheRowsEnd() {
    val insets = RowInsets(left = 18, right = 19, iconGap = 13)
    val list =
      PopupList(
        listOf(
          PopupRow(null, "File", insets = insets, shortcut = "F4"),
          PopupRow(null, "New Scratch File From Selection", insets = insets, shortcut = "F5"),
        ),
        listPopup = true,
      )
    for (width in listOf(600, 160)) showUi(width, 300, { PopupListView(list) {} }) {
      fun bounds(text: String) =
        onNodeWithText(text, useUnmergedTree = true).getUnclippedBoundsInRoot()
      assertEquals(bounds("F4").right, bounds("F5").right, "at $width")
      assertEquals(
        6.dp,
        bounds("F5").left - bounds("New Scratch File From Selection").right,
        "at $width",
      )
      if (width == 160) assertEquals(160.dp - 11.dp, bounds("F5").right)
    }
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/606
   *
   * The list under a combo box with a plain renderer had 8 of space on every side, as a list popup.
   * JetBrains Client's "Disable until hitting" list has none: 5 rows of 24 are 120 high. Its text
   * starts at 32 beside an icon and at 16 in "<None>", which has no icon.
   */
  @Test
  fun aPlainComboListHasNoSpaceAroundItsRows() {
    fun list() =
      PopupList(
        listOf(
          PopupRow(null, "<None>", insets = RowInsets(left = 24)),
          PopupRow(
            "expui/breakpoints/breakpoint.svg",
            "Main.java:5",
            insets = RowInsets(left = 14, iconGap = 10),
          ),
        ),
        listPopup = true,
      )
    fun places(plainInset: Dp?): List<Dp> {
      lateinit var places: List<Dp>
      showUi(
        400,
        300,
        {
          Box(Modifier.testTag("list")) {
            ClientListPopupView(list(), {}, {}, width = 300.dp, plainInset = plainInset)
          }
        },
      ) {
        val popup = onNodeWithTag("list").getUnclippedBoundsInRoot()
        fun left(text: String) =
          onNodeWithText(text, useUnmergedTree = true).getUnclippedBoundsInRoot().left
        places = listOf(popup.bottom - popup.top, left("<None>"), left("Main.java:5"))
      }
      return places
    }
    // The test theme's rows are 22.
    assertEquals(listOf(44.dp, 16.dp, 32.dp), places(0.dp))
    assertEquals(48.dp, places(2.dp).first(), "the recent expressions")
    assertEquals(60.dp, places(null).first(), "a list popup")
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/872
   *
   * The place of the selected row left out the headings above it, so the last row of a long list
   * was selected out of view.
   */
  @Test
  fun theSelectedRowIsInViewBelowHeadings() {
    val rows =
      (1..12).map { PopupRow(null, "Row $it", header = "Group $it".takeIf { _ -> it % 3 == 0 }) }
    val list = PopupList(rows, listPopup = true)
    showUi(400, 600, { ClientListPopupView(list, {}, {}, maximumRows = 5) }) {
      for (index in listOf(11, 0, 6, 11)) {
        list.selected = index
        waitForIdle()
        onNodeWithText("Row ${index + 1}").assertIsDisplayed()
        val row = onNodeWithText("Row ${index + 1}")
        val shown = row.getBoundsInRoot()
        val whole = row.getUnclippedBoundsInRoot()
        assertEquals(whole.bottom - whole.top, shown.bottom - shown.top, "row ${index + 1} is cut")
      }
    }
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/581
   *
   * A list popup opens with its first row selected, and a numbered row's number chooses that row.
   * The number of a disabled row does nothing: `MnemonicsSearch` takes the key,
   * `ListPopupImpl.onSelectByMnemonic` chooses only a selectable row.
   */
  @Test
  fun aTypedNumberChoosesItsRow() {
    val list =
      PopupList(
        listOf(
          PopupRow(null, "Loading", enabled = false, number = "0"),
          PopupRow(null, "Live Template", number = "1"),
          PopupRow(null, "Template Group", number = "2"),
        ),
        listPopup = true,
        searchEnabled = true,
      )
    assertEquals(1, list.selected)
    val chosen = mutableListOf<String>()
    val focus = FocusRequester()
    showUi(
      300,
      300,
      {
        Box(
          Modifier.focusRequester(focus)
            .onPreviewKeyEvent {
              it.type == KeyEventType.KeyDown &&
                listKey(list, it, { null }) { row -> chosen += row.text }
            }
            .focusable(),
        ) {
          PopupListView(list) {}
        }
        LaunchedEffect(Unit) { focus.requestFocus() }
      },
    ) {
      waitForIdle()
      onNode(isFocused()).performKeyInput { pressKey(Key.Two) }
      assertEquals(listOf("Template Group"), chosen)
      onNode(isFocused()).performKeyInput { pressKey(Key.Zero) }
      assertEquals(listOf("Template Group"), chosen, "a disabled row")
      assertEquals("", list.filter, "MnemonicsSearch takes the key of a disabled row too")
    }
  }
}
