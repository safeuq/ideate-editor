package io.github.safeuq.ideate.client.kernel

import fleet.rpc.RemoteApiDescriptor
import fleet.rpc.RemoteKind

/**
 * The fields of a debug session's messages that are streams. A `Deferred` (`showTab`) is a stream
 * of one element on the wire (`DeferredSerializer`), so it is read as one.
 */
private val sessionStreams =
  RemoteKind.Data(
    JsonWithFlowsSerializer(setOf("eventFlow", "sessionEvents", "pausedInfo", "showTab")),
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

/** IntelliJ's `XDebugSessionApi`: Resume and Pause. */
internal val DebugSessionApiDescriptor: RemoteApiDescriptor<DebuggerJsonApi> =
  DebuggerApiDescriptor(
    "$DEBUGGER_RPC_PACKAGE.XDebugSessionApi",
    mapOf(
      signature("resume", debuggerUnit, "sessionId" to debuggerJson),
      signature("pause", debuggerUnit, "sessionId" to debuggerJson),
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
  val tab: DebuggerJsonApi,
  val process: DebuggerJsonApi,
)
