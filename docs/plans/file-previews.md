# Files with Text and Preview (issue 739)

Written 2026-12-24 22:35 IST. Sources: intellij-community 263.7307.200. Built so far: the tab of a picture (push 1); Markdown as blocks and
its view, not shown anywhere yet (push 2).

## 1. Who makes the preview

**The client.** For a Markdown file the frontend module registers the provider (`MarkdownSplitEditorProvider` in
`intellij.markdown.frontend.xml`), puts the backend's text editor on one side (`ImplicitSplitModeEditorBinder`) and makes
the preview from the text it already has. No view, layout or HTML goes over the protocol.

| File | JetBrains Client | What the backend sends |
|---|---|---|
| `notes.md` | `MarkdownEditorWithPreview`, the preview is a browser (JCEF) | `text-editor` with a `TextFileEditorModel`, nothing about a preview |
| `circle.svg` | `TextEditorWithPreview("SvgEditor")` of `ImageFileEditorProvider` | `images` with a `DefaultFileEditorModel` (no content), and the text control of its document |
| `picture.png` | `ImageFileEditorImpl`, no text | `images` with a `DefaultFileEditorModel`, no text control. Ideate shows no tab for it today |

## 2. IntelliJ's classes and rules

| Class | What it does |
|---|---|
| `TextEditorWithPreview` | text and preview side by side in a `OnePixelSplitter`; the layout is `SHOW_EDITOR`, `SHOW_PREVIEW` or `SHOW_EDITOR_AND_PREVIEW` |
| `ChangePreviewLayoutAction` | the three buttons Editor, Editor and Preview, Preview. A click on Editor and Preview while it is on turns the split: beside each other or one above the other |
| `TextEditorWithPreview.getTabActions` | in the new UI the buttons are at the right end of the tab row, not in a bar of their own |
| `MarkdownEditorWithPreview` | the same for Markdown, plus Live Preview (experimental, off by a registry key); the preview follows the editor's scrolling |
| `MarkdownUtil.generateMarkdownHtml` | Markdown to HTML with `org.jetbrains:markdown` and its GitHub flavour |
| `MarkdownComposePanel` | IntelliJ's own preview without a browser, in Compose; experimental and off in a split client |

- A new file starts with Editor and Preview. The layout chosen last is kept per kind of file (`<name>Layout`), and each open
  editor also keeps its own (`MyFileEditorState`).
- The focus: in the text for Editor and for both, in the preview for Preview.

## 3. What Ideate can paint

| Preview | How | Needs a browser |
|---|---|---|
| Markdown: headings, lists, tables, code, quotes, links | the same parser makes HTML, which `HtmlPage` (Quick Documentation's painter) already draws | no |
| Pictures in it that are files of the project | bytes from `VfsModel.getContent`, as `ClientSession.readFile` does (at most 2,500,000 bytes) | no |
| Maths, Mermaid, PlantUML, HTML with scripts or styles | shown as their text | yes, left out |
| SVG | the icons' SVG painter | no |
| PNG, JPEG, GIF (first picture), WebP | `decodeToImageBitmap`, bytes from `VfsModel.getContent` | no |
| HTML files | IntelliJ has no split view for them, only a browser preview | yes, left out |

No picture is loaded from the web: opening a file must not tell a server about it. That and the missing browser are D80
("previews without a browser, and nothing loaded from the web"; decided by intellij-head, 2026-12-24).

**What a preview may load** (each with a test):

- Only files inside the project. No web address, no absolute path outside it, no `..` out of it; the same from inside an SVG.
- A picture that isn't loaded shows its alternative text.
- A link opens http and https in the browser and project files in Ideate; any other kind does nothing.
- HTML written inside a Markdown file is painted as text and simple tags only: tested with script, style and iframe.
- Pictures: the size is read first, and one far larger than the view is decoded smaller. A file over the byte limit says so in
  its tab. A broken picture shows a text, never an exception.

## 4. Where it lives in Ideate

- `session/TextEditorWithPreview.kt`: the layout and the split's direction. **They belong to a window and path** (the
  composite), so they go into the tab of UI's `EditorWindow` (737), not to the file. One file in two windows can show its
  text on one side and its preview on the other.
- `ui/MarkdownPreview.kt`: text to blocks (with a test of its own), painted by `HtmlPage`'s blocks. New HTML 500 ms after
  the last change at the latest, off the UI thread.
- `EditorWindowView` (737) draws a tab's editor in one place; there `SplitPane` goes around it, as in the terminal.
- `NextEditorTab` and `PreviousEditorTab` stay on the list of missing actions: in IntelliJ they go through the pages of a file
  with several providers, not through these three layouts.

## 5. Layout

Measured 2026-12-24 22:39 IST in JetBrains Client with the inspector, window 1400 × 1000, editor area 858 wide.

| Part | Size in dp |
|---|---|
| Tab row | 42 high, with its bottom line |
| Switch and ⋮: one `ActionToolbarImpl` at the right end | 111 × 24, 6 from the right edge, 9 from the top |
| Each button (Editor, Editor and Preview, Preview, ⋮) | 26 × 24, border 1 above and below, 2 left and right: 22 × 22 painted |
| Separator between Preview and ⋮ | 7 wide |
| Order | Editor, Editor and Preview, Preview, separator, ⋮ |
| Split | in the middle: 429 text, 1 line, 428 preview |
| Preview's side padding (from the picture) | about 27 |
| Heading 1, table cell, code box | sizes of the browser's `default.css`, as in the client's picture: heading 2.2 × the editor's font with 1 em above and 0.6 em inside, cells 6 and 13 around their text with lines of 1, code 0.85 × with 16 around it and corners of 3. Built and compared at 2x: at most 3 pixels off |
| SVG and PNG: bar above the picture (from the picture) | about 35 high, buttons every 26: chessboard, grid, separator, zoom in, zoom out, 1:1, fit; the size and kind at the right (`64x64 SVG 117 B`) |

Two things differ by file: the Markdown switch is in the tab row, while the SVG's is one button with a list in the bar above
the picture. A PNG has the bar without a switch.

## 6. Phone and tablet

IntelliJ has no phone, so this is a proposal, by the window's width.

| Window | What shows |
|---|---|
| 600 dp and wider | all three layouts, as on the desktop |
| narrower | Editor and Preview only as one above the other; a file starts with Editor, so that the text isn't cut in half |
| crossing 600 dp | a layout chosen on a narrow window isn't kept for wide ones, and the other way round |
| soft keyboard open and less than 300 dp left | the text only; the preview comes back with the keyboard gone |

## 7. Pushes (order from intellij-head, 2026-12-24)

1. #768: pictures and a tab for a file without text. Needs no split; agreed with intellij-android-ui because of 737's push 1.
2. Markdown to blocks and the preview view, with tests. The parser is `org.jetbrains:markdown` from Maven Central, not the
   client's jar; the Android build and the registers are checked.
3. After 737's push 2 is on main: the switch in the tab row, the split, the layout kept per window and path and per kind; the
   SVG's text and picture.
4. The preview follows the editor's scrolling; a click on a link opens the project's file or the browser.

## 8. Agreed with intellij-android-ui (737)

- 737 goes first; push 3 of 739 comes after its push 2. Their session writes when it is on main.
- `EditorWindowView` gets one composable that draws a tab's editor; the `SplitPane` with the preview goes around it.
- Layout and divider are kept beside the tab in `EditorWindow`. The switch sits in each window's tab row, left of the ⋮.

## Addendum 2026-12-24 23:57 IST: table alignment, colours of code (issue 739)

- A cell is on the side its column names (`:--`, `:-:`, `--:`). Without one, a heading is centred and other cells start at the left, as in IntelliJ's browser preview.
- Code blocks: the backend's highlighters for the open `.md` file already colour the code inside a fence (seen in the editor with a Java fence). The preview can take them by offset in push 3, so no highlighter is needed in the client.

## Addendum 2026-12-25 02:08 IST: the text beside its preview, SVG (issue 739 push 3, issue 773)

**Structure.** `session/TextEditorWithPreview.kt` holds the layout (Editor, Editor and Preview, Preview, and the direction of
the split) per editor window and path, once for wide windows and once for those under 600 dp. The layout chosen last is the
start for the next file of that kind. `ui/TextEditorWithPreview.kt` draws the buttons and the split. As in IntelliJ, one place
of the divider serves all files, and a second click on "Editor and Preview" turns the split.

**SVG in the backend.** Its text and its picture sit together in one panel (`LxPanel`, the content of the file's editor).
`ActionManagerImpl` runs no action in a component that isn't showing. So Backspace, Enter and Undo in the text were refused
until the panel was visible (773). The order matters:

| What was tried | Result |
|---|---|
| panel never visible | the text shows, Backspace is refused |
| panel visible as soon as it comes | the text control never comes, the file has no tab |
| file in the background, never shown | the text control never comes |
| file's composite visible until the text control is there, then the panel visible | text, tab and keys work, also in the background and after closing and reopening |

**What can't be drawn.** An SVG is drawn up to 2048 pixels a side: 900000 x 900000 opened on the tablet. Nothing it names is
loaded (D80). A file with XML entities of its own isn't drawn on either platform (D85); AndroidSVG with entities turned off
painted a red square black. While typing, the last good picture stays, and a new one comes 500 ms after the last change.

**Not limited:** an SVG that nests `<use>` many times can keep one background thread busy.

**Seen on the tablet (SM-P619, window 413 dp wide and full width):** both kinds start with the text in the narrow window, the
split is one above the other there and side by side at full width. The narrow window's choice was still there after a restart.

## Addendum 2026-12-25 02:56 IST: the preview follows the editor, links to headings (issue 739 push 4)

**IntelliJ's flow.** `MarkdownEditorWithPreview.MyVisibleAreaListener` calls `MarkdownPreviewFileEditor.followEditor` when the
editor scrolls up or down. It sends one place in the text: the start of the top line plus the share of it that is out of view,
e.g. 45.0 for a line from 40 to 50 that is half out. `ScrollSync.js` finds the blocks around that place and scrolls as far
between them as the place is in the text (`sourceOffsetToY`), a share of the way at each frame (40 ms). It stops when the user
scrolls the preview meanwhile. Typing doesn't scroll the preview, and scrolling the preview never scrolls the editor.

**In Ideate.** `EditorPlace.topOffset` is the place, `BlockPlaces.yOf` finds the y, `follow` in `ui/MarkdownView.kt` scrolls.
The parser writes each block's place into its HTML (`md-src-pos="12..40"`), which `DocBlock.source` keeps. Only the page's own
blocks and list rows count; a long table is passed evenly. IntelliJ's setting that turns this off isn't in Ideate; it is on by
default there.

**Headings.** `headingAnchors` names them as `HeaderAnchorCache` does: "Getting started!" is `#getting-started`, a second
"Usage" is `#usage-1`. A click scrolls the heading to the middle if it is out of view. In `other.md#usage` the file opens at
its place from before, not at the heading.

## Addendum 2026-12-25 05:24 IST: a link to a place in another file (issue 809)

What follows the `#` now goes along with the file, as in `MarkdownLinkOpenerImpl.openLink`:

| Link | What happens |
|---|---|
| `guide.md#usage` | the file opens with the caret at the heading, and its preview scrolls to it, also when only the preview is shown |
| `guide.md#not-there` | nothing opens; the status bar says "Cannot find header to navigate to" (IntelliJ: the same words in a balloon at the mouse) |
| `Main.java#L10` | the file opens at line 10 |

The headings are read before the file opens (`ClientSession.openAtFragment`), so a wrong link leaves no tab behind. Which
files a link may open is unchanged (deviation D80).
