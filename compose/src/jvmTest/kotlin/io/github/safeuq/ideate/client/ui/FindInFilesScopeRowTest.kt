package io.github.safeuq.ideate.client.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import io.github.safeuq.ideate.client.kernel.FindInFilesScope
import io.github.safeuq.ideate.client.session.TextScope
import io.github.safeuq.ideate.client.testing.showUi
import io.github.safeuq.ideate.client.testing.testFonts
import io.github.safeuq.ideate.client.ui.theme.LocalClientFonts
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlinx.coroutines.CompletableDeferred

/** The scope row's questions to the backend: the "…" buttons and a scope that asks first. */
class FindInFilesScopeRowTest {
  private var scope by mutableStateOf<FindInFilesScope>(FindInFilesScope.Project)
  private var answer = CompletableDeferred<String?>()
  private val questions = mutableListOf<String>()
  private var tabs = 0

  private suspend fun ask(question: String): String? {
    questions += question
    return answer.await()
  }

  private fun show(check: ComposeUiTest.() -> Unit) =
    showUi(
      900,
      400,
      {
        CompositionLocalProvider(LocalClientFonts provides testFonts) {
          Column {
            BasicTextField("", {}, Modifier.testTag("search"))
            ScopeRow(
              scope,
              listOf("app"),
              listOf(
                TextScope("0", "Class Hierarchy", false, asksFirst = true),
                TextScope("1", "Open Files", false),
                TextScope("2", "Mine", false),
              ),
              listOf("/home/demo"),
              chooseDirectory = { ask("folder $it") },
              editScopes = { ask("scopes $it") },
              ask = { ask("scope $it") },
              onTab = { tabs++ },
            ) {
              scope = it
            }
          }
        }
      },
      check = check,
    )

  private fun ComposeUiTest.answer(text: String?) {
    answer.complete(text)
    waitForIdle()
    answer = CompletableDeferred()
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/826
   *
   * The Directory field had no "…". The folder chosen in the backend's dialog lands in the field,
   * which has the focus afterwards, also after Cancel; that changes nothing else.
   */
  @Test
  fun theChosenFolderLandsInTheField() = show {
    onNodeWithText("Directory").performClick()
    onNodeWithContentDescription("Search recursively in subdirectories").performClick()
    onNodeWithContentDescription("Select Directory").performClick()
    waitForIdle()
    assertEquals(listOf("folder /home/demo"), questions)
    answer(null)
    onNodeWithTag(FIND_DIRECTORY_TAG).assertIsFocused().assertTextEquals("/home/demo")
    onNodeWithContentDescription("Select Directory").performClick()
    answer("/home/demo/src")
    onNodeWithTag(FIND_DIRECTORY_TAG).assertIsFocused().assertTextEquals("/home/demo/src")
    assertEquals(FindInFilesScope.Directory("/home/demo/src", recursive = false), scope)
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/826
   *
   * The Scope field had no "…". The scope chosen in the Scopes dialog is chosen here too; Cancel
   * keeps the one before.
   */
  @Test
  fun theScopeChosenInTheDialogIsTaken() = show {
    onNodeWithText("Scope").performClick()
    onNodeWithContentDescription("Edit Scopes").performClick()
    waitForIdle()
    assertEquals(listOf("scopes 1"), questions)
    answer(null)
    assertEquals(FindInFilesScope.Custom("1", "Open Files"), scope)
    onNodeWithContentDescription("Edit Scopes").performClick()
    answer("2")
    assertEquals(FindInFilesScope.Custom("2", "Mine"), scope)
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/826
   *
   * A click on a scope or on "…" took the focus out of the search field, so what was typed next was
   * lost. It stays there, also after the Scopes dialog.
   */
  @Test
  fun theSearchFieldKeepsTheFocus() = show {
    onNodeWithTag("search").performClick()
    onNodeWithText("Scope").performClick()
    onNodeWithTag("search").assertIsFocused()
    onNodeWithContentDescription("Edit Scopes").performClick()
    answer("2")
    onNodeWithTag("search").assertIsFocused()
    assertEquals(1, tabs)
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/826
   *
   * Scopes that ask for a class first were left out. They are in the list, the backend is asked
   * once one is chosen, and the row never starts with one.
   */
  @Test
  fun aScopeThatAsksIsOffered() = show {
    onNodeWithText("Scope").performClick()
    waitForIdle()
    assertEquals(FindInFilesScope.Custom("1", "Open Files"), scope)
    onNodeWithText("Open Files").performClick()
    waitForIdle()
    onNodeWithText("Class Hierarchy").performClick()
    waitForIdle()
    assertEquals(FindInFilesScope.Custom("0", "Class Hierarchy"), scope)
    assertEquals(listOf("scope 0"), questions)
  }
}
