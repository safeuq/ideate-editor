package io.github.safeuq.ideate.client.ui

import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import io.github.safeuq.ideate.client.session.EditorFile
import io.github.safeuq.ideate.client.session.EditorScheme
import io.github.safeuq.ideate.client.session.Lookup
import io.github.safeuq.ideate.client.session.LookupItem
import io.github.safeuq.ideate.client.session.TextStyle
import io.github.safeuq.ideate.client.testing.showUi
import io.github.safeuq.ideate.client.testing.testFonts
import io.github.safeuq.ideate.client.ui.theme.LocalClientFonts
import kotlin.test.Test
import kotlin.test.assertEquals

class EditorLookupTest {
  private val file =
    EditorFile("/Main.java", "class Main {}\n", emptyList(), emptyList(), editable = true)
  private val scheme =
    EditorScheme(
      "Test",
      listOf(mapOf("TEXT" to TextStyle(foreground = 0xFFBCBEC4, background = 0xFF1E1F22))),
      listOf(emptyMap()),
      emptyMap(),
    )
  private val lookup =
    Lookup(
      "/Main.java",
      listOf(LookupItem("1", "toString", "toString", "()", "String", null, false, false)),
      0,
      "to",
      true,
      null,
    )
  private val keys = mutableListOf<String>()
  private val actions =
    EditorActions(
      type = { keys += "type $it" },
      key = { keys += "key $it" },
      moveCaret = { _, _ -> },
      undo = {},
      redo = {},
      lookupKey = { keys += "lookup $it" },
    )

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/44
   *
   * The soft keyboard's Enter (Gboard sends `commitText("\n")`) takes the selected suggestion while
   * the completion popup is open, as a hardware Enter does, instead of inserting a line break.
   */
  @Test
  fun theSoftKeyboardsEnterTakesTheSelectedSuggestion() {
    lateinit var keyboard: EditorTextTarget
    showUi(
      300,
      200,
      {
        CompositionLocalProvider(
          LocalClientFonts provides testFonts,
          LocalEditorTextInput provides
            { target ->
              keyboard = target
              Modifier
            },
        ) {
          EditorView(file, scheme, actions, Modifier.size(300.dp, 200.dp), lookup = lookup)
        }
      },
    ) {
      keys.clear()
      KeyboardText { keyboard }.commit("\n")
      assertEquals(listOf("lookup ACCEPT"), keys)
    }
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/16
   *
   * The completion popup closes when the editor loses focus, as IntelliJ's does when the editor
   * stops showing; on a phone it used to float over the tool window page the pager slid to.
   */
  @Test
  fun theCompletionPopupClosesWhenTheEditorLosesFocus() {
    val shownLookup = mutableStateOf<Lookup?>(null)
    val other = FocusRequester()
    showUi(
      300,
      240,
      {
        CompositionLocalProvider(LocalClientFonts provides testFonts) {
          Column {
            EditorView(
              file,
              scheme,
              actions,
              Modifier.size(300.dp, 200.dp).testTag("editor"),
              lookup = shownLookup.value,
            )
            Box(Modifier.size(40.dp).focusRequester(other).focusable())
          }
        }
      },
    ) {
      onNodeWithTag("editor").performClick()
      waitForIdle()
      shownLookup.value = lookup
      waitForIdle()
      assertEquals(emptyList(), keys.filter { it.startsWith("lookup") }, "while focused")
      runOnIdle { other.requestFocus() }
      waitForIdle()
      assertEquals(listOf("lookup CANCEL"), keys.filter { it.startsWith("lookup") })
    }
  }
}
