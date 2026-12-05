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
