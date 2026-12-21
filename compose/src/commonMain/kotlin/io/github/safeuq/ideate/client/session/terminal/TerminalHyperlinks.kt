package io.github.safeuq.ideate.client.session.terminal

import com.jediterm.terminal.model.hyperlinks.HyperlinkFilter
import com.jediterm.terminal.model.hyperlinks.LinkInfo
import com.jediterm.terminal.model.hyperlinks.LinkResult
import com.jediterm.terminal.model.hyperlinks.LinkResultItem
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.boolean
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.long
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonObject

/**
 * A link the backend's console filters found in the output (`TerminalHyperlinkInfoDto`): [start]
 * until [end] are absolute offsets in the [TerminalHyperlinksDocument]. Each style is a text
 * attributes key followed by its fallbacks (`attributesKey.externalName`, `fallback…`), null when
 * the backend sent none.
 *
 * An OSC 8 link ([terminalOsc8Spans]) has its target in [uri], a negative [id] (as
 * `Osc8HyperlinksRenderer`'s, apart from the backend's) and no offsets or styles: it is drawn as an
 * invisible link.
 */
data class TerminalHyperlink(
  val id: Long,
  val start: Long,
  val end: Long,
  val style: List<String>?,
  val hoveredStyle: List<String>?,
  val followedStyle: List<String>?,
  val uri: String? = null,
)

/**
 * A row's text in the links document: a row that continues on the next one (JediTerm's `isWrapped`)
 * is full width, its trailing spaces kept, so a logical line's offsets map to rows by dividing by
 * the width.
 */
internal fun TerminalScreenLine.documentText(columns: Int): String =
  if (wrapped) text.padEnd(columns) else text

/**
 * The screen's logical lines (rows joined where a row continues on the next one) with the index of
 * each one's first row.
 */
internal fun terminalLogicalLines(screen: TerminalScreen): List<Pair<String, Int>> {
  val lines = mutableListOf<Pair<String, Int>>()
  val current = StringBuilder()
  var firstRow = 0
  screen.lines.forEachIndexed { row, line ->
    current.append(line.documentText(screen.columns))
    if (!line.wrapped || row == screen.lines.lastIndex) {
      lines += current.toString() to firstRow
      current.clear()
      firstRow = row + 1
    }
  }
  return lines
}

/** A link's part on one row: columns [start] until [end]. */
internal data class TerminalLinkSpan(
  val row: Int,
  val start: Int,
  val end: Int,
  val link: TerminalHyperlink,
)

/**
 * IntelliJ's `JediTermOsc8HyperlinkFilter`: JediTerm turns every OSC 8 target into a
 * `HyperlinkStyle` with a [TerminalOsc8LinkInfo]; whether it is a link is decided later
 * ([terminalOsc8Spans]). Runs under the text buffer's lock, so it only allocates.
 */
internal class TerminalOsc8HyperlinkFilter : HyperlinkFilter {
  override fun apply(line: String): LinkResult? =
    if (line.isEmpty()) null
    else LinkResult(LinkResultItem(0, line.length, TerminalOsc8LinkInfo(line)))
}

/**
 * IntelliJ's `JediTermOsc8LinkInfo`: carries the OSC 8 target [uri]; JediTerm's navigate does
 * nothing.
 */
internal data class TerminalOsc8LinkInfo(val uri: String) : LinkInfo({})

/**
 * `URLUtil.URL_PATTERN_OPTIMIZED`, which `UrlFilter` matches web links with. ponytail: `UrlFilter`
 * also takes `file:` URLs and opens them in the editor; those aren't links here yet (#492).
 */
private val URL_PATTERN =
  Regex(
    """\b(?:mailto:|(?:news|(?:ht|f)tps?)://|(?<![\p{L}0-9_.])www\.)[-A-Za-z0-9+$&@#/%?=~_|!:,.;]*[-A-Za-z0-9+$&@#/%=~_|]""",
  )

/**
 * The OSC 8 links on [screen]'s rows, as `Osc8HyperlinksRenderer.reconcile`: a target is a link
 * only if `UrlFilter` matches it over its whole length. Runs of one target next to each other, also
 * over a wrapped row's end, are one link. ponytail: a URL a program split with hard line breaks
 * (`Osc8HyperlinkUtil.mergeSplitUrls`) stays one link per row.
 */
internal fun terminalOsc8Spans(screen: TerminalScreen): List<TerminalLinkSpan> {
  val spans = mutableListOf<TerminalLinkSpan>()
  // The last link span, while the text right after it can continue it.
  var open: TerminalLinkSpan? = null
  screen.lines.forEachIndexed { row, line ->
    val last = open
    // A link goes on to the next row only from the end of a wrapped row.
    val continues =
      last != null &&
        last.row == row - 1 &&
        last.end == screen.columns &&
        screen.lines[row - 1].wrapped
    if (!continues) open = null
    for (run in line.runs) {
      val uri = run.linkUri?.takeIf(URL_PATTERN::matches)
      val previous = open?.takeIf {
        it.link.uri == uri &&
          (it.row == row && it.end == run.column || it.row == row - 1 && run.column == 0)
      }
      open =
        when {
          uri == null -> null
          previous != null && previous.row == row ->
            previous.copy(end = run.column + run.cells).also { spans[spans.lastIndex] = it }
          else -> {
            val link =
              previous?.link
                ?: TerminalHyperlink(
                  id = -1L - row.toLong() * screen.columns - run.column,
                  start = 0,
                  end = 0,
                  style = null,
                  hoveredStyle = null,
                  followedStyle = null,
                  uri = uri,
                )
            TerminalLinkSpan(row, run.column, run.column + run.cells, link).also { spans += it }
          }
        }
    }
  }
  return spans
}

/** Where each of [links] is on [screen]'s rows; a link over a wrapped line gets a span per row. */
internal fun terminalLinkSpans(
  screen: TerminalScreen,
  links: List<TerminalHyperlink>,
): List<TerminalLinkSpan> {
  if (links.isEmpty() || screen.alternate || screen.columns <= 0) return emptyList()
  val lines = terminalLogicalLines(screen)
  val starts = LongArray(lines.size)
  var offset = screen.discardedChars
  lines.forEachIndexed { index, (text, _) ->
    starts[index] = offset
    offset += text.length + 1
  }
  val spans = mutableListOf<TerminalLinkSpan>()
  for (link in links) {
    val found = starts.binarySearch(link.start)
    val index = if (found >= 0) found else -found - 2
    if (index < 0) continue
    val (text, firstRow) = lines[index]
    val from = (link.start - starts[index]).toInt()
    val to = minOf(link.end - starts[index], text.length.toLong()).toInt()
    var at = from
    while (at < to) {
      val rowEnd = (at / screen.columns + 1) * screen.columns
      val until = minOf(to, rowEnd)
      spans +=
        TerminalLinkSpan(
          firstRow + at / screen.columns,
          at % screen.columns,
          (until - 1) % screen.columns + 1,
          link,
        )
      at = until
    }
  }
  return spans
}

/**
 * The output as one document for the backend's link filters, as JetBrains Client's
 * `FrontendTerminalHyperlinksProcessing` keeps it: the logical lines of the history and the screen,
 * joined by line breaks. Offsets and line numbers are absolute: they count the lines JediTerm
 * dropped off the top of a full history ([TerminalScreen.discardedLines],
 * [TerminalScreen.discardedChars]).
 *
 * [update] gives a `ContentUpdated` event from the first changed line to the end, as
 * `getContentUpdate`; [onOutput] takes the backend's events, as `processHyperlinksOutputEvent`.
 * Results computed for text that changed since are dropped, as there.
 *
 * shortcut: the alternate screen (vim, less) gets no links; IntelliJ runs a second document for it.
 * Invisible links (shown on hover with ⌘) and highlightings are left out too.
 */
internal class TerminalHyperlinksDocument {
  private var lines = emptyList<String>()
  private var firstLine = 0L
  private var startOffset = 0L
  private var stamp = 0L

  /** The stamp and first changed offset of each update sent, oldest first. */
  private val changes = ArrayDeque<Pair<Long, Long>>()
  private var changesDropped = false

  var links = emptyList<TerminalHyperlink>()
    private set

  /** The `ContentUpdated` event for [screen], or null when its text is what was sent last. */
  fun update(screen: TerminalScreen): JsonObject? {
    if (screen.alternate) return null
    val newLines = terminalLogicalLines(screen).map { it.first }
    if (newLines.isEmpty()) return null
    val newFirst = screen.discardedLines
    var line = newFirst
    while (line - newFirst < newLines.size) {
      val old = (line - firstLine).toInt().let { if (it >= 0) lines.getOrNull(it) else null }
      if (old != newLines[(line - newFirst).toInt()]) break
      line++
    }
    val lastLine = newFirst + newLines.size - 1
    if (line > lastLine && newFirst + newLines.size == firstLine + lines.size) return null
    val changed = minOf(line, lastLine)
    lines = newLines
    firstLine = newFirst
    startOffset = screen.discardedChars
    stamp++
    val changedOffset = offsetOf(changed)
    changes.addLast(stamp to changedOffset)
    if (changes.size > KEPT_CHANGES) {
      changes.removeFirst()
      changesDropped = true
    }
    return contentUpdated(changed)
  }

  /** The whole document again, for `FiltersUpdated`; null before anything was sent. */
  fun fullUpdate(): JsonObject? = if (lines.isEmpty()) null else contentUpdated(firstLine)

  /**
   * One event of `getHyperlinkUpdatesChannel`. Returns what to send back: the whole document after
   * `FiltersUpdated`, else null. [links] changes on `HyperlinksUpdated`.
   */
  fun onOutput(event: JsonObject): JsonObject? {
    val type = event["type"]?.jsonPrimitive?.content.orEmpty()
    when {
      type.endsWith(".HyperlinksUpdated") -> hyperlinksUpdated(event)
      type.endsWith(".FiltersUpdated") -> return fullUpdate()
    }
    return null
  }

  private fun hyperlinksUpdated(event: JsonObject) {
    val eventStamp = event.long("documentModificationStamp")
    val coveredStart = event.long("coveredStartOffset")
    val coveredEnd = event.long("coveredEndOffset")
    val firstChanged = firstChangedOffsetSince(eventStamp) ?: return
    val applyUpTo = minOf(coveredEnd, firstChanged)
    if (applyUpTo <= coveredStart) return
    val documentEnd = offsetOf(firstLine + lines.size) - 1
    val removeUpTo =
      if (firstChanged >= coveredEnd && coveredEnd >= documentEnd) Long.MAX_VALUE else applyUpTo
    val kept = links.filter { it.end > startOffset && it.end !in coveredStart..removeUpTo }
    val added =
      event["hyperlinks"]?.jsonArray.orEmpty().mapNotNull { element ->
        parseHyperlink(element.jsonObject)?.takeIf {
          it.start >= startOffset && it.end <= applyUpTo
        }
      }
    links = (kept + added).sortedBy { it.end }
  }

  /** As `getFirstChangedOffsetSinceStamp`: null when the kept changes don't reach back that far. */
  private fun firstChangedOffsetSince(since: Long): Long? {
    val oldest = changes.firstOrNull()?.first ?: return Long.MAX_VALUE
    if (changesDropped && oldest > since + 1) return null
    return changes.filter { it.first > since }.minOfOrNull { it.second } ?: Long.MAX_VALUE
  }

  private fun offsetOf(line: Long): Long {
    var offset = startOffset
    for (index in 0 until (line - firstLine).toInt()) offset += lines[index].length + 1
    return offset
  }

  private fun contentUpdated(from: Long): JsonObject {
    val index = (from - firstLine).toInt()
    return buildJsonObject {
      put("type", CONTENT_UPDATED)
      putJsonObject("update") {
        put("text", lines.subList(index, lines.size).joinToString("\n"))
        put("startLine", from)
        put("endLine", firstLine + lines.size - 1)
        put("startOffset", offsetOf(from))
        put("trimStartLine", firstLine)
        put("trimStartOffset", startOffset)
        put("modificationStamp", stamp)
      }
    }
  }

  companion object {
    const val CONTENT_UPDATED =
      "org.jetbrains.plugins.terminal.hyperlinks.session.TerminalHyperlinksInputEvent.ContentUpdated"

    const val WORKING_DIRECTORY_CHANGED =
      "org.jetbrains.plugins.terminal.hyperlinks.session.TerminalHyperlinksInputEvent.WorkingDirectoryChanged"

    /** How many sent updates are remembered to tell which results went stale. */
    private const val KEPT_CHANGES = 100

    private fun JsonObject.long(key: String) = getValue(key).jsonPrimitive.long

    /** A `TerminalHyperlinkInfoDto` that is shown (not invisible); null for anything else. */
    internal fun parseHyperlink(dto: JsonObject): TerminalHyperlink? {
      val type = dto["type"]?.jsonPrimitive?.content.orEmpty()
      if (!type.endsWith("TerminalHyperlinkInfoDto")) return null
      if (dto["isInvisibleLink"]?.jsonPrimitive?.boolean == true) return null
      return TerminalHyperlink(
        id = dto.getValue("id").jsonObject.long("value"),
        start = dto.long("absoluteStartOffset"),
        end = dto.long("absoluteEndOffset"),
        style = keyChain(dto["style"]),
        hoveredStyle = keyChain(dto["hoveredStyle"]),
        followedStyle = keyChain(dto["followedStyle"]),
      )
    }

    /** `{"attributesKey": {"externalName": "A", "fallback": {"externalName": "B"}}}` → [A, B]. */
    private fun keyChain(style: JsonElement?): List<String>? {
      var key = (style as? JsonObject)?.get("attributesKey") as? JsonObject ?: return null
      val chain = mutableListOf<String>()
      while (true) {
        chain += key.getValue("externalName").jsonPrimitive.content
        key = key["fallback"] as? JsonObject ?: return chain
      }
    }

    /** `handleHyperlinkClick`'s `TerminalHyperlinkClickedEvent`. */
    /** `TerminalHyperlinksInputEvent.WorkingDirectoryChanged`: relative paths resolve from it. */
    fun workingDirectoryChanged(directory: String) = buildJsonObject {
      put("type", WORKING_DIRECTORY_CHANGED)
      put("workingDirectory", directory)
    }

    fun clickedEvent(id: Long) = buildJsonObject {
      putJsonObject("hyperlinkId") { put("value", JsonPrimitive(id)) }
    }
  }
}
