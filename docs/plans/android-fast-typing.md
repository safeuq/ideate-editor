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
