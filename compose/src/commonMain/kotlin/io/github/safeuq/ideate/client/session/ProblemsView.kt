package io.github.safeuq.ideate.client.session

import io.github.safeuq.ideate.client.IdeateBundle
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put

/**
 * One row of the Problems tool window's File tab: IntelliJ's `HighlightingProblem`, built from a
 * highlighter that carries a [HighlightInfo]. [line] and [column] count from 0.
 */
data class HighlightingProblem(
  val highlightId: Long,
  val offset: Int,
  val line: Int,
  val column: Int,
  val text: String,
  val description: String,
  val severity: Int,
  val severityId: String,
  val hasQuickFixes: Boolean,
  /**
   * The inspection id (`HighlightInfo.inspectionToolId`) Group by Inspection puts it under, as
   * `HighlightingProblem.group`; null (e.g. a compiler error) stays directly under the file.
   */
  val inspectionId: String? = null,
)

/**
 * The Problems view's View Options, as IntelliJ's `ProblemsViewState` with its defaults: the
 * severities whose problems are hidden (by `HighlightSeverity.myVal`), Sort By Severity / Name and
 * Group by Inspection. Kept in the workspace file as IntelliJ's `ProblemsViewState`
 * ([JetBrainsWorkspace.readProblemsOptions]).
 */
/**
 * The fix IntelliJ's hover popup offers under a problem (`HoverTooltip` from
 * `QuickDocHostModel.calcHoverTooltip`), e.g. text "Create local variable 'gre'"; [actionId] runs
 * it as a backend action.
 */
data class HoverFix(val text: String, val actionId: String)

data class ProblemsOptions(
  val hiddenSeverities: Set<Int> = emptySet(),
  val bySeverity: Boolean = true,
  val byName: Boolean = false,
  val groupByTool: Boolean = false,
  /** Show Preview: the selected problem's file beside the tree (`showPreview`, row 44 step D). */
  val showPreview: Boolean = false,
)

/**
 * One row of the Project Errors tab: the backend's `FileProblemDto` ([filePath] set, [line] and
 * [column] from 0) or `GenericProblemDto` ([filePath] null).
 */
@Serializable
data class ProjectProblem(
  val id: String,
  val text: String,
  val description: String?,
  val iconPath: String?,
  val filePath: String?,
  val line: Int,
  val column: Int,
)

/**
 * The Project Errors tab's rows, from `ProblemsViewApi.getProjectErrorsFlow(projectId)`: a stream
 * of lists of `ProblemEventDto`. Example event: `{"type":"….ProblemEventDto.Appeared",
 * "problemDto":{"type":"….FileProblemDto","id":"…","text":"Cannot resolve symbol 'Strin'",
 * "description":null,"icon":{…},"filePath":"/work/demo/src/Main.java","fileId":{…},"line":5,
 * "column":4}}`; `Disappeared` carries `problemId`. Called on the protocol thread.
 */
internal class ProjectErrors(
  private val rpc: FleetRpc,
  private val kernelProjectId: String,
  private val publish: (List<ProjectProblem>) -> Unit,
  private val log: (String) -> Unit,
) {
  private val problems = LinkedHashMap<String, ProjectProblem>()

  fun start() {
    rpc.subscribe(
      SERVICE,
      "getProjectErrorsFlow",
      buildJsonObject { put("projectId", buildJsonObject { put("id", kernelProjectId) }) },
    ) { element ->
      runCatching { applyProblemEvents(problems, element.jsonArray) }
        .onSuccess {
          log("Project errors: ${problems.size}")
          publish(problems.values.toList())
        }
        .onFailure { failure -> log("Problem events not read (${failure.message}): $element") }
    }
  }

  private companion object {
    const val SERVICE = "com.intellij.platform.problemsView.shared.ProblemsViewApi"
  }
}

/** Applies a list of `ProblemEventDto` (Appeared, Updated, Disappeared) to [problems], by id. */
internal fun applyProblemEvents(problems: MutableMap<String, ProjectProblem>, events: JsonArray) {
  for (event in events) {
    val fields = event.jsonObject
    val kind = requireNotNull(fields["type"]?.jsonPrimitive?.contentOrNull) { "no type" }
    if (kind.endsWith(".Disappeared")) {
      problems.remove(
        requireNotNull(fields["problemId"]?.jsonPrimitive?.contentOrNull) { "no problemId" },
      )
      continue
    }
    val problem = requireNotNull(fields["problemDto"] as? JsonObject) { "no problemDto in $kind" }
    val id = requireNotNull(problem["id"]?.jsonPrimitive?.contentOrNull) { "no id" }
    problems[id] =
      ProjectProblem(
        id = id,
        text = requireNotNull(problem["text"]?.jsonPrimitive?.contentOrNull) { "no text" },
        description =
          (problem["description"] as? kotlinx.serialization.json.JsonPrimitive)?.contentOrNull,
        iconPath = iconPath(problem["icon"]),
        filePath =
          (problem["filePath"] as? kotlinx.serialization.json.JsonPrimitive)?.contentOrNull,
        line = (problem["line"] as? kotlinx.serialization.json.JsonPrimitive)?.intOrNull ?: 0,
        column = (problem["column"] as? kotlinx.serialization.json.JsonPrimitive)?.intOrNull ?: 0,
      )
  }
}

object ProblemsView {
  /**
   * The lowest severity the File tab lists: `HighlightSeverity.TEXT_ATTRIBUTES.myVal + 1`, as
   * `ProblemsViewHighlightingFileRoot` passes to `ProblemsViewHighlightingWatcher` (INFORMATION is
   * 10 and TEXT ATTRIBUTES 11, so neither is listed).
   */
  const val FILE_LEVEL = 12

  /**
   * The counter's entries (`TrafficLightRenderer.getStatus`): one per severity that has
   * highlighters above `TEXT_ATTRIBUTES` (`incErrorCount`) in the document's project markup (not an
   * editor's own, e.g. `ELEMENT_UNDER_CARET`), most severe first, with the count and the severity's
   * count message, e.g. "2 errors" from `{0, choice, 1#{0} error|2#{0} errors}`.
   */
  // ponytail: no StatusItemMerger (IntelliJ can merge e.g. grammar and typo items into one);
  // add it when two items show where IntelliJ shows one.
  fun statusItems(
    highlights: List<Highlight>,
    severities: List<HighlightSeverity>,
  ): List<StatusItem> {
    val counts =
      highlights
        .ofKind(MarkKind.PROBLEM)
        // TrafficLightRenderer counts the document's project markup only, never an editor's own.
        .filterNot { it.editorMarkup }
        .mapNotNull { it.info }
        .filter { it.severity >= FILE_LEVEL }
        .groupingBy { it.severityId to it.severity }
        .eachCount()
    return counts.entries
      .sortedByDescending { it.key.second }
      .map { (severity, count) ->
        val known = severities.firstOrNull { it.id == severity.first }
        StatusItem(
          severity.first,
          severityIconPaths(severity.first, severity.second, severities),
          count,
          known?.countMessageTemplate?.let { countMessage(it, count) }
            ?: "$count ${known?.displayName ?: severity.first}",
        )
      }
  }

  /**
   * `HighlightSeverity.getCountMessage`: [template] filled in for [count], e.g. "2 errors" from
   * `{0, choice, 1#{0} error|2#{0} errors}` (`MessageFormat`'s choice: the last limit not above the
   * count). A template without a choice only gets `{0}` replaced.
   */
  fun countMessage(template: String, count: Int): String {
    // The closing brace is escaped: Android's ICU regex rejects a lone `}` (the JVM's takes it).
    val choice = Regex("""\{0,\s*choice,\s*(.*)\}""").find(template)
    val text =
      choice
        ?.groupValues
        ?.get(1)
        ?.split('|')
        ?.map { it.substringBefore('#').trim().toDouble() to it.substringAfter('#') }
        ?.lastOrNull { it.first <= count }
        ?.second
        ?.let { template.replace(choice.value, it) } ?: template
    return text.replace("{0}", count.toString())
  }

  /**
   * The text rows of the counter's hover popup (`TrafficLightPopup.updateContentPanel`): the status
   * title, then its details, or the items' count messages ("2 errors, 1 warning", with "found so
   * far" while the analysis runs). Empty rows are left out.
   */
  // ponytail: no pass progress bars (the client fills no passes from the backend's model), no
  // "Highlight:" level link and no ⋮ menu; see pending row 44.
  fun popupLines(items: List<StatusItem>, daemon: DaemonStatus): List<String> {
    val running = daemon.analysis == AnalysisState.RUNNING
    if (items.isNotEmpty()) {
      val counts = items.joinToString(", ") { it.countMessage }
      return listOfNotNull(
        IdeateBundle.message("problems.counter.performing.analysis").takeIf { running },
        if (running) IdeateBundle.message("problems.counter.found.so.far", counts) else counts,
      )
    }
    return when (daemon.analysis) {
      AnalysisState.OFF ->
        listOf(IdeateBundle.message("problems.counter.no.analysis"), daemon.reason)
      AnalysisState.PAUSED ->
        listOf(IdeateBundle.message("problems.counter.analysis.suspended"), daemon.reason)
      AnalysisState.FINISHED,
      AnalysisState.RUNNING -> listOf(IdeateBundle.message("problems.counter.no.problems"))
    }.filter { it.isNotEmpty() }
  }

  /**
   * The text the counter shows instead of an icon when there are no items
   * (`AnalyzerStatus.withTextStatus`), or null for the "no problems" tick.
   */
  fun textStatus(daemon: DaemonStatus): String? =
    when (daemon.analysis) {
      AnalysisState.FINISHED -> null
      AnalysisState.RUNNING -> IdeateBundle.message("problems.counter.analyzing")
      AnalysisState.PAUSED -> daemon.heavyProcess ?: IdeateBundle.message("problems.counter.paused")
      AnalysisState.OFF -> IdeateBundle.message("problems.counter.off")
    }

  /**
   * The backend's icon for the severity; when it sent none (or its list has not arrived),
   * IntelliJ's two usual ones: the error icon from ERROR (400) up, the warning icon below.
   */
  fun severityIconPaths(
    severityId: String,
    severity: Int,
    severities: List<HighlightSeverity>,
  ): List<String> =
    severities.firstOrNull { it.id == severityId }?.iconPaths?.takeIf { it.isNotEmpty() }
      ?: listOf(if (severity >= 400) "expui/status/error.svg" else "expui/status/warning.svg")

  /**
   * The offset of [line] and [column] (both from 0) in [text], e.g. line 5, column 4 of a build
   * error. A line past the end gives the text's end, a column past the line's end that line's end.
   */
  // A logical column, as OpenFileDescriptor opens it: a tab reaches the next tab stop, so in
  // "\tStrin" column 4 is `S`. ponytail: IndentGuides.TAB_SIZE (4), not the file type's setting.
  fun offsetAt(text: String, line: Int, column: Int, tabSize: Int = IndentGuides.TAB_SIZE): Int {
    var start = 0
    repeat(line) {
      val lineEnd = text.indexOf('\n', start)
      if (lineEnd < 0) return text.length
      start = lineEnd + 1
    }
    val end = text.indexOf('\n', start).let { if (it < 0) text.length else it }
    var offset = start
    var current = 0
    while (offset < end) {
      val next = if (text[offset] == '\t') (current / tabSize + 1) * tabSize else current + 1
      // EditorUtil.calcOffset: a column inside a tab is the tab's own offset.
      if (next > column) break
      current = next
      offset++
    }
    return offset
  }

  /**
   * The problems of [text]'s highlighters, in the File tab's order. A highlighter counts when
   * `ProblemsViewHighlightingWatcher.isValid` holds: it has a description and its severity is at
   * least [level].
   */
  fun highlightingProblems(
    text: String,
    highlights: List<Highlight>,
    level: Int = FILE_LEVEL,
  ): List<HighlightingProblem> =
    highlights
      .ofKind(MarkKind.PROBLEM)
      .mapNotNull { highlight ->
        if (!isProblem(highlight, text, level)) return@mapNotNull null
        val info = highlight.info ?: return@mapNotNull null
        val description = info.description ?: return@mapNotNull null
        val lineStart = text.lastIndexOf('\n', highlight.start - 1) + 1
        HighlightingProblem(
          highlightId = highlight.id,
          offset = highlight.start,
          line = text.count(0, lineStart),
          column = highlight.start - lineStart,
          text = problemText(description),
          description = description,
          severity = info.severity,
          severityId = info.severityId,
          hasQuickFixes = info.hasQuickFixes,
          // HighlightInfo.getInspectionToolId: the tool id when it is an inspection's short name
          // (`unused`); the backend sends an annotator's as `class com.….HighlightVisitorImpl`.
          inspectionId =
            info.inspectionId ?: info.toolId?.takeIf { id -> id.none { it == ' ' || it == '.' } },
        )
      }
      .sortedWith(ProblemsViewNodeComparator)

  /** `ProblemsViewHighlightingWatcher.isValid`. */
  private fun isProblem(highlight: Highlight, text: String, level: Int): Boolean {
    val info = highlight.info ?: return false
    return info.description != null && info.severity >= level && highlight.start in 0..text.length
  }

  /**
   * How many problems the File tab lists under [options]
   * (`ProblemsViewHighlightingFileRoot.getProblemCount`). It runs with every letter, so it doesn't
   * make the rows.
   */
  fun problemCount(text: String, highlights: List<Highlight>, options: ProblemsOptions): Int =
    highlights.ofKind(MarkKind.PROBLEM).count {
      isProblem(it, text, FILE_LEVEL) && it.info?.severity !in options.hiddenSeverities
    }

  /**
   * [problems] as the File tab lists them under [options], as `ProblemFilter` and
   * `ProblemsViewNodeComparator` do: hidden severities left out; by severity (high first) if on;
   * then by name and position, or position and name.
   */
  fun arrange(
    problems: List<HighlightingProblem>,
    options: ProblemsOptions,
  ): List<HighlightingProblem> {
    val position = compareBy<HighlightingProblem>({ it.line }, { it.column })
    val name = compareBy<HighlightingProblem, String>(String.CASE_INSENSITIVE_ORDER) { it.text }
    val rest = if (options.byName) name.then(position) else position.then(name)
    val order =
      if (options.bySeverity) compareByDescending<HighlightingProblem> { it.severity }.then(rest)
      else rest
    return problems.filter { it.severity !in options.hiddenSeverities }.sortedWith(order)
  }

  /**
   * The View Options' Show toggles, as `SeverityFiltersActionGroup`: the severities above
   * INFORMATION and below ERROR, highest first, split at GENERIC_SERVER_ERROR_OR_WARNING (100) into
   * those with their own toggle (e.g. Warning 300, Weak Warning 200) and the values "Show Other
   * Problems" covers.
   */
  fun severityFilters(
    severities: List<HighlightSeverity>,
  ): Pair<List<HighlightSeverity>, List<Int>> {
    val shown =
      severities
        .filter { it.id != "INFO" && it.value > INFORMATION && it.value < ERROR }
        .sortedByDescending { it.value }
    val (main, other) = shown.partition { it.value >= GENERIC_SERVER_ERROR_OR_WARNING }
    return main to other.map { it.value }
  }

  /** IntelliJ's `HighlightSeverity` values the filters are split by. */
  private const val INFORMATION = 10
  private const val GENERIC_SERVER_ERROR_OR_WARNING = 100
  private const val ERROR = 400

  /**
   * All problems at [offset], deduplicated by tooltip text, most severe first — as IntelliJ's
   * `DaemonTooltipRendererProvider` does (DaemonTooltipRendererProvider.java:38-83). Not the name
   * at the caret, whose tooltip is for the error stripe (`HighlightByOffsetProcessor`).
   */
  fun problemsAt(highlights: List<Highlight>, offset: Int): List<Highlight> {
    val tooltips = HashSet<String>()
    val infos: MutableList<Highlight> = mutableListOf()
    for (highlight in highlights.touching(offset, offset)) {
      val info = highlight.info
      val tooltip = info?.toolTip ?: info?.description
      if (
        offset >= highlight.start &&
          offset < highlight.end &&
          tooltip != null &&
          info?.severityId != "ELEMENT_UNDER_CARET" &&
          tooltips.add(tooltip)
      ) {
        infos.add(highlight)
      }
    }
    infos.sortWith(
      compareBy<Highlight> { requireNotNull(it.info).severity }
        .reversed()
        .thenBy { requireNotNull(it.info).toolTip ?: it.info.description },
    )
    return infos
  }

  /**
   * `HighlightingProblem.getText`: the description, cut at its first line break with "…" unless it
   * is HTML.
   */
  fun problemText(description: String): String {
    val lineBreak = description.indexOfFirst { it == '\n' || it == '\r' }
    return if (lineBreak < 0 || description.startsWith("<html>", ignoreCase = true)) description
    else description.substring(0, lineBreak) + "…"
  }

  /**
   * `ProblemsViewNodeComparator` with "sort by severity" on (the default): severity high to low,
   * then line, column, text.
   */
  val ProblemsViewNodeComparator: Comparator<HighlightingProblem> =
    compareByDescending<HighlightingProblem> { it.severity }
      .thenBy { it.line }
      .thenBy { it.column }
      .thenComparator { first, second -> naturalCompare(first.text, second.text) }

  private fun String.count(from: Int, until: Int): Int {
    var lines = 0
    for (index in from until until) if (this[index] == '\n') lines++
    return lines
  }
}
