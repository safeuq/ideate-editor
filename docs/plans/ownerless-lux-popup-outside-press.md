# Ownerless Lux popup: an outside press closes it and still lands (issue 453)

## Findings

| | JetBrains Client 263.7307.200 | Ideate today, desktop (`WindowPopupHost`) | Ideate today, in-window host (Android, tests) |
|---|---|---|---|
| Where the popup lives | `LuxFrontendWindow`, a window of its own | a window of its own | a focusable Compose `Popup` (`LuxOwnerlessPopup` → `AppPopup` → `WindowLayerPopupHost`) |
| Press on the main window outside it | reaches the main window; the popup window loses the focus and closes | same | **only closes the popup**: a focusable Compose `Popup` is modal, the press is eaten |
| Keys while it is up | go to the popup (Git branches list's search) | same | same |

Example, from issue 453 (gradle-smoke, Build window): the eye's "Filters" tooltip is an ownerless
`LuxDialog` (popup = true, `focusableWindowState` = true, 62 × 34 at 142, 600). With it up, a
press on the Filters menu's "Show Successful Steps" logged no "chose", and the tooltip closed. A
second press worked.

Options from the issue:

1. Draw a focusable ownerless popup in the in-window host as an overlay through `PopupLayer`
   (`cancelOnClickOutside = true`), the code backend BeControl popups already use (row 132,
   copying IntelliJ's `PopupDispatcher.dispatchMouseEvent`: cancel on an outside press, then let it
   go on).
2. Make a popup with no text input non-focusable in the in-window host.

Chosen: **1**. It is the client's behaviour: the popup stays focusable (keys go to it), and an
outside press closes it AND reaches what is under it. Option 2 changes the popup's focus, which the
client doesn't do.

## Plan

- `LuxDialogView.kt`, `LuxOwnerlessPopup`: when `LocalPopupHost.current` is `WindowLayerPopupHost`
  and the popup is focusable, show it in `PopupLayer(cancelOnClickOutside = true, onCancel =
  closeWindow)` at the backend's position (x, y in window dp, as now), with Back closing it
  (`LocalBackHandler`, as `BackendPopups`). Otherwise unchanged: desktop keeps its window, a
  non-focusable tooltip keeps the non-focusable `Popup` (it loses no press).
- `ClientScreen.kt`: `LuxDialogs` moves from the screen's first child to just before
  `BackendPopups`, so the overlay is above the screen. The dialogs are windows of their own
  (`Dialog`), so their place in the tree doesn't change how they show.
- Sizes: none change (the popup is the same `dialogFrame` + `LuxSurface`); no layout table needed
  beyond "same as before, default density".

Test first (`ui/lux/LuxOwnerlessPopupTest`): a clickable area under a focusable ownerless popup;
a click on the area outside the popup is counted once and the backend gets the window's `Closing`.
Live: issue 358's `RunTabsLiveTest.buildTree` on gradle-smoke, Filters menu click with the tooltip
up.

## Addendum 2026-12-16 11:08 IST: built and checked

| Check | Before (main d864c7de) | After |
|---|---|---|
| `LuxOwnerlessPopupTest`: click at (200, 150) under a focusable 62 × 34 popup at (0, 0) | 0 clicks counted | 1 click, backend gets `Closing` |
| Live, gradle-smoke Build window (IntelliJ IDEA 263.7307.200 backend on 6020), Filters menu "Show Successful Steps" clicked while the eye's tooltip is up | click lost (issue 453's evidence) | tooltip up at the click: true (both clicks); `:app:hello` row shown, then hidden again |

`RunTabsLiveTest.buildTree` no longer waits for the tooltip to go before the click; it now prints
whether the tooltip was up. The desktop app is unchanged (`WindowPopupHost` already gives the
popup a window of its own).
