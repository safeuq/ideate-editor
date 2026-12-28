# Settings (Preferences) and Project Structure windows (pending row 157)

Started 2026-12-02 23:04 IST, on the user's request "Next pending item: Preferences & Project Structure windows".
Read from JetBrains Client 263.7307.200's classes (`javap` on `intellij.platform.frontend.split` and
`intellij.platform.split.protocol.jar`) and from Ideate's sources. **Nothing here is built and nothing was run
live**: every "Not checked" line below is a guess until phase 0's logging run.

## Short answer

| Window | Who owns it in JetBrains Client | How it gets its content | What Ideate has today |
|---|---|---|---|
| Settings… (⌘,) | The client. It is the client's own Settings dialog (`ThinClientSettingsDialogFactory$ThinClientSettingsDialog`), and the backend never opens it | The page list is the client's own pages merged with the backend's (`ThinClientConfigurablesPatcher`); a backend page's body comes over `RemoteSettingsModel` as a `BeControl` | Nothing. No Settings window, no ⌘, action, no menu item (`MainMenuClientItems` has no Settings row; the client adds it to `FileMainSettingsGroup` itself) |
| Project Structure… (⌘;) | The backend. `ShowProjectStructureSettings` is in the backend's `MainMenu` answer (docs/plans/main-menu.md, addendum 2026-11-26 11:10) | The backend opens its Swing dialog, which reaches the client as a Lux dialog (`LxDialog`, docs/lux-protocol.md) | The menu item is shown. Not checked: whether clicking it opens the dialog in Ideate and whether its trees, lists and SDK combo work |

So the two windows are different jobs. Project Structure is "check and fix one more Lux dialog". Settings is a new
window of Ideate's own with a tree on the left and, for most pages, a backend-drawn panel on the right.

## Settings: what JetBrains Client does (seen in code)

### The model

`RemoteSettingsModel` is a root extension of the protocol (`protocol.getOrCreateExtension(RemoteSettingsModel::class)`,
`RemoteSettingsModel_GeneratedKt.getRemoteSettingsModel`), in `intellij.platform.split.protocol.jar`, package
`com.jetbrains.codeWithMe.model`.

```
RemoteSettingsModel
  remoteSettingsSessions: RdMap<RemoteSettingsSessionKey(projectId: RdProjectId), RemoteSettingsSession>

RemoteSettingsSession
  allHostSettings: List<ConfigurableInfo>        fixed when the session is made
  groupInfos:      List<ConfigurableGroupInfo>   fixed when the session is made
  plannedToDispose, canBeDisposed: RdProperty<Boolean>
  show, apply, cancel: RdSignal<Unit>
  configurablesModels: RdMap<String, ConfigurableModel>     key = the page's id
  navigate: RdSignal<String>          backend asks the client to select a page id
  updateSpotlights: RdSignal<String>  the search text, for highlighting inside backend pages

ConfigurableInfo(id, parentId, displayName, description, children: List<ConfigurableChild(id, displayName, weight)>,
                 weight, isTopComponentProvider, projectId, className)
ConfigurableGroupInfo(id, parentId, weight, displayName, description)

ConfigurableModel(id)
  contentComponent:  RdProperty<ConfigurableComponent>     ConfigurableComponent.content: RdOptionalProperty<ConfigurableComponentContent>
  topComponentModel: RdProperty<TopComponentModel>         topComponent: BeControl, topComponentControllerModel
  isModified: RdProperty<Boolean>
  checkIsModified, apply, reset: RdSignal<Unit>

ConfigurableComponentContent = BeControlConfigurableComponentContent(beControl: BeControl) | EmptyConfigurableComponentContent
```

Example of what a row is expected to look like (pattern only, not read from a live backend):
`ConfigurableInfo(id = "preferences.general", parentId = "appearance", displayName = "System Settings", weight = 0, …)`.

### The steps

| Step | Who | What (class and method) |
|---|---|---|
| 1 | Backend | Puts one `RemoteSettingsSession` per project into `remoteSettingsSessions`. The client only reads the map (`ThinClientRemoteSettingsManager.getSessionForProject`: `map[RemoteSettingsSessionKey(project.rdProjectId)]`) and treats a missing or `plannedToDispose` session as "no backend pages" |
| 2 | Client | Opening the dialog: builds the page tree from its own pages plus `session.allHostSettings` and `session.groupInfos` (`getRemoteConfigurablesWithGroups`, then `ThinClientConfigurablesPatcher.modifyOriginalConfigurablesList`), and fires `session.show` (`ThinClientSettingsDialog.initialize`) |
| 3 | Client | Selecting a backend page the first time: `session.configurablesModels.put(lifetime, id, ConfigurableModel(id))` (`ThinClientRemoteConfigurable.createComponent`), shows a loading panel, sets `model.contentComponent = ConfigurableComponent()` and waits once for its `content` (`requestContent`) |
| 4 | Backend | Sets `content` to `BeControlConfigurableComponentContent(beControl)`. The client turns it into a view with the ordinary BeControl registry (`ViewRegistryKt.getView(beControl, lifetime)`) |
| 5 | Client | "Is Apply enabled?": fires `model.checkIsModified` and reads `model.isModified` (`isModified()`) |
| 6 | Client | Apply: `model.apply.fire()` for each changed page, then `session.apply.fire()` (`applyAndClose`). Reset: `model.reset.fire()`. Cancel or close: `session.cancel.fire()` (`doCancelAction`) |
| 7 | Client | A page not looked at for a while is let go: `model.contentComponent.set(null)` (`disposeContentComponentIfPossible`; the client keeps a small first-in-first-out cache of page views, `FixedSizeFifoDeque`). When `plannedToDispose` is true and `configurablesModels` is empty the client sets `canBeDisposed = true` (`ThinClientRemoteSettingsManager.update`) |
| 8 | Backend | `session.navigate` with a page id: the client selects that page (`bindModel`: `Settings.find(id)`, `select`). A backend action that wants the Settings dialog asks the client with the remote topic `ShowSettingsRequest` (`ShowSettingsRemoteTopicListener`), because the dialog is the client's |

### Which pages are whose

`ThinClientConfigurablesPatcher` holds four fixed lists of page ids:

| List | Meaning | Ids (all of them) |
|---|---|---|
| `ONLY_CLIENT_CONFIGURABLES_IDS` | The client's own page is shown; the backend's is dropped | `preferences.lookFeel`, `preferences.customizations`, `reference.idesettings.quicklists`, `application.passwordSafe`, `preferences.keymap`, `preferences.editor`, `editor.preferences.tabs`, `editor.preferences.fonts.default`, `reference.settingsdialog.IDE.editor.colors` (+ `.ConsoleFont`, `.ColorSchemeFont`, `.DiffAndMerge`), `reference.settings.ide.settings.web.browsers`, `reference.settings.ide.settings.new.ui`, `consents`, `com.intellij.platform.ide.impl.presentationAssistant.PresentationAssistantConfigurable`, `reference.settings.ide.settings.notifications`, `Settings.Markdown`, `Settings.Mermaid`, `preferences.language.and.region`, `preferences.accessibility`, `editor.preferences.yamlOptions`, `editor.preferences.jsonOptions`, `jupyter.general.settings`, `preferences.toDoOptions` |
| `ONLY_HOST_CONFIGURABLES_IDS` | The backend's page is shown; the client's is dropped | `actions.on.save`, `Console`, `com.intellij.minimap`, `preferences.externalTools`, `ssh.settings`, `rsyncConfigurable`, `editor.preferences.gutterIcons`, `editor.preferences.folding`, `preferences.general`, `reference.settingsdialog.IDE.editor.postfix.templates`, `Errors`, `fileTemplates`, `preferences.fileTypes`, `preferences.intentionPowerPack`, `project.propDebugger`, `editor.breadcrumbs`, `preferences.editor.code.editing`, `editor.reader.mode`, `editor.preferences.appearance`, `editor.preferences.completion`, `editor.preferences.inline.completion`, `Settings.Markdown.SmartKeys`, `editor.stickyLines`, `Template Data Languages`, `database.data.views.appearance`, `database.data.csv.formats`, `DSTables`, `jupyter.settings.vcs`, `preferences.pathVariables`, `reference.idesettings.debugger.python`, `pyconsole`, two Django/Flask ids, `com.intellij.aiagentextensions.skills.settings` |
| `DROP_CONFIGURABLES_IDS` | Shown by neither | `CodeWithMe` |
| `CLIENT_TO_HOST_CHILDREN_IDS` | The client page's children move under the backend page | `editor.preferences.smartKeys` |

A backend page with no client page of the same id is simply added. Where both exist and neither list names the id,
the label gets a suffix from the bundle keys `thin.client.local.configurable.label` and
`provided.from.host.configurable.label`. `preferences.pluginManager` is treated on its own (the client has its own
Plugins page).

## What Ideate has to build on

| Piece | Where | Use |
|---|---|---|
| Backend controls drawn in Compose | `BackendToolWindowViews.kt` (`is BeneluxView -> LuxPanelHost(panel, lifetime, control.luxId, log)`), `LuxPanelHost.kt`, 29 `Be…` control kinds | A settings page's `beControl`. Not checked: which kind a page is. A Swing page sent as it is would be a `BeneluxView` (a Lux-drawn panel), which the tool windows already show |
| Lux dialogs | `LuxDialogs.kt`, `ui/lux/LuxDialogView.kt` | Project Structure, and any dialog a settings page opens (e.g. "Edit Template") |
| Ideate's dialog look | the `ui/dialog/` package (row 60), tree rows (`BeTreeRows.kt`, folder chooser) | The Settings window frame, its tree and its OK / Cancel / Apply row |
| Theme and keymap choice | The welcome footer's Theme ▾ and Keymap ▾ (row 51), `ideate.jetbrains.config` | The two client-only pages worth having first (Appearance, Keymap) |
| Search Everywhere's Actions tab | row 92's parked part (settings options) | Opens a Settings page by id once the window exists |

## Plan

### Phase 0: one logging-only run (nothing is sent that changes a setting)

Own scratch backend (own port, `-Didea.project.path=<scratch>`, own `idea.*` folders), Ideate with scratch
`ideate.jetbrains.config` and `ideate.data`. Log only, in `createModels`:

1. `protocol.remoteSettingsModel.remoteSettingsSessions.view`: when a session appears (at project open, or only
   after something asks), its key, `allHostSettings.size`, `groupInfos`, and every `ConfigurableInfo` as one line
   (`id | parentId | displayName | weight | className`). Save the list as
   `docs/plans/settings-host-pages.tsv`.
2. If no session appears within 30 s of the project opening: fire nothing; write that down. Then, in a second run,
   put one `ConfigurableModel("preferences.general")` into `configurablesModels`, set its `contentComponent`, and
   log the class of `content` and of its `beControl` (and, for a `BeneluxView`, the Lux panel's preferred size).
   Hard limit: one page, one request.
3. File ▸ Project Structure… from Ideate's menu: log whether a `LxDialog` arrives, its title and size, and take
   one screenshot. Close it with Cancel.

Done when: this file has an addendum with the three answers and the page list file exists.

### Phase 1: Project Structure

From phase 0's screenshot: fix what is wrong, as any Lux dialog (rows 60 and the "Backend dialogs follow every
preferred size" row are the model). Expected trouble, none checked: the left list and module tree, the SDK combo's
popup, the "+" popups, the size (IntelliJ's is about 1000 × 700, more than a phone has). ⌘; runs
`ShowProjectStructureSettings` (already in the keymap files). Each fix lands with a test or a sentence saying why
not (rule in `protocol-replay-tests.md`).

### Phase 2: the Settings window with backend pages only

- `session/RemoteSettings.kt`: `class RemoteSettings(protocol, projectId, log)` holding the session;
  `pages(): List<SettingsPage>` built by a pure function `SettingsTree.build(infos, groups, clientIds)` that
  applies the four lists above (as constants with the same names) and sorts by `weight` then name;
  `open(id)`, `isModified(id)`, `apply()`, `reset(id)`, `cancel()`, `release(id)` doing steps 3 to 7 exactly.
- `ui/SettingsWindow.kt`: Ideate's dialog frame; left a search field and the tree (IntelliJ: 250 dp wide, 24 dp
  rows, groups bold); right the breadcrumb, the page (a `LuxPanelHost` surface or whatever phase 0 found), and
  OK / Cancel / Apply. Apply is enabled from `isModified`, asked after every input event on the page as the
  client's dialog does.
- Open it from: the main menu (add "Settings…" where the client has it: `FileMainSettingsGroup`, before Project
  Structure…), ⌘, (`ShowSettings` in the keymap), the remote topic `ShowSettingsRequest`, and `session.navigate`.
- Tests: `SettingsTreeTest` (the four lists, the suffix rule, the order) as a function test; the open / apply /
  cancel sequence against the fake backend of `protocol-replay-tests.md` if its phase 1 exists by then, else a
  live check.

### Phase 3: Ideate's own pages

Only the two that have something to set today: Appearance (theme: Islands Dark / Light / follow the system) and
Keymap (the keymap choice, read-only list of shortcuts with search). They replace the client-only ids
`preferences.lookFeel` and `preferences.keymap`. Every other client-only id is left out of the tree, and the plan
says so here, until Ideate has a setting for it: Editor ▸ Font and Color Scheme are the next two.

### Phase 4: the rest

Search inside pages (`updateSpotlights`), the page's top component (`topComponentModel`, e.g. a scheme chooser),
Search Everywhere's settings options (row 92's parked part), and the phone layout (tree and page as two screens,
not side by side).

## Not known

- When the backend makes the session, and whether it needs the client to ask first. Step 1 is written from the
  client's side only; the backend's class was not read (it is not in the community sources).
- What `show` makes the backend do.
- The kind of `beControl` a page is, and whether one page can be a mix of real `Be…` controls and Lux panels.
- Whether a backend page can open while the backend shows no window of its own (the Lux panel needs a graphics
  device; tool windows already work this way, so probably yes).
- Whether Project Structure opens at all in Ideate today.
- How wide a page wants to be on a phone.

## Addendum (2026-12-03, 13:19 IST): phase 0 was run, the three answers

Run by fable: own backend on port 5997 (IntelliJ IDEA 263.7307.200, project vcs-demo, own `idea.*` folders), Ideate
from a scratch worktree at 4ee3c83 with a logging-only probe in `ClientSession.createModels` and scratch
`ideate.jetbrains.config` and `ideate.data`. Nothing was applied; `show`, `apply` and `cancel` were never fired.

**1. When the session appears.** On its own, with no request from the client. Two sessions arrive within one
second of the protocol being ready:

| Key | Pages | Groups | When (second run) |
|---|---|---|---|
| `RemoteSettingsSessionKey(projectId = null)` | 97 | 8 | 0.4 s after the models were made |
| `RemoteSettingsSessionKey(projectId = RdProjectId("…:3MpcioZx…"))` (the open project) | 271 | 9 (the 8 plus `ai`) | 0.75 s |

Both have `plannedToDispose = false`. The page lists are saved as `settings-host-pages.tsv` (the project's session)
and `settings-host-pages-no-project.tsv` (columns: id, parentId, displayName, weight, isTopComponentProvider,
className, children; the groups are the last rows, marked `GROUP`). Real example row:
`preferences.general | appearance | System Settings | 120 | false | com.intellij.openapi.options.ex.ConfigurableWrapper`
with children `consents, ide.date.format, http.proxy, …`. A top-level page has `parentId = root` (e.g.
`preferences.keymap`, `preferences.pluginManager`, `advanced.settings`). The backend's list still holds pages that
JetBrains Client replaces with its own (`preferences.lookFeel`, `preferences.keymap`), so
`ThinClientConfigurablesPatcher`'s lists are needed as planned. No row had `isTopComponentProvider = true` checked
(not counted).

**2. What a page is.** One request, `preferences.general`, made as the client does it (put
`ConfigurableModel(id)` into `configurablesModels`, set `contentComponent = ConfigurableComponent()`), without
firing `show`:

| Session | Answer | After |
|---|---|---|
| the project's | `BeControlConfigurableComponentContent` with a **`BeneluxView`** (a Lux-drawn panel, the kind `LuxPanelHost` already shows) | 84 ms |
| the one with `projectId = null` | `BeControlConfigurableComponentContent` with a `BeLabel` | 44 ms |

`isModified` was false and `topComponentModel` null in both. So: a page is a Lux panel, `show` is not needed to get
it, and the window should use the project's session. Not read: the `BeLabel`'s text in the session without a
project (probably a message that the page needs a project; a guess), and the Lux panel's preferred size.

**3. Project Structure.** It already opens. ⌘; in Ideate (keymap action `ShowProjectStructureSettings`) brought the
log line `Backend dialog 'Project Structure' (1024 × 815)` and the dialog drew whole: the left list (Project,
Modules, Libraries, Facets, Artifacts, SDKs, Global Libraries, Problems), the Project page (Name, SDK, Language
level, Compiler output) and Cancel / Apply / OK. Seen in one screenshot (not kept in the repository: it shows a local
path). Found: the dialog is 815 high in an 800 high window, so it reaches both window edges; phase 1 should check
what happens in a smaller window. Cancel was clicked through the agent MCP; that the dialog closed was not
confirmed before the app was stopped. Not tried: the File menu item itself, any other page of the dialog, typing
into it.

**What changes in the plan.** The "Not known" items "when the backend makes the session", "the kind of
`beControl`" and "whether Project Structure opens at all" are answered above. Phase 2 can start: the session to
read is the project's, and each page goes into the existing `LuxPanelHost`. Phase 1 shrinks to checking the other
Project Structure pages and the dialog's size in a small window. The probe (not in the repository) is 60 lines
that only log; it was thrown away after the run.

## Addendum (2026-12-03, 23:25 IST): phase 2 is assigned, and three facts for it

The user approved phase 2 on 2026-12-03 and it goes to intellij-android-ui. Read by fable before the brief:

| Fact | Where it was read | What it means for phase 2 |
|---|---|---|
| The page area's preferred size is 800 × 600 (`editor.setPreferredSize(JBUI.size(800, 600))`) | `SettingsEditor.java` line 391, `ConfigurableEditor.java` line 315 | The right side of the Settings window is 800 × 600 dp before the tree is added |
| The tree's share of the width is 0.2 by default (`SPLITTER_PROPORTION_DEFAULT_VALUE = .2f`, a `OnePixelSplitter`) | `SettingsEditor.java` lines 99 and 383 | The tree is 200 dp beside an 800 dp page (1000 dp together). The "250 dp wide" in the phase 2 text above was not from the code; use 0.2 |
| Ideate has no code for remote topics, and `ShowSettingsRequest` is not in the community sources | grep over `compose`, `desktop`, `android` and the IntelliJ sources | Opening the window from `ShowSettingsRequest` is the last step of phase 2 and starts with finding the class in the client's jars |

Also seen: `ShowSettings` and `ShowProjectStructureSettings` are already in Ideate's keymap files
(`resources/keymaps/$default.xml`, `Mac OS X 10.5+.xml`), and Ideate's own dialog frame is
`ui/dialog/DialogWrapper.kt`. Not checked: whether the backend's File menu already carries a Settings item.

## Addendum (2026-12-03, 23:37 IST): step A, the tree rules and the page calls

Built in `session/RemoteSettings.kt` (`SettingsTree`, `PageCache`, `RemoteSettings`), tested in
`SettingsTreeTest.kt`. No UI yet. `ClientSession.remoteSettings` is made when the project's `RdProjectId` is known and
reads the session keyed `RemoteSettingsSessionKey(that id)`, never the `projectId = null` one.

**The lists.** `SettingsTree`'s four sets match `ThinClientConfigurablesPatcher`'s bytecode and the table above. The
class also has a fifth set, `PROJECT_LEVEL_CONFIGURABLES`, used only for an error log. A backend page whose id is not
on `ONLY_HOST_CONFIGURABLES_IDS` gets the internal id `<id>.fromHost` in the client; without client pages that has
no visible effect, so Ideate does not do it.

**The tree rules** (`SettingsTree.build`):

| Rule | From | Example |
|---|---|---|
| A backend page is kept unless it is client-only or `CodeWithMe` | `ThinClientConfigurablesPatcher.shouldKeepHostConfigurable` | `preferences.keymap` left out, `preferences.general` kept |
| The tree is built from `parentId` only | the client | the 45 ids in `children` columns with no row of their own are all under the client-only Color Scheme page |
| Every level: weight descending, then the name in natural order, ignoring case | `Weighted.COMPARATOR` (`StringUtil.naturalCompare`) | `Item 2` before `Item 10` |
| A group with one entry is replaced by it, which takes the group's weight; an empty group is dropped | `ConfigurableExtensionPointUtil.replaceGroupWithSingleConfigurable` (registry `ide.settings.replace.group.with.single.configurable` = true) | the `ai` group (weight 15) becomes the page Skills with weight 15 |
| A page whose parent is left out is left out with its children, unless the parent is a node without a body (below) | an open question, decided below | |
| A page with the same id as a group is one node: the page, with the group's children once | `ThinClientConfigurablesPatcher.modifyOriginalConfigurablesList` (bytecode offsets 397 to 449): a backend group gets a node only when `ConfigurableGroupEP.find(id)` is null and no page with that id is already in the map | `proofread` (Natural Languages) is both a group and a page |

**Orphans.** With every client-only page simply left out, 15 backend pages lose their parent: `editor.breadcrumbs`,
`editor.stickyLines`, `editor.preferences.appearance`, `editor.preferences.completion`, `editor.preferences.folding`,
`editor.preferences.gutterIcons`, `reference.settingsdialog.IDE.editor.postfix.templates`,
`editor.preferences.smartKeys`, `Console`, `editor.preferences.import` (under `preferences.editor`), and
`reference.settingsdialog.IDE.editor.colors.ByScope`, `…colors.com.intellij.openapi.vcs.actions.VcsColorsPageFactory`,
`…colors.com.intellij.collaboration.ui.codereview.ReviewColorsPageFactory` (under
`reference.settingsdialog.IDE.editor.colors`). With their 5 kept children (Popup and Inline under Code Completion;
web, sql, js and react options under Smart Keys) that is 20 pages. The user decided "Go with option (c)" (2026-12-03,
23:33 IST): `SettingsTree.CLIENT_PARENTS_WITHOUT_BODY` keeps `preferences.editor` as "General" (weight 190) and
`reference.settingsdialog.IDE.editor.colors` as "Color Scheme" (180) under Editor, as nodes without a page body,
until Ideate has those pages. Names and weights: ApplicationBundle `title.editor` and `title.colors.and.fonts`;
`groupWeight` in intellij.platform.lang.impl.xml line 955 and intellij.platform.ide.impl.xml line 1790.

**Counts** from `settings-host-pages.tsv` (271 pages, 9 groups):

| Case | Kept | Left out | Editor rows |
|---|---|---|---|
| With General and Color Scheme (what `pages()` returns) | 248 | 23 (the client-only ids present) | 18 |
| Without them | 228 | 43 | 16 |

Top level, in order: Appearance & Behavior (group, 7), Editor (group), Plugins, Version Control (11 children), Build,
Execution, Deployment (group, 11), Languages & Frameworks (group, 20), Skills (weight 15), Tools (group, 21), Backup
and Sync, Advanced Settings. The brief's figure of 17 Editor rows counted Natural Languages twice (group and page).

**Plugins stays.** The client drops the backend's Plugins page only with registry `reworked.plugin.manager.enabled`,
default false.

**The page calls** (`RemoteSettings`): `open` puts `ConfigurableModel(id)` into `configurablesModels` for the page's
lifetime and requests the content; the last 6 pages shown are kept (`PageCache`, the client's `FixedSizeFifoDeque`
of size 6 from `PerProjectCache`), an older one is let go with `contentComponent.set(null)`. `session.apply` fires only
on OK: `ThinClientSettingsDialogFactory$ThinClientSettingsDialog.applyAndClose(boolean)` (javap) calls super, then
`getRemoteSession().getApply().fire()`. The Apply button is `ConfigurableEditor.java` line 80
(`myApplyAction.actionPerformed -> apply()`), which calls `ConfigurableEditor.apply()` at line 149: it applies only the
page (each page's `model.apply`) and does not go through `applyAndClose` (`SettingsDialog.java` line 240, called from
`doOKAction` at line 232). `canBeDisposed` is set for every session when `plannedToDispose` is true and
`configurablesModels` is empty (`ThinClientRemoteSettingsManager.update`). Open, apply and cancel have no test yet:
the fake backend (row 113, 9c968fe) has no `RemoteSettingsModel` scenes yet; the order-of-calls test comes with step C.

## Addendum (2026-12-04, 00:01 IST): step B, the Settings window

Built in `ui/SettingsWindow.kt` (the window), `session/RemoteSettings.kt` (open / shown / release split, the search
filter, the first-page rule), `session/SettingsDialogState.kt` (the stored file), `ClientSession` (the window's calls on
the rd thread) and `ClientScreen.rootKeys` (⌘,). Tests: `SettingsWindowRulesTest` (filter, first page, path, stored
file) and `RemoteSettingsPagesTest` (against the fake backend: seven pages shown, the first is let go, its content
is `null` again, and showing it once more sends a second `ConfigurableComponent` whose content arrives).

**The page calls.** `open(id, lifetime)` is `ThinClientRemoteConfigurable.createComponent`: the model goes into
`configurablesModels` (removed at the lifetime's end only if it is still the same model) and `isModified` is
followed; once per page per window. `shown(id)` is ancestorAdded → `requestContent`, on every selection: if
`contentComponent` is null a new `ConfigurableComponent` is set and its content awaited once (`PageCache.shown` too).
`release(id)` is ancestorRemoved → `disposeContentComponentIfPossible`, for the page being left: it does nothing
while the page is among the last 6 shown; when `PageCache` drops a page, its content lifetime ends,
`contentComponent` is set to null and `OpenPage.content` / `surface` go back to null (loading).

**Sizes**, all from intellij-community 263.7307.200 `platform-impl/…/options/newEditor/` unless named:

| What | Value | Source |
|---|---|---|
| Page area | 800 × 600 | `editor.setPreferredSize(JBUI.size(800, 600))`, SettingsEditor.java:391 |
| Tree share | 0.2, OnePixelSplitter (1 dp line in `JBColor.border()`), draggable | SettingsEditor.java:99, :383 |
| Stored keys | `settings.editor.selected.configurable` (saved on every selection), `settings.editor.splitter.proportion` (saved at close) | SettingsEditor.java:97, :98, :229, :564 |
| Search panel border | 7 top, 5 left, 6 bottom, 5 right | SettingsEditor.java:376 |
| Banner border | 11 top, 6 left, 0 bottom, 10 right (not centered) | SettingsEditor.java:526 |
| Crumbs | bold (`getFontStyle` BOLD), padding `LEFT_RIGHT` 5 / `TOP_BOTTOM` 3, gaps left 5 right 9; separator: the drawn `>` path, its last 30 % (`0.3 * rightGap + leftGap` clip) | SettingsEditor.java:127-131; platform-api Breadcrumbs.java:68-69, :503-527, :578-610 |
| Node without body | border 11 / 16 / 16 / 16; description (HTML JLabel) then 11; links indented, 4 below each | ConfigurableEditor.java:307-325, ConfigurablesListPanel.kt |
| Link indent | 22 = `CheckBox.iconSize` 18 − `CheckBox.borderInsets.left` 1 + `CheckBox.textIconGap` 5 (code defaults; theme values not read) | platform-api ui/dsl/builder/SpacingConfiguration.kt:125-130 |
| Bold rows | the top-level rows (`node.getParent() instanceof MyRoot`), not "groups": Plugins, Skills etc. are bold too | SettingsTreeView.java:760-762 |
| Tree renderer / viewport | border 2 / 10 and viewport top 5: **not used**; the tree is Ideate's `ProjectTreeView` (its row height, indent and insets) | SettingsTreeView.java:206, :720 |
| Minimum dialog | 900 × 700 without a page argument: **not applied**, the window fits inside Ideate's window instead (brief) | SettingsDialog.java:141 |

**Title**: "Settings" — `CommonBundle.settingsTitle()` (ide-core CommonBundle.java:118): `title.settings` = "Settings",
except `title.settings.mac` = "Preferences" on macOS before Ventura (SettingsDialog.java:129, no page argument).
**Buttons**: `SettingsDialog.createActions` (SettingsDialog.java:203-220): OK, Cancel, Apply (Reset and Help not
added); on macOS DialogButtons puts OK last: `[Cancel] [Apply] [OK]`. Apply is enabled from the shown page's
`isModified`; a click applies each modified open page. OK: `applyAndClose(open page ids)`, then the pages end.
Cancel / Escape: the pages end, then `session.cancel`.
**First page**: the stored id; with none stored `preferences.lookFeel`; if that id is not in the tree (a stored id
that is gone, or lookFeel, which phase 2 leaves out), the first entry (SettingsEditor.java:402-407). So the first
open shows Appearance & Behavior.
**No session** (`remoteSettings` null or not ready): the window opens with an empty tree and nothing selected — the
client would show only its own pages (`ThinClientRemoteSettingsManager.isRemoteSessionReadyForUse` false), and
Ideate has none yet.
**Empty node branch** (`label.select.configuration.element`): cannot happen — `SettingsTree.build` drops empty groups
and the two client nodes always have children — so it is not built.
**Stored file**: `settings-dialog.json` in `ideate.data` (desktop `Main.kt`) and a shared preference of the same name
on Android, e.g. `{"settings.editor.selected.configurable":"preferences.editor","settings.editor.splitter.proportion":0.2}`.
**⌘,**: `ShowSettings` is taken in `rootKeys.perform` and never sent to the backend.

**Seen live** (backend 5999, vcs-demo, dark, compact; log `Settings window opened: 256 pages`):

| Shot | What it showed |
|---|---|
| a) window at 1728 × 1084 | Appearance & Behavior selected (nothing stored yet); tree 200 dp, page 799 dp, rows 22 dp (compact `Tree.rowHeight`). The group description showed as raw `<html><body>…` here; fixed after the shot (rendered as HTML) |
| b) System Settings | the backend's Lux panel drew whole (radio groups, check boxes, the directory field); breadcrumb "Appearance & Behavior › System Settings"; Apply disabled |
| c) Appearance & Behavior | description and the 7 links; a click on "System Settings" selected it in the tree (shot b) |
| d) Editor ▸ General | the 10 links (Auto Import … Sticky Lines) |
| e) "fold" | Editor › General › Code Folding only |
| f) app window 800 × 600 | the dialog fills the window, tree 160 dp (0.2); macOS's window buttons draw over the dialog's title |
| reopen | Editor ▸ General selected again; the file held `preferences.editor` |

No shot shows a local path in the status bar (the shots end above it). Nothing was applied; vcs-demo's diff stayed
the one line.

**Not done**: the history Back / Forward toolbar beside the banner (SettingsEditor `withHistoryToolbar`); Apply is not
re-checked through `checkIsModified` after input (it follows `isModified` only); the terminal's ⌘, was not tried
live; `ShowSettingsRequest`, `session.navigate` and the main-menu item (later steps).

Fix (2026-12-04, 00:04 IST): the window's height leaves out the app's title-bar strip (`maxOf(TitleBarArea.height, Islands.toolbarHeight)`, as `TitleBarSpacer` measures it, above and below since the dialog is centred), so macOS's window buttons no longer draw over it (re-shot a and f); and the page cache follows ThinClientRemoteConfigurable exactly: a page goes first in `PageCache` only when its content arrives (requestContent's callback) or when it is shown again already loaded (ancestorAdded), and `release` does nothing while the content is still loading (disposeContentComponentIfPossible).

## Addendum (2026-12-04, 00:24 IST): step C, changing settings

Sources: intellij-community 263.7307.200 `platform/platform-impl/src/com/intellij/openapi/options/newEditor/` unless
named; ThinClientRemoteConfigurable is javap of the JetBrains Client 263.7307.200 `intellij.platform.frontend.split.jar`.

**A. When a page is checked again.**
- `ConfigurableEditor.eventDispatched` (ConfigurableEditor.java:200-216): mouse pressed / released / dragged and key
  pressed / released on the page (or a popup over it) call `requestUpdate` (:218); `afterActionPerformed` (:182) too.
- `requestUpdate` queues on `DebouncedUpdates.forScope(…, "SettingsModification", 1000).runLatest(…)` (:69). Its
  default is throttle mode (ide-core DebouncedUpdates.kt:62): the first item starts a 1000 ms timer, later ones only
  replace the item; then `updateIfCurrent` → `updateCurrent` (:241), which SettingsEditor overrides (:322-328) with
  `checkModified(page)`.
- `ExternalUpdateRequest` (subscribed at :118) runs `updateCurrent(page)` at once. ThinClientRemoteConfigurable's
  `createComponent` advises `model.isModified` and publishes it on every change. The advise's first call happens before
  `myConfigurableModel` is set (bytecode 160 vs 167), so `isModified()` returns false without firing `checkIsModified`.
- `ConfigurableEditor.select` (:258-276) calls `updateCurrent` too: every selection checks the page once.
- `isModified()` (javap): fire `checkIsModified`, return `isModified.value` (the value the client has *now*).

**B. The modified set.** `OptionsEditorContext.modified` (OptionsEditorContext.kt:25, a CopyOnWriteArraySet, so
insertion order). `checkModified` / `checkModifiedForItem` (SettingsEditor.java:829-859) add or remove the page by
`isModified()`; `updateStatus` (:640-650) enables Apply when the set is not empty (`isModified()`), "Revert changes"
when the shown page is in it (`isResetActionEnabled`, :671). The Apply button (`myApplyAction`, ConfigurableEditor.java
:80) → SettingsEditor's `apply` override (:280-320): `checkModified(current)`, then for each page in the set:
`configurable.apply()`, then if `!isModified()` remove it. (`myLeaveState` skipping is not followed: it only marks
pages the user did not touch, which a remote page cannot report.)

**C. OK and Cancel.** OK: `SettingsDialog.doOKAction` (:232) → `applyAndClose` (:240): `editor.apply()` as B, then
`super.doOKAction()` closes and disposes the dialog (the pages' lifetimes end, models removed), then
ThinClientSettingsDialog fires `session.apply`. Cancel / Escape: `doCancelAction` (:254) → `SettingsEditor.cancel`
(:609-620): `configurable.cancel()` for each modified page — ThinClientRemoteConfigurable has no `cancel` (javap), so
nothing is sent — then the dialog closes, then `session.cancel`.

**D. Revert changes.** The banner's `ActionLink(myResetAction)` (ConfigurableEditorBanner.java:32, made at
SettingsEditor.java:375), text UIBundle `configurable.reset.action.name` = "Revert changes". An ActionLink is a button
bound to the action: always shown, drawn disabled while the action is. Click → `ConfigurableEditor.reset` (:155) →
`ConfigurableCardPanel.reset` → `configurable.reset()` (javap: `model.reset` only if the content has arrived) →
`updateCurrent(page, reset = true)`: `fireReset` (out of the set) then `checkModified` (back in if the backend still
says modified, until its `isModified` changes). The dialog's "Revert All" is not shown (`isResetButtonNeeded = false`,
SettingsDialog.java:95-96).

**E. A page becomes modified and OK follows at once.** OK uses the set as it is when OK runs: if the backend's
`isModified = true` has already reached the client, the page is in the set (put there by the ExternalUpdateRequest
check, or by OK's own `checkModified(current)` for the shown page) and applies; if not, the set does not hold it and
no page applies — only `session.apply`. Ideate does the same (tests f and g below).

**Built.**
- `ClientSession`: `settingsModified` (LinkedHashSet, the set), `settingsCurrent`, `settingsStatus`
  (`SettingsStatus.applyEnabled` / `revertEnabled`, Compose state); `checkSettingsPage` (checkModifiedForItem),
  `updateSettingsStatus`, `applyModifiedSettingsPages` (B, for Apply and OK), `revertSettingsPage` (D),
  `recheckSettingsPage` (A's delayed check, only if still the shown page), `closeSettings(ok)` (C); the log line is
  now `Settings window opened: N tree nodes` (it counts tree nodes, groups included).
- `RemoteSettings`: `open(id, lifetime, modifiedChanged)` follows `isModified.change` (skips the first call, as above);
  `applySession()` replaces `applyAndClose`; `release` is split into `leave(id)` (ancestorRemoved: not visible, then
  the dispose check) and the private `disposeIfPossible(id)` (disposeContentComponentIfPossible), which the cache calls
  alone — before, the cache's call cleared `shownId` and could let go of the visible page.
- `LatestAfterDelay` (session/): the throttled latest-wins queue; `SettingsWindow` queues the shown page's id after a
  page event that `rechecksPage` accepts (LxMouseEvent Pressed / Released / Moved with a button down, LxKeyEvent
  Pressed / Released).
- `SettingsWindow`: Apply from `settingsStatus.applyEnabled` (any modified page, also on another page); the banner's
  "Revert changes" link (`Link`, disabled colour while disabled, on the crumbs' baseline); onDispose does what Cancel
  does if neither OK nor Cancel ran (the project closed, the screen changed).
- Size: the root pane minimum 900 × 700 (SettingsDialog.java:141) whenever the window can hold it; the page area takes
  the extra height (south panel measured). Below that the dialog fits the window.
- Loading: ThinClientRemoteConfigurable makes `JBLoadingPanel(BorderLayout(), disposable)` (bytecode 18-45, start
  delay left at its default -1), so LoadingDecorator shows at once (LoadingDecorator.kt:157); no dimmed layer —
  `overlayBackground` is null and `startLoading()` takes no snapshot (JBLoadingPanel.kt:75-76, LoadingDecorator.kt
  :245-263); the big spinner over "Loading…" (CommonBundle `tree.node.loading`) in `ContextHelp.FOREGROUND`
  (`Label.infoForeground`, JBUI.java:2281), 6 apart in a 10 border (`customizeLoadingLayer`, :136-147); fades out in
  500 ms (`LoadingLayerAnimator`, :280-287).

**Tests** (`RemoteSettingsFakeBackendTest`, fake backend; exact `seen` lists):

| Test | Seen |
|---|---|
| a. open + shown | `model added http.proxy`, `content asked http.proxy`, `checkIsModified http.proxy` (the select check); content in `OpenPage` |
| b. two modified, OK | `checkIsModified preferences.general` (current), `page apply http.proxy`, `checkIsModified http.proxy`, `page apply preferences.general`, `checkIsModified preferences.general`, `model removed preferences.general`, `model removed http.proxy`, `session apply` |
| c. Apply on another page | `checkIsModified preferences.general`, `page apply http.proxy`, `checkIsModified http.proxy`; no `session apply`; Apply stays enabled until the backend says not modified |
| d. Cancel | `model removed preferences.general`, `model removed http.proxy`, `session cancel` (window closes first, as SettingsDialog then ThinClient) |
| e. 7 pages, page1 again | `content released page1`, then `content asked page1` again; content arrives again |
| f. modified then OK at once | `checkIsModified` (external), `checkIsModified` (OK's current), `page apply`, `checkIsModified`, `model removed`, `session apply` |
| g. OK before the value arrives | `checkIsModified`, `model removed`, `session apply` (nothing applied) |
| Revert | content not arrived: no `page reset`; after: `page reset http.proxy`, `checkIsModified http.proxy`; link off once the backend says not modified |
| Leaving a loaded page in the cache | keeps its content |
| The visible page pushed out of the cache | keeps its content |

`LatestAfterDelayTest`: two items 100 ms apart run once, the latest, at the first one's delay. The window's onDispose
has no test: compose/jvmTest has no Compose UI test setup.

**Seen live** (backend 5999, vcs-demo, dark, compact, app 1728 × 1084; Appearance & Behavior ▸ System Settings,
"Reopen projects on startup", originally on). Dialog 1000 × 733 (700 root + title bar).

| Shot | What it showed |
|---|---|
| c1 | box cleared; right after the click Apply was still disabled, one screenshot (about 2–3 s) later Apply and "Revert changes" were enabled — the delayed re-check, not the backend's `isModified` (the backend did not push it) |
| c2 | after "Revert changes": box back on, Apply and the link disabled |
| c3 | cleared again, Apply (disabled after), Cancel, ⌘,: the box shows off (kept) |
| c4 | set on, Cancel, ⌘,: still off (Cancel kept nothing) |
| c5 | set on, OK, ⌘,: on (original); closed with Cancel |

No shot shows a local path (the shots end above the status bar). vcs-demo's diff stayed the one line. Also seen: the
"Loading…" layer at first open of System Settings.

**Not done**: `afterActionPerformed` (no IntelliJ actions run inside the window); input in a popup over the page (Lux
popups go through LuxDialogs, not the page) does not ask for the re-check; the exact time to enable was not measured
below screenshot resolution.

## Addendum (2026-12-04, 00:35 IST): step D research (the other ways in), and JetBrains Client's dialog measured

Research only; nothing in this addendum is built. Read from the client 263.7307.200 jars
(`plugins/remdev-plugin/lib/modules/intellij.platform.frontend.split.jar`, `intellij.platform.split.jar`,
`lib/intellij.platform.rpc.topics.jar`), the backend's `intellij.platform.backend.split.jar` (the IntelliJ IDEA app
backend.sh runs) and intellij-community 263.7307.200 sources.

### 1. The main menu's "Settings…"

| Where | What the code does | Example |
|---|---|---|
| `PlatformActions.xml:395-398` | `FileMainSettingsGroup` = `ShowSettings`, `ShowPlugins`; the backend's answer holds only `ShowProjectStructureSettings` in it (main-menu.md, 11:10 addendum) | client, Windows/Linux: File ▸ Settings… (Ctrl+Alt+S), Project Structure…, Plugins… |
| `ShowSettingsAction.update` (ShowSettingsAction.java:31-32) | `setEnabledAndVisible(!ActionPlaces.isMacSystemMenuAction(e))`; `isMacSystemMenuAction` = `SystemInfo.isMac && (e.isFromMainMenu() \|\| e.getInputEvent() != null)` (ActionPlaces.java:307-309) | client, macOS: no Settings… in File; main-menu-client-items.tsv (read on macOS) has Plugins… after Project Structure… and no Settings row |
| `MacOSApplicationProvider.kt:78-100` | `desktop.setPreferencesHandler { … showSettingsDialog(project of the last focused frame, or the default project) }` | client, macOS: app menu ▸ Settings… ⌘, |

What step D builds, following that:
- Android (in-app menu): add `Row("File", "", "Settings…", Kind.ITEM, <the label before Project Structure…>)` to
  `MainMenuClientItems`, enabled, opening the window as ⌘, does; shortcut text from the keymap's `ShowSettings`.
- Desktop on macOS (`MacMenuBar`, system menu bar): nothing in File; set `Desktop.getDesktop().setPreferencesHandler`
  to open the Settings window of the focused project window, which gives the app menu's Settings… ⌘, as the client
  has it. Today ⌘, is handled by `ClientScreen`'s `ShowSettings` key; check that the two do not both fire.
- Desktop on other systems: as Android.

### 2. `RemoteSettingsSession.navigate` (backend → client, `ISignal<String>`)

- Sent by the backend's settings session (`BackendRemoteSettingsHost$createNewSession$2$mySettings$1.selectImpl`):
  a backend page calls `Settings.KEY.getData(…).select(configurable)` (a link inside a page to another page), and the
  backend fires `navigate(id)`.
- Client (`ThinClientRemoteSettingsManager.bindModel`, lambda `bindModel$lambda$0$2`): `DataManager
  .getDataContextFromFocusAsync()`, then `Settings.KEY` from it; none (no Settings dialog in focus) → nothing.
  Else `settings.find("$id.fromHost") ?: settings.find(id)`, then `settings.select(it)`.
- Ideate: in the Settings window only; select the tree node whose backend id is `id` (the `.fromHost` form first,
  as in the client). Window closed → ignore. `session.navigate` is per session, so `RemoteSettings.bind` advises it.

### 3. The remote topic `ide.show.settings.dialog` (`ShowSettingsRequest`)

- Topic: `ShowSettingsRemoteTopicKt.SHOW_SETTINGS_REMOTE_TOPIC = ApplicationRemoteTopic("ide.show.settings.dialog",
  ShowSettingsRequest.serializer())`.
- Payload `ShowSettingsRequest(projectId: ProjectId?, isDefaultProject: Boolean, configurableId: String?, filter:
  String?, groupDisplayNames: List<String>)`, e.g. `{"projectId":…,"isDefaultProject":false,"configurableId":
  "preferences.sourceCode","filter":null,"groupDisplayNames":[]}`.
- Sent by the backend's `BackendShowSettingsUtil` (extends `ShowSettingsUtilImpl`): `doShow(…)` and
  `showSettingsDialog(project, groups)` call `SHOW_SETTINGS_REMOTE_TOPIC.sendToClient(…)` instead of opening a
  dialog. So any backend code that opens Settings (a notification's "Configure…", an intention, an inspection's
  settings link) ends here.
- Client `ShowSettingsRemoteTopicListener.handleEvent`: project = default project if `isDefaultProject`, else
  `findProjectOrNull(projectId)`; on the EDT (`ModalityState.any()`):
  1. If any visible window is a `DialogWrapperDialog` whose wrapper is a `SettingsDialog` → do nothing.
  2. `groupDisplayNames` empty: `ConfigurableVisitor.find(id in {configurableId, "$configurableId.fromHost"},
     listOf(getConfigurableGroup(project, true)))`; none → nothing; else
     `ShowSettingsUtilImpl.showSettingsDialog(project, ConfigurableVisitor.getId(found), filter)`.
  3. Else: the groups of `getConfigurableGroup(getConfigurables(project, true), project)` whose display name is in
     the list (`findGroups`, recursive); project and groups present → `ShowSettingsUtil.showSettingsDialog(project,
     groups)`.
- How it reaches a client: `RemoteTopicApi.subscribe(): Flow<RemoteTopicEventDto>` (fleet RPC, in
  `intellij.platform.rpc.topics.jar`); `RemoteTopicEventDto(topicId: String, projectId: ProjectId?, serializedEvent:
  SerializedValue)`. Ideate has no topic subscriber today. It already calls fleet RPC APIs (`kernel/SearchKernel.kt`,
  `FindInFilesKernel.kt`), so step D adds a `kernel/RemoteTopicsKernel.kt` that subscribes once per connection and
  hands `ide.show.settings.dialog` events to `ClientSession.openSettings(projectId, configurableId, filter)`; every
  other topic id is logged once by id and dropped.
- What Ideate does with the request: the project's window opens Settings at `configurableId` (`.fromHost` first) with
  `filter` in the search field; already open → nothing (step 1). `groupDisplayNames` (a dialog limited to some
  groups) is not built in step D: logged and opened as a full dialog; that would be a deviation and goes to fable
  first if it is ever seen.

Open questions before building: the exact JSON of `SerializedValue` for this topic (read it from a live event, logging
only, as in the research rules), and which backend action sends it on vcs-demo (candidate: a notification's settings
link).

### 4. JetBrains Client's Settings dialog, measured

From runtime's picture (scratchpad r156 `client-settings-system.png`, 1800 × 1400 px at scale 2, macOS, font size 12;
divided by 2, ± 0.5):

| What | JetBrains Client | Ideate (8a608b5, c1 shot, scale 1) |
|---|---|---|
| Dialog | 900 × 700 | 1000 × 733 at an app window of 1728 × 1084 |
| Tree row pitch | 25 (Appearance 113.5 → Accessibility 138.5; selection band 176-201) | 22 |
| First tree row top, from the window top (title bar included) | 76 | — (measure in the build) |
| Search field | x 8.5-235.5, y 39-66.5 (227 × 27.5) | — |
| Tree panel width (to its border) | 244 | 200 |
| Breadcrumb | both parts bold, a small grey `›` between, centre y 46.5; then the "project level" icon | both bold, `›` |
| Right of the breadcrumb | Back ←, Forward →, Pin | none (Back/Forward phase 4; Pin not planned) |
| Row extras | project-level icon at the right (x ≈ 229) on System Settings, File Colors, Scopes, Required Plugins, Path Variables, Version Control; Plugins count badge "7"; grey "Client" after Advanced Settings | none |
| Bottom bar | separator at y 649, help "?" at left, Cancel / Apply / OK 71 × 28 | Cancel / Apply / OK, no help button |

So the tree rows are 3 units taller in the client (25 against 22), and the tree is 44 wider. These are not fixed in
this addendum; they go to fable as a list (row height, tree width, the project-level icon, the help button, Pin).

## Addendum (2026-12-04, 01:02 IST): step D part 1, built, and the first live `ide.show.settings.dialog`

Built: File ▸ Settings… before Project Structure… off macOS (`ClientSession.withSettings`, shortcut from the
keymap's `ShowSettings`); on macOS `MacMenuBar` sets `Desktop.setPreferencesHandler` for the window that last gained
the focus. Both, and ⌘,, go through `ClientSession.showSettings` → `chosenAction = "ShowSettings"` → the screen's one
flag, so at most one window opens. `RemoteSettings.bind` advises `navigate`; the open window selects `find(id)`.
Tree rows 25 (`SettingsLook.treeRowHeight`). `kernel/RemoteTopicsKernel.kt`: `RemoteTopicApi.subscribe()` once per
project kernel (one per connection here), logging only.

The live event, sent by Search Everywhere ▸ Actions ▸ "Settings for New Projects…" on vcs-demo (first candidate tried):

```json
{"topicId":"ide.show.settings.dialog","projectId":null,
 "serializedEvent":{"projectId":null,"isDefaultProject":true,"configurableId":null,"filter":null,
                    "groupDisplayNames":["ROOT GROUP"]}}
```

- `serializedEvent` is plain JSON of `ShowSettingsRequest` (no wrapper); the DTO's own `projectId` is null too.
- `groupDisplayNames` is not empty for this action: `["ROOT GROUP"]` (the whole tree's root group), so part 2's
  routing meets the groups branch (step 3 of section 3) at once, with the default project. No join token is in it.

## Addendum (2026-12-04, 01:15 IST): step D part 2, routing `ide.show.settings.dialog`

Built in `ClientSession.routeShowSettings` / `openRequestedSettings`, following ShowSettingsRemoteTopicListener:

| Request | What Ideate does |
|---|---|
| any, while a Settings window is open in any project window of the app | nothing, logged |
| `isDefaultProject: true` | the backend's settings session whose key has no project id (it exists: the live keys were `[null, 23888a6f-…:3Mq9…]`), shown by the first project window on the connection; no deviation |
| `projectId: {"id": "b1rfs89gic1li0bn2a5j"}` | the window whose kernel project id is that `id`; none → logged |
| `groupDisplayNames: []` | opens at `configurableId` (`find(id)`, no `.fromHost`), `filter` in the search field; not in the tree → logged |
| `groupDisplayNames` not empty | the tree of `SettingsTree.forGroups`; no page to select, no filter |

What "ROOT GROUP" is: `ConfigurableExtensionPointUtil.java:250` names the root `SortedConfigurableGroup` "ROOT GROUP", so
`findGroups` over `getConfigurableGroup(getConfigurables(project, true), project)` finds the root itself. A dialog for a
list of groups (`ShowSettingsUtilImpl.kt:222-236` → `SettingsDialogFactory.create(project, groups, …)`) lists the pages
of each group one after another (`SettingsTreeView.java:584-601`, `MyRoot.buildChildren`). So `["ROOT GROUP"]` is the
whole tree, and another name gives that group's pages. Assumed, not read from the client: `findGroups` stops at a
matching group (does not look inside it).

Second live request, sent by Search Everywhere ▸ Actions ▸ "Show Full Line settings" (`FullLine.ShowSettingsAction`):

```json
{"topicId":"ide.show.settings.dialog","projectId":null,
 "serializedEvent":{"projectId":{"id":"b1rfs89gic1li0bn2a5j"},"isDefaultProject":false,
                    "configurableId":"editor.preferences.completion.popup","filter":null,"groupDisplayNames":[]}}
```

It opened Settings at Editor › General › Code Completion › Popup. Tried without a request: "Build Tool Settings"
(a group), "Branches Pane Settings" (a group), "Hints Settings…" (`ShowParameterHintsSettings` ran, sent nothing
without an editor).

Remote topics: one subscription per connection. `BackendConnection.remoteTopicsOwner` is the session whose project
kernel subscribed (the first with a kernel); when that project closes, the next session on the connection with a
kernel subscribes.

Open: the default project's dialog keeps the title "Settings"; the client's title for it is not checked. `navigate` of
the default project's session is not followed (bind follows the shown project's session only).

Correction (2026-12-04, 01:17 IST): the guess above about `findGroups` is replaced by the bytecode. `ShowSettingsRemoteTopicListener.findGroups` filters `collectGroupsRecursively(root)`, which lists every group at every depth, root first, and keeps all whose display name matches, so a match inside a match is kept too (its pages are listed again). `SettingsTree.forGroups` now does the same; test `SettingsMenuAndGroupsTest.aMatchInsideAMatchIsKeptToo`.

## Addendum (2026-12-04, 01:41 IST): the Settings window's layout against JetBrains Client

Client values: read with client-inspector from JetBrains Client 263.7307.200 (fresh config, Inter 13, normal density,
macOS, scale 2). Ideate measured with `IDEATE_UI_DENSITY=normal` (an exception to the usual compact runs, because the
client values are normal density), app window 1300 × 900, so the dialog is at its full size. Bounds from compose-ui's
semantic tree; baselines from ideate-window screenshots at scale 2 (2 px a unit): the last row of ink of a word without
descenders, plus one, minus the dialog's top. The same method on the client's picture gives the client's own numbers
(tree 17, breadcrumb 51, button text 19 below the drawn top), so the two sides are compared the same way. All values in
units from the dialog's top-left corner, title bar included.

| Item | Client | Ideate before | Ideate after | Same or difference |
|---|---|---|---|---|
| Window title | "Settings – vcs-demo" | "Settings" | "Settings – vcs-demo" (`settings.title.project`); the default project's stays "Settings" | same |
| Dialog size / minimum | 900 × 700 / 900 × 700 (preferred 982 × 716) | 1000 × 733 | 900 × 700, cut to the app window | same |
| Title bar | 29 | 32 + 1 line = 33 | 28 + 1 line = 29 | same |
| Left panel, divider, right panel | 0-244, divider 1 at 244, right from 245, 655 wide | 0-200, divider at 200, right from 201 | 0-244, divider at 244, right from 245 (`firstLeast` 244 on the SplitPane) | same; 244 is a fixed value here, the client's is the tree's widest row (see below) |
| Search row panel | y 29-76, 47 tall, insets 7, 5, 6, 5 | y 33-74, 41 tall, insets 7, 5, 6, 5 | y 29-76, 47 tall | same |
| Search field drawn box | 228 × 28 at (8, 39) | 190 × 28 at (5, 40) | 228 × 28 at (8, 39) | same |
| Search text baseline | y 57 (empty field, from the inspector) | y 59 ("Search" placeholder) | y 58 | 1 unit lower: the shared SearchTextField centres its text in the 28 box; not changed here |
| Tree top, row height | from y 76, rows 25 | from y 74, first row at 78 (Tree.border top 4), rows 25 | from y 76, first row at 76, rows 25 | same |
| Tree row text baseline | 17 below the row top | 18 | 17.5 (ink: cap top 7 below the row top on both sides) | Ideate's Inter raster is 1 px taller at scale 2; placed at 17 (`textBaseline`) |
| Header (banner) | y 29-65, 36 tall, insets 5, 6, 6, 10 | y 33-65.5 (32.5), insets 11, 6, 0, 10 (non-centered) | y 29-65, 36 tall, start 6, end 10 | same |
| Breadcrumb baseline | y 51 | y 59.5 | y 51 | same |
| Page area top | y 65 | y 65.5 | y 65 | same |
| Page panel insets | 5, 16, 10, 16 | the backend's Lux panel brings its own | same, Lux's own: the first line's ink top at y 79.5 and x 261 on both sides | same (Ideate adds no padding here) |
| Button row | y 649-700, 51 tall, insets 9, 12, 8, 12 | y 688-733, 45 tall (line + 8, 12) | y 649-700, 51 tall (line + 11, 15, 11, 15 around the drawn buttons) | same |
| Cancel / Apply / OK | drawn 72 × 28 at x 645, 729, 813, y 661; gap 12 drawn (6 between the 78 slots); OK's slot edge 888, drawn edge 885 | drawn 72 × 28 at x 748, 832, 916, y 697; OK's drawn edge 988 | drawn 72 × 28 at x 645, 729, 813, y 661; OK's drawn edge 885 | same |
| Button text baseline | 19 below the drawn top (22 below the slot top) | 19.5 | 19.5 | Inter raster 1 px taller, as the tree |
| Help button, Back / Forward / Pin, project-level icon, Plugins badge, grey marker text | present | not built | not built | not in this task |

Compact density: IntelliJ's sources have no compact value for any of these (`SettingsTree.rowHeight` is one theme value,
SettingsEditor's and DialogWrapper's borders don't depend on it), so compact uses the same sizes. The one thing that
changes is the search box: Ideate's compact SearchTextField is 24 high, so the search row is 43 and the tree starts at 72.

Notes:
- The tree width: the client's OnePixelSplitter keeps proportion 0.2, but `setHonorComponentsMinimumSize(true)` with
  `HONOR_THE_FIRST_MIN_SIZE` keeps the tree at its minimum, which SettingsTreeView raises to its widest row
  (SettingsTreeView.java:829-843). With this install's pages that is 244. Ideate keeps 244 as the least first pane
  (SplitPane `firstLeast`), so a backend with longer page names would give the client a wider tree than Ideate.
- One compact run showed System Settings' page blank (the Lux pane laid out 0 × 0) after several page switches; a fresh
  run with the same code showed it, and it did not come back. Not explained; noted so a later run can watch for it.
- The south padding is Settings' own (`SettingsLook.southPadding`). Other dialogs still use `DialogLook.southPadding`
  (8, 12 without the buttons' 3), so their buttons sit 3 higher and 3 further right than the client's would; not
  checked against the client here.

## Addendum (2026-12-04, 01:55 IST): the Settings tree's selection band and its width (row 157)

Read from IntelliJ 263.7307.200: SettingsTreeView.MyTreeUi (SettingsTreeView.java:1049) extends WideSelectionTreeUI;
its `paintRow` (WideSelectionTreeUI.java:274-332) fills the selected row with `fillRect` from the viewport's x across
the viewport's width, so the band is square (no arc) and covers the whole tree, scroll bar strip included. The colour is
`RenderingUtil.getSelectionBackground(tree)` = `JBUI.CurrentTheme.Tree.Selection.background(isFocused(tree))`; the tree
sets `ALWAYS_PAINT_SELECTION_AS_FOCUSED` (SettingsTreeView.java:158), so `isFocused` is true whenever the window is
active, whether or not the tree has the focus. Islands Dark: `Tree.selectionBackground` #2A4371 (window active),
`Tree.selectionInactiveBackground` #33353B (window not active).

Width: SettingsTreeView.java:827-846. Each row the renderer is asked for adds
`getLeftMargin(level)` = 3 + level × (11 + ICON_GAP 5) + MyRenderer's preferred width (border 10 + 10, node icon slot 16
(chevron or empty, DefaultControl's width), BorderLayout gap ICON_GAP − 1 = 4, the text's width; plus 4 + 16 for the
project icon when the page is project-level) + tree insets (0) + the vertical JBScrollBar's 14 while it shows, capped at 300;
the view's minimum width only grows. The rows counted are every row on an expanded path (BasicTreeUI's layout cache asks
the renderer for all of them, not only those on screen). Client example: "Build, Execution, Deployment" (level 0, bold)
3 + 10 + 16 + 4 + 187 + 10 + 14 = 244.

Measured at scale 2 the same way on both sides (pixel rows/columns of the band's colour), normal density, units from the
tree's left edge and the dialog's top.

| Item | Client | Ideate before | Ideate after | Same or difference |
|---|---|---|---|---|
| Band shape | square | rounded (radius 4) | square | same |
| Band x, width | 0-244, 244 (whole tree) | 13-232, inset 13 left, 12 right | 0-227, the whole tree | same (the tree's own width differs, next rows) |
| Band top, bottom | row top 176, 25 tall | 25 tall | 25 tall | same |
| Colour, window not active (picture) | #33353B | #33353B | #33353B | same |
| Colour, window active, tree not focused | #2A4371 (from the source) | #33353B | #2A4371 (`LocalWindowInfo.isWindowFocused`) | same by code; not seen live (below) |
| Colour, window active, tree focused | #2A4371 | #2A4371 | #2A4371 | same by code; not seen live |
| Tree width rule | widest rendered row, ≤ 300, never shrinks | fixed 244 | widest row by the same sum, ≤ 300, never shrinks | same rule |
| Tree width with this backend | 244 (its picture has more pages, the scroll bar shows) | 244 | 227: 17 rows fit, no scroll bar; "Build, Execution, Deployment" 184 wide in Ideate's Inter SemiBold: 3 + 30 + 184 + 10 | difference in input, not rule: fewer pages and 3 narrower text than the client's 187 |

Notes:
- Ideate's agent-driven runs never make the app window the active OS window, so `isWindowFocused` is false and both
  live shots show #33353B; the #2A4371 case needs a real click on the window.
- Not built: the project icon slot (Ideate doesn't know which pages are project-level), so a project-level row is 20
  narrower than the client's; hover: the client's WideSelectionTreeUI paints no hover in this tree, Ideate still paints
  its rounded hover. Both reported, not changed.
- Shots (scratchpad r157S-live): before-unfocused.png, before-clicked.png, after-unfocused.png, after-clicked.png.

## Addendum (2026-12-04, 02:09 IST)

Row 157 (g): the Settings tree paints no hover. JetBrains Client sets `SettingsTreeView.MyTreeUi`
(SettingsTreeView.java:1026-1027), a `WideSelectionTreeUI` on `BasicTreeUI`; only `DefaultTreeUI`
paints tree hover (DefaultTreeUI.java:132, :364, `TreeHoverListener`). Ideate's
`treeRowHighlight` (ProjectTreeView.kt) drops the hover colour when `wideSelection` is set; the
project tree keeps it. Test: `TreeRowHighlightTest`.

| Part | JetBrains Client | Ideate before | Ideate after | Same |
|---|---|---|---|---|
| Hover on a non-selected Settings row | none | rounded box | none | yes |

## Addendum (2026-12-23, 13:21 IST): one part at a time on a narrow window (issue 537, D36)

A phone at 420 dp gave the tree 244 dp and the page 176. Now a window narrower than 600 dp shows the tree or the page, each over the whole width (`SettingsPanes`). The banner is then an arrow, the page's own name and "Revert changes" (`NarrowBanner`).

| Step | What happens |
|---|---|
| Settings opens | the tree, with the last page selected; opened at a given page, that page |
| tap on a row | its page; the chevron only unfolds |
| arrow keys | the selection moves; Enter opens a page |
| arrow in the banner, Android's Back | the tree, same scroll place, same open groups; the next Back is Cancel |
| link from a page to another | that page |

The page stays selected in the session while the tree shows, so its delayed check still runs: a box ticked just before going back turns Apply on. Apply, OK and Cancel work from both.

Checked at 420 × 800 on the desktop and on an emulator (393 × 807 dp, Search with the keyboard open, font size 150 %). A phone held sideways is wider than 600 dp and shows both parts.

## Addendum (2026-12-25, 06:20 IST): the found option on its page (issue 674)

The Settings window sends its search text to the backend (`RemoteSettingsSession.updateSpotlights`, as
`FrontendSpotlightPainter`), and the backend marks the option on the page it paints.

| Search | Page | What shows |
|---|---|---|
| "wrap comments" | Code Style > Java | the JavaDoc tab, the words marked, the rest dimmed |
| "caret blinking" | Editor > General > Appearance | two options with a ring |
| "cyclic scrolling" | Advanced Settings | only that setting |
| "feature envy" | Inspections | the tree filtered, the words marked |

- The backend applies the text 0.2 s after a page opened, so it is sent when the page is chosen, and once more when
  its content is there (the backend listens from the first page on).
- The backend keeps the text after the window closed. A new window sends its own, also an empty one.
- `SpotlightPainter` skips `enableSearch` for a page found by its name, so such a page kept the filter of the search
  before: "advanced settings" after "caret blinking" said "Nothing found". Ideate sends an empty text when the page's
  name starts with the search (D99).
- JetBrains Client sends null when the focus goes to the page. Tried: Inspections and Advanced Settings then show their
  whole list, with another row under the pointer. Intentions does the same by its code. Ideate keeps the text (D99).

## Addendum 2026-12-28 08:27 IST: the clear icon focuses the search field (issue 1001)

In IntelliJ the ✕ is painted inside the text field (`TextFieldWithPopupHandlerUI.ClearExtension`), so a press on it
puts the caret in the field, as a press anywhere in it does. In Ideate the icon only left a caret alone that was there
already: a field without it stayed without, and the next keys went elsewhere. It now takes the focus. This goes for
every field with the icon (`SearchTextField`). IntelliJ's side is from its sources, not tried.
