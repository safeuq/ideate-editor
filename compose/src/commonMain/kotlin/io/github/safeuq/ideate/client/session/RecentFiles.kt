package io.github.safeuq.ideate.client.session

import com.jetbrains.rd.ide.model.RdFileIdNew
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

/** `RecentFileKind`; the names are the wire's. */
enum class RecentFileKind {
  RECENTLY_EDITED,
  RECENTLY_OPENED,
  /** The Switcher's: the open files, the one shown last first. */
  RECENTLY_OPENED_UNPINNED,
}

/** A row of `SwitcherRpcDto.File`. Until the backend has sent one, only the file and its name. */
data class RecentFile(
  val fileId: RdFileIdNew,
  val name: String,
  /** The folder, only when another file has the same name. */
  val pathText: String = "",
  /** The folder, for the line under the lists, e.g. `~/project/src`. */
  val statusText: String = "",
  val hasProblems: Boolean = false,
  val iconPath: String? = null,
  val foreground: ColorRef? = null,
  val background: ColorRef? = null,
) {
  val id: Int
    get() = fileId.backendId
}

data class RecentFileLists(
  val byKind: Map<RecentFileKind, List<RecentFile>> = emptyMap(),
  /** [RecentFile.id] of the selected editor's file. */
  val selectedId: Int? = null,
) {
  /** `chooseStateToReadFrom`: with one open file or none, the Switcher shows the opened ones. */
  fun files(kind: RecentFileKind): List<RecentFile> {
    val files = byKind[kind].orEmpty()
    return if (kind == RecentFileKind.RECENTLY_OPENED_UNPINNED && files.size <= 1)
      byKind[RecentFileKind.RECENTLY_OPENED].orEmpty()
    else files
  }
}

/**
 * IntelliJ's `FrontendRecentFilesModel` with its `RecentFileModelSynchronizer`: a change here (a
 * file shown, edited or closed) shows at once and is sent to the backend, whose events fill in the
 * rows' icons, colours and folders. On the rd thread; [send] takes a `RecentFilesBackendRequest`
 * without its project.
 */
internal class RecentFiles(
  private val send: (JsonObject) -> Unit,
  private val publish: (RecentFileLists) -> Unit,
) {
  private var lists = RecentFileLists()

  /** `RecentFilesEvent`. */
  fun onEvent(kind: RecentFileKind, event: JsonObject) {
    val old = lists.byKind[kind].orEmpty()
    val batch = event["batch"] as? JsonArray ?: JsonArray(emptyList())
    val changed =
      when (event.text("type")?.substringAfterLast('.')) {
        "ItemsAdded" -> {
          val added = batch.mapNotNull(::file)
          // A whole list, as [fetch] asks for: its order is the backend's history, which may not
          // have the shown file on top after a reconnect. The answer to [add] can come before it.
          val isWhole = old.isEmpty() || added.size > 1
          val files = addOnTop(old, added)
          if (isWhole && kind != RecentFileKind.RECENTLY_EDITED)
            files.sortedBy { it.id != lists.selectedId }
          else files
        }
        "ItemsUpdated" -> {
          val files = batch.mapNotNull(::file).associateBy { it.id }
          val updated = old.map { files[it.id] ?: it }
          if ((event["putOnTop"] as? JsonPrimitive)?.booleanOrNull == true)
            updated.sortedBy { it.id !in files }
          else updated
        }
        "ItemsRemoved" -> {
          val removed = batch.mapNotNull(::fileIdOf).map { it.backendId }.toSet()
          old.filterNot { it.id in removed }
        }
        "AllItemsRemoved" -> emptyList()
        else -> return
      }
    change(kind, changed)
  }

  /**
   * At the project's start (`fetchData`): the backend answers with each list. The Switcher's is
   * made from [openFiles], the selected editor's first.
   */
  fun fetch(openFiles: List<RdFileIdNew>) {
    for (kind in RecentFileKind.entries) {
      val history =
        if (kind == RecentFileKind.RECENTLY_OPENED_UNPINNED) openFiles.take(LIMIT) else emptyList()
      request("FetchFiles", kind, "frontendEditorSelectionHistory", history)
    }
  }

  /** `RecentlyOpenedFileListener`: an editor opened or was selected. */
  fun shown(fileId: RdFileIdNew, name: String) {
    if (lists.selectedId == fileId.backendId) return
    lists = lists.copy(selectedId = fileId.backendId)
    add(RecentFileKind.RECENTLY_OPENED, fileId, name)
    add(RecentFileKind.RECENTLY_OPENED_UNPINNED, fileId, name)
  }

  /** A terminal, a diff or no editor at all is selected. */
  fun nothingShown() {
    if (lists.selectedId == null) return
    lists = lists.copy(selectedId = null)
    publish(lists)
  }

  /** `RecentFilesEditorTypingListener`. */
  fun edited(fileId: RdFileIdNew, name: String) = add(RecentFileKind.RECENTLY_EDITED, fileId, name)

  /** The editor closed; Recent Files keeps the file. */
  fun closed(fileId: RdFileIdNew) = hide(RecentFileKind.RECENTLY_OPENED_UNPINNED, fileId)

  /** `FileChangeKind.REMOVED`: takes the file out of one list, here and on the backend. */
  fun hide(kind: RecentFileKind, fileId: RdFileIdNew) {
    change(kind, lists.byKind[kind].orEmpty().filterNot { it.id == fileId.backendId })
    request("HideFiles", kind, "filesToHide", listOf(fileId))
  }

  /** The backend no longer has the file. */
  fun forget(fileId: RdFileIdNew) = RecentFileKind.entries.forEach { hide(it, fileId) }

  private fun add(kind: RecentFileKind, fileId: RdFileIdNew, name: String) {
    val old = lists.byKind[kind].orEmpty()
    val file = old.firstOrNull { it.id == fileId.backendId } ?: RecentFile(fileId, name)
    change(kind, addOnTop(old, listOf(file)))
    send(
      buildJsonObject {
        put("type", "$REQUEST.FetchMetadata")
        put("filesKind", kind.name)
        put("frontendRecentFiles", ids(listOf(fileId)))
        put("forceAddToModel", true)
      },
    )
  }

  private fun addOnTop(old: List<RecentFile>, added: List<RecentFile>): List<RecentFile> {
    val ids = added.map { it.id }.toSet()
    return added + old.filterNot { it.id in ids }
  }

  private fun change(kind: RecentFileKind, files: List<RecentFile>) {
    lists = lists.copy(byKind = lists.byKind + (kind to files))
    publish(lists)
  }

  private fun request(
    type: String,
    kind: RecentFileKind,
    filesKey: String,
    files: List<RdFileIdNew>,
  ) =
    send(
      buildJsonObject {
        put("type", "$REQUEST.$type")
        put("filesKind", kind.name)
        put(filesKey, ids(files))
      },
    )

  private fun ids(files: List<RdFileIdNew>) = buildJsonArray {
    files.forEach { add(virtualFileIdJson(it)) }
  }

  private fun file(json: JsonElement): RecentFile? {
    val dto = json as? JsonObject ?: return null
    return RecentFile(
      fileId = dto["virtualFileId"]?.let(::fileIdOf) ?: return null,
      name = dto.text("mainText") ?: return null,
      pathText = dto.text("pathText").orEmpty(),
      statusText = dto.text("statusText").orEmpty(),
      hasProblems = (dto["hasProblems"] as? JsonPrimitive)?.booleanOrNull ?: false,
      iconPath = iconPath(dto["iconId"]),
      foreground = colorRef(dto["foregroundTextColorId"]),
      background = colorRef(dto["backgroundColorId"]),
    )
  }

  private fun JsonObject.text(key: String): String? =
    (get(key) as? JsonPrimitive)?.takeIf { it.isString }?.content

  companion object {
    private const val REQUEST = "com.intellij.platform.recentFiles.shared.RecentFilesBackendRequest"
    /** `SWITCHER_ELEMENTS_LIMIT`. */
    private const val LIMIT = 30

    /** `ScheduleRehighlighting`: marks the files with errors again, sent when the popup opens. */
    val REHIGHLIGHT = buildJsonObject { put("type", "$REQUEST.ScheduleRehighlighting") }
  }
}
