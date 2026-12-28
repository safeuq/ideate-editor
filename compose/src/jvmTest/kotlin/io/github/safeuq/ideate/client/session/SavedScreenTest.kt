package io.github.safeuq.ideate.client.session

import io.github.safeuq.ideate.client.connect.ConnectionKind
import io.github.safeuq.ideate.client.session.terminal.TerminalCursor
import io.github.safeuq.ideate.client.session.terminal.TerminalCursorShape
import io.github.safeuq.ideate.client.session.terminal.TerminalPaint
import io.github.safeuq.ideate.client.session.terminal.TerminalRun
import io.github.safeuq.ideate.client.session.terminal.TerminalScreen
import io.github.safeuq.ideate.client.session.terminal.TerminalScreenLine
import io.github.safeuq.ideate.client.session.terminal.TerminalTabState
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject

/**
 * Bug: https://github.com/safeuq/ideate-editor/issues/92
 *
 * The last screen is kept through every reconnect, also after the app was killed: the round trip
 * keeps what the screen draws, and unreadable text saves nothing.
 */
class SavedScreenTest {
  private fun line(text: String) =
    TerminalScreenLine(listOf(TerminalRun(0, text.length, text, TerminalPaint.Indexed(2))), false)

  private val state =
    SessionState(
      project = ProjectState(projectName = "recon"),
      tree =
        ProjectTree(
          mapOf(
            1 to
              TreeNode(
                1,
                null,
                listOf(TextFragment("recon", 1, null)),
                listOf("a.svg"),
                true,
                true,
                "/p",
                0,
              ),
          ),
          expanded = setOf(1),
          selected = 1,
        ),
      editors =
        listOf(
          EditorFile(
            "/p/Hello.java",
            "class Hello {}",
            listOf(Highlight(7, 0, 5, 1, TextStyle(foreground = 0xFFCF8E6D, fontType = 1))),
            listOf(IndentGuide(4, 0, 2)),
            caret = 3,
          ),
        ),
      tabIcons = mapOf("/p/Hello.java" to "nodes/class.svg"),
      selectedEditor = "/p/Hello.java",
      scheme =
        EditorScheme(
          "Islands Dark",
          listOf(mapOf("TEXT" to TextStyle(foreground = 0xFFBCBEC4, background = 0xFF191A1C))),
          listOf(mapOf("INDENT_GUIDE" to 0xFF393B40)),
          mapOf("GUIDE_ALIAS" to "INDENT_GUIDE"),
        ),
      terminals =
        listOf(
          TerminalTabState(
            "SessionId#1",
            "Local",
            TerminalScreen(
              listOf(line("old history"), line("ls"), line("Hello.java")),
              80,
              2,
              TerminalCursor(0, 1, true, TerminalCursorShape.BAR, false),
              false,
            ),
          ),
        ),
    )

  @Test
  fun roundTripKeepsWhatTheScreenDraws() {
    val saved =
      SavedSession(
        ConnectionKind.LINK,
        "tcp://127.0.0.1:5994#jb=x",
        null,
        null,
        "identity",
        "link:127.0.0.1:5994",
        SavedScreen.of(state, mapOf("LEFT_TOP" to "Project", "BOTTOM_LEFT" to "Terminal")),
      )
    val back = checkNotNull(SavedSession.decode(saved.encode()))
    assertEquals("link:127.0.0.1:5994", back.editorsKey)
    assertEquals("Terminal", back.screen.openWindows["BOTTOM_LEFT"])
    val restored = back.screen.toState()
    assertEquals(state.project.projectName, restored.project.projectName)
    assertEquals(state.tree, restored.tree)
    assertEquals(state.editors, restored.editors)
    assertEquals(state.tabIcons, restored.tabIcons)
    assertEquals(state.selectedEditor, restored.selectedEditor)
    val scheme = checkNotNull(restored.scheme)
    assertEquals(0xFF191A1C, scheme.background)
    assertEquals(0xFF393B40, scheme.color("GUIDE_ALIAS"))
    // Only the lines on screen (2 rows), not the history above them.
    assertEquals(
      listOf("ls", "Hello.java"),
      restored.terminals.single().screen.lines.map { it.text },
    )
    assertEquals(state.terminals.single().screen.cursor, restored.terminals.single().screen.cursor)
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/737
   *
   * The screen after the app was killed is split as it was. A screen an older Ideate saved, without
   * the split, still opens.
   */
  @Test
  fun aSplitScreenComesBack() {
    val path = "/p/Hello.java"
    val windows =
      SplitTree.Split(
        stacked = true,
        SplitTree.Part(EditorWindow(4, listOf(path), path)),
        SplitTree.Part(EditorWindow(2, listOf(path), path)),
        0.7f,
      )
    val split =
      state
        .copy(
          splitters =
            EditorsSplitters.of(windows, currentId = 2)
              .copy(options = EditorTabsOptions(sortsAlphabetically = true)),
          previewLayouts = mapOf(EditorTab(4, path) to TabPreview(isStacked = true)),
        )
        .settled()
    val screen = SavedScreen.of(split, emptyMap())
    val text = Json.encodeToString(SavedScreen.serializer(), screen)
    val restored = Json.decodeFromString(SavedScreen.serializer(), text).toState()
    assertEquals(split.splitters, restored.splitters)
    assertEquals(split.previewLayouts, restored.previewLayouts)

    val older =
      Json.parseToJsonElement(text).jsonObject - setOf("windows", "currentWindow", "previewLayouts")
    val opened = Json.decodeFromJsonElement(SavedScreen.serializer(), JsonObject(older)).toState()
    assertEquals(listOf(path), opened.splitters.currentWindow.paths)
  }

  /** A file of [lines] lines like ` int value17 = 17; // line number 17`, each word coloured. */
  private fun largeFile(path: String, lines: Int, caret: Int = 0): EditorFile {
    val text =
      (1..lines).joinToString("\n") { "  int value$it = $it; // line number $it of a file" }
    val marks =
      Regex("[a-z]+").findAll(text).mapIndexed { index, word ->
        val style = TextStyle(foreground = 0xFFCF8E6D, fontType = 1)
        Highlight(index.toLong(), word.range.first, word.range.last + 1, 2000, style)
      }
    return EditorFile(path, text, marks.toList(), emptyList(), caret = caret)
  }

  private fun sizeOf(editors: List<EditorFile>): Int {
    val shown = SessionState(editors = editors, selectedEditor = editors.first().path).settled()
    val screen = SavedScreen.of(shown, emptyMap())
    return SavedSession(ConnectionKind.LINK, "tcp://x", null, null, "", "", screen).encode().length
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/1120
   *
   * Android said that Ideate isn't responding when the screen went off with a large file open: the
   * saved text had 17 MB, and as much again for each other open file.
   */
  @Test
  fun theSavedTextStaysSmall() {
    val one = sizeOf(listOf(largeFile("/p/Large.java", 20_000, caret = 500_000)))
    assertTrue(one < 2_500_000, "one large file: $one")
    val ten = sizeOf(List(10) { largeFile("/p/$it.java", 3_000) })
    assertTrue(ten < 1_000_000, "ten files: $ten")
    val huge = EditorFile("/p/huge.txt", "x".repeat(4_000_001), emptyList(), emptyList())
    assertTrue(sizeOf(listOf(huge)) < 10_000)
    // One line, so that all marks are near the caret.
    val mark = Highlight(1, 0, 1, 2000, TextStyle(foreground = 0xFFCF8E6D))
    val marked =
      EditorFile("/p/packed.js", "x".repeat(100_000), List(100_000) { mark }, emptyList())
    assertTrue(sizeOf(listOf(marked)) < 10_000)
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/1120
   *
   * The limit is one for all parts of a split screen; the part the user works in comes first.
   */
  @Test
  fun largeFilesBesideEachOtherShareTheLimit() {
    fun window(id: Int, path: String) = SplitTree.Part(EditorWindow(id, listOf(path), path))
    val parts = SplitTree.Split(false, window(1, "/a"), window(2, "/b"), 0.5f)
    val text = "x".repeat(2_500_000)
    val split =
      SessionState(
          editors = listOf("/a", "/b").map { EditorFile(it, text, emptyList(), emptyList()) },
          selectedEditor = "/b",
          splitters = EditorsSplitters.of(parts, currentId = 2),
        )
        .settled()
    val restored = SavedScreen.of(split, emptyMap()).editors
    assertEquals(listOf("/a" to 0, "/b" to text.length), restored.map { it.path to it.text.length })
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/1120
   *
   * Each part of a split screen keeps the file it shows; the tabs behind come back in their places,
   * empty until the backend sends them.
   */
  @Test
  fun theTabsBehindComeBackEmpty() {
    val paths = listOf("/a", "/b", "/c", "/d")
    val parts =
      SplitTree.Split(
        stacked = false,
        SplitTree.Part(EditorWindow(1, listOf("/a", "/b"), "/b", pinned = setOf("/a"))),
        SplitTree.Part(EditorWindow(2, listOf("/c", "/d"), "/c")),
        0.5f,
      )
    val split =
      SessionState(
          editors =
            paths.map { EditorFile(it, "text of $it", emptyList(), emptyList(), caret = 3) },
          selectedEditor = "/b",
          splitters = EditorsSplitters.of(parts, currentId = 1),
        )
        .settled()
    val restored = SavedScreen.of(split, emptyMap()).toState()
    assertEquals(listOf("", "text of /b", "text of /c", ""), restored.editors.map { it.text })
    assertEquals(listOf(0, 3, 3, 0), restored.editors.map { it.caret })
    assertEquals(split.splitters, restored.splitters)
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/1120
   *
   * The colours stay around the caret, also at the file's ends, and where the user was reading; a
   * text above a line stays everywhere, as it moves all lines after it.
   */
  @Test
  fun theColoursStayAroundTheCaretAndThePlaceOnScreen() {
    val large = largeFile("/a", 3_000)
    val usages =
      Highlight(-1, 0, 0, 0, TextStyle(), codeVision = CodeVisionEntry("references", "2 usages"))
    fun lineOf(offset: Int) = large.text.take(offset).count { it == '\n' }
    fun colouredLines(caret: Int, vararg tops: Int): List<IntRange> {
      val file = large.copy(caret = caret, highlights = listOf(usages) + large.highlights)
      val shown = SessionState(editors = listOf(file), selectedEditor = "/a").settled()
      val window = shown.splitters.currentWindow.id
      val places = tops.associate { EditorTab(window, "/a") to ViewPlace(-40, it) }
      val saved = SavedScreen.of(shown, emptyMap(), places).editors.single()
      assertEquals(large.text, saved.text)
      assertEquals(usages, saved.highlights.first())
      if (tops.isNotEmpty()) assertEquals(1 to -40, saved.caretToShow to saved.caretFromTop)
      val lines = saved.highlights.drop(1).map { lineOf(it.start) }.distinct()
      return lines.fold(emptyList()) { ranges, line ->
        if (ranges.lastOrNull()?.last == line - 1)
          ranges.dropLast(1) + listOf(ranges.last().first..line)
        else ranges + listOf(line..line)
      }
    }
    val line1500 = large.text.indexOf("value1501 ")
    assertEquals(listOf(0..300), colouredLines(0))
    assertEquals(listOf(2699..2999), colouredLines(large.text.length))
    assertEquals(listOf(1200..1800), colouredLines(line1500))
    assertEquals(listOf(0..300, 1200..1800), colouredLines(0, line1500))
  }

  @Test
  fun unreadableTextIsNothingSaved() {
    assertNull(SavedSession.decode(""))
    assertNull(SavedSession.decode("{not json"))
  }
}
