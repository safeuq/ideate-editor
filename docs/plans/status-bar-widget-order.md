# Status bar widget order (pending row 191)

Written 2026-12-06, 06:16 IST by intellij-head. Research only; no code yet.

## The difference

| Side | Right-hand widgets, left to right |
|---|---|
| JetBrains Client 263.7307.200 | page-with-magnifier icon, `2 spaces`, lock, `1:1`, `LF`, `UTF-8`, exclamation icon |
| Ideate (main) | `1:1`, `LF`, `UTF-8`, `2 spaces`, lock |

## How the client adds backend widgets

`com.jetbrains.rdclient.status.FrontendStatusBarModelListener` (lib/intellij.rd.client.jar, read with javap):

- `bindModel` views `StatusBarModel.id2Widgets`. For each widget, `shouldAddHostWidget` skips it when the client already has a widget with that id (`StatusBar.getWidget(id)`, `StatusBarWidgetsManager.wasWidgetCreated(id)`, or a client `StatusBarWidgetFactory` with that id).
- `addProtocolWidgetToStatusBar` calls `StatusBar.addWidget(widget, widgetModel.anchor ?: "", disposable)`.

`IdeStatusBarImpl` (community, platform-impl `IdeStatusBarImpl.kt`):

- `addWidget(widget, anchor, parentDisposable)` (line 768) turns the anchor into a `LoadingOrder` (`LoadingOrder.anchorToOrder`).
- `buildSortedRightWidgets` (line 873) adds a "virtual" entry for every registered `StatusBarWidgetFactory` that has no widget yet, so `after X` / `before X` chains still hold through missing widgets. Then it runs `LoadingOrder.sortByLoadingOrder`, drops the virtual entries, and applies the user's drag order (`WidgetSorter.applyCustomOrder`, line 321, saved per user).

## The anchors (community plugin.xml files)

`Position` (none), `LineSeparator`: after Position, `Encoding`: after LineSeparator, `PowerSaveMode`: after Encoding, `InsertOverwrite`: after PowerSaveMode, `CodeStyleStatusBarWidget`: after InsertOverwrite, `ReadOnlyAttribute`: after InsertOverwrite, `Notifications`: after ReadOnlyAttribute, `FatalError`: after Notifications, `Memory` / `settingsEntryPointWidget`: last.

Sorting these gives `1:1`, `LF`, `UTF-8`, `2 spaces`, lock, which is **Ideate's order**, not the client's. Ideate's `orderByAnchors` (StatusBarWidgets.kt:171) already gets this right, even though it ignores anchors to missing ids instead of adding virtual entries.

## Not known yet (needs a live look at the client)

The client order cannot come from these anchors alone. Candidates, to check with intellij-inspector on a scratch JetBrains Client (own config folder, so no saved drag order):

1. The client makes `CodeStyleStatusBarWidget` and `ReadOnlyAttribute` (and the two icons) itself, with other ids or anchors, and the backend's ones are skipped.
2. The backend sends an empty or different anchor for `Position`, `LineSeparator`, `Encoding` in this protocol, so they sort as ANY after the rest.
3. A saved drag order (`WidgetSorter`) in the config the client used for row 183's picture.

What to read: the client's right-panel component order and each widget's id (intellij-inspector `component_tree` on the status bar), and Ideate's log of the anchors it receives for these five ids. The two icons need their widget ids too.
