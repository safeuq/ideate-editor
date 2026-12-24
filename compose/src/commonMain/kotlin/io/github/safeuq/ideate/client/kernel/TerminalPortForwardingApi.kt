package io.github.safeuq.ideate.client.kernel

import fleet.rpc.RemoteApiDescriptor
import fleet.rpc.RemoteKind
import kotlinx.serialization.builtins.nullable
import kotlinx.serialization.json.JsonElement

/**
 * IntelliJ's `TerminalPortForwardingApi`
 * (plugins/terminal/src/.../block/reworked/session/rpc/TerminalPortForwardingApi.kt): the backend
 * makes its port, e.g. 8080, reachable on this device. `forwardPort` answers the port here, or null
 * when that failed; `events` first names the ports forwarded already, then each change.
 */
internal val TerminalPortForwardingApiDescriptor: RemoteApiDescriptor<DebuggerJsonApi> =
  DebuggerApiDescriptor(
    "org.jetbrains.plugins.terminal.block.reworked.session.rpc.TerminalPortForwardingApi",
    mapOf(
      signature("events", RemoteKind.Flow(debuggerJson, nullable = false)),
      signature(
        "forwardPort",
        RemoteKind.Data(JsonElement.serializer().nullable),
        "remotePort" to debuggerJson,
      ),
      signature("stopForwarding", debuggerUnit, "remotePort" to debuggerJson),
      signature(
        "persistPort",
        debuggerUnit,
        "projectId" to debuggerJson,
        "remotePort" to debuggerJson,
      ),
      signature(
        "deletePersistedPort",
        debuggerUnit,
        "projectId" to debuggerJson,
        "remotePort" to debuggerJson,
      ),
    ),
  )
