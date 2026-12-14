package io.github.safeuq.ideate.client.ui.popup

import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.unit.dp
import io.github.safeuq.ideate.client.session.PopupList
import io.github.safeuq.ideate.client.session.PopupRow
import io.github.safeuq.ideate.client.testing.boundsOfText
import io.github.safeuq.ideate.client.testing.showUi
import kotlin.test.Test
import kotlin.test.assertEquals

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
}
