package io.github.safeuq.ideate.client.ui

import androidx.compose.foundation.lazy.LazyListState
import io.github.safeuq.ideate.client.session.CodeVisionLayout
import io.github.safeuq.ideate.client.session.DocumentLines
import io.github.safeuq.ideate.client.session.VisualLines
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue

class MarkdownPreviewTest {
  private fun blocks(text: String) = markdownBlocks(text, FILE, "/work/demo", "Picture")

  private fun texts(blocks: List<DocBlock>): String =
    blocks.joinToString("\n") { block ->
      when (block) {
        is DocBlock.Text -> block.runs.joinToString("") { it.text }
        is DocBlock.Code -> block.text
        is DocBlock.Rule -> "---"
        is DocBlock.Item -> "${block.marker} ${texts(block.blocks)}"
        is DocBlock.Quote -> "> ${texts(block.blocks)}"
        is DocBlock.Table ->
          block.rows.joinToString("\n") { row -> row.joinToString("|") { texts(it.blocks) } }
        is DocBlock.Picture -> "[${block.path}]"
      }
    }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/739
   *
   * Headings, looks, lists, tasks, code, quotes, tables and lines of a Markdown file.
   */
  @Test
  fun markdownBecomesBlocks() {
    val text =
      """
      # Title

      Some **bold** and `code`.

      1. one
      2. two

      - [x] done
      - [ ] open

      ```kotlin
      val a = "<b>"
      ```

      > quoted

      | a | b |
      |---|---|
      | 1 | 2 |

      ---
      """
        .trimIndent()
    val blocks = blocks(text)
    val expected =
      "Title\nSome bold and code.\n1. one\n2. two\n• ☑ done\n• ☐ open\n" +
        "val a = \"<b>\"\n> quoted\na|b\n1|2\n---"
    assertEquals(expected, texts(blocks))
    assertEquals(TextKind.HEADING_1, assertIs<DocBlock.Text>(blocks.first()).kind)
    val runs = assertIs<DocBlock.Text>(blocks[1]).runs
    assertEquals("bold", runs.single { it.look.isBold }.text)
    assertEquals("code", runs.single { it.look.isCode }.text)
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/739
   *
   * HTML in the file is text and simple tags only: no script, style or frame.
   */
  @Test
  fun htmlInTheFileIsOnlyText() {
    val shown =
      texts(
        blocks(
          "before\n\n<script>steal()</script>\n\n<style>p { color: red }</style>\n\n" +
            "<iframe src=\"https://example.com\"></iframe>\n\n<b onclick=\"steal()\">bold</b>",
        ),
      )
    assertEquals("before\nbold", shown)
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/739
   *
   * A picture of the project is one, also in HTML; any other shows its text.
   */
  @Test
  fun onlyTheProjectsPicturesAreShown() {
    assertEquals("[/work/demo/docs/img/a.png]", texts(blocks("![A](img/a.png)")))
    assertEquals("[/work/demo/b.png]", texts(blocks("<p><img src=\"../b.png\"></p>")))
    for (address in
      listOf("https://example.com/a.png", "../../a.png", "file:///etc/a.png")) assertEquals(
      "A",
      texts(blocks("![A]($address)")),
      address,
    )
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/739
   *
   * Which addresses name a file of the project.
   */
  @Test
  fun anAddressOutsideTheProjectNamesNoFile() {
    fun file(address: String) = projectFile(address, FILE, "/work/demo")
    assertEquals("/work/demo/docs/my file+1.png", file("my%20file+1.png?raw=true#top"))
    assertEquals("/work/demo/a.png", file("/work/demo/a.png"))
    for (address in
      listOf(
        "",
        "http://example.com/a.png",
        "//example.com/a.png",
        "%2F%2Fexample.com/a.png",
        "data:image/png;base64,AAAA",
        "/etc/passwd",
        "../../demo2/a.png",
        "..%2F..%2Fsecret.png",
        "..\\..\\secret.png",
        "%zz.png",
      )) assertNull(file(address), address)
    assertTrue(projectFile("a.png", "C:/work/demo/notes.md", "C:/work/demo") != null)
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/739
   *
   * Each fence knows where its code starts, also the second of two equal ones; code written
   * otherwise in the file (in a quote) has no place.
   */
  @Test
  fun aFenceKnowsItsPlace() {
    val text = "```\na\n```\n\n> ```\n> q\n> r\n> ```\n\n```\na\n```\n"
    fun codes(blocks: List<DocBlock>): List<DocBlock.Code> = blocks.flatMap {
      when (it) {
        is DocBlock.Code -> listOf(it)
        is DocBlock.Item -> codes(it.blocks)
        is DocBlock.Quote -> codes(it.blocks)
        else -> emptyList()
      }
    }
    val second = text.lastIndexOf("a\n")
    assertEquals(
      listOf("a" to 4, "q\nr" to null, "a" to second),
      codes(blocks(text)).map { it.text to it.start },
    )
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/739
   *
   * Each block and each row of a list knows its part of the text, which the scrolling goes by.
   */
  @Test
  fun aBlockKnowsItsPart() {
    val text = "# Title\n\nsome text\n\n- one\n- two\n\n```\ncode\n```\n"
    assertEquals(
      listOf("# Title", "some text", "- one", "- two", "```\ncode\n```"),
      blocks(text).map { text.substring(it.source!!.first, it.source!!.last).trim() },
    )
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/739
   *
   * The names of headings are IntelliJ's and GitHub's; the second of two equal ones gets "-1".
   */
  @Test
  fun aHeadingHasItsName() {
    val text =
      "# Getting started!\n\nUsage\n-----\n\n## `code` & [a link](x.md) ##\n\n> ## Usage\n\n# Größe_2\n"
    val anchors = headingAnchors(text)
    assertEquals(
      listOf("getting-started", "usage", "code--a-link", "usage-1", "größe_2"),
      anchors.keys.toList(),
    )
    assertEquals(text.indexOf("## Usage"), anchors["usage-1"])
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/739
   *
   * A place between two blocks is as far between them on the page as it is in the text.
   */
  @Test
  fun aPlaceInTheTextIsOneOnThePage() {
    val places = BlockPlaces()
    places.show(
      listOf(10..20, 30..40).map { DocBlock.Text(emptyList(), TextKind.PARAGRAPH, source = it) },
    )
    places.placed(0, 100f, 50)
    places.placed(1, 200f, 20)
    assertEquals(
      listOf(0f, 50f, 100f, 125f, 150f, 175f, 200f, 220f, 220f),
      listOf(0, 5, 10, 15, 20, 25, 30, 40, 99).map(places::yOf),
    )
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/739
   *
   * The editor's top edge in the text, also with a part of the line out of view.
   */
  @Test
  fun theEditorsTopIsAPlaceInTheText() {
    val visual = VisualLines(intArrayOf(0, 10, 30), 35, emptyList())
    val visions = VisionRows(emptyList(), CodeVisionLayout(), DocumentLines.of(""), visual)
    fun top(row: Int, offset: Int): Float? {
      val place = EditorPlace(LazyListState(row, offset))
      place.rows = ShownRows("", 0, emptyList(), visual, visions, EditorCoordinateMapper(20, 3))
      return place.topOffset()
    }
    assertEquals(listOf(0f, 10f, 20f, 30f), listOf(top(0, 0), top(1, 0), top(1, 10), top(2, 5)))
    assertNull(EditorPlace().topOffset())
  }

  private companion object {
    const val FILE = "/work/demo/docs/notes.md"
  }

  /**
   * "#L10" in a source file is its tenth line; other words mean nothing there.
   *
   * Bug: https://github.com/safeuq/ideate-editor/issues/809
   */
  @Test
  fun aFragmentIsAHeadingOrALine() {
    assertEquals(7, placeInFile("/p/a.md", "# One\n\n# Two\n", "two"))
    assertEquals(null, placeInFile("/p/a.md", "# One\n", "l1"))
    val source = "one\ntwo\nthree"
    val places =
      listOf("l2", "l2-l3", "2", "lines-2:3", "l0", "main").associateWith {
        placeInFile("/p/A.java", source, it)
      }
    assertEquals(
      mapOf("l2" to 4, "l2-l3" to 4, "2" to 4, "lines-2:3" to 4, "l0" to null, "main" to null),
      places,
    )
  }
}
