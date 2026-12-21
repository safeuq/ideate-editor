package io.github.safeuq.ideate.client.session.terminal

import androidx.compose.ui.graphics.Color
import io.github.safeuq.ideate.client.ui.terminal.terminalLinkParts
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
  private fun screen(vararg rows: String, discardedLines: Long = 0, discardedChars: Long = 0) =
    TerminalScreen(
      rows.map { TerminalScreenLine(listOf(TerminalRun(0, it.length, it)), wrapped = false) },
      columns = 20,
      rows = rows.size,
      cursor = TerminalCursor(0, 0, true, TerminalCursorShape.BLOCK, true),
      alternate = false,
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
}
