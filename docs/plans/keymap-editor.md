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
