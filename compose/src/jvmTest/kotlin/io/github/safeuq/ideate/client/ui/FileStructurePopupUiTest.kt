package io.github.safeuq.ideate.client.ui

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.painter.ColorPainter
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performImeAction
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.runComposeUiTest
import io.github.safeuq.ideate.client.session.FileStructureModel
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject

/**
 * The popup's keys and clicks.
 *
 * Bug: https://github.com/safeuq/ideate-editor/issues/677
 */
@OptIn(ExperimentalTestApi::class)
class FileStructurePopupUiTest {
  private val model = FileStructureModel { _, _, _ -> }
  private var state by mutableStateOf(model.state())
  private val navigated = mutableListOf<Int>()

  private fun ComposeUiTest.show() {
    model.setModel(Json.parseToJsonElement(MODEL).jsonObject)
    model.setNodes(Json.parseToJsonElement(NODES))
    state = model.state()
    setContent {
      CompositionLocalProvider(LocalIcons provides IconProvider { ColorPainter(Color.Red) }) {
        FileStructureContent(
          state,
          "Greeter.java",
          change = {
            it(model)
            state = model.state()
          },
          onNavigate = navigated::add,
        )
      }
    }
    waitForIdle()
  }

  private fun ComposeUiTest.press(keys: List<Key>) {
    onNode(isRoot()).performKeyInput { keys.forEach { pressKey(it) } }
    waitForIdle()
  }

  /** Bug: https://github.com/safeuq/ideate-editor/issues/677 */
  @Test
  fun typingFindsAnElementAndEnterGoesThere() = runComposeUiTest {
    show()
    press(listOf(Key.N, Key.A))
    onNodeWithText("na").assertExists()
    onNodeWithText("greet(): void").assertDoesNotExist()
    press(listOf(Key.Enter))
    assertEquals(listOf(3), navigated)
  }

  /** Bug: https://github.com/safeuq/ideate-editor/issues/677 */
  @Test
  fun arrowsMoveTheSelectionAndEscapeClosesOnlyTheField() = runComposeUiTest {
    show()
    press(listOf(Key.DirectionDown, Key.DirectionDown, Key.Enter))
    assertEquals(listOf(3), navigated)
    press(listOf(Key.G, Key.R))
    onNodeWithText("name: String").assertDoesNotExist()
    press(listOf(Key.Escape))
    onNodeWithText("name: String").assertExists()
  }

  /** Bug: https://github.com/safeuq/ideate-editor/issues/677 */
  @Test
  fun aClickGoesToTheElementAndACheckBoxStaysInThePopup() = runComposeUiTest {
    show()
    val inherited = onNode(hasText("Inherited members", substring = true))
    inherited.assertIsOff()
    inherited.performClick()
    waitForIdle()
    inherited.assertIsOn()
    assertEquals(emptyList(), navigated)
    onNodeWithText("greet(): void").performClick()
    waitForIdle()
    assertEquals(listOf(2), navigated)
  }

  private companion object {
    private fun element(id: Int, parent: Int, index: Int, name: String) =
      """{"id":$id,"parentId":$parent,"index":$index,"speedSearchText":"$name","presentation":{"icon":null,"presentableText":"$name","locationString":null},"autoExpand":false,"filterResults":[]}"""

    val MODEL =
      """{"rootNode":${element(0, -1, 0, "Greeter.java")},"smartExpand":true,"minimumAutoExpandDepth":2,"rootNodeShown":false,"actions":[
        {"type":"NodeProviderTreeActionDto","name":"Inherited","isReverted":false,"isEnabledByDefault":false,"actionIdForShortcut":"FileStructurePopup","checkboxText":"Inherited members"}
      ]}"""

    val NODES =
      """{"editorSelectionId":1,"nodes":[${element(1, 0, 0, "Greeter")},${element(2, 1, 0, "greet(): void")},${element(3, 1, 1, "name: String")}],"nodeProviders":[]}"""
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/949
   *
   * The field keeps the keyboard when no row matches, and an arrow key goes back to the tree.
   */
  @Test
  fun theSearchButtonOpensAFieldForTheSoftKeyboard() = runComposeUiTest {
    show()
    onNodeWithContentDescription("Search").performClick()
    waitForIdle()
    onNode(hasSetTextAction()).performTextInput("zz")
    waitForIdle()
    assertEquals(emptyList(), state.rows)
    onNode(hasSetTextAction()).assertIsFocused().performTextReplacement("na")
    waitForIdle()
    onNode(hasSetTextAction()).performImeAction()
    assertEquals(listOf(3), navigated)
    press(listOf(Key.Escape, Key.DirectionDown))
    assertEquals("", state.searchPrefix)
    onNode(hasSetTextAction()).assertDoesNotExist()
  }
}
