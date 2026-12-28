package io.github.safeuq.ideate.client.session

import com.intellij.diff.comparison.ByLineRt
import com.intellij.diff.comparison.CancellationChecker
import com.intellij.diff.comparison.ComparisonPolicy
import com.intellij.diff.comparison.DiffTooBigException
import com.jetbrains.rd.ide.model.RdDocumentVersion
import io.github.safeuq.ideate.client.IdeateBundle
import io.github.safeuq.ideate.client.ui.MenuEntry
import io.github.safeuq.ideate.client.ui.MenuItem
import io.github.safeuq.ideate.client.ui.MenuSeparator
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.boolean
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put

/**
 * A line breakpoint as the debugger API describes it (`XBreakpointDto` and its
 * `XBreakpointDtoState.lineBreakpointInfo`). [id] is the `XBreakpointId` JSON, e.g.
 * `{"uid":"k3n4…"}`; [path] the file's path from `fileUrl` (`file:///p/src/Main.java` →
 * `/p/src/Main.java`); [line] 0-based.
 */
data class LineBreakpoint(
  val id: JsonElement,
  val path: String,
  val line: Int,
  val enabled: Boolean,
  val temporary: Boolean,
  /** The custom presentation's icon (e.g. valid / invalid once a session checked it), if any. */
  val customIcon: String? = null,
  /** The debug session's own icon for it, e.g. the check mark of one the program has accepted. */
  val sessionIcon: String? = null,
  /** The debug session's breakpoints are muted ([Breakpoints.inSession]). */
  val muted: Boolean = false,
  /**
   * The editor balloon's title (`getBreakpointNameLabel`, editor balloon), e.g. `Line breakpoint`.
   */
  val generalDescription: String = "",
  /** `SuspendPolicy`: `ALL`, `THREAD` or `NONE`. */
  val suspendPolicy: String = "ALL",
  val conditionEnabled: Boolean = true,
  /**
   * `XExpressionDto` JSON, e.g. `{"expression":"i >
   * 1","language":{…},"customInfo":null,"mode":"EXPRESSION"}`.
   */
  val condition: JsonObject? = null,
  val logMessage: Boolean = false,
  val logStack: Boolean = false,
  val logExpressionEnabled: Boolean = true,
  /** `XExpressionDto` JSON, as [condition]. */
  val logExpression: JsonObject? = null,
  /** `XBreakpointDto.typeId` JSON, e.g. `{"id":"java-line"}`. */
  val typeId: String = "",
  /** `XLineBreakpointInfo.placement`: `ON_LINE`, or `INTER_LINE` (drawn above its line). */
  val placement: String = "ON_LINE",
  /** `highlightingRange` is null: the breakpoint covers its whole line, not a lambda in it. */
  val fullLine: Boolean = true,
  /** The type's `lineTypeInfo.supportsInterLinePlacement`, from `getBreakpointTypeList`. */
  val supportsInterLinePlacement: Boolean = false,
)

/**
 * The breakpoint editor balloon's fields, as XLightBreakpointPropertiesPanel shows them. [suspend]
 * off is `SuspendPolicy.NONE`; on, [suspendThread] picks `THREAD` over `ALL`.
 */
data class BreakpointSettings(
  val enabled: Boolean,
  val suspend: Boolean,
  val suspendThread: Boolean,
  val conditionEnabled: Boolean,
  val condition: String,
  val logMessage: Boolean,
  val logStack: Boolean,
  val logExpressionEnabled: Boolean,
  val logExpression: String,
  val temporary: Boolean,
  /** The condition's backend document editor (its `embeddedEditors` key); null: a plain field. */
  val conditionEditor: String? = null,
  /** The same for the log expression. */
  val logExpressionEditor: String? = null,
)

/** The line-number menu's three add rows (AddLineBreakpointAction and its subclasses). */
enum class BreakpointAdd {
  PLAIN,
  /** WithCondition: the balloon opens on the new breakpoint. */
  CONDITIONAL,
  /** WithLogging: the balloon opens with [Breakpoints.withLogging] applied. */
  LOGGING,
}

/**
 * The open breakpoint editor balloon: the breakpoint's key in [SessionState.breakpoints] (it may
 * arrive after the request, from the backend's `BreakpointAdded` event) and whether it was opened
 * by Add Logging Breakpoint.
 */
data class BreakpointEditorRequest(val key: String, val logging: Boolean = false)

/** One `XBreakpointApi` setter call: its [method] and the value after the id and request id. */
data class BreakpointChange(val method: String, val value: JsonElement)

/** Where in the gutter a click landed, for [Breakpoints.click]. */
enum class GutterArea {
  LINE_NUMBERS,
  /** The icons area (line markers) off any icon. */
  ICONS,
  /** Anything else: an icon, the folding column, annotations, change markers, the text. */
  OTHER,
}

/**
 * A line's breakpoint types for the hover ghost: whether it has any (`getBreakpointsInfo`), and
 * whether one of them may sit between lines (`supportsInterLinePlacement`), as
 * XDebuggerLineChangeHandler.getBreakpointTypeSuggestion.
 */
data class LineBreakpointTypes(val any: Boolean, val interLine: Boolean)

/**
 * The pointer's place in the line numbers, the platform's `BreakpointArea`: a line, or between it
 * and the line above ([betweenLines], `BreakpointArea.InterLine`).
 */
data class BreakpointSpot(val line: Int, val betweenLines: Boolean)

/**
 * The gap between [rowBelow] and the row above it opened by [shift] px
 * (`InterLineShiftAnimationImpl.ShiftState`): [forRow] is `getShiftForVisualLine`, the row above
 * up, [rowBelow] down, the rest unmoved.
 */
data class InterLineShift(val rowBelow: Int, val shift: Float) {
  fun forRow(row: Int): Float =
    when (row) {
      rowBelow - 1 -> -shift
      rowBelow -> shift
      else -> 0f
    }
}

/** BreakpointPromoterEditorListener.BreakpointHoverType: which ghost the hover shows. */
enum class BreakpointHoverType {
  /** The line type's icon on the line, "Add Breakpoint". */
  ON_LINE_ONLY,
  /** Shift without Alt off an inter-line spot: the no-suspend icon on the line. */
  ON_LINE_AS_FALLBACK,
  /** The small no-suspend icon between the lines, "Add Logpoint". */
  INTER_LINE_ONLY,
}

/** What a gutter click does to breakpoints. */
sealed interface BreakpointClick {
  /**
   * Ask the backend to toggle a breakpoint on this 0-based line (`toggleLineBreakpoint`); [add]
   * other than [BreakpointAdd.PLAIN] then opens the editor balloon on it.
   */
  data class Install(
    val line: Int,
    val add: BreakpointAdd = BreakpointAdd.PLAIN,
    /**
     * Between the lines (`XLineBreakpointVerticalPlacement.INTER_LINE`): a logging breakpoint above
     * [line] when one of its types may sit there, else on the line
     * (XToggleLineBreakpointActionHandler.getLineBreakpointToggleMode).
     */
    val interLine: Boolean = false,
    /**
     * Whether a line whose types can't sit between the lines gets one on the line instead
     * (`getActualPlacement`'s `allowOnLineFallback`: a gutter click yes, Add Logpoint no).
     */
    val onLineFallback: Boolean = true,
    /**
     * The log expression's text, Add Logpoint's selected text (`logExpression ?: selectedText`).
     */
    val logExpression: String? = null,
    /** Removed once it was hit: an Alt-click, or Temporary Line Breakpoint. */
    val temporary: Boolean = false,
  ) : BreakpointClick

  /** Remove this breakpoint (`removeBreakpoint`), as a click on a breakpoint does. */
  data class Remove(val breakpoint: LineBreakpoint) : BreakpointClick

  data object None : BreakpointClick
}

object Breakpoints {
  /**
   * The breakpoint rows on top of the line-number menu, JetBrains Client's frontend group
   * `XDebugger.Hover.Breakpoint.Context.Menu`, or none. [info] is the backend's
   * `getBreakpointsInfo` answer for [line]; the rows show only on the line numbers of a line with a
   * breakpoint type. [addBreakpoint] adds one on [line].
   */
  fun lineNumberMenuRows(
    area: GutterArea,
    line: Int,
    info: JsonElement?,
    addBreakpoint: (BreakpointAdd) -> Unit,
  ): List<MenuEntry> {
    if (area != GutterArea.LINE_NUMBERS || line < 0 || !takesBreakpoint(info)) return emptyList()
    return listOf(
      MenuItem(IdeateBundle.message("breakpoint.add")) { addBreakpoint(BreakpointAdd.PLAIN) },
      MenuItem(IdeateBundle.message("breakpoint.add.conditional")) {
        addBreakpoint(BreakpointAdd.CONDITIONAL)
      },
      MenuItem(IdeateBundle.message("breakpoint.add.logging")) {
        addBreakpoint(BreakpointAdd.LOGGING)
      },
      MenuSeparator,
    )
  }

  private const val ICONS = "expui/breakpoints"

  /**
   * The inter-line ghost: `AllIcons.Debugger.Db_no_suspend_breakpoint` at [INTER_LINE_ICON_SCALE]
   * (XLogpointInterLineConfigurationProvider.createConfiguration: `IconUtil.scale(icon, gutter,
   * 0.75f)`); the Shift fallback shows it at full size.
   */
  const val NO_SUSPEND_ICON = "$ICONS/breakpointUnsuspendent.svg"
  const val INTER_LINE_ICON_SCALE = 0.75f

  /**
   * The pointer's [BreakpointSpot] in the line numbers, or null, as
   * `EditorUtil.yToLogicalLineWithInterLineDetection` then `BreakpointArea.from`, with
   * XLogpointInterLineConfigurationProvider's hit area MEDIUM (registry
   * `xdebugger.logpoints.suggestion.area` default). [y] is from the top of [line]'s text (negative
   * over a block inlay above it), all in px. [extraSpaceBelow] is the block inlays' height above
   * the line under `y + lineHeight`. [interLineAvailable] is the provider's `availableFor`: no
   * inter-line breakpoint at that line yet. [onlyShift] is Shift and no other modifier;
   * [onLineModifier] is ⌘ on macOS, Ctrl elsewhere.
   *
   * Example at line height 22 and ascent 16: the inter-line band is `(22 − 16) / 2` = 3 px at the
   * top and the bottom of a line; y = 1 on line 4 gives (4, between), y = 20 gives (5, between).
   */
  fun spotAt(
    y: Float,
    line: Int,
    lineCount: Int,
    lineHeight: Float,
    ascent: Float,
    extraSpaceBelow: Float,
    onlyShift: Boolean,
    onLineModifier: Boolean,
    interLineAvailable: (Int) -> Boolean,
  ): BreakpointSpot? {
    if (line < 0) return null
    val hitAbove = y < lineHeight / 2
    val nextLine = line + if (hitAbove) 0 else 1
    val configurationLine = if (!hitAbove && nextLine >= lineCount) line else nextLine
    if (!interLineAvailable(configurationLine)) {
      // No inter-line configuration: the standard logic.
      return if (y < 0 || y >= lineHeight) null else BreakpointSpot(line, false)
    }
    val shift = interLineShift(lineHeight, ascent, extraSpaceBelow)
    val padding = minOf(shift, lineHeight / 4)
    val onLine = y >= padding && y <= lineHeight - padding
    // BreakpointArea.from: ⌘/Ctrl wins over Shift.
    if (onLineModifier || !onlyShift && onLine) return BreakpointSpot(line, false)
    if ((onlyShift || hitAbove) && line > 0) return BreakpointSpot(line, true)
    // Below the line (or Shift on line 0's top half); line 0's top edge without Shift is nothing.
    if (!onlyShift && hitAbove || nextLine >= lineCount) return null
    return BreakpointSpot(nextLine, true)
  }

  /**
   * How far (px) the two line numbers move apart while the pointer is between the lines
   * (`EditorUtil.calculateInterLineShift`): half the room under the ascent, none when [extraSpace]
   * (block inlays above the lower line) already gives 1.5 lines. Line height 22, ascent 16 → 3.
   */
  fun interLineShift(lineHeight: Float, ascent: Float, extraSpace: Float): Float =
    if (extraSpace >= lineHeight * 1.5f) 0f else (lineHeight - ascent) / 2

  /**
   * Add Logpoint at the caret's [line] (ToggleLogpointAction: XToggleLineBreakpointActionHandler
   * with INTER_LINE, from the keyboard): removes the logpoint above the line if there is one
   * (`findBreakpointAtLine(…, INTER_LINE)`), else adds one, logging [selectedText] if any, with no
   * fallback onto the line. [breakpoints] are the file's.
   */
  fun addLogpoint(
    line: Int,
    breakpoints: Collection<LineBreakpoint>,
    selectedText: String?,
  ): BreakpointClick =
    logpointAt(line, breakpoints)?.let { BreakpointClick.Remove(it) }
      ?: BreakpointClick.Install(
        line,
        interLine = true,
        onLineFallback = false,
        logExpression = selectedText?.takeIf { it.isNotEmpty() },
      )

  /**
   * The breakpoint on [line] itself, not the logpoint above it (`findBreakpointAtLine(ON_LINE)`).
   */
  fun onLineAt(line: Int, breakpoints: Collection<LineBreakpoint>): LineBreakpoint? =
    breakpoints.firstOrNull {
      it.line == line && it.placement != "INTER_LINE"
    }

  /** Whether a line with one of [file]'s carets has a breakpoint, of all the project's. */
  fun isAtCaret(file: EditorFile, breakpoints: Collection<LineBreakpoint>): Boolean {
    // Asked at every change of the state: lines are counted only in a file with breakpoints.
    val inFile = breakpoints.filter { it.path == file.path }
    return inFile.isNotEmpty() &&
      file.carets.any { caret ->
        onLineAt(file.text.take(caret.offset).count { it == '\n' }, inFile) != null
      }
  }

  /**
   * The inter-line breakpoint above [line], Edit Logpoint's target
   * (XDebuggerEditLogpointActionHandler: `findSelectedBreakpoint(…, INTER_LINE)`).
   */
  fun logpointAt(line: Int, breakpoints: Collection<LineBreakpoint>): LineBreakpoint? =
    breakpoints.firstOrNull {
      it.line == line && it.placement == "INTER_LINE"
    }

  /** BreakpointPromoterEditorListener.getBreakpointHoverType. */
  fun hoverType(
    betweenLines: Boolean,
    useInterLinePlacement: Boolean,
    shift: Boolean,
    alt: Boolean,
  ): BreakpointHoverType =
    when {
      betweenLines && useInterLinePlacement -> BreakpointHoverType.INTER_LINE_ONLY
      shift && !alt -> BreakpointHoverType.ON_LINE_AS_FALLBACK
      else -> BreakpointHoverType.ON_LINE_ONLY
    }

  /**
   * [info]'s (a `getBreakpointsInfo` answer for one line) [LineBreakpointTypes]. Its types and
   * [interLineTypes] are both `XBreakpointTypeId` JSON text, e.g. `{"id":"java-line"}`.
   */
  fun lineTypes(info: JsonElement?, interLineTypes: Set<String>): LineBreakpointTypes {
    val types =
      (((info as? JsonArray)?.firstOrNull() as? JsonObject)?.get("availableTypes") as? JsonArray)
        .orEmpty()
    return LineBreakpointTypes(
      types.isNotEmpty(),
      types.any { it.toString() in interLineTypes },
    )
  }

  /**
   * The hover ghost's icon: the line type's `enabledIcon`, `AllIcons.Debugger.Db_set_breakpoint`
   * for the platform's line types (BreakpointPromoterEditorListener's ON_LINE_ONLY).
   */
  const val HOVER_ICON = "$ICONS/breakpoint.svg"

  /**
   * `DefaultRunToCursorService.canRunToCursor`: whether a `getBreakpointsInfo` answer for one line
   * has a type of [types] with the icon of a plain line breakpoint. A line that only takes e.g. a
   * method breakpoint has none.
   */
  fun canRunTo(info: JsonElement?, types: List<BreakpointType>): Boolean {
    val lineTypes = types.filter { it.enabledIcon == HOVER_ICON }.map { it.id }.toSet()
    val available =
      ((info as? JsonArray)?.firstOrNull() as? JsonObject)?.get("availableTypes") as? JsonArray
    return available.orEmpty().any { it.toString() in lineTypes }
  }

  /**
   * Whether a `getBreakpointsInfo` answer for one line has a breakpoint type, as
   * XDebuggerLineChangeHandler.getBreakpointTypeSuggestion's `types.firstOrNull()`.
   */
  fun takesBreakpoint(info: JsonElement?): Boolean {
    val types = ((info as? JsonArray)?.firstOrNull() as? JsonObject)?.get("availableTypes")
    return !(types as? JsonArray).isNullOrEmpty()
  }

  /**
   * The gutter area under [x] (px), off any icon: line numbers from [numbersLeft] (right of the
   * annotation columns, EditorGutterComponentImpl's ANNOTATIONS_AREA) to [lineNumbersRight], the
   * icons area from [iconsLeft] to [iconsRight], anything else (annotations too)
   * [GutterArea.OTHER].
   */
  fun areaAt(
    x: Float,
    numbersLeft: Float,
    lineNumbersRight: Float,
    iconsLeft: Float,
    iconsRight: Float,
  ): GutterArea =
    when {
      x >= numbersLeft && x < lineNumbersRight -> GutterArea.LINE_NUMBERS
      x >= iconsLeft && x < iconsRight -> GutterArea.ICONS
      else -> GutterArea.OTHER
    }

  /**
   * A click in the gutter, as FrontendXLineBreakpointVisualizationManager's mouse listener in the
   * new UI with breakpoints over the line numbers (the default): a left click on a line number or
   * on the icons area off an icon toggles the line's breakpoint; anything else does nothing here.
   * With a breakpoint on the line the click removes it (XBreakpointUIUtil.selectBreakpointVariant
   * WithPopup: `findBreakpointAtLine` → `removeBreakpointIfPossible`), else the backend installs
   * one. [betweenLines], [shift] and [alt] as XToggleLineBreakpointActionHandler reads them.
   */
  fun click(
    area: GutterArea,
    line: Int,
    existing: LineBreakpoint?,
    betweenLines: Boolean = false,
    shift: Boolean = false,
    alt: Boolean = false,
  ): BreakpointClick =
    when {
      area == GutterArea.OTHER || line < 0 -> BreakpointClick.None
      // XToggleLineBreakpointActionHandler: between the lines, a logging breakpoint and no popup.
      betweenLines -> BreakpointClick.Install(line, interLine = true, temporary = alt)
      // Shift-click: never removes (`canRemove`).
      existing != null -> if (shift) BreakpointClick.None else BreakpointClick.Remove(existing)
      // Shift without Alt: a logging breakpoint with its editor (explicitLoggingRequested).
      shift && !alt -> BreakpointClick.Install(line, BreakpointAdd.LOGGING)
      else -> BreakpointClick.Install(line, temporary = alt)
    }

  /**
   * A breakpoint from `XBreakpointDtoState` JSON; null for one that is not a line breakpoint (no
   * `lineBreakpointInfo`).
   */
  fun fromState(
    id: JsonElement,
    state: JsonObject,
    customIcon: String?,
    typeId: String = "",
    interLineTypes: Set<String> = emptySet(),
  ): LineBreakpoint? =
    if (state["lineBreakpointInfo"] is JsonObject)
      fields(id, state, customIcon, typeId, interLineTypes)
    else null

  /** [fromState] for a breakpoint of any type: without a line its path is empty, its line -1. */
  internal fun fields(
    id: JsonElement,
    state: JsonObject,
    customIcon: String?,
    typeId: String,
    interLineTypes: Set<String> = emptySet(),
  ): LineBreakpoint {
    val info = state["lineBreakpointInfo"] as? JsonObject
    return LineBreakpoint(
      id = id,
      path = info?.getValue("fileUrl")?.jsonPrimitive?.content?.removePrefix("file://").orEmpty(),
      line = info?.getValue("line")?.jsonPrimitive?.int ?: -1,
      enabled = state.getValue("enabled").jsonPrimitive.boolean,
      temporary = state.getValue("isTemporary").jsonPrimitive.boolean,
      customIcon = customIcon,
      generalDescription = state["generalDescription"]?.jsonPrimitive?.content.orEmpty(),
      suspendPolicy = state["suspendPolicy"]?.jsonPrimitive?.content ?: "ALL",
      conditionEnabled = state["isConditionEnabled"]?.jsonPrimitive?.boolean ?: true,
      condition = state["conditionExpression"] as? JsonObject,
      logMessage = state["logMessage"]?.jsonPrimitive?.boolean ?: false,
      logStack = state["logStack"]?.jsonPrimitive?.boolean ?: false,
      logExpressionEnabled = state["isLogExpressionEnabled"]?.jsonPrimitive?.boolean ?: true,
      logExpression = state["logExpression"] as? JsonObject,
      typeId = typeId,
      placement = info?.get("placement")?.jsonPrimitive?.content ?: "ON_LINE",
      fullLine = info?.get("highlightingRange").let { it == null || it is JsonNull },
      supportsInterLinePlacement = typeId in interLineTypes,
    )
  }

  /**
   * The type ids (`XBreakpointTypeId` JSON) whose `lineTypeInfo.supportsInterLinePlacement` is
   * true, from `XBreakpointTypeApi.getBreakpointTypeList`'s `XBreakpointTypeList`.
   */
  fun interLineTypes(typeList: JsonElement): Set<String> =
    typeList.jsonObject
      .getValue("breakpointTypes")
      .jsonArray
      .filter {
        val info = it.jsonObject["lineTypeInfo"] as? JsonObject
        info?.get("supportsInterLinePlacement")?.jsonPrimitive?.boolean == true
      }
      .map { it.jsonObject.getValue("id").toString() }
      .toSet()

  /**
   * Whether [breakpoint] shows as a logpoint, JetBrains Client's `XLogpointUtilsKt.canBeLogpoint`
   * (module `intellij.debugger.logpoints.frontend`): its type may sit between lines, and
   * `hasLogpointTraits` (no suspend, logging on, not temporary) and `isSurelyFullLine`.
   */
  fun canBeLogpoint(breakpoint: LineBreakpoint): Boolean =
    breakpoint.supportsInterLinePlacement &&
      breakpoint.suspendPolicy == "NONE" &&
      breakpoint.logExpressionEnabled &&
      !breakpoint.temporary &&
      breakpoint.fullLine

  /**
   * `XLogpointPromptObserver.shouldShowPrompt(initial)`: [breakpoint] can be a logpoint and no
   * other box shows at its place ([boxAtSamePosition], `XLogpointInterLineBreakpoints
   * .hasLogpointAtSamePosition`). After a change ([initial] false), a breakpoint that does not
   * suspend and has no log expression yet gets none, so unchecking Suspend opens no box.
   */
  fun shouldShowPrompt(
    breakpoint: LineBreakpoint,
    initial: Boolean,
    boxAtSamePosition: Boolean,
  ): Boolean {
    if (!initial && breakpoint.suspendPolicy == "NONE" && breakpoint.logExpression.text().isBlank())
      return false
    return canBeLogpoint(breakpoint) && !boxAtSamePosition
  }

  /**
   * The breakpoints (keys) whose logpoint box shows, after [breakpoints] changed, as each
   * breakpoint's `XLogpointPromptObserver`: at start ([initial], a breakpoint first seen)
   * `shouldShowPrompt(true)`; on `breakpointChanged` a box opens when `shouldShowPrompt(false)`,
   * and an open one closes once the breakpoint can no longer be a logpoint. Removed ones drop out.
   */
  fun logpointBoxes(
    open: Set<String>,
    breakpoints: Map<String, LineBreakpoint>,
    initial: Set<String>,
  ): Set<String> {
    val boxes = open.filterTo(mutableSetOf()) { it in breakpoints }
    breakpoints.forEach { (key, breakpoint) ->
      val boxAtSamePosition = boxes.any { other ->
        other != key &&
          breakpoints.getValue(other).let {
            it.path == breakpoint.path && it.line == breakpoint.line
          }
      }
      when {
        shouldShowPrompt(breakpoint, key in initial, boxAtSamePosition) -> boxes += key
        key in boxes && !canBeLogpoint(breakpoint) -> boxes -= key
      }
    }
    return boxes
  }

  /**
   * The `setPlacement` calls for boxes going from [before] to [after]: `ensureLogpointPlacement`
   * moves a breakpoint whose box shows between the lines (`INTER_LINE`), and `hidePrompt` moves it
   * back onto its line (`ON_LINE`). A removed breakpoint sends nothing.
   */
  fun placementChanges(
    before: Set<String>,
    after: Set<String>,
    breakpoints: Map<String, LineBreakpoint>,
  ): List<Pair<LineBreakpoint, String>> =
    (after - before).mapNotNull { key ->
      breakpoints[key]?.takeIf { it.placement == "ON_LINE" }?.let { it to "INTER_LINE" }
    } +
      (before - after).mapNotNull { key ->
        breakpoints[key]?.takeIf { it.placement == "INTER_LINE" }?.let { it to "ON_LINE" }
      }

  /**
   * What the box sends for [text] (`XLogpointEditor.saveExpression`): the expression, blank as
   * `XExpressionImpl.EMPTY_EXPRESSION`, then `setLogExpressionEnabled(true)` if logging it was off.
   * [documentExpression] is the box document's latest `expressionFlow` value (issue 444): sent as
   * it is when its text is [text], as JetBrains Client sends its editor's expression.
   */
  fun logpointExpressionChanges(
    breakpoint: LineBreakpoint,
    text: String,
    documentExpression: JsonObject? = null,
  ): List<BreakpointChange> =
    listOfNotNull(
      BreakpointChange(
        "setLogExpressionObject",
        if (!text.isBlank() && documentExpression?.text() == text) documentExpression
        else if (text.isBlank())
          buildJsonObject {
            put("expression", "")
            put("language", JsonNull)
            put("customInfo", JsonNull)
            put("mode", "EXPRESSION")
          }
        else expressionDto(text, breakpoint.logExpression),
      ),
      BreakpointChange("setLogExpressionEnabled", JsonPrimitive(true)).takeIf {
        !breakpoint.logExpressionEnabled
      },
    )

  private fun JsonObject?.text() = this?.get("expression")?.jsonPrimitive?.content.orEmpty()

  /**
   * The balloon's fields for [breakpoint], as the panels' loadProperties: a breakpoint that does
   * not suspend shows Suspend off with the default policy (All) picked, and with no expression the
   * checkbox is a label, counted as on.
   */
  fun settingsOf(breakpoint: LineBreakpoint) =
    BreakpointSettings(
      enabled = breakpoint.enabled,
      suspend = breakpoint.suspendPolicy != "NONE",
      suspendThread = breakpoint.suspendPolicy == "THREAD",
      conditionEnabled = breakpoint.condition == null || breakpoint.conditionEnabled,
      condition = breakpoint.condition.text(),
      logMessage = breakpoint.logMessage,
      logStack = breakpoint.logStack,
      logExpressionEnabled = breakpoint.logExpression == null || breakpoint.logExpressionEnabled,
      logExpression = breakpoint.logExpression.text(),
      temporary = breakpoint.temporary,
    )

  /** Add Logging Breakpoint without a selection: no suspend, log the "Breakpoint hit" message. */
  fun withLogging(settings: BreakpointSettings) = settings.copy(suspend = false, logMessage = true)

  /**
   * `XExpressionDto` JSON for [text], keeping [previous]'s language, custom info and mode; null for
   * blank text (DebuggerUIUtil.isEmptyExpression).
   */
  fun expressionDto(text: String, previous: JsonObject?): JsonElement =
    if (text.isBlank()) JsonNull
    else
      buildJsonObject {
        put("expression", text)
        put("language", previous?.get("language") ?: JsonNull)
        put("customInfo", previous?.get("customInfo") ?: JsonNull)
        put("mode", previous?.get("mode") ?: JsonPrimitive("EXPRESSION"))
      }

  /**
   * What a balloon field saves for [text]: [previous] if the text is unchanged, else [document]'s
   * expression if it has caught up with the text, else one made of the text.
   */
  private fun expressionOf(
    text: String,
    previous: JsonObject?,
    document: JsonObject?,
  ): JsonElement =
    when {
      text.isBlank() -> JsonNull
      previous != null && previous.text() == text -> previous
      document != null && document.text() == text -> document
      else -> expressionDto(text, previous ?: document)
    }

  /**
   * The setters closing the balloon sends, in the panels' saveProperties order, each only when its
   * value differs from [breakpoint] (FrontendXBreakpointProxy skips unchanged ones). A blank
   * expression goes as null with its flag on. [conditionDocument] and [logExpressionDocument] are
   * the fields' documents' latest `expressionFlow` values, sent as they are when their text is the
   * field's (`XDebuggerExpressionComboBox.getExpression`).
   */
  fun changes(
    breakpoint: LineBreakpoint,
    settings: BreakpointSettings,
    conditionDocument: JsonObject? = null,
    logExpressionDocument: JsonObject? = null,
  ): List<BreakpointChange> {
    val condition = expressionOf(settings.condition, breakpoint.condition, conditionDocument)
    val logExpression =
      expressionOf(settings.logExpression, breakpoint.logExpression, logExpressionDocument)
    val policy =
      when {
        !settings.suspend -> "NONE"
        settings.suspendThread -> "THREAD"
        else -> "ALL"
      }
    val all =
      listOf(
        Triple("setSuspendPolicy", JsonPrimitive(policy), JsonPrimitive(breakpoint.suspendPolicy)),
        Triple(
          "setLogMessage",
          JsonPrimitive(settings.logMessage),
          JsonPrimitive(breakpoint.logMessage),
        ),
        Triple("setLogStack", JsonPrimitive(settings.logStack), JsonPrimitive(breakpoint.logStack)),
        Triple(
          "setTemporary",
          JsonPrimitive(settings.temporary),
          JsonPrimitive(breakpoint.temporary),
        ),
        Triple(
          "setLogExpressionEnabled",
          JsonPrimitive(logExpression == JsonNull || settings.logExpressionEnabled),
          JsonPrimitive(breakpoint.logExpressionEnabled),
        ),
        Triple("setLogExpressionObject", logExpression, breakpoint.logExpression ?: JsonNull),
        Triple(
          "setConditionEnabled",
          JsonPrimitive(condition == JsonNull || settings.conditionEnabled),
          JsonPrimitive(breakpoint.conditionEnabled),
        ),
        Triple("setConditionExpression", condition, breakpoint.condition ?: JsonNull),
        Triple("setEnabled", JsonPrimitive(settings.enabled), JsonPrimitive(breakpoint.enabled)),
      )
    return all.filter { it.second != it.third }.map { BreakpointChange(it.first, it.second) }
  }

  /**
   * [breakpoints] after a state of [key] arrived: [breakpoint] replaces it, null (no longer a line
   * breakpoint) drops it, and a key that is no longer there (removed) stays out.
   */
  fun withState(
    breakpoints: Map<String, LineBreakpoint>,
    key: String,
    breakpoint: LineBreakpoint?,
  ): Map<String, LineBreakpoint> =
    when {
      key !in breakpoints -> breakpoints
      breakpoint == null -> breakpoints - key
      else -> breakpoints + (key to breakpoint)
    }

  /**
   * The new line of each of [breakpoints] after [edits] made [newText] of [oldText]; null: it goes.
   * That is one whose code was deleted, and the second of two that are on one line now
   * (FrontendXLineBreakpointVisualizationManager.cleanUpBreakpoints).
   */
  fun moved(
    breakpoints: Map<String, LineBreakpoint>,
    oldText: String,
    newText: String,
    edits: List<EditSession.TextEdit>,
  ): Map<String, Int?> {
    val lines = mutableMapOf<String, Int?>()
    val lineStarts = LineStarts(oldText)
    val taken = mutableSetOf<Any>()
    // A diff only when an edit asks for it, and once for all.
    val throughDiff by lazy { linesThroughDiff(oldText, newText) }
    fun place(breakpoint: LineBreakpoint, line: Int): Any =
      Triple(breakpoint.typeId, line, breakpoint.placement)
    for ((key, breakpoint) in breakpoints) {
      val line =
        movedLine(breakpoint.line, oldText, newText, edits, lineStarts) { throughDiff?.invoke(it) }
      if (line != null) {
        // One of a lambda in the line may share it with others.
        lines[key] = line.takeIf { taken.add(place(breakpoint, line)) || !breakpoint.fullLine }
      }
    }
    // One between two lines takes the next line's place (createInterLineSaveCandidate).
    // shortcut: without asking whether the type can be there (`canPutAt`), which only a line
    // without code refuses; the backend shows it as invalid in a debug session.
    val lineCount = newText.count { it == '\n' } + 1
    for ((key, breakpoint) in breakpoints) if (key !in lines) {
      lines[key] =
        breakpoint.line.takeIf {
          breakpoint.placement == "INTER_LINE" && it < lineCount && taken.add(place(breakpoint, it))
        }
    }
    return lines
  }

  /**
   * The new line of an inline watch at [line] after [edits] made [newText] of [oldText]: a point at
   * the line's end (`InlineWatch.setMarker`), so a line break typed there leaves it where it is.
   * null: it was deleted.
   */
  fun movedLineEnd(
    line: Int,
    oldText: String,
    newText: String,
    edits: List<EditSession.TextEdit>,
  ): Int? = movedPoint(line, oldText, newText, edits) { (_, end) -> end }

  /**
   * As [movedLineEnd], for the execution line: a point at the line's first character that is no
   * space (`MarkupModelImpl.addLineHighlighter`).
   */
  fun movedLineStart(
    line: Int,
    oldText: String,
    newText: String,
    edits: List<EditSession.TextEdit>,
  ): Int? = movedPoint(line, oldText, newText, edits) { (start, _) -> start }

  private fun movedPoint(
    line: Int,
    oldText: String,
    newText: String,
    edits: List<EditSession.TextEdit>,
    pointIn: (Pair<Int, Int>) -> Int,
  ): Int? {
    // The text isn't there yet: nothing has moved.
    var offset = LineStarts(oldText).code(line, oldText)?.let(pointIn) ?: return line
    for (edit in edits) {
      val editEnd = edit.offset + edit.removedLength
      if (replacesMost(edit, edit.offset < offset && offset < editEnd, newText))
        linesThroughDiff(oldText, newText)?.let {
          return it(line)
        }
      // RangeMarkerImpl.processIfOnePoint.
      if (edit.offset < offset && offset < editEnd) return null
      if (offset > editEnd || (offset == editEnd && edit.removedLength > 0))
        offset += edit.insertedLength - edit.removedLength
    }
    return newText.substring(0, offset.coerceAtMost(newText.length)).count { it == '\n' }
  }

  /** `PersistentRangeMarkerUtil.shouldTranslateViaDiff`, for a range [edit] [touches] or not. */
  private fun replacesMost(edit: EditSession.TextEdit, touches: Boolean, newText: String) =
    edit.wholeText ||
      (touches && maxOf(edit.insertedLength, edit.removedLength) * 5L >= newText.length * 4L)

  /** `DocumentPatchVersion` JSON. */
  fun patchVersion(version: RdDocumentVersion): JsonObject = buildJsonObject {
    put("version", version.value)
    put("hash", version.hash)
  }

  /** Where each line of a text starts. */
  private class LineStarts(text: String) {
    private val starts = buildList {
      add(0)
      text.forEachIndexed { offset, character -> if (character == '\n') add(offset + 1) }
    }
    private val length = text.length

    /** From the first character that is no space to the end of [line]; null: no such line. */
    fun code(line: Int, text: String): Pair<Int, Int>? {
      val start = starts.getOrNull(line) ?: return null
      val end = starts.getOrNull(line + 1)?.minus(1) ?: length
      val code = (start until end).firstOrNull { text[it] != ' ' && text[it] != '\t' } ?: start
      return code to end
    }
  }

  /**
   * A breakpoint's line as its highlighter moves it (`addPersistentLineHighlighter`): the range of
   * the line's code goes with each edit (`RangeMarkerImpl.applyChange`), and the line is where it
   * starts then. A text replaced as a whole, or for the most part, is compared instead
   * (`PersistentRangeMarkerUtil.shouldTranslateViaDiff`). null: the code was deleted.
   */
  private fun movedLine(
    line: Int,
    oldText: String,
    newText: String,
    edits: List<EditSession.TextEdit>,
    lineStarts: LineStarts,
    throughDiff: (Int) -> Int?,
  ): Int? {
    // The text isn't there yet: nothing has moved.
    var (start, end) = lineStarts.code(line, oldText) ?: return line
    for (edit in edits) {
      val editEnd = edit.offset + edit.removedLength
      val touches = edit.offset < end && editEnd > start
      if (replacesMost(edit, touches, newText))
        throughDiff(line)?.let {
          return it
        }
      val deleted =
        if (start == end) edit.offset < start && start < editEnd
        else edit.offset <= start && editEnd >= end && !(edit.offset == start && editEnd == end)
      if (deleted) return null
      val newStart = edit.shiftedStart(start, end)
      end = edit.shiftedEnd(start, end, newStart)
      start = newStart
    }
    return newText.substring(0, start.coerceAtMost(newText.length)).count { it == '\n' }
  }

  /**
   * Which line of [newText] a line of [oldText] is, as `DocumentLineDiff.translateLine`: in lines
   * that changed, the one at the same distance from their top. null: too much to compare.
   */
  private fun linesThroughDiff(oldText: String, newText: String): ((Int) -> Int)? {
    val newLines = newText.split('\n')
    val same =
      try {
        ByLineRt.compare(
            oldText.split('\n'),
            newLines,
            ComparisonPolicy.DEFAULT,
            CancellationChecker.EMPTY,
          )
          .iterateUnchanged()
          .toList()
      } catch (_: DiffTooBigException) {
        return null
      }
    return { line ->
      val before = same.lastOrNull { it.start1 <= line }
      if (before != null && line < before.end1) line - before.start1 + before.start2
      else {
        val changedFrom = before?.end1 ?: 0
        val shownFrom = before?.end2 ?: 0
        val shownUntil = same.firstOrNull { it.start1 > line }?.start2 ?: newLines.size
        (shownFrom + minOf(line - changedFrom, shownUntil - shownFrom)).coerceAtMost(
          newLines.lastIndex,
        )
      }
    }
  }

  /**
   * Whether [breakpoint]'s line gets `BREAKPOINT_ATTRIBUTES`' background: not when it is disabled
   * or does not suspend (XBreakpointVisualRepresentation.getBreakpointAttributes).
   */
  fun paintsLine(breakpoint: LineBreakpoint) =
    breakpoint.enabled && breakpoint.suspendPolicy != "NONE"

  /** [breakpoint] as [tab]'s session has it: a session that has ended has no say. */
  fun inSession(breakpoint: LineBreakpoint, tab: DebugTab?): LineBreakpoint {
    val session = tab?.takeIf { !it.stopped }
    return breakpoint.copy(
      sessionIcon = breakpoint.sessionIcon.takeIf { session != null },
      muted = session?.muted == true,
    )
  }

  /**
   * The icon drawn for [breakpoint], as XBreakpointVisualRepresentation in the new UI: the custom
   * presentation's icon while enabled, else `AllIcons.Debugger.Db_set_breakpoint` /
   * `Db_disabled_breakpoint` (expui `breakpoint.svg` / `breakpointDisabled.svg`).
   */
  fun iconPath(breakpoint: LineBreakpoint): String =
    when {
      // XBreakpointUIUtil.calculateSpecialIcon, in its order. shortcut: the line breakpoint's icons
      // for every type, until a method's or a field's breakpoint is to look its own way.
      breakpoint.muted ->
        if (breakpoint.enabled) "$ICONS/breakpointMuted.svg"
        else "$ICONS/breakpointMutedDisabled.svg"
      !breakpoint.enabled && breakpoint.suspendPolicy == "NONE" ->
        "$ICONS/breakpointUnsuspendentDisabled.svg"
      !breakpoint.enabled -> "$ICONS/breakpointDisabled.svg"
      breakpoint.sessionIcon != null -> breakpoint.sessionIcon
      breakpoint.suspendPolicy == "NONE" -> "$ICONS/breakpointUnsuspendent.svg"
      breakpoint.customIcon != null -> breakpoint.customIcon
      else -> "$ICONS/breakpoint.svg"
    }

  /**
   * `XLineBreakpointInstallationRequest` JSON for a plain click on [line], as
   * `XLineBreakpointInstallationInfo.toRequest`: the line's [types] from `getBreakpointsInfo`, the
   * position at the line's start ([lineStart], as `XSourcePositionImpl.create(file, line)`), on the
   * line, not logging. Example:
   * `{"types":[{"id":"java-line"}],"position":{"line":4,"offset":78,"fileId":{"serializedValue":"…"},"textRangeDto":null},"placement":"ON_LINE",…}`
   */
  fun installationRequest(
    types: JsonElement,
    line: Int,
    lineStart: Int,
    fileId: JsonElement,
    interLine: Boolean = false,
    logExpression: String? = null,
    temporary: Boolean = false,
  ): JsonObject = buildJsonObject {
    put("types", types)
    put(
      "position",
      buildJsonObject {
        put("line", line)
        put("offset", lineStart)
        put("fileId", fileId)
        put("textRangeDto", JsonNull)
      },
    )
    put("placement", if (interLine) "INTER_LINE" else "ON_LINE")
    put("isTemporary", temporary)
    put("isLogging", interLine)
    put("logExpression", logExpression?.let { expressionDto(it, null) } ?: JsonNull)
    put("hasBreakpoints", false)
  }
}
