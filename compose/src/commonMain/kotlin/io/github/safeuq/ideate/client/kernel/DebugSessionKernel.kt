package io.github.safeuq.ideate.client.kernel

import fleet.rpc.RemoteApiDescriptor
import fleet.rpc.RemoteKind
import kotlinx.serialization.builtins.nullable
import kotlinx.serialization.builtins.serializer
import kotlinx.serialization.json.JsonElement

/**
 * The fields of a debug session's messages that are streams. A `Deferred` (`showTab`) is a stream
 * of one element on the wire (`DeferredSerializer`), so it is read as one.
 */
private val sessionStreams =
  RemoteKind.Data(
    JsonWithFlowsSerializer(
      setOf(
        "eventFlow",
        "sessionEvents",
        "pausedInfo",
        "showTab",
        "currentStateMessageFlow",
        "breakpointsMutedFlow",
        "isStarting",
        "processDescriptor",
        "stateFlow",
        "areRenderersMutedFlow",
      ),
      signalKeys = setOf("restartRequest"),
    ),
  )

/** IntelliJ's `XDebuggerManagerApi`, the methods for sessions (FrontendXDebuggerManager). */
internal val DebugSessionsApiDescriptor: RemoteApiDescriptor<DebuggerJsonApi> =
  DebuggerApiDescriptor(
    "$DEBUGGER_RPC_PACKAGE.XDebuggerManagerApi",
    mapOf(
      signature("sessions", sessionStreams, "projectId" to debuggerJson),
      signature(
        "sessionTabSelected",
        debuggerUnit,
        "projectId" to debuggerJson,
        "sessionId" to debuggerJson,
      ),
      signature("sessionTabClosed", debuggerUnit, "descriptorId" to debuggerJson),
    ),
  )

private val boolean = RemoteKind.Data(Boolean.serializer())

/** IntelliJ's `XDebugSessionApi`: Resume, Pause, the steps, the current frame and the threads. */
internal val DebugSessionApiDescriptor: RemoteApiDescriptor<DebuggerJsonApi> =
  DebuggerApiDescriptor(
    "$DEBUGGER_RPC_PACKAGE.XDebugSessionApi",
    mapOf(
      signature("resume", debuggerUnit, "sessionId" to debuggerJson),
      signature(
        "muteBreakpoints",
        debuggerUnit,
        "sessionDataId" to debuggerJson,
        "muted" to boolean,
      ),
      signature("pause", debuggerUnit, "sessionId" to debuggerJson),
      signature(
        "stepOver",
        debuggerUnit,
        "sessionId" to debuggerJson,
        "ignoreBreakpoints" to boolean,
      ),
      signature("stepInto", debuggerUnit, "sessionId" to debuggerJson),
      signature("forceStepInto", debuggerUnit, "sessionId" to debuggerJson),
      signature(
        "computeSmartStepTargets",
        RemoteKind.Data(JsonElement.serializer().nullable),
        "sessionId" to debuggerJson,
      ),
      signature("smartStepInto", debuggerUnit, "smartStepTargetId" to debuggerJson),
      signature("smartStepIntoEmpty", debuggerUnit, "sessionId" to debuggerJson),
      signature(
        "runToPosition",
        debuggerUnit,
        "sessionId" to debuggerJson,
        "sourcePositionDto" to debuggerJson,
        "ignoreBreakpoints" to boolean,
      ),
      signature("stepOut", debuggerUnit, "sessionId" to debuggerJson),
      signature(
        "setCurrentStackFrame",
        debuggerUnit,
        "sessionId" to debuggerJson,
        "suspendContextId" to debuggerJson,
        "executionStackId" to debuggerJson,
        "frameId" to debuggerJson,
        "isTopFrame" to boolean,
      ),
      signature(
        "computeExecutionStacks",
        RemoteKind.Flow(sessionStreams, nullable = false),
        "suspendContextId" to debuggerJson,
      ),
      signature(
        "createDocument",
        RemoteKind.Data(JsonWithFlowsSerializer(setOf("expressionFlow")).nullable),
        "frontendDocumentId" to debuggerJson,
        "sessionId" to debuggerJson,
        "expression" to debuggerJson,
        "sourcePosition" to debuggerJson,
        "evaluationMode" to debuggerJson,
      ),
    ),
  )

/** IntelliJ's `XDebuggerEvaluatorApi`: an expression's value in a frame. */
internal val DebuggerEvaluatorApiDescriptor: RemoteApiDescriptor<DebuggerJsonApi> =
  DebuggerApiDescriptor(
    "$DEBUGGER_RPC_PACKAGE.XDebuggerEvaluatorApi",
    mapOf(
      signature(
        "evaluateXExpression",
        RemoteKind.Deferred(
          RemoteKind.Data(
            JsonWithFlowsSerializer(
              // A `Deferred` is on the wire what a stream with one element is.
              setOf(
                "presentation",
                "fullValueEvaluator",
                "canBeModified",
                "descriptor",
                "canNavigateToTypeSource",
                "pinToTopData",
                "canMarkValue",
                "valueMark",
                "rendererFlow",
                "applicableRenderersFlow",
              ),
            ),
          ),
          nullable = false,
        ),
        "frameId" to debuggerJson,
        "expression" to debuggerJson,
        "position" to debuggerJson,
        "origin" to debuggerJson,
      ),
      signature(
        "expressionInfoAtOffset",
        RemoteKind.Data(JsonElement.serializer().nullable),
        "frameId" to debuggerJson,
        "documentId" to debuggerJson,
        "offset" to RemoteKind.Data(Int.serializer()),
        "sideEffectsAllowed" to boolean,
      ),
    ),
  )

/** IntelliJ's `XExecutionStackApi`: a thread's frames, and Reset Frame. */
internal val ExecutionStackApiDescriptor: RemoteApiDescriptor<DebuggerJsonApi> =
  DebuggerApiDescriptor(
    "$DEBUGGER_RPC_PACKAGE.XExecutionStackApi",
    mapOf(
      signature(
        "computeStackFrames",
        RemoteKind.Flow(sessionStreams, nullable = false),
        "executionStackId" to debuggerJson,
        "firstFrameIndex" to RemoteKind.Data(Int.serializer()),
        "config" to debuggerJson,
      ),
      signature("canDrop", boolean, "sessionId" to debuggerJson, "stackFrameId" to debuggerJson),
      signature(
        "dropFrame",
        debuggerUnit,
        "sessionId" to debuggerJson,
        "stackFrameId" to debuggerJson,
      ),
    ),
  )

/** IntelliJ's `XValueApi`: a frame's variables, and a value's children. */
internal val ValueApiDescriptor: RemoteApiDescriptor<DebuggerJsonApi> =
  DebuggerApiDescriptor(
    "$DEBUGGER_RPC_PACKAGE.XValueApi",
    mapOf(
      signature(
        "computeChildren",
        RemoteKind.Flow(
          RemoteKind.Data(
            JsonWithFlowsSerializer(
              setOf(
                "textProvider",
                "canBeModified",
                "descriptor",
                "canNavigateToTypeSource",
                "pinToTopData",
                "canMarkValue",
                "valueMark",
                "rendererFlow",
                "applicableRenderersFlow",
              ),
              signalKeys = setOf("addNextChildren"),
            ),
          ),
          nullable = false,
        ),
        "id" to debuggerJson,
      ),
      signature(
        "computeExpression",
        RemoteKind.Data(JsonElement.serializer().nullable),
        "xValueId" to debuggerJson,
      ),
      signature(
        "computeInlineData",
        RemoteKind.Data(JsonWithFlowsSerializer(setOf("sourcePositionsFlow")).nullable),
        "xValueId" to debuggerJson,
      ),
      signature(
        "computeSourcePosition",
        RemoteKind.Data(JsonElement.serializer().nullable),
        "xValueId" to debuggerJson,
      ),
      signature(
        "evaluateFullValue",
        RemoteKind.Flow(debuggerJson, nullable = false),
        "evaluatorId" to debuggerJson,
      ),
    ),
  )

/** IntelliJ's `XDebuggerValueMarkupApi`: Mark Object. */
internal val DebuggerValueMarkupApiDescriptor: RemoteApiDescriptor<DebuggerJsonApi> =
  DebuggerApiDescriptor(
    "$DEBUGGER_RPC_PACKAGE.XDebuggerValueMarkupApi",
    mapOf(
      signature(
        "markValue",
        debuggerUnit,
        "xValueId" to debuggerJson,
        "markerDto" to debuggerJson,
      ),
      signature("unmarkValue", debuggerUnit, "xValueId" to debuggerJson),
    ),
  )

/** IntelliJ's `XDebuggerValueModifierApi`: Set Value. */
internal val DebuggerValueModifierApiDescriptor: RemoteApiDescriptor<DebuggerJsonApi> =
  DebuggerApiDescriptor(
    "$DEBUGGER_RPC_PACKAGE.XDebuggerValueModifierApi",
    mapOf(
      signature(
        "setValue",
        RemoteKind.Deferred(debuggerJson, nullable = false),
        "xValueId" to debuggerJson,
        "xExpressionDto" to debuggerJson,
      ),
      signature(
        "initialValueEditorText",
        RemoteKind.Data(String.serializer().nullable),
        "xValueId" to debuggerJson,
      ),
    ),
  )

/**
 * IntelliJ's `XDebuggerNavigationApi`: the backend itself opens the place, as for a click there.
 */
internal val DebuggerNavigationApiDescriptor: RemoteApiDescriptor<DebuggerJsonApi> =
  DebuggerApiDescriptor(
    "$DEBUGGER_RPC_PACKAGE.XDebuggerNavigationApi",
    listOf("navigateToXValue", "navigateToXValueType").associate {
      signature(
        it,
        RemoteKind.Deferred(RemoteKind.Data(Boolean.serializer()), nullable = false),
        "xValueId" to debuggerJson,
      )
    },
  )

/** IntelliJ's `JavaDebuggerLuxActionsApi`: dialogs the backend opens and draws itself. */
internal val JavaDebuggerActionsApiDescriptor: RemoteApiDescriptor<DebuggerJsonApi> =
  DebuggerApiDescriptor(
    "com.intellij.java.debugger.impl.shared.rpc.JavaDebuggerLuxActionsApi",
    mapOf(
      signature("showCreateRendererDialog", debuggerUnit, "xValueId" to debuggerJson),
      signature("showInstancesDialog", debuggerUnit, "xValueId" to debuggerJson),
      signature(
        "showCalculateRetainedSizeDialog",
        debuggerUnit,
        "xValueId" to debuggerJson,
        "nodeName" to RemoteKind.Data(String.serializer()),
      ),
      signature("showCustomizeDataViewsDialog", debuggerUnit, "projectId" to debuggerJson),
    ),
  )

/** IntelliJ's `JavaDebuggerSessionApi`: only what the menu of a value needs. */
internal val JavaDebuggerSessionApiDescriptor: RemoteApiDescriptor<DebuggerJsonApi> =
  DebuggerApiDescriptor(
    "com.intellij.java.debugger.impl.shared.rpc.JavaDebuggerSessionApi",
    mapOf(
      signature(
        "setRenderer",
        debuggerUnit,
        "rendererId" to RemoteKind.Data(JsonElement.serializer().nullable),
        "xValueIds" to debuggerJson,
      ),
      signature(
        "muteRenderers",
        debuggerUnit,
        "sessionId" to debuggerJson,
        "state" to boolean,
      ),
    ),
  )

/** IntelliJ's `XDebugSessionTabApi`: when to show a session's tab, and when it paused. */
internal val DebugSessionTabApiDescriptor: RemoteApiDescriptor<DebuggerJsonApi> =
  DebuggerApiDescriptor(
    "$DEBUGGER_RPC_PACKAGE.XDebugSessionTabApi",
    mapOf(
      signature(
        "sessionTabInfo",
        RemoteKind.Flow(sessionStreams, nullable = false),
        "sessionDataId" to debuggerJson,
      ),
    ),
  )

/**
 * IntelliJ's `ProcessHandlerApi` (platform/execution-impl/.../rpc/ProcessHandlerApi.kt): Stop,
 * Disconnect, and the second Stop. The first two answer with a `Deferred` exit code, left unread.
 */
internal val ProcessHandlerApiDescriptor: RemoteApiDescriptor<DebuggerJsonApi> =
  DebuggerApiDescriptor(
    "com.intellij.execution.rpc.ProcessHandlerApi",
    mapOf(
      signature("destroyProcess", debuggerJson, "handlerId" to debuggerJson),
      signature("detachProcess", debuggerJson, "handlerId" to debuggerJson),
      signature("killProcess", debuggerUnit, "handlerId" to debuggerJson),
    ),
  )

/** The services a debug session needs. */
internal class DebugApis(
  val manager: DebuggerJsonApi,
  val session: DebuggerJsonApi,
  val stack: DebuggerJsonApi,
  val value: DebuggerJsonApi,
  val tab: DebuggerJsonApi,
  val process: DebuggerJsonApi,
  val evaluator: DebuggerJsonApi,
  val modifier: DebuggerJsonApi,
  val navigation: DebuggerJsonApi,
  val javaActions: DebuggerJsonApi,
  val javaSession: DebuggerJsonApi,
  val markup: DebuggerJsonApi,
)
