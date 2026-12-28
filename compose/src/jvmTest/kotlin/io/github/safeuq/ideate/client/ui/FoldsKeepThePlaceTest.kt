package io.github.safeuq.ideate.client.ui

import androidx.compose.foundation.layout.requiredSize
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.click
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performMouseInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.rightClick
import androidx.compose.ui.test.withKeysDown
import androidx.compose.ui.unit.dp
import io.github.safeuq.ideate.client.session.EditorFile
import io.github.safeuq.ideate.client.session.EditorScheme
import io.github.safeuq.ideate.client.session.FoldRegion
import io.github.safeuq.ideate.client.session.TextStyle
import io.github.safeuq.ideate.client.testing.showUi
import io.github.safeuq.ideate.client.testing.testFonts
import io.github.safeuq.ideate.client.ui.keymap.Keymap
import io.github.safeuq.ideate.client.ui.keymap.KeymapDispatcher
import io.github.safeuq.ideate.client.ui.keymap.KeymapManager
import io.github.safeuq.ideate.client.ui.theme.LocalClientFonts
import kotlin.test.AfterTest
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
  private var foldsSet: Map<Long, Boolean>? = null
  private val actions =
    EditorActions(
      type = {},
      key = {},
      moveCaret = { _, _, _ -> },
      undo = {},
      redo = {},
      setFoldsExpanded = { foldsSet = it },
      caretFromTop = { _, fromTop, _ -> savedDistances += fromTop },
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
          EditorView(
            file,
            scheme,
            actions,
            Modifier.requiredSize(600.dp).testTag("editor"),
            places = places,
            backendMenu = { listOf(SubMenu("Folding", emptyList(), id = "FoldingGroup")) },
          )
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

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/678
   *
   * The macOS keys: ⌥⌘- and ⌥⌘= for the caret's region with all inside, ⌥⌘* then a digit for a
   * level of the whole file. Line 150 has the outer region, line 151 the inner one.
   */
  @Test
  fun theKeysFoldRecursivelyAndToALevel() {
    KeymapManager.loadState("""<active_keymap name="${Keymap.MAC_OS_X_10_5_PLUS_KEYMAP}" />""")
    val outer = FoldRegion(id = 2, start = 751, end = 800, placeholder = "...", expanded = true)
    val inner = FoldRegion(id = 3, start = 756, end = 770, placeholder = "...", expanded = true)
    file = file.copy(foldRegions = listOf(outer, inner))
    showEditor {
      fun press(key: Key, vararg modifiers: Long) {
        onNodeWithTag("editor").performKeyInput {
          withKeysDown(modifiers.map(::Key)) { pressKey(key) }
        }
        waitForIdle()
      }
      onNodeWithTag("editor").performMouseInput { click() }
      val command = Key.MetaLeft.keyCode
      val option = Key.AltLeft.keyCode
      press(Key.Minus, command, option)
      assertEquals(mapOf(2L to false, 3L to false), foldsSet)
      press(Key.NumPadMultiply, command, option)
      press(Key.One)
      assertEquals(mapOf(3L to false), foldsSet)
      file = file.copy(foldRegions = listOf(outer, inner).map { it.copy(expanded = false) })
      waitForIdle()
      press(Key.Equals, command, option)
      assertEquals(mapOf(2L to true, 3L to true), foldsSet)
    }
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/1045
   *
   * Folding in the context menu has the client's rows, and they fold this editor.
   */
  @Test
  fun theContextMenuFolds() {
    file =
      file.copy(
        foldRegions =
          listOf(
            FoldRegion(id = 2, start = 751, end = 800, placeholder = "...", expanded = true),
            FoldRegion(id = 3, start = 756, end = 770, placeholder = "...", expanded = false),
          ),
      )
    showEditor {
      fun choose(label: String) {
        onNodeWithTag("editor").performMouseInput { rightClick() }
        waitForIdle()
        onNodeWithText("Folding").performClick()
        waitForIdle()
        onNodeWithText(label).performClick()
        waitForIdle()
      }
      choose("Collapse All")
      assertEquals(mapOf(2L to false), foldsSet)
      choose("Expand All")
      assertEquals(mapOf(3L to true), foldsSet)
    }
  }

  @AfterTest
  fun reset() {
    KeymapDispatcher.reset()
    KeymapManager.loadState(null)
  }
}
