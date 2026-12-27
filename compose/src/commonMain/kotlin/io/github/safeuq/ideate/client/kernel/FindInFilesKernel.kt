package io.github.safeuq.ideate.client.kernel

import fleet.rpc.ParameterDescriptor
import fleet.rpc.RemoteApi
import fleet.rpc.RemoteApiDescriptor
import fleet.rpc.RemoteKind
import fleet.rpc.RpcSignature
import io.github.safeuq.ideate.client.IdeateBundle
import io.github.safeuq.ideate.client.session.ColorRef
import io.github.safeuq.ideate.client.session.colorRef
import io.github.safeuq.ideate.client.ui.SearchContext
import kotlinx.coroutines.flow.Flow
import kotlinx.serialization.builtins.nullable
import kotlinx.serialization.builtins.serializer
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.int
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put

/** What the Find in Files popup searches for: the query and the three options of its field. */
data class FindInFilesQuery(
  val query: String,
  val matchCase: Boolean = false,
  val wholeWords: Boolean = false,
  val regex: Boolean = false,
  val context: SearchContext = SearchContext.ANYWHERE,
  /** The file mask, e.g. `*.java,!*Test.java`; null for all files. */
  val fileMask: String? = null,
  val scope: FindInFilesScope = FindInFilesScope.Project,
  /** Replace in Files' new text; null for Find in Files. */
  val replacement: String? = null,
  val preserveCase: Boolean = false,
) {
  /**
   * IntelliJ's `FindModel` (platform/indexing-api/src/com/intellij/find/FindModel.kt) as kotlinx
   * writes it: properties by their Kotlin names (the query is the private `myStringToFind`),
   * defaults left out. Project scope over many files, e.g.
   * `{"myStringToFind":"zebrafish","isMultipleFiles":true,"isProjectScope":true}`. With
   * [inFindWindow] a replacement is only prepared: the Find window has its buttons.
   */
  fun toFindModel(inFindWindow: Boolean = false): JsonObject = buildJsonObject {
    put("myStringToFind", query)
    if (matchCase) put("isCaseSensitive", true)
    if (wholeWords) put("isWholeWordsOnly", true)
    if (regex) put("isRegularExpressions", true)
    put("isMultipleFiles", true)
    // Always sent: it is true by default, and a wrong scope must not become the whole project.
    put("isProjectScope", scope == FindInFilesScope.Project)
    when (scope) {
      FindInFilesScope.Project -> {}
      is FindInFilesScope.Module -> put("moduleName", scope.name)
      is FindInFilesScope.Directory -> {
        put("directoryName", scope.path)
        if (!scope.recursive) put("isWithSubdirectories", false)
      }
      is FindInFilesScope.File if scope.currentFileId != null -> {
        put("isCustomScope", true)
        put("customScopeName", IdeateBundle.message("find.in.files.file.scope", scope.name))
        put("customScopeId", scope.currentFileId)
      }
      is FindInFilesScope.File -> {
        put("directoryName", scope.path.substringBeforeLast('/').ifEmpty { "/" })
        put("isWithSubdirectories", false)
        // The Find window's title; without isCustomScope it chooses no files.
        put("customScopeName", IdeateBundle.message("find.in.files.file.scope", scope.name))
      }
      is FindInFilesScope.Custom -> {
        put("isCustomScope", true)
        put("customScopeName", scope.name)
        put("customScopeId", scope.id)
      }
    }
    val filter = if (scope is FindInFilesScope.File) scope.mask else fileMask
    filter?.let { put("fileFilter", it) }
    if (context != SearchContext.ANYWHERE) put("searchContext", context.findModelName)
    if (replacement != null) {
      put("isReplaceState", true)
      put("myStringToReplace", replacement)
      if (preserveCase) put("isPreserveCase", true)
      // The backend replaces without its own question: the popup has asked (FindPopupPanel.doOK).
      if (!inFindWindow) put("isPromptOnReplace", false)
    }
  }
}

/** The popup's scope row (`FindPopupScopeUI.ScopeType`). */
sealed interface FindInFilesScope {
  data object Project : FindInFilesScope

  data class Module(val name: String) : FindInFilesScope

  data class Directory(val path: String, val recursive: Boolean = true) : FindInFilesScope

  /**
   * One file, as `FindUtil.findAllAndShow` searches it: the backend's "Current File" scope, whose
   * id is [currentFileId]. Null when it has none, e.g. for a file it can't parse; then it is the
   * file's folder with its name as the mask, which the Find window's title shows too.
   */
  data class File(val path: String, val currentFileId: String? = null) : FindInFilesScope {
    val name: String
      get() = path.substringAfterLast('/')

    /**
     * [name] with what a mask reads as a sign (`FindInProjectUtil.createFileMaskCondition`) as ?.
     * Null: [currentFileId] needs none.
     */
    val mask: String?
      get() =
        if (currentFileId != null) null else name.replace(',', '?').replaceFirst(Regex("^!"), "?")
  }

  /** A scope of the backend's list, e.g. "Project Production Files"; [id] is the backend's. */
  data class Custom(val id: String, val name: String) : FindInFilesScope
}

/** One piece of a result's line; [bold] for the match. */
data class FindInFilesChunk(val text: String, val bold: Boolean)

/**
 * One match: IntelliJ's `FindInFilesResult` (platform/find/src/FindInFilesApi.kt), the parts drawn.
 */
data class FindInFilesRow(
  val chunks: List<FindInFilesChunk>,
  /** 0-based. */
  val line: Int,
  val navigationOffset: Int,
  val length: Int,
  /** `VirtualFileId` as the backend sent it: `{"serializedValue": "<base64>"}`, opaque. */
  val fileId: JsonElement,
  val presentablePath: String,
  val shortenPresentablePath: String,
  /** Fleet icon id JSON, for `iconPath`. */
  val iconId: JsonElement?,
  /** Where each match of this row starts: all of its line, one when replacing. */
  val mergedOffsets: List<Int> = listOf(navigationOffset),
  /** The file's colour (`VfsPresentationUtil.getFileBackgroundColor`), e.g. outside the project. */
  val background: ColorRef? = null,
) {
  companion object {
    /** `java.awt.Font.BOLD`, the `fontType` of the matched text. */
    private const val BOLD = 1

    fun decode(result: JsonObject): FindInFilesRow =
      FindInFilesRow(
        // The first chunk is the line number ("2"), drawn at the row's end instead.
        chunks =
          result.getValue("presentation").jsonArray.drop(1).map { chunk ->
            val fields = chunk.jsonObject
            FindInFilesChunk(
              fields.getValue("text").jsonPrimitive.content,
              (fields["fontType"]?.jsonPrimitive?.intOrNull ?: 0) and BOLD != 0,
            )
          },
        line = result.getValue("line").jsonPrimitive.int,
        navigationOffset = result.getValue("navigationOffset").jsonPrimitive.int,
        length = result.getValue("length").jsonPrimitive.int,
        fileId = result.getValue("fileId"),
        presentablePath = result.getValue("presentablePath").jsonPrimitive.content,
        shortenPresentablePath = result.getValue("shortenPresentablePath").jsonPrimitive.content,
        iconId = result["iconId"]?.takeUnless { it is kotlinx.serialization.json.JsonNull },
        mergedOffsets = result.getValue("mergedOffsets").jsonArray.map { it.jsonPrimitive.int },
        background = colorRef(result["backgroundColor"]),
      )
  }
}

/**
 * IntelliJ's `FindInFilesApi` (platform/find/src/FindInFilesApi.kt), with arguments and results as
 * JSON like [SearchApi].
 */
class FindInFilesApi(private val proxy: suspend (String, Array<Any?>) -> Any?) : RemoteApi<Unit> {
  @Suppress("UNCHECKED_CAST")
  suspend fun findByModel(
    findModel: JsonElement,
    projectId: JsonElement,
    filesToScanInitially: JsonElement,
    maxUsagesCount: Int,
  ): Flow<JsonElement> =
    proxy("findByModel", arrayOf(findModel, projectId, filesToScanInitially, maxUsagesCount))
      as Flow<JsonElement>

  /** False when the model's directory isn't there; a search would then go through all files. */
  suspend fun checkDirectoryExists(findModel: JsonElement): Boolean =
    proxy("checkDirectoryExists", arrayOf(findModel)) as Boolean

  /**
   * The backend searches again and shows the matches in its Find window. With a replace model that
   * doesn't ask, it replaces every match instead, as one command.
   */
  suspend fun performFindAllOrReplaceAll(
    findModel: JsonElement,
    openInNewTab: Boolean,
    projectId: JsonElement,
  ) {
    proxy("performFindAllOrReplaceAll", arrayOf(findModel, openInNewTab, projectId))
  }
}

internal object FindInFilesApiDescriptor : RemoteApiDescriptor<FindInFilesApi> {
  private val json = RemoteKind.Data(JsonElement.serializer())

  override fun getSignature(methodName: String): RpcSignature =
    when (methodName) {
      "findByModel" ->
        RpcSignature(
          methodName,
          arrayOf(
            ParameterDescriptor("findModel", json),
            ParameterDescriptor("projectId", json),
            ParameterDescriptor("filesToScanInitially", json),
            ParameterDescriptor("maxUsagesCount", RemoteKind.Data(Int.serializer())),
          ),
          RemoteKind.Flow(json, nullable = false),
        )
      "checkDirectoryExists" ->
        RpcSignature(
          methodName,
          arrayOf(ParameterDescriptor("findModel", json)),
          RemoteKind.Data(Boolean.serializer()),
        )
      "performFindAllOrReplaceAll" ->
        RpcSignature(
          methodName,
          arrayOf(
            ParameterDescriptor("findModel", json),
            ParameterDescriptor("openInNewTab", RemoteKind.Data(Boolean.serializer())),
            ParameterDescriptor("projectId", json),
          ),
          RemoteKind.Data(Unit.serializer()),
        )
      else -> error("FindInFilesApi has no $methodName")
    }

  override fun clientStub(proxy: suspend (String, Array<Any?>) -> Any?) = FindInFilesApi(proxy)

  override fun getApiFqn() = "com.intellij.platform.find.FindInFilesApi"

  override suspend fun call(impl: FindInFilesApi, methodName: String, args: Array<Any?>): Any? =
    error("FindInFilesApi is a client only")
}

/**
 * IntelliJ's `ModuleStateApi` (platform/project/shared/src/module/ModuleStateApi.kt); the first
 * event has all modules: `{"type":"…ModulesAddedEvent","moduleNames":["app","lib"]}`.
 */
internal val ModuleStateApiDescriptor: RemoteApiDescriptor<DebuggerJsonApi> =
  DebuggerApiDescriptor(
    "com.intellij.platform.project.module.ModuleStateApi",
    mapOf(
      signature(
        "getModulesUpdateEvents",
        RemoteKind.Flow(debuggerJson, nullable = false),
        "projectId" to debuggerJson,
      ),
    ),
  )

/** IntelliJ's `ScopeModelApi` (platform/scopes): the search scopes, again after each change. */
internal val ScopeModelApiDescriptor: RemoteApiDescriptor<DebuggerJsonApi> =
  DebuggerApiDescriptor(
    "com.intellij.platform.scopes.ScopeModelApi",
    mapOf(
      signature(
        "createModelAndSubscribe",
        RemoteKind.Flow(debuggerJson, nullable = true),
        "projectId" to debuggerJson,
        "modelId" to RemoteKind.Data(String.serializer()),
        "filterConditionType" to debuggerJson,
        "dataContextId" to debuggerJson,
      ),
      signature(
        "openEditScopesDialog",
        RemoteKind.Deferred(RemoteKind.Data(String.serializer().nullable), nullable = false),
        "projectId" to debuggerJson,
        "selectedScopeId" to RemoteKind.Data(String.serializer().nullable),
        "modelId" to RemoteKind.Data(String.serializer()),
      ),
      signature(
        "performScopeSelection",
        RemoteKind.Deferred(debuggerUnit, nullable = false),
        "scopeId" to RemoteKind.Data(String.serializer()),
        "projectId" to debuggerJson,
      ),
    ),
  )

/** IntelliJ's `OpenFileChooserApi` (platform/project): the backend's folder dialog. */
internal val OpenFileChooserApiDescriptor: RemoteApiDescriptor<DebuggerJsonApi> =
  DebuggerApiDescriptor(
    "com.intellij.platform.project.OpenFileChooserApi",
    mapOf(
      signature(
        "chooseDirectory",
        RemoteKind.Deferred(RemoteKind.Data(String.serializer().nullable), nullable = false),
        "projectId" to debuggerJson,
        "initialDirectory" to RemoteKind.Data(String.serializer()),
      ),
    ),
  )

/** The names in the first [event] of `getModulesUpdateEvents`, sorted for the combo box. */
internal fun moduleNames(event: JsonObject): List<String> =
  event.getValue("moduleNames").jsonArray.map { it.jsonPrimitive.content }.sorted()
