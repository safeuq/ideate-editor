# UI text sits 0.5 to 1 unit lower than in JetBrains Client (row 171)

Diagnosis by the coordinator (intellij-fable), 2026-12-05, 11:21 IST. Nothing is built yet. Standing rules: follow the
client exactly; no text is nudged by hand; a fix lands with a test that fails without it; a layout table measured on
both sides with intellij-inspector; a shared value that moves things outside the list is told to fable before the
push.

## What was seen (ui, row 157 layout pass, 2026-12-04)

Settings window, Inter 13, normal density, screen scale 2, baselines in units:

| Text | Client | Ideate |
|---|---|---|
| Tree row (row 25 high), baseline below the row's top | 17 | 17.5 |
| Button text (Cancel / Apply / OK) | 19 | 19.5 |
| Search field placeholder | 57 | 58 |
| "Build, Execution, Deployment" width | "187" | 184 |

## Cause of the baseline: the height of the text's line box

Swing gives a font whole-unit metrics, each rounded up on its own. Measured with the client's own Java runtime
(`ui-text-line-box/Measure.java`, run headless with the JBR's `javac` and `java`; no window):

| Inter 13 (Regular and SemiBold alike) | Exact | Swing `FontMetrics` |
|---|---|---|
| ascent | 12.594 (2728 / 2816 × 13) | 13 |
| descent | 3.139 (680 / 2816 × 13) | 4 |
| height | 15.733 | 17 |

A Swing label is 17 high and its baseline is 13 below its top. Centred in a 25 row its top is (25 − 17) / 2 = 4, so
the baseline is at 17. That is the client's number.

Ideate's UI text has no line box of its own (no `lineHeight` or `LineHeightStyle` anywhere outside the editor and
the terminal), so Compose uses the font's own box in screen pixels. At scale 2 that is 32 px (16 units), with the
baseline 26 px below its top. Centred in a 50 px row its top is at 9 px and the baseline at 35 px = 17.5 units. That
is Ideate's number. The whole difference is the descent: 4 units in Swing, 3 in Compose.

- The button (19 against 19.5) is the same half unit.
- The search field is a whole unit off. Not worked out; where the container's free height is odd, Swing's integer
  division and Compose's pixel rounding can add another half unit. To be measured after the fix.
- This is the same kind of cause as row 156 (editor lines), which was fixed with `EditorLineMetrics.of`.
- Not measured directly: Compose's line box for Inter 13 at scale 2 (32 px, baseline 26). It is derived from ui's
  17.5 and from text tops matching. The test below settles it.

## The width was never 3 units apart

Ideate and the client load the same files: `Inter-Regular.otf` and `Inter-SemiBold.otf`, revision 3.019, from the
JBR's `lib/fonts` (`DesktopResources.kt` lines 43–44, `desktop/build.gradle.kts` lines 301–302). Java's
`Font("Inter", Font.BOLD, 13)` resolves to Inter-SemiBold, so Ideate's SemiBold is the client's bold.

| Text | Swing `stringWidth`, Inter bold 13 | With kerning | Ideate |
|---|---|---|---|
| Build, Execution, Deployment | 184 | 182.89 | 184 |
| Appearance & Behavior | 146 | 145.61 | not measured |

The client's "187" was not measured. It was what was left of the tree's 244 after taking off assumed parts
(3 + 10 + 16 + 4 + 10 + 14, `settings-and-project-structure.md`, addendum 2026-12-04 01:55). The row's label is a
`SimpleColoredComponent` with `setIpad(JBInsets.create(1, 0))` (SettingsTreeView.java:716), so it adds nothing to
the text's width. So 3 units of the 244 belong to another part (the node icon's slot, the scroll bar, or a wider
row), not to the text.

To settle it: intellij-inspector's `component_tree` now gives each tree row's `x` and `width` (01c01e4); the
width is the row renderer's preferred width, 10 + icon slot + 4 + text + 10. Read "Build, Execution, Deployment" in
the client's Settings tree, and the vertical scroll bar's width from the same call.

## Proposed fix (ui builds, after row 175)

1. One function next to `EditorLineMetrics`, e.g. `swingLineBox(fontSize)`: ascent = ceil(0.96875 × size),
   descent = ceil(0.24148 × size), height = their sum. Inter 13 gives 13, 4, 17; Inter 12 gives 12, 3, 15.
2. The base UI text style (where `LocalClientFonts` builds it) gets `lineHeight` = that height in sp and a
   `LineHeightStyle` with `Trim.None` and an alignment that puts the baseline at the ascent from the top.
3. Test first, in `:compose:jvmTest` with a `TextMeasurer`: at density 1 and 2, Inter 13's measured height is
   17 dp and `firstBaseline` is 13 dp. Run it once without the change; it must fail.
4. This moves every UI label by half a unit or one. Before the push: the layout table for the Settings tree row, a
   dialog button, the search field, a menu row, a tool window header and a status bar text, both densities, and the
   list of what moved goes to fable.
5. Lux text is drawn by its own code (`LuxPainter.drawText`) and is not touched.

## Addendum (2026-12-05, 12:26 IST): the tree's width read in the client; 3 units are still not placed

Read by ui with intellij-inspector `component_tree` (scratch client, Settings 900 × 700, normal density, scale 2):

| Item | Value |
|---|---|
| `SettingsTreeView` and its scroll pane | 244 wide, minimum 244 |
| `SettingsTreeView$MyTree` | bounds 244 × 649, preferred 230 × 649 |
| Vertical `JBScrollBar` | x 230, width 14, drawn over the tree's right 14 units |
| Rows | top level x 3, width 241; children x 19, width 225; all 25 high |

- The rows' width is the tree's width minus x: this tree stretches its rows, so the row width does not give the
  renderer's preferred width. What I wrote above about reading the text's width from it was wrong for this tree
  (the inspector's README says so now).
- The tree's preferred width, 230, is the widest row's x + its renderer's preferred width, so that renderer is 227
  wide. If the widest row is "Build, Execution, Deployment" (x 3), its parts are 10 + node icon + 4 + text + 10 =
  227, so node icon + text = 203. Swing measures the text at 184 (184.3 with fractional metrics), which leaves 19
  for the node icon's slot, where `settings-and-project-structure.md` assumed 16.
- So the open question is the renderer's parts, not the text: either the node icon's slot is 19 wide, or the widest
  row is another one. Ideate's rule gives 227 where the client's gives 230 for the same row.
- Next read, in any later client run: the renderer itself. Swing leaves the last painted renderer as a child of the
  tree's `CellRendererPane`; `component_tree` under `CellRendererPane` gives its children's bounds (the node
  icon label's width is the number wanted). Not done.

## Addendum (2026-12-05, 12:57 IST): correction, the diagnosis above explained a difference that was not there

By the coordinator (intellij-fable).

- ui measured the client and Ideate again with one method on both sides (the bottom ink row of a named flat-bottomed
  letter, from the first row of a named box, device px at scale 2). The Settings tree row is 34 px on both sides in
  both densities, and the Cancel button 38 (compact 34) on both. The row's 17.5, 19.5 and 58 were measuring errors.
  The tree row is placed by a fixed baseline (`SettingsLook.treeTextBaseline` = 17 dp), not by centring, so my
  "centred 16-unit box" arithmetic did not apply to it.
- What stays true and measured: Swing's line for Inter 13 is 13 + 4 = 17 units and for Inter 12 is 12 + 3 = 15; the
  client wraps a 12-point comment at 30 px (15 units) between baselines; Ideate's wrapped Inter 13 text has 31 px
  where the rule gives 34.
- A trial of the line box on every UI text style moved each centred one-line text up 1 px: the Cancel button away
  from the client (38 → 37, compact 34 → 33), the Project header to it in normal density only. So "Proposed fix"
  above is withdrawn as written.
- Row 171 is narrowed to the pitch of wrapped text. No one-line text may move. ui builds it and adds its table and
  method below.
- The differences the table found that are not the line box get pending rows of their own: the Project header's
  text placement, the status bar text in normal density, and the selected editor tab's outline height.
- Lesson kept for the next diagnosis: before explaining a difference, have it measured on both sides by one method
  with the letter and the box named; I built this one on numbers I had not checked.

## Addendum (2026-12-05, 13:16 IST, ui): built for wrapped text only (ideate-editor, row 171)

**Method** (both sides, every number below): device px at screen scale 2, Islands Dark; a text's baseline is the
bottom ink row of a named flat-bottomed glyph (no round letters, no descenders) + 1, measured from the first row of a
named box (a selected row's band, a button's drawn outline, the island's first solid row), read down one column
outside the text. Client: intellij-inspector screenshots in the scratch client; Ideate: agent-MCP screenshots.

**The three items this row was opened on were never off.** By the method above the Settings tree row is 34 px on both
sides in both densities (it is placed by a fixed baseline, `SettingsLook.treeTextBaseline` = 17 dp), the Cancel
button 38 / 34 (normal / compact) on both sides, and the search field placeholder 38 / 34 in Ideate. The 17.5, 19.5 and
58 in the first table were measuring errors (ui's own first re-measure of the tree row, 35, took in the next letter's
descender; corrected the same day).

| Item (box, glyph) | Client N / C | Ideate before N / C | Ideate after N / C |
|---|---|---|---|
| Settings tree row (selected band, "A") | 34 / 34 | 34 / 34 | 34 / 34 |
| Settings Cancel (2-px outline, final "l") | 38 / 34 | 38 / 34 | 38 / 34 |
| Settings search placeholder (field outline, "h") | not measured (empty field shows no placeholder) | 38 / 34 | 38 / 34 |
| Project header (island's first solid row, "P") | 50 / 42 | 51 / 40 | 51 / 40 (pending row 182) |
| Editor tab Main.java (tab outline, "M") | 38, outline 56 px | 32 / 32, outline about 45 px | 32 / 32 (pending row 184) |
| Status bar LF (first background row under the island, "L") | 40 / – | 42 / 40 | 42 / 40 (pending row 183) |
| Search Everywhere row (selected band, "r") | not measured | 34 / 32 | 34 / 32 |
| Context-menu row (hover band, "P") | not measured | 32 / 32 | 32 / 32 |
| Wrapped text, line pitch | 30 (a 12-pt comment: 12 + 3 = 15 units) | 31 (13-pt Settings description) | 34 (17 units, by Swing's rule) |
| Wrapped text, first baseline from the text's top | – | 25 | 26 (13 units, Swing's ascent) |

The client's wrapped sample is a 12-pt comment ("Distinguish projects with different toolbar colors at a glance.");
the 13-pt pitch of 17 is by the same rule (`(int)(0.95 + x)` on ascent and descent, measured with the client's own
Java in `Measure.java`), not seen in the client at 13 pt.

**What was built.** `UiLineBox.of(size)` (Inter's hhea ratios, Java's rounding shared with `EditorLineMetrics`) and
`ClientFonts.uiWrappedText(size, weight, color)`: label()'s style plus `lineHeight` = the box's height and a
`LineHeightStyle` with `Trim.None` that puts the baseline at the rounded ascent (top ratio (13 − 12.594) / (17 −
15.733) ≈ 0.32 for Inter 13). `label()` and every single-line style are unchanged. A line box on every UI text was
tried first and moved every centred single-line item up 1 px (Cancel away from the client); with `Trim.Both` the
pitch drew at 35. Tests (desktop `UiLineBoxTest`, real Inter from the JBR): label() keeps today's exact box (16 px /
12.860765 at density 1, 31 / 24.72153 at 2); uiWrappedText's pitch is 17 / 34 (Inter 12: 15 / 30), failing first with
"pitch expected 17 but was 16"; first baseline rounds to 13 / 26 (measured 13.00007 / 25.683; Skia snaps the drawn
baseline to a whole px, which the live shot confirms at 26).

**Sites using uiWrappedText** (UI-font text that can wrap; editor, terminal, Lux and the blame gutter are out):

| Site | Text | Seen wrapped live |
|---|---|---|
| ui/SettingsWindow.kt | Settings page description | yes: first baseline 25 → 26, pitch 31 → 34, the first link below moved down 6 px (both densities) |
| ui/SearchEverywherePopup.kt | unavailable / empty-result message | by rule, not seen |
| ui/UsagesPopup.kt | "No usages found in …" second line (12 pt) | by rule, not seen |
| ui/StructureView.kt | empty message | by rule, not seen |
| ui/ClientScreen.kt | a tool window's empty label; the editor area's message | by rule, not seen |
| ui/DiffPanes.kt | diff notice | by rule, not seen |
| ui/ProblemsToolWindow.kt | "No selected file", "No problems in project" | by rule, not seen |
| ui/InspectionsWidget.kt | inspections popup lines | by rule, not seen |
| ui/StatusBar.kt | background task title and text (maxLines 2) | by rule, not seen |
| ui/EditorView.kt | the two editor tooltip texts | by rule, not seen |
| ui/popup/BackendPopupView.kt | popup title, label items, field problem text | by rule, not seen |
| ui/component/HelpTooltip.kt | help tooltip text | by rule, not seen |
| ui/dialog/MessageDialog.kt | message body | by rule, not seen |
| connect/ConnectScreen.kt | connect page notice | by rule, not seen |
| connect/SshPage.kt | OpenSSH notes, "Authentication to <host>" | by rule, not seen |

Every site whose text wraps now has its first line 1 px lower and each further line 3 px lower at scale 2 than
before, so what sits under a two-line block moves down 6 px (seen at the Settings description only).

**Open, not built:**
- Why Skia draws line 2 at 60 px when TextMeasurer says 58.72 (Trim.Both drew 25 / 60, Trim.None 26 / 60). Left.
- A wrapped block's height against the client's (Swing: n × 17) is not measured.
- Density 2.625 (the phone) is by rule only: pitch 45 px for Inter 13 printed by the test, not looked at.

## Addendum (2026-12-05, 15:22 IST): the renderer was read; the client's text really is 187 wide (my "never 3 units apart" was wrong)

By the coordinator (intellij-fable). Read by runtime with intellij-inspector's new `parts` of a tree row (the
plugin, row 186), in a scratch JetBrains Client, Settings, normal density.

Row "Build, Execution, Deployment": the tree gives it x 3, width 241, height 25. Its renderer
(`SettingsTreeView$MyRenderer`, insets left 10, right 10) has preferred width 227:

| Part | x | Width |
|---|---|---|
| node icon `JLabel` | 10 | 16 |
| text `SimpleColoredComponent` | 30 | 187 preferred (201 as laid out in the stretched row) |
| a `JLabel` at the right | 222 | 9 |

- 10 + 16 + 4 + 187 + 10 = 227: the parts in `settings-and-project-structure.md` were right, and so was ui's 187.
- So the client's text is 187 wide where Ideate's is 184, and where the same font measured with the client's own
  Java outside the app gives 184 (`Measure.java`). The section "The width was never 3 units apart" above is wrong.
  Why the text is 3 units wider inside the client than in a plain Java program is not known: the font, its
  attributes or the rendering settings the label measures with must differ (the tree's font is a
  `RelativeFont$MyFont[Inter, bold, 13]`). Next read: `component_properties` of that text label's font, and the
  width of the same string through the label's own `FontMetrics` in the client.
- This is pending row 188; nothing in Ideate's tree width changes until it is known.

## Addendum (2026-12-29, 00:13 IST): the 3 units are the label's inner border (issue 348)

Read in JetBrains Client 263.7307.200: the painted text is 184 wide, as in Ideate. 187 is the preferred width of its
`SimpleColoredComponent`, which adds its inner border to the text. So the text was never wider, and nothing in Ideate's
tree changes. This settles the open question of the addendum above.

The other open values of this doc (issue 342), read in the client: a Search Everywhere row's text is at 34 px (compact 32), as
in Ideate; a compact menu row is 24 apart with a 22 hover band and the text 32 px below its top, as in Ideate. In the
Settings search field typed text is 36 px below the outline's top; in Ideate it is 38 px, 1 dp too low. That is not changed yet.

## Addendum (2026-12-29, 00:34 IST): the search field's text (issue 342)

The text in a search field with an icon now stands 1 dp higher: 36 px below the Settings search field's outline at scale 2, as in
JetBrains Client. The bare fields without a frame and the ones that grow with several lines (Find in Files) keep their place.
