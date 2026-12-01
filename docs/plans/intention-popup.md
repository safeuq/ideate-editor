# The Alt+Enter list (pending row 102)

Started 2026-12-01 07:26 IST.

## What happens (seen on be33, 263.7307.200)

Alt+Enter, the editor menu's "Show Context Actions" and the hover popup's "More actions" all run the backend action
`ShowIntentionActions` at the caret (`ClientSession.runEditorAction`). The backend answers with a list popup, a
`BeAbstractPopup` with `WizardPopupContent` / `StepPopupContent` and one `BeListPopupLine` per row, which Ideate's
`BackendPopups.showList` already turns into a `PopupList`:

```
Backend list popup '': Initialize variable 'gre', Create switch statement, Enable option 'Inferred annotations' for 'Annotations' inlay hints
```

This is also JetBrains Client's path: the list is not a frontend popup, it comes through `ThinClientPopupsHost` and
`WizardPopupProvider` / `DefaultLineStep` (`intellij.rd.ui.jar`) [bytecode].

So the list existed already. Three things were wrong:

| # | Problem | Cause | Change |
|---|---|---|---|
| 1 | The list showed at the top of the window, not at the caret | the popup's `context` is `BePopupPositionEditorContext(editorId, position)` (or `BePopupPositionEditorAnchorContext(anchor, editorId, position)`), which `anchorOf` didn't know, so the no-anchor fallback (top centre) was used | `BackendPopup.atCaret`; `ClientScreen` passes such popups to the main `EditorView` (`caretPopup`), which draws them under the caret line at the caret column as the usages popup is drawn (`CaretBackendPopups` in `popup/BackendPopupView.kt`), and a click outside cancels |
| 2 | A click on "Initialize variable 'gre'" opened an empty submenu and ran nothing | every intention row has a submenu (its options: fix all, edit inspection settings, …), `hasSubstep = true`, and Ideate opened the submenu for any row that had one | as IntelliJ's `ListPopupImpl.handleFinalChoices`: a click on the row or Enter is a final choice even with a submenu (only the row's arrow opens it), so `BackendPopups.choose` fires the row's `signal`; if the backend answers with a `nextStep` (a row that is only a group) that step is shown |
| 3 | "Show Context Actions" disabled in the editor menu | it was in `ActionMenus.UNSHOWN_ACTIONS` (its popup was thought not to reach Ideate), and the local fallback menu had `enabled = false` | removed from the set; the local item runs `ShowIntentionActions` |

Also: the hover popup's "More actions ⌥⏎" link is back (row 44 C had left it out on the wrong belief that there was
no list).

## Checked live (be33, Main.java, `gre` with "Variable 'gre' might not have been initialized")

- Alt+Enter: the list opened in its own popup at the editor (no "placed by" log line, so the context was an editor
  one), rows "Initialize variable 'gre'" (red bulb), separator, "Create switch statement", "Enable option …".
- A click on "Initialize variable 'gre'": `chose 'Initialize variable 'gre''`, and the backend's file got
  `Object gre = null;`.
- The run widget's More Actions and the project widget's list still open and list their rows (neither has a row with
  a submenu, so the group-row case of change 2 is not checked live; noted below).

## Open

- A list row that is only a submenu (an action group, `hasSubstep` with no action of its own): now its signal fires
  first and its `nextStep` is shown if the backend sends one. Not seen live; if such a row stops opening its
  submenu, set `isExpanded` for it as before (the old code in `choose`).
- The row's arrow (open the options submenu without running the row) isn't drawn; IntelliJ shows ▸ at the right.
- Keys in the list (Up, Down, Enter) need the popup window to have the keyboard; the agent MCP sends keys to the main
  window, so they were not checked by the agent.
- Step 2 of row 102: the light bulb in the gutter at the caret line.
