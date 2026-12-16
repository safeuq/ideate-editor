# Join link field: the token masked, with a reveal button (issues 283 and 302)

## Decision (the user, 2026-12-16 09:26 IST)

The connect page's Join link field shows the join token masked, for example
`tcp://127.0.0.1:5990#jt=••••••••&p=IU&fp=A75B…`, and a button reveals it. Screen readers and the
Compose semantic tree get only the masked form, also while the token is revealed. JetBrains Client
has no join-link field, so the button copies IntelliJ's text field extension (the in-field icon
button, `ExtendableTextComponent.Extension`). This is deviation D13 in `docs/deviations.md`.

## What IntelliJ has

- `JBPasswordField` (`DarculaPasswordFieldUI`) only sets the echo char `•`. No IntelliJ field in
  the community 263.7307.200 sources, nor in JetBrains Client's jars, toggles it with an eye.
- The closest control is an extension button: `TextFieldWithPopupHandlerUI.IconHolder` and its
  `IconButton`. Icons: `AllIcons.Actions.Show` (`expui/general/show.svg`) while the token is hidden,
  `expui/actions/toggleVisibility.svg` while it is shown.
- Layout (`updateIconsLayout`): the button sits at the right end of the text area (field insets and
  the default right margin removed), centred in height. The text's right margin grows by the
  button's width plus `getIconGap()` 5.
- Size (`IconHolder.update`): the icon (16) plus 1 on each side in the new UI, plus `LW` 1 on each
  side for the focus line: 20 × 20.
- Hover (`IconHolder.paintBackground`): a round rect over the button's 20 × 20 in
  `ActionButton.hoverBackground`, arc `Button.arc` (default 6). Focused (Tab): a 1 px rounded
  rect in `Component.focusColor`. The tooltip and accessible name are the extension's tooltip.

## Measured in JetBrains Client (intellij-inspector, 2026-12-16, Settings | Tools | Terminal)

The "Start directory:" field (`ExtendableTextField` with the Browse extension) was the generic
extension on screen. The client's field includes 3 px around it for the focus ring; Ideate draws the
ring outside, so the Ideate column is relative to the visible 28-high field.

| Value | JetBrains Client | Ideate before | Ideate target |
|---|---|---|---|
| Field size | 505 × 34, insets 3/3/3/3: visible 499 × 28 | 28 high | 28 high |
| Field margin | 2/9/2/31 (31 = default 6 + button 20 + gap 5) | padding 9 both sides | unchanged left; right as the client |
| Button bounds in the field | x 476, y 7, 20 × 20 | no button | 20 × 20 |
| Button right edge to the visible field's right edge | 505 − 3 − 496 = 6 | — | 6 |
| Button top in the visible field | 7 − 3 = 4 (centred) | — | 4 |
| Text end to the button | 5 (text clipped at 471) | — | 5 |
| Icon in the button | 16 × 16 centred (ink of browse.svg x 479–493, y 11–23) | — | 16 × 16 centred |
| Hover background | `ActionButton.hoverBackground` #17FFFFFF, arc 6 | — | same |
| Focus line | 1 px, `Component.focusColor` #3871E1 | — | same |
| Field background | `TextField.background` #191A1C | `TextField.background` | unchanged |
| Echo char | `•` (`DarculaPasswordFieldUI`) | — | `•` |

Not measured: the hover and focus states (the inspector sends no mouse moves; the values are read
from the sources and `ui_color`).

## Semantics

Compose's `CoreTextFieldSemanticsModifier` sets `editableText` to the transformed text but also
`inputText` to the raw value (and the autofill data). A `VisualTransformation` alone therefore still
puts the token in the semantic tree. The field gets its own `semantics` modifier, outside
BasicTextField's, which overwrites `editableText` and `inputText` with the masked link. The test
checks every semantics property of every node for the token, hidden and revealed.

## Steps

1. Test first (`JoinLinkFieldTest`): the token never appears in any semantics property, before and
   after the reveal button is pressed; the field shows the dots hidden and the token revealed; the
   button's 20 × 20 bounds, 6 from the field's right edge and 4 from its top.
2. `JoinLinkMask` (masks the `jt` value, one dot per character so the caret offsets map 1:1), a
   `visualTransformation` parameter on `TextField`, and `JoinLinkField` with the reveal button.
3. D13 in `docs/deviations.md`. Live check on the connect page, then close 283 and 302.

## Addendum (2026-12-16, 10:05 IST): built, results

- `JoinLinkField` (`connect/JoinLinkField.kt`) replaces the Link page's plain `TextField`. `TextField`
  has a new `visualTransformation` parameter; `JoinLinkMask` puts one `•` per token character, so
  the caret and selection map 1:1. The button is the shared `IconButton` at size 20, focusable as on
  Ideate's other own pages.
- The hover fill is the shared `IconButton`'s `ActionButton.hoverBackground` with radius 4: the
  Islands theme's `Button.arc` is 8 (`ui_color` could not read it, since it is an integer, not a
  colour), the same `BUTTON_ARC` the extension uses.
- Tests (`JoinLinkFieldTest`, all failed before the change): no semantics property of any node holds
  the token, hidden or revealed (before: `InputText` and `EditableText` held the whole link); the
  reveal button changes what is drawn; the button is 20 × 20, 6 from the field's right edge, centred
  in height. In the compact density the field is 24 high and the row's 4 of vertical padding left
  16, so the button has a required size of 20, as IntelliJ centres it past the margin.
- Live (no backend, a new data folder, a made-up link typed into the field): hidden, the field shows
  `…#jt=••••…&p=IU&fp=ABCD` with the eye; revealed, the token and `toggleVisibility.svg`.
- Left as it is: a focused button draws the shared 2 px focus ring, the client draws a 1 px line
  (`LW`); the shared `IconButton` also fills on press, which the extension does not. Both are the
  shared component's look on every Ideate page; changing it there is not part of this issue.

## Addendum (2026-12-16, 10:39 IST): density

The JetBrains Client measurements written today were made at the default (normal) density. The scratch config has no density setting saved. See check-box-gap-and-icon-button-focus.md.

## Addendum (2026-12-16, 11:59 IST): connect errors masked too (issue 466)

The field was masked, but the error dialogs weren't. A link pasted inside another gave `Couldn't connect` / `Illegal character in fragment at index 161: tcp://127.0.0.1:6030#jt=<token>&p=IUtcp://…#jt=<token>…`, which showed both tokens in clear. `JoinLinkMask.mask` also masked only the first `#jt=`, so the field showed the second link's token.

- `JoinLinkMask.mask` now dots every `#jt=` value up to `&`, whitespace or the end, one dot per character as before.
- `ConnectMessage` masks its text when it is made (private constructor, `invoke`). That covers every connect error: the controller's `fail` and `warn`, `joinFailed`, and the SSH page's messages.

Tests: `ConnectErrorMaskTest.aMalformedLinksErrorMasksEveryToken` (through `connectLink`) and `everyTokenInAMessageIsDots`. Both fail without the change.
