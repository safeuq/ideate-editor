package io.github.safeuq.ideate.client.session

import com.jetbrains.rd.ide.model.RdFileIdNew
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.Base64
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put

/**
 * One fix of the backend's `QuickFixDto`, e.g. `Remove unused variable 'builder'`: the id
 * `executeQuickFix` takes, and the fix's own options (shown as a submenu).
 */
data class QuickFix(val text: String, val intentionId: String, val options: List<QuickFix>)

/** The quick fixes loaded for the problem of highlight [highlightId]. */
data class ProblemFixes(val highlightId: Long, val fixes: List<QuickFix>)

/**
 * A problem's quick fixes over `ProblemsViewApi`, as JetBrains Client's
 * `FrontendProblemsViewQuickFixService`: `loadQuickFixes(projectId, fileId, highlighterId)` gives a
 * model id and the fixes; `executeQuickFix(projectId, modelId, intentionId)` runs one; a model no
 * longer needed is dropped with `discardQuickFixModel`. One model at a time; rd thread only.
 */
internal class ProblemQuickFixes(
  private val rpc: FleetRpc,
  private val kernelProjectId: String,
  private val log: (String) -> Unit,
) {
  private var modelId: String? = null

  fun load(fileId: RdFileIdNew, highlighterId: Long, onResult: (List<QuickFix>) -> Unit) {
    discard()
    rpc.call(
      SERVICE,
      "loadQuickFixes",
      buildJsonObject {
        put("projectId", project())
        put("fileId", virtualFileIdJson(fileId))
        put("highlighterId", highlighterId)
      },
    ) { result ->
      // Null: the highlighter is gone or has no fixes.
      val model = result as? JsonObject ?: return@call onResult(emptyList())
      modelId = model.getValue("quickFixModelId").jsonPrimitive.content
      val fixes = parseQuickFixes(model.getValue("quickFixes").jsonArray)
      log("Quick fixes for highlighter $highlighterId: ${fixes.size}")
      onResult(fixes)
    }
  }

  fun execute(intentionId: String) {
    val id = modelId ?: return log("No quick fix model; $intentionId not run")
    modelId = null
    rpc.call(
      SERVICE,
      "executeQuickFix",
      buildJsonObject {
        put("projectId", project())
        put("quickFixModelId", id)
        put("intentionId", intentionId)
      },
    )
  }

  fun discard() {
    val id = modelId ?: return
    modelId = null
    rpc.call(
      SERVICE,
      "discardQuickFixModel",
      buildJsonObject {
        put("projectId", project())
        put("quickFixModelId", id)
      },
    )
  }

  private fun project() = buildJsonObject { put("id", kernelProjectId) }

  private companion object {
    const val SERVICE = "com.intellij.platform.problemsView.shared.ProblemsViewApi"
  }
}

/** `QuickFixDto` JSON: `[{"text": …, "familyName": …, "intentionId": …, "options": […]}]`. */
internal fun parseQuickFixes(array: JsonArray): List<QuickFix> = array.map { element ->
  val fix = element.jsonObject
  QuickFix(
    text = fix.getValue("text").jsonPrimitive.content,
    intentionId = fix.getValue("intentionId").jsonPrimitive.content,
    options = (fix["options"] as? JsonArray)?.let(::parseQuickFixes).orEmpty(),
  )
}

/**
 * A file's `VirtualFileId` JSON as JetBrains Client sends it (`FrontendVirtualFileRpcSerializer`:
 * the editor's `RdFileId` written by rd's polymorphic serializer, as Base64). Seen from the backend
 * for a file with ids 7398:
 *
 * | Bytes (little-endian) | Value                                       |
 * |-----------------------|---------------------------------------------|
 * | `444ae0d7 0381ab07`   | `RdFileIdNew`'s type id                     |
 * | `10000000`            | 16, the body's size                         |
 * | `e61c0000 e61c0000`   | backendId, frontendId (7398)                |
 * | `4a59172e a2010000`   | managingFsCreationTimestamp (1796069611850) |
 * | 8 zero bytes          | always zero in what the backend sent        |
 *
 * ponytail: the bytes are written by hand from that sample; read rd's `RdFileId` serializer if the
 * backend refuses them.
 */
internal fun virtualFileIdJson(fileId: RdFileIdNew): JsonObject {
  val bytes =
    ByteBuffer.allocate(40)
      .order(ByteOrder.LITTLE_ENDIAN)
      .putLong(RD_FILE_ID_NEW_TYPE)
      .putInt(16)
      .putInt(fileId.backendId)
      .putInt(fileId.frontendId)
      .putLong(fileId.managingFsCreationTimestamp)
      .putLong(0)
      .putInt(0)
      .array()
  return buildJsonObject { put("serializedValue", Base64.getEncoder().encodeToString(bytes)) }
}

/** The file of a `VirtualFileId` JSON ([virtualFileIdJson]'s inverse); null for another kind. */
internal fun fileIdOf(json: JsonElement): RdFileIdNew? {
  val blob =
    ((json as? JsonObject)?.get("serializedValue") as? JsonPrimitive)?.contentOrNull ?: return null
  val bytes = ByteBuffer.wrap(Base64.getDecoder().decode(blob)).order(ByteOrder.LITTLE_ENDIAN)
  if (bytes.remaining() < 28 || bytes.getLong() != RD_FILE_ID_NEW_TYPE) return null
  bytes.getInt()
  return RdFileIdNew(bytes.getInt(), bytes.getInt(), bytes.getLong())
}

private const val RD_FILE_ID_NEW_TYPE = 0x07ab8103d7e04a44L
