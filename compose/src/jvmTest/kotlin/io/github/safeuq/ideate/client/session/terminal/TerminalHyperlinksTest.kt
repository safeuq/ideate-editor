package io.github.safeuq.ideate.client.session.terminal

import androidx.compose.ui.graphics.Color
import io.github.safeuq.ideate.client.ui.terminal.terminalLinkParts
import io.github.safeuq.ideate.client.ui.terminal.terminalStyledParts
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.long

/**
 * The terminal's links document, as JetBrains Client's `FrontendTerminalHyperlinksProcessing` (the
 * trace in docs/plans/terminal-parity.md).
 */
class TerminalHyperlinksTest {
  private fun screen(
    vararg rows: String,
    discardedLines: Long = 0,
    discardedChars: Long = 0,
    alternate: Boolean = false,
  ) =
    TerminalScreen(
      rows.map { TerminalScreenLine(listOf(TerminalRun(0, it.length, it)), wrapped = false) },
      columns = 20,
      rows = rows.size,
      cursor = TerminalCursor(0, 0, true, TerminalCursorShape.BLOCK, true),
      alternate = alternate,
      discardedLines = discardedLines,
      discardedChars = discardedChars,
    )

  private fun JsonObject.update() = getValue("update").jsonObject

  private fun JsonObject.field(key: String) = update().getValue(key).jsonPrimitive

  private fun hyperlinksUpdated(stamp: Long, start: Long, end: Long, vararg links: String) =
    Json.parseToJsonElement(
        """{"type": "org.jetbrains.plugins.terminal.hyperlinks.session.TerminalHyperlinksOutputEvent.HyperlinksUpdated",
        "documentModificationStamp": $stamp, "coveredStartOffset": $start, "coveredEndOffset": $end,
        "hyperlinks": [${links.joinToString()}]}""",
      )
      .jsonObject

  private fun link(id: Long, start: Long, end: Long, invisible: Boolean = false) =
    """{"type": "org.jetbrains.plugins.terminal.hyperlinks.session.TerminalHyperlinkInfoDto",
    "id": {"value": $id}, "absoluteStartOffset": $start, "absoluteEndOffset": $end,
    "style": {"attributesKey": {"externalName": "TERMINAL_LINK", "fallback": {"externalName": "HYPERLINK_ATTRIBUTES"}}},
    "followedStyle": null, "hoveredStyle": null, "isInvisibleLink": $invisible, "layer": 5000}"""

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/492
   *
   * The first update has the whole text; later ones start at the first changed line and run to the
   * end, with absolute line numbers and offsets; nothing changed, nothing sent.
   */
  @Test
  fun updatesStartAtTheFirstChangedLine() {
    val document = TerminalHyperlinksDocument()
    val first = document.update(screen("$ ls", "a.txt"))!!
    assertEquals(TerminalHyperlinksDocument.CONTENT_UPDATED, first["type"]!!.jsonPrimitive.content)
    assertEquals("$ ls\na.txt", first.field("text").content)
    assertEquals(
      listOf(0L, 1L, 0L, 1L),
      listOf("startLine", "endLine", "startOffset", "modificationStamp").map {
        first.field(it).long
      },
    )

    val second = document.update(screen("$ ls", "a.txt b.txt", "$"))!!
    assertEquals("a.txt b.txt\n$", second.field("text").content)
    assertEquals(
      listOf(1L, 2L, 5L, 2L),
      listOf("startLine", "endLine", "startOffset", "modificationStamp").map {
        second.field(it).long
      },
    )

    assertNull(document.update(screen("$ ls", "a.txt b.txt", "$")))
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/492
   *
   * After lines dropped off the history, line numbers and offsets go on counting from the top
   * (trimStartLine, trimStartOffset), as the backend's document does.
   */
  @Test
  fun droppedLinesKeepOffsetsAbsolute() {
    val document = TerminalHyperlinksDocument()
    document.update(screen("one", "two", "three"))
    val update =
      document.update(screen("two", "three", "four", discardedLines = 1, discardedChars = 4))!!
    assertEquals("four", update.field("text").content)
    assertEquals(
      listOf(3L, 3L, 14L, 1L, 4L),
      listOf("startLine", "endLine", "startOffset", "trimStartLine", "trimStartOffset").map {
        update.field(it).long
      },
    )
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/492
   *
   * Links come from `HyperlinksUpdated`; invisible ones are left out. Results for a text that
   * changed while the backend worked keep only the links before the change.
   */
  @Test
  fun linksOfAChangedTextAreDropped() {
    val document = TerminalHyperlinksDocument()
    document.update(screen("see /a.txt", "and /b.txt"))
    document.update(screen("see /a.txt", "and /c.txt"))
    document.onOutput(
      hyperlinksUpdated(1, 0, 21, link(1, 4, 10), link(2, 15, 21), link(3, 0, 3, invisible = true)),
    )
    assertEquals(
      listOf(
        TerminalHyperlink(1, 4, 10, listOf("TERMINAL_LINK", "HYPERLINK_ATTRIBUTES"), null, null),
      ),
      document.links,
    )
    document.onOutput(hyperlinksUpdated(2, 11, 21, link(4, 15, 21)))
    assertEquals(listOf(1L, 4L), document.links.map { it.id })
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/492
   *
   * After `FiltersUpdated` (a filter was added or removed) the whole document goes again.
   */
  @Test
  fun filtersUpdatedSendsEverythingAgain() {
    val document = TerminalHyperlinksDocument()
    document.update(screen("one", "two"))
    document.update(screen("one", "two", "three"))
    val again =
      document.onOutput(
        Json.parseToJsonElement(
            """{"type": "org.jetbrains.plugins.terminal.hyperlinks.session.TerminalHyperlinksOutputEvent.FiltersUpdated"}""",
          )
          .jsonObject,
      )!!
    assertEquals("one\ntwo\nthree", again.field("text").content)
    assertEquals(0L, again.field("startLine").long)
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/492
   *
   * A run is cut where a link starts and ends, so the link's characters get its color.
   */
  @Test
  fun aRunIsCutAtTheLinksEnds() {
    val link = TerminalHyperlink(1, 0, 0, null, null, null)
    val blue = Color.Blue
    val parts =
      terminalLinkParts(
        TerminalRun(2, 12, "see /a.txt !"),
        listOf(TerminalLinkSpan(0, 6, 12, link) to blue),
      )
    assertEquals(
      listOf(
        TerminalRun(2, 4, "see ") to null,
        TerminalRun(6, 6, "/a.txt") to blue,
        TerminalRun(12, 2, " !") to null,
      ),
      parts,
    )
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/492
   *
   * The alternate screen (vim, less) is a document of its own, as JetBrains Client's
   * `alternateBufferOutputModel`: its text goes to the backend from offset 0 and its links are
   * shown.
   */
  @Test
  fun theAlternateScreenIsADocumentToo() {
    val alternate = screen("vim", "see /a.txt", alternate = true)
    val document = TerminalHyperlinksDocument()

    val update = document.update(alternate)!!

    assertEquals("vim\nsee /a.txt", update.field("text").content)
    assertEquals(0L, update.field("startOffset").long)
    val link = TerminalHyperlink(1, 8, 14, listOf("TERMINAL_LINK"), null, null)
    assertEquals(
      listOf(TerminalLinkSpan(1, 4, 10, link)),
      terminalLinkSpans(alternate, listOf(link)),
    )
    assertEquals(1L, terminalLogicalLineAt(alternate, 1))
  }

  private fun highlighting(id: Long, start: Long, end: Long, key: String?) =
    """{"type": "org.jetbrains.plugins.terminal.hyperlinks.session.TerminalHighlightingInfoDto",
    "id": {"value": $id}, "absoluteStartOffset": $start, "absoluteEndOffset": $end,
    "style": ${key?.let { """{"attributesKey": {"externalName": "$it", "fallback": null}}""" } ?: "null"},
    "layer": 5800}"""

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/492
   *
   * A filter result with colours and no link (`TerminalHighlightingInfoDto`) is kept apart from the
   * links, as `toEditorDecoration` makes it a highlighting; one whose style didn't survive the trip
   * (no key) is dropped, as there. A later result for the same range replaces it.
   */
  @Test
  fun colourOnlyHighlightingsAreKeptBesideTheLinks() {
    val document = TerminalHyperlinksDocument()
    document.update(screen("ERROR boom", "see /a.txt"))
    document.onOutput(
      hyperlinksUpdated(
        1,
        0,
        21,
        highlighting(1, 0, 5, "LOG_ERROR_OUTPUT"),
        highlighting(2, 6, 10, null),
        link(3, 15, 21),
      ),
    )
    assertEquals(listOf(3L), document.links.map { it.id })
    assertEquals(
      listOf(TerminalHyperlink(1, 0, 5, listOf("LOG_ERROR_OUTPUT"), null, null)),
      document.highlightings,
    )
    document.onOutput(hyperlinksUpdated(1, 0, 21, link(4, 15, 21)))
    assertEquals(emptyList(), document.highlightings)
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/492
   *
   * A link is drawn over a highlighting (`HighlighterLayer.HYPERLINK` 5900 over `CONSOLE_FILTER`
   * 5800): the link's characters get the link's colour, the rest the highlighting's.
   */
  @Test
  fun aLinkIsDrawnOverAHighlighting() {
    val gray = Color.Gray
    val blue = Color.Blue
    val any = TerminalHyperlink(1, 0, 0, null, null, null)
    val parts =
      terminalStyledParts(
        TerminalRun(2, 12, "see /a.txt !"),
        highlightings = listOf(TerminalLinkSpan(0, 2, 14, any) to gray),
        links = listOf(TerminalLinkSpan(0, 6, 12, any) to blue),
      )
    assertEquals(
      listOf(
        TerminalRun(2, 4, "see ") to gray,
        TerminalRun(6, 6, "/a.txt") to blue,
        TerminalRun(12, 2, " !") to gray,
      ),
      parts,
    )
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/562
   *
   * A Find match gives its characters its own text colour (black on yellow), over a link's; a wide
   * character in it too.
   */
  @Test
  fun aMatchIsDrawnOverALink() {
    val any = TerminalHyperlink(1, 0, 0, null, null, null)
    fun parts(run: TerminalRun) =
      terminalStyledParts(
        run,
        highlightings = emptyList(),
        links = listOf(TerminalLinkSpan(0, 2, 8, any) to Color.Blue),
        matches = listOf((6 until 12) to Color.Black),
      )
    assertEquals(
      listOf(
        TerminalRun(2, 4, "http") to Color.Blue,
        TerminalRun(6, 2, ":/") to Color.Black,
        TerminalRun(8, 4, "/loc") to Color.Black,
        TerminalRun(12, 2, "al") to null,
      ),
      parts(TerminalRun(2, 12, "http://local")),
    )
    val wide = TerminalRun(8, 2, "日")
    assertEquals(listOf(wide to Color.Black), parts(wide))
  }

  private fun found(requestId: Long, vararg links: String) =
    Json.parseToJsonElement(
        """{"type": "${TerminalHyperlinksDocument.INVISIBLE_HYPERLINKS_FOUND}",
        "requestId": $requestId, "hyperlinks": [${links.joinToString()}]}""",
      )
      .jsonObject

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/492
   *
   * File paths are invisible links the backend finds only for the hovered line
   * (`FrontendInvisibleHyperlinksProcessing`): hovering asks for that line's text at its absolute
   * offset, and the reply's invisible links are shown; links it marks visible are not taken here.
   */
  @Test
  fun hoveringALineAsksForItsInvisibleLinks() {
    val document = TerminalHyperlinksDocument()
    document.update(screen("see /a.txt", "and src/b.txt", discardedLines = 3, discardedChars = 40))
    val request = document.hover(4)!!
    assertEquals(
      Json.parseToJsonElement(
        """{"text": "and src/b.txt", "startOffset": 51, "id": 1, "retainedIds": []}""",
      ),
      request,
    )
    document.onOutput(found(1, link(7, 55, 64, invisible = true), link(8, 51, 54)))
    assertEquals(
      listOf(
        TerminalHyperlink(
          7,
          55,
          64,
          listOf("TERMINAL_LINK", "HYPERLINK_ATTRIBUTES"),
          null,
          null,
          invisible = true,
        ),
      ),
      document.invisibleLinks,
    )
    assertEquals(emptyList(), document.links)
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/492
   *
   * A hovered line's links are kept, so hovering it again asks nothing, and each request names the
   * kept ones (`retainedIds`). Only the last [TerminalHyperlinksDocument.HOVER_CACHED_LINES] lines
   * are kept.
   */
  @Test
  fun hoveredLinesAreKeptUpToTheLimit() {
    val document = TerminalHyperlinksDocument()
    val count = TerminalHyperlinksDocument.HOVER_CACHED_LINES + 1
    document.update(screen(*Array(count) { "line $it" }))
    for (line in 0 until count) {
      val request = document.hover(line.toLong())!!
      if (line == 1) assertEquals("[1]", request.getValue("retainedIds").toString())
      document.onOutput(found(line + 1L, link(100L + line, line * 7L, line * 7L + 4, true)))
      assertNull(document.hover(line.toLong()))
    }
    assertEquals((101L..100L + count - 1).toList(), document.invisibleLinks.map { it.id })
    assertEquals(count + 1L, document.hover(0)!!.getValue("id").jsonPrimitive.long)
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/492
   *
   * A reply to an earlier request, or to one sent before the text changed, is dropped. A text
   * change drops the kept lines and asks for the hovered line again.
   */
  @Test
  fun aStaleReplyIsDropped() {
    val document = TerminalHyperlinksDocument()
    document.update(screen("see /a.txt", "and /b.txt"))
    document.hover(0)!!
    document.hover(1)!!
    document.onOutput(found(1, link(1, 4, 10, invisible = true)))
    assertEquals(emptyList(), document.invisibleLinks)
    document.onOutput(found(2, link(2, 15, 21, invisible = true)))
    assertEquals(listOf(2L), document.invisibleLinks.map { it.id })

    document.hover(0)!!
    document.update(screen("see /a.txt!", "and /b.txt"))
    assertEquals(emptyList(), document.invisibleLinks)
    document.onOutput(found(3, link(3, 4, 10, invisible = true)))
    assertEquals(emptyList(), document.invisibleLinks)
    assertEquals(4L, document.hoverRequest()!!.getValue("id").jsonPrimitive.long)
    document.onOutput(found(4, link(4, 4, 10, invisible = true)))
    assertEquals(listOf(4L), document.invisibleLinks.map { it.id })
  }
}
