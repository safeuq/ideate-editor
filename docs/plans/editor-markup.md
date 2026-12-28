# Highlights in large files (issue 928)

## What it is about

Each warning, colour or fold mark in a file is one object with a start and an end. When you type a
letter near the top of a file with 100,000 marks, all marks behind the letter move by one. Ideate went
through the whole list about ten times for each letter: move it, pick it, sort it, turn it into drawn
marks, compare it, group it by line.

IntelliJ doesn't touch the marks one by one. It keeps them in a tree and writes "everything below here
is 1 further" once on a branch. It asks only for the marks of the lines it draws.

The first remedy was issue 927: letters that wait together are shown in one state, and the marks move
in the same state as the text.

## Which IntelliJ class each part follows

| Part | IntelliJ (community source) |
|---|---|
| Move marks on an edit without visiting each | `RangeMarkerTree.documentChanged`, `collectAffectedMarkersAndShiftSubtrees`, `updateAffectedNodes`; `IntervalTreeImpl` node `delta` |
| Marks that touch a range | `IntervalTreeImpl.processOverlappingWith` with `maxEnd` |
| The document's marks and an editor's own, kept apart | `DocumentMarkupModel`, `MarkupModelImpl` |
| Layers put in order only for what is drawn | `IterationState` |
| The error stripe asks for its own marks | `ErrorStripeMarkersModel` |
| Folds in a tree of their own | `FoldingModelImpl.MyMarkerTree` |

One difference: IntelliJ changes its tree in place under a lock. Ideate's screen reads a finished state
while the session already works on the next one, so the structure must not change once published. Hence
blocks instead of a tree: marks sorted by start, about 256 per block, each block with one shift number
and its largest end. A letter makes one new block and new shift numbers; all other blocks stay the same
objects.

## Steps, each can land alone

**Step 1 (done): keep what was worked out again each time.** `DocumentMarks` keeps the marks of each
source (document, editor, diff side) apart from the moment they arrive, each list always in drawing
order: layer, start, then the order they arrived in. After an edit the list is put in order again,
because marks can fall together when the text between them is deleted. The list is nearly in order
then, so this costs about one comparison per mark.

**Steps 2 and 3 (done, landed together).** Step 2 alone would only move the work: the session would
publish blocks, and the nine readers in the editor would still walk all marks for each state, now on
the main thread. The measurement below shows it. So the blocks and the readers went in together, as two
commits.

*The blocks* (`MarkBlock`, D113), for the raw marks and the drawn ones. A drawn mark is made once and
kept with its raw mark. At an edit there are three cases:

- a block that begins behind the edit only gets a new shift number. Example: 300 marks behind a typed
  letter are two numbers, each 1 larger
- a block whose largest end is before the edit stays as it is
- the marks of the others move one by one with `RawHighlight.shifted`, and are put in order again

A mark can be longer than its block. Each block knows the largest end of its marks, and a question for a
range looks at every block's largest end, not only at the blocks that start inside the range. Example: a
diff mark over lines 1 to 5,000 lies in the first block and is still found for line 4,000.

*The readers* ask for what they need: the marks that touch the visible lines (`touching`), or those of one
kind (`ofKind`: hints, code vision, problems, error stripe). Each block keeps its lists by kind, so they
are made again only for blocks that changed. The error stripe and the problem counter still show the marks
outside the visible lines.

Marks of a diff are drawn anew each time: their colour depends on the marks inside them.

**Left open:** the stripe's places are still worked out from all its marks for each state (2b), and the
sticky lines and indent guides are made anew for each publish.

## Measured with step 1

Android emulator, a Java file of 20,000 lines with 80,005 marks, 36 letters 80 ms apart, typed at the
end of the file, four runs per build. The numbers are medians for one publish (`publishInEditor`). The
memory counts what the whole app allocated in that time.

| Part of a publish | before: ms | before: MB | step 1: ms | step 1: MB |
|---|---|---|---|---|
| put the marks apart by source and pick | 34.1 | 9.3 | 3.8 | 2.0 |
| make the drawn marks and sort them | 65.8 | 19.3 | 18.7 | 14.2 |
| diff icons and marks | 13.1 | 1.8 | 0 | 0 |
| comments | 12.2 | 3.1 | 7.5 | 3.2 |
| sticky lines | 13.1 | 4.4 | 7.6 | 4.5 |
| strings, change markers, folds | 15.1 | 3.1 | 9.4 | 3.2 |
| all others | 3.6 | 1.3 | 2.3 | 1.4 |
| **sum** | **157** | **42.3** | **49** | **28.5** |

The edit itself, which moves every mark once, took 20 to 32 ms on average before and 7 to 35 ms with
step 1. On a slower tablet it was 74 to 147 ms before and 30 to 58 ms after. It can't get much lower
there while every mark is visited: that is the reason for step 2.

On the tablet the time until the last letter shows stayed between 1 and 8 s with step 1, no clear gain
over 3 to 10 s before. The rest is spent in two places:

- in the publish: half of its memory is the drawn marks, made anew each time (step 2), and most of the
  other half are the lists by kind (step 3)
- on the main thread: of 1.5 s for the editor in one run, about 0.5 s is `highlightsByLine` and 0.5 s
  the error stripe's marks, both over all marks for each state (step 3)

## Measured with steps 2 and 3

A tablet (SM-P619), a Java file of 20,000 lines with 80,005 marks, 36 letters 80 ms apart at its end, four
runs for each build. "Before" has step 1.

| | before | blocks only | blocks and readers |
|---|---|---|---|
| one publish, median | 345 ms | 43 ms | 32 ms |
| memory for one publish, median | 42 MB | 7.6 MB | 4.8 MB |
| the edit itself, mean | 42 ms | 16 ms | 13.5 ms |
| main thread for one publish | 350 ms | 272 ms | 174 ms |
| main thread in one run | 10.3 s | 12.3 s | 7.7 s |
| last key until the last letter shows, mean | 9.8 s | 6.8 s | 2.5 s |

With the blocks alone the main thread had more to do in one run than before, because there were more
publishes. In a file of 292 lines one publish takes 6 ms instead of 16.

What is left in one publish: 16 ms for the sticky lines, 11 ms for the indent guides.

## How it stays right

- `RawHighlight.shifted` stays the only rule for how one mark moves.
- `DocumentMarksTest` makes 5,000 random edits and mark changes with a fixed seed and compares the
  result with a plain sorted list after each one, including marks that fall together.
- `MarkBlockTest` does the same for the blocks, for each question a reader asks. It also has a test of its
  own for each rule that could go wrong silently: an edit before, inside and at the edge of a block, a mark
  over two blocks, marks that arrive while letters are typed, and undo.
- Live before each landing: folds, wrapped lines, a diff with typing on both sides, two windows of one
  file, a breakpoint below the typed line; the saved text compared letter by letter.

## Not in this plan

Indent guides, the lines' text itself, and lost or late letters (issue 918).

## Addendum 2026-12-28 07:18 IST: sticky lines and indent guides (issue 985)

Both were worked out for the whole file at each letter.

- **Sticky lines:** `EditorFile.stickyRanges` reads the blocks when it is asked. The panel asks for the scopes that touch its rows,
  as `VisualStickyLines.collectLogical` does (`stickyScopesAt`). Before, it also filtered and sorted all scopes at each step of a scroll.
- **Indent guides:** IntelliJ's pass runs in the background when the typing pauses. Ideate computes them with the text, but a letter
  that leaves its line's indent and all comments alone keeps the list as it is (`IndentGuides.after`). A changed indent, a new or
  removed line, or a comment that opens or closes computes them anew. Example: `x` typed behind `call` keeps them, a space typed in
  front of it doesn't.

On a Mac, a file of 20,003 lines with 80,001 marks, 2,501 scopes and 5,000 guides, medians of 41 runs:

| | before | now |
|---|---|---|
| indent guides for one letter | 1.41 ms | 0.005 ms |
| scopes for one letter, with their rows | about 0.17 ms | nothing until the panel asks |
| the panel at one step of a scroll | 0.76 ms | 0.03 ms |

Not measured on a tablet yet; there the two took 11 ms and 16 ms for a letter.

## Addendum 2026-12-28 07:50 IST: the marks at the right edge (issue 928, 2b)

The error stripe's marks were worked out again for each drawn frame: at each step of a scroll and each blink of the caret.
`EditorMarkupModelImpl` keeps the painted track (`cachedTrack`) and paints again only what became dirty.

**Now** `ErrorStripeTrack` keeps the places until the marks, the search's hits, the rows or the track's height change. They are whole
pixels of the track, as in `offsetsToYPositions`, so the marks of many lines can be the same rectangle, and that is painted once. The
pointer still finds every mark.

On a Mac, a file of 20,000 lines on a track of 800 px, medians of 41 runs:

| Marks | A frame before | A frame now | After a change | Rectangles before | now |
|---|---|---|---|---|---|
| 500 | 0.15 ms | 0 | 0.06 ms | 500 | 500 |
| 5,000 | 0.38 ms | 0 | 0.43 ms | 5,000 | 800 |

Not measured on a tablet yet. A letter still works them all out once, also when no mark gets another row; IntelliJ repaints nothing
then.

## Addendum 2026-12-29 00:43 IST: the problem counter counts per block (issue 1084)

The numbers at the top right of the editor were counted anew from all problems with every letter: 9 ms of the main thread on a
tablet with 20,001 warnings. `TrafficLightRenderer` adds or takes off one (`incErrorCount`) when a highlighter comes or goes.

Each block now keeps how many problems of each severity it has (`MarkBlock.problemCounts`), and the counter adds up the blocks.
A letter moves the other blocks without a new count and counts only the block it is typed in. Not measured on a tablet yet.
