# Plan: the connection widget in the main toolbar (issue 518)

JetBrains Client's main toolbar starts with the connection: an icon, the host name and a chevron. A
click opens "Connection Details", a popup the backend describes. Ideate shows only the red icon and
"No connection" while the connection is down (issue 516).

## What JetBrains Client does (2026-12-23, 13:52 IST, 263.7307.200)

`UnattendedHostMenuLabelAction` (intellij.platform.frontend.split) with `ConnectionLabelDropdown`
(intellij.rd.ui). Everything comes from `solution.gatewayCustomizationModel`:

| Part | Where it comes from | Example |
|---|---|---|
| Icon | `clientBranding.icon` | `expui/fileTypes/shell.svg`, 16×16 |
| Host name | `clientBranding.hostnameShort`, cut to `hostnameShortMaxLength` | `#GTW_CLIENT_HOSTNAME#` replaced by the client's name for the backend, e.g. `127.0.0.1`; 22 |
| Which text | `clientBranding.hostnameShowKind` | `ShowHostnameOnNavbar`; else `clientBranding.name`, "IDE Backend" |
| Popup's header | `backendControlCenterUi.header` | "IntelliJ IDEA 2026.3" bold with an icon, the toolbar `UnattendedHostImportantActionsGroup`, the ⋮ button, then `user@#GTW_CLIENT_HOSTNAME#` |
| Popup's tabs | `backendControlCenterUi.tabs`, a `BeTabbedControl` | Performance, Ports, Output, Settings |

The client puts its own values into the backend's controls by their ids
(`PopupCustomValuesKt.insertCustomValuesFromClient`):

| Control id | Value |
|---|---|
| `UsernameAndHost` | the host name in place of `#GTW_CLIENT_HOSTNAME#` |
| `ControlCenterMoreButton` | the click opens `BackendControlCenterChildPopup` |
| `PingLabel`, `NetworkLatencyLabel` | the client's own ping and network latency |
| `NoConnectionLabel` | shown only while the connection is down |

The Performance tab as sent (margins 25 on all sides, then rows):

```
Total latency: 0ms    Load average: 23.70 20.47 15.70
CPU Load                                        81.1%   + progress bar
Memory                20.31GB / 24.00GB         84.6%   + progress bar
Disk                  731.67GB / 926.30GB       79.0%   + progress bar
```

The popup (`ComponentPopupBuilder`): title `backend.control.center.popup.title.connection.details`,
movable, resizable, its size kept under `BackendControlCenterPopup`, a pin button
(`PopupSettingsKt.toggleDetached`).

## Measured (inspector)

| | Size |
|---|---|
| Widget `127.0.0.1` | 120×30, 3 above |
| Icon | 16, 10 before, 5 after |
| Host name | Inter 13, 5 before, 10 after; the chevron is part of this label |
| Status label ("No connection") | Inter 12, 7 on both sides |

## Addendum (2026-12-23, 13:59 IST): the popup, measured

The widget reacts to a press only after the pointer has entered it (`myRollover`). The popup's title
is "Backend Status Details". It opens at the widget's lower left, right under it.

| | Size |
|---|---|
| Popup | at least 500×430; 569×430 with the internal tab |
| Title bar | 39 high, bold 13, centred, 10 on both sides; pin button 28×28 |
| Header row | 10 above, 25 on both sides, 24 high; icon 16; bold 13; ⋮ 24×24 |
| User and host | 5 after the header row, then 5 above, 17 high, 10 below |
| Tabs | 5 after the header, 10 before the first one, 29 high; 8 + 4 on both sides of the text; line below |
| Performance | 25 on all sides, 5 between rows |
| Latency row | 17 high, 5 between cells, 25 after the latency; 5 + 25 below |
| Meter row | text 17 high (21 with a grey value), 5, bar 4 high with round ends, 10 below |
| Grey value | "20.05GB / 24.00GB", 5 before the percentage |

The bar is green (CPU Load 19.2%, Disk 77.9%) or yellow (Memory 83.5%); the colour comes from the
backend. Ports is the panel of the port forwarding (+, −, "No ports forwarded", Cancel, Apply).
Settings has the maximum heap size with Save and Save and restart. Output was not opened: it can
show the join link. "Connection Config (Internal)" is JetBrains Client's own internal tab.

The ⋮ button opens the client's group `UnattendedHostDropdownGroup`: Show Main Window, Collect Host
and Client Logs.

## Addendum (2026-12-23, 14:20 IST): what is built

The widget, the header and the Performance tab (issue 518). `session/ConnectionWidget.kt` reads
`solution.gatewayCustomizationModel` into plain nodes, again on every change; `ui/ConnectionWidget.kt`
draws them with the sizes above.

| Value | Where it comes from |
|---|---|
| Host name | the link's `remoteId` if it has one, else its host (`ThinClientConnectionManager.getHostName`); an SSH connection's is the SSH host. It replaces `#GTW_CLIENT_HOSTNAME#`; the widget cuts it at `hostnameShortMaxLength` (22) with "…" |
| Total latency | Ideate's own: one `codeWithMeDiagnosticsModel.pingDirect` call, the next 1 second after its answer, only while the popup is open; `7ms` |
| No connection | `PingLabel` says "No connection", `NoConnectionLabel` (an icon) shows, the load, the values and the percentages are hidden, the bars are empty (`PopupCustomValuesKt`) |
| Bar colours | `ProgressBar.passedColor`, `warningColor` (no theme sets it: D9A343 dark, F0A732 light), `failedColor`, as `DarculaProgressBarUI` maps `ColorProgressBar`'s |
| The IDE's icon | a PNG in a `HiDpiScaledIconModel`; the icon jar keeps it under `image/<identity>.png` |

A tab shows when it has content and Ideate can draw all of it. So three are hidden for now: Settings
(issue 567), Ports (issue 568) and Output (issue 569). Ports and Output are empty until they are
selected. The network latency has no value without the Gateway, so it stays hidden, as in JetBrains
Client.

In a narrow window the widget is its icon alone, and the popup keeps 16 to the window's sides, as the
backend's other popups do; the latency and the load go under each other when there is no room.

Not built: pinning, moving and resizing the popup (issue 571). The ⋮ button is left out
(deviations.md, D40); its 24×24 stay free, so the rows keep their places.

## Addendum (2026-12-23, 14:29 IST): a phone held upright

The addendum above says the widget is its icon alone in a narrow window. That icon took 32 of 392 dp, and
the run selector showed "Cu…". Now a phone held upright shows the icon only while the connection is down.
While connected, the run widget's ⋮ menu ends with the row "Backend Status Details", which opens the popup
under the toolbar (deviations.md, D42).

The ⋮ menu is a list popup of the backend's. The client adds its row to the popup that follows its click:
the backend places it at the point of the click (`BePopupPositionScreenPointContext`). A choice of that row
closes the backend's popup as Escape does; the backend gets no choice.

## Addendum (2026-12-23, 15:18 IST): a second click closes a dropdown (issues 572 and 544)

IntelliJ keeps the component whose click opened a popup (`PopupUtil.setPopupToggleComponent`). A press outside
the popup closes it; a plain left press on that component is also swallowed
(`StackingPopupDispatcherImpl.needStopFurtherEventProcessing`), so the button gets no click and does not open
the popup again. Any other press goes on to what is under it.

| Popup | How Ideate does it |
|---|---|
| Ideate's own dropdowns on the desktop | `DropDownPosition` marks a popup as its parent's; a popup placed otherwise names its button (`PopupPlacement.button`: a search field's history, Keymap's find by shortcut). `PopupHost.Content` is around the content of each window and of each layer in one (dialogs, Search Everywhere, Find in Files) and swallows the press on that button. A real mouse takes the focus from the popup first, which closes it; a press on the button within 200 ms (`PopupState.isRecentlyHidden`) is swallowed too |
| Ideate's own dropdowns on Android | nothing to do: a Compose popup takes the press outside itself |
| The backend's popups of a button (project widget, ⋮, status bar) | `BackendPopups.clickedPopupButton` keeps the click. The popup that comes for it gets the button, and `PopupLayer` swallows the press there |
| The same, still on its way | the second click is not sent; the popup closes as soon as it comes. A third click keeps it. After 10 s a click asks again. Only for buttons that always open a popup, so not for Position (a dialog) |
| Combo boxes the backend paints | nothing to do: the backend closes them |

A popup of the backend's is matched to its click by what its position names, not by the point:

| Button | `BeAbstractPopup.context` | Example |
|---|---|---|
| ⋮ at 1090..1124 | `BePopupPositionScreenPointContext` | (2165, 41): the button's offset is in it twice, so the point is outside a window 1200 wide |
| Line separator | `BePopupPositionComponentContext` | owner `LineSeparator`, the widget's id |
| Project widget | `BePopupPositionComponentContext` | owner `21`, a number |

So the popup's place comes from the button too: under a toolbar button (`JBPopup.showUnderneathOf`), over a status
bar widget (`EditorBasedStatusBarPopup.showPopup`). Before this the status bar's popups were at the top of the window, or
under the project widget once that had been clicked.

Measured in JetBrains Client: the run selector closes on the second click; the project widget's popup does not
(deviations.md, D46).

## Addendum (2026-12-23, 17:14 IST): the Settings tab (issue 567)

The addendum of 14:20 says Settings is hidden. Now it shows, with the backend's text, the heap size field, the
tip and the two buttons. Sizes measured in JetBrains Client (263.7307.200, inspector):

| Part | Size |
|---|---|
| Panel | 25 from the tab's edges, 5 between its parts |
| Text | wraps, 17 a line: two lines at 519 wide (JetBrains Client's popup as a window), three at the popup's 450 |
| Row | 20 above, 10 below; label 125, 5, field 226 × 34 (3 of it is room for the focus ring), 5, "MiB -Xmx" |
| Tip | 11 pt, grey, 3 further in, 20 high |
| Buttons | 34 high (28 visible), 78 and 136 wide, 5 between |

**The tabs are filled when selected.** `backendControlCenterUi.tabs` is a `BeTabbedControl`. The backend sends each
tab's title, but only the first tab's content. The rest is an empty `BeGrid` until the client sets `selectedIndex`
(0 Performance, 1 Ports, 2 Output, 3 Settings). A tab has no id, only its title. So Ideate shows an empty tab only when
its title is "Settings", and sets `selectedIndex` when a tab is shown. With a backend in another language, Settings
therefore stays hidden until Ports and Output can be drawn too (issues 568, 569).

**Values.** Each key typed goes to the `BeTextBox`, a click to the `BeButton`'s `action.click`. The backend ignores a
value it can't use, without a message, as in JetBrains Client.

**Where Save writes.** The backend's `VMOptions` file, e.g. `-Xmx1600m`. With the native launcher (as the
macOS app starts from `remote-dev-server.sh`) that is the property `jb.vmOptionsFile`: by default the user's own
`idea.vmoptions` in the IDE's normal configuration folder, even when `idea.config.path` names another one and even when
the backend runs from a copy of the app. For a test backend set `IDEA_VM_OPTIONS=<scratch>/idea.vmoptions` before the
start, and check the property with `jcmd <pid> VM.system_properties` before pressing Save.

**Save and restart.** `remote-dev-server.sh` starts the backend again on the same port. In a run on the Mac it listened
again after 14 s, with a new certificate, so the old link is refused:

| Connection | What Ideate does then | Checked |
|---|---|---|
| Link | "The backend was restarted; connect to it again with its new link." The new link is known only on the host | live |
| SSH, This device | opens the project again by itself, as a click on it in the list does | test (`ReturnAfterRestartTest`) |
| Termux | asks Termux for the current link and connects | not checked |

**The phone's ⋮ menu (issue 592).** When the backend's own menu is empty it sends the row "Nothing here". Ideate drops
that row when it adds "Backend Status Details" to the menu.

## Addendum (2026-12-23, 17:20 IST): the Ports tab, what the backend builds (issue 568)

Read from `PortForwardingGatewayTab` and `ForwardedPortUiData` (intellij.platform.remoteController.backend, 263.7307.200) and
`SplitBackendBundle`; the live model is still to be dumped.

| Part | What it is |
|---|---|
| Tab | "Ports", there when `GlobalPortForwardingManager.isPortForwardingEnabled` |
| + | an action group "Add": "Forward Remote → Local", "Forward Local → Remote" |
| − | removes the selected row |
| Table | a `BeTreeGrid`, empty text "No ports forwarded"; columns Status, a prefix, Forwarded Port, an arrow, a prefix, Forwarded To, Name |
| A row | an icon for the state, "remote" or "local" before a text box with the port, the same for the other side, for a forwarded port a link to the local address |
| State | "Not assigned", "Couldn't forward port", "Port is readonly", "Forwarded"; before Apply "Port is not forwarded yet. Click “Apply” to forward." |
| Checks | "Invalid port", "Local port is already forwarded", "Remote port is already forwarded" |
| Buttons | Cancel, Apply (`BePredefinedBehaviorButton`), each with `enabled` |

The forwarding itself exists in Ideate for remote → local (`session/PortForwarding.kt`). Local → remote does not.

## Addendum (2026-12-23, 18:07 IST): the Ports tab (issue 568)

Ports shows between Performance and Settings, with the backend's table and buttons. Sizes measured in JetBrains Client
(263.7307.200, inspector):

| Part | Size |
|---|---|
| Panel | 10 from the sides, 5 from the bottom, 5 between the table and the buttons |
| Toolbar | 34 high; + and − are 26 × 24, 7 from the left and 5 from the top |
| Table | a 1 px border, rows 24 high, one selected cell; "No ports forwarded" a third of the way down |
| Columns | the state's icon 27, "Remote" and "local" with 20 on both sides, the arrow 22; the two ports and the name share the rest |
| Buttons | Cancel and Apply 78 × 34 (72 × 28 visible), 5 between |

The cell while it is edited is not measured: the client's editor closes when its window has no focus.

**A row.** An icon for the state with the backend's text as its tooltip, "Remote", the port, "→", "local", the local port,
the name. For example, after typing 18123 the backend sets the local port to 18123 too. Nothing listens until Apply:

| State | Icon | Remote port | Local port |
|---|---|---|---|
| before Apply | blue "i" | a field | a field |
| forwarded | green tick | grey, fixed | a link, e.g. `18124` |
| failed | red | as the backend sets it | the reason as a text |

**Where it listens.** The backend asks for `127.0.0.1:18124`; the tab takes port numbers only, so nobody can type a wider
address. The client listens on the address the backend asks for (`ServerSocketWrapper`), as JetBrains Client does. When the
port is taken, the backend's request allows another one (`REASSIGN_WHEN_BUSY`): 18123 was taken, the client got 51326
and the row then shows 51326. A port that may not be opened (below 1024 on Android) goes the same way; not tried on a phone.
− ends the forward and closes the port; so does the end of the connection.

**The backend forgets the + group after 30 s.** Its id is made up by the backend (`d@:252:DefaultActionGroup:…`), and
`DynamicActionsIdHolder` drops such an id 30 s later unless the client fires `AsyncActionsModel.syncRegisteredActions` with
it. Then + opened an empty menu. Ideate now fires it when the tab is filled, and again as `removed` when the tab goes. Other
places that keep such ids are issue 615.

**Not there yet.** "Forward Local → Remote" is greyed out until issue 607. Output is still hidden (issue 569).
JetBrains Client greys out Apply while a new row's port is empty, Ideate doesn't (issue 617).

Checked live against a scratch backend with a small web server on 18123: the page came back through 18124; a taken port; −;
+ after 55 s. Not checked: a click on the link (it opens the browser), a failed row, a phone.

## Addendum (2026-12-24, 12:30 IST): a port of this device for the backend (issue 607)

"Forward Local → Remote" is enabled. Example: a web server on this device's port 3000 is to be reached on the backend as
port 8080.

| Step | Who | What |
|---|---|---|
| Apply | backend | `askReverseForwardingConfirmation(3000)` (`PortForwardingManagerImpl.isForwardingConfirmed`) |
| Allow | Ideate | keeps a yes for 3000 and answers true; a no makes the row fail (`DeclinedByUsers`) |
| Forward | backend | listens on its 127.0.0.1:8080, then `ports` Add `{REVERSED, portNumber 3000}` |
| | Ideate | takes the yes, `RdPortDestinationAttached` (`SocketWrapperForPort`) |
| A program connects to 8080 | backend | `RdConnectionOpened` |
| | Ideate | connects to 127.0.0.1:3000, `RdConnectionReady`, then bytes both ways |

Read from the client's and the backend's classes (263.7307.200, decompiled):

- **The row can't show a refusal by Ideate.** For this direction the backend sets the row's state from its own listener
  (`handlePerClientTcpReversedForwarding`) and ignores `frontendPortStates`. So Ideate says itself which port it refuses
  and why, until the user closes it, and ends each connection there at once.
- **The backend asks only the controlling client**, and before each forward made through `createReversePort`.
- **Saving is off.** `rdct.portForwarding.store.reverse.enabled` (client) and `portForwarding.store.reverse.enabled`
  (backend) are false by default. Ideate never sends `allowPersistReversePorts`, so no forward comes back by itself.
- **A connection from the forward's own socket is refused**, as in JetBrains Client: with the backend on the same machine
  its listener can be the forwarded port itself.

- **The question closes the popup.** On the desktop the popup is a window of its own: it lay over the question and kept the
  keys, so Escape closed the popup and answered nothing.
- **The end of the connection ends the forwards on the backend too.** Its listeners were gone after a new connection, and no
  forward came back.
- **A second question for a port whose question is open gets a no by itself.** The open one still counts. A question for
  another port waits.

What differs from JetBrains Client is D58.

Checked live against a scratch backend with a small web server on 18200, forwarded as 18201: 5 MB down and up with the same
checksum, eight downloads at once, −, Escape and adding it again, both sides on the same port (the connection ends at once),
the end of Ideate and a new connection. The backend listens on 127.0.0.1 only. Not checked live: a port nobody listens on
and a refusal (only a misbehaving backend causes one); both have tests. Not on a phone.

## Addendum (2026-12-24, 12:55 IST): the backend checks a field when asked (issue 617)

A text box has the signal `BeTextBox.revalidate`. JetBrains Client fires it with `ValueChanged` when the field's editor opens
(`TextBoxControlJb.init` follows `enabled`, which answers at once) and after each change. It sends no text on opening, so the
guess in the issue was wrong. For a new row in Ports:

| Step | Client sends | Backend answers |
|---|---|---|
| the port's cell opens, "" | `revalidate(ValueChanged)` | "Invalid port", Apply `enabled = false` |
| 18123 typed | `text = "18123"`, `revalidate(ValueChanged)` | check passed, Apply `enabled = true` |

Backend side: `ForwardedPortUiData.validatePortString`, then `PortForwardingGatewayTab` sets the button from
`hasNoInputErrors`. Ideate never fired the signal; now a cell does when it gets the focus, and every backend text field does
on a change. A field outside a table (New File's name, the maximum heap size) doesn't fire it when it opens, which JetBrains
Client does.

Checked live against a scratch backend: Apply is greyed out for the new row, enabled after 18123 and greyed out again when the
port is cleared; the empty field is red with "Invalid port". Not checked: whether other fields of the backend look different
now that a change asks for the check.

## Addendum (2026-12-24, 13:31 IST): the Output tab (issue 569)

The tab is no console, as the issue guessed. `OutputGatewayTab.getControl` sends a `BeScrollablePanel` (vertical) with a
read-only `BeTextControlWithLanguage` ("Plain"): the last 2,500 bytes of the newest file in the backend's log folder
(`BackendLogsReader`), read again every two seconds and sent as a whole. JetBrains Client draws it in
`TextControlWithLanguageViewControl` with a `MethodSignatureComponent`. Measured with intellij-inspector:

| What | JetBrains Client | Ideate |
|---|---|---|
| Height | the editor is as high as its text (1024 for 46 rows); the panel around it scrolls | the same, the popup's own scrolling |
| Insets | 6 above and below, 8 at the sides; the border 1 wide, 3 from the edge | the same |
| Rows | JetBrains Mono 13, 22 high, wrapped; a wrapped row starts one character further right | the same (`editorTextStyle`, shared with `FullValuePopup`) |
| Background | `CARET_ROW_COLOR` of the editor scheme | the same |
| New text | the panel stays where it was scrolled | the same |

`PanelReadOnlyText` is the new node. Every tab that is still empty is now shown, whatever its title, so the list of English
titles is gone. A tab with a control Ideate can't draw disappears once the backend has filled it; no tab of a normal
IntelliJ backend does.

**The text can hold the join link**: `PanelReadOnlyText.toString` gives its length only. For a picture, put a made-up file
with a later date into the scratch backend's log folder; the real log is then never sent.

Checked live against a scratch backend with such a file: the tab, the wrapped rows, a changed log while scrolled to the end.
A log shorter than 2,500 bytes ends in zero bytes, which the backend sends. Not on a phone. An editable
`BeTextControlWithLanguage` is still not drawn; no tab has one.

## Addendum (2026-12-24, 13:54 IST): pinning, moving and resizing the popup (issue 571)

From the code of JetBrains Client (`UnattendedHostMenuLabelAction.actionPerformed`, `PopupSettingsKt`) and `AbstractPopup`:

| What | JetBrains Client | Ideate (desktop) |
|---|---|---|
| The pin | `PropertiesComponent` "gtw_bcc_isDetached", for the whole app, off at first | `ConnectionPopupState`, the same key in `connection-popup.json` |
| Unpinned | closes when it loses the focus or the main window moves | closes when it loses the focus |
| Pinned | stays open, `WindowMoveListener` on the title; Escape closes it | the same |
| Unpinned again | back under the widget (`positionForPopup`) | the same |
| Resizing | `WindowResizeListenerEx`: 8 points at the edges on macOS, else 4; a corner is twice as long; unpinned only right and bottom | the same (`WindowResizeListener.kt`) |
| Least size | 500 × 430 | the same |
| Stored size | `setDimensionServiceKey("BackendControlCenterPopup")` | the same key, cut to the screen the popup opens on |
| Stored place | written, but never used: after `popup.show(point)` comes `setLocation(point)` | not stored |

Measured with intellij-inspector: the button is 24 × 26, 12 from the right edge, 6 from the top of the 39 high title; the title's
text is in the middle of the room left of the button's panel (32 wide). Hovered and pinned have one background
(`ActionButton.pressedBackground`, `IdeaActionButtonLookBCC`). A click on the widget while the popup is pinned opens a second
window with the same bounds.

`PopupFrame` (`ui/component/PopupPlacement.kt`) carries this to the host; `FramedPopup` does the dragging in the popup's
window. What differs is D60.

Checked live against a scratch backend: pin, unpin, moving, resizing, the widget's click, the "+" menu, a restart. Moving by the
right distance, the focus and the "+" menu closing alone are checked by `FramedPopupTest` with real windows and posted events
only: posted clicks don't move the focus of an app in the background. Not checked: a real mouse, Windows, Linux, a second
screen. An unpinned popup doesn't close when another program moves or resizes the main window.

## Addendum (2026-12-24, 20:08 IST): many refused ports (issues 540, 607)

A real backend never forwards a port it didn't ask for, so this was checked with the test backend, through the real refusal in `ThinClientPortForwardingManager` and drawn at 1000x700:

| Refused ports | Balloon | Opened with the arrow | Longest frame |
|---|---|---|---|
| 40 | 98 dp high, the first ports | 203 dp, ten lines that scroll | 23 ms |
| 2000 at once | the same | the same | 39 ms |

Nothing had to change. Not seen on a phone.
