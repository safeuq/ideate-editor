package io.github.safeuq.ideate.client.kernel

import fleet.rpc.RemoteApiDescriptor
import fleet.rpc.RemoteKind
import kotlinx.serialization.builtins.nullable
import kotlinx.serialization.builtins.serializer

/**
 * IntelliJ's `StructureTreeApi` (platform/structure-view-impl/src/.../StructureTreeApi.kt), the
 * calls the Physical tab needs: `createStructureViewModel(projectId, id, fileEditorId, fileId):
 * StructureViewModelDto?` (its `nodes` is a flow of `TreeNodesDto`), `structureViewModelDisposed`,
 * `setTreeActionState` (the File Structure popup's check boxes) and `navigateToElement`. For a file
 * with a Logical view the backend builds the Physical one here
 * (`BackendStructureTreeService.createStructureViewModel`), docs/structure-protocol.md.
 */
internal val StructureTreeApiDescriptor: RemoteApiDescriptor<DebuggerJsonApi> =
  DebuggerApiDescriptor(
    "com.intellij.platform.structureView.impl.StructureTreeApi",
    mapOf(
      signature(
        "createStructureViewModel",
        RemoteKind.Data(JsonWithFlowsSerializer(setOf("nodes", "deferredProviderNodes")).nullable),
        "projectId" to debuggerJson,
        "id" to debuggerJson,
        "fileEditorId" to debuggerJson,
        "fileId" to debuggerJson,
      ),
      signature(
        "structureViewModelDisposed",
        debuggerUnit,
        "projectId" to debuggerJson,
        "id" to debuggerJson,
      ),
      signature(
        "setTreeActionState",
        debuggerUnit,
        "projectId" to debuggerJson,
        "id" to debuggerJson,
        "actionName" to RemoteKind.Data(String.serializer()),
        "isEnabled" to RemoteKind.Data(Boolean.serializer()),
        "autoClicked" to RemoteKind.Data(Boolean.serializer()),
      ),
      signature(
        "navigateToElement",
        RemoteKind.Data(Boolean.serializer()),
        "projectId" to debuggerJson,
        "id" to debuggerJson,
        "elementId" to RemoteKind.Data(Int.serializer()),
      ),
    ),
  )
