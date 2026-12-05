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
