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
