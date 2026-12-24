package io.github.safeuq.ideate.client.ui

import androidx.compose.foundation.layout.requiredSize
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.unit.dp
import io.github.safeuq.ideate.client.session.EditorFile
import io.github.safeuq.ideate.client.session.EditorScheme
import io.github.safeuq.ideate.client.session.FoldRegion
import io.github.safeuq.ideate.client.session.TextStyle
import io.github.safeuq.ideate.client.testing.showUi
import io.github.safeuq.ideate.client.testing.testFonts
import io.github.safeuq.ideate.client.ui.theme.LocalClientFonts
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlinx.coroutines.runBlocking

/** The backend folds a file's header and imports a moment after the file shows. */
@OptIn(ExperimentalTestApi::class)
class FoldsKeepThePlaceTest {
  private val scheme =
    EditorScheme(
      "Test",
      listOf(mapOf("TEXT" to TextStyle(foreground = 0xFFFFFFFF, background = 0xFF000000))),
      listOf(mapOf("CARET_COLOR" to 0xFFFF0000)),
      emptyMap(),
    )
  private val places = EditorPlaces()
  private val savedDistances = mutableListOf<Int>()
  private val actions =
    EditorActions(
      type = {},
      key = {},
      moveCaret = { _, _ -> },
      undo = {},
      redo = {},
      caretFromTop = { _, fromTop -> savedDistances += fromTop },
    )

  // Lines of 5 characters: line 150 starts at 750.
  private var file by
    mutableStateOf(
      EditorFile(
        "/Main.java",
        "line\n".repeat(300),
        emptyList(),
        emptyList(),
        editable = true,
        caret = 750,
        caretToShow = 1,
      ),
    )

  /** Lines 2 to 51, one row when folded: 49 rows fewer. */
  private val imports =
    FoldRegion(id = 1, start = 10, end = 259, placeholder = "...", expanded = false)

  private val listState
    get() = places.of(file.path).listState

  private fun showEditor(check: ComposeUiTest.() -> Unit) =
    showUi(
      600,
      600,
      {
        CompositionLocalProvider(LocalClientFonts provides testFonts) {
          EditorView(file, scheme, actions, Modifier.requiredSize(600.dp), places = places)
        }
      },
      check,
    )

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/679
   *
   * The caret's line stays where it is on the screen when folds above it close and open, and so
   * does the distance that is saved for the next start.
   */
  @Test
  fun theCaretsLineStaysWhenTheImportsFold() = showEditor {
    val top = listState.firstVisibleItemIndex
    val saved = savedDistances.last()
    assertTrue(top in 100..149, "the caret is in view: $top")
    file = file.copy(foldRegions = listOf(imports))
    waitForIdle()
    assertEquals(top - 49, listState.firstVisibleItemIndex)
    assertEquals(saved, savedDistances.last())
    file = file.copy(foldRegions = listOf(imports.copy(expanded = true)))
    waitForIdle()
    assertEquals(top, listState.firstVisibleItemIndex)
    assertEquals(saved, savedDistances.last())
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/679
   *
   * With the caret out of view the top line's text stays.
   */
  @Test
  fun theTopLineStaysWhenTheCaretIsOutOfView() = showEditor {
    runOnIdle { runBlocking { listState.scrollToItem(200, 7) } }
    waitForIdle()
    file = file.copy(foldRegions = listOf(imports))
    waitForIdle()
    assertEquals(151 to 7, listState.run { firstVisibleItemIndex to firstVisibleItemScrollOffset })
  }
}
