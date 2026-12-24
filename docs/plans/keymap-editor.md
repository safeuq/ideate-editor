# Plan: changing shortcuts (issues 488 and 323)

2026-12-23, IST. Plan only, nothing is built. Sources: IntelliJ community 263.7307.200 (`platform/platform-impl/src/com/intellij/openapi/keymap/impl/`, called `keymap/impl` below), bytecode of JetBrains Client 263.7307.200 and of the IntelliJ IDEA 2026.3 backend, and a live JetBrains Client measured with the inspector.

## Short answer

JetBrains Client does not save a changed shortcut to the backend. The keymap belongs to the client:

1. The change is written into the client's own keymap file, `<config>/keymaps/<name>.xml`.
2. The client then sends its whole active keymap to the backend with `RemoteControlSession.setHostKeymap`, the same signal Ideate already sends when a session opens and when Keymap ▾ changes (`session/LuxDialogs.kt`, `sendHostKeymap`).
3. The backend uses it for the session only and sets its own keymap back when the session ends.

There is no other call. So Ideate needs keymaps it can change, a file for each, and the dialog. The protocol part is done.

## What the client does, step by step

Example: the active keymap is "macOS" and the user gives Reformat Code the shortcut ⌃⌥R.

| Step | Class | Result |
|---|---|---|
| 1. Assign Shortcut | `ActionSearchEverywhereContributor.showAssignShortcutDialog` → `KeymapPanel.addKeyboardShortcut` with the main window as parent, no `SystemShortcuts` | the "Keyboard Shortcut" dialog, filled with the action's first shortcut |
| 2. OK with a conflict | `KeymapPanel.showConfirmationDialog` | "This shortcut is already assigned to other actions. …": Remove, Keep, Cancel. Remove takes the shortcut from the other actions |
| 3. Which keymap | `SafeKeymapAccessor.keymap()` → `KeymapSchemeManager.getMutableKeymap` | a keymap that came with the IDE can't be changed, so a child is made: "macOS copy" (then "macOS copy 1", …) with parent `Mac OS X 10.5+`. A keymap the user made is changed itself |
| 4. Add | `SafeKeymapAccessor.add` | the shortcut goes after the ones the action has. For an id that starts with `$`, the matching `Editor…` action gets it too (`$Copy` → `EditorCopy`) |
| 5. Apply | `KeymapSchemeManager.apply` → `KeymapManagerImpl.setKeymaps` → `fireActiveKeymapChanged` | "macOS copy" is active and saved. From Search Everywhere this happens at once; from the Settings page, on Apply or OK |
| 6. Send | `UnattendedHostSession.viewSession$6.activeKeymapChanged` | `setHostKeymap(RemoteControlKeymap("macOS copy", xml, "Mac OS X 10.5+", parent…))` |

`viewSession$6` listens only to `activeKeymapChanged`, not to `shortcutsChanged`. Step 5 always fires the first, even when the active keymap stays the same, so every edit is sent.

### What the backend does with an edited keymap

`UnattendedHostRemoteControlHandler` (`createControlModelOnProtocol$lambda$11`, `convertKeymapsFromProtocol`):

| Case | Result |
|---|---|
| The backend has no "macOS copy" | the keymap sent before is removed (`SequentialLifetimes.next()`), then a new one is made from the new XML. Every edit is taken |
| The backend has its own "macOS copy" | the backend uses its own and ignores the XML |

The second case is real when the backend is the user's own machine. It has the same effect in JetBrains Client: keys still follow the client's keymap, because the client looks them up itself, and only texts the backend writes (tooltips) show the backend's shortcut. The plan keeps this as it is.

### The file

`KeymapImpl.writeScheme`. Only the actions that differ from the parent are written, sorted by id. An action with no shortcut left is an empty element:

```xml
<keymap version="1" name="macOS copy" parent="Mac OS X 10.5+">
  <action id="ReformatCode">
    <keyboard-shortcut first-keystroke="meta alt l" />
    <keyboard-shortcut first-keystroke="ctrl alt r" />
  </action>
  <action id="Unwrap" />
</keymap>
```

If an action's list becomes the parent's again, its element goes away (`areShortcutsEqualToParent`).

### Conflicts

`KeymapImpl.getConflicts(actionId, shortcut)`: every other action with the same first stroke, unless both have a second stroke and those differ. Left out are the action itself, the `$X` twin of an `EditorX` action, and an action that borrows its shortcut from this one (`getActionBinding`; `BOUND_ACTIONS` in Ideate).

The dialog lists a conflict only when the action has a place in the action tree (`ShortcutDialog.setShortcut`: `path != null`). A conflict it can't list doesn't count, and the question in step 2 is not asked.

### Keys while the field has focus

`IdeKeyEventDispatcher.kt:303`: no shortcut runs while a `ShortcutTextField` has focus. In the field, `ShortcutTextField.processKeyEvent` gives Escape, and Enter once there is a stroke, to the dialog when no modifier is down. Every other key becomes the stroke; pressing a modifier alone does nothing. Pressing and releasing a modifier twice within 300 ms records a double press (`ModifierDoubleClickShortcutDetector`), e.g. "double ⇧".

## Measured: the Keyboard Shortcut dialog

300 × 250 with the title bar (29). Sizes in dp, density NORMAL.

| Part | Size and place |
|---|---|
| Action name | 34 high, insets 10/10/5/10: "Reformat Code" in the normal colour, " in Main Menu \| Code \| …" in gray, cut at the right |
| First field | 280 × 34 at x 10, right under the name; + icon at its right end; no caret |
| Second row | 5 below: check box "Second stroke:" 121 × 25, field 159 × 34 at x 121, disabled until ticked |
| Conflicts | 64 high, insets 10/10/0/10: warning icon 16, "Already assigned to:" with 2 to its left, then one row per action, 21 high, scrolling. Not shown without conflicts |
| Buttons | 50 high, insets 8/12/8/12: Help 28 × 28 left; Cancel 78 × 34, 6 between, OK 78 × 34. OK is disabled without a stroke |

The + icon's menu (`ShortcutTextField.showPopup`) offers the keys the field can't take: Enter, Escape, Tab, Shift+Tab, and so on ("Set ⏎").

## Measured: the Keymap page (for 323)

In the Settings window (900 × 700), content insets 11/16/16/16.

| Part | Size and place |
|---|---|
| Keymap combo box | 200 × 34; gear 26 × 24, 4 to its right |
| Link "Get more keymaps in Settings \| Plugins" | under the combo box |
| Toolbar | 34 high, buttons 26 × 24: Expand All, Collapse All, Edit Shortcut, Show conflicts with system shortcuts; at the right the search field 245 × 34, Find Actions by Shortcut, Clear Filtering |
| Tree | insets 4/12/4/12, rows 24; shortcuts as key caps at the row's right; matches of the search in tan |
| Conflict banner | 34 high under the tree: "Select Column, Generate…, Select Child Menu Item and 15 more…" |
| A row's right-click menu | rows 26: Add Keyboard Shortcut, Add Mouse Shortcut, Add Abbreviation, separator, "Remove ⌥⌘L" per shortcut; Remove All with more than two; Reset Shortcuts when the action was changed |

Not measured: the gear's menu.

## Steps

### A. Keymaps that can be changed (no visible change)

- `ui/keymap/Keymap.kt`
  - `Keymap` gets `canModify` and, for a user keymap, its own actions as immutable data: `actionId → shortcuts` (keyboard, mouse and double press, so a mouse shortcut in a file isn't lost). Bundled keymaps keep `resourcePath`.
  - `xmlText()` writes a user keymap as `writeScheme` does.
  - `KeymapManager.applyChange(changed: Keymap)`: puts it in the list, makes it active, saves its file and `keymap.xml`, and calls the listeners also when the active name stays the same. `setActiveKeymap` returns early in that case today, so an edit would never be sent.
  - `mutableKeymap(keymap)`: `getMutableKeymap` with the names "{0} copy" and "{0} copy {1}".
  - `popupKeymaps()`: a user keymap comes right after its parent (`keymapComparator`).
- `ui/keymap/KeymapEdits.kt`: `withShortcut`, `withoutShortcut`, `conflicts`, line by line from `doAddShortcut`, `doRemoveShortcut` and `getConflicts`.
- `ui/keymap/KeymapShortcuts.kt`
  - The cached table is also checked against the keymap object, not only its name.
  - **Backend shortcuts along the parent chain.** `FrontendActionsRegistrationHost.registerKeymapShortcuts` adds them to every keymap the client has, by name, so a child inherits them. `tableFor` looks only for the active name. With "macOS copy" active, every action known only from the backend would lose its shortcut.
- Files: `~/.ideate/keymaps/<name>.xml` on desktop; on Android the same through `preferenceText`, plus one entry with the list of names. A file that can't be read is logged and skipped, and left alone, so a broken file is never overwritten.
- Tests: the file above written and read back; a change that ends at the parent's list writes no element; "macOS copy" then "macOS copy 1"; an edit of the active keymap reaches the listener; `toModel` carries the new XML; a backend-only action keeps its shortcut in the copy.

### B. The dialog and Assign Shortcut (closes 488, unblocks 286)

- `ui/dialog/KeyboardShortcutDialog.kt` on `DialogWrapper`; `ui/component/ShortcutTextField.kt`; the second-stroke row uses `Checkbox`.
- `KeymapDispatcher` and `ModifierGestureDispatcher` stay out while a `ShortcutTextField` has focus.
- The place text comes from `ActionSearch`'s group paths (`GROUP_ROOTS`), with "Main Menu | " in front for the main menu and "Other" for the rest.
- The question in step 2 uses `MessageDialog`.
- Search Everywhere: "Assign Shortcut ⌥↩" at the footer's right (issue 286).
- Tests: the measured layout; ⌃⌥R recorded and no action run; Escape closes; Enter confirms only with a stroke; Remove, Keep and Cancel; a conflict without a place is not counted; double ⇧ recorded.
- Live: give Reformat Code ⌃⌥R on a scratch backend and use it; check the backend's log for the received keymap; reconnect; restart Ideate.

### C. The Keymap page in Settings (issue 323)

After B, as its own plan addendum: the tree, search, find by shortcut, the scheme combo box and its gear menu (Duplicate, Rename, Restore Defaults, Delete), and changes held until Apply (`KeymapScheme`).

## Left out, and why

| What | Why |
|---|---|
| Add Mouse Shortcut, Add Abbreviation | part of the Keymap page (C). Mouse shortcuts in a file are kept |
| Conflicts with macOS's own shortcuts (`SystemShortcuts`) | Search Everywhere's dialog doesn't check them (`systemShortcuts` is null). Only the page does |
| Reading the user's IntelliJ keymaps folder | Ideate never reads or writes the user's own config |

## To decide

1. **Name of the copy.** Follow the client ("macOS copy"), although a backend that has its own "macOS copy" then shows its own shortcuts in its tooltips? Proposed: yes, as the client does.
2. **Android without a keyboard.** The field needs real keys; the + menu has only the special ones. Proposed: as the client, nothing more. It works with a hardware keyboard.
3. **Order.** A and B now, C later. Proposed: yes. B gives the whole path, from the dialog to the backend, with one window.

## Not known

- Everything about the backend is from bytecode, not from a run. Step B's live check covers it.
- Whether the phone's backend takes a user keymap. It is the same handler, but it wasn't tried.

## Addendum (2026-12-23, 09:29 IST): decisions, and step A

intellij-head, 2026-12-23: yes to all three questions. The copy is named as in JetBrains Client, Android gets only what the client has, and A and B come before C. Added to the plan:

- **The way back.** Until C there is no Reset or Remove. Choosing the parent in Keymap ▾ gives its shortcuts back, and the copy stays in the list, also after a restart.
- **Files.** Written to a temporary file and then renamed. The file name is the scheme manager's (`CURRENT_NAME_CONVERTER`, `FileUtil.sanitizeFileName(name, false)`), and a taken name gets a number from 2:

| Keymap | File |
|---|---|
| `macOS copy` | `macOS copy.xml` |
| `Mac OS X 10.5+ copy` | `Mac OS X 10_5_ copy.xml` |
| `../../a/b:c` | `______a_b_c.xml` |

- **An active keymap that can't be read.** Its parent is used when the file still names it, else the default, with one log line. The file is left alone, and a new copy doesn't take its name.
- **Android** uses the same files, in the app's own folder, not preferences as planned.

Two corrections to the plan above:

- For an id that starts with `$`, the client also adds the shortcut to a second action. Its name comes from the text `Editor {0}`, so for `$Copy` it is "Editor Copy", with a space. No such action exists, so this has no effect. Ideate leaves it out.
- The parent of `Mac OS X 10.5+` is `$default`, not `Mac OS X`.

Built in `ui/keymap/Keymap.kt` (`KeymapManager.loadUserKeymaps`, `mutableKeymap`, `applyChange`), `KeymapXml.kt`, `KeymapEdits.kt` and `connect/StoredFolder.kt`; tested in `UserKeymapTest`.

## Addendum (2026-12-23, 09:50 IST): step B

Search Everywhere's Actions tab has "Assign Shortcut ⌥↩" at the right end of its footer, and the link or ⌥↩ opens the Keyboard Shortcut dialog. Built in `ui/dialog/KeyboardShortcutDialog.kt`, `ui/component/ShortcutTextField.kt` and `ui/keymap/KeyboardShortcutInput.kt`; `ActionSearch.placeOf` gives an action's place in the keymap's tree. Tested in `KeyboardShortcutDialogTest`, `KeyboardShortcutInputTest`, `ActionSearchTest` and `SearchEverywhereTest`.

**⌘Q and ⌘W** are recorded and do nothing else, as in the client. macOS gives ⌘Q to the field first and then also to the app menu's Quit. The client ignores that Quit while a modal dialog is open; Ideate ignores it while the shortcut dialog or its question is open (`AssignShortcutDialogs.open`), and only then.

| What | In Ideate |
|---|---|
| A double press | "⇧ ⇧" on a Mac, "Shift Shift" elsewhere. Written `shift shift` in the file |
| Conflicts | Only actions with a place in the tree are listed and count. Remove takes the shortcut from every conflicting action, listed or not |
| Place of an action from a plugin, macro or intention | "in Other": those groups aren't known here yet. The Keymap page needs them |
| Actions Ideate runs itself (Close Project, Exit) | No link: they have no id of their own in the backend's keymap |
| The dialog's Help button | Left out, as in Ideate's other dialogs |

Checked live against a scratch backend:

| Check | Result |
|---|---|
| ⌃⌥R for Reformat Code, Remove for Run… | `keymaps/macOS copy.xml` has `ReformatCode` with ⌥⌘L and ⌃⌥R, and an empty `ChooseRunConfiguration`; "Host keymap: macOS copy" is sent; ⌃⌥R reformats |
| Restart of Ideate and the backend | the copy is active again and is sent |
| A backend with its own "macOS copy", where ⌃⌥R is Go to Line and Reformat Code is ⌃⌥8 | ⌃⌥R still reformats: keys follow Ideate's keymap |
| ⌘W, ⌘Q, then macOS's Quit event with the dialog open | both recorded, Ideate stays open. After Escape, Quit asks its usual question |
| Way back | project menu, IntelliJ IDEA Home, Keymap ▾, IntelliJ (macOS): active and sent. The copy stays in the list, below its parent |

The way back is a detour: Keymap ▾ exists only on the backend's Home project, not on Ideate's own connection screen and not in Settings.

Not checked: ⌘Q from a real keyboard. The keys and the Quit event were sent to the app separately. Which shortcuts such a backend's own tooltips show was not looked at. Android was compiled, not run.

## Addendum (2026-12-23, 10:50 IST): plan for the Keymap page (step C, issue 323)

From the IntelliJ 263.7307.200 sources (`com.intellij.openapi.keymap.impl.ui`) and Ideate's code. Nothing here has been run yet. "Measure first" marks what must be seen in JetBrains Client before it is built.

### Stages

| Stage | Contents | What the user can do after it |
|---|---|---|
| C1 | The page in Settings: keymap combo box, tree with shortcuts, right-click menu with Remove, Remove All and Reset Shortcuts, Apply / Cancel / Revert | Take back a shortcut given in Search Everywhere; change the keymap without the Home project |
| C2 | Add Keyboard Shortcut from the menu, double click, Enter and the toolbar's Edit Shortcut | Change any action's shortcut on the page |
| C3 | Search field, Find Actions by Shortcut, Clear Filtering | Find an action by name or by its keys |
| C4 | Gear menu: Duplicate, Rename, Restore Defaults, Delete | Delete the copies |
| C5 | Add Mouse Shortcut, Add Abbreviation | |

Each stage is one push with its tests, measurements and Before/After pictures.

### C1: the page in the Settings window

Today every page of the window is the backend's. `SettingsTree.build` drops `preferences.keymap`, because it is one of the client's own pages (`ONLY_CLIENT_CONFIGURABLES_IDS`), and Ideate has none.

- `session/RemoteSettings.kt`: `SettingsTree.CLIENT_PAGES`, with one entry: id `preferences.keymap`, name "Keymap" (`keymap.display.name`), weight 65, at the root (intellij.platform.ide.impl.xml:1004). `build` adds it. `SettingsNode` gets `isClientPage`, so the window doesn't ask the backend for it.
- `ui/settings/ClientSettingsPage.kt`: an interface with `isModified`, `apply()` and `reset()`, as `Configurable` has.
- `ui/SettingsWindow.kt`: Apply is enabled when the backend's status says so or the client page is modified. Apply and OK apply the client page too. "Revert changes" resets it when it is the page shown. Cancel throws its changes away.

### C1: changes held until Apply

- `ui/keymap/KeymapSchemes.kt`, from `KeymapSchemeManager` and `KeymapScheme`:
  - `KeymapScheme(original, current)`, both the immutable `Keymap`.
  - `select(scheme)`, `mutable(keymap)` (a bundled keymap gives a new "macOS copy", which is then selected), `isModified`, `reset()`, `canReset(actionId)`, `resetAction(actionId)`, `apply()`.
  - `isModified` is true when the selected keymap is not the active one, when a keymap was changed, or when the list differs.
- `ui/keymap/KeymapEdits.kt`: `withoutAnyShortcut(actionId)` for Remove All, and `withParentsShortcuts(actionId)` for Reset Shortcuts, which drops the action's own entry.
- `ui/keymap/Keymap.kt`: `KeymapManager.applyKeymaps(keymaps, active)` for `setKeymaps`: saves the changed keymaps, makes `active` active, tells the listeners once.
  - `mutableKeymap` today looks for a free name only among the saved keymaps. It must also see the names on the page that aren't applied yet.

| In the page | Written on Apply |
|---|---|
| macOS selected, "Remove ⌥⌘L" on Reformat Code | `macOS copy.xml` with an empty `ReformatCode` entry; "macOS copy" active |
| Then Reset Shortcuts on Reformat Code | "macOS copy" without own entries; still there and active, as in the client |
| "macOS" chosen in the combo box | "macOS" active; the copy stays in the list |

### C1: the tree

`session/KeymapTree.kt` builds it from what `ActionSearch` already reads (`groupsRead`, for `EditorActions`, `MainMenu` and `Other.KeymapGroup`). The order is `ActionTreeGroupUtil.createMainGroup`'s:

| Group | From | In Ideate |
|---|---|---|
| Editor Actions | all actions under `EditorActions`, flat, sorted by id | known |
| Main Menu | `MainMenu`'s groups, nested, with separators | known |
| Top-level groups from extensions | `KeymapExtension` | **measure first** |
| Macros, Quick Lists | the client's own | empty in Ideate; **measure first** whether the client shows the empty groups |
| Intentions | ids that start with the intention prefix (`WRAPPER_PREFIX`) | known if the backend registers them; to check in the registration |
| Plugins | actions by plugin | **not known**: a registration (`ActionBaseModel`) has no plugin. **Measure first** |
| Other | `Other.KeymapGroup`, then every action that is in no group above, sorted by text | known |

About Plugins: the client also gets the backend's actions through these registrations. It may therefore show them under Other itself, with only its own plugins' actions under Plugins. If so, Ideate would differ only in not having those plugins.

- Left out, as in the client: actions that borrow another's shortcuts and have none of their own, and actions whose shortcut can't be changed (`wrapFilter`). `ActionSearch.placeOf` already does nearly this. It should take its answer from the new tree, so the shortcut dialog and the page never name different places.
- `ui/KeymapPage.kt` draws it with `ProjectTreeView`, which gets a parameter for what a row shows at its right end. All groups start folded.
- `ui/component/ShortcutKeyCaps.kt`, from `ShortcutTextList`: caps 18 high, corners 8, a one-character key 20 wide, others text + 4 on each side, 3 between the keys of a shortcut, "or" between shortcuts, 19 free at the row's right end, 6 after the name. When there is no room, the last shortcuts become "or N more". Colours `Shortcut.foreground`, `.background`, `.borderColor`.

### C1: combo box and menu

- Keymap combo box 200 × 34: `KeymapManager.popupKeymaps()`'s order, a user's keymap indented under its parent, bundled ones bold, "Based on macOS keymap" beside it for a copy. **Measure first**: the open list, and where that text is.
- Right-click menu through the existing menu code: "Remove ⌥⌘L" per shortcut, Remove All Shortcuts with more than two, Reset Shortcuts when the action has an own entry in the selected keymap. The three Add items come with C2 and C5. With C1 alone, an action without any item gets no menu.

### Tests for C1

- `KeymapSchemesTest`: the table above, row by row; Cancel changes nothing; two edits before Apply go into one copy; the listeners hear one change per Apply.
- `KeymapTreeTest`: order of the groups, nesting, an action in two menus appears in both, borrowed actions are left out, everything ungrouped is under Other once.
- `ShortcutKeyCapsTest`: widths, and "or N more".
- `SettingsWindowTest`: Keymap is in the tree; Apply lights up after Remove and goes out after Apply; the backend is never asked for the page.
- Live, on a scratch backend: give Reformat Code ⌃⌥R in Search Everywhere, take it back on the page, Apply, and check the key, the file and the keymap the backend received; then a restart.

### Left out

| What | Why |
|---|---|
| Link "Get more keymaps in Settings \| Plugins" | Ideate has no plugins of its own, so the link would lead nowhere |
| Warning about macOS's own shortcuts, and its toolbar button | needs `SystemShortcuts`, which reads the Mac's settings. An issue of its own |
| F-keys on the Touch Bar, national keyboard check box | settings of the client's own Java runtime |

### To decide

1. **Plugins group.** If the client shows the backend's plugin actions under Other, Ideate does the same and leaves the Plugins group out. Proposed: yes, if the measurement says so. If the client does show them by plugin, I come back with where it gets the names from.
2. **The link and the macOS warning** left out as above, each with an entry in `docs/deviations.md`. Proposed: yes.
3. **C1 without the Add items.** The page would only take shortcuts away until C2 follows. Proposed: yes, as Search Everywhere can add them.

## Addendum (2026-12-23, 11:42 IST): C1 measured and built

Decided by intellij-head: all three points of "To decide" as proposed, with one entry for what is left out (`docs/deviations.md`, D34; the macOS warning is issue #535). C2 follows C1 directly.

### Measured in JetBrains Client 263.7307.200

| What | Value |
|---|---|
| Top-level groups, in order | Editor Actions, Main Menu, Tool Windows, External Tools, External Build Systems, Macros, Intentions, Quick Lists, Plugins, Other. The empty ones show too, without an arrow |
| When the page opens | all groups folded, the first row selected |
| Plugins | only the client's own plugins: Git with "VCS Widget", Java with 16 debugger actions. The backend's plugin actions, e.g. Git's rebase ones, are under Other. So Ideate needs no plugin names |
| External Build Systems | `ExternalSystemKeymapExtension`: the group `ExternalSystem.Actions`, icon `expui/build/taskGroup.svg`. Only here actions with borrowed shortcuts show, with gray text: "Open External Config inherited from Jump to Source", F4 |
| Rows | 24 high, 19 further in per level, text baseline at 17. A row without an icon keeps the icon's room |
| Icon and text | each 1 further right than in the Project tree |
| Separators | 1 high, from the row's text start (with the icon's room) to the tree's right edge |
| Key caps | end 19 before the tree's right end |
| A changed action | its text and its groups' are blue (`Tree.modifiedItemForeground`), a selected row keeps its colour |
| Combo box | 200 × 34; a bundled keymap's name bold, a user's regular |
| "Based on macOS keymap" | gray, 239 from the page's left edge; between is the gear (26 × 24, at 204) |
| Open list | 208 wide, 8 free above and below, rows 24, text at 16, a user's keymap 10 further in; 11 rows, then it scrolls |
| Gear menu (C4) | Duplicate…, Rename…, Restore Defaults, Delete… |

Separators follow `Group.normalizeSeparators`: none at a group's end and no two in a row, but one at the start stays. It separates a nameless group from the rows before it: in Code, "Code Completion" and "Inspect Code Actions" have a line between them.

### Seen in Ideate, on a scratch backend

- Remove on "Move Line Down" with macOS selected: the combo box changes to "macOS copy 1", no file is written. Apply writes `<action id="MoveLineDown" />`, makes the copy active and sends the keymap to the backend once. It is still so after a restart. Reset Shortcuts and Apply empty the copy again.
- Opening the page: the tree is built in 11 to 36 ms, off the UI thread. The UI thread was busy for about 40 ms (two samples, 20 ms apart, of a profiler recording). The groups are read from the backend once per connection, 0.4 to 1.1 s; until then the actions are under Other.
- Found on the way: the number pad's keys had no texts (⌘ with its plus read "add"), and four External System actions weren't known to borrow their shortcuts. Both are fixed in the same commit.

## Addendum (2026-12-23, 12:27 IST): C2 measured and built

### Measured in JetBrains Client 263.7307.200

| What | Value |
|---|---|
| Line over the toolbar | 1 high, in the middle of 3; the link's area above it ends 12 under the link |
| Toolbar | 34 high, starts 7 further in than the tree; buttons 26 × 24 with 2 and 1 of border, so 22 × 22 as drawn |
| Buttons | Expand All, Collapse All, Edit Shortcut (a pencil with the small drop-down corner), Show conflicts (issue #535) |
| Edit Shortcuts popup | 176 wide; title 39 high, bold, in the middle, 12 above its text; rows 24; line before the Remove rows; 8 free at the bottom |
| Its entries | the right-click menu's, the first one selected; typing filters them (`SPEEDSEARCH`) |

From the sources (`KeymapPanel.editSelection`, `PopupFactoryImpl.guessBestPopupLocation`), not measured:

| Opened by | Where the popup is | On a group |
|---|---|---|
| Double click | at the pointer | folds or unfolds it |
| The toolbar's button | at the pointer | opens it when the group has an action id, else the button is off |
| Enter | under the selected row, 2 in from where its icon's room starts | as the button; without an id it folds |

### Seen in Ideate, on a scratch backend

- ⌥⌘L for "Open External Config": the dialog lists "Reformat Code" and "Reformat commit message", Remove takes it from both. The file is unchanged until Apply; Apply writes all three actions and sends the keymap once.
- After the dialog the tree has the focus again, so Enter opens the popup for the same row.
- Found on the way: actions that borrow their shortcuts showed the ones the backend sent, which are its `$default` keymap's. "Open External Config" had F4, now ⌘↓ or F4, and "Unlink External Project" ⌦, now ⌦, ⌫ or ⌘⌫, as in the client.

### Still different

- "inherited from Jump to Source" is a link in the client (underlined); in Ideate it is plain gray text. For C3.
- The client's ⌘+ and ⌘- for Expand All and Collapse All don't work in the tree yet. For C3.

## Addendum (2026-12-23, 14:18 IST): C3 measured and built

### Measured in JetBrains Client 263.7307.200

| What | Value |
|---|---|
| Toolbar | two equal halves; the search field starts in the middle: 286 × 34 with 3 free on each side, 28 as drawn |
| Its buttons | after the field 7, then Find Actions by Shortcut and Clear Filtering, 26 each, then 7. Clear Filtering is an empty place until a shortcut is set |
| Find Shortcut popup | 234 wide, 16 left of and 28 below its button's top left; title 39 high, bold, in the middle; content on the panel's background |
| Its fields | 226 × 34 with the search icon, 2 free, "Second stroke" 25 high; ticked, a second field under it |
| Its mouse area (C5) | 46 high, a line on top, "Mouse shortcut" with a mouse icon; hidden while there is a second stroke |
| A mark | `SearchMatch.startBackground` (#BA9752 dark), black text, rounded, 20 high in the 24 row; one for each typed part, groups' names too |
| Nothing found | "Nothing to show", gray, in the middle, at a third of the height; Expand All, Collapse All and Edit are off |
| After a search | everything unfolded, the first row selected; without the text the folding is as before |

### How it works

- Text: first the actions that have every typed word in their name, description or id; if there are none, those with any (`ActionsTree.reset`). A group stays when its own name matches. The search runs 400 ms after the last key, off the UI thread. The word rules are D39 in `docs/deviations.md`.
- Shortcut: every stroke narrows the tree at once, Escape, Tab and Enter too. The second Escape in a row closes the popup. A first stroke also finds shortcuts of two strokes that start with it.
- "inherited from Jump to Source": the name is a link to that action's row.
- ⌘+ and ⌘- fold and unfold everything while the tree has the focus. An arrow or a link gives it the focus, as any press on a Swing tree does.

### Seen in Ideate, on a scratch backend

- "open f" marks "Open" and "F" in "Open File URI"; ⌥⌘L leaves "Reformat Code" and "Reformat commit message".
- "source" also lists rows named by a raw id, e.g. `d@:279:LocalDataSourceManagerImpl…` (issue #553). Not compared with the client.

### Still open

- C4: the gear menu. C5: mouse shortcuts, also in Find Shortcut, and abbreviations.

## Addendum (2026-12-23, 14:39 IST): C4 measured and built

### Measured in JetBrains Client 263.7307.200

| What | Value |
|---|---|
| Gear ("Show Scheme Actions") | 26 × 24 at 204, 5 below the row's top, with the small drop-down corner; "Based on …" at 239 |
| Its menu | 134 × 112 for a user's keymap, right under the button: rows of 24, 8 free above and below, the first row selected |
| Name field | 200 × 34 with 3 of insets, in the combo box's place; the gear is hidden |
| Hint and error | at 213, 9 below the row's top; the hint gray, the error plain red (255, 0, 0) and 338 wide |

### How it works

- A bundled keymap has only Duplicate…. A user's keymap also has Rename…, Restore Defaults (off without changes of its own) and Delete….
- Duplicate… and Rename… edit the name in place. Enter, or the focus going elsewhere, takes it; Escape leaves everything as it was. An empty name or one in use stays in the field with the error beside it. Then the combo box has the focus.
- OK and Apply count a name that is still being typed: in Swing the click on them takes the focus from the field, in Compose it doesn't.
- Delete… asks first, then selects the parent. Nothing is written or deleted before Apply.
- The list popup has disabled rows now (`PopupRow.enabled`): greyed, and passed over by the pointer and the keys.

### Seen in Ideate, on a scratch backend

- Duplicate…, a name in use, Enter, Escape, Apply (the new file is there and active), Delete… and Apply (the file is gone, macOS is active).
- Rename…, Restore Defaults and leaving the field with a click are covered by tests only. The error's second line on a phone has not been looked at.
- From C3: after a click on an arrow the keys go to the tree, and ⌘+ opens every group.

### Still open

- C5: mouse shortcuts, also in Find Shortcut, and abbreviations.

## Addendum (2026-12-23, 14:59 IST): C5 split, abbreviations (C5a) measured and built

Mouse shortcuts are an issue of their own now (issue #579): Ideate keeps and shows them, but nothing runs them yet,
so the dialog, Find Shortcut's mouse area and the dispatcher come together.

### Measured in JetBrains Client 263.7307.200

| What | Value |
|---|---|
| Add Abbreviation's dialog (`Messages.InputDialog`) | 360 × 143 with the 29 title, "Abbreviation" |
| "Enter new abbreviation:" | 12 from the left, 8 under the title, 17 high, 5 free below |
| Field | 336 × 34 with 3 of insets, so 330 × 28 as drawn, 15 from the left |
| Buttons | no line above, 14 under the drawn field, as in the other `NO_STYLE` dialogs |
| Cap in a row (from `ShortcutTextList`, not measured) | after the shortcuts, "or" between; 18 high, its text with 4 on each side, also for one letter; `Abbreviation.foreground` and `Abbreviation.background` |

### How it works

- `AbbreviationManager`, kept in `abbrevs.xml`. Not part of a keymap: adding and removing take effect at once, without Apply, and Cancel doesn't take them back. As in the client.
- Search Everywhere's actions: a typed text that is exactly an abbreviation finds its action, weighed like an action with exactly that name. `rc` finds it, `r` and `RC` don't. An action found by its name too comes once.
- The page's search looks in abbreviations too.
- The editor's four mouse actions, Expand Live Template by Tab and the text fields' own actions (`Swing-…`) take none.
- The backend's Top Hit provider searches abbreviations too, but the backend's own; it doesn't know Ideate's.
- OK needs a text: D44 in `docs/deviations.md`.

### Seen in Ideate, on a scratch backend

- "zq" added to Reformat Code: the row shows it after ⌥⌘L, `abbrevs.xml` has it at once, Apply stays off, and it is still there after the window's Cancel.
- Search Everywhere finds Reformat Code with it, once, in Actions and in All. The page's search finds it too.
- Remove Abbreviation 'zq' takes it from the row and the file.
- Not looked at on a phone.

## Addendum (2026-12-23, 15:46 IST): shortcuts that macOS uses itself (issue `#535`)

### Measured in JetBrains Client 263.7307.200 (Settings 982 × 714)

| What | Value |
|---|---|
| Warning under the tree | 44 high: 5, two lines of 17, 5; from the left edge of the page's content |
| Icon `expui/status/warning.svg` | 16 × 16 at 0, at the top; the text starts at 20 |
| Toolbar button `expui/status/warningOutline.svg` | 22 × 22 after Edit Shortcut, only while there are conflicts |

### How it works

- `MacSystemShortcuts` (desktop) reads the Mac's shortcuts through JetBrains Runtime's `SystemShortcuts`, at the start and when the Mac's settings change. It only reads. On Android and Linux the list is empty, so there is no warning and no button.
- JetBrains Runtime gives entries without an id or a name, though its interface says the id is never null. One such entry made the first version read nothing. On the Mac used here it is a second ⌘Space next to Spotlight's.
- ⌃← and ⌃→ are listed twice too: "Move left a space" and "Windows: Tile Left Half". Each key stroke counts once, as in the client. Ideate takes the first name; the client takes the last.
- A conflict is a shortcut whose first keys are macOS's. The warning names three actions; a name opens the shortcut dialog with that shortcut, "15 more" turns the filter on.
- On the page the dialog also lists macOS's action, e.g. "Show Spotlight Search in macOS shortcuts". Before a new shortcut is added it asks for each old one with macOS's keys whether to remove it. Cancel there still adds the new one, as in the client.
- The dialog from Search Everywhere doesn't look at macOS's shortcuts, as in the client.
- While the on-screen keyboard leaves little room, the warning is hidden like the page's first row.
- Differences: D45 in `docs/deviations.md`. The notification after such a key is pressed: issue `#587`.

### Seen in Ideate, on a scratch backend

- Select Column's link opens the dialog with ⌘Space. ⌃⌥⇧F9 and Remove: ⌘Space is gone from the action, and the action from the warning.
- The filter shows the client's rows. The client also has Minimize and the Active Tool Window's tabs under Main Menu | Window, a menu that only the client has.

## Addendum (2026-12-23, 16:12 IST): mouse shortcuts (C5, issue `#579`)

### Measured in JetBrains Client 263.7307.200 (`MouseShortcutDialog`, `MouseShortcutPanel`)

| What | Value |
|---|---|
| Dialog | 300 wide; the action's text with insets 10/10/5/10, then the pad |
| Pad | 109 high: a line, 20, the mouse icon 16, the text 51 (three lines of 17), 20, a line. The same height with a shortcut, whose text is on the middle line |
| Pad's colours | `Panel.mouseShortcutBackground`, else #F5F5F5 / #4B4F52; the help text in the context help colour |
| Find Shortcut | 234 × 156; the mouse area is 46 high with a line on top, 2 below the keyboard part; icon at 4, text at 24 |
| An action that only takes the mouse (Add or Remove Caret) | its menu has Add Mouse Shortcut and Remove only; no double clicks |

### How it works

- `KeymapDispatcher.dispatch(MouseStroke, …)` follows `IdeMouseEventDispatcher`: buttons 1 to 3 run when they are let go without a drag, the side buttons when they are pressed, the wheel only with a modifier held. A double click runs the first click's action, then its own. A third click has none.
- ⌘-click is no longer built into the editor. It runs what the active keymap has for it, and a keymap without an entry leaves a plain click. The underline under the pointer follows the keymap too, as in `CtrlMouseHandler`.
- New with the default macOS keymap: ⇧⌘-click (type declaration), ⌥⌘-click where the keymap has it, middle click (declaration), ⌃ middle click (quick documentation), side buttons (Back, Forward).
- The caret goes to the clicked place first, then the action runs there. If none of the actions is enabled, the click goes on as usual.
- The four mouse actions that the client's editor handles itself (Add or Remove Caret and the three rectangular ones) come with issue `#585`. Until then their clicks are plain clicks.
- A finger's tap never runs a mouse shortcut, and the pads don't take it.
- The dialog keeps its size: the room for "Already assigned to:" is always there, as in the keyboard dialog.
- Not yet: clicks outside the editor's text, and force touch (issue `#593`).

### Seen in Ideate, on a scratch backend

- Middle click on `println` opens `PrintStream` at the method; ⌘-click on `writeln` there goes to it.
- Add Mouse Shortcut for Reformat Code, ⌘-click on the pad: "⌘Click", already assigned to Go to Declaration or Usages.
- Find Shortcut with a middle click finds Go to Declaration or Usages, Paste from X Clipboard and the rectangular selection.

## Addendum (2026-12-24, 11:26 IST): no raw ids at the end of a menu (issue `#553`)

Ideate lists some of JetBrains Client's actions that it can't run (`FRONTEND_ONLY_CLIENT_ACTIONS`), for the Actions tab. The Keymap page left them out of its actions, but not out of the menus' extra rows, so File ended with rows like `ideate.frontendOnly:File//Power Save Mode`: an action without a registered text shows its id, as in the client. The menus' extra rows are now only the actions Ideate runs.

## Addendum (2026-12-24, 11:57 IST): names for the client's own editor actions (issue `#553`)

Under Editor Actions 30 rows showed their id, e.g. `EditorPageDown`. The backend names these actions as members of the group but doesn't register them, because JetBrains Client runs them itself, so no text comes with them. Their texts are now in `IdeateBundle` with the keys of `ActionsBundle` (`action.EditorPageDown.text=Page Down`), and the tree looks there before it shows an id. The menus leave such actions out, as before (e.g. Column Selection Mode in Edit, the font size ones in View).

Seen on a phone held upright: the page has the whole width there (`#537`), so "Reload All from Disk" stands whole beside Ctrl Alt Y.

## Addendum (2026-12-25, 00:05 IST): mouse shortcuts outside the editor (issue `#593`)

`IdeMouseEventDispatcher` sees each mouse event before the components do. `Modifier.runsMouseShortcuts` (`MousePresses.kt`)
sits at the window's root and sees each event after the views, so a view that uses one keeps it.

| Button | Runs | In the window |
|---|---|---|
| 4 and 5 (Back, Forward) | when pressed | everywhere, e.g. over the Project view |
| 2 (middle) | when let go, if the mouse didn't move | everywhere a view hasn't used it |
| 1 and 3 (left, right) | | in the editor's text only, as before |

- Under a blocking dialog nothing runs. IntelliJ still runs the few actions that allow it (`isEnabledInModalContext`).
- The pads of the Keymap page and of the mouse shortcut dialog record a button and run nothing (`MouseShortcutPanel`).
- Not yet: the left and right buttons elsewhere, as rows and buttons act on them without consuming them, and force touch,
  for which Compose has no event.
