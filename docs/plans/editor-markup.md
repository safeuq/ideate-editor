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

**Step 2: the blocks**, `MarkupBlocks`, for the raw marks and the drawn ones. A drawn mark is made once
and kept with its raw mark. The state compares blocks by identity. A mark can be longer than its
block, so a question for a range looks at the largest end over all blocks before it, not only the
block's own.

**Step 3: ask only for what is shown.** The editor asks for the marks of the visible lines. Lists by
kind (error stripe, folds, gutter icons, sticky lines, comments, strings) change when a mark comes or
goes, not at each letter.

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

## How it stays right

- `RawHighlight.shifted` stays the only rule for how one mark moves.
- `DocumentMarksTest` makes 5,000 random edits and mark changes with a fixed seed and compares the
  result with a plain sorted list after each one, including marks that fall together. The blocks get
  the same test.
- For step 2 a test counts how many marks are visited for one letter in 100,000 marks (no time limits,
  they fail under load).
- Live before each landing: folds, wrapped lines, a diff with typing on both sides, two windows of one
  file, a breakpoint below the typed line; the saved text compared letter by letter.

## Not in this plan

Indent guides, the lines' text itself, and lost or late letters (issue 918).
