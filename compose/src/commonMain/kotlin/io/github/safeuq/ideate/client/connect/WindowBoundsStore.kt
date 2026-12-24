package io.github.safeuq.ideate.client.connect

import io.github.safeuq.ideate.client.ui.theme.IdeScale
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.boolean
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put

/**
 * A window's place, as IntelliJ's `FrameInfo` (`bounds`, `extendedState`, `fullScreen`). A
 * maximized or full-screen window keeps the bounds it had before.
 */
data class WindowBounds(
  val x: Int,
  val y: Int,
  val width: Int,
  val height: Int,
  val maximized: Boolean = false,
  val fullScreen: Boolean = false,
)

/**
 * How the editor window was opened, known before the backend has named its project: [address], e.g.
 * `link:127.0.0.1:5990`, and the project's folder [path] when a history entry named it.
 */
data class OpenedAs(val address: String, val path: String?)

/**
 * The windows' places, one JSON object in [storage]: the connections window's, each project's by
 * the backend's project id (IntelliJ: `RecentProjectMetaInfo.frame`), those of the project's
 * dialogs (`WindowStateService` by `DialogWrapper.getDimensionServiceKey`), and the project each
 * address opened last, e.g. `{"connections": {"x": 464, …}, "projects": {"23888a6f-…:3MDuM4gn…":
 * {"x": 164, …}}, "opened": {"link:127.0.0.1:5990": "23888a6f-…:3MDuM4gn…"}}`. No links and no
 * tokens.
 */
class WindowBoundsStore(private val storage: StoredText) {
  var connections: WindowBounds?
    get() = all()[CONNECTIONS]?.toBounds()
    set(value) = write(all() + (CONNECTIONS to requireNotNull(value) { "No bounds" }.toJson()))

  fun project(id: String): WindowBounds? = part(PROJECTS)[id]?.toBounds()

  fun saveProject(id: String, bounds: WindowBounds) = put(PROJECTS, id, bounds.toJson())

  /**
   * The place of the dialog [key] in [project] at the zoom of now, or the one at 100 %
   * (`WindowStateServiceImpl.getFor`): larger text needs a larger window.
   */
  fun dialog(project: String, key: String): WindowBounds? {
    val dialogs = part(DIALOGS)
    return (dialogs[zoomed("$project:$key")] ?: dialogs["$project:$key"])?.toBounds()
  }

  fun saveDialog(project: String, key: String, bounds: WindowBounds) =
    put(DIALOGS, zoomed("$project:$key"), bounds.toJson())

  /** E.g. `23888a6f-…:BreakpointsDialog.ideScale=125` (`withAppendedIdeScale`). */
  private fun zoomed(key: String) =
    if (IdeScale.percent == IdeScale.DEFAULT) key else "$key.ideScale=${IdeScale.percent}"

  /** The project [opened] is likely to show: the one it showed last. */
  fun expected(opened: OpenedAs): String? = part(OPENED)[opened.key]?.jsonPrimitive?.content

  /** [address] shows the project [id] in the folder [path]. */
  fun showed(address: String, path: String?, id: String) {
    put(OPENED, address, JsonPrimitive(id))
    if (path != null) put(OPENED, OpenedAs(address, path).key, JsonPrimitive(id))
  }

  private val OpenedAs.key
    get() = if (path == null) address else "$address:$path"

  /** The entry goes last, and only the newest [KEPT] stay. */
  private fun put(part: String, key: String, value: JsonElement) {
    val entries = part(part)
    if (entries[key] == value) return
    val kept = (entries - key).entries.toList().takeLast(KEPT - 1).associate { it.toPair() }
    write(all() + (part to JsonObject(kept + (key to value))))
  }

  private fun part(name: String): Map<String, JsonElement> = all()[name]?.jsonObject.orEmpty()

  // A file that can't be read only costs the places: the windows open at the default ones.
  private fun all(): Map<String, JsonElement> =
    storage
      .read()
      ?.let { text -> runCatching { Json.parseToJsonElement(text).jsonObject }.getOrNull() }
      .orEmpty()

  private fun write(all: Map<String, JsonElement>) {
    val text = JsonObject(all).toString()
    if (text != storage.read()) storage.write(text)
  }

  private companion object {
    const val CONNECTIONS = "connections"
    const val PROJECTS = "projects"
    const val DIALOGS = "dialogs"
    const val OPENED = "opened"
    const val KEPT = 100

    fun WindowBounds.toJson() = buildJsonObject {
      put("x", x)
      put("y", y)
      put("width", width)
      put("height", height)
      put("maximized", maximized)
      put("fullScreen", fullScreen)
    }

    fun JsonElement.toBounds(): WindowBounds? = runCatching {
      val entry = jsonObject
      fun number(key: String) = entry.getValue(key).jsonPrimitive.int
      fun flag(key: String) = entry.getValue(key).jsonPrimitive.boolean
      WindowBounds(
        number("x"),
        number("y"),
        number("width"),
        number("height"),
        flag("maximized"),
        flag("fullScreen"),
      )
    }
      .getOrNull()
  }
}
