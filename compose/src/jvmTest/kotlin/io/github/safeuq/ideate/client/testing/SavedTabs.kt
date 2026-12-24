package io.github.safeuq.ideate.client.testing

import io.github.safeuq.ideate.client.session.JetBrainsWorkspace
import io.github.safeuq.ideate.client.session.OpenEditors
import io.github.safeuq.ideate.client.session.SplitTree
import io.github.safeuq.ideate.client.session.WorkspaceTab
import io.github.safeuq.ideate.client.session.WorkspaceWindow

/** The saved tabs of an editor area that isn't split. */
internal fun JetBrainsWorkspace.readTabs(projectId: String): List<WorkspaceTab>? =
  read(projectId)?.parts()?.single()?.tabs

internal fun JetBrainsWorkspace.save(projectId: String, tabs: List<WorkspaceTab>) =
  save(projectId, SplitTree.Part(WorkspaceWindow(tabs)))

internal fun OpenEditors.Slot.savedTabs(projectId: String): List<WorkspaceTab>? =
  readTabs(projectId)?.parts()?.single()?.tabs

internal fun OpenEditors.Slot.saveTabs(projectId: String, tabs: List<WorkspaceTab>) =
  saveTabs(projectId, SplitTree.Part(WorkspaceWindow(tabs)))
