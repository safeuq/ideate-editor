# Quick Definition, Quick Type Definition, Show Siblings

Issue 1047. The three actions open one popup that holds the source of the element at the caret. In IntelliJ it is
`ImplementationViewComponent`, shown by `ImplementationPopupManager`; its arrows are `DefinitionSwitcher`.

## What the backend sends

An ordinary backend popup without a title: `isFocused`, `isResizable` and `isMovable` true, `closeOnEnter` false,
`cancelKeyEnabled` and `cancelOnClickOutside` true. Its place is the data context's (`BePopupPositionDataContextContext`),
without coordinates.

| Part | Sent as |
|---|---|
| header, one result | rich text with icon and name (in the colour of its version control state), then the module's icon and name |
| header, several results | the header's items are replaced by a combo box; its values arrive one by one |
| a row of the combo box | a grid of the name, a spacer and the place; after the first choice the same grid inside one more container |
| the source | an editor of its own (`BeEditorImpl`, key `kernel:<id>`), in a border of 12, 6, 12, 6 |
| actions | open the source (F4, Enter, Cmd+Down), the next and the previous result (Right, Left) |

The key strokes are written as AWT writes them, for example `pressed F4` or `meta pressed DOWN`.

The two arrow actions change the source, but the combo box's index is not sent back.

## Sizes, measured in JetBrains Client (Islands Dark)

| | |
|---|---|
| popup | 600 x 400, also with one result; directly under the caret's line, its left edge at the caret |
| header, several results | 40 high; the box from 6 to 594, drawn 28 high; icon at 18, text at 36, the place at the right before the arrow |
| header, one result | 30 high, insets 9, 8, 4, 8 |
| source | background from 6 to 594, down to 388; from 57 with several results, from 47 with one |
| text | first line 12 below the background's top, 12 from its left; no gutter, no caret row |
| list | rows 24 high, icon at 3, text at 21 |
| colours | popup `#191a1c`, source `#27282b` |

Keys there: Down opens the list, Right shows the next result, F4 opens the file and closes the popup, Escape closes list
and popup together. Clicking a row changes the source and leaves the focus in the box.

## In Ideate

- `BackendPopups` makes a `PopupCode` of a popup whose content holds an editor. `CodePopupView` draws it, with the same
  read-only editor view the Evaluate dialog and the preview of Find in Files use (`EditorKind.DEFINITION`).
- On a phone it takes the full width below its line, as the other popups of the editor do. On the desktop it is a window of
  its own, 600 x 400 at any width of Ideate's window, moved by its header and resized by its edges.
- Left and Right choose the row in the box, and the backend answers with the source. JetBrains Client runs the backend's
  action instead, and its box keeps the old name, for example "Shape" over the source of `Square` (D139).
- With one result, Left and Right move the caret in the source.
- Icons are the backend's: for `Square.area()` and `Circle.area()` it sends the interface icon, also to JetBrains Client.
- From a tool window the popup opens without the focus, as in IntelliJ (`ImplementationPopupManager.createPopup`), at the top
  of the window.

Left out: a changed size is not remembered (IntelliJ keeps it under `javadoc.popup`; issue 1055).

## Escape for a popup without the focus

IntelliJ asks its popups before the keymap (`IdeEventQueue`), and Escape goes to the newest one, with or without the focus
(`StackingPopupDispatcherImpl.dispatchKeyEvent`). Ideate gave Escape only to a popup with the focus, so Quick Definition over
the Project view stayed open. Now the window's root closes the newest popup itself (`cancelUnfocusedPopup`), unless a popup or
dialog has the keyboard: that one takes the key. One Escape does one thing:

| Open | First Escape | Second Escape |
|---|---|---|
| the popup and a selection, or two carets | closes the popup | drops the selection, or the second caret |
| the popup and the completion list | closes the popup | closes the list |
| the popup and a later one with the keyboard, for example Find in Files | closes the later one | closes the popup |

The order comes from IntelliJ's source; it was not tried in JetBrains Client.

## Checked

In the running app on the desktop, Islands Dark: the three actions, the list, Left, Right, F4, Enter and Escape, moving and
resizing; from the Project view, Escape closes the popup and the tree keeps the focus. Pictures of a phone's width and of the light theme come from a test.

Not checked: a phone or tablet, and the light theme in the running app.

## Addendum, 2026-12-28, 22:54 IST: the changed size stays (issue 1055)

This replaces the "Left out" line above. IntelliJ keeps one size for Quick Definition, Quick Type Definition and Show Siblings together, per project, under `javadoc.popup` (`ImplementationPopupManager.createPopup`). It does not keep the place: the popup opens at the caret. Quick Documentation has a key of its own, `javadoc.popup.new`.

Ideate keeps the size after each drag in `WindowBoundsStore`, where the sizes of the dialogs are, per project and zoom, for example `"dialogs": {"<project>:javadoc.popup": {"width": 700, "height": 500, ...}}`. IntelliJ also keeps one per set of screens and falls back to the last size; Ideate has only the last size, as for its dialogs, and cuts it to the screen. On a phone or tablet the popup can't be resized, so nothing is kept there.
