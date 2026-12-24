package io.github.safeuq.ideate.client.ui.keymap

/**
 * Frontend actions of JetBrains Client that Ideate doesn't have yet, by id, with the name of
 * IntelliJ's `ActionsBundle`: the backend doesn't register them, so their shortcut would do nothing
 * without a word. An action leaves this list in the commit that brings it (MissingActionsTest). Not
 * here: actions whose key does its usual work without them, e.g. `Console.Execute` (Enter). The
 * whole list: docs/plans/frontend-actions.md.
 */
internal val MISSING_ACTIONS: Map<String, String> = buildMap {
  put("RecentFiles", "Recent Files")
  put("RecentLocations", "Recent Locations")
  put("Switcher", "Switcher")
  put("QuickJavaDoc", "Quick Documentation")
  put("NextEditorTab", "Select Next Tab in Multi-Editor File")
  put("PreviousEditorTab", "Select Previous Tab in Multi-Editor File")
  put("OpenInRightSplit", "Open in Right Split")
  put("EditSourceInNewWindow", "Open Tab in New Window")
  put("HideActiveWindow", "Hide Active Tool Window")
  put("HideAllWindows", "Hide All Tool Windows")
  put("JumpToLastWindow", "Jump to Last Tool Window")
  put("MaximizeToolWindow", "Maximize Tool Window")
  put("ResizeToolWindowLeft", "Stretch to Left")
  put("ResizeToolWindowRight", "Stretch to Right")
  put("ResizeToolWindowUp", "Stretch to Top")
  put("ResizeToolWindowDown", "Stretch to Bottom")
  put("RestoreDefaultLayout", "Restore Current Layout")
  put("ExpandRegionRecursively", "Expand Recursively")
  put("CollapseRegionRecursively", "Collapse Recursively")
  for (level in 1..5) {
    put("ExpandToLevel$level", "Expand to Level $level")
    put("ExpandAllToLevel$level", "Expand All to Level $level")
  }
  put("EditorAddCaretPerSelectedLine", "Add Carets to Ends of Selected Lines")
  put("EditorToggleInsertState", "Toggle Insert/Overwrite")
  put("ZoomInIdeAction", "Zoom In IDE")
  put("ZoomOutIdeAction", "Zoom Out IDE")
  put("ResetIdeScaleAction", "Reset IDE Scale")
  put("EditorIncreaseFontSizeGlobal", "Increase Font Size in All Editors")
  put("EditorDecreaseFontSizeGlobal", "Decrease Font Size in All Editors")
  put("QuickChangeScheme", "Quick Switch Scheme")
  put("ShowNavBar", "Jump to Navigation Bar")
  put("SelectIn", "Select In")
  put("ShowFilePath", "File Path")
  put("ForceStepOver", "Force Step Over")
  put("QuickEvaluateExpression", "Quick Evaluate Expression")
  put("ToggleTemporaryLineBreakpoint", "Toggle Temporary Line Breakpoint")
}
