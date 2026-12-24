package io.github.safeuq.ideate.client.kernel

import fleet.rpc.RemoteApiDescriptor
import fleet.rpc.RemoteKind
import kotlinx.serialization.builtins.serializer

/**
 * IntelliJ's `FileSwitcherApi` (platform/recentFiles/shared): the lists of Recent Files (⌘E) and
 * the Switcher (⌃Tab). `getRecentFileEvents(fileKind, projectId)` is a flow of `RecentFilesEvent`,
 * `updateRecentFilesBackendState(request)` takes a `RecentFilesBackendRequest`
 * (docs/plans/recent-files.md).
 */
internal val FileSwitcherApiDescriptor: RemoteApiDescriptor<DebuggerJsonApi> =
  DebuggerApiDescriptor(
    "com.intellij.platform.recentFiles.shared.FileSwitcherApi",
    mapOf(
      signature(
        "getRecentFileEvents",
        RemoteKind.Flow(debuggerJson, nullable = false),
        "fileKind" to debuggerJson,
        "projectId" to debuggerJson,
      ),
      signature(
        "updateRecentFilesBackendState",
        RemoteKind.Data(Boolean.serializer()),
        "request" to debuggerJson,
      ),
    ),
  )
