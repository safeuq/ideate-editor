package io.github.safeuq.ideate.client.session

import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.boolean
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.long

/** A kind of breakpoint, e.g. "Java Exception Breakpoints" (`XBreakpointTypeDto`). */
data class BreakpointType(
  /** `XBreakpointTypeId` JSON, as [LineBreakpoint.typeId]. */
  val id: String,
  val index: Int,
  val title: String,
  /** `lineTypeInfo.priority`; null for a type without lines, e.g. exceptions. */
  val linePriority: Int?,
  val enabledIcon: String?,
  val disabledIcon: String?,
  val suspendNoneIcon: String?,
  val suspendNoneDisabledIcon: String?,
  val suspendThread: Boolean,
  val temporary: Boolean,
  /** The fields it shows: `SUSPEND_POLICY`, `ACTIONS`, `DEPENDENCY`. */
  val panels: Set<String>,
  /** It is in the dialog's Add menu (`isAddBreakpointButtonVisible`). */
  val canAdd: Boolean = false,
)

/** A breakpoint of any type, as the Breakpoints dialog shows it. */
data class ProjectBreakpoint(
  /** Its fields; `path` is empty and `line` -1 for one that isn't on a line. */
  val fields: LineBreakpoint,
  val displayText: String,
  val shortText: String,
  /** One that is always there, e.g. "Any exception": it can't be removed. */
  val isDefault: Boolean,
  val group: String?,
  val description: String?,
  val timestamp: Long,
  /** It has a condition and a log expression (`XBreakpointDto.editorsProviderDto`). */
  val expressions: Boolean,
) {
  val key: String
    get() = fields.id.toString()

  val onLine: Boolean
    get() = fields.line >= 0
}

/** "Disable until hitting the following breakpoint" (`XBreakpointDependencyDto`). */
data class MasterBreakpoint(
  /** The other breakpoint, by [ProjectBreakpoint.key]. */
  val key: String,
  /** Once that one is hit, this one stays on; false: only until it is hit itself. */
  val leaveEnabled: Boolean,
)

/** The Breakpoints dialog (`BreakpointsDialog`). */
data class BreakpointsDialogState(
  val open: Boolean = false,
  /** The breakpoint it opens on, by [ProjectBreakpoint.key]. */
  val initial: String? = null,
  val groupByFile: Boolean = false,
  /** How often it was asked for: again while it is open brings it to the front. */
  val asked: Int = 0,
)

/** A row of the dialog's tree: a group, or a breakpoint when [breakpoint] is set. */
data class BreakpointRow(
  /** The same for as long as the row is there, e.g. `type:{"id":"java-line"}`. */
  val key: String,
  val parent: String?,
  val name: String,
  val icon: String?,
  val checked: Boolean,
  /** The breakpoints under it, or its own. */
  val keys: List<String>,
  val breakpoint: ProjectBreakpoint? = null,
  /** The row of a group the user made: its name. */
  val group: String? = null,
)

object ProjectBreakpoints {
  fun types(typeList: JsonElement): List<BreakpointType> =
    typeList.jsonObject.getValue("breakpointTypes").jsonArray.map { element ->
      val type = element.jsonObject
      val icons = type["icons"] as? JsonObject
      BreakpointType(
        id = type.getValue("id").toString(),
        index = type.getValue("index").jsonPrimitive.int,
        title = type["title"]?.jsonPrimitive?.contentOrNull.orEmpty(),
        linePriority =
          (type["lineTypeInfo"] as? JsonObject)?.let { it["priority"]?.jsonPrimitive?.int ?: 0 },
        enabledIcon = iconPath(icons?.get("enabledIcon")),
        disabledIcon = iconPath(icons?.get("disabledIcon")),
        suspendNoneIcon = iconPath(icons?.get("suspendNoneIcon")),
        suspendNoneDisabledIcon = iconPath(icons?.get("suspendNoneDisabledIcon")),
        suspendThread = type["suspendThreadSupported"]?.jsonPrimitive?.boolean ?: true,
        temporary = type["temporaryBreakpointSupported"]?.jsonPrimitive?.boolean ?: true,
        panels =
          type["standardPanels"]?.jsonArray?.map { it.jsonPrimitive.content }.orEmpty().toSet(),
        canAdd = type["isAddBreakpointButtonVisible"]?.jsonPrimitive?.boolean ?: false,
      )
    }

  /** From `XBreakpointDtoState` JSON. */
  fun fromState(
    id: JsonElement,
    state: JsonObject,
    customIcon: String?,
    typeId: String,
    expressions: Boolean,
  ): ProjectBreakpoint {
    fun text(name: String) = state[name]?.jsonPrimitive?.contentOrNull
    return ProjectBreakpoint(
      fields = Breakpoints.fields(id, state, customIcon, typeId),
      displayText = text("displayText").orEmpty(),
      shortText = text("shortText").orEmpty(),
      isDefault = state["isDefault"]?.jsonPrimitive?.boolean ?: false,
      group = text("group")?.takeIf { it.isNotEmpty() },
      description = text("userDescription")?.takeIf { it.isNotEmpty() },
      timestamp = state["timestamp"]?.jsonPrimitive?.long ?: 0,
      expressions = expressions,
    )
  }

  /** `XBreakpointDependencyDto` JSON: the waiting breakpoint's key and what it waits for. */
  fun dependency(dto: JsonObject): Pair<String, MasterBreakpoint> =
    dto.getValue("child").toString() to
      MasterBreakpoint(
        dto.getValue("parent").toString(),
        dto["isLeaveEnabled"]?.jsonPrimitive?.boolean ?: false,
      )

  /** `XBreakpointItem.compareTo`: those always there first, then the newest. */
  val order: Comparator<ProjectBreakpoint> =
    compareByDescending<ProjectBreakpoint> { it.isDefault }.thenByDescending { it.timestamp }

  /** `XMasterBreakpointPanel.getBreakpointItemsExceptMy`: the newest first, all types together. */
  val masterOrder: Comparator<ProjectBreakpoint> = compareByDescending { it.timestamp }

  /** The type's icon for [breakpoint] (`XBreakpointUIUtil.calculateSpecialIcon`). */
  fun icon(breakpoint: ProjectBreakpoint, type: BreakpointType?): String {
    val fields = breakpoint.fields
    val silent = fields.suspendPolicy == "NONE"
    val own =
      when {
        !fields.enabled -> if (silent) type?.suspendNoneDisabledIcon else type?.disabledIcon
        silent -> type?.suspendNoneIcon
        else -> fields.customIcon ?: type?.enabledIcon
      }
    return own ?: Breakpoints.iconPath(fields)
  }

  /**
   * The tree's rows, each after its parent and in the order shown, as
   * `BreakpointItemsTreeController` builds them: the user's groups, then the types, then the files
   * with [groupByFile].
   */
  fun rows(
    breakpoints: Collection<ProjectBreakpoint>,
    types: List<BreakpointType>,
    groupByFile: Boolean,
    fileIcon: (path: String) -> String? = { null },
  ): List<BreakpointRow> {
    val typesById = types.associateBy { it.id }
    val rows = mutableListOf<BreakpointRow>()

    fun add(under: Collection<ProjectBreakpoint>, parent: String?, level: Int) {
      if (level == LEVELS) {
        under.sortedWith(order).mapTo(rows) {
          BreakpointRow(
            it.key,
            parent,
            it.displayText,
            icon(it, typesById[it.fields.typeId]),
            it.fields.enabled,
            listOf(it.key),
            it,
          )
        }
        return
      }
      val groups = under.groupBy {
        when (level) {
          0 -> it.group
          1 -> it.fields.typeId
          else -> it.fields.path.takeIf { path -> groupByFile && path.isNotEmpty() }
        }
      }
      val names = groups.keys.filterNotNull()
      val sorted =
        if (level == 1) names.sortedWith { a, b -> compareTypes(typesById[a], typesById[b]) }
        else names.sorted()
      for (name in sorted) {
        val members = groups.getValue(name)
        val type = typesById[name].takeIf { level == 1 }
        val key = "${parent.orEmpty()}/$level:$name"
        rows +=
          BreakpointRow(
            key,
            parent,
            type?.title ?: name,
            when (level) {
              0 -> "expui/nodes/folder.svg"
              1 -> type?.enabledIcon
              else -> fileIcon(name)
            },
            members.any { it.fields.enabled },
            members.map { it.key },
            group = name.takeIf { level == 0 },
          )
        add(members, key, level + 1)
      }
      groups[null]?.let { add(it, parent, level + 1) }
    }
    add(breakpoints, null, 0)
    return rows
  }

  /** `XBreakpointTypeGroup.compareTo`: line types on top, by priority; then by index. */
  private fun compareTypes(a: BreakpointType?, b: BreakpointType?): Int =
    compareValuesBy(a, b, { -(it?.linePriority ?: Int.MIN_VALUE + 1) }, { it?.index })

  private const val LEVELS = 3
}
