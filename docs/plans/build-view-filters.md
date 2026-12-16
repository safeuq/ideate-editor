# Build view filters (the eye button)

Issue 358: "Build window's Show Successful Steps (eye) click reaches the backend but the tree does
not change". Seen in `RunTabsLiveTest.buildTree` on `gradle-smoke`.

## Addendum 2026-12-16 09:59 IST: research and result

### What the eye is

In IntelliJ the eye is not a toggle. It is the popup group `BuildViewFiltering` (frontend xml
`BuildViewToolbar`: ref `BuildView`, `PinBuildView`, then `BuildViewFiltering`), built by
`createFilteringActionsGroup` in buildTreeFilters.kt: a `DefaultActionGroup` with popup = true and
icon `AllIcons.Actions.Show`. It holds two `FilterToggleAction`s, `BuildViewFilterWarnings` ("Show
Warnings") and `BuildViewFilterSuccessful` ("Show Successful Steps").

| Step | Ideate (live, backend on 6020) |
|---|---|
| Click the eye at pane (106, 18) | Session log: `Backend list popup '': Show Warnings, Show Successful Steps` |
| Choose "Show Successful Steps" | `Backend list popup 1: chose 'Show Successful Steps'` |
| Backend answer | `BuildTreeFilteringState` → `BuildTreeModel.showSuccessful`; row `2 :app:hello` shows |

So Ideate already does what IntelliJ does. The live test expected the click on the eye to toggle
the filter, and then waited 20 s for `:app:hello`. The "Illegal scheduler for current action" line
in the backend log comes from expanding this popup group in closed backend code. The menu opens
anyway, so it is not the cause.

### The click that was lost (issue 453)

The first click on "Show Successful Steps" did nothing in 4 of 4 runs while the eye's "Filters"
tooltip was up. That tooltip is an ownerless Lux popup with `focusableWindowState` true
(`LuxDialog` popup = true, 62 × 34 at 142,600). In the in-window popup host (tests, and Android) it
is a focusable Compose `Popup`, which is modal: the next press outside only closes it. A Compose
probe showed this: a focusable popup let 0 of 2 clicks through, a non-focusable one 2 of 2. Once the
tooltip had gone, the same click chose the row. The desktop app's own-window host doesn't have this
problem. Details and the fix options are in issue 453.

### The backend keeps the choice

The backend stores the filter in `config/options/other.xml`
(`build.toolwindow.show.successful.steps.selection.state`). A run that leaves it on breaks the next
run's starting check, which expects the task rows to be hidden.

### Change

`RunTabsLiveTest.buildTree`, helper `toggleSuccessfulSteps()`:
1. Click the eye.
2. Wait for the "Show Successful Steps" row.
3. Rest the pointer on it until `session.state.value.luxDialogs` is empty (the tooltip has gone, see
   issue 453).
4. Click the row.

It is used once to show the task rows and once at the end to hide them again. No product code
changes. Nothing new is drawn, so there is no layout table.

Check: the old test fails against the live backend (ComposeTimeoutException after 20000 ms waiting
for `:app:hello`). The new one passes twice in a row on the same backend.
