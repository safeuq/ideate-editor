# The client's frame layout values for rows 180, 182, 183 and 184

Pending rows 180 (stripe button highlight), 182 (Project header text), 183 (status bar text) and 184 (selected
editor tab outline). One scratch JetBrains Client 263.7307.200 (own backend on port 5997, own four `idea.*`
folders, Islands Dark, normal density, screen scale 2, window 1400 × 1000 units), read by fable on 2026-12-05, 16:38 IST
with intellij-inspector `component_tree` of the whole frame (255 components). Nothing was clicked; one file was
opened with `open_file`. Both apps were stopped right after. All sizes are in units (1 unit = 2 px here).
Compact density was **not** read in this run.

## What the client has

| Item | Client's value | Read from |
|---|---|---|
| Frame content under the main toolbar | starts at y 40 (the toolbar `MacToolbarFrameHeader` is 40 high) | component_tree |
| Left stripe `ToolWindowLeftToolbar` | 38 wide, right inset 1 (`CustomLineBorder`) | component_tree |
| The stripe's top panel (`JBPanel` holding `StripeNewUi(anchor=left)`) | insets top 1, left 0, bottom 0, right 0 (`CustomLineBorder`) | component_tree; source `ToolWindowToolbar.kt:61` (`JBUI.Borders.customLineTop(...)`) |
| First `SquareStripeButton` ("Project") | 37 × 40, its top 1 below the stripe's top | component_tree |
| Right stripe's first button ("Notifications") | 37 × 40, its top also 1 below the stripe's top | component_tree |
| Tool window island `XNextIslandHolder` | insets 3 on every side | component_tree |
| Tool window header (`InternalDecoratorImpl$1`, "Tool Window Header") | 41 high, starts at the holder's top + 3 | component_tree |
| Header label `ContentComboLabel` "Project" | 41 high (the header's whole height), insets left 12 right 3, Inter 13 bold, preferred height 17, baseline 25 from the header's top | component_tree |
| Header's action toolbar | 24 high, 8 below the header's top; buttons 26 × 24 | component_tree |
| Editor area `EditorsSplitters` | insets 2 on every side | component_tree |
| Editor tab label (class shown as its title, "Main.java") | 41 high, 1 below the tabs component's top, x 3; border insets top -6, left 8, bottom -6, right 8 | component_tree |
| Editor below the tabs (`EditorCompositePanel`) | starts 42 below the tabs component's top (1 + 41) | component_tree |
| Selected tab's filled shape | height 28 (compact 24); top = floor((label height - 28) / 2) = floor(6.5) = 6 below the label's top; so 6 above and 7 below in a 41 high label | source `IslandsTabPainter.kt` lines 170-179 (`fullHeight`, `vOffset`, `y = floor(rect.y + vOffset / 2.0)`); agrees with ui's picture measurement in row 184 (outline 28 units high, 6 units below the island's top) |
| Status bar `IdeStatusBarImpl` | 29 high, insets left 10 right 10 | component_tree |
| A status bar text widget ("LF", "UTF-8", "1:1") | 29 high, insets top 6 left 8 bottom 6 right 8, preferred height 17 | component_tree |

## What this says about each row

- **Row 180.** The client's first stripe button sits 1 unit below the stripe's top, on both stripes, because the
  stripe's top panel has a 1-unit top line border. Ideate's highlight is about 1 unit higher than the client's
  (ui's pictures), and Ideate's inset inside the button (`Islands.stripeHighlightTop`, 5) already equals the
  client's. So the missing piece is that 1-unit top inset. Not yet read in Ideate's code: whether the stripe column
  has any top padding today.
- **Row 184.** Ideate uses `Islands.tabRowHeight = 32.dp` and `Islands.tabHeight = 24.dp` in every density. The
  client in normal density has a 41 high label and a 28 high shape; 24 is the client's compact shape. The compact
  label height was not read.
- **Row 182.** The client's header is 41 high and its label's baseline is 25 below the header's top, which is 28
  below the island holder's top. Ideate's `Islands.headerHeight` is also 41 in normal density, so the half unit
  that ui measured is not explained by these numbers. Still open.
- **Row 183.** The client's bar is 29 high with 17 high text widgets; Ideate's `StatusBar.kt` `Look.height` is 28
  with a 16 high line. That is a real difference of 1 unit in the bar's height, but ui measured Ideate's text 1
  unit *lower*, which a shorter bar does not explain. Still open.

## Addendum (2026-12-05, 16:54 IST): row 180 built (intellij-qwen) and checked against the client (fable)

`Islands.stripeTopInset` (1 unit) is now the top padding of the vertical stripe's top group of buttons
(`ToolWindows.kt`, `ToolWindowBar`), on both stripes. The bottom group and the phone's horizontal bar are unchanged.
Built by intellij-qwen from the values above; diff read by fable.

Layout table. Islands Dark, normal density, screen scale 2, device px. Method on all three pictures: column x = 36,
the first and last row of the "Project" button's highlight colour, counted from the window's top; the main toolbar
is 80 px high in all three. Client: intellij-inspector `screenshot` of the frame. Ideate: compose-control
`screenshot` (before: ui's row 175 picture of main, taken before this change; after: this branch).

| Item | Client | Ideate before | Ideate after | Result |
|---|---|---|---|---|
| Highlight's first row | 92 | 90 | 92 | same |
| Highlight's last row | 151 | 149 | 151 | same |
| Highlight's height | 60 | 60 | 60 | same |
| First button's top below the stripe's top (units) | 1 (component_tree) | 0 (code) | 1 (code) | same |

Not checked: compact density (the client was not read in compact; the source line has no density condition), the
right stripe in a picture (same code path, the client's value read from the tree), other themes. The highlight's
colour differs between the pictures (client #37393a, Ideate #4c504f); the client's window was not the active
window when its picture was made, which is the likely reason, not checked.

Tests on the branch: `:compose:jvmTest` 681 total, 677 passed, 4 skipped, 0 failed; `:desktop:test` 56 total, 41
passed, 15 skipped, 0 failed; spotlessCheck passes on compose, desktop and android. The new test
(`IslandsTest.stripeTopInsetIsOneUnit`) only pins the constant; the placement itself is covered by the picture
measurement above, not by a test.

## Addendum (2026-12-05, 17:06 IST): row 184 built (intellij-qwen), corrected and checked against the client (fable)

**A correction to the table at the top.** The editor tab label's "1 below the tabs component's top" is not extra
height inside the island: the tabs component starts 1 unit above the island's first solid row, so the label starts
exactly at the island's top. Measured from the island's top, the label is 41 high, and its last unit is the line
under the tabs. Ideate draws that line outside its row, so the row is 40.

What was built, Islands themes in normal density only:
- `Islands.tabRowHeight` 32 → 40, `Islands.editorTabShapeHeight` 28 (was `tabHeight`, 24), `Islands.editorTabShapeTop` 6;
  the tab's wrapper sits at the row's top with that padding, and the inner row fills the height.
- Compact density and themes without Islands are unchanged (32, 24, 4, which is what centring gave before).

My brief to intellij-qwen had two errors, found in the first live picture and fixed by me in a second commit: it
said 42 and 7 (counting that 1 unit twice), and it aligned the tab at the top of a row that wraps its content and
is itself centred, so the shape sat 4.5 units too low. It also changed the row for themes without Islands, which
were never read on the client; that is taken back.

Layout table. Islands Dark, normal density, screen scale 2, device px from the window's top, one column through
the selected tab left of its icon, runs of equal colour. Client: intellij-inspector `screenshot`. Ideate:
compose-control `screenshot`, Main.java opened through the backend (`open_file`), before = main 91d1ff6.

| Item | Client | Ideate before | Ideate after | Result |
|---|---|---|---|---|
| Island's first solid row | 86 | 86 | 86 | same |
| Shape's first and last row | 98 to 153 | 94 to 141 | 98 to 153 | same |
| Shape's height | 56 | 48 | 56 | same |
| Shape's border | 2 px, #40434a | 2 px, #40434a | 2 px, #40434a | same |
| Line under the tabs | 166 to 167 | 150 to 151 | 166 to 167 | same |
| Editor's first row | 168 | 152 | 168 | same |

Not checked: the tab's text baseline and icon position inside the taller shape against the client; compact
density on the client; themes without Islands; several tabs, the hidden-tabs button, the row on a phone.

Tests on the branch: `:compose:jvmTest` 682 total, 678 passed, 4 skipped, 0 failed; `:desktop:test` 56 total, 41
passed, 15 skipped, 0 failed; spotlessCheck passes on compose, desktop and android. The new test pins the three
values per density; the placement is covered by the picture measurement, not by a test.

## Addendum (2026-12-05, 17:15 IST): row 183, the cause, built (intellij-qwen) and checked against the client (fable)

**Cause.** The client's text widgets are 29 high and `TextPanel.paintComponent` places the text with
`UIUtil.getStringY` (`UIUtil.java` line 536): it centres the string's logical bounds in the panel. For Inter 13
those bounds are y -13, height 17, so the baseline is (int)(14 - 8.5 + 13) = 18 below the bar's top. Ideate had a 28
high bar with 6 above a 16 high line: baseline 19. Measured on the client's picture: the 'L' of "LF" ends on row
1977 of 2000 and the bar's top is row 1942, so the baseline is 36 px = 18 units below it, as computed.

**Built.** `StatusBar.kt`: `Look.height` 28 → 29; the widget's inner padding 3 above and 5 below → 2 above and 7
below (5 above and 8 below the line in all, hover fill still 3 from the top and 1 from the bottom); the editor
footer (the crumbs) keeps 28 through a new `Look.footerHeight`, because its height was not read on the client.

Layout table. Islands Dark, normal density, screen scale 2, device px counted **up from the window's bottom**
(the windows differ in height: client 2000, Ideate 1600). One column through the stem of the 'L' of "LF", runs
of equal colour. Client: intellij-inspector `screenshot`. Ideate: compose-control `screenshot`, before = main
91d1ff6.

| Item | Client | Ideate before | Ideate after | Result |
|---|---|---|---|---|
| Island's last row, above the bottom | 63 | 61 | 63 | same |
| 'L' first row (faint), above the bottom | 42 | 38 | 42 | same |
| 'L' last row, above the bottom | 23 | 19 | 23 | same |
| Bar's height (units) | 29 (component_tree) | 28 (code) | 29 (code) | same |

Not checked: the info text and the progress text in the bar (they stay centred in the row, now 29 high, so they
moved by half a unit; the client's placement of them was not read); a widget with an icon; the hover fill in a
picture; compact density; the bar on a phone. No test: `Look` is a private object, the placement is covered by
this measurement.

Tests on the branch: `:compose:jvmTest` 682 total, 678 passed, 4 skipped, 0 failed; `:desktop:test` 56 total, 41
passed, 15 skipped, 0 failed; spotlessCheck passes on compose, desktop and android.

## Addendum (2026-12-05, 17:23 IST): row 182 built (intellij-qwen) and checked against the client (fable)

**Cause.** The client's header label ("Project", Inter 13 bold) has Swing's 17 high line box (ascent 13, descent 4)
centred in the 41 high header: baseline 25 below the header's top (component_tree: baseline 25). Ideate's title
used Compose's own line box, which centres it half a unit lower.

**Built.** `Typography.kt`: `toolWindowTitle` is now `uiWrappedText(size = headerFontSize, weight = SemiBold)`, the
style with Swing's line box from row 171. Every tool window header's title uses `toolWindowTitle`. Test:
`UiLineBoxTest.toolWindowTitleHasSwingLineBox` (line height 17 in normal density).

Layout table. Islands Dark, normal density, screen scale 2, device px from the window's top, one column through the
stem of the 'P' of "Project", runs of equal colour. Client: intellij-inspector `screenshot`. Ideate:
compose-control `screenshot`, before = the row 183 branch (da81706, same header code as main before this change).

| Item | Client | Ideate before | Ideate after | Result |
|---|---|---|---|---|
| Island's first solid row | 86 | 86 | 86 | same |
| 'P' first row (faint) | 116 | 117 | 116 | same |
| 'P' rows | 117 to 135 | 118 to 136 | 117 to 135 | same |

Not checked: other tool windows' headers in a picture (same style, not looked at), compact density (ui measured the
client 1 unit *lower* than Ideate there, which this change does not explain; pending row 189), themes without
Islands.

Tests on the branch: `:compose:jvmTest` 682 total, 678 passed, 4 skipped, 0 failed; `:desktop:test` 57 total, 42
passed, 15 skipped, 0 failed; spotlessCheck passes on compose, desktop and android.

## Addendum (2026-12-05, 17:31 IST): the client in compact density (row 189), read by intellij-head

Same scratch client, set to compact through its own scratch `options/ui.lnf.xml` (`UISettings` `UI_DENSITY`
`COMPACT`, written before the start and removed after), window 1400 × 1000 units, scale 2. Ideate: main 68a4e09
with `IDEATE_UI_DENSITY=compact`, window 1200 × 800. Pictures in px; both islands' first painted row is 68.

| Item | Client compact | Ideate compact (main) | Read from |
|---|---|---|---|
| Main toolbar | 32 | 32 (island top at the same row) | component_tree, pictures |
| Island holder insets | 3 every side (normal also 3) | — | component_tree |
| Island painted area inside the holder | 2 (`Island.borderWidth` 4 / 2) | 2 | pictures |
| So: content inside the painted area | 1 unit (normal 0) | 0 | both |
| Stripe: top panel inset, first button | 1, 32 × 32 | 1 (row 180), 32 × 32 | component_tree |
| Header | 31 high, label baseline 20 (Inter 12 bold, preferred 15) | 31 | component_tree |
| 'P' of "Project", rows / stem x | 93 to 109 / 98 | 91 to 107 / 96 | pictures: Ideate 1 unit high and 1 left |
| Editor tab label | 31 high, at the island content's top; text Inter 12 | row 32 at the painted top, text 13 | component_tree |
| Selected tab's shape | bounds 76 to 123 (stroke drawn 77-78 and 121-122) | 76 to 123 (stroke 76-77, 122-123) | pictures |
| Line under the tabs, editor's first row | 130-131, 132 | 132-133, 134 | pictures |
| Status bar | 23 high, widgets insets 4 / 3, text Inter 12 | 29, text 13 | component_tree |
| 'L' of "LF", last row above the window's bottom | 16 (baseline 15 below the bar's top) | 22 | pictures |
| Island's last row above the window's bottom | 49 | 61 | pictures |

Fonts that change with density in the client (normal 13 → compact 12): the header title, the editor tab title, the
status bar widgets, three action buttons. Not changed: the project tree (13), the main toolbar (13).

Cause of most compact differences: the content of an island starts 3 units inside the island's component
(XNextIslandHolder's insets) in both densities, while the painted area starts `Island.borderWidth / 2` inside it.
Ideate puts content at the painted edge, which is only right in normal density.

The shape's stroke in compact is drawn half a px further in than Ideate's, with the same bounds: same kind of
sub-pixel difference as row 181, not taken up.

Handed to intellij-qwen: task 5 (island content inset, compact tab row 30 and shape top 3), task 6 (editor tab and
status bar widget font 12 in compact). Not yet handed out: the compact status bar's height 23 and its text.

## Addendum (2026-12-05, 17:43 IST): task 5 built (intellij-qwen) and checked in compact (intellij-head)

`Islands.islandContentInset` (0 normal, 1 compact) is now padding inside `Modifier.island`, so every island's
content starts where the client's does; compact editor tab row 30, shape 3 below its top. Normal density unchanged.

| Item, compact, px | Client | Ideate before (68a4e09) | Ideate after | Result |
|---|---|---|---|---|
| 'P' of "Project", rows | 93 to 109 | 91 to 107 | 93 to 109 | same |
| 'P' stem's left column | 98 | 96 | 98 | same |
| Selected tab's shape bounds | 76 to 123 | 76 to 123 | 76 to 123 | same (stroke half a px further in on the client, as before) |
| Line under the tabs | 130-131 | 132-133 | 130-131 | same |
| Editor's first row | 132 | 134 | 132 | same |

Normal density re-measured on the same branch: tab shape 98 to 153, editor 168, 'P' 117 to 135 and stem x 108,
all as before. Not looked at in a picture: the right and bottom sides of the islands, the tree rows, the editor's
text, other tool windows. Tests on the branch: `:compose:jvmTest` 683 total, 679 passed, 4 skipped, 0 failed;
`:desktop:test` 57 total, 42 passed, 15 skipped, 0 failed; spotlessCheck passes on all three.

## Addendum (2026-12-05, 18:01 IST): tasks 6, 7, 8 built (intellij-qwen) and checked in both densities (intellij-head)

Task 6: the editor tab title and the status bar widgets use Inter 12 in compact (`Islands.editorTabFontSize`,
`Islands.statusBarFontSize`). Task 7: the status bar is 23 high in compact, widget padding 0 above and 4 below
the text. Task 8: the editor tab's inner spacing, from the client's gaps. intellij-head then set the compact end
padding to 0 (it was 1), after the measurement below.

Editor tab, Main.java, px at scale 2, measured along the text's middle row. "Edge" is the shape's left or right
border.

| Item | Client normal | Ideate normal | Client compact | Ideate compact (end 1) | Ideate compact (end 0) |
|---|---|---|---|---|---|
| Left edge → icon ink | 18 | 18 | 10 | 10 | 10 |
| Icon start → text start | 42 | 42 | 42 | 42 | 42 |
| Text width | 113 | 112 | 104 | 103 | 103 |
| Text end → close ink | 18 | 19 | 13 | 15 | 15 |
| Close ink end → right edge | 15 | 16 | 11 | 14 | 12 |
| Whole shape | 222 | 222 | 196 | 199 | 197 |

The close icon's ink is 1 px narrower in Ideate (15 against 16) in both densities, so the 1 px gaps on its two
sides cancel out in normal density. That is a sub-pixel difference, not taken up.

Status bar, compact, column through the L of "LF":

| Item, px | Client | Ideate |
|---|---|---|
| Island's last row → status bar start | 1 | 1 |
| Island's last row → L's top | 15 | 15 |
| L's height | 18 | 18 |
| L's bottom → window bottom | 16 | 16 |

Found while measuring, recorded as rows: the status bar text is #6a6d71 on the client picture and #9fa2a8 on
Ideate's. The client picture may have been taken with its window inactive, so this needs a fresh read (pending row
194). The selected tab's text colour is row 192.

Not checked in a picture: the normal-density status bar (tasks 6 and 7 leave its values unchanged), the hovered and
unselected tabs (tasks 9 and 10 are next), the non-Islands themes.

## Addendum (2026-12-05, 18:26 IST): tasks 9 to 12 built (intellij-qwen), checked by intellij-head

Task 9: an editor tab that is neither selected nor hovered is dimmed as `EditorTabbedContainer.paintDimmed` does.
Its text is `blendColorsInRgb(EditorTabs.background, text, EditorTabs.unselectedBlend)`, a per-channel square-root
blend (ColorUtil.java:461), and its icon is drawn at `EditorTabs.unselectedAlpha`. Task 10: with Islands themes
every tab's pill takes its colours from `IslandsTabPainter.getColors`, so a hovered tab gets the hover fill. Task 11:
the title bar's project-colour gradient uses the same blend (IslandsGradientPainter.kt:296). Task 12: removed
`Islands.editorTabSelectedColors`, which nothing called any more.

Two tabs open (proj.iml, Main.java), normal density, Islands Dark, scale 2:

| Item | JetBrains Client | Ideate |
|---|---|---|
| Unselected tab text (proj.iml) | #afb1b6 | #afb1b6 |
| Selected tab text (Main.java) | #ffffff | #d1d3d9 (row 192) |
| Close button on the unselected tab | hidden | shown (row 195) |
| Tab order | proj.iml, Main.java | Main.java, proj.iml (row 196) |

Read from the client with the inspector (`ui_color`): `Label.foreground` #d1d3d9, `EditorTabs.background`
#191a1c, `EditorTabs.hoverBackground` #17ffffff, `StatusBar.Widget.foreground` #9fa2a8. `EditorTabs.underlinedTabForeground`
and `DefaultTabs.underlinedTabForeground` are unset, so by the source the selected text should be #d1d3d9. The
#ffffff must come from the editor colour scheme's `TAB_SELECTED` at run time; none of the bundled scheme files
sets it (row 192).

Not checked live: the hover fill (no pointer was moved over a tab) and the title bar gradient's centre colour.
Tests: `:compose:jvmTest` 685 total, 681 passed, 4 skipped, 0 failed; `:desktop:test` 57 total, 42 passed,
15 skipped, 0 failed; spotlessCheck passes on all three.

## Addendum (2026-12-05, 18:53 IST): task 13, layered icons (row 190), built by intellij-qwen, checked by intellij-head

The backend sends Main.java's icon as `Row(Composition(expui/nodes/class.svg, expui/nodes/runnableMark.svg))`. It
arrives as a `DeferredIconModel` whose base icon and ready icon are the same. `iconPaths` used to split the
Composition into separate paths, and every caller drew only the first, so the run mark was lost. Now a Composition
becomes one path, `layered/expui/nodes/class.svg|expui/nodes/runnableMark.svg`, and `IconJar.svg` draws it as one
SVG with the layers stacked (as IntelliJ's LayeredIcon does). A tab whose icon is deferred also takes the ready
icon when the backend sends it.

| Main.java tab, normal, px at scale 2 | JetBrains Client | Ideate before | Ideate after |
|---|---|---|---|
| Green run mark, columns from the icon's left ink | 16 to 29 | none | 16 to 29 |
| Green run mark, rows from the window top | 111 to 124 | none | 111 to 124 (row 110 faint) |
| Mark colour | #57965c | none | #57965c |

The Project tree's Main row shows the mark too (checked in a picture, not measured).

Known limit: on desktop, a layer that lives only in a plugin's own jar (not the platform icon jar, not sent by the
backend) is skipped. Plugin icons the backend sends with their SVG still work.

Tests: `:compose:jvmTest` 688 total, 684 passed, 4 skipped, 0 failed; `:desktop:test` 57 total, 42 passed,
15 skipped, 0 failed; spotlessCheck passes on all three.

## Addendum (2026-12-06, 00:31 IST): task 14, inactive window (row 194), built by intellij-qwen, checked by intellij-head

With an Islands theme, the client paints the frame parts at `Island.inactiveAlpha` while the window is not active
(IslandsUICustomization.kt:134; Islands Dark sets 0.56, the default is 0.5). Ideate now fades the same parts when
its window is not focused: the status bar, the main toolbar, the tool window stripes, and the project-colour
gradient. The islands (editor and tool window content) and popups are not faded, and without Islands nothing
changes. Ideate has no nav bar. The gradient is drawn on the root, so it takes the alpha as a parameter: only the
horizontal gradient is faded, and the vertical fade into the background stays at full strength, which gives the
client's `bg + 0.56 × (picture − bg)`.

| Window not focused, normal, scale 2 | JetBrains Client | Ideate before | Ideate after |
|---|---|---|---|
| Status bar "LF" text | #6a6d71 | #9fa2a8 | #6a6d71 |
| Main toolbar "Current File" text | not measured | #d1d3d9 | #86888d |
| Left stripe icon | not measured | #c3c5cb | #7e8085 |
| Editor text (not faded) | not faded | #bcbec4 | #bcbec4 |
| Gradient, x 400 y 10 | #32392d by the formula, not measured | #3c472e | #333a2d |

Tests: `:compose:jvmTest` 689 total, 685 passed, 4 skipped, 0 failed; `:desktop:test` 57 total, 42 passed,
15 skipped, 0 failed; spotlessCheck passes on all three.

## Addendum (2026-12-06, 01:10 IST): task 15, close button on unselected tabs (row 195), built by intellij-qwen, checked by intellij-head

The client's `ActionPanel.paint` (platform-api …/ui/tabs/impl/ActionPanel.java:91-104) draws nothing, in the new UI
for editor tabs, when the tab is not selected, not hovered, not modified and not pinned; its size is kept, so the
tab does not change width. Ideate now shows the close button only on the selected or hovered editor tab
(`editorTabShowsClose`) and keeps a 20 dp space otherwise. Ideate has no modified or pinned editors yet, so those
two conditions are not used. Tool window tabs keep their button, as in the client.

Checked live, normal density: the unselected proj.iml tab shows no close button; with the pointer over it the
button shows, and the tab's width does not change.

Tests: `:compose:jvmTest` 691 total, 687 passed, 4 skipped, 0 failed; `:desktop:test` 57 total, 42 passed,
15 skipped, 0 failed; spotlessCheck passes on all three.

## Addendum (2026-12-06, 01:35 IST): task 16, where a new tab goes (row 196), built by intellij-qwen, checked by intellij-head

The client's `EditorWindow.addComposite` (EditorWindow.kt:342-349) puts a new tab at `selectedIndex + 1`
(`UISettings.openTabsAtTheEnd` is false by default); tabs reopened from the saved workspace keep their saved
place. Ideate used to add every new tab at the end. Now `indexForNewTab` gives the client's place, for a file
Ideate opens (`openFile`) and for one the backend opens by itself (its `document-<id>` placeholder gets the place
when it first appears, and `nameDocument` swaps in the path at the same place).

| Tabs before, selected | File opened | JetBrains Client | Ideate before | Ideate after |
|---|---|---|---|---|
| Main.java, proj.iml; Main.java | misc.xml (Project tree) | Main.java, misc.xml, proj.iml | Main.java, proj.iml, misc.xml | Main.java, misc.xml, proj.iml (checked live) |

A tab the backend opens by itself was not checked live, only by the code and the unit tests of `indexForNewTab`.

Tests: `:compose:jvmTest` 698 total, 694 passed, 4 skipped, 0 failed; `:desktop:test` 57 total, 42 passed,
15 skipped, 0 failed; spotlessCheck passes on all three.

## Addendum (2026-12-06, 03:20 IST): task 17, selected tab text (row 192), built by intellij-qwen, checked by intellij-head

With Islands, editor tabs use `IslandsTabTheme` (IslandsTabPainter.kt:86-113). The selected tab's text is
`EditorTabs.underlinedTabForeground` (else `DefaultTabs.underlinedTabForeground`, else the label foreground) while
the focus is in that editor window, and `EditorTabs.underlinedTabInactiveForeground` (else `JBColor(0x000000,
0xFFFFFF)`) when the focus is elsewhere (TabLabel.getActiveTextColor, TabLabel.kt:249-258). The client picture of
row 192 had the focus outside the editor, hence #ffffff. Ideate now does the same; the defaults are in
`INTELLIJ_DEFAULTS`, and the client's dumped colour tables are unchanged.

| Islands Dark, selected tab text | JetBrains Client | Ideate before | Ideate after (live) |
|---|---|---|---|
| focus in the editor | #d1d3d9 (source) | #d1d3d9 | #d1d3d9 |
| focus in the Project tree | #ffffff (measured) | #d1d3d9 | #ffffff |

Islands Light takes `EditorTabs.underlinedTabForeground` #000000 from its table (unit test, not checked live).

Tests: `:compose:jvmTest` 700 total, 696 passed, 4 skipped, 0 failed; `:desktop:test` 57 total, 42 passed,
15 skipped, 0 failed; spotlessCheck passes on all three.

## Addendum (2026-12-06, 03:55 IST): task 18, » toolbar popup on the right side (row 97), built by intellij-qwen, checked by intellij-head

The client's `ActionToolbarImpl.showAutoPopup` (ActionToolbarImpl.kt from line 1421) puts a horizontal toolbar's
overflow popup at the toolbar's left edge, except in a tool window anchored RIGHT, where the popup's right edge
meets the toolbar's right edge. A vertical toolbar's popup ends at the toolbar's bottom on either side. Ideate
now does the same (`calculateToolbarPopupPosition`, ToolWindows.kt); backend tool windows pass their side.

| Toolbar x 1600 to 1800, popup 300 wide | JetBrains Client | Ideate before | Ideate after |
|---|---|---|---|
| left or bottom window | 1600 to 1900 | 1600 to 1900 | 1600 to 1900 |
| right window | 1500 to 1800 | 1600 to 1900 | 1500 to 1800 |

Checked by unit tests only: no tool window in the test project has an overflowing toolbar on the right.

Tests: `:compose:jvmTest` 701 total, 697 passed, 4 skipped, 0 failed; `:desktop:test` 57 total, 42 passed,
15 skipped, 0 failed; spotlessCheck passes on all three.

## Addendum (2026-12-06, 05:25 IST): task 19, hover fill on the status bar progress area (row 189 e)

The progress area in the status bar now gets the hover fill (`Look.hover`, rounded 4 dp) and the hover text colour, as IntelliJ's `WidgetEffectRenderer` paints for `InlineProgressPanel`. The fill covers the hide link and the indicator. `statusBarTextColor(hovered)` picks the text colour for the link, the task text and the counter.

The client's fill bounds come from `InfoAndProgressPanel.kt:1389` (`getWidgetEffectBounds`): the panel minus the counter's spare room, `CounterLabel.getWidthAdditionForAlignmemt` (line 1554), which is the widest count text ("+8") minus the real one. Ideate leaves the whole counter outside the fill for now. That differs only while a count like "+1" shows. Task 20 (qwen) moves the counter inside the fill and keeps only its spare room outside.

Checked with unit tests and the full suites (compose 703 / 699 passed / 4 skipped / 0 failed, desktop 57 / 42 / 15 / 0). Not checked live.

## Addendum (2026-12-06, 05:40 IST): task 20, the counter inside the progress hover fill (row 189 e)

The counter now sits inside the hover fill at its real text width. Only its spare room stays outside, as `InfoAndProgressPanel.kt:1389` (`getWidgetEffectBounds`) leaves it. `counterSpareRoom(widestTextWidth, textWidth)` gives that room: the widest count text ("+8") minus the real one. For example, with widest 14 and "+1" at 11, the spare room is 3; with no count (""), it is 14. The panel keeps its total width.

Checked with unit tests and the full suites (compose 708 / 704 passed / 4 skipped / 0 failed, desktop 57 / 42 / 15 / 0). Not checked live.

## Addendum (2026-12-06, 11:09 IST): task 22, IntelliJ's natural order

`naturalCompare` (session/NaturalCompare.kt) is now a line-by-line port of `NaturalComparator.java:16-132` with `Strings.compare(char, char, boolean)` (Strings.java:46-67). It replaces the rough copy in `RemoteSettings` and is used where the client uses `StringUtil.naturalCompare`: the Settings tree (`Weighted.COMPARATOR`), the Problems sort (`ProblemsViewNodeComparator.kt:28-41`) and the Keymap list. Examples: "test10" before "test010" before "test011"; "T1" before "t1" before "t001"; "7403515080361171695" after "07403515080361171694". NaturalCompareTest copies IntelliJ's own cases (StringUtilTest.java:245-305).

Review note: qwen's first port returned the upper-case difference in the character compare, where IntelliJ returns the lower-case one, and added a rule of its own to pass a test; replaced by the exact port. Totals: compose 711 / 707 passed / 4 skipped / 0 failed, desktop 57 / 42 / 15 / 0.

## Addendum (2026-12-06, 12:27 IST): task 23, every problem at the pointer in the hover

The problem hover now lists every highlight that covers the pointer, as `DaemonTooltipRendererProvider.java:38-83` and `HighlightInfo.createCompositeTooltip` (1458-1475) do. `ProblemsView.problemsAt(highlights, offset)` keeps one entry per text (`toolTip ?: description`) and sorts by severity, highest first, then by text. For example, an error "Unresolved reference" and a warning "Unused variable" at offset 12 show error first. Between two texts sits a 1 dp line in `Tooltip.separatorColor` with 6 dp above and below (`LineTooltipRenderer.colorizeSeparators`, 284-299: margin-top 6, padding-top 6), so 13 dp in all. The hover delay restarts only when the set of problem ids changes, not on every mouse move.

Review note: qwen's fix put `height(1.dp)` before `padding(vertical = 6.dp)`, which made the whole separator 1 dp; the order is now padding, then height. Totals: compose 715 / 711 passed / 4 skipped / 0 failed, desktop 57 / 42 / 15 / 0. Not checked live.

## Addendum (2026-12-29, 00:13 IST): the editor tab's label, themes without Islands, the status bar (issue 349)

Measured in JetBrains Client 263.7307.200 with the same two files open (`Main.java`, `Greeter.java`); units are IntelliJ's.

**The tab's label.** The width IntelliJ lays out is the label's, not the painted shape's. Neighbouring labels overlap by 1.

| | Normal, Islands | Normal, without | Compact, Islands | Compact, without |
|---|---|---|---|---|
| Row height | 40 | 40 + a 1 line | 30 | 30 + a 1 line |
| First label starts at (`IslandsTabPainter.firstTabOffset`) | 3 | 0 | 3 | 0 |
| Shape inside its label, each side | 4 | 0 | 2 | 0 |
| Label's left edge to the icon | 12 | 12 | 6 | 4 |
| Icon to name | 5 | 5 | 5 | 5 |
| Name to the close button (`EditorTabs.tabContentActionsRightInsets`) | 2 | 6 | 0 | 0 |

- The gap of 6 is JBUI's default; the Islands themes and High Contrast set 2, and `.compact` is 0 in every theme.
- Without Islands the selected tab is a filled rectangle over its whole label. Its underline is 4 high (compact 3) and
  covers the 1 line under the tabs, so it ends where the editor begins.
- Ideate had the widths of the shape, with the space between two shapes added to a squeezed row. It now lays out the label.

**(e) The status bar.** 29 high, compact 24; 10 free at the left and right. A text widget has 6 at its sides, a widget
with an icon is 32 × 28 (6 beside and 6 above and below its 16 icon). The navigation bar in it: insets 3, 0, 4, 4, items 21
high, the text's baseline at 15. Ideate's bar is 29 and 23.

**Not measured**: a light theme in the client.

Not compared with JetBrains Client: the light themes and tabs that are pinned. Its values above come from the dark themes.
