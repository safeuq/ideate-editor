package io.github.safeuq.ideate.client.kernel

import fleet.rpc.RemoteApiDescriptor
import fleet.rpc.RemoteKind

/**
 * Git4Idea's `GitWidgetApi`: `getWidgetState` is a flow of what the header's branch button says.
 */
internal val GitWidgetApiDescriptor: RemoteApiDescriptor<DebuggerJsonApi> =
  DebuggerApiDescriptor(
    "com.intellij.vcs.git.rpc.GitWidgetApi",
    mapOf(
      signature(
        "getWidgetState",
        RemoteKind.Flow(debuggerJson, nullable = false),
        "projectId" to debuggerJson,
        "selectedFile" to debuggerJson,
      ),
    ),
  )

/**
 * Git4Idea's `GitRepositoryApi`: `getRepositoriesEvents` is a flow of `GitRepositoryEvent`, first
 * every repository with its branches, then what changes; `forceSync` asks for all of it again.
 */
internal val GitRepositoryApiDescriptor: RemoteApiDescriptor<DebuggerJsonApi> =
  DebuggerApiDescriptor(
    "com.intellij.vcs.git.rpc.GitRepositoryApi",
    mapOf(
      signature(
        "getRepositoriesEvents",
        RemoteKind.Flow(debuggerJson, nullable = false),
        "projectId" to debuggerJson,
      ),
      signature("forceSync", debuggerUnit, "projectId" to debuggerJson),
    ),
  )

/**
 * Git4Idea's `GitUiSettingsApi`: Group by Directory without the rest of its setting, and Show Tags,
 * for which the backend also loads or hides the tags.
 */
internal val GitUiSettingsApiDescriptor: RemoteApiDescriptor<DebuggerJsonApi> =
  DebuggerApiDescriptor(
    "com.intellij.vcs.git.rpc.GitUiSettingsApi",
    mapOf(
      signature(
        "setGroupingByPrefix",
        debuggerUnit,
        "projectId" to debuggerJson,
        "groupByPrefix" to debuggerJson,
      ),
      signature(
        "setShowTags",
        debuggerUnit,
        "projectId" to debuggerJson,
        "showTags" to debuggerJson,
      ),
    ),
  )

/** Git4Idea's `GitIncomingOutgoingStateApi`: how many commits each branch has to pull and push. */
internal val GitIncomingOutgoingStateApiDescriptor: RemoteApiDescriptor<DebuggerJsonApi> =
  DebuggerApiDescriptor(
    "com.intellij.vcs.git.rpc.GitIncomingOutgoingStateApi",
    mapOf(
      signature(
        "syncState",
        RemoteKind.Flow(debuggerJson, nullable = false),
        "projectId" to debuggerJson,
      ),
    ),
  )
