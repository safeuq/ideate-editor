# The port forwarding bar of the terminal (issue 493)

A program started in the terminal opens a port on the backend's machine, e.g. `python3 -m http.server 8080`. JetBrains Client then shows a bar with that port, and one click makes it reachable on this device.

## What IntelliJ does

Sources: `plugins/terminal/frontend/src/com/intellij/terminal/frontend/view/portForwarding/` and `platform/execution-impl/src/com/intellij/execution/portsWatcher/`.

| Part | IntelliJ's class | What it does |
|---|---|---|
| Start | `installPortForwarding` | only for a shell, and only when the backend's ports aren't reachable here already (`arePortsAccessibleLocally`) |
| Find | `ProcessPortsWatcherImpl` | `ps -eo pid,ppid`, then the ports of the shell's child processes, not of the shell itself (`INCLUDE_CHILDREN`) |
| Mac | `scanMacListeningPorts` | `lsof -Pan -p <pid> -i` for each process; IPv4 lines and `*` only |
| Linux | `scanLinuxListeningPorts` | the socket numbers in `/proc/<pid>/fd`, looked up in `/proc/net/tcp` and `/proc/net/tcp6` |
| Waiting | the same | 0, 0, 2, 2, 4, 7, 14, 30, 60 s, plus 1 s after each look; from the start again when the caret goes to another line (seen at most every 300 ms) |
| State | `PortForwardingViewModel` | per tab: `NotForwarded(8080)` or `Forwarded(8080, 8080)` |
| Forward | `TerminalPortForwardingApi` (RPC) | `forwardPort`, `stopForwarding`, `persistPort`, `deletePersistedPort`, `events`; the backend makes the tunnel |
| Bar | `PortForwardingWidget` | see below |

A port that is no longer open leaves the bar, but its forwarding stays, so a restarted program is reachable again at once.

## Layout

Measured in JetBrains Client 263.7307.200 on 25 December 2026, with a remote project whose backend runs on the same machine: the bar shows there too.

| What | Value |
|---|---|
| Place | above the output (`TerminalView.setTopComponent`); issue 493 said under it |
| Border | 1 at the bottom in the separator colour of the prompt, then 5 above and below, 13 left and right |
| Text | "Your application is listening on ports:", 2 to its right |
| Ports | wrap to more lines, 8 between them, 4 between lines, sorted by the remote port |
| Port, not forwarded | a drop-down link `8080`: Forward Port, Forward Port and Open in Browser |
| Port, forwarded | `8080`, "forwarded to", a drop-down link with the port here: Stop Forwarding, Open in Browser; 4 between them |
| Link and its arrow | 1 between them, the arrow is 16 wide: `8123` is 32 + 1 + 16 wide |
| Bar with ports on one line | 36 high: 5, 4, the line of 17, 4, 5, and the separator |
| Text to the first port | 10: its own 2 and the 8 that `WrapLayout` puts before the first port |
| Popup | rows of 24, the first one selected |
| No port open | 0 high |
| The port here | 8123 on the same machine was taken, so the client listened on 51922 |

A forwarding that fails shows nothing: `ForwardPortAction` leaves the port as it was. IntelliJ remembers a port for the next start (`persistPort`) only when it was forwarded.

## What Ideate does

| Part | Ideate's class |
|---|---|
| Find, waiting | `ProcessPortsWatcher`, one for each shell tab started through IJent; its commands run through `LocalTerminalTtyConnector.helperOutput` |
| State | `TerminalPorts`: the open ports of each tab, the forwarded ones shared by all tabs, from `events` |
| Forward | `TerminalPortForwardingApiDescriptor`, called by `SearchKernel`; the tunnel itself is `PortForwarding`, unchanged |
| Bar | `TerminalPortsBar`, with `DropDownLink`, which Notifications uses too |

A click in the bar leaves the focus in the terminal. The menus start without a selected row, as all of Ideate's menus do.

Seen working on 25 December 2026 with a backend on the same Mac: two ports shown, 8123 forwarded and answering, Stop Forwarding closing it, and a stopped program's port gone after the next prompt. Not seen: a Linux backend (its `/proc` parsing has a test), a phone.

## Addendum 2026-12-25 04:43 IST: who can reach a forwarded port, and a backend that hides its ports

**Only this device.** The forwarded port listens on 127.0.0.1, `::1` or `localhost`, never on another address. If the backend asks for one, e.g. `0.0.0.0`, nothing is opened and the port is reported as failed (deviation D51, `PortForwardingTest.anAddressOthersCanReachIsRefused`).

**A port already in use here.** The backend asks with `REASSIGN_WHEN_BUSY`, so another free port is taken, as in JetBrains Client, and the bar shows it: "8123 forwarded to 53427" (`aForwardedPortCarriesBytesBothWays` has a taken port).

**Termux.** Read on a Linux backend: `ps -eo pid,ppid`, then `ls -l /proc/<pid>/fd` for the programs below the shell, then `/proc/net/tcp` and `/proc/net/tcp6`. Android doesn't let apps read the last two (since Android 10). The command says so itself (`cat /proc/net/tcp || echo refused`), so an empty answer of a cut connection isn't taken for a refusal. Ideate shows no bar, logs one line and stops looking in that tab (deviation D93). IntelliJ goes on looking, up to once a minute and after each new line, and logs a warning each time (`scanLinuxListeningPorts`). Checked with a test only (`stopsWhenTheMachineHidesItsPorts`); the check on a real Termux and Linux backend is on issue 511's list.
