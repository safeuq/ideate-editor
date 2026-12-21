package io.github.safeuq.ideate.client.kernel

import fleet.rpc.RemoteApiDescriptor
import fleet.rpc.RemoteKind

private const val HYPERLINKS_RPC_PACKAGE = "org.jetbrains.plugins.terminal.hyperlinks.rpc"

/**
 * IntelliJ's `TerminalHyperlinksRemoteApi` (plugins/terminal/src/.../hyperlinks/rpc):
 * `createNewSession(TerminalCreateHyperlinksSessionRequest): TerminalHyperlinksSessionId` and
 * `closeSession(projectId, sessionId)`. JetBrains Client opens one session per terminal tab (traced
 * 2026-12-21, docs/plans/terminal-parity.md).
 */
internal val TerminalHyperlinksApiDescriptor: RemoteApiDescriptor<DebuggerJsonApi> =
  DebuggerApiDescriptor(
    "$HYPERLINKS_RPC_PACKAGE.TerminalHyperlinksRemoteApi",
    mapOf(
      signature("createNewSession", debuggerJson, "request" to debuggerJson),
      signature(
        "closeSession",
        debuggerUnit,
        "projectId" to debuggerJson,
        "sessionId" to debuggerJson,
      ),
    ),
  )

/**
 * IntelliJ's `TerminalHyperlinksSessionRemoteApi`: `getInputEventsSink` (the output text goes in as
 * `TerminalHyperlinksInputEvent`s), `getHyperlinkUpdatesChannel` (the links come back as
 * `TerminalHyperlinksOutputEvent`s), `handleHyperlinkClick`, and `findInvisibleHyperlinks` (a
 * `TerminalHoverLineRequest` in, the hovered line's `TerminalFilterResultInfoDto`s out).
 */
internal val TerminalHyperlinksSessionApiDescriptor: RemoteApiDescriptor<DebuggerJsonApi> =
  DebuggerApiDescriptor(
    "$HYPERLINKS_RPC_PACKAGE.TerminalHyperlinksSessionRemoteApi",
    mapOf(
      signature(
        "getInputEventsSink",
        RemoteKind.SendChannel(debuggerJson, nullable = false),
        "projectId" to debuggerJson,
        "sessionId" to debuggerJson,
      ),
      signature(
        "getHyperlinkUpdatesChannel",
        RemoteKind.ReceiveChannel(debuggerJson, nullable = false),
        "projectId" to debuggerJson,
        "sessionId" to debuggerJson,
      ),
      signature(
        "handleHyperlinkClick",
        debuggerUnit,
        "projectId" to debuggerJson,
        "sessionId" to debuggerJson,
        "event" to debuggerJson,
      ),
      signature(
        "findInvisibleHyperlinks",
        debuggerJson,
        "projectId" to debuggerJson,
        "sessionId" to debuggerJson,
        "request" to debuggerJson,
      ),
    ),
  )
