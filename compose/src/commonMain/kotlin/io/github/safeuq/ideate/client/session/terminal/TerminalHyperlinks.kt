package io.github.safeuq.ideate.client.session.terminal

import com.jediterm.terminal.model.hyperlinks.HyperlinkFilter
import com.jediterm.terminal.model.hyperlinks.LinkInfo
import com.jediterm.terminal.model.hyperlinks.LinkResult
import com.jediterm.terminal.model.hyperlinks.LinkResultItem
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.add
import kotlinx.serialization.json.boolean
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.long
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject

/**
 * A link the backend's console filters found in the output (`TerminalHyperlinkInfoDto`): [start]
 * until [end] are absolute offsets in the [TerminalHyperlinksDocument]. Each style is a text
 * attributes key followed by its fallbacks (`attributesKey.externalName`, `fallback…`), null when
 * the backend sent none.
 *
 * An OSC 8 link ([terminalOsc8Spans]) has its target in [uri], a negative [id] (as
 * `Osc8HyperlinksRenderer`'s, apart from the backend's) and no offsets or styles: it is drawn as an
 * invisible link. So is a link the backend found only for the hovered line
 * ([TerminalHyperlinksDocument.hover]): [invisible], followed with ⌘ (Ctrl) held.
 */
data class TerminalHyperlink(
  val id: Long,
  val start: Long,
  val end: Long,
  val style: List<String>?,
  val hoveredStyle: List<String>?,
  val followedStyle: List<String>?,
  val uri: String? = null,
  val invisible: Boolean = uri != null,
)

/**
 * A row's text in the links document: a row that continues on the next one (JediTerm's `isWrapped`)
 * keeps its trailing spaces.
 */
internal val TerminalScreenLine.documentText: String
  get() = if (wrapped) fullText else text

/** Cells of one row: columns [start] until [end]. */
internal data class TerminalCells(val row: Int, val start: Int, val end: Int)

/**
 * The cells of the characters [from] until [to] of the logical line that starts at [firstRow], a
 * part per row; one empty part when there are none.
 */
internal fun terminalCells(
  screen: TerminalScreen,
  firstRow: Int,
  from: Int,
  to: Int,
): List<TerminalCells> {
  val parts = mutableListOf<TerminalCells>()
  var row = firstRow
  var rowStart = 0
  while (true) {
    val line = screen.lines[row]
    val rowEnd = rowStart + line.documentText.length
    val last = !line.wrapped || row == screen.lines.lastIndex
    if (from < rowEnd && to > rowStart || last && parts.isEmpty())
      parts +=
        TerminalCells(
          row,
          line.columnAt(maxOf(from, rowStart) - rowStart),
          line.columnAt((if (last) to else minOf(to, rowEnd)) - rowStart),
        )
    if (last || to <= rowEnd) return parts
    rowStart = rowEnd
    row++
  }
}

/**
 * The screen's logical lines (rows joined where a row continues on the next one) with the index of
 * each one's first row.
 */
internal fun terminalLogicalLines(screen: TerminalScreen): List<Pair<String, Int>> {
  val lines = mutableListOf<Pair<String, Int>>()
  val current = StringBuilder()
  var firstRow = 0
  screen.lines.forEachIndexed { row, line ->
    current.append(line.documentText)
    if (!line.wrapped || row == screen.lines.lastIndex) {
      lines += current.toString() to firstRow
      current.clear()
      firstRow = row + 1
    }
  }
  return lines
}

/**
 * The absolute number of the logical line [row] is part of, as the links document counts it; null
 * past the last row.
 */
internal fun terminalLogicalLineAt(screen: TerminalScreen, row: Int): Long? {
  if (row !in screen.lines.indices) return null
  val index = terminalLogicalLines(screen).indexOfLast { it.second <= row }
  return screen.discardedLines + index
}

/** A hover request sent: its id, the absolute line and the text's modification count then. */
private data class HoverRequest(val id: Long, val line: Long, val modCount: Long)

/** A hovered line's invisible links and the id of the request that found them. */
private class CachedLine(val links: List<TerminalHyperlink>, val requestId: Long)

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

/** `URLUtil.URL_PATTERN_OPTIMIZED`, which `UrlFilter` matches web links with. */
private val URL_PATTERN =
  Regex(
    """\b(?:mailto:|(?:news|(?:ht|f)tps?)://|(?<![\p{L}0-9_.])www\.)[-A-Za-z0-9+$&@#/%?=~_|!:,.;]*[-A-Za-z0-9+$&@#/%=~_|]""",
  )

/** `URLUtil.FILE_URL_PATTERN_OPTIMIZED`, which `UrlFilter` matches `file:` links with. */
private val FILE_URL_PATTERN = Regex("""\bfile:(?:/|[A-Za-z]:)[^\s()\[\]]*[^\s()\[\]:;?!,.]""")

/**
 * The file a `file:` link names: [path] on the backend, with [line] and [column] from 0, -1 where
 * [url] gives none. E.g. `file:///p/Main.java:5:3` is `/p/Main.java`, line 4, column 2.
 */
data class TerminalFileUrl(val url: String, val path: String, val line: Int, val column: Int)

/**
 * `UrlFilter.buildFileHyperlinkInfo`: the file [url] names, or null for a URL that names none
 * (`file://host/…`, `https:`…), which the browser opens. An `.html` file is a file too, and the
 * path is the backend's (docs/deviations.md D22): the shell runs on the backend's machine.
 */
fun terminalFileUrl(url: String): TerminalFileUrl? {
  val prefix =
    when {
      url.startsWith("file:///") -> "file://"
      url.startsWith("file:") && !url.startsWith("file://") -> "file:"
      else -> return null
    }
  var line = -1
  var column = -1
  var pathEnd = url.length
  val lastColon = url.lastIndexOf(':')
  if (lastColon > prefix.length && lastColon < url.length - 1) {
    url.substring(lastColon + 1).toIntOrNull()?.let { lastValue ->
      line = lastValue - 1
      pathEnd = lastColon
      val preLastColon = url.lastIndexOf(':', lastColon - 1)
      if (preLastColon > prefix.length) {
        url.substring(preLastColon + 1, lastColon).toIntOrNull()?.let { preLastValue ->
          line = preLastValue - 1
          column = lastValue - 1
          pathEnd = preLastColon
        }
      }
    }
  }
  val encoded = url.substring(prefix.length, pathEnd)
  // `UrlFilter.decode`: a malformed escape keeps the text as it is.
  val decoded =
    try {
      java.net.URLDecoder.decode(encoded, Charsets.UTF_8)
    } catch (_: IllegalArgumentException) {
      encoded
    }
  // `UrlFilter.toWindowsPath`: `/C:/x` is `C:/x`.
  val path =
    if (
      decoded.length >= 4 &&
        decoded[0] == '/' &&
        decoded[1].isLetter() &&
        decoded[2] == ':' &&
        (decoded[3] == '/' || decoded[3] == '\\')
    )
      decoded.substring(1)
    else decoded
  return TerminalFileUrl(url, path, line, column)
}

/**
 * The OSC 8 links on [screen]'s rows, as `Osc8HyperlinksRenderer.reconcile`: a target is a link
 * only if `UrlFilter` matches it over its whole length. Runs of one target next to each other, also
 * over a wrapped row's end, are one link, and so are the parts of a URL a program split with hard
 * line breaks ([mergeSplitUrls]).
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
      val uri = run.linkUri?.takeIf { URL_PATTERN.matches(it) || FILE_URL_PATTERN.matches(it) }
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
  return mergeSplitUrls(screen, spans)
}

/**
 * `Osc8HyperlinkUtil.mergeSplitUrls`: neighbouring links are the parts of one URL, and get the
 * first part's link, when they have the same URI, only whitespace with exactly one line break is
 * between each two, and their texts joined are the URI. A part is a link's spans (more than one
 * when it wraps); [spans] are in screen order.
 */
private fun mergeSplitUrls(
  screen: TerminalScreen,
  spans: List<TerminalLinkSpan>,
): List<TerminalLinkSpan> {
  val parts = spans.groupBy { it.link.id }.values.toList()
  if (parts.size < 2) return spans
  val merged = spans.toMutableList()
  var index = 0
  while (index < parts.size) {
    val count = countPartsOfSplitUrl(screen, parts, index)
    val first = parts[index].first().link
    for (part in index + 1 until index + count) {
      for (span in parts[part]) merged[spans.indexOf(span)] = span.copy(link = first)
    }
    index += count
  }
  return merged
}

/** The parts of the split URL starting at [start], or 1 if none starts there. */
private fun countPartsOfSplitUrl(
  screen: TerminalScreen,
  parts: List<List<TerminalLinkSpan>>,
  start: Int,
): Int {
  val uri = parts[start].first().link.uri ?: return 1
  var joined = ""
  var count = 0
  while (joined.length < uri.length && start + count < parts.size) {
    val part = parts[start + count]
    if (part.first().link.uri != uri) return 1
    if (count > 0 && !isLineBreakGap(screen, parts[start + count - 1].last(), part.first()))
      return 1
    joined += part.joinToString("") { screen.lines[it.row].textIn(it.start, it.end) }
    count++
  }
  return if (count > 1 && joined == uri) count else 1
}

/**
 * `isLineBreakGap`: only whitespace, with exactly one line break, from [before]'s end to [after].
 */
private fun isLineBreakGap(
  screen: TerminalScreen,
  before: TerminalLinkSpan,
  after: TerminalLinkSpan,
): Boolean {
  if (after.row <= before.row) return false
  val breaks = (before.row until after.row).count { !screen.lines[it].wrapped }
  val text =
    screen.lines[before.row].textIn(before.end, Int.MAX_VALUE) +
      (before.row + 1 until after.row).joinToString("") { screen.lines[it].text } +
      screen.lines[after.row].textIn(0, after.start)
  return breaks == 1 && text.isBlank()
}

/** Where each of [links] is on [screen]'s rows; a link over a wrapped line gets a span per row. */
internal fun terminalLinkSpans(
  screen: TerminalScreen,
  links: List<TerminalHyperlink>,
): List<TerminalLinkSpan> {
  if (links.isEmpty() || screen.columns <= 0) return emptyList()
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
    if (from < to)
      terminalCells(screen, firstRow, from, to).mapTo(spans) {
        TerminalLinkSpan(it.row, it.start, it.end, link)
      }
  }
  return spans
}

/**
 * The links shown on [screen]'s rows, by row: the backend's [links] and the OSC 8 links. A link
 * found for the hovered line is left out where an OSC 8 link overlaps it, as `requestDecorations`
 * drops it (`isOverlappedBy`).
 */
internal fun terminalShownLinkSpans(
  screen: TerminalScreen,
  links: List<TerminalHyperlink>,
): Map<Int, List<TerminalLinkSpan>> {
  val osc8 = terminalOsc8Spans(screen)
  val backend = terminalLinkSpans(screen, links)
  val overlapped =
    backend
      .filter { span ->
        span.link.invisible &&
          osc8.any { it.row == span.row && it.start < span.end && span.start < it.end }
      }
      .mapTo(HashSet()) { it.link.id }
  return (backend.filterNot { it.link.id in overlapped } + osc8).groupBy { it.row }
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
 * Invisible links come only for the line under the mouse, as
 * `FrontendInvisibleHyperlinksProcessing` finds them: [hover] asks `findInvisibleHyperlinks` for
 * it, and [onOutput] takes the reply. The links of the last [HOVER_CACHED_LINES] hovered lines are
 * kept until the text changes.
 *
 * Colour-only results go to [highlightings]; inlays are left out (no filter in a terminal sends one
 * across the wire: `TerminalInlayInfoDto.inlayProvider` is `@Transient`).
 *
 * The alternate screen (vim, less) has a document of its own, as JetBrains Client's
 * `alternateBufferOutputModel`; its offsets start at 0 ([TerminalScreen.read]).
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

  /**
   * The colour-only results (`TerminalHighlightingInfoDto`), in the same shape as a link but with
   * only [TerminalHyperlink.style]; nothing follows them.
   */
  var highlightings = emptyList<TerminalHyperlink>()
    private set

  // The hovered line and its invisible links, as `InvisibleHyperlinksOnHover`. [modCount] grows on
  // every text change, which drops the kept lines and a reply to a request sent before it.
  private var modCount = 0L
  private var hoveredLine: Long? = null
  private var lastRequestId = 0L
  private var pending: HoverRequest? = null
  /** The links of recently hovered lines, the earliest hovered first. */
  private val cachedLines = LinkedHashMap<Long, CachedLine>()

  /** The invisible links of the recently hovered lines. */
  val invisibleLinks: List<TerminalHyperlink>
    get() = cachedLines.values.flatMap { it.links }

  /** The `ContentUpdated` event for [screen], or null when its text is what was sent last. */
  fun update(screen: TerminalScreen): JsonObject? {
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
    cachedLines.clear()
    modCount++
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
      type == INVISIBLE_HYPERLINKS_FOUND -> invisibleHyperlinksFound(event)
    }
    return null
  }

  /**
   * The mouse is over absolute line [line], or over no text when null. Returns the
   * `TerminalHoverLineRequest` to send to `findInvisibleHyperlinks`, or null when the line's links
   * are kept already or the line isn't in the document.
   */
  fun hover(line: Long?): JsonObject? {
    hoveredLine = line
    return hoverRequest()
  }

  /** The request for the hovered line again, after its text changed ([update]); null as [hover]. */
  fun hoverRequest(): JsonObject? {
    val line = hoveredLine ?: return null
    if (line in cachedLines || line < firstLine || line >= firstLine + lines.size) return null
    if (pending?.let { it.line == line && it.modCount == modCount } == true) return null
    val request = HoverRequest(++lastRequestId, line, modCount)
    pending = request
    return buildJsonObject {
      put("text", lines[(line - firstLine).toInt()])
      put("startOffset", offsetOf(line))
      put("id", request.id)
      putJsonArray("retainedIds") { cachedLines.values.forEach { add(it.requestId) } }
    }
  }

  /** `requestDecorations`' reply: kept unless the text changed or a newer request was sent. */
  private fun invisibleHyperlinksFound(event: JsonObject) {
    val request = pending?.takeIf { it.id == event.long("requestId") } ?: return
    pending = null
    if (request.modCount != modCount) return
    val found =
      event["hyperlinks"]?.jsonArray.orEmpty().mapNotNull {
        parseHyperlink(it.jsonObject, invisible = true)
      }
    cachedLines[request.line] = CachedLine(found, request.id)
    while (cachedLines.size > HOVER_CACHED_LINES) cachedLines.remove(cachedLines.keys.first())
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
    val results = event["hyperlinks"]?.jsonArray.orEmpty().map { it.jsonObject }
    fun List<TerminalHyperlink>.updated(parse: (JsonObject) -> TerminalHyperlink?) =
      (filter { it.end > startOffset && it.end !in coveredStart..removeUpTo } +
          results.mapNotNull { dto ->
            parse(dto)?.takeIf { it.start >= startOffset && it.end <= applyUpTo }
          })
        .sortedBy { it.end }
    links = links.updated { parseHyperlink(it) }
    highlightings = highlightings.updated(::parseHighlighting)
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

    /**
     * Ideate's own event: the reply of `findInvisibleHyperlinks` to the hover request `requestId`,
     * its `TerminalFilterResultInfoDto`s in `hyperlinks` (`SearchKernel.terminalHyperlinks`).
     */
    const val INVISIBLE_HYPERLINKS_FOUND = "ideate.InvisibleHyperlinksFound"

    /** `HOVER_CACHED_LINES`: how many hovered lines keep their invisible links. */
    const val HOVER_CACHED_LINES = 50

    /** How many sent updates are remembered to tell which results went stale. */
    private const val KEPT_CHANGES = 100

    private fun JsonObject.long(key: String) = getValue(key).jsonPrimitive.long

    /**
     * A `TerminalHyperlinkInfoDto` that is [invisible] or not, as asked; null for anything else.
     */
    internal fun parseHyperlink(dto: JsonObject, invisible: Boolean = false): TerminalHyperlink? {
      val type = dto["type"]?.jsonPrimitive?.content.orEmpty()
      if (!type.endsWith("TerminalHyperlinkInfoDto")) return null
      if ((dto["isInvisibleLink"]?.jsonPrimitive?.boolean == true) != invisible) return null
      return TerminalHyperlink(
        id = dto.getValue("id").jsonObject.long("value"),
        start = dto.long("absoluteStartOffset"),
        end = dto.long("absoluteEndOffset"),
        style = keyChain(dto["style"]),
        hoveredStyle = keyChain(dto["hoveredStyle"]),
        followedStyle = keyChain(dto["followedStyle"]),
        invisible = invisible,
      )
    }

    /**
     * A `TerminalHighlightingInfoDto`; null for anything else, and when its style has no key (its
     * `TextAttributes` don't cross the wire), as `toEditorDecoration` skips a null style.
     */
    internal fun parseHighlighting(dto: JsonObject): TerminalHyperlink? {
      val type = dto["type"]?.jsonPrimitive?.content.orEmpty()
      if (!type.endsWith("TerminalHighlightingInfoDto")) return null
      return TerminalHyperlink(
        id = dto.getValue("id").jsonObject.long("value"),
        start = dto.long("absoluteStartOffset"),
        end = dto.long("absoluteEndOffset"),
        style = keyChain(dto["style"]) ?: return null,
        hoveredStyle = null,
        followedStyle = null,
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
