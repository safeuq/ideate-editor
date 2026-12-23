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
