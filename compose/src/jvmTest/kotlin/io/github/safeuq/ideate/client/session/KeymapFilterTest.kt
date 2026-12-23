package io.github.safeuq.ideate.client.session

import com.jetbrains.rd.ide.model.KeyboardShortcutModel
import io.github.safeuq.ideate.client.ui.keymap.AbbreviationManager
import io.github.safeuq.ideate.client.ui.keymap.KeyStrokeText
import io.github.safeuq.ideate.client.ui.keymap.KeymapShortcut
import kotlin.test.Test
import kotlin.test.assertEquals

/** The Keymap page's search and Find Actions by Shortcut. */
class KeymapFilterTest {
  private fun action(name: String, id: String) = KeymapTreeRow.Action(name, id)

  private val tree =
    listOf(
      KeymapTreeRow.Group("Editor Actions", null, listOf(action("Up", "EditorUp"))),
      KeymapTreeRow.Group(
        "Main Menu",
        null,
        listOf(
          KeymapTreeRow.Group(
            "File",
            "FileMenu",
            listOf(
              action("Open File", "OpenFile"),
              KeymapTreeRow.Separator,
              action("Settings…", "ShowSettings"),
              KeymapTreeRow.Separator,
              action("Exit", "Exit"),
            ),
          ),
          KeymapTreeRow.Group(
            "Edit",
            "EditMenu",
            listOf(action("Copy String", "CopyString"), action("Comment", "Comment")),
          ),
        ),
      ),
      KeymapTreeRow.Group("Macros", null, emptyList()),
    )

  private fun names(rows: List<KeymapTreeRow>): List<String> = rows.flatMap {
    when (it) {
      is KeymapTreeRow.Action -> listOf(it.name)
      is KeymapTreeRow.Group -> listOf("${it.name}:") + names(it.children)
      KeymapTreeRow.Separator -> listOf("-")
    }
  }

  private fun search(text: String) =
    names(
      tree.matching(KeymapTextFilter(text)) { id ->
        "Close the program".takeIf { id == "Exit" }
      },
    )

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/323
   *
   * Text as typed first, in names, descriptions and ids; then all words, in any form; then any
   * word. Groups stay around what they have, and by their own name.
   */
  @Test
  fun `a search finds names, descriptions, ids and words`() {
    assertEquals(listOf("Main Menu:", "File:", "Open File"), search("open f"))
    assertEquals(listOf("Main Menu:", "File:", "Exit"), search("program"))
    assertEquals(listOf("Main Menu:", "File:", "Settings…"), search("showset"))
    // Another form and order of the words.
    assertEquals(listOf("Main Menu:", "File:", "Open File"), search("files opening"))
    // Short words don't count next to a longer one.
    assertEquals(listOf("Main Menu:", "File:", "Open File"), search("go to file"))
    // No action has both, so either will do.
    assertEquals(
      listOf("Main Menu:", "File:", "Exit", "Edit:", "Comment"),
      search("comment program"),
    )
    assertEquals(listOf("Macros:"), search("macros"))
    assertEquals(emptyList(), search("nowhere"))
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/323
   *
   * What the row marks, as JetBrains Client: each typed part, and words in another form. "String"
   * keeps its -ing.
   */
  @Test
  fun `the found text is marked`() {
    fun marked(typed: String, text: String) =
      KeymapTextFilter(typed).rangesIn(text).map { text.substring(it) }
    assertEquals(listOf("Open", "F"), marked("open f", "Open File"))
    assertEquals(listOf("Open", "File"), marked("files opening", "Open File"))
    assertEquals(listOf("o", "o"), marked("o", "Zoom"))
    assertEquals(emptyList(), marked("strong", "Copy String"))
    assertEquals(emptyList(), marked("", "Copy String"))
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/323
   *
   * One stroke finds the shortcuts that start with it, two strokes only that shortcut.
   */
  @Test
  fun `a shortcut finds the actions whose keys start with it`() {
    fun keys(first: String, second: String? = null) =
      KeymapShortcut.keyboard(
        KeyboardShortcutModel(
          checkNotNull(KeyStrokeText.parse(first)),
          second?.let(KeyStrokeText::parse),
        ),
      )
    val shortcuts =
      mapOf(
        "Comment" to listOf(keys("meta K", "meta C")),
        "OpenFile" to listOf(keys("meta O"), keys("meta K")),
        "Exit" to listOf(KeymapShortcut.Gesture("shift shift", "dblClick")),
      )
    fun find(shortcut: KeymapShortcut) =
      names(tree.withShortcut(shortcut) { shortcuts[it].orEmpty() })
    assertEquals(
      listOf("Main Menu:", "File:", "Open File", "Edit:", "Comment"),
      find(keys("meta K")),
    )
    assertEquals(listOf("Main Menu:", "Edit:", "Comment"), find(keys("meta K", "meta C")))
    assertEquals(
      listOf("Main Menu:", "File:", "Exit"),
      find(KeymapShortcut.Gesture("shift shift", "dblClick")),
    )
    assertEquals(emptyList(), find(keys("meta X")))
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/323
   *
   * The Keymap page's search finds an action by its abbreviation.
   */
  @Test
  fun `a search finds abbreviations`() {
    AbbreviationManager.register("zq", "Exit")
    try {
      assertEquals(listOf("Main Menu:", "File:", "Exit"), search("zq"))
    } finally {
      AbbreviationManager.loadState(null)
    }
  }
}
