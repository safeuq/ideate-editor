package io.github.safeuq.ideate.client.kernel

import fleet.rpc.ParameterDescriptor
import fleet.rpc.RemoteApi
import fleet.rpc.RemoteApiDescriptor
import fleet.rpc.RemoteKind
import fleet.rpc.RpcSignature
import kotlinx.coroutines.flow.Flow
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
) {
  /**
   * IntelliJ's `FindModel` (platform/indexing-api/src/com/intellij/find/FindModel.kt) as kotlinx
   * writes it: properties by their Kotlin names (the query is the private `myStringToFind`),
   * defaults left out. Project scope over many files, e.g.
   * `{"myStringToFind":"zebrafish","isMultipleFiles":true,"isProjectScope":true}`.
   */
  fun toFindModel(): JsonObject = buildJsonObject {
    put("myStringToFind", query)
    if (matchCase) put("isCaseSensitive", true)
    if (wholeWords) put("isWholeWordsOnly", true)
    if (regex) put("isRegularExpressions", true)
    put("isMultipleFiles", true)
    put("isProjectScope", true)
  }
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
      )
  }
}

/**
 * IntelliJ's `FindInFilesApi` (platform/find/src/FindInFilesApi.kt), `findByModel` only, with
 * arguments and results as JSON like [SearchApi].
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
      else -> error("FindInFilesApi has no $methodName")
    }

  override fun clientStub(proxy: suspend (String, Array<Any?>) -> Any?) = FindInFilesApi(proxy)

  override fun getApiFqn() = "com.intellij.platform.find.FindInFilesApi"

  override suspend fun call(impl: FindInFilesApi, methodName: String, args: Array<Any?>): Any? =
    error("FindInFilesApi is a client only")
}
