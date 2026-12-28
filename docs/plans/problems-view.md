# Plan: the Problems tool window and problems in the editor

Pending row 44 (intellij-backend-android `docs/pending.md`). Written 2026-11-26 by the
`intellij-fable` session. Nothing here is built yet.

## Goal

1. The **Problems** tool window with its **File** tab (problems of the file in the editor) and its
   **Project Errors** tab.
2. In the editor: marks on the scrollbar for each problem (IntelliJ's error stripe), the problem's
   text when the pointer rests on it, and the counter at the editor's top right corner (IntelliJ's
   inspection widget, "traffic light").

Wave underlines for errors and warnings are already drawn (`drawEffect` in `ui/EditorView.kt`,
`TextEffect.WAVE_UNDERSCORE`), so they are not part of this plan.

## What JetBrains Client does (decompiled, build 263.7307.200)

Sources are the client's own jars, decompiled with IntelliJ's Fernflower. Class names below are the
ones to mirror.

### The tool window is drawn by the client, not sent by the backend

The registry key `problems.view.split.enabled` is `true` by default on both sides:

| Where | Declaration |
|---|---|
| JetBrains Client | `intellij.frontend.split.customization.jar!META-INF/JetBrainsClientPlugin.xml`: `<registryKey key="problems.view.split.enabled" defaultValue="true" description="Enable split implementation of File, Project Errors and Code Analysis tabs in Problems View. Key needs to be set in both client and host."` |
| IntelliJ IDEA Ultimate (the backend) | `intellij.idea.ultimate.customization.jar!META-INF/plugin.xml`, same line |

With the key on, `ProblemsViewToolWindowContentReplacer` (`intellij.platform.problemView.frontend.jar`)
replaces the content of each tab of the tool window with id `Problems View` by a client-side panel,
picked by tab name through `FrontendProblemsViewContentProvider.matchesTabName`:

| Tab (bundle key, text) | Client panel | Where its rows come from |
|---|---|---|
| `problems.view.highlighting` = "File" | `FrontendHighlightingPanel` extends `HighlightingPanel` (id `CurrentFile`) | the highlighters the client already has for the selected editor's document |
| `problems.view.project` = "Project Errors" | `FrontendProjectErrorsPanel`, root `FrontendProblemsViewProjectErrorsRoot` | Fleet RPC `ProblemsViewApi.getProjectErrorsFlow` |

The backend's tool window list calls it id `Problems View`, title `Problems`, icon
`expui/toolwindows/problems.svg`, position BOTTOM (`docs/tool-windows.md`).

### File tab: problems are the document's highlighters that carry a `HighlightInfo`

`ProblemsViewHighlightingWatcher` (`intellij.platform.problemView.ui.jar`) listens to the document's
markup model and turns each highlighter into a `HighlightingProblem` when `isValid` holds:

```
info = HighlightInfo.fromRangeHighlighter(highlighter)
valid = info != null && info.description != null && info.severity.myVal >= level
        && !ProblemViewSuppressor.isSuppressedInProblemsView(highlighter)
```

On the wire the same data is `DefaultHighlighterModel.info: HighlightInfoModel?`
(`intellij.rd.ide.model.generated.jar`), in the per-project document markup Ideate already reads
(`docs/split-protocol.md`, "Highlighting in the editor"):

| `HighlightInfoModel` field | Type | Example |
|---|---|---|
| `type.severityId` | `String` | `ERROR`, `WARNING`, `WEAK WARNING`, `INFORMATION` |
| `type.severityVal` | `Int?` | IntelliJ's `HighlightSeverity.myVal`: ERROR 400, WARNING 300, WEAK WARNING 200, INFORMATION 10 |
| `type.attributesKey` | `TextAttributesKeyModel` | `ERRORS_ATTRIBUTES` |
| `description` | `String?` | `Cannot resolve symbol 'Strin'` |
| `tooltip` | `String?` | the same as HTML, `<html>Cannot resolve symbol 'Strin'</html>` |
| `inspectionId`, `toolId` | `String?` | `UnusedDeclaration` |
| `suppressOnErrorStripe` | `Boolean` | |
| `hasQuickFixes` | `Boolean` | |

The severities themselves (name, order, icon, count text) come once on
`HighlighterRegistrationHostModel.severities` as `HighlightSeverityModel(id, value, icon,
displayName, displayCapitalizedName, countMessageTemplate)`; Ideate ignores it today
(`docs/split-protocol.md`: "also gets `demoTextTagsMap`, `colorSettingsPage` and `severities`;
ignored").

How a row looks and sorts:

| What | Rule | Source |
|---|---|---|
| File row | file icon, name, then grey `  <parent folder, ~ for home>`, then grey `  N problems` (`problems.view.file.problems`: "1 problem" / "N problems") | `FileNode.update` |
| Problem row | severity icon, text, then grey ` :<line + 1>` | `ProblemNode.update` |
| Problem text | `info.description`; when it has a line break and does not start with `<html>`, only the first line plus `…` | `HighlightingProblem.getText` |
| Order with "sort by severity" on (the default) | severity value high to low, then line, then column, then text (natural compare) | `ProblemsViewNodeComparator.compareI`, `comparePosition` |
| Empty tree | no editor: "Open file in editor to see problems"; analysis running: "Analyzing <file name>"; none: "No problems in <file name>" | `HighlightingPanel`, `ProblemsViewBundle.properties` |
| Stripe button icon | `expui/toolwindows/problemsEmpty.svg` with no problems, `expui/toolwindows/problems.svg` with some | `ProblemsViewIconUpdater.getIcon` (`AllIcons.Toolwindows.ToolWindowProblemsEmpty` / `ToolWindowProblems`) |

### Project Errors tab: one Fleet RPC flow

`com.intellij.platform.problemsView.shared.ProblemsViewApi` (`intellij.platform.problemView.shared.jar`):

| Method | Arguments | Returns |
|---|---|---|
| `getProjectErrorsFlow` | `projectId: ProjectId` | `Flow<List<ProblemEventDto>>` |
| `loadQuickFixes` | `projectId`, `fileId: VirtualFileId`, a `Long` | `QuickFixModelDto?` |
| `executeQuickFix`, `discardQuickFixModel` | `projectId`, `quickFixModelId` | `Unit` |

`ProblemEventDto` is `Appeared`, `Disappeared` or `Updated`, each carrying a `ProblemDto`:

| DTO | Fields |
|---|---|
| `FileProblemDto` | `id: String`, `text: String`, `description: String?`, `icon: IconId`, `filePath: String`, `fileId: VirtualFileId`, `line: Int`, `column: Int` |
| `GenericProblemDto` | `id`, `text`, `description`, `icon` |

Empty text: `problems.view.project.empty` = "No errors found by the IDE".

### The counter at the editor's corner

`FrontendTrafficLightRenderer` (`intellij.rd.client.jar`, extends IntelliJ's `TrafficLightRenderer`)
takes the analysis state from the backend's daemon model for the editor: `state:
BackendDaemonStateEnum` (one value is `HIDDEN`), `highlightingProgressState:
BackendHighlightingProgressStateEnum`, `message`, `heavyProcessType`, and a `restart` signal. The
error counts per severity are counted on the client from the same highlighters
(`TrafficLightRenderer.errorCounts`).

### Not in IntelliJ: gutter marks for problems

Pending row 44 mentions "gutter marks". IntelliJ puts no icon in the gutter for an error or
warning; the gutter has line markers (run, override), which Ideate already draws. So this plan adds
none. To be confirmed with the user when the row is reported.

## Design

Names follow IntelliJ. All paths are under
`compose/src/commonMain/kotlin/io/github/safeuq/ideate/client/`.

### Phase 1: carry the problem with each highlight (session)

| File | Change |
|---|---|
| `session/SessionState.kt` | New `@Serializable data class HighlightInfo(severityId: String, severity: Int, description: String?, toolTip: String?, toolId: String?, inspectionId: String?, hasQuickFixes: Boolean, suppressOnErrorStripe: Boolean)`. `Highlight` gets `val info: HighlightInfo? = null`. New `@Serializable data class HighlightSeverity(id: String, value: Int, iconPaths: List<String>, displayName: String, countMessageTemplate: String?)`. `SessionState` gets `val severities: List<HighlightSeverity> = emptyList()`, sorted by `value`, highest first |
| `session/ClientSession.kt` | `RawHighlight` gets `info: HighlightInfo?`, filled in `HighlighterElement.toRaw()` from `(model as? DefaultHighlighterModel)?.info`; `severity` is `type.severityVal ?: 0`. The place that turns `RawHighlight` into `Highlight` passes `info` through. Where `HighlighterRegistrationHostModel` is created, advise `severities` and publish the list into `SessionState.severities` (icons through the existing `iconPaths`) |
| `session/ProblemsView.kt` (new) | Pure code, no rd types: `data class HighlightingProblem(highlightId: Long, offset: Int, line: Int, column: Int, text: String, description: String, severity: Int, severityId: String, hasQuickFixes: Boolean)`; `fun highlightingProblems(file: EditorFile, level: Int): List<HighlightingProblem>` applying `ProblemsViewHighlightingWatcher.isValid` (description not null, `severity >= level`) and `HighlightingProblem.getText`; `val ProblemsViewNodeComparator: Comparator<HighlightingProblem>` as in the table above. `line` and `column` are 0-based, counted in `file.text` |

To confirm while building, and write into `docs/split-protocol.md` in the same commit:
- the `level` the File tab passes: read `ProblemsViewHighlightingFileRoot` in the decompiled
  `intellij.platform.problemView.ui.jar` (the constructor call of `ProblemsViewHighlightingWatcher`);
- the exact property type of `HighlighterRegistrationHostModel.severities` (`javap` on the
  generated jar);
- with `CLIENT_HIGHLIGHT_DUMP`, the `info` of a real error and a real warning from a scratch backend.

Check: a JVM test `ProblemsViewTest` in `compose/src/jvmTest` for `highlightingProblems` (filter,
first-line text with `…`, `<html>` text kept whole) and the comparator (ERROR before WARNING, then
line, column, text).

### Phase 2: the tool window with the File tab (UI)

| File | Change |
|---|---|
| `ui/ToolWindows.kt` | `val PROBLEMS = ToolWindow("Problems View", "Problems", "expui/toolwindows/problems.svg", Place.BOTTOM_LEFT)` next to `PROJECT`, `STRUCTURE`, `TERMINAL`; added to the `own` list, so the window exists even before the backend lists it. The stripe icon is `problemsEmpty.svg` while the selected file has no problems |
| `ui/ProblemsToolWindow.kt` (new) | `@Composable fun ProblemsToolWindow(state: SessionState, session: ClientSession)`. Tabs "File" and "Project Errors" in the header, built the way the Terminal's tabs are. File tab = `HighlightingPanel`: one file row (always expanded) and its problem rows, drawn with the same row height, indent, hover and selection as `ProjectTreeView.kt` (reuse its row composable; do not write a second tree row). Double click or Enter on a problem moves the caret to `offset` in the editor and focuses it, through the function the usages popup uses to navigate. Empty texts as in the table above |
| `ui/ClientScreen.kt` | In the `when` that picks a window's content (near line 727 to 782): `window == ToolWindow.PROBLEMS -> ProblemsToolWindow(state, session)`; add `ToolWindow.PROBLEMS.id` to the ids excluded from backend-drawn windows (near line 270) |

Sizes: nothing new. Rows stay at the tree's height (no extra padding for touch); the grey parts use
the tree's grey (`SimpleTextAttributes.GRAYED_ATTRIBUTES` equivalent already in `ProjectTreeView`).
Severity icons come from `SessionState.severities[..].iconPaths`.

Check, live on a scratch backend (port 5997, `-Didea.project.path=<scratch folder>`), with a Java
file that has one error and one warning: the File tab lists both, error first; fixing the error in
the editor removes its row; double click moves the caret. Compare the rows side by side with
IntelliJ's own Problems window for the same file. Before/After shots.

### Phase 3: error stripe, hover text, counter (UI, editor)

| Part | Change |
|---|---|
| Error stripe | `session/EditorScheme.kt`: `TextStyle` gets `errorStripeColor: Long?` from `IdeaTextAttributes.errorStripeColor`. `ui/EditorEffects.kt` (or a new `ui/ErrorStripe.kt` if it passes 100 lines): marks at the editor's right edge for each highlight with `info != null`, `!info.suppressOnErrorStripe` and a stripe color, placed by line as IntelliJ's `ErrorStripeMarkersModel` / `EditorMarkupModelImpl` do. Mark width, minimum height and the gap rules are read from `EditorMarkupModelImpl` in intellij-community and recorded in `docs/intellij-look.md` before coding. A click on a mark moves the caret there |
| Hover text | Pointer resting on a highlight with `info.toolTip` shows it in the existing tooltip component (`ui/component/HelpTooltip.kt`, `HtmlText.kt`), highest severity first when ranges overlap. Desktop only for now; the phone has no hover |
| Counter | New rd binding for the editor's daemon model (`FrontendDaemonModel`: `state`, `highlightingProgressState`, `message`) into `EditorFile`; a small widget at the editor's top right with one icon and count per severity that has problems, a tick when there are none, as `TrafficLightRenderer` shows. Needs a trace of the real client first to see where the daemon model is bound |

Phase 3 is three separate commits in that order; each has its own Before/After.

### Phase 4: Project Errors tab

| File | Change |
|---|---|
| `session/ProblemsView.kt` | `class ProjectErrors`: subscribes to `com.intellij.platform.problemsView.shared.ProblemsViewApi` / `getProjectErrorsFlow(projectId)` through `FleetRpc.subscribe`, as `session/SearchEverywhere.kt` does for its flows; keeps a map `id -> ProblemDto` updated by `Appeared`, `Updated`, `Disappeared`; publishes `SessionState.projectErrors: List<ProjectProblem>` (`FileProblemDto` → file path, line, column; `GenericProblemDto` → text only). Subscribes when the tab is first shown, as `ToolWindowLazyContent` does |
| `ui/ProblemsToolWindow.kt` | Project Errors tab: file rows grouping their problems, generic problems at the root; empty text "No errors found by the IDE"; double click opens the file at line and column |

The JSON shape of `ProblemEventDto` (kotlinx.serialization class discriminator, `IconId`,
`VirtualFileId`) is taken from a trace of the real client and written into a new section of
`docs/tool-windows.md` before coding.

### Left out, as later rows

Quick fixes (`loadQuickFixes`, `executeQuickFix`), the toolbar (sort, severity filter, preview), the
context menu (`ProblemsView.Frontend.TreePopup`), the "Code Analysis" tab, and group by tool.

## Standing rules for whoever builds a phase

- Never touch ports 5993 or 5996 or the user's own IntelliJ; kill only by exact PID; stop every
  backend and app you started.
- A detached worktree from `origin/main`; author "Safeuq Mohamed", no Claude lines; rebase and push
  to `main`.
- Every finding goes into the docs in the same commit, as a dated addendum; `docs/pending.md` row 44
  is updated with each phase; UI phases add Before/After shots to the shared page.
- No abbreviated identifiers, `final`-style immutability (`val`), fail fast on missing input.
- Keep IntelliJ's names: `HighlightInfo`, `HighlightSeverity`, `HighlightingProblem`,
  `ProblemsViewNodeComparator`, `HighlightingPanel`, `ErrorStripe`, `TrafficLightRenderer`.

## Addendum (2026-11-25, 16:10 IST): phase 1 built, two corrections

Phase 1 is built (`Highlight.info`, `SessionState.severities`, `session/ProblemsView.kt`,
`ProblemsViewTest`). Two things above were wrong:

- `INFORMATION` is 10, not as the table implies the lowest listed value: `TEXT ATTRIBUTES` is 11 and
  the File tab's level is 12, so `INFORMATION` highlighters are not listed.
- `severities` is on `DefaultRegistryModel`, not on `HighlighterRegistrationHostModel`.

`highlightingProblems` takes `(text, highlights, level)` instead of an `EditorFile`, so the test
needs no editor state. Details in `docs/split-protocol.md`, addendum of the same time.

## Addendum (2026-11-25, 23:40 IST): corrections

The plan's header says it was written 2026-11-26; it was written 2026-11-25. The addendum above headed "16:10 IST" was written at about 23:00 IST on 2026-11-25. Phase 2 (the File tab) is built and checked live: `docs/tool-windows.md`, addendum of 2026-11-25, 23:35 IST. One change from the plan: `ToolWindow.PROBLEMS` is not added to the `own` list in `toolWindowButtons`, because the backend always lists `Problems View`; and the stripe icon does not switch, because the new UI maps the "empty" icon to the same file.

## Addendum (2026-11-26, 00:20 IST): plan for the counter at the editor's corner

Status of the phases above: the File tab, scrollbar marks with their click, the hover text and the
Project Errors tab (rows, red icon, open at the line) are built and checked live. This addendum is
the detailed plan for the counter. Nothing of it is built yet.

### What IntelliJ shows, and from what

Sources read: `TrafficLightRenderer.kt` (`getStatus`, `errorCounts`, `incErrorCount`),
`AnalyzerStatus.kt`, `EditorMarkupModelImpl.kt` (`TrafficLightAction`, its status component,
`LEFT_RIGHT_INDENT = 5`, `INTER_GROUP_OFFSET = 6`), `InspectionsGroup.kt`, and JetBrains Client's
`FrontendTrafficLightRenderer` (decompiled, `intellij.rd.client.jar`).

| Fact | Where | Value |
|---|---|---|
| Counts | `TrafficLightRenderer.incErrorCount` | one per highlighter whose `HighlightInfo.severity` is above `TEXT_ATTRIBUTES` (value 11), per severity. Counted on the client from the document's highlighters; the backend sends no counts |
| Items | `getStatus` | one item per severity with a count above 0, most severe first: the severity's icon and the count as text, tooltip `countMessageTemplate` filled in |
| No items, analysis finished | `getStatus` | one icon, `AllIcons.General.InspectionsOK` (`expui/general/inspections/inspectionsOK.svg`), title "No problems found" (`no.errors.or.warnings.found`) |
| No items, analysis running | `getStatus` | `AllIcons.General.InspectionsEye` with the text "Analyzing…" (`iw.status.analyzing`) |
| Analysis off | `getStatus` | `InspectionsTrafficOff` with "Off" (`iw.status.off`) |
| Analysis paused | `getStatus` | `InspectionsPause` with "Paused" (`iw.status.paused`) |
| Finished or not | `FrontendTrafficLightRenderer` | from the backend: `RdMarkupModel.daemon: RdDaemonModel`, property `state: BackendDaemonStateEnum` |
| Arrows | `EditorMarkupModelImpl` | `NavigationGroup(GotoPreviousError, GotoNextError)` to the right of the items, shown when there are items (`showNavigation`) |
| Two looks | `RedesignedInspectionsManager.isAvailable()` | the experiment `ide.redesigned.inspector` picks `InspectionsGroup`; otherwise `TrafficLightAction`. Which one a 2026.3 client shows is **not known yet** |

`BackendDaemonStateEnum` to IntelliJ's status, as `FrontendTrafficLightRenderer` maps it:

| `state` | Shown as |
|---|---|
| no value yet, or `HIDDEN` while the project is not loaded | paused, reason "Loading…" |
| `UNSUPPORTED`, `DISABLED` | off |
| `SUSPENDED` | paused, reason `RdDaemonModel.message` |
| `IN_PROGRESS_LOCAL`, `IN_PROGRESS_GLOBAL` | running (`errorAnalyzingFinished = false`) |
| `INVALIDATED`, `UP_TO_DATE`, `HIDDEN` once loaded | finished |

Classic look (`TrafficLightAction`'s component): 5 px at each end, 6 px between items, 1 px between
an icon and its count, the count in the label font two points smaller, colour
`ActionButton.iconTextForeground` (default: the context help grey), the button look's hover and
press backgrounds. It sits at the top right of the editor, over the text, left of the scrollbar.

### Steps

1. **See the real thing first.** Start an own backend and a traced JetBrains Client on the scratch
   project (`check-jetbrains-client-live` way: read the UI through System Events accessibility) and
   record: which look shows, the items' order, the count font size and colour, the arrows, the gap to
   the editor's top and right edges, and what a hover and a click show. Write the findings into
   `docs/intellij-look.md` before any drawing code.
2. **Data** (`session/ClientSession.kt`, `session/SessionState.kt`, `session/ProblemsView.kt`):
   - in `attachMarkup(markupLifetime, documentId, markup, source)`: advise `markup.daemon.state`
     and keep it per document in a new map `daemonStates: MutableMap<RdDocumentId, BackendDaemonStateEnum>`,
     then `publishMarkupLater(documentId)`;
   - new enum `AnalysisState { RUNNING, FINISHED, PAUSED, OFF }` in `SessionState.kt` and a new field
     `EditorFile.analysis: AnalysisState` (default `PAUSED`), filled from the table above;
   - new function `ProblemsView.statusItems(highlights, severities): List<StatusItem>` with
     `data class StatusItem(val severityId: String, val iconPaths: List<String>, val count: Int, val tooltip: String?)`:
     count highlights with `info.severity > 11` per `severityId`, order by the severity's value,
     highest first. No merging of items (`StatusItemMerger`) in the first cut.
   - test `ProblemsViewTest`: two errors, one warning and one hint give `[error 2, warning 1, hint 1]`
     in that order; a `TEXT ATTRIBUTES` highlight is not counted.
3. **Widget** (new `ui/InspectionsWidget.kt`, used from `ui/EditorView.kt` in the editor's `Box`,
   `Alignment.TopEnd`, left of the 18 dp marks strip): a `Row` of icon and count per item with the
   sizes above; the tick alone when there are no items and the state is `FINISHED`; the eye with
   "Analyzing…" while `RUNNING` with no items; half opacity while `RUNNING` with items
   (`translucent`), as IntelliJ paints it. Not shown in the console. Rows keep IntelliJ's sizes on
   touch too.
4. **Arrows**: `GotoPreviousError` and `GotoNextError` through `actions.runAction`, icons
   `AllIcons.Actions.FindAndShowPrevMatchesSmall` and `…NextMatchesSmall`, only when there are items.
5. **Click** on the items: IntelliJ opens the Problems tool window's File tab
   (`TrafficLightAction` → `ShowProblemsViewAction`); here `ToolWindow.PROBLEMS` with
   `ProblemsTab.FILE`.
6. Live check against step 1's notes, Before/After entry, `docs/pending.md` row 44, addendum in
   `docs/intellij-look.md`.

Left for later: the popup with the highlighting level and passes that a hover shows, power save
mode, the redesigned look if step 1 shows the classic one (or the other way round).

## Addendum (2026-11-26, 00:35 IST): counter plan, step 2 done and one correction

- Step 2 (data) is built and the state was seen arriving live; details in `docs/split-protocol.md`,
  addendum of the same time. One change from the plan: `StatusItem.tooltip` is the severity's display
  name, not the filled-in count message, because the message is an ICU choice template
  (`{0, choice, 1#{0} error|2#{0} errors}`) and the client has no formatter for it yet.
- Correction to step 5: a click on the counter does not only open the Problems tool window, it
  toggles it (`TrafficLightAction.actionPerformed` → `analyzerStatus.controller.toggleProblemsView()`).
- Steps 1 and 3 to 6 are open.

## Addendum (2026-11-29, 23:50 IST): counter plan, steps 1 and 3 to 5 done

- Step 1: the real client shows the classic look. Sizes and behaviour are in
  `docs/intellij-look.md`, addendum of the same time.
- Steps 3 to 5 are built in `ui/InspectionsWidget.kt` and checked live. Two changes from the plan:
  the widget is placed in `EditorIsland` (`ui/ClientScreen.kt`), in a `Box` around `EditorView`, so
  `ui/EditorView.kt` is untouched; and the arrows go through `session.runEditorAction`, which is
  what `EditorActions.runAction` is bound to.
- `ProblemsView.severityIconPaths(severityId, severity, severities)` is new: the backend's icon for
  a severity, else IntelliJ's error icon from 400 up and the warning icon below. `statusItems` and
  the Problems rows both use it; before, the counter had no icon for errors and warnings.
- Left for later, as planned: the hover popup, the texts beside the single icon, item tooltips,
  merging of items.

## Addendum 2026-12-01 05:42 IST: plan for what is left of row 44 (runtime session, handed over by fable)

Done before this addendum: the File tab, the Project Errors tab, the wave underlines, the scrollbar marks with
click-to-go, the hover text and the corner counter (pending row 44 lists the commits). Still open, in this order:
A the toolbar and the context menu, B quick fixes, C IntelliJ's full hover popup, D the preview and the scrollbar
mark preview. The smaller gaps listed in row 44 stay listed there.

### What JetBrains Client shows (IntelliJ 263 sources)

Everything in the toolbar and the menu is a frontend action (`intellij.platform.problemView.frontend.xml`), so
the backend is not asked for any of them:

| Group | Items, in order |
|---|---|
| `ProblemsView.Frontend.Toolbar` | Options (popup, `AllIcons.Actions.GroupBy`), Quick Fixes (`AllIcons.Actions.IntentionBulb`), Show Preview (`AllIcons.Actions.PreviewDetails`, toggle), Expand All, Collapse All |
| `ProblemsView.Frontend.Options` | separator "Show"; one toggle per severity from `SeverityFiltersActionGroup` (severities above INFORMATION and below ERROR from the severity registrar, highest first, named by `renderSeverity`, e.g. "Warning", "Weak Warning", then "Other" for the rest); separator "Sort By"; Folders First, Severity, Name (toggles); separator; Group by Inspection (`GroupByToolId`) |
| `ProblemsView.Frontend.TreePopup` (a problem row's context menu) | Quick Fixes, Copy Problem Description (`AllIcons.Actions.Copy`), Jump to Source (`AllIcons.Actions.EditSource`) |

Where the toolbar goes (`ProblemsViewPanel.orientationChangedTo`): when the tool window is laid out vertically (a
side window) the toolbar is a row on top; when it is horizontal (the bottom window, IntelliJ's default) it is a
strip of buttons down the left edge. The severity toggles only exist on the File tab (the group returns nothing
for another panel). The Project Errors tab keeps the sort items and Expand/Collapse.

Quick Fixes (`FrontendShowProblemsViewQuickFixesAction`) is enabled for a selected problem whose
`HighlightInfo.hasQuickFixes()`. It loads the fixes through `FrontendProblemsViewQuickFixService.loadQuickFixes`
(Fleet RPC), moves the caret to the problem's quick-fix offset and shows IntelliJ's intention list popup anchored
to the button.

### Step A: toolbar and context menu (client only)

- `session/ProblemsView.kt`: `data class ProblemsOptions(hiddenSeverities: Set<Int> = emptySet(), hideOther:
  Boolean = false, foldersFirst: Boolean = true, bySeverity: Boolean = true, byName: Boolean = false,
  groupByTool: Boolean = false)`. The defaults follow `ProblemsViewState`. `problemsTree` takes it: hidden
  severities are dropped, and sorting is by severity (highest first), then by name if on, then by offset.
  `groupByTool` puts a row per inspection tool id above its problems, if the highlight carries one; if not, the
  item is left out and noted. ponytail: the options live in memory for the session; IntelliJ keeps them in the
  workspace file (`ProblemsViewState`).
- `ui/ProblemsToolWindow.kt`: the toolbar's items as `MenuEntry`s. Options is a `SubMenu` with checked
  `MenuItem`s. Quick Fixes calls step B. Show Preview is left out until step D. Expand All and Collapse All set
  the existing `collapsed`. It is drawn with `ToolWindowToolbar`: as a row on top when the window is taller
  than wide, and as a column at the left when it is wider. The column needs a `vertical` parameter in
  `ToolWindowToolbar` (`ui/ToolWindows.kt`, ui's file: ask ui first).
- The context menu: `ProjectTreeView`'s `onMenu` selects the row; `menuEntries` gives local `MenuItem`s
  for Quick Fixes, Copy Problem Description (`ClipboardManager.setText` with the problem's text) and Jump to
  Source (the existing `onOpen` path).
- The labels go onto row 50's list. Tests: `ProblemsViewTest` for filtering and the three sorts.

### Step B: quick fixes

No new RPC. Ideate runs what Alt+Enter runs: open the problem's file, put the caret at the problem's start (the
quick-fix offset), then run the backend's `ShowIntentionActions` in that editor's context. Ideate already runs
it from the editor (`ActionMenus` line 386, the editor keymap). The difference from JetBrains Client: the list
holds the caret's intentions too, not only that problem's fixes. Enabled when a problem is selected
(`hasQuickFixes` is not in Ideate's problem data; ponytail: always enabled for a problem row). Binding
`FrontendProblemsViewQuickFixService` stays a later step if the extra intentions matter.

### Steps C and D: research first, nothing built yet

- C: IntelliJ's hover popup (the problem text, its quick-fix link, "More actions"). First find what JetBrains
  Client sends or draws: whether it is the frontend `EditorMouseHoverPopupManager` over the client's
  highlighters, or a backend popup. Findings go here before any code.
- D: Show Preview (`ProblemsView.Frontend.ShowPreview`, an editor preview beside the tree) and the preview when the
  pointer rests on a scrollbar mark (`EditorMarkupModelImpl`'s error stripe tooltip with an editor fragment).
  Both need a read-only editor fragment; row 69's diff panes may give the piece to reuse.

Files for step A and step B: `ui/ProblemsToolWindow.kt`, `session/ProblemsView.kt`, `ClientSession.kt` (a
`problemQuickFixes(offset)` that opens and runs), and maybe `ui/ToolWindows.kt` (ui's). No changes to
EditorView, SessionState's `Highlight`, DiffPanes or DiffViewerTree (ui's row 69 step 3).

## Addendum 2026-12-01 05:51 IST: row 44 step A built (toolbar and context menu)

fable's answers to the plan: bind `FrontendProblemsViewQuickFixService.loadQuickFixes` for step B (the Alt+Enter
route only if the RPC needs something Ideate can't give, written down as a known difference); Show Preview stays
out until step D. So step A's toolbar has no Quick Fixes or Show Preview button yet.

Built:
- `ProblemsOptions` (`session/ProblemsView.kt`) lives in `SessionState.problemsOptions`, set through
  `ClientSession.setProblemsOptions`. `ProblemsView.arrange` filters and sorts as `ProblemFilter` and
  `ProblemsViewNodeComparator` do. `ProblemsView.severityFilters` gives the Show toggles as
  `SeverityFiltersActionGroup` does.
- `ui/ProblemsToolWindow.kt`: `problemsToolbar` holds View Options (eye icon, `expui/general/show.svg`, as the
  new UI maps `AllIcons.Actions.GroupBy`), Expand All and Collapse All. `ToolbarBeside` puts it down the left
  edge when the panel is wider than tall, else on top. `ToolWindowToolbar` got `vertical` (agreed with ui):
  a Column, and the separator becomes a horizontal 18 × 1 dp line.
- Group by Inspection follows `HighlightingProblem.group` and `ProblemsViewHighlightingChildrenBuilder`: a row
  per inspection, by name, holding only the name. Problems with no inspection (the compiler's "Cannot resolve
  symbol") stay directly under the file. The inspection is `HighlightInfo.inspectionId`, else `toolId` when it
  is a short name. Finding: the backend sends `inspectionId` empty and `toolId` as `unused` /
  `UnnecessaryModifier` for inspections and `class com.intellij.codeInsight.daemon.impl.analysis.HighlightVisitorImpl`
  for the annotator (IntelliJ's `getInspectionToolId` keeps a String tool id only).
- The context menu on a problem row: Copy Problem Description (the full description to the clipboard) and Jump to
  Source (the same as a double click).

Live result (be33, Main.java, Problems at the bottom): the strip shows on the left; View Options lists Warning,
Debugger Suggestion, Weak Warning, Server Problem, Show Other Problems, Severity, Name and Group by Inspection.
Turning Warning off left only the error. Group by Inspection showed the error, then `UnnecessaryModifier` (1) and
`unused` (3). Copy Problem Description copied "Parameter 'args' is never used". Jump to Source put the caret on
`args` (2:36).

Differences left: group rows show the inspection id (`unused`), not its display name ("Unused declaration"); the
"Show" and "Sort By" separator titles are plain lines (`MenuSeparator` has no text); Folders Always on Top is left
out (one file in the File tab); the Project Errors tab has no toolbar yet; the top-row placement (side window,
phone) was not checked live; the options are not saved (pending row, fable: `ProblemsViewState` in the workspace
file). Seen once, not looked into: after Jump to Source the corner counter showed two error items (!1 !1 ▲4).

## Addendum 2026-12-01 05:58 IST: row 44 step B built (quick fixes through ProblemsViewApi)

As fable asked, the RPC is bound as JetBrains Client binds it (`FrontendProblemsViewQuickFixService`):
- When a problem row is selected, `ClientSession.loadProblemQuickFixes` calls
  `ProblemsViewApi.loadQuickFixes(projectId, fileId, highlighterId)` over Fleet RPC (`ProblemQuickFixes`). The
  highlighter id is Ideate's `Highlight.id` (the rd highlighter model id), and the backend accepts it.
- The answer `QuickFixModelDto(quickFixModelId, quickFixes: [QuickFixDto(text, familyName, intentionId,
  options, …)])` becomes `SessionState.problemFixes`. A fix runs with `executeQuickFix(projectId, modelId,
  intentionId)`, after the caret is moved to the problem. A model that is replaced is dropped with
  `discardQuickFixModel`.
- Show Quick-Fixes (bulb, `expui/codeInsight/intentionBulb.svg`) is in the toolbar between View Options and Expand
  All, and first in a problem row's menu. It is a submenu of the fixes; a fix with options has them in its own
  submenu after the fix itself. It is disabled until the fixes have loaded. ponytail: a submenu, not IntelliJ's
  intention list popup.

Finding: the fileId. `VirtualFileId` is `{"serializedValue": <Base64>}`. JetBrains Client writes the editor's
`RdFileId` with `FrontendVirtualFileRpcSerializer` → `FrontendRdFileIdSerializer` (rd's `createRdKSerializer`,
javap of intellij.platform.frontend.split.jar). A value the backend sent decodes as:

| Bytes (little-endian) | Value |
|---|---|
| `444ae0d7 0381ab07` | `RdFileIdNew`'s type id |
| `10000000` | 16 (body size) |
| `e61c0000 e61c0000` | backendId 7398, frontendId 7398 |
| `4a59172e a2010000` | managingFsCreationTimestamp 1796069611850 |
| 12 zero bytes | always 0 so far |

`virtualFileIdJson(RdFileIdNew)` writes the same bytes (`ProblemQuickFixesTest` checks them against that sample).
Nothing the RPC needs was missing, so the Alt+Enter route was not needed.

Live result (be33, Main.java): selecting "Variable 'builder' is never used" logged `Quick fixes for highlighter 7002:
1`. The bulb listed "Remove local variable 'builder'" with its options (Edit inspection profile setting, Run
inspection on…, Disable inspection, Fix all 'Unused declaration' problems in file, Suppress for …). Running it
removed the line, both in the editor and on disk; the list went from 5 problems to 4. Undo put the line back.

Testing note: the agent MCP's click jumped into the second-level submenu without the pointer passing over it, and
that closed it. The run itself was confirmed from the semantics tree (4 problems, `gre` on line 4) and the file.

Correction (same evening): the live run above sent a 36-byte value (8 zero bytes at the end), and the backend
accepted it. The full jvmTest then showed that the backend's own value is 40 bytes, with 12 zero bytes at the end,
and that its timestamp is 1796069611850 (I had worked it out wrong by hand). `virtualFileIdJson` now writes the
40 bytes exactly; this was not run live again.

## Addendum 2026-12-01 06:02 IST: live run with the 40-byte VirtualFileId (51ae48f)

Run on be33 with a new file, `src/Scratch.java` (`int unused = 1;` inside `run()`), using the code on main at
51ae48f, which sends the 40-byte value. Selecting "Variable 'unused' is never used :3" in the File tab logged
`Quick fixes for highlighter 65003: 1`. The bulb listed "Remove local variable 'unused'" and its options. Running it
removed line 3 in the editor, and the File tab went from 3 problems to 2 ("Class 'Scratch' is never used",
"Method 'run()' is never used"). So the backend accepts the 40-byte form as well. The file on disk still had the line
10 seconds later: the change lives in the backend's document until its next save, as with any other edit.

Seen on the way: a click on the fix's own row opened its options submenu instead of running the fix. The fix ran
from the first entry of that submenu. In IntelliJ a click on the row runs the fix and only the arrow (or Right)
opens the options; noted on pending row 44.

## Addendum 2026-12-01 06:29 IST: a click on a fix runs it; its options are behind the arrow

As IntelliJ's intention popup (`ListPopupStep.hasSubstep` with `isFinalChoice`): in Show Quick-Fixes a click on a fix
row runs the fix and closes the menu; only the row's arrow (or, in a cascade, the pointer resting on the row) opens
its options. `SubMenu` got an optional `onClick` for this (`ContextMenu.kt`, used by `Menu.kt` in both the cascade
and the in-place phone menu); `quickFixesEntry` sets it. Live on be33, Scratch.java: one click on "Remove local
variable 'unused'" removed the line (3 problems to 2); after Undo, a click on the arrow opened the twelve options.
Test: `QuickFixesEntryTest`. Full jvmTest: 433 total / 429 passed / 4 skipped / 0 failed.

## Addendum 2026-12-01 06:33 IST: the Project Errors tab's toolbar

The Project Errors tab now has the same toolbar as the File tab, placed the same way (`ToolbarBeside`), with what
JetBrains Client gives a panel other than the File tab: View Options has only the sort items Severity and Name
(`SeverityFiltersActionGroup` and `GroupByToolId` give nothing there); Show Quick-Fixes is disabled (project
errors are not highlighting problems); Expand All and Collapse All open and fold the file rows. The options are the
shared `ProblemsOptions`, so Name turned on in one tab is on in the other, as in IntelliJ's `ProblemsViewState`.
Name sorts the file rows by file name and a file's problems by text; without it files keep the backend's order and
problems their position. Severity changes nothing here yet (all project errors are errors). Folders First is left
out: this tab has no folder rows. The toolbar also stays when the list is empty ("No errors found by the IDE").
Live on be33 after Build (Cmd+F9) with `gre` in Main.java: "not a statement :5" then "';' expected :5"; Name
turned on swapped them; Collapse All folded Main.java; Expand All opened it again. Tests: `ProjectErrorsToolbarTest`.
Full jvmTest: 436 total / 432 passed / 4 skipped / 0 failed.

## Addendum 2026-12-01 06:53 IST: View Options kept in the workspace file (pending row 98)

IntelliJ keeps the Problems view's options in `ProblemsViewState`, a `BaseState` stored in the workspace file
(`WORKSPACE_FILE`). `BaseState` writes only values that differ from the defaults, so a project with the defaults has no
options at all. Ideate now reads and writes the same component, in the same workspace file it already uses for tabs
and the tool window layout (`JetBrainsWorkspace`), so JetBrains Client and Ideate share the options.

| Option in Ideate | Written as | Default (left out) |
|---|---|---|
| Group by Inspection | `<option name="groupByToolId" value="true"/>` | false |
| Sort by Severity off | `<option name="sortBySeverity" value="false"/>` | true |
| Sort by Name | `<option name="sortByName" value="true"/>` | false |
| Hidden severities, e.g. Warning (200) and Weak Warning (100) | `<hideBySeverity><option value="100"/><option value="200"/></hideBySeverity>` (`@XCollection(style = v2)`) | empty |

- The component's other options (`selectedTabId`, `proportion`, `autoscrollToSource`, `showPreview`) are kept as they
  are. On reading, an older `<option name="hideBySeverity"><set>…</set></option>` nesting is accepted too.
- Read when the project is loaded (next to reopening the tabs); written on every change in View Options.
- `sortFoldersFirst` is not shown in Ideate and is left untouched.
- Test: `JetBrainsWorkspaceTest.problemsOptionsRoundTripKeepsTheRest`.
- Live, be33 demo: Sort by Name on wrote `<option name="sortByName" value="true"/>`; after an app restart Name was
  checked and the File tab listed `Variable 'builder'` before `Variable 'greeting'`. Turning it off left
  `<component name="ProblemsViewState"/>`, as IntelliJ leaves it.
- Not checked: JetBrains Client reading the file Ideate wrote (it reads the same component through the same
  `BaseState`, so a best guess that it does).

## Addendum 2026-12-01 07:11 IST: research for steps C (hover popup) and D (preview), nothing built

Sources: IntelliJ community 263.7307.200 (Libraries), and the JetBrains Client 263.7307.200 jars read from their
class files' constant pools (no javap on this Mac). Tags as elsewhere: [source], [bytecode].

### C: the hover popup

**Who draws it.** The frontend. JetBrains Client runs IntelliJ's own `EditorMouseHoverPopupManager`
(`intellij.platform.lang.impl.jar` is in the client) over its local editor [bytecode]. The popup is
`HighlightHoverInfo` (problem text, from `LineTooltipRenderer`) plus a `TooltipAction` row (the fix link and "More
actions") and, below it, quick documentation [source]. Nothing is drawn by the backend for the mouse hover. (The
popup seen in Ideate after the corner counter's arrow is a different one: the backend's `GotoNextErrorHandler`
shows it itself, row 44.)

**Where each part comes from.**

| Part | JetBrains Client | rd / call | What Ideate has |
|---|---|---|---|
| Problem text | `FrontendAsyncTooltipHighlightInfo` / `FrontendLazyTooltipHighlightInfo` [bytecode] | the highlighter's `TooltipProviderModel` (`TOOLTIP_PROVIDER_MODEL_KEY`): call `getTooltip` → `TooltipModel` = `StringTooltipModel(text)`, `HtmlStringTooltipModel(htmlText)` or `RichTooltipModel` | `Highlight.toolTip` from the highlight data (a1ad782), shown in a small tooltip box (`EditorView.kt`, `htmlText`) |
| Fix link, e.g. "Create class 'gre'  ⌥⇧⏎" | `ThinClientTooltipActionProvider` (`intellij.platform.frontend.split.jar`) [bytecode] | `solution.quickDocHostModel.calcHoverTooltip`: call `SessionRequest(editorId: TextControlId, offset: Int, forInlineDocumentation = false, completionRequestId = "", completionItemId = "")` → `HoverTooltip(text: String, actionId: String)` or null. Backend: `BackendEditorMouseHoverPopupHost.getHoverTooltip` finds the `HighlightInfo` at the offset and runs `TooltipActionProvider.calcTooltipAction` (`DaemonTooltipAction`) [bytecode] | nothing |
| Click on the fix | `ThinClientTooltipAction.execute`: moves the caret to the offset, then runs `BackendAction(backendActionId)` with the editor's data context [bytecode] | an editor action by id, as Ideate's `runEditorAction(actionId)` sends (`RdCallEditorActionRequest` with `actionTimestamps()`) | `runEditorAction` exists |
| "More actions ⌥⏎" | `ThinClientTooltipAction.showAllActions` → `ShowIntentionActionsHandler` (Alt+Enter) [bytecode] | the same as Alt+Enter | Alt+Enter popup exists (row 17 to 19 work) |
| Documentation below | `QuickDocHostModel.startQuickDocSession` | | Ctrl+Q path, if any; leave out first |

**Plan for C** (client only, no backend change):
1. `ClientSession.hoverTooltip(offset: Int, done: (HoverTooltip?) -> Unit)`: `solution.quickDocHostModel.calcHoverTooltip.start(lifetime, SessionRequest(identity.editorId, offset, false, "", ""))`, on the rd thread. Ask once per hovered highlight (cache by highlight id until the text changes).
2. `EditorView.kt` hover box (the existing one at about line 1267): under the problem text, one row with the fix
   text as a link and "More actions" with the Alt+Enter shortcut, as IntelliJ's `DaemonTooltipWithActionRenderer`.
   A click on the fix: move the caret to the problem's start offset, then `runEditorAction(actionId)`. "More
   actions": move the caret there and open the Alt+Enter popup.
3. Test: the request built for an offset (editor id, offset, false); the row hidden when the answer is null.
4. Live on be33: hover `gre` in Main.java (Cannot resolve symbol): the link text should match JetBrains Client's.
   Not checked yet what `actionId` looks like on the wire; log it on the first live run.

### D: Show Preview and the scrollbar preview

**Show Preview** [source]: `ProblemsView.Frontend.ShowPreview` toggles `ProblemsViewState.showPreview` (stored in the
workspace file, row 98 already keeps the rest of that component). `ProblemsViewPanel` is a `OnePixelSplitter`
(`super(false, .5f, .1f, .9f)`: side by side, half each, `proportion` kept in the state). `updatePreview()`:
- no selection, or Show Preview off: no preview;
- problems from more than one file selected: the text "problems.view.preview.several.files";
- else `DescriptorPreview.open(descriptor)`: an editor of kind `EditorKind.PREVIEW` on the same document,
  **editable** for the Problems view (`DescriptorPreview(this, true, …)` → `EditorFactory.createEditor`), with the
  file's highlighter, and `descriptor.navigateIn(editor)` puts the caret on the problem and scrolls to it.
- While Show Preview is on, "Autoscroll to Source" and "Open in Preview Tab" are hidden (`getAutoscrollToSource`
  returns null).

JetBrains Client draws this panel itself (its Problems tool window is frontend), so the preview is a second local
editor on the client's copy of the document.

**Scrollbar preview** [source]: `EditorMarkupModelImpl` shows, when the pointer rests on the error stripe, a tooltip
with a few lines of the same editor around that line (the "editor fragment"), above the problem's text. Purely
frontend; no backend call.

**Plan for D:**
1. A read-only text fragment composable first (`ui/EditorFragment.kt`): draws lines [from, to] of a document with
   the editor's own text layout, syntax colours and highlights, no caret. Reuse `EditorView`'s line drawing rather
   than a second renderer; ui's row 69 diff panes embed an `EditorView` for a document, which is the piece to look at
   first.
2. Scrollbar preview: the existing scrollbar-mark hover shows `EditorFragment` for 3 lines above and below the
   mark's line, then the problem text.
3. Show Preview: a toolbar toggle in `problemsToolbar` (icon `AllIcons.Actions.PreviewDetails`), `ProblemsOptions.showPreview`
   written as `<option name="showPreview" value="true"/>`, a split beside the tree (half each), and an editor of the
   selected problem's file with the caret on it. IntelliJ's preview is editable; a first version can be the read-only
   `EditorFragment` scrolled to the problem, then an editable one if wanted (that needs a second view on the same
   `EditSession`).

## Addendum 2026-12-01 07:17 IST: step C built (the hover popup's fix link)

- `ClientSession.hoverFix(offset, found)`: `quickDocHostModel.calcHoverTooltip` with
  `SessionRequest(editorId, offset, false, "", "")` → `HoverFix(text, actionId)` (`session/ProblemsView.kt`), wired as
  `EditorActions.hoverFix`.
- `EditorView.kt`: the problem popup (`ProblemHoverPanel`, in the shared `tooltipBox`) shows the problem text, then
  the fix as a link with ⌥⇧⏎ (Alt+Shift+Enter off the Mac). A click moves the caret to the problem's start and runs
  the action by id (`runEditorAction`), as `ThinClientTooltipAction.execute` does. The popup stays while the pointer
  is over it, and for 300 ms after the pointer leaves the problem, so the pointer can reach it.
- Seen on the wire: `actionId` is `tooltipAction:<n>:<fix text>`, e.g. `tooltipAction:4000:Create local variable 'gre'`
  and `tooltipAction:110000:Initialize variable 'gre'`; the backend runs it as an ordinary action.
- Live on be33, Main.java: hovering `gre` (error) showed "Cannot resolve symbol 'gre'" and "Create local variable
  'gre'  ⌥⇧⏎"; the click ran it and the backend's file got `Object gre;` with the type selected for editing, as in
  IntelliJ. Hovering the warning showed "Initialize variable 'gre'".
- Correction to the research addendum above: Ideate has **no** Alt+Enter popup yet (the editor menu's "Show Context
  Actions" is disabled; `ShowIntentionActions` runs on the backend, but the popup it opens isn't shown). So the
  "More actions ⌥⏎" link is left out for now; new pending row 102.
- Phone: the hover popup is mouse only, like the editor's existing problem tooltip, so nothing changes there.
- No unit test: the logic is the rd call and the popup; checked live.

## Addendum 2026-12-01 07:37 IST: D part 1, Show Preview built

| Item | Value |
|---|---|
| Toolbar | "Show Preview" toggle (`expui/general/previewVertically.svg`), shown only while highlighting is on, as the other File-tab items |
| Saved as | `ProblemsViewState` option `showPreview` (default false), e.g. `<option name="showPreview" value="true"/>`; read and written with the other options (row 98) |
| Layout | File tab: tree, a 1 dp separator, then the file; half each, as IntelliJ's splitter |
| No problem selected | the tree alone, as IntelliJ |
| Scroll | the preview's `caretToShow` is the problem offset + 1, so EditorView centres the problem's line each time another problem is picked (IntelliJ: `descriptor.navigateIn(editor)`) |

Live on be33: Scratch.java, `';' expected :44` puts line 44 in the middle of the preview; `Class 'Scratch' is never used :1` scrolls back to line 1; the toggle off gives the tree alone again.

Gaps, left for later:
- The preview is read-only (EditorKind.DIFF_SIDE); IntelliJ's can be typed in.
- The problem's line is not highlighted and the caret is not drawn.
- The toggle's checked state is not drawn on the toolbar icon (the menu item has `checked`, the icon button ignores it).
- The Project Errors tab has no preview.

## Addendum 2026-12-01 07:40 IST: a toolbar toggle that is on keeps the pressed fill

`ToolWindowToolbar` (ui/ToolWindows.kt, the shared tool window toolbar) now passes `selected = entry.checked == true` to `IconButton`, which already drew a selected button with `ActionButton.pressedBackground`, as IntelliJ's `ActionButton` draws a `ToggleAction` that is on.

| Toolbar item | Before | After |
|---|---|---|
| Problems, Show Preview on | plain icon, same as off | icon on the pressed fill |
| Backend toolbars (e.g. Gradle), a toggle whose `checkedOf` is true | plain icon | icon on the pressed fill |
| Items with `checked = null` or false | plain icon | plain icon |

Checked live on be33: Show Preview on shows the fill with the pointer away from it. This closes the "checked state not drawn" gap in the D part 1 addendum above.

## Addendum 2026-12-01 07:49 IST: D part 2, the scrollbar stripe's editor fragment

IntelliJ source read: `EditorMarkupModelImpl.showToolTipByMouseMove` and `EditorFragmentRenderer` (263.7307.200).

| Case | IntelliJ | Ideate now |
|---|---|---|
| Pointer on the stripe at a line out of view | the fragment: from `PREVIEW_LINES` (5) above the line, at most 10 lines, left of the scrollbar, centred on the pointer | same, `EditorFragment` in ui/EditorView.kt |
| First show | after 300 ms; later moves follow at once | same (`FRAGMENT_DELAY_MS`) |
| Problems in the fragment | each problem with a stripe colour: its description in a small label after the end of its last line, `Notification.ToolWindow.warningBackground`, grey border (light `#808080`, dark `#C8C8C8`), editor font at 0.8 | same; labels on one line go left to right in the order the problems start |
| Line in view | no fragment; the nearest mark's tooltip | no fragment; the mark tooltip is not built (left) |
| Pointer back on the text, or out of the editor | hidden | hidden |

How it is built:
- `ErrorStripe.lineAt(y, lineCount, lineHeight, trackHeight)` is the opposite of `spots`. For example, 48 lines of 20 px on a 240 px track: y 220 → line 44. Tested in `ErrorStripeTest.lineAtIsTheOppositeOfSpots`.
- The fragment is a second read-only `EditorView` (`EditorKind.DIFF_SIDE`) of the same file. Its own `LazyListState` starts at the first line, and `stickyRanges` is empty, so no sticky line covers the top row. It is only shown for `EditorKind.MAIN_EDITOR`, as IntelliJ shows it only for editors in a tab.
- A popup layer that opens sends the editor an Exit and an Enter with a position the pointer is not at. On the agent MCP, the pointer was at x 1753, and the Exit said x 1117. The fragment closed straight after opening. So only Move events, and an Exit outside the editor's bounds, change the stripe state.

Checked live on be33 with Scratch.java's top in view:
- The pointer on the stripe at line 44 shows lines 39 to 47, with the labels "Method 'run()' is never used" (43), "Variable 'run' is never used", "';' expected" and "Expression expected" (44), and "Variable 'unused' is never used" (45).
- A stripe point at a visible line shows nothing.
- Moving back onto the text hides it.

Gaps, left for later:
- The fragment draws its own small stripe on the right, which IntelliJ's doesn't.
- There is no tooltip for a mark at a visible line.
- A tab in the line is counted as one column when placing a label.

## Addendum 2026-12-01 07:54 IST: the stripe tooltip for marks of lines in view

This is the second half of `showToolTipByMouseMove`. When the line under the pointer is in view, IntelliJ shows the tooltip of every mark that reaches within two `minMarkHeight` of the pointer (`getNearestHighlighters`). The tooltip sits left of the scrollbar, at the middle of the nearest mark (`getNearestRangeHighlighter`).

Ideate now does the same:
- `ErrorStripe.near` (the filter `nearest` already used) gives the marks.
- Each mark's highlight is found by its start offset and stripe colour.
- `StripeMarksTooltip` lists each problem's tooltip text (its HTML, else its description), with a line between them. It uses the same box as the text hover.
- `LeftOfStripe` puts the tooltip's right edge at the stripe's left and its middle at the mark's middle.
- It shows at once, with no delay.

| Pointer on the stripe | Shows |
|---|---|
| at a line out of view | the editor fragment (D part 2) |
| near marks of lines in view | the marks' problem texts |
| at a line in view with no mark near | nothing |

Checked live on be33, with Scratch.java scrolled to the end:
- The pointer on the marks of lines 44 and 45 shows "Variable 'run' is never used more... (⌘F1)", "';' expected" and "Expression expected", to the left of the stripe.
- Moving onto the text, or to a stripe point with no mark, hides it.

Still left: IntelliJ's stripe tooltip for an error can carry the fix link (`DaemonTooltipRenderer`). Ideate shows text only here; the fix link is on the text hover.

## Addendum 2026-12-01 07:56 IST: Show Preview marks the problem's line

IntelliJ adds no highlight of its own to the preview (`DescriptorPreview`). It opens an editor of kind `EditorKind.PREVIEW`, and `navigateIn` puts the caret on the problem. That editor then draws the caret row (`CARET_ROW_COLOR`, and `LINE_NUMBER_ON_CARET_ROW_COLOR` for the line number), and the problem's own underline comes from the file's highlighting.

Ideate now has an `EditorKind.PREVIEW`:
- It is read-only, as `DIFF_SIDE` is.
- It has the main editor's gutter.
- It draws the caret row even though it is read-only. No caret is drawn, because the preview never has focus (IntelliJ's caret doesn't blink there either).

`PreviewBeside` uses it. The stripe fragment stays `DIFF_SIDE`, as IntelliJ's fragment has no caret row.

| Preview with `';' expected :44` selected | Line 44 |
|---|---|
| before | plain background, grey line number |
| after | `CARET_ROW_COLOR` background, line number in `LINE_NUMBER_ON_CARET_ROW_COLOR` |

Checked live on be33 (Scratch.java). This closes the "problem line not highlighted" gap. The preview is still read-only.

## Addendum 2026-12-02 02:11 IST: the counter's texts and its hover popup (row 44, runtime session)

Read in `TrafficLightRenderer.getStatus`, `AnalyzerStatus`, `EditorMarkupModelImpl` (`TrafficLightAction`,
`TrafficLightButton`, `changeStatus`), `TrafficLightPopup`, and JetBrains Client's
`FrontendTrafficLightRenderer.fillDaemonCodeAnalyzerErrorsStatus` (bytecode, `intellij.rd.client.jar`).

**Correction to the 2026-11-26 00:20 table.** The client maps the backend's daemon state like this; the old
table had `INVALIDATED` and `IN_PROGRESS_GLOBAL` the other way round:

| `RdDaemonModel.state` | Client status | Counter with no items | Popup rows |
|---|---|---|---|
| no value yet (or `HIDDEN` before the project loads) | suspended, reason "Loading solution components" | "Paused…" | "Code analysis has been suspended", "Loading solution components" |
| `INVALIDATED`, `IN_PROGRESS_LOCAL` | running | "Analyzing…" | "No problems found" |
| `HIDDEN`, `IN_PROGRESS_GLOBAL`, `UP_TO_DATE` | finished | the tick icon | "No problems found" |
| `UNSUPPORTED` | off, "Analysis is unsupported for document", counts cleared | "OFF" | "No analysis has been performed", the reason |
| `DISABLED` | off, `message` trimmed, counts cleared | "OFF" | same |
| `SUSPENDED` | suspended, `message` or "Code analysis suspended"; `heavyProcessType` replaces the text and clears the counts | "Paused…", or "Indexing…", "Syncing…", "Processing…" | suspended rows |

- **The texts are not beside an icon.** `AnalyzerStatus.withTextStatus` makes one `StatusItem` with text and no
  icon, so "Analyzing…", "Paused…" and "OFF" show alone, in the count's font (label size − 2, `iconTextForeground`).
  Translucent (alpha 0.5) unless the analysis is complete: running, or paused with no items.
- **Hold after a finished run** (`changeStatus`, `hasAnalyzed`): once an analysis has finished, a new run with
  nothing found yet keeps the last status, translucent, for `QUICK_ANALYSIS_TIMEOUT_MS` = 3000 ms before
  "Analyzing…" shows.
- **Hover popup** (`TrafficLightPopup`): shown 500 ms after the pointer enters the counter
  (`ide.tooltip.initialReshowDelay`), hidden 150 ms after it leaves the counter and the popup
  (`ide.tooltip.initialDelay.highlighter`); right edge 6 right of the counter's, top 6 under it; at least 296 wide;
  `Editor.ToolTip.background`; each row a label with 10 left and below, 10 above the first. Rows: the title, then the
  details, or the items' count messages joined with ", " ("1 error, 4 warnings", with "found so far" while running).
- **Count messages:** `HighlightSeverity.countMessageTemplate` is a `MessageFormat` choice (`{0, choice, 1#{0} error|2#{0} errors}`);
  `ProblemsView.countMessage` fills it.

Built (ideate-editor, this addendum's commit): `daemonStatus()` in `ClientSession.kt` (state, `message`,
`heavyProcessType` → `DaemonStatus` on `EditorFile.daemon`), `ProblemsView.textStatus`, `popupLines`,
`countMessage`, and `InspectionsWidget` (text status, translucency, hold, popup). Test `CounterStatusTest`; the
mapping test fails with the old mapping (1 of 4 failed when swapped back).

Checked live (own backend on 5994, fresh scratch data and config folders): opening Long.java showed "Paused…"
translucent while the backend loaded it, then "⚠ 41"; resting on Main.java's counter showed the popup
"1 error, 4 warnings". Before this change: the pause icon, and no popup.

Not built, left in row 44 (the client's own windows can't be read here, see the row 75 note in theme-numbers.md):
the popup's lower strip (`createLowerPanel`: the "Highlight: All Problems" level link, whose effect on a frontend
file is not known), the ⋮ menu (`DefaultUIController` actions: Configure Inspections, the go-to group, Show Import
Popups), and the passes' progress bars (the client fills no passes from the backend's model, so most likely none).
`StatusItemMerger` is still not applied.

Where the state mapping above was read (fable's ask, 2026-12-02): it is not in the community sources. It is JetBrains Client
263.7307.200's `intellij.rd.client.jar` (`IntelliJ IDEA.app/Contents/lib/`), class
`com.jetbrains.rdclient.daemon.FrontendTrafficLightRenderer`, method `fillDaemonCodeAnalyzerErrorsStatus`
(`javap -p -c`): its `tableswitch` over `FrontendTrafficLightRenderer$WhenMappings.$EnumSwitchMapping$0` sets
`errorAnalyzingFinished = false` for `INVALIDATED` and `IN_PROGRESS_LOCAL` and does nothing for `IN_PROGRESS_GLOBAL`
and `UP_TO_DATE`; the reason strings are `RdClientBundle.properties` in the same jar.

## Addendum 2026-12-02 02:49 IST: row 44's smaller gaps

Each is its own commit, with a test that fails without it.

- **Home folder as `~`:** `FileNode.update` writes a file row's folder with
  `FileUtil.getLocationRelativeToUserHome`, and JetBrains Client runs it on its side, so with the client's home:
  `/Users/me/demo/src` → `~/demo/src`. Ideate: `fileLocation` in `ui/ProblemsToolWindow.kt` (both tabs), with
  `user.home`, or the Termux home on Android where `user.home` is blank (as the connect page shortens paths).
- **`suppressOnErrorStripe`:** a problem whose `HighlightInfoModel.suppressOnErrorStripe` is set gets no scrollbar
  mark (`ErrorStripe.spots`). The flag is only applied in the client's closed jar; "no mark" is what its name says.
- **Tinted rd icons:** `ColorizedIconModel` now keeps its tint in `ClientSession.iconPaths` (`tinted` in
  `Completion.kt`, the same `colorize/RRGGBB/<path>` form the serialized blobs already use).
- **A tab in a project error's column:** `ProblemsView.offsetAt` counts a logical column, as `OpenFileDescriptor`
  opens it: a tab reaches the next tab stop (4, `IndentGuides.TAB_SIZE`), a column inside a tab is the tab's
  offset (`EditorUtil.calcOffset`). In `"\tStrin"` column 4 is `S`.
- **`StatusItemMerger`:** nothing to build. The class is deprecated ("Statuses have been simplified, so there is
  nothing to merge"), and no jar of JetBrains Client 263.7307.200 registers a `statusItemMerger` (all plugin XML
  searched), so the client merges no items. The item tooltip is settled already: the classic counter has none.

## Addendum 2026-12-02 02:57 IST: Enter on Project Errors, and the counter popup in JetBrains Client

- **Enter on a Project Errors row, checked live** (scratch backend, demo project, a build failed on `gre`): with the
  caret at 1:20 and the row `';' expected :5` selected, Enter moved the caret to 5:8, after `gre`, as a double
  click does.
- **"More actions" in the hover popup** is back since ideate-editor 5cc26c6 (row 102 step 1); nothing left for it.
- **The counter popup's lower strip, ⋮ menu and progress bars could not be read** from JetBrains Client 263.7307.200
  (own config, system, log and plugins folders; config confirmed in its log). The counter's items are plain
  `AXStaticText` with no action. A mouse move posted to the client's process (`CGEvent.postToPid`) gave the
  counter its hover background but no `TrafficLightPopup`, also with the client in front, and no new window came.
  An accessibility press on More Actions opened no popup either, so no popup row height was read (row 120). Reading
  these needs a real pointer on the client.

## Addendum 2026-12-25 05:18 IST: the menu on the file's row (issue 821)

`ProblemsView.Frontend.TreePopup` comes on every row, not only on problems. Read in the sources of
263.7307.200, not measured live:

| Action | On a problem | On the file's row | Why |
|---|---|---|---|
| Show Quick-Fixes | enabled when it has fixes | there, disabled | `FrontendShowProblemsViewQuickFixesAction.update` sets visible by the panel, enabled by the `ProblemNode` |
| Copy Problem Description | yes | hidden | `NodeAction.update`: `isEnabledAndVisible` only with data, and a `FileNode` gives none |
| Jump to Source | to the problem | opens the file | `FileNode.getNavigatable` is an `OpenFileDescriptor` without a place |

In the File tab the file is the shown one already, so Jump to Source only moves the focus to the
editor. Ideate gave null for this row, which a menu takes as "still loading", so it showed the
spinner for ever (`problemsMenu`, `ProblemsMenuTest`).

## Addendum (2026-12-25, 06:27 IST): View Options are in the project's file (issue 831)

Correction to the addendum of 2026-12-01 06:53 IST: JetBrains Client doesn't read `ProblemsViewState` from the file the
tabs are in. Two IntelliJ storages have similar names:

| Storage | File in the config folder | Holds, for example |
|---|---|---|
| `StoragePathMacros.PRODUCT_WORKSPACE_FILE` | `workspace/<ProjectId>.xml` | `FileEditorManager`, `ToolWindowManager` |
| `StoragePathMacros.WORKSPACE_FILE` | `projects/<hash>/.idea/workspace.xml` | `ProblemsViewState`, `StructureViewState`, `PropertiesComponent` |

Measured in JetBrains Client 263.7307.200, with one option put into each file: Group by Inspection from the project's
file was checked, Name from `workspace/<ProjectId>.xml` was not.

Ideate now keeps both states in the project's file. Values it wrote to the other file before move over once, when they
are first read or saved (`JetBrainsWorkspace.takeOver`): only if the project's file has nothing for that component, else
JetBrains Client's values stay. The old component is removed after that. When either file can't be read, nothing moves.
Test: `JetBrainsWorkspaceTest.problemsAndStructureMoveToTheProjectsFile`.

## Addendum 2026-12-28 08:38 IST: no state in the corner of a class file (issue 999)

IntelliJ never analyses a compiled file (`DaemonCodeAnalyzerImpl.isHighlightingAvailable`), so its editor gets no
`TrafficLightRenderer` (`ErrorStripeUpdateManager.isEditorEligible`), and the backend sends no analysis state for it.
Ideate took the missing state for "not loaded yet" and showed "Paused…" as long as the file was open.

| Opened file | JetBrains Client's corner | Ideate before | Ideate now |
|---|---|---|---|
| `Cursors.class` | empty | "Paused…" | empty |
| `String.java` from the JDK's sources | "Reader Mode" and the tick | the tick | the tick |

Measured in JetBrains Client 263.7307.200. A `.java` file from a library's sources was never affected. Not measured: a
class file in a diff.

## Addendum 2026-12-28 23:57 IST: the room between a toolbar's buttons (issue 1071)

Measured in JetBrains Client 263.7307.200 with Problems at the bottom:

| What | JetBrains Client | Ideate before | Ideate now |
|---|---|---|---|
| From one button to the next | 26 | 22 | 26 |
| The vertical strip | 38 wide, insets 5 above and 7 at the side | 32 wide, 7 and 5 | 38 wide, 5 and 7 |

This is not special to Problems. Each `ActionButton` has an `ActionButtonBorder`, 2 along the toolbar and 1 across it, in
every `ActionToolbarImpl` that sets no other; the Git log's toolbar has the same 26. So `ToolWindowToolbar` has it for all
tool windows, and the debugger's own size (26 × 24) is no exception any more: 22 × 22 is what is filled on hover.

## Addendum 2026-12-28 23:57 IST: disabled icons are gray (issue 1071)

A disabled icon kept its own colour at 40 %, so Problems' bulb stayed yellow. `IconLoader.getDisabledIcon` runs every icon
through the theme's `grayFilter`: -70, -70 in the dark themes, 33, -35 in the light ones. `IconButton` does the same for each
disabled button now. The most frequent colours of the bulb:

| Theme | JetBrains Client | Ideate now |
|---|---|---|
| Islands Dark | 5A5A5A | 5A5A5A or 5B5B5B |
| Islands Light | C7C7C7, BDBDBD | C8C8C8, BEBEBE |

The one step is rounding. Icons in panels that the backend paints come gray from there. The main toolbar's run buttons
keep their fainter icon. Not changed: the scope buttons of Find in Files, disabled rows in Search Everywhere, the pencil
in Keymap and the terminal's key bar, which fade their icons themselves.

## Addendum 2026-12-28 23:57 IST: the toolbar of an empty tab (issue 1071)

Seen in JetBrains Client 263.7307.200:

| What | JetBrains Client | Ideate before | Ideate now |
|---|---|---|---|
| File, nothing to show | View Options; Show Quick-Fixes and Open Editor Preview gray | no toolbar | the same |
| Expand All, Collapse All in File | never there (`HighlightingPanel.getTreeExpander` is null) | there with problems | never there |
| Expand All, Collapse All in an empty Project Errors | gray | could be pressed | gray |
| View Options | a small arrow in the corner (`ActionButtonLook.paintDownArrow`) | no arrow | the arrow |

Open: Project Errors has Open Editor Preview in IntelliJ too, and it works there with an error selected; Ideate has
neither the button nor the preview (issue 1078). A group in a toolbar that comes from the backend has no arrow yet.

## Addendum (2026-12-29, 00:13 IST): the counter popup's levels (issue 267)

The values read in JetBrains Client are in issue 1072, which builds what is missing.

## Addendum 2026-12-29 00:12 IST: Open Editor Preview in Project Errors (issue 1078)

The button is there as in IntelliJ (`ProblemsViewPanel.MyShowPreviewOption`): it can be pressed when the selected row has
a file that can be read. The option is the same one as in File, as both tabs read `ProblemsViewState.showPreview`.

- A problem shows its file with the caret at its line and column, a file row its file from the start
  (`ProblemNode.descriptor`, `FileNode.descriptor`). File rows can be selected now.
- The text is the open tab's, else it is read from the backend without opening a tab, again with each new list.
- While a file is being read its half stays empty, so that the tree doesn't change its width twice.

Different from IntelliJ: going from a problem to its file's row moves the preview to the start, where IntelliJ leaves it
(`DescriptorPreview` only goes to a descriptor with a place). The preview can't be typed in, as in File.

## Addendum 2026-12-29 01:20 IST: the level link and the menu in the counter's popup (issue 1072)

The popup over the problem counts has its second strip now, `TrafficLightPopup.createLowerPanel`: the link
"Highlight: All Problems" with None, Syntax, Essential and All Problems (`InspectionsLevel`). JetBrains Client's list has
all four. The strip is 25 high, the popup 67.

What JetBrains Client sends when a level is chosen, and Ideate too: the document's `RdDaemonModel.settings` gets the
level and `stateChanged` is fired with it. The backend then sets the file's level as it does for its own window. Seen
with a Java file of 8 problems:

| Level | The backend's answer |
|---|---|
| All Problems | 8 problems |
| Essential | none, the analysis finished |
| Syntax | none, the analysis finished |
| None | the analysis is off, the corner says OFF |

- The level shown is the document's own setting, so a library file says Syntax from the start.
- The popup stays while its list or its menu is open.
- The ⋮ menu has Configure Inspections…, which opens the backend's dialog.

Not in the menu: "'Next Error' Action Goes Through", "Show Auto-Import Tooltip" and Compact View. In JetBrains Client
they are settings of the client itself. The first two would have nothing to change in the backend from here: the
protocol has no message for them. Compact View would need the small icon in place of the counter in every editor.

Also not there: the link that switches power save mode off, and one link per language for a file with several. The
protocol has one level per document. Opened with the mouse, JetBrains Client's list marks its first row; Ideate's none.
