package io.github.safeuq.ideate.client.kernel

import fleet.rpc.ParameterDescriptor
import fleet.rpc.RemoteApi
import fleet.rpc.RemoteApiDescriptor
import fleet.rpc.RemoteKind
import fleet.rpc.RpcSignature
import fleet.rpc.core.FlowSerializer
import fleet.rpc.core.SendChannelSerializer
import kotlinx.coroutines.channels.SendChannel
import kotlinx.coroutines.flow.Flow
import kotlinx.serialization.KSerializer
import kotlinx.serialization.builtins.nullable
import kotlinx.serialization.builtins.serializer
import kotlinx.serialization.encoding.Decoder
import kotlinx.serialization.encoding.Encoder
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

/**
 * JSON from the backend whose `RpcFlow` fields are live streams. On the wire an `RpcFlow` is only a
 * stream UID (`"state": "q1v6l0c4r0s8e5a2n7d3"`); the RPC client opens the stream when that field
 * is read with its flow serializer, so [JsonWithFlowsSerializer] reads every field named in its
 * keys that way. [json] keeps the UID; [flows] maps it to the stream.
 */
class JsonWithFlows(
  val json: JsonElement,
  val flows: Map<String, Flow<JsonWithFlows>>,
  private val signals: Map<String, SendChannel<Unit>> = emptyMap(),
) {
  fun flow(uid: JsonElement?): Flow<JsonWithFlows>? =
    (uid as? JsonPrimitive)?.takeIf { it.isString }?.let { flows[it.content] }

  fun signal(uid: JsonElement?): SendChannel<Unit>? =
    (uid as? JsonPrimitive)?.takeIf { it.isString }?.let { signals[it.content] }
}

/**
 * Reads [JsonWithFlows]: fields named in [flowKeys] as streams of the same kind (their elements may
 * hold flows too, e.g. a `BreakpointAdded` event's `XBreakpointDto.state`), fields named in
 * [channelKeys] (a `SendChannel` the backend waits on, e.g. `selectionCallback`) as channels that
 * are closed at once: Ideate never answers them, and closing tells the backend so. Fields named in
 * [signalKeys] are channels too, kept open for [JsonWithFlows.signal], e.g. `addNextChildren`.
 */
@Suppress("DEPRECATION")
class JsonWithFlowsSerializer(
  private val flowKeys: Set<String>,
  private val channelKeys: Set<String> = emptySet(),
  private val signalKeys: Set<String> = emptySet(),
) : KSerializer<JsonWithFlows> {
  override val descriptor = JsonElement.serializer().descriptor

  override fun deserialize(decoder: Decoder): JsonWithFlows {
    val json = JsonElement.serializer().deserialize(decoder)
    val flows = mutableMapOf<String, Flow<JsonWithFlows>>()
    val signals = mutableMapOf<String, SendChannel<Unit>>()
    fun walk(element: JsonElement) {
      when (element) {
        is JsonObject ->
          element.forEach { (key, value) ->
            val uid = (value as? JsonPrimitive)?.takeIf { it.isString }
            when {
              uid != null && key in flowKeys ->
                flows[uid.content] = Json.decodeFromJsonElement(FlowSerializer(this), uid)
              uid != null && key in channelKeys ->
                Json.decodeFromJsonElement(
                    SendChannelSerializer(JsonElement.serializer()),
                    uid,
                  )
                  .close()
              uid != null && key in signalKeys ->
                signals[uid.content] =
                  Json.decodeFromJsonElement(SendChannelSerializer(Unit.serializer()), uid)
              else -> walk(value)
            }
          }
        is JsonArray -> element.forEach(::walk)
        else -> Unit
      }
    }
    // The RPC client binds its serialization context only while this runs, so every stream is
    // opened here and not later.
    walk(json)
    return JsonWithFlows(json, flows, signals)
  }

  override fun serialize(encoder: Encoder, value: JsonWithFlows) =
    JsonElement.serializer().serialize(encoder, value.json)
}

/** A client-only API whose methods take and return JSON, called by name. */
class DebuggerJsonApi(private val proxy: suspend (String, Array<Any?>) -> Any?) : RemoteApi<Unit> {
  suspend fun call(method: String, vararg args: Any?): Any? = proxy(method, arrayOf(*args))
}

internal class DebuggerApiDescriptor(
  private val fqn: String,
  private val signatures: Map<String, RpcSignature>,
) : RemoteApiDescriptor<DebuggerJsonApi> {
  override fun getSignature(methodName: String): RpcSignature =
    signatures[methodName] ?: error("$fqn has no $methodName")

  override fun clientStub(proxy: suspend (String, Array<Any?>) -> Any?) = DebuggerJsonApi(proxy)

  override fun getApiFqn() = fqn

  override suspend fun call(impl: DebuggerJsonApi, methodName: String, args: Array<Any?>): Any? =
    error("$fqn is a client only")
}

internal val debuggerJson = RemoteKind.Data(JsonElement.serializer())
internal val debuggerUnit = RemoteKind.Data(Unit.serializer())

internal fun signature(
  name: String,
  returns: RemoteKind,
  vararg parameters: Pair<String, RemoteKind>,
) =
  name to
    RpcSignature(
      name,
      parameters.map { ParameterDescriptor(it.first, it.second) }.toTypedArray(),
      returns,
    )

internal const val DEBUGGER_RPC_PACKAGE = "com.intellij.platform.debugger.impl.rpc"

/**
 * IntelliJ's `XDebuggerManagerApi` (platform/xdebugger-impl/rpc/.../XDebuggerManagerApi.kt):
 * `initialize(projectId, XFrontendDebuggerCapabilities)` and `getBreakpoints(projectId):
 * XBreakpointsSetDto` (its `breakpointEvents` and each breakpoint's `state` are flows).
 */
internal val XDebuggerManagerApiDescriptor: RemoteApiDescriptor<DebuggerJsonApi> =
  DebuggerApiDescriptor(
    "$DEBUGGER_RPC_PACKAGE.XDebuggerManagerApi",
    mapOf(
      signature(
        "initialize",
        debuggerUnit,
        "projectId" to debuggerJson,
        "capabilities" to debuggerJson,
      ),
      signature(
        "getBreakpoints",
        RemoteKind.Data(JsonWithFlowsSerializer(setOf("breakpointEvents", "state"))),
        "projectId" to debuggerJson,
      ),
    ),
  )

/**
 * IntelliJ's `XBreakpointTypeApi` (platform/xdebugger-impl/rpc/.../XBreakpointTypeApi.kt):
 * `getBreakpointTypeList`, `getBreakpointsInfo`, `toggleLineBreakpoint`, `removeBreakpoint`, and
 * `addBreakpointThroughLux`, whose dialog the backend paints and which answers once it closed.
 * `getBreakpointTypeList`'s `breakpointTypesFlow` stays a plain UID: the types are read once.
 */
internal val XBreakpointTypeApiDescriptor: RemoteApiDescriptor<DebuggerJsonApi> =
  DebuggerApiDescriptor(
    "$DEBUGGER_RPC_PACKAGE.XBreakpointTypeApi",
    mapOf(
      signature(
        "getBreakpointTypeList",
        RemoteKind.Data(JsonElement.serializer()),
        "project" to debuggerJson,
      ),
      signature(
        "getBreakpointsInfo",
        RemoteKind.Data(JsonElement.serializer().nullable),
        "projectId" to debuggerJson,
        "fileId" to debuggerJson,
        "start" to RemoteKind.Data(Int.serializer()),
        "endInclusive" to RemoteKind.Data(Int.serializer()),
      ),
      signature(
        "toggleLineBreakpoint",
        RemoteKind.Data(
          JsonWithFlowsSerializer(emptySet(), setOf("selectionCallback")).nullable,
        ),
        "projectId" to debuggerJson,
        "request" to debuggerJson,
      ),
      signature("removeBreakpoint", debuggerUnit, "breakpointId" to debuggerJson),
      signature(
        "addBreakpointThroughLux",
        RemoteKind.Deferred(
          RemoteKind.Data(JsonElement.serializer().nullable),
          nullable = false,
        ),
        "projectId" to debuggerJson,
        "typeId" to debuggerJson,
      ),
    ),
  )

/**
 * IntelliJ's `XDependentBreakpointManagerApi`: which breakpoint waits for which other one ("Disable
 * until"). `dependencyEvents` is a flow.
 */
internal val DependentBreakpointsApiDescriptor: RemoteApiDescriptor<DebuggerJsonApi> =
  DebuggerApiDescriptor(
    "$DEBUGGER_RPC_PACKAGE.XDependentBreakpointManagerApi",
    mapOf(
      signature(
        "breakpointDependencies",
        RemoteKind.Data(JsonWithFlowsSerializer(setOf("dependencyEvents"))),
        "projectId" to debuggerJson,
      ),
      signature("clearMasterBreakpoint", debuggerUnit, "breakpointId" to debuggerJson),
      signature(
        "setMasterDependency",
        debuggerUnit,
        "breakpointId" to debuggerJson,
        "masterBreakpointId" to debuggerJson,
        "isLeaveEnabled" to RemoteKind.Data(Boolean.serializer()),
      ),
    ),
  )

/**
 * The `XBreakpointApi` setters the balloon, the Breakpoints dialog and the logpoint box send (see
 * [XBreakpointApiDescriptor]).
 */
internal val BREAKPOINT_SETTERS =
  listOf(
    "setEnabled" to "enabled",
    "setSuspendPolicy" to "suspendPolicy",
    "setConditionEnabled" to "enabled",
    "setConditionExpression" to "condition",
    "setLogMessage" to "enabled",
    "setLogStack" to "enabled",
    "setLogExpressionEnabled" to "enabled",
    "setLogExpressionObject" to "logExpression",
    "setTemporary" to "isTemporary",
    "setPlacement" to "placement",
    "setUserDescription" to "description",
    "setGroup" to "group",
  )

/** `XBreakpointApi.createDocument`'s parameters, in order. */
internal val CREATE_DOCUMENT_PARAMETERS =
  listOf("frontendDocumentId", "breakpointId", "expression", "sourcePosition", "evaluationMode")

/**
 * IntelliJ's `XBreakpointApi` (platform/xdebugger-impl/rpc/.../XBreakpointApi.kt), its setters:
 * `setX(breakpointId: XBreakpointId, requestId: Long, value)`, the value as JSON (a Boolean, a
 * `SuspendPolicy` name or an `XExpressionDto?`). Also `createDocument(frontendDocumentId,
 * breakpointId, expression, sourcePosition, evaluationMode): XExpressionDocumentDto?`, whose
 * `expressionFlow` is a flow (session/ExpressionDocuments.kt), the group new breakpoints go to, and
 * a breakpoint's place after an edit (session/BreakpointMoves.kt).
 */
internal val XBreakpointApiDescriptor: RemoteApiDescriptor<DebuggerJsonApi> =
  DebuggerApiDescriptor(
    "$DEBUGGER_RPC_PACKAGE.XBreakpointApi",
    BREAKPOINT_SETTERS.associate { (method, value) ->
      signature(
        method,
        debuggerUnit,
        "breakpointId" to debuggerJson,
        "requestId" to RemoteKind.Data(Long.serializer()),
        value to debuggerJson,
      )
    } +
      signature(
        "setLine",
        RemoteKind.Data(Boolean.serializer()),
        "breakpointId" to debuggerJson,
        "requestId" to RemoteKind.Data(Long.serializer()),
        "line" to RemoteKind.Data(Int.serializer()),
        "documentPatchVersion" to debuggerJson,
        "highlightRange" to debuggerJson,
      ) +
      signature(
        "updatePosition",
        RemoteKind.Data(Boolean.serializer()),
        "breakpointId" to debuggerJson,
        "requestId" to RemoteKind.Data(Long.serializer()),
        "documentPatchVersion" to debuggerJson,
        "highlightRange" to debuggerJson,
      ) +
      signature(
        "createDocument",
        RemoteKind.Data(JsonWithFlowsSerializer(setOf("expressionFlow")).nullable),
        *CREATE_DOCUMENT_PARAMETERS.map { it to debuggerJson }.toTypedArray(),
      ) +
      signature(
        "getDefaultGroup",
        RemoteKind.Data(String.serializer().nullable),
        "project" to debuggerJson,
      ) +
      signature(
        "setDefaultGroup",
        debuggerUnit,
        "project" to debuggerJson,
        "group" to RemoteKind.Data(String.serializer().nullable),
      ),
  )
