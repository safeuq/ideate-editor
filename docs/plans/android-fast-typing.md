# Android: letters lost when typing fast (issues 895, 896, 897)

Measured on 2026-12-26 on a tablet with Gboard. Nothing is changed in Ideate yet: the remedy below waits for a
decision.

## Finding

The keyboard app loses the letters, not Ideate. It happens when the keyboard's language turns Latin letters into
another script while typing. Gboard then drops words, or parts of them, when keys of a hardware keyboard come fast.
A plain Android `EditText` without any code of Ideate's loses them too.

20 made-up words (134 characters), one steady gap from key to key. The number is the count of wrong words:

| Gap | Native field | Native, "visible password" type | Native, English hint | Ideate's editor | Ideate's editor, English hint |
|---|---|---|---|---|---|
| 20 ms | 19 | 0 | 0 | 11 | 0 (7 runs) |
| 40 ms | 16 | 0 | 0 | 8 | 0 (7 runs) |
| 60 ms | 10 | 0 | 0 | 6 | not run |
| 80 ms | 0 | 0 | 0 | 2, 4, 4 | not run |
| 120 ms | 0 | not run | not run | 0 | not run |

- One run per cell unless noted. Fast typists reach 40 to 80 ms between some keys.
- `TYPE_TEXT_FLAG_NO_SUGGESTIONS`, which Ideate's editor sets, doesn't help: a native field with it had 19, 17, 12 and 0
  wrong words at 20, 40, 60 and 80 ms.
- Example at 80 ms: `button` arrived as `buttn`. At 40 ms a part of a word once arrived in the other script.
- Why Ideate's editor still loses words at 80 ms, where the native field doesn't, isn't known.

How it was measured: Android's `hid` tool makes a USB keyboard that Android lists as an external device. The gaps were
read from the kernel's key events (`getevent -lt`) and were at most 8 ms off. `adb shell input text` uses Android's
virtual keyboard and sends the keys without a pause, so it loses words in the same way.

## Remedy to decide on

The field tells the keyboard app that it expects English: `EditorInfo.hintLocales = "en"`. Gboard switches to English
in that field and keeps its corrections. In the next field without the hint it is back at the user's language.

The price: somebody who writes another language in Ideate, e.g. in a comment, has to switch with the keyboard's globe
key. Not checked: whether Gboard keeps that switch for the next file, and what the hint does in New File, Go to File
and the Evaluate field. A keyboard app may ignore the hint; then nothing changes.

Not chosen: handing the hardware keys to Ideate before the keyboard app sees them. It would end Gboard's corrections
for everybody with a hardware keyboard, and languages that need the keyboard app to compose letters.

## Corrections

- Issue 896 suspected that Ideate answers the keyboard with text that is not drawn yet. That isn't what loses the
  letters: Gboard didn't read the text before it dropped the first word.
- Two runs with the hint showed wrong text. In one the file was read before it was saved. In the other a context menu
  opened in the middle of a word; the test itself tapped the editor in every run, which is the likely cause, but not a
  proven one. The 14 runs after it were clean.

## Addendum 2026-12-26 19:11 IST: the difference at 80 ms, measured again

The table above has one to three runs per cell. That was too few: the losses are random, and the same words come
through clean in one run and lose letters in the next. All numbers here are runs with at least one wrong word, 21
words each, 80 ms from key to key, on the same tablet. Compared fields took turns, unless noted.

| Series | Plain `EditText` | Ideate's editor |
|---|---|---|
| Ideate without changes (80, 100 and 120 ms) | 0 of 15 | 6 of 15 |
| Ideate reports its caret, not in turn with the plain field | not run | 7 of 15 |
| Ideate reports its caret | 1 of 13 | 2 of 13 |
| The same, and answers at once (see below) | the same 13 runs | 3 of 13 |
| **Ideate without changes, last series** | 4 of 25 | 10 of 25 |
| **Ideate reports its caret, last series** | 0 of 25 | 2 of 25 |

- The first run after the app was installed often loses more, in the plain field too. It is left out of the third and
  fourth row; the last two series leave out their first five rounds.
- The rule for the last series was set before they ran: Ideate counts as worse only with at least 6 more wrong runs than
  the plain field. Without changes it was worse, exactly at that limit. With the caret report it wasn't.
- That fits the report helping, but it isn't proven. The two builds never ran in turn with each other, the plain field
  did better in the second series as well, and one earlier series had 7 of 15 with the report.
- What is left also happens in a plain field, with the same words, e.g. `button`. It stays.

## What changed

Ideate's editor now tells the keyboard app where the caret, the selection and the word being composed are
(`InputMethodManager.updateSelection`), also after a tap, an arrow key, Undo or an edit of the backend. Several edits in
one batch are one report.

The numbers above are from a build that also went where the keyboard app says (`setSelection`, `setComposingRegion`). That
part is not in Ideate: in a file of 30,000 lines it put letters into the wrong place, in 1 of 10 runs with a log. The log
showed a place from an older text (`docs/edit-protocol.md`, section 13). One extra character in that run stays unexplained.
A place from the keyboard app still starts the input over.

Checked on the tablet with the build that lands: 20 runs in the file of 30,000 lines and 5 in a small file with a slow
backend, all letters in order; Backspace once and held; Select All and a letter, which one Undo takes back; typing with
completion open; changing tabs; both sides of a diff; the two Evaluate fields. A tapped suggestion doesn't replace the word, as before this change: issue 912.

Tried and dropped: answering the keyboard app with the text as it is right after a letter, instead of the text drawn one
or two frames later. It did no better, 3 of 13 against 2 of 13, so there is no second copy of the text and no wait for
the edit queue.

Not solved: in a file of 20,000 lines and more, frames take up to a second and more on the tablet while typing, and letters
get lost at 80 ms, with the report and without it. That is issue 911.

## Addendum (2026-12-26, 22:05 IST): both sides of a diff, counted

The line above, "both sides of a diff" with all letters in order, was too good: it came from too few runs. Counted on the
tablet with 80 ms from key to key, the two builds in turn. The number is the runs with something missing:

| Typed in a diff with two editable sides | Before the caret report (65e3250b) | With it (5751d208) |
|---|---|---|
| three words, each after a change of side | 2 of 20 | 2 of 20 |
| the same, saved after every change of side | 0 of 20 | 2 of 19 |
| a tap on the other side while still typing | 9 of 20 | 11 of 20 |

- In 6 more runs per build the time of each key and of the tap was recorded. No letter typed before the tap reached the
  other side, with either build.
- In the first run after an install, up to two words typed before the tap were lost, with both builds. Why isn't known:
  issue 918. The letters after the tap stood before the last letter of the word there, e.g. `apfe stonel`. That fits the
  tap: both sides scroll together, and without the lost words the line was too short to scroll, so the same tap was one
  letter further left.
- A lost `r` or `ri` in `river`, away from the tap, came up 4 times with the caret report and never without it. That is too
  few to tell from chance.
- Not compared: two plain Android fields.

Two rules to try, after the way IntelliJ keeps edits and actions in order:

- A letter belongs to the field it was typed in. One that arrives after a tap on another field never goes there (issue 918).
- A range that the keyboard app names counts only while the text has the version it had at the last caret report, and any
  other edit, key, tap or tab change drops it (issue 912).

## Addendum (2026-12-26, 23:11 IST): tapped suggestions (issue 912)

A tapped suggestion replaces the word before the caret again. The rule and Gboard's calls are in `docs/edit-protocol.md`,
section 13. Checked on the tablet:

| Suggestion for `aekk` tapped | Result |
|---|---|
| at the end of the text | 10 of 10 right (`sell `), and one Undo brings `aekk` back |
| inside a word, `aekk\|dow` | nothing replaced, 3 of 3, text unchanged |
| directly before a space | nothing replaced, 3 of 3, text unchanged |

Before a space Gboard names the word and the space after it: `setSelection(237, 242)` with the caret at 241, then `commitText` of 5
letters. The range ends one place after the caret, so it is refused. Accepting it would be a wider rule: open, issue 912.

Fast typing in the file of 30,000 lines, a sentence of 45 characters with 80 ms from key to key, 22 runs per build, first the
new build, then main's:

| | Main (c838109f) | With tapped suggestions |
|---|---|---|
| Text in the wrong place | 0 of 22 runs | 0 of 22 runs |
| Letters lost | 284 of 990 | 227 of 990 |
| Lost per run | 0 to 32, median 12 | 0 to 26, median 9 |

The runs differ too much to call one build better. The lost letters are issue 911.

## Addendum (2026-12-26, 23:50 IST): where the letters go, and large files (issues 911, 918)

A test build logged each letter by its number: the key, the keyboard app handing it over, Ideate's text taking it, the
screen. The same log ran in a plain Android text field (`EditText`). 45 keys, 80 ms from key to key, on the tablet, with a
build that isn't debuggable. **Few runs: the counts show the direction, not exact rates.**

| | Handed over by the keyboard app, of 45 | Longest pause between two draws |
|---|---|---|
| Plain field, empty | 37, 37, 42, 42 | 0.5 s (the blinking caret) |
| Ideate, small file | 40, 42 | 0.5 s |
| Ideate, 30,000 lines, before the change below | 28, 38 | 1.5 to 1.7 s |
| Plain field, 30,000 lines | 17, 17, 17, 17 | 6.4 to 6.5 s |

In these runs every letter handed over reached the text. The missing ones never left the keyboard app, and a plain field
misses them too. So the aim is to lose no more than a plain field; counting lost letters again tells nothing new. In a
later run of 45 keys Ideate lost 4 letters itself: the keyboard app named a place behind the caret, Ideate restarted the
input, and the old connection dropped them (issue 918).

### Large text files

For each letter Ideate made all 30,000 rows of the screen anew and copied the text several times. IntelliJ keeps only the
soft wraps, changes them where the edit is (`SoftWrapApplianceManager.documentChanged`) and works a row out when it is asked
for one (`VisualLinesIterator`). Now Ideate does the same: `VisualLines` keeps the breaks of each line, counted from the
line's start, and makes a row when it is asked for. The new text is made in one copy (`String.replaced`).

| A letter in the file of 30,000 lines | Before | After |
|---|---|---|
| Longest pause between two draws | 1.5 to 1.7 s | 0.4 to 0.54 s (3 runs) |
| Memory taken | 13.1 MB | 5.1 to 5.8 MB |
| Making the rows, of the main thread's time | 34 % | 7 % |

In the small file a letter takes 0.8 MB.

### Still slow: a Java class with 20,000 lines and thousands of warnings

A letter takes 92 MB there, and the pauses are 1.2 to 1.9 s. The cause is another one: all highlights of the file are made,
sorted and compared again for each letter and each part of the backend's markup. IntelliJ keeps them in a tree and only
moves them (`IntervalTreeImpl`). That needs its own plan.

## Addendum (2026-12-27, 16:25 IST): a caret key, Copy or Cut right after a letter (issues 924, 885)

A letter changes the session's text at once and the screen follows (issue 927). A caret key works with the rows, folds,
soft wraps and hints on the screen, so right after a letter it started from the old caret:

| Typed without a pause | Before | Now |
|---|---|---|
| `abcdef`, Left, `X` | `abcdefX` | `abcdeXf` |
| `123456`, three times Left, `V` | `123456V` | `123V456` |

**What happens now.** `InputOrder` (one for each connection) keeps what the user does in order. A key that needs the drawn
text waits until the letters before it are drawn. Everything after it waits behind it: letters, Enter, Backspace, Undo,
paste, Save, clicks. Several caret moves in a row run together on one drawing, so a held Left doesn't pile up.

**What ends the wait.** The drawing. When none will come, what waits runs at once on the newest text, without rows:

- the editor leaves the screen (tab closed or hidden, the other tab of a split),
- the app goes to the background,
- the connection ends.

There is no timer. Without rows, Up and Down go by the text's lines and Page Up and Page Down leave the caret where it is.

**Where it applies.** The main editor, both sides of a diff, the Evaluate field and the editors in backend dialogs. The
merge window, consoles, the previews of Find, Problems and Breakpoints, and the small fields don't wait.

**Checked.** Tests with the real session and editor (`WaitingKeysTest`, `InputOrderTest`), and the two texts above in the
running desktop app in a file of 30,000 lines.

**Still wrong on Android: issue 932.** While the caret is in a word, Ideate starts the text input over again and again, and
a hardware key pressed meanwhile can come after the next letter. The keys then reach Ideate in the wrong order, and
`InputOrder` can't know that. On an emulator, with 150 ms between the keys, a plain Android field gives `abcdeXf` and Ideate
often `abcdefX`; with 1 s between them Ideate is right too. It was the same before this change.

## Addendum (2026-12-27, 17:00 IST): no letter arrived inside a word (issue 932)

The caret report (5751d2089, issue 896) brought this fault. Gboard marks the word at the caret (`setComposingRegion`) in
every new connection. Ideate took each mark for a place in an old text and started the input over, the new connection got
the same mark, and so on without end. **The series for issue 896 typed at line ends and never inside a word, so nobody
saw it. Typing inside, in front of and at the end of a word is part of every keyboard series from now on.**

Phone emulator, Gboard, `asd` typed by touch:

| Build | Input starts in 5 s, caret inside a word, nothing typed | `asd` inside a word |
|---|---|---|
| 65e3250b0, before the report | 0 | arrives |
| 5751d2089 | 79, 260 | nothing arrives |
| 091ce299a | 282, 285 | nothing arrives |
| With the change below | 0 | arrives |

What Gboard sends to a plain `EditText` after its mark:

| Caret | Letters arrive as |
|---|---|
| inside the word | each letter alone (`commitText`) |
| in front of it | a new word (`setComposingText("a")`, `"as"`) |
| at its end | the whole word and the letter (`setComposingText("gardena")`) |

**Now** `EditorInputConnection` remembers the mark, as an `EditText` does, and does nothing else. A mark alone never starts
the input over. When text comes while the word is still marked: a letter more or less at the word's end is typed or
deleted; another text replaces the word if text and caret are the ones the keyboard was told of (the checks of issue 912);
if not, nothing is written and the input starts over.

Checked on the emulator: eight cases (inside, in front, at the end, each after a tap and after arrow keys, and Backspace
inside and at the end), with 0.3 s between the letters and with none: 16 of 16 right, no other line changed.

**Not solved:** a suggestion tapped with the caret inside or in front of a word does nothing (the text stays as it is). After
a cut and a paste with a hardware keyboard, an arrow key can still come after the next letter; the endless restarts weren't
the only cause.

## Addendum 2026-12-28 06:26 IST: a suggestion with the caret inside a word (issue 912)

The first point under "Not solved" above is done: a suggestion tapped with the caret inside a word replaces the word. In front of a
word Gboard only sends the new word, so it goes in there, as in a plain `EditText`. What Gboard sends and what is checked is in
[the edit protocol](../edit-protocol.md), addendum of the same day.

Checked on a tablet: nine places (behind, inside and in front of a word, before a comma, at a line's end, in the last line, a word
with an apostrophe), ten taps each: 90 of 90 right, nothing else in the file changed, and one Undo brought the old text back each
time.

**Not checked:** a suggestion tapped while fast letters are still on their way. A hardware keyboard hides the soft keyboard, so such
a tap has to be tried with letters typed on the soft keyboard.
