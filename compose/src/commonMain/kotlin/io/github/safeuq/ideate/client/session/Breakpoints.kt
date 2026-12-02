package io.github.safeuq.ideate.client.session

import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.boolean
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.int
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
)

/** Where in the gutter a click landed, for [Breakpoints.click]. */
enum class GutterArea {
  LINE_NUMBERS,
  /** The icons area (line markers) off any icon. */
  ICONS,
  /** Anything else: an icon, the folding column, annotations, change markers, the text. */
  OTHER,
}

/** What a gutter click does to breakpoints. */
sealed interface BreakpointClick {
  /** Ask the backend to toggle a breakpoint on this 0-based line (`toggleLineBreakpoint`). */
  data class Install(val line: Int) : BreakpointClick

  /** Remove this breakpoint (`removeBreakpoint`), as a click on a breakpoint does. */
  data class Remove(val breakpoint: LineBreakpoint) : BreakpointClick

  data object None : BreakpointClick
}

object Breakpoints {
  private const val ICONS = "expui/breakpoints"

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
   * one.
   */
  fun click(area: GutterArea, line: Int, existing: LineBreakpoint?): BreakpointClick =
    when {
      area == GutterArea.OTHER || line < 0 -> BreakpointClick.None
      existing != null -> BreakpointClick.Remove(existing)
      else -> BreakpointClick.Install(line)
    }

  /**
   * A breakpoint from `XBreakpointDtoState` JSON; null for one that is not a line breakpoint (no
   * `lineBreakpointInfo`).
   */
  fun fromState(id: JsonElement, state: JsonObject, customIcon: String?): LineBreakpoint? {
    val info = state["lineBreakpointInfo"] as? JsonObject ?: return null
    return LineBreakpoint(
      id = id,
      path = info.getValue("fileUrl").jsonPrimitive.content.removePrefix("file://"),
      line = info.getValue("line").jsonPrimitive.int,
      enabled = state.getValue("enabled").jsonPrimitive.boolean,
      temporary = state.getValue("isTemporary").jsonPrimitive.boolean,
      customIcon = customIcon,
    )
  }

  /**
   * The icon drawn for [breakpoint], as XBreakpointVisualRepresentation in the new UI: the custom
   * presentation's icon while enabled, else `AllIcons.Debugger.Db_set_breakpoint` /
   * `Db_disabled_breakpoint` (expui `breakpoint.svg` / `breakpointDisabled.svg`).
   */
  fun iconPath(breakpoint: LineBreakpoint): String =
    when {
      !breakpoint.enabled -> "$ICONS/breakpointDisabled.svg"
      breakpoint.customIcon != null -> breakpoint.customIcon
      else -> "$ICONS/breakpoint.svg"
    }

  /**
   * `XLineBreakpointInstallationRequest` JSON for a plain click on [line], as
   * `XLineBreakpointInstallationInfo.toRequest`: the line's [types] from `getBreakpointsInfo`, the
   * position at the line's start ([lineStart], as `XSourcePositionImpl.create(file, line)`), on the
   * line, not temporary, not logging. Example:
   * `{"types":[{"id":"java-line"}],"position":{"line":4,"offset":78,"fileId":{"serializedValue":"…"},"textRangeDto":null},"placement":"ON_LINE",…}`
   */
  fun installationRequest(
    types: JsonElement,
    line: Int,
    lineStart: Int,
    fileId: JsonElement,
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
    put("placement", "ON_LINE")
    put("isTemporary", false)
    put("isLogging", false)
    put("logExpression", JsonNull)
    put("hasBreakpoints", false)
  }
}
