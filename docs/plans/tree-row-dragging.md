# Dragging rows in the Project tree (issue 866)

2026-12-27, 16:55 IST. Rules marked (read) come from IntelliJ's open sources or JetBrains Client's classes; those
marked (live) were tried in Ideate on the desktop with a backend of 263.7307.200. JetBrains Client itself was not
tried: the tools for it can't start a real drag.

## What a drop does

| Let go on | Result | |
|---|---|---|
| a folder's row | the backend's Move dialog, with the folder filled in; Refactor moves the files and adjusts references: `href="goal.html"` became `href="../to866/goal.html"` | (live) |
| the same with ⌥ (Mac) or Ctrl (else) | the backend's Copy dialog | (live, Mac) |
| the folder the file is in | nothing, the backend leaves it out (`BackendProjectPaneDnDSupport`) | (live) |
| the dragged row itself; below the last row | nothing is sent (`ThinClientDnDTarget.isApplicableFor`) | (read) |
| an editor window | the files open there, the last one with the focus (`EditorTabbedContainer`, `FileDropManager`); folders are left out | (live) |
| anywhere else; or Escape before | nothing | |

## What the backend is told

`pane.dnd.start(DndItemsInsideSelf(source = [7, 8], target = 5, Move or Copy, RdDndOrderType.None))`, on the model of
the pane. The ids are the rows'. All else is the backend's: which targets are allowed, the question, the refactoring.
Dragging is on when the pane's `dndEnabled` is true (`SessionState.projectRowsDrag`); the backend turns it off when it
can't show dialogs.

## Rules of the drag (read)

| | IntelliJ's class | Value |
|---|---|---|
| Which rows go along | `ThinClientDnDSource.startDragging` | all selected; an unselected row is selected first |
| The picture | the same | the first row's name alone, .7 opacity, its bottom right corner at the pointer |
| The target's mark | `Highlighters.RectangleHighlighter` | as wide as the tree; frame 1, `DragAndDrop.borderColor`; fill `DragAndDrop.rowBackground` |
| Scrolling at the edges | `SmoothAutoScroller` | every 10 ms; within 25 of the upper and lower edge, 15 of the sides; at 10 from the lower edge 9 a step, at the edge 25 |
| A closed folder under the pointer | | stays closed |

IntelliJ's code gives `rowBackground` the default 0x2675BF26, which loses its alpha; Ideate's default is what was
meant, 0x262675BF. The stock themes all set both colours.

## In Ideate

`TreeRowDrag` (`ui/TreeRowDrag.kt`) holds the gesture for a whole tree; `ProjectTreeView(rowDrops = …)` turns it on, so
other trees keep as they are. `ClientSession.dropRows` tells the backend. Only the mouse drags; a finger scrolls.

## Not built, not checked

- Files from or to the system's file manager, and a drop on an editor in another window: issue 938.
- The pointer's shape doesn't change where nothing can be dropped.
- That Ctrl copies on Linux and Windows is Java's rule from memory; only ⌥ on the Mac was tried.
- The picture at the pointer was seen by a test only: a screenshot shows one window, and the picture is a window
  of its own.
- Moving a Java class between packages: the test project had no source folder, so its files moved as plain files.
