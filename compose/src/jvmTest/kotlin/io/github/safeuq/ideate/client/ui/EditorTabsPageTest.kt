package io.github.safeuq.ideate.client.ui

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.unit.dp
import io.github.safeuq.ideate.client.session.EditorTabsOptions
import io.github.safeuq.ideate.client.session.TabAfterClosing
import io.github.safeuq.ideate.client.session.TabPlacement
import io.github.safeuq.ideate.client.testing.showUi
import io.github.safeuq.ideate.client.testing.testFonts
import io.github.safeuq.ideate.client.ui.theme.LocalClientFonts
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * Settings | Editor | General | Editor Tabs.
 *
 * Bug: https://github.com/safeuq/ideate-editor/issues/853
 */
@OptIn(ExperimentalTestApi::class)
class EditorTabsPageTest {
  private val now = EditorTabsOptions()
  private val changes = EditorTabsPageChanges()

  private fun show(check: ComposeUiTest.() -> Unit) =
    showUi(
      737,
      900,
      {
        CompositionLocalProvider(LocalClientFonts provides testFonts) {
          EditorTabsPage(now, changes)
        }
      },
      check,
    )

  @Test
  fun changesAreSavedByApplyOnly() = show {
    assertFalse(changes.isModified(now))
    onNodeWithText("Show file icon").performClick()
    onNodeWithText("Show pinned tabs in a separate row").performClick()
    onNodeWithText("The tab on the right").performClick()
    waitForIdle()
    val wanted =
      now.copy(
        showsFileIcon = false,
        separatesPinned = true,
        afterClosing = TabAfterClosing.RIGHT,
      )
    assertEquals(wanted, changes.shown(now))
    assertTrue(changes.isModified(now))
    // Changed elsewhere while the page is open: it stays.
    val saved = mutableListOf<EditorTabsOptions>()
    changes.apply(now.copy(opensPreviews = true), saved::add)
    assertEquals(listOf(wanted.copy(opensPreviews = true)), saved.toList())
    assertFalse(changes.isModified(wanted))
  }

  @Test
  fun backToTheOldValueIsNoChange() = show {
    onNodeWithText("Sort tabs alphabetically").performClick()
    waitForIdle()
    assertTrue(changes.isModified(now))
    onNodeWithText("Sort tabs alphabetically").performClick()
    waitForIdle()
    assertFalse(changes.isModified(now))
  }

  @Test
  fun theTabLimitIsANumberFrom1To100() = show {
    fun type(text: String) {
      onNode(hasSetTextAction()).performTextReplacement(text)
      waitForIdle()
    }
    type("abc")
    assertFalse(changes.isLimitValid)
    assertEquals(30, changes.shown(now).limit)
    type("0")
    assertFalse(changes.isLimitValid)
    assertEquals(1, changes.shown(now).limit)
    type("5")
    assertTrue(changes.isLimitValid)
    assertEquals(5, changes.shown(now).limit)
    changes.reset()
    waitForIdle()
    onNodeWithText("30").assertExists()
  }

  /** The places measured in JetBrains Client, without the rows Ideate leaves out. */
  @Test
  fun theRowsAreWhereJetBrainsClientHasThem() = show {
    fun top(text: String) = onNodeWithText(text).getUnclippedBoundsInRoot().top
    val step = top("Show file extension") - top("Show file icon")
    assertEquals(29f, step.value, 0.5f)
    // The first of its group; the two above it are taller.
    val first = top("Show file icon") - top("Show pinned tabs in a separate row")
    assertEquals(29f, first.value, 0.5f)
    val group = top("Sort tabs alphabetically") - top("Tab Order")
    assertEquals(25f, group.value, 2f)
    assertTrue(onNodeWithText("Tab Order").getUnclippedBoundsInRoot().left == 16.dp)
  }

  /** Bug: https://github.com/safeuq/ideate-editor/issues/1019 */
  @Test
  fun tabsThatDontFitScrollOrAreSqueezed() = show {
    onNodeWithText("Scroll the tabs panel").assertIsSelected()
    onNodeWithText("Squeeze tabs").performClick()
    waitForIdle()
    onNodeWithText("Squeeze tabs").assertIsSelected()
    assertEquals(now.copy(squeezes = true), changes.shown(now))
    onNodeWithText("Scroll the tabs panel").performClick()
    waitForIdle()
    assertFalse(changes.isModified(now))
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/1019
   *
   * Without tabs nothing is left to say about their look; their order and closing still count.
   */
  @Test
  fun withoutTabsTheirLookIsOff() = show {
    val look =
      listOf(
        "Scroll the tabs panel",
        "Squeeze tabs",
        "Show pinned tabs in a separate row",
        "Show file icon",
        "Show file extension",
      )
    look.forEach { onNodeWithText(it).assertIsEnabled() }
    onNodeWithText("Top").performClick()
    waitForIdle()
    onNodeWithText("None").performClick()
    waitForIdle()
    assertEquals(now.copy(placement = TabPlacement.NONE), changes.shown(now))
    look.forEach { onNodeWithText(it).assertIsNotEnabled() }
    onNodeWithText("Sort tabs alphabetically").assertIsEnabled()
    onNodeWithText("The tab on the right").assertIsEnabled()
  }
}
