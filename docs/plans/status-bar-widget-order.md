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

## Addendum (2026-12-06, 07:01 IST): live check of JetBrains Client

Scratch backend 263.7307.200 (port 5997) and scratch JetBrains Client 263.7307.200 with its own config folder, `src/demo/Main.java` open, read with intellij-inspector. The order is the same as in row 183's picture, and the scratch config holds no saved drag order (`StatusBarWidgetSettings` widget order), so candidate 3 is ruled out.

| x in the right panel | Shows | `STATUS_BAR_WIDGET_ID` | Made by |
|---|---|---|---|
| 1 (97 wide) | page-with-magnifier icon and `2 spaces` | code style widget (a `JPanel` holding a `TextPanelViewControl`) | backend, custom widget |
| 98 | lock | `ReadOnlyAttribute` (`IconPresentationComponent`) | client |
| 130 | `1:1` | `Position` (`TextPanel`) | client |
| 162 | `LF` | `LineSeparator` (`BeTextPanel`, `statusBarModel.id2Widgets.[LineSeparator]`) | backend |
| 193 | `UTF-8` | `Encoding` | backend |
| 249 | exclamation icon | `IdeMessagePanel` (FatalError) | client |

So the page icon is part of the code style widget, not a widget of its own. The exclamation icon is the client's own error widget; it shows even with no errors.

The client has its own factories for these ids in `lib/intellij.frontend.split.customization.jar`, with the same anchors as the backend (Position none, LineSeparator after Position, Encoding after LineSeparator, PowerSaveMode after Encoding, InsertOverwrite after PowerSaveMode, CodeStyleStatusBarWidget and ReadOnlyAttribute after InsertOverwrite, Notifications after ReadOnlyAttribute, FatalError after Notifications, Memory and settingsEntryPointWidget last).

Running the client's own `LoadingOrder.sortByLoadingOrder` (client jars, scratchpad `sim/Sim.java`) on these ids and anchors gives `Position, LineSeparator, Encoding, PowerSaveMode, InsertOverwrite, ReadOnlyAttribute, CodeStyleStatusBarWidget, …`, Position first again. So candidate 2 (other anchors) does not explain it either, as far as the anchors Ideate receives go. `addWidget` re-sorts on every add (`IdeStatusBarImpl.kt:999-1009`).

What is left: the client's widget registry holds hidden widgets too (three hidden `TextPanelViewControl` panels, hidden `TextPanel`s, the language services widget), and some ids may be there twice (a client widget and a backend widget). `sortByLoadingOrder` keeps only the last entry per id in its lookup map, so a hidden duplicate can move the chain. To settle it, read the registry itself: each bean's id, anchor (`LoadingOrder`) and `gridx`. intellij-inspector has no tool for that yet; a small `status_bar_widgets` tool (reads `IdeStatusBarImpl`'s right panel `GridBagLayout.getConstraints(component).gridx` and the widget registry by reflection) would do it.

No brief for qwen until that is known: the fix depends on which rule the client follows.

## Addendum (2026-12-06, 10:37 IST): the registry read, and the order not reproduced

intellij-inspector got a `status_bar_widgets` tool (intellij-inspector 1371047, task 21 by qwen, fixed and checked by intellij-head): it reads `IdeStatusBarImpl`'s widget registry by reflection and gives each widget's id, anchor, visibility, x and `gridx`, plus `buildSortedRightWidgets`' order.

A second live run (same scratch backend and client, `Main.java` open, read right away and again 60 s later) showed the client in **Ideate's order**:

| x | Widget | anchor | gridx |
|---|---|---|---|
| 1 | `1:1` Position (client) | ANY | 4 |
| 33 | `LF` LineSeparator (backend) | after Position | 6 |
| 64 | `UTF-8` Encoding (backend) | after LineSeparator | 7 |
| 120 | page icon + `2 spaces` CodeStyleStatusBarWidget (backend) | after InsertOverwrite | 8 |
| 217 | lock ReadOnlyAttribute (client) | after InsertOverwrite | 11 |
| 249 | error icon FatalError (client) | after Notifications | 12 |

Hidden widgets in the registry: InsertOverwrite, GridAggregator, GridPosition, webDeployment.default.server.widget, LanguageServiceStatusBarWidget, JSONSchemaSelector, largeFileEncodingWidget. No id is there twice (the registry is a map by id). `sortedRight`: InsertOverwrite, GridAggregator, GridPosition, webDeployment.default.server.widget, Position, LanguageServiceStatusBarWidget, LineSeparator, Encoding, CodeStyleStatusBarWidget, JSONSchemaSelector, largeFileEncodingWidget, ReadOnlyAttribute, FatalError.

So the client's sorted order is the one Ideate already shows, and no change is needed in `orderByAnchors`. The other order (`2 spaces`, lock, `1:1`, `LF`, `UTF-8`), seen in row 183's picture and in the first live run at about 07:15 IST, did not come back. What made it is not known. The likely cause is that the grid columns were briefly out of date, but that is a guess. If it shows again, run `status_bar_widgets` at that moment: `gridx` against x tells whether the layout or the sort was behind.

Left over, a real gap: the client always shows its error widget (FatalError, `IdeMessagePanel`, an exclamation mark in a circle) at the right end; Ideate has none.

## Addendum (2026-12-06, 10:37 IST): correction, the error widget

The last addendum said the client always shows its error widget. That was wrong. `IdeMessagePanel.java:226` (`updateIcon`) sets `setVisible(state != MessagePool.State.NoErrors)`: the icon shows only while the client's own message pool holds errors, and the scratch client had logged some. It reports the client's own exceptions, not the backend's, so it is not a gap in Ideate's status bar. Row 191 has nothing left.
