package io.github.safeuq.ideate.client.ui

import androidx.compose.ui.text.style.TextAlign
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * The backend's documentation pages as blocks, in the shapes it sends them.
 *
 * Bug: https://github.com/safeuq/ideate-editor/issues/677
 */
class DocumentationHtmlTest {
  private fun blocks(html: String) = documentationBlocks(html, "[picture]")

  private fun List<DocBlock>.texts() =
    filterIsInstance<DocBlock.Text>().map { block -> block.runs.joinToString("") { it.text } }

  /** Bug: https://github.com/safeuq/ideate-editor/issues/677 */
  @Test
  fun aClassPageHasItsPackageSignatureLineAndText() {
    val page =
      blocks(
        """<html><head><base href="file:/demo"></head><body>""" +
          """<div class="bottom"><icon src="AllIcons.Nodes.Package">&nbsp;""" +
          """<a href="psi_element://java.util"><code>java.util</code></a></div>""" +
          """<div class='definition'><pre>public interface List&lt;T&gt;
extends Collection</pre></div>""" +
          """<div class='content'> An ordered
  collection.<p>Second <b>one</b>. </div></body></html>""",
      )
    assertEquals(
      listOf(TextKind.EDGE, TextKind.DEFINITION, null, TextKind.PARAGRAPH, TextKind.PARAGRAPH),
      page.map { (it as? DocBlock.Text)?.kind },
    )
    assertEquals(DocBlock.Rule, page[2])
    assertEquals(
      listOf(
        "\u00a0java.util",
        "public interface List<T>\nextends Collection",
        "An ordered collection.",
        "Second one.",
      ),
      page.texts(),
    )
    val edge = (page[0] as DocBlock.Text).runs
    assertEquals("expui/nodes/package.svg", edge.first().iconPath)
    assertEquals("psi_element://java.util", edge.last().look.link)
    assertEquals(DocRun("one", DocLook(isBold = true)), (page[4] as DocBlock.Text).runs[1])
  }

  /** Bug: https://github.com/safeuq/ideate-editor/issues/677 */
  @Test
  fun theSectionsAreATableAlsoWithOpenTags() {
    val page =
      blocks(
        """<div class='definition'><pre>T get()</pre></div><table class='sections'><p><tr>""" +
          """<td valign='top' class='section'><p>Since:</td><td valign='top'><p>1.8</td>""" +
          """<tr><td valign='top' class='section'><p>Returns:</td><td valign='top'><p>""" +
          """<code>&lt;T&gt;</code> – a result</td></table>""",
      )
    assertEquals(DocBlock.Rule, page[1])
    val table = page[2] as DocBlock.Table
    assertTrue(table.isSections)
    assertEquals(
      listOf(listOf("Since:", "1.8"), listOf("Returns:", "<T> – a result")),
      table.rows.map { row -> row.map { it.blocks.texts().single() } },
    )
    val code = (table.rows[1][1].blocks.single() as DocBlock.Text).runs.first()
    assertEquals(DocRun("<T>", DocLook(isCode = true)), code)
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/739
   *
   * IntelliJ's popup starts a table's headings at the left; only the Markdown view centres them.
   */
  @Test
  fun aTablesHeadingsAreAtTheLeft() {
    val table = blocks("<table><tr><th>Name</th><td>b</td></tr></table>").single()
    assertEquals(
      listOf(TextAlign.Start, TextAlign.Start),
      (table as DocBlock.Table).rows.single().map { it.align },
    )
  }

  /** Bug: https://github.com/safeuq/ideate-editor/issues/677 */
  @Test
  fun codeListsAndQuotes() {
    val page =
      blocks(
        """<div class='content'>Such as:<blockquote><pre>
     int a;<br>     int b;
</pre></blockquote>is this<ol><li>one<li>two</ol><pre><code>x = 1</code></pre>""" +
          """<blockquote>said</blockquote></div>""",
      )
    assertEquals(DocBlock.Code("     int a;\n     int b;"), page[1])
    assertEquals(TextKind.BARE, (page[2] as DocBlock.Text).kind)
    assertEquals(
      listOf("1." to "one", "2." to "two"),
      page.filterIsInstance<DocBlock.Item>().map { it.marker to it.blocks.texts().single() },
    )
    assertEquals(DocBlock.Code("x = 1"), page[5])
    assertEquals(listOf("said"), (page[6] as DocBlock.Quote).blocks.texts())
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/677
   *
   * Nothing is loaded or run: a picture is its own text, or a word in its place.
   */
  @Test
  fun picturesAreTextAndScriptsAreGone() {
    val page =
      blocks(
        """<p>A <img src="https://example.org/a.png" alt="class diagram"> and """ +
          """<img src="https://example.org/b.png">.</p><script>alert(1)</script>""" +
          """<style>p { color: red }</style>""",
      )
    assertEquals(listOf("A class diagram and [picture]."), page.texts())
  }

  /** Bug: https://github.com/safeuq/ideate-editor/issues/677 */
  @Test
  fun aWebLinkHasOneArrow() {
    fun arrows(html: String) =
      (blocks(html).single() as DocBlock.Text).runs.count { it.iconPath == EXTERNAL_LINK }
    assertEquals(1, arrows("""<a href="https://example.org">site</a>"""))
    val withItsOwn =
      """<a href="https://example.org">site<icon src="AllIcons.Ide.External_link_arrow"></a>"""
    assertEquals(1, arrows(withItsOwn))
    assertEquals(0, arrows("""<a href="psi_element://java.util.List">List</a>"""))
  }

  /** Bug: https://github.com/safeuq/ideate-editor/issues/677 */
  @Test
  fun anEmptyPageHasNoBlocks() {
    assertEquals(emptyList(), blocks(""))
    assertEquals(emptyList(), blocks("<html><body> <p> </p></body></html>"))
  }
}
