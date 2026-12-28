# Quick Documentation (F1), issue 677

IntelliJ's popup with the documentation of the symbol at the caret: `DocumentationPopupUI`, `DocumentationUI`,
`DocumentationBrowser`, `DocumentationHtmlUtil`. Read in the 263.7307.200 sources and measured in JetBrains Client of
the same build on 2026-12-24.

## Protocol

| Step | Call |
|---|---|
| F1 | `Solution.quickDocHostModel.startQuickDocSession(SessionRequest(editorId, offset, false, "", ""))` gives a `QuickDocSession` with the first page, `initialInfo`, or null without a symbol |
| A `psi_element://` link | `QuickDocSession.fetchInfoByLink(url)` gives the next page |
| A page | `QuickDocElementInfo`: `descriptionHtml` (the parts joined are one HTML page), `locationText` (e.g. "< 26 >" or "alpha"), `locationIcon` |

The popup opens with the page, or after 300 ms with "Fetching Documentation…". Back and Forward are the client's own
(`QuickDocumentation`), with the scroll position of each page.

## Sizes

| What | JetBrains Client | Ideate |
|---|---|---|
| Place | At the caret, under its line | The same (`caretPopup`) |
| Width | 300 up to 200 characters of text, 500 from 1000, evenly in between; wider for a wide signature, 900 at most; and 14 for the scrollbar. After a link never narrower | The same |
| Height | 500 at most | The same |
| `Supplier` | 353 × 377 | 350 × 377 |
| `String` | 514 × 500 | 514 × 500 |
| A short page | 314 × 105 (a field) | 314 × 103 (a method) |
| Text | Inter 13, line 21, 20 from the sides, 10 from the top | The same |
| Signature | The editor's font at 13, line 18 | The same |
| Line under the signature | 1, `ToolTip.separatorColor`, from 18 | The same |
| Code in the text | The editor's font at 96 %, its colour, a box 19 high with round corners in `Code.Inline.backgroundColor` at its opacity | The same, box 18 high |
| Code block | Editor's background, corners 5, line 20 | The same |
| Sections | The titles in `ToolTip.grayedForeground`, not wrapped, 5 to the text | The same |
| Location | Icon 16, gap 6, 16 from the bottom | The same |
| ⋮ | 22 at the bottom right, over the page | The same |

## The page

`documentationBlocks` turns the HTML into blocks (text, code, line, list row, quote, table) with
`DocumentationManager.decorate`'s rules. Two shapes need care: `<icon>` has no end tag, and in
`<table class='sections'><p><tr>` the parser would end the table at the `<p>`.

Nothing of the page is run or loaded: no scripts, no styles, no pictures from the network. A picture is its alternative
text, or "[picture]" without one. A web link closes the popup and opens in the browser after the usual question; other
kinds of links do nothing.

## Not built

The Documentation tool window, the page on mouse move and the font size: issue 714, deviation D69. Quick Documentation
in a completion list or a search result isn't there either.

## Seen while checking

The tip of issue 715 can lie over the popup.

## Addendum (2026-12-24, 18:35 IST): on a tablet, and a page without room

Seen on a tablet (2000 x 1200 sideways, Android 14): the popup opens with Ctrl+Q (the default keymap's key; F1 is Context
Help there) and from View | Quick Documentation. A link, the ⋮ menu, Back, a tap outside and scrolling work by touch.
The on-screen keyboard goes away with the popup and comes back after it. On macOS ⌃J opens it as well as F1.

The page of `String`, 500 high, fits neither below the caret's line nor above it there. It was put at the window's top,
over the line. Now it stays below and moves up to the window's bottom edge, as
`AbstractPopup.getLocationAboveEditorLineIfPopupIsClippedAtTheBottom` does (issue 717, `PopupPlacementTest`).

## Addendum (2026-12-24, 19:10 IST): correction to issue 717

A popup that fits neither below nor above still covers the caret's line. What changed is where it lies: at the window's
bottom edge instead of its top.

## Addendum (2026-12-25, 00:16 IST): the Documentation tool window (issue 714, first part)

Built: the tool window, F1 in the popup, Open in Documentation Tool Window, Show Documentation Popup First, Auto-Update
from Source, Close All, the tab's ✕, Back and Forward in the header. Still open in 714: Show on Mouse Move and Adjust
Font Size….

Measured in JetBrains Client 263.7307.200 (units, light theme):

| Part | What it shows |
|---|---|
| Window | id `documentation.v2`, title "Documentation", at the right, stripe button in the lower group; it exists only while it has a page |
| Header | 41 high: the title, one tab "* Documentation" with ✕, though it is the only one; Back, Forward, ⋮ and — while the mouse is over the header |
| Page | starts 10 from the top, 20 at the sides, on the tool window's background, no ⋮ over it |
| Location line | 39 high at the window's lower edge, also under a short page |
| ⋮ | ✓Show Documentation Popup First, ✓Show on Mouse Move, ✓Auto-Update from Source, Adjust Font Size…, separator, Close All, then the rows of every tool window |
| Popup's ⋮ | Open in Documentation Tool Window (F1), ✓Show Documentation Popup First, ✓Show on Mouse Move, Adjust Font Size…, separator, Back, Forward |

What F1 does (`DocumentationManager.actionPerformed`), first match wins:

| State | F1 |
|---|---|
| The window is on screen and follows the caret | focuses the window, the page stays |
| The window is on screen, Auto-Update is off | loads the caret's page into it; F1 again within 500 ms focuses it |
| Show Documentation Popup First is off | opens the window with the page |
| otherwise | opens the popup; F1 in the popup moves its page and its history into the window |

The window follows the caret 300 ms after it last moved and only while it is on screen
(`DocumentationToolWindowUpdater`). Where there is no symbol it keeps its page. That it follows is from the sources; it
could not be seen in JetBrains Client.

Both options are the frontend's own (`documentation.skip.popup`, `documentation.auto.update`), saved with Ideate's other
choices. JetBrains Client keeps them in its application properties.

## Addendum (2026-12-25, 01:16 IST): Show on Mouse Move and Adjust Font Size… (issue 714)

Both are rows of the popup's ⋮ and of the tool window's ⋮ and are kept with the other two choices.

| | IntelliJ | Ideate |
|---|---|---|
| When | the mouse rests 500 ms on a symbol, no key or button down (`EditorMouseHoverPopupManager.getTargetOffset`) | `EditorHover.Effects`, `TOOLTIP_DELAY_MS` |
| Which symbol | the element of the syntax tree under the mouse, no white space (`findElementForQuickDoc`) | the client has no syntax tree: the identifier under the mouse, or the single other character (`HoverContext.wordAt`) |
| Request | `calcTargetDocumentationInfo` | `startQuickDocSession` with the symbol's offset (`ClientSession.hoverDocumentation`), the request F1 sends with the caret's |
| No page | no popup | the same |
| The tool window is on screen and follows the source | it takes the page, no popup (`updateVisibleAutoUpdatingTab`) | the same |
| Place | under the line, at the symbol's start (`HoverDocPopupLocationProviderImpl`) | the same; with a problem at the same place, at the mouse |
| With a problem | one popup, the problem on top, the page below a line (`EditorHoverInfo`, `jointHover`) | `ProblemHoverPanel` with `HoverDocumentation(isJoint = true)`; the problem shows first, the page when it arrives |
| Stays | while the mouse is over it, and after a click in it | the same |
| Closes | the mouse leaves, a key, a click in the editor, scrolling, F1's popup | the same |

Adjust Font Size… opens `showFontSizePopup`'s panel, 270 × 33, with a slider of 200 × 31 (`ui/component/Slider.kt`,
drawn as `DarculaSliderUI`). Its seven steps are `FontSize`: 10, 12, 13, 14, 16, 18, 24. 13 is the default and shows
the page as before; e.g. 24 makes every text of the page 24 / 13 as large. The spaces around the texts and the line
with the location stay (`DocumentationEditorPane.applyFontProps`). The panel's middle is
where the row was clicked, inside the window; chosen with a key, it opens in the middle of the page. A click on the
slider's track goes straight to that size. IntelliJ also changes the size with Ctrl and the wheel, if that is switched on
for the editor; Ideate doesn't (both: docs/deviations.md, D69).

Another font size fits the popup to its page again; only a link's page keeps the popup at least as wide as it was
(`resizePopup` in popup.kt). When the popup goes without the mouse, e.g. with its page into the tool window, the next
move starts afresh. In a live check, note that macOS reports the real pointer leaving a window that opens under it, which
closes the popup like any leaving mouse: look for a `MOUSE_EXITED` that the agent didn't send.

## Addendum (2026-12-25, 04:59 IST): the spaces of headings, tables and loose text (issue 779)

Measured in JetBrains Client with text 13, from the middle of one line to the middle of the next, and matched to
`JBHtmlPaneStyleSheetRulesProvider`:

| | Rule | Example |
|---|---|---|
| Heading | `margin: 4px 0 0 0; padding: 6px 0 4px 0`: 10 above, 4 below | loose text to an `h2` 31, the `h2` to its text 25 |
| Text without a `<p>` | no `line-height: 125%`: a line takes 18, a paragraph's 21 | the text right after a heading |
| `td` | `padding: 6px 10px 4px 0` | 4 in from the text's edge |
| `th` | no rule, so Swing's 3 on each side | 7 in from the text's edge |
| Between cells | Swing's `cellspacing` of 2, and 4 around the table | row to row 27 |

The sections (Since, Returns, …) have `border-spacing: 0` and stay as they were, and so do the tables of the Markdown
preview (`TableView` with a grid). A list's rows and a `<p>` in a cell keep the 21 (`TextKind.ROW`). Not measured: loose
text that goes over several lines. Seen afterwards in Ideate: all within 1 of the client, but a paragraph to an `h1` is 37
instead of 39.

## Addendum (2026-12-25, 07:22 IST): a page with sections below a problem (issue 840)

The popup with a problem and the documentation below it (`ProblemHoverPanel`) is as wide as its widest part, so Compose
asks the page for its size without a limit. The sections' table gave its second column what was left of the unlimited
width, a number Compose can't hold, and threw on the UI thread. Without a limit `TableView` now takes the width of its
columns on one line. With a limit nothing changes. Tested with `QuickDocumentationPopupTest`, not looked at live.

## Addendum (2026-12-27, 19:28 IST): the page of the selected suggestion (issue 947)

With the completion list open, F1 (Ctrl+Q) shows the page of the selected suggestion beside the list, as
`LookupPopupContext` does. In a window where popups dock (D100) there is one dock at a time: the same page covers the list
and has the focus, and closing it shows the list again.

| | IntelliJ's sources | Ideate |
|---|---|---|
| Which page | the selected item (`elementFlow`), again at each change | `SessionRequest(editorId, offset, false, requestId, itemId)`, with the list's request id (`Lookup.requestId`) and the item's id; until the next page is there the last one stays |
| Place (`LookupPopupBoundsHandler`, `PositionAdjuster`) | right of the list with a gap of 5, else left, else where more room is; the tops level, or the bottoms when the list is above the caret | the same (`LookupDocumentation.kt`) |
| Size | 450 wide (`lookupDocPopupWidth`); as high as the page, at most the list or 300 (`lookupDocPopupMinHeight`) | the same |
| Focus | stays in the editor; F1 again gives it to the page (`DocumentationPopupFocusService`) | the same (`QuickDocumentation.isFocused`) |
| Escape | in the page closes the page; in the editor closes both | the same |
| End | with the list, or when an item is taken | the same (`ClientSession.showLookup`) |
| Documentation tool window on screen with Auto-Update | no popup | the same: the window shows the suggestion, and the symbol at the caret again after the list |

The mouse on a symbol shows no page or problem while the list is open (`EditorMouseHoverPopupManager.isPopupDisabled`);
it came up over the list before.

Seen in the desktop app against a backend: a list of 526 x 268 at x 715 has the page of `flush()` at x 1246, 450 wide;
Down changes it to that of `println(int)`.

## Addendum (2026-12-27, 19:54 IST): a narrow window on the desktop (issue 947)

`isDockingWindow` went by the window's width alone, so in a desktop window of phone width the page covered the list
although popups are windows of their own there and never dock. It now asks the popup host as well
(`PopupHost.framesPopups`). Seen in the desktop app at 400 x 750: the list at x 356, 526 wide, and the page at x 887.

Only tests cover a list above the caret (the lower edges are level), the place left of the list and the Documentation
tool window. Not checked on a device or an emulator yet: the page beside the list in a wide window, and over the docked
list in a narrow one.

## Addendum (2026-12-27, 22:39 IST): seen on a tablet emulator (issue 947)

Android 16, the tablet's desktop window: the page stands beside the list, left of it as there is more room, and
follows the selection. Below the caret the upper edges are level, above it the lower edges are. Not checked: the page
over the docked list in a narrow window, and a real device.

With the soft keyboard open the list itself can cover the line being typed; that is issue 961.

## Addendum (2026-12-28, 14:20 IST): Escape and a mouse that rests (issue 954)

When a popup under the mouse closes, the editor hears `Enter` and then `Move` at the place where the mouse
rests. The `Move` counted as a new hover, so the documentation came back after Escape. IntelliJ drops that one
move (`EditorMouseHoverPopupManager`, `skipNextMovement` after `mouseEntered`: "we receive MOUSE_MOVED event
after MOUSE_ENTERED even if the mouse wasn't physically moved, e.g., if a popup overlapping editor has been
closed"). `EditorHover.moved` does the same by the place: a move to where the pointer was already is none.

Test: `HoverDocumentationTest.afterEscapeItWaitsForAMove`.
