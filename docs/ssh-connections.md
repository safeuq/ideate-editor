# SSH connections (plan)

Goal: an **SSH** page on the connect screen that works like JetBrains Gateway's, so Ideate can replace Gateway for
any backend reachable over SSH, including a Mac backend shown on the phone:

1. Add a host (address, port, user, how to log in).
2. Ideate lists the IntelliJ installs on that host.
3. The host appears in the SSH page with its recent projects under it, also ones opened from Gateway or another
   client. Tapping one opens it, starting the backend when it isn't running.

Status, 2026-11-17:
- **Step 1, done:** the SSH layer in `compose/.../ssh/` (`SshSession`, `SshKeys`, the `RemoteHost` interface).
- **Step 2, done:** `RemoteHost` in two implementations, `WorkerHost` and `ShellHost`, picked by `RemoteHosts`.
- **Step 3, done:** saved hosts, secrets, known hosts and the log-in methods.
- **Step 4, done:** the SSH page, the new-connection and Choose IDE dialogs, the folder browser over SSH, and
  the open-project flow.
- **Step 2:** waits for `RemoteHosts.forSession` (intellij-android, #16). The findings below come from JetBrains Gateway 2026.3
(`GW-263.7307.184`), read statically (decompiled `lib/intellij.gateway.core.jar` and `lib/intellij.gateway.ssh.jar`,
symbol and string tables of the Go worker in `lib/remote-dev-workers/`), from Gateway's log and settings, and from
the files on the phone and the Mac. **Seen** = read in code, binaries, logs or files. **Inferred** = reasoned
from names or behaviour.

## What Gateway does

### Saved connections

| File (in `~/Library/Application Support/JetBrains/JetBrainsGateway2026.3/options/`) | Holds | Example |
|---|---|---|
| `sshConfigs.xml` | one `sshConfig` per host: id, host, port, username, `authType`, `useOpenSSHConfig` | `host="192.168.0.107" port="8022" username="safeuq" authType="OPEN_SSH" id="586e63d9-…"` |
| `sshRecentConnectionsHost.xml` | the config ids shown in the SSH page | `586e63d9-…` |
| `sshRecentConnections.v2.xml` | per config id: projects with path, product code, IDE path and build, date | `projectPath=…/Xflow/xtool`, `pathToIde=…/intellij/idea-IU-263.7307.200`, `date=1794893545672` |

The last file is only a cache, shown as placeholder rows until the host answers. On every refresh Gateway
replaces a config's list with what the host reports (`LocalRecentConnectionsManager.replaceAll`). Nothing is
merged across configs. **Seen.**

### New connection dialog

- **Fields:** host, port (default 22), user, and an optional private key file.
- **Log-in methods** (`AuthType`): `OPEN_SSH`, `KEY_PAIR` and `PASSWORD`.
  - `OPEN_SSH` uses `~/.ssh/config` and the agent. It's the default for new configs.
  - `KEY_PAIR` is an OpenSSH or PuTTY key file.
  - `PASSWORD`: the password and any key passphrase are asked in a dialog that can save them permanently or until
    restart.
- **Connection check:** 5 s timeout (`gateway.ssh.connection.check.timeout`).
- **Host keys:** an OpenSSH-like `known_hosts` check with the modes YES, NO, ASK and ACCEPT_NEW. It asks before
  accepting an unknown or changed key.
- **SSH library:** SSHJ. The log shows `SSH-2.0-IntelliJ__Gateway_GW-263.7307.184__SSHJ_0.38.1_SNAPSHOT`.

**Seen.**

### Commands on the host: Gateway's worker

Gateway uploads its own Go program, `remote-dev-worker`, to each host and runs everything through it:
- **Upload:** SFTP to `<RemoteDev>/remote-dev-worker/remote-dev-worker_<sha256>`, then `chmod 755`, then the
  upload is checked with `get-sha256`.
- **How it's called:** `<$SHELL> -lc "echo REMOTE_EXEC_OUTPUT_MARKER_ && <worker> --name=value …"`. Output
  before the marker line (motd and rc-file noise) is dropped.
- **Replies:** one JSON line, for example `{"type":"multi","data":["{…}", …]}` or `{"type":"single","data":"…"}`.
  An error comes back as `{"type":"error","errorCode":"…","data":"…"}`.

**Seen.** The commands that matter here:

| Command | Arguments | Answer |
|---|---|---|
| `installed-ides` | none | `multi` of `{idePath, linkPath, productInfo}`; `productInfo` is the text of `product-info.json` |
| `recent-projects-data` | none | `single`: `{rawStatuses:[…], alivePids:[…], installedIdes:[…]}`; each status is an `UnattendedHostStatus` |
| `active-projects` | none | `multi` of the running backends' statuses |
| `host-status` | `--ide-path --project-path` | `single`: the backend's `UnattendedHostStatus`, or exit 14 while it starts |
| `host-launch` | `--ide-path --project-path --stdout-file --stderr-file` | starts the backend detached |
| `list-files` | `--root --max-depth [--dirs-only=true]` | `multi` of `{path, isDir}`; the folder browser |
| `remove-recent-project` | `--project-path --product-code` | deletes the host's recent entry ("recent status file and recents.json") |

The worker has one build per OS and CPU (`linux-arm64`, `darwin-arm64`, …). The phone already has
`~/.cache/JetBrains/RemoteDev/remote-dev-worker/remote-dev-worker_37fb36…`, the `linux-arm64` one, uploaded by
Gateway on 2026-11-16.

### Where the data lives on the host

All of it is under the RemoteDev cache folder. **Seen** on the phone and the Mac:

| Host | RemoteDev folder |
|---|---|
| Linux, Termux | `${XDG_CACHE_HOME:-~/.cache}/JetBrains/RemoteDev` (phone: `/data/data/com.termux/files/home/.cache/JetBrains/RemoteDev`) |
| macOS | `~/Library/Caches/JetBrains/RemoteDev` |

| Sub-folder | What | Example |
|---|---|---|
| `dist/` | IDEs Gateway downloaded | empty on the phone and the Mac |
| `userProvidedDist/` | symlinks to IDEs registered with `remote-dev-server.sh registerBackendLocationForGateway` | phone: `_data_data_com.termux_files_home_intellij_idea-IU-263.7307.200 -> …/intellij/idea-IU-263.7307.200`; Mac: `_Users_safeuq_Applications_IntelliJ IDEA.app_Contents -> /Users/safeuq/Applications/IntelliJ IDEA.app/Contents` |
| `active/<pid>` | a running backend's status, written by the backend | `joinLink`, `idePath`, `projects[]` |
| `recent/<pid>`, `recent/<pid>_<hash>` | status snapshots of every project a backend served; the source of "recent projects" | phone: `32232_-1431083394` for `…/Xflow/xtool` |

A status (`UnattendedHostStatus`) has `appPid`, `appVersion`, `idePath`, `joinLink` and `projects[]`. Each project
has `projectPath`, `dateLastOpened` (epoch ms), `joinLink` and `controllerConnected`.

The backend writes these files, not Gateway. So the recent list is the same from every client, which is why a new
Gateway connection to the phone immediately listed "smoke" with the date from the old connection.

### Opening a project

1. **OS and CPU:** `uname -sm`. Gateway allows only Linux by default; macOS and Windows hosts are behind registry
   flags that are off by default.
2. **Is a backend running?** `host-status`. A good status is `unattendedMode` and not `backendUnresponsive`, with
   a join link.
3. **If not, start one:** `host-launch`, then poll `host-status` once a second. On a timeout, show the reason from
   stderr between `###FailureReason###` and `###FailureReasonEnd###`.
   A running backend that doesn't have the project open yet counts as "not running" for that project: the launch
   hands the project to the running backend (the launcher exits 0 at once), and the poll waits until the project
   is in `projects[]`. Ideate did that from 2026-11-19; before, it connected to the running backend and showed its
   first project ([`split-protocol.md`](split-protocol.md), "One backend, several projects, one connection").
4. **The join link** comes from that status.
5. **Port forwarding:** Gateway listens on `127.0.0.1` at the backend's port if that's free (5990), else on a
   random port (57085 on 2026-11-17). Every accepted client connection opens a new SSH tunnel to the backend's
   port. The link the client gets is the same link with the local port: `tcp://127.0.0.1:57085#jt=…&p=IU&fp=…`.
6. **Restarts:** a monitor watches the backend's pid. When the backend restarts, it reads `host-status` again and
   points the forward at the new port.

The worker builds the exact command line for starting the backend; it can't be read statically. Gateway's older
shell path runs `nohup <ide>/bin/remote-dev-server.sh run <project> >> stdout.log 2>> stderr.log`.

### Refreshing

While the SSH page is open, Gateway asks each host for `recent-projects-data` and `active-projects`. It does this
every 10 s for reachable hosts and every 30 s for unreachable ones.

## Decisions (the user, 2026-11-17)

| Question | Answer |
|---|---|
| Log-in methods | all four: a key Ideate generates; password; an imported private key file; `~/.ssh/config` and the agent (the desktop's own, or Termux's `~/.ssh` on Android, without the agent) |
| Host systems | Linux, Termux and macOS (Windows later) |
| Commands on the host | Gateway's worker when it is already on the host, else Ideate's own shell commands. We don't ship JetBrains' worker in the app: it's their proprietary binary |
| Projects not in the recent list | a folder browser, like Gateway's |

## Design

**Library:** SSHJ, the library Gateway uses. It's pure Java and builds on BouncyCastle, which `:compose` already
has (`bcpkix-jdk18on 1.82`). A spike checks it on Android first (step 1): BouncyCastle as provider, Ed25519, and
the APK size.

**Code** in `:compose`, package `io.github.safeuq.ideate.client.ssh`. The platform parts come in through interfaces, like
`Termux` and `StoredText` today:

| Piece | What |
|---|---|
| `SshHostEntry` + storage | saved hosts as JSON in `StoredText`: id, host, port, user, log-in method, key reference |
| `SshConnector` | SSHJ session: log-in, host-key check, exec, SFTP, local port forward |
| `KeyStore` (platform) | Android: the generated or imported key in app-private storage, encrypted with an Android Keystore key. Desktop: `~/.ideate/`, plus `~/.ssh` and the agent. Android: Termux's `~/.ssh`, read through Termux |
| `KnownHosts` | the app's own known-hosts file. Unknown key: ask, showing the MD5 fingerprint as Gateway does (see "Host key question as Gateway shows it"). Changed key: refuse with a warning. On the desktop, `~/.ssh/known_hosts` is also read |
| `RemoteHost` | the host commands below, in two implementations |
| `WorkerHost` | used when `<RemoteDev>/remote-dev-worker/remote-dev-worker_*` exists, is executable and passes `worker-check`. Calls `installed-ides`, `recent-projects-data`, `host-status`, `host-launch`, `list-files` in Gateway's way (login shell, marker line, JSON lines) |
| `ShellHost` | POSIX `sh` over SSH, for the same answers (next table) |
| `SshForward` | Gateway's forwarder: a persistent listener on `127.0.0.1` (backend port, else random), one SSH tunnel per accepted connection, re-pointed when the backend restarts |

`ShellHost` commands:

| `RemoteHost` call | Shell command | Answer |
|---|---|---|
| `os()` | `uname -sm` | `Linux aarch64` → Linux/ARM_64 |
| `remoteDevDir()` | Linux: `echo "${XDG_CACHE_HOME:-$HOME/.cache}/JetBrains/RemoteDev"`; macOS: `$HOME/Library/Caches/JetBrains/RemoteDev` | path |
| `installedIdes()` | for each entry of `dist/*` and `userProvidedDist/*`: resolve the symlink, read `product-info.json` (`<ide>/product-info.json`, or `<app>/Contents/Resources/product-info.json` on macOS), keep it if `bin/remote-dev-server.sh` exists | `buildNumber`, `productCode`, `version`, IDE path |
| `recentProjects()` | `cat` every file in `recent/` and `active/`; `kill -0 <pid>` for the active ones | statuses; like Gateway, only statuses with one project are kept, dated by `dateLastOpened` |
| `status(ide, project)` | `<ide>/bin/remote-dev-server.sh status <project>` (prints `STATUS:` and JSON; about 1.4 s on the phone) | `UnattendedHostStatus` |
| `launch(ide, project)` | `nohup <ide>/bin/remote-dev-server.sh run <project> >> <logs>/stdout.log 2>> <logs>/stderr.log &`, then `status` once a second | join link |
| `listFolders(path)` | the folder script `Termux.LIST_FOLDERS` already uses, run over SSH | sub-folders, with flags for project and has-folders |
| `removeRecent(project)` | delete that project's `recent/` files | none |

Termux on the phone already works this way: its `remote-dev-server.sh` is the `intellij-backend` wrapper, which
sets `IDEA_JDK` and the other variables.

**UI:** a third sidebar entry, **SSH**, between "This phone/computer" and "Link", using Gateway's `ssh.svg`. The
phone page gets a device icon instead.

| Part | Like Gateway |
|---|---|
| Header | "SSH Connections" with a **New Connection** button |
| Host groups | `user@host:port` with refresh and ⋮ (edit, remove), and its recent projects underneath: path, **Running** with a stop square, or **Last active** |
| New connection | host, port 22, user, log-in method (generated key with copy-public-key, password, key file, `~/.ssh`), **Check connection and continue**, then the host-key prompt, then the IDEs found |
| Open a project | pick the IDE (if more than one), then the folder browser, then Gateway's start popup ("Starting the remote IDE backend", Cancel) |
| Refresh | 10 s while the page shows, 30 s for unreachable hosts |

**History:** a new `ConnectionKind.SSH`. An entry stores the host id, IDE path, project path, the link and the
client identity. A tap resumes with the saved identity, and when that's refused it asks the host for a fresh link,
the way Termux entries do now.

## Step 1: the SSH layer (done)

`SshSession` (SSHJ 0.41.2) opens a connection with a password or an OpenSSH private key. It asks a
`HostKeyCheck` about every host key, giving the type and OpenSSH's SHA-256 fingerprint. It runs commands
directly, or through the login shell with Gateway's marker line, and forwards a local port Gateway's way.
`SshKeys.generateEd25519` makes the key pair Ideate offers: the OpenSSH private key and an `authorized_keys`
line.

Checked on 2026-11-17 against a Linux test host, `lscr.io/linuxserver/openssh-server` in Docker on the Mac:

| Check | Desktop (`SshSessionTest`) | Android (emulator, Pixel 3a API 34) |
|---|---|---|
| Password log-in, `uname -sm` in the login shell | `Linux aarch64` | `Linux aarch64` |
| Login-shell output after the marker, quoting | `echo one; echo 'it'\''s'` gives `one`, `it's` | |
| Existing key file log-in | ok | |
| Log-in with a key Ideate generated, after adding it to `authorized_keys` | ok | ok |
| Forward to the host's loopback (its own SSH port) | banner `SSH-2.0-OpenSSH_10.3` | local 2222, same banner |
| Host key fingerprint | | `SHA256:sXrwbXg8SMoVJG1Nyj3CNK+CqAeD5MnUk8KYDOq33dY`, the same as `ssh-keyscan … \| ssh-keygen -lf -` |

Found on the way:
- **BouncyCastle on Android.** SSHJ asks the JCA for provider "BC". Android ships a cut-down provider under that
  name, so `SshSession` swaps in the full BouncyCastle. It's added last, so lookups by algorithm (the TLS
  connection's) still find the platform's providers first. `ClientCertificate` keeps its own instance.
  BouncyCastle moves from 1.82 to 1.84, the version SSHJ 0.41.2 is built against.
- **The forward's local port.** Java's `ServerSocket` sets `SO_REUSEADDR`. On macOS that lets the bind succeed
  on a port another program already listens on: our 127.0.0.1:2222 shadowed Docker's 2222. With reuse off, a
  busy port fails the bind and the forward takes a free one, as Gateway's does.
- **Forwarding needs the server's permission.** The linuxserver image ships with `AllowTcpForwarding no`; the
  test host sets it to `yes`. Termux's sshd allows forwarding, since Gateway uses it there. A refused tunnel
  closes the local connection at once, so `SshSession` users must report that clearly.
- **APK size:** +0.9 MB (46.9 to 47.9 MB) for SSHJ, `bcprov` and SLF4J.

Running the integration test (skipped unless the variables are set):

```sh
IDEATE_SSH_TEST_HOST=127.0.0.1 IDEATE_SSH_TEST_PORT=2222 IDEATE_SSH_TEST_USER=dev \
  IDEATE_SSH_TEST_PASSWORD=<password> IDEATE_SSH_TEST_KEY=<path to id_ed25519> ./gradlew :compose:jvmTest --tests '*SshSessionTest*'
```

## Step 2: commands on the host (done)

`RemoteHosts.forSession(session)` gives the `RemoteHost` for one connected host, usable for the session's life.
It looks in `<RemoteDev>/remote-dev-worker/` (newest first, `ls -t`) for a worker that is executable and passes
`worker-check`, and uses `WorkerHost` with it, else `ShellHost`. Both run every command through
`SshSession.execInLoginShell`. They read the same files, so they give the same answers. The integration test
checks that on the phone.

| Call | `WorkerHost` | `ShellHost` |
|---|---|---|
| `os()` | through the shell: `uname -sm` | `uname -sm` |
| `remoteDevDir()` | through the shell | Linux `${XDG_CACHE_HOME:-$HOME/.cache}/JetBrains/RemoteDev`, macOS `$HOME/Library/Caches/JetBrains/RemoteDev` |
| `installedIdes()` | `installed-ides` | `ShellHost.INSTALLED_IDES`: each `dist/*` and `userProvidedDist/*`, resolved with `pwd -P`, that has `bin/remote-dev-server.sh`; `product-info.json` from the IDE folder or `Resources/` (macOS) |
| `recentProjects()` | `recent-projects-data` (`rawStatuses`, `alivePids`) plus `active-projects` | `ShellHost.RECENT_STATUSES`: every file in `recent/` and `active/`, alive when `kill -0` reaches the pid in its name |
| `status()` | `host-status`; exit 14 (starting) gives null | `<ide>/bin/remote-dev-server.sh status <project>`, the JSON after `STATUS:` |
| `launch()` | `get-logs-dir`, then `host-launch` with `<logs>/stdout.log` and `stderr.log` | `mkdir -p <logs> && nohup <ide>/bin/remote-dev-server.sh run <project> >> <logs>/stdout.log 2>> <logs>/stderr.log < /dev/null &` |
| `listFolders()` | through the shell (the worker's `list-files` has no project or has-folders flags) | `Termux.LIST_FOLDERS` |
| `removeRecent()` | `remove-recent-project` | removes the `recent/` files whose one project is that path and whose `appVersion` starts with the product code |

**One login shell per refresh (2026-11-17).** Every `execInLoginShell` starts the user's login shell, which costs
0.3 to 2 s on the phone (zsh with oh-my-zsh). The SSH page's first load took about 20 s. So:
- `RemoteHosts.forSession` runs one probe script (`RemoteHosts.PROBE`). It prints `uname -sm`, the RemoteDev
  folder, `$HOME` and the newest worker that passes `worker-check`. Before, that was 4 login shells: `ls`,
  `worker-check`, `uname` and the folder. `RemoteHost.home()` gives the probe's `$HOME`, so the page no longer
  asks for it separately.
- `RemoteHost.projectsAndIdes()` gives recent projects and IDEs in one call. `WorkerHost` uses a single
  `recent-projects-data`, which already holds `rawStatuses`, `alivePids` and `installedIdes`. It leaves out
  `active-projects`: a running backend writes its `recent/` file when it opens the project, and `alivePids`
  marks it running. `ShellHost` runs `INSTALLED_IDES` and `RECENT_STATUSES` as one script.
- Skipping `worker-check` when the same worker already passed isn't needed. It now runs inside the probe's one
  login shell, and the worker itself starts in milliseconds.

| | Login shells before | After |
|---|---|---|
| Connect (`forSession`) | 4 | 1 |
| Refresh (SSH page, every 10 s) | 3 with the worker (`recent-projects-data`, `active-projects`, `installed-ides`), 2 with the shell | 1 |
| New connection's `$HOME` | 1 | 0 (from the probe) |

Measured on the phone from the desktop (`RemoteHostSshTest`, `WorkerHost`, 2026-11-17, three runs each):

| | Before (home network) | After (Mac on the phone's hotspot) |
|---|---|---|
| One login shell (`true`) | 328 to 425 ms | 258 to 290 ms |
| Connect (`forSession`) | 2351 to 3417 ms | 333 to 428 ms |
| Refresh | `recentProjects` + `installedIdes`: 1107 to 1246 ms | `projectsAndIdes`: 279 to 440 ms (the old pair in the same runs: 948 to 1043 ms) |

The networks differ, but a login shell costs about the same on both. Connecting is now about one login shell
instead of three seconds, and a refresh about a third of what it was. Against the Linux container (a fast local
shell), `forSession` took 11 to 30 ms, about one login shell (7 to 26 ms).

Shared rules (`HostData`):
- **Recent projects:** Gateway's `fromStatus`. Only statuses with exactly one project, dated by `dateLastOpened`;
  dropped without it. A project several backends served is listed once, with the newest date, running when any
  of their pids is alive. Newest first.
- **IDEs:** product codes outside Gateway's list are dropped. The name comes from the product code (`IU` →
  "IntelliJ IDEA"), because the worker's `installed-ides` sends a shortened `product-info` without `name`. The
  integration test found that difference.
- **Logs folder:** Gateway's `get-logs-dir`: `<cache>/JetBrains/RemoteDev-<code>/<project path, '/' as '_'>/log`.
  Example: `/data/data/com.termux/files/home/.cache/JetBrains/RemoteDev-IU/_data_data_com.termux_files_home_intellij_smoke/log`.
  It is the RemoteDev folder's path with `-<code>` added. The worker answers it in plain text, not JSON.
- **Ready:** `HostStatus.isReady` is `unattendedMode`, not `backendUnresponsive`, and a link or projects. With no
  backend running, `host-status` and `status` still answer: it's the status command's own process, with
  `unattendedMode: false` and no link, so it isn't ready.
- **Errors:** a worker `error` reply, a missing reply, or a shell command's non-zero exit throw
  `RemoteHostException` with the message.

What the phone's worker (`remote-dev-worker_37fb36…`, linux-arm64) showed on 2026-11-17:

| Command | Seen |
|---|---|
| `worker-check` | `HELLO_STDOUT` and `{"type":"error","errorCode":"CommandError","data":"ERROR_TEST Nothing to worry about"}` on stdout, `HELLO_STDERR` on stderr, **exit 1**. `WorkerHost.passesCheck` looks at the output only |
| a missing flag | a Go `panic: Flag 'product-code' not found.` on stderr, no JSON |
| `get-logs-dir` | needs `--product-code` and `--project-path` |
| `get-common-logs-dir` | needs `--ide-path`; gives `~/.cache/JetBrains/IntelliJIdea2026.3/log` |
| `list-files --root=/nonexistent` | `{"type":"error","errorCode":"CommandError","data":"open /nonexistent: no such file or directory"}`, exit 0 |
| `recent-projects-data` | 3 files in `recent/`, 2 `rawStatuses`: the file without projects (`30916`) is left out |
| `--help` | the command list (exists, pid-alive, host-status, host-launch, list-files, get-logs-dir, worker-check, …) and an `UnknownCommand` error |

Tests:

| Test | What | Result, 2026-11-17 |
|---|---|---|
| `RemoteHostTest` (9) | parsing with replies shaped like the phone's; `RemoteHosts` picks the worker and calls it Gateway's way; falls back to the shell; status null on exit 14 | pass |
| `ShellHostTest` (3) | the real scripts with the Mac's `/bin/sh` in a temporary `HOME`: IDEs through a `userProvidedDist` link, recent and active files, `removeRecent`, `status` and `launch` with a fake `remote-dev-server.sh`, folders | pass |
| `RemoteHostSshTest` (read only, skipped without `IDEATE_SSH_TEST_HOST`) | `RemoteHosts.forSession` against a real host; `WorkerHost` and `ShellHost` must agree; folders; `status` of the newest recent project | phone (Termux): `WorkerHost`, one IDE (`idea-IU-263.7307.200`), two recent projects (xtool, smoke), not ready (nothing ran). Linux container: `ShellHost`, no IDEs, no recents |
| macOS, by hand | `ShellHost.INSTALLED_IDES` with `sh` on the Mac's RemoteDev folder | `/Users/safeuq/Applications/IntelliJ IDEA.app/Contents` through `userProvidedDist/_Users_safeuq_Applications_IntelliJ IDEA.app_Contents`, `product-info.json` from `Contents/Resources` |

Not tested yet:
- `launch` on a real host. The phone needs the user's go; the Mac needs Remote Login.
- `status` and `launch` on the Mac over SSH. A plain `remote-dev-server.sh` there hands its command to the
  user's running desktop IntelliJ (see `split-protocol.md`, "Running a backend on the Mac for client work"). So a
  Mac host may need its own config folders, or no desktop IntelliJ running. Check this when Remote Login is on.

## Step 3: hosts, secrets, known hosts, log-in (done)

| Piece | What it does | Example |
|---|---|---|
| `SshHosts`, `SshHostEntry` | the SSH page's hosts, as JSON in `StoredText` | `{"id":"586e…","host":"192.168.0.107","port":8022,"user":"u0_a404","method":"GENERATED_KEY"}`, shown as `u0_a404@192.168.0.107:8022` (Gateway's `user@host`, `:port` unless 22) |
| `LoginMethod` | `GENERATED_KEY`, `KEY_FILE`, `PASSWORD`, `OPEN_SSH` | |
| `SecretStore` | keys and passwords, encrypted | Android: `AndroidSecretStore`, AES-GCM under an Android Keystore key, values in the `ssh-secrets` preferences. Desktop: `FileSecretStore`, files in `~/.ideate/secrets/` readable by the user only |
| `IdeateKey` | one Ed25519 key for the app, made on first use | public line `ssh-ed25519 AAAA… Ideate on Pixel 3a` for the user to add to `~/.ssh/authorized_keys` |
| `KnownHosts` | OpenSSH `known_hosts` lines in `StoredText`, checked with SSHJ's parser. `KNOWN` passes; `UNKNOWN` asks the user with the fingerprint; `CHANGED` is refused unless the user accepts it (`forget`, then `trust`) | `[192.168.0.107]:8022 ssh-ed25519 AAAA…`. On the desktop `~/.ssh/known_hosts` also counts, read only |
| `SshLogins.resolve` | a saved host into host, port, user and the methods to try. A missing password or key raises `MissingSecret`, so the UI asks and calls again | |
| OPEN_SSH | `~/.ssh/config` (`Host` patterns with `*`, `?`, `!`; `HostName`, `Port`, `User`, `IdentityFile`; first value wins), then the agent (`SSH_AUTH_SOCK`, SSHJ's `AgentProxy`), then the identity files, by default `~/.ssh/id_ed25519`, `id_ecdsa`, `id_rsa`. A port typed for the host wins, like `ssh -p`. Keys that can't be read (encrypted, unknown format) are skipped, as OpenSSH does | `Host phone` with `HostName 192.168.0.107`, `Port 8022` gives `192.168.0.107:8022` |

`HostKeyCheck` now gets the `PublicKey`, so the page can save the key it trusts. `SshSession.keyType` and
`fingerprint` give what to show.

Not supported in `~/.ssh/config`: `Match` blocks (skipped), `Include`, and `%` tokens other than `%h` in
`HostName`.

Tests: `SshSetupTest` (6 tests, unit) covers the config, known hosts, saved hosts and log-in. `SshSessionTest`
(3 tests, against the Docker test host) now goes through `KnownHosts`: the first connection is `UNKNOWN` and gets
trusted, the second is `KNOWN`.

## Step 4: the SSH page (done)

The SSH page copies Gateway 2026.3's, captured from the user's Gateway window on 2026-11-17 (read only). The
texts are Gateway's own, from `messages/GatewayBundle.properties` in `intellij.gateway.core.jar`; the host-key
questions come from IntelliJ's `messages/SshBundle.properties`.

| Part | Gateway | Ideate |
|---|---|---|
| Sidebar | Connections: SSH (`expui/nodes/ssh.svg`), then Link | This phone (an inlined phone outline; IntelliJ has no phone icon) or This computer (`expui/nodes/desktop.svg`), SSH, Link. Portrait: three bottom tabs |
| Header | "Recent SSH Projects", **New Project** split button | the same, without the drop-down |
| Host group | `user@host` (`:port` unless 22), then at the right: red "Host unreachable" (Label.errorForeground, Red7 `#DB5C5C`) or "Connecting…" / "Getting projects…" / "Authenticate…"; Reconnect when unreachable, Open SSH Terminal, Open Project (+), the gear menu | the same, without Open SSH Terminal; the gear menu (also on right click or long press of the host line) has Reconnect, Open Project, Remove Host |
| Unreachable host | paths in disabledText (Gray6 `#5A5D63`), no status, no ⋮ | the same |
| Project rows | link-blue path shortened in the middle, "Last active: 52 minutes ago", ⋮ with "Remove from Recent Projects" | the same (`TextOverflow.MiddleEllipsis`) |
| No hosts | "SSH Connection", "Work with a project on a machine reachable using SSH", New Connection | the description and New Connection |
| A host without projects | "Projects will appear after the first connection…" | the same |
| Refresh | every 10 s, unreachable hosts every 30 s | the same, while the page shows |

Dialogs, drawn like IntelliJ's (the folder chooser's frame: 475 dp wide, 32 dp title):

| Dialog | Gateway | Ideate |
|---|---|---|
| Connect to SSH | Username, Host, Port (22), "Specify private key", **Check Connection and Continue** | the same fields, then the log-in method: Ideate key (its public line and **Copy Public Key**), Specify private key (paste the key and its passphrase), Password (with Save password), and "OpenSSH config and authentication agent" on the desktop, "Termux's ~/.ssh" on Android. The host is saved only once it logs in |
| Host key, unknown | "The authenticity of host '{0}' cannot be established. {1} key fingerprint is {2}. Are you sure you want to continue connecting?" | Gateway's dialog: "Connecting To Remote Host", OK / Cancel, Cancel focused (see "Host key question as Gateway shows it") |
| Host key, changed | "Warning: remote host identification has changed! …" | the same; accepting replaces Ideate's entry |
| Choose IDE and Project | "IDE version:" (installed ones marked "installed"), "Project directory:" with a browse button, **Start IDE and Connect** | the installed IDEs only (no downloads), the path (`~` allowed), **…** opens the folder browser |
| Choose Remote Project | the remote file browser from `/` | the shared FolderChooser with `root` `/` (or Termux's files folder when `$HOME` is in Termux) and Home = the host's `$HOME` |
| Authentication | "Authenticating to:", "Password:" or "Key passphrase for the file:", **Authenticate** | the same |
| Progress | "Checking for already running IDE Backend", "Starting the remote IDE Backend", "Waiting for the IDE Backend to start", "Performing the SSH port forwarding" | the same titles in the start popup, with Cancel |

Opening a project (`SshController.openProject`):
1. `status`.
2. If it isn't ready, `launch`, then `status` every second, for up to 3 minutes. Each time the backend isn't ready
   yet, `launchFailure` reads the launch's logs and stops the wait if the launch has ended (below).
3. Take the join link.
4. Forward its port (`SshSession.forward`).
5. Rewrite the link to `tcp://127.0.0.1:<local port>#<same fragment>`.
6. Connect with `ConnectionKind.SSH`.

### A launch that ends early (2026-11-18)

Opening `xtool` over SSH to this Mac (`localhost`) sat at "Waiting for the IDE Backend to start" until the
3-minute limit. IntelliJ IDEA was open on the Mac. `remote-dev-server.sh` with the default paths uses the desktop
IDE's own settings folder (`IntelliJIdea2026.3`), and IntelliJ allows one process per settings folder, so the
launcher hands its command to the open IDE. The open IDE's `idea.log`:

```
11:27:38  External command line: remoteDevStatus /Users/safeuq/Files/Projects/XFlow/xtool
          UnattendedHostStatusStarter - {"backendUnresponsive":false,"modalDialogIsOpened":false}
11:27:39  External command line: remoteDevHost /Users/safeuq/Files/Projects/XFlow/xtool
          Processing command with ...UnattendedHostUnavailableStarter
```

| Command | Expected | What happened |
|---|---|---|
| `run xtool` | a backend process that runs until it's stopped | the launch log says `The command 'remoteDevHost' requires Remote Development backend`; the launcher exits 1 after about 2 s |
| `status xtool` | `STATUS:` with a `joinLink` once ready | the open IDE answers `{"backendUnresponsive":false,"modalDialogIsOpened":false}`, no link, every time |

So `ShellHost.launch` now records how the launch ends. It writes `@@IDEATE_LAUNCH@@` to `stdout.log` and
`stderr.log` (they're appended to across launches), runs the launcher under `sh -c '… run "$0"; echo
"@@IDEATE_EXIT@@ $?"'`, and returns the log folder. The launcher runs as long as the backend does (on Termux too:
`intellij-backend internal-run` waits for it), so an exit line means the backend is gone.
`RemoteHost.launchFailure(logs)` reads the last 200 lines of both logs after the newest start line:

| Log after the start line | Result | Message |
|---|---|---|
| nothing yet, or the backend's banner | null: keep waiting | |
| `… requires Remote Development backend` | `settingsInUse` | "IntelliJ IDEA is already open there with the same settings, so it can't start a backend. Quit it, then open the project again." |
| `@@IDEATE_EXIT@@ 1` and other output | the exit code and the last 5 lines | "The IDE Backend stopped before it was ready (exit code 1): <lines>" |

`WorkerHost` (Gateway's worker starts the backend) writes the start lines too, but the worker writes no exit line,
so there only the settings message is recognised.

The launch command groups the background job, `… && { nohup sh -c … & }`: with a plain trailing `&` the shell
puts the whole `&&` list in the background, and that subshell keeps the command's output open until the backend
exits (found by `ShellHostTest`: `launch` took the fake backend's full 3 s).

SSH connections are not saved in history: the SSH page lists the host's projects itself, and a forwarded port
is gone after a restart.

Storage: on the desktop, `~/.ideate/ssh-hosts.json`, `~/.ideate/known_hosts` and `~/.ideate/secrets/`. On
Android, the `ssh` preferences (`hosts`, `known_hosts`) and the Keystore-encrypted `ssh-secrets`. The key's
comment is the device: `Ideate on Pixel 3a` (Android `Build.MODEL`), or the computer's host name.

Checked on 2026-11-17:
- **Desktop, against the Docker test host:**
  - with a saved password host, IntelliJ's unknown-host question showed the right fingerprint;
  - Continue saved `[127.0.0.1]:2222 ssh-ed25519 …` to `~/.ideate/known_hosts`, and the host became ready;
  - the Choose IDE dialog said no IDE is installed;
  - the folder browser listed `/` and revealed `$HOME` (`/config`);
  - Connect to SSH showed the generated key.
- **Emulator:** three bottom tabs; Connect to SSH without the OpenSSH option; the same public key on both
  openings, so the Keystore encryption round-trips.

- **Desktop, against the phone with the real `RemoteHosts` (92d71ae), read only:**
  - an OPEN_SSH host `safeuq@192.168.0.107:8022` logged in with the Mac's `~/.ssh` key, without a question,
    because `~/.ssh/known_hosts` already has the phone;
  - it listed the same two projects as Gateway: "…/Xflow/xtool, Last active: 23 minutes ago" and
    "…/intellij/smoke, Last active: Yesterday 1:02 pm";
  - the first load took about 20 s: finding and checking the worker plus three worker calls, each a phone login
    shell.

"Last active" follows IntelliJ's `DateFormatUtil.formatPrettyDateTime`, as Gateway does (UtilBundle):
- within an hour: "Moments ago", "A minute ago", "52 minutes ago", "1 hour ago";
- then "Today" or "Yesterday" and the time in the locale's short format;
- else the short date and time.

The JDK puts a narrow no-break space (U+202F) before am/pm (`LastActiveTest`).

Not checked yet: opening a project end to end. It needs `RemoteHosts` (step 2) and a host with an IDE.

## Steps

| # | Step | Who | Depends on |
|---|---|---|---|
| 1 | Spike: SSHJ on Android and desktop; key and password log-in; exec; local forward; APK size. **Done**. Agent log-in moves to step 3 | intellij-android-ui | |
| 2 | `RemoteHost` with `ShellHost` and `WorkerHost`, tested against the Mac, Termux on the phone and a Linux container. **Done** (launch and the Mac over SSH still untested, see step 2) | intellij-android | 1 (interface first, so 2 and 3 can run in parallel) |
| 3 | Saved hosts, `SecretStore` (Android Keystore, desktop), `KnownHosts`, log-in methods. **Done** | intellij-android-ui | 1 |
| 4 | SSH page, new-connection dialog, host groups, refresh. **Done** (open project not yet run end to end) | intellij-android-ui | 2, 3 |
| 5 | Open project: IDE pick, folder browser over SSH, start, forward, history entry, reconnect after a backend restart | split between the sessions | 4 |
| 6 | Docs (this file becomes the description), emulator and phone tests, Mac backend from the phone | both | 5 |

Test hosts:
- **The Mac:** needs **Remote Login** switched on (System Settings → General → Sharing). That's the user's setting.
- **Termux on the phone:** SSH on 8022. Its address changes with the network: 192.168.0.107 on the home Wi-Fi, 172.22.26.84 when the Mac is on the phone's hotspot (2026-11-17).
- **A Linux container:** sshd in Docker on the Mac.

## Step 5: opening a project end to end (done, 2026-11-17)

Tested from Ideate desktop against this Mac over its own sshd (Remote Login), `safeuq@127.0.0.1:22`, logging in
with Ideate's generated key (added to `~/.ssh/authorized_keys`). The flow, as Gateway's:

| Step | What happened |
|---|---|
| Connect to SSH | Ideate key `ssh-ed25519 AAAAC3…aCrpG Ideate on Safeuqs-MacBook-Pro-M5`; host key question for `SHA256:1cqIIjvMAkHA74RCulfxLHBTSoesotqO3/xCQus8u4E` (the Mac's `/etc/ssh/ssh_host_ed25519_key.pub`), Continue |
| Probe | macOS, RemoteDev folder `~/Library/Caches/JetBrains/RemoteDev`, two IDEs from `userProvidedDist/`, recent projects from `recent/` |
| Start IDE and Connect | `remote-dev-server.sh run <project>` started; status polled until ready; join link `tcp://127.0.0.1:5991#jt=…` |
| Port forward | 5991 was taken on the client side (the backend runs on the same machine), so the forward took a free port, `127.0.0.1:49401`, as Gateway does |
| Connected | the project opened; the client's only connections were SSH to `:22` and the local forward |

Two bugs found and fixed:

- **The host key question couldn't be answered.** It showed in the page, under the modal Connect to SSH dialog, so
  its Continue button couldn't be reached. It is now IntelliJ's message dialog (`ui/MessageDialog.kt`, after
  `AlertDialog` in `AlertMessagesManager.kt`), drawn above the other dialogs: question icon for an unknown key,
  warning icon for a changed one.
- **Answering after 30 s failed the connection** ("Timeout expired: 30000 MILLISECONDS"). SSHJ waits for the key
  exchange, which waits for the host key answer, at most its transport timeout (30 s), while the question waits up
  to 120 s. `SshSession.open` now allows 130 s for the key exchange and puts 30 s back once connected.

The host key question seemed to take about 8 s to appear after Check Connection. Measured inside the app
(timestamps along the real path, the desktop app driven by its own actions), it is drawn **590 ms** after the
click:

| ms | Stage |
|---|---|
| 7 | `SshSession.open` starts (logins resolved) |
| 390 | host key callback: TCP connect and key exchange on loopback, BouncyCastle's first use about 150 of it |
| 571 | question in state: `KnownHosts.check` over Ideate's and `~/.ssh/known_hosts` (84 lines) and the fingerprint |
| 590 | the message dialog drawn |

The 8 s was the test tool: on this Mac, cmux's clicks and window screenshots lag behind the app by seconds.
Nothing to fix.

How the test kept the user's running IntelliJ out of it: `remote-dev-server.sh run` and `status` with default
folders would reach the IntelliJ the user has open. The test added a wrapper "IDE" (a folder with
`bin/remote-dev-server.sh` that sets `IJ_JAVA_OPTIONS` to separate config, system, log and plugin folders and
`--port 5991`, plus a copy of `Resources/product-info.json` with the version marked `2026.3 ISOLATED-TEST`), linked
for the test only from `userProvidedDist/`. Ideate lists it like any IDE; it was chosen in Choose IDE and Project.
A recent-project row reuses the IDE path from its status file (the real IntelliJ), so the test didn't open rows.

### The same from Android (2026-11-17)

Repeated from the Pixel 3a emulator (API 34) at c54ac36, against the same Mac at
`safeuq@10.0.2.2:22` (the emulator's address for the host):

| Step | Android part it exercised | Result |
|---|---|---|
| Connect to SSH | Ideate key generated and kept by `AndroidSecretStore` (Keystore AES-GCM): `ssh-ed25519 AAAAC3…Xe8r Ideate on sdk_gphone64_arm64` | key shown in the dialog; added to the Mac's `authorized_keys` for the test only |
| Host key question | the message dialog on a phone screen | same fingerprint as on the desktop, `SHA256:1cqIIjvM…` |
| Log-in and probe | the full BouncyCastle swapped in as "BC" | logged in; both IDEs and the recent project listed |
| Start IDE and Connect | launch, status polling, local port forward on the phone | the isolated backend started (5991) and the project opened in the portrait layout |

Test hygiene: every backend run, the isolated ones too, writes status files into the user's
`~/Library/Caches/JetBrains/RemoteDev/recent/`. Their rows then name the user's real IntelliJ for a
scratchpad project, so they are deleted after each test: only files of a scratchpad project whose pid (the
name's first number, `recent/88906_154268843` → 88906) is no longer running. Another session's live backend
keeps its `active/` file, which `remote-dev-server.sh status` reads.

### Taking over a running backend (2026-11-17)

As on the Termux page: when Start IDE and Connect finds the project's backend already running and its
live status (`remote-dev-server.sh status`) says `"controllerConnected": true` for the project, Ideate asks
in the message dialog: "Another device is connected to this backend (for example Gateway on a laptop). Take
over? It will be disconnected." Cancel ends quietly; Take over forwards the port and connects, and the backend
drops the other client. A backend Ideate has just started isn't asked about.

Tested: a desktop Ideate connected to the isolated Mac backend by join link, then the emulator opened the same
project over SSH. The question came up; Cancel left the desktop client connected; Take over opened the project
on the emulator, and the desktop client got "Backend terminated the wire".

The status file in `RemoteDev/active/` lagged: it still said `"controllerConnected": false` while the live
`status` command said `true`, so only the command's answer is used.

## Open questions

- Where the `recents.json` that `remove-recent-project` deletes lives: not under `RemoteDev/` on the phone or the
  Mac.
- Which marker file makes an IDE in `dist/` "properly installed" (`GetExpandSucceededMarkerPath`, name not
  readable). It doesn't matter until Ideate downloads IDEs, which it won't.
- The exact command line `host-launch` uses. `ShellHost` uses Gateway's older shell form, which the phone's
  `intellij-backend` wrapper also accepts.
- ~~Whether `controllerConnected` should offer "Take over?" for SSH hosts too~~: yes, done 2026-11-17 (see
  "Taking over a running backend" below).

## Host key question as Gateway shows it (2026-11-17)

Compared with Gateway's dialog for the phone's Termux SSH (screenshot from the user):

| Part | Gateway | Ideate before | Ideate now |
| --- | --- | --- | --- |
| Title | Connecting To Remote Host | SSH | Connecting To Remote Host |
| Key type | `ssh-ed25519` | `ED25519` | `ssh-ed25519` (`SshSession.keyType`) |
| Fingerprint | `c0:ec:02:38:0b:b6:50:91:f8:91:69:eb:54:91:1b:5a` (MD5, colon hex) | `SHA256:1cqIIjvM…` | MD5 colon hex (SSHJ `SecurityUtils.getFingerprint`) |
| Buttons | Cancel, OK (default, blue) | Cancel, Continue | Cancel, OK |
| Focus | Cancel has the focus ring | the dialog frame | Cancel (`MessageDialog(focused = …)`) |

With Cancel focused, Enter presses Cancel and Escape cancels; OK needs a click or a tap. The
changed-key warning keeps its own text and its "Update and Connect" button, with the same title
and fingerprint format. Checked in the component gallery (`CLIENT_GALLERY`, `-message.png`).

## Addendum (2026-11-23): Termux's ~/.ssh on Android

OPEN_SSH is no longer desktop-only. On Android it is offered as "Termux's ~/.ssh", and it is the method a new
connection starts with (on the desktop the default is still the generated key).

- **How the files are read.** Ideate can't open Termux's private folder, so each read runs
  `/data/data/com.termux/files/usr/bin/sh -c 'cat -- "$1"' sh <path>` through Termux's RUN_COMMAND service. It
  doesn't use a login shell, so no profile output mixes into the file. Exit 0 gives the text; a non-zero exit means
  the file isn't there (`null`, e.g. no `id_rsa`). If Termux itself can't run the command (e.g.
  `allow-external-apps` is off) the read throws with Termux's own error message, so that case is not mistaken for a
  missing file. Nothing is copied or kept: `~/.ssh/config`, the identity files and `~/.ssh/known_hosts` are read
  again on every connect.
- **Threads.** The read blocks until Termux answers (10 s limit). Termux's answer arrives on the main thread, so
  the read refuses to run there. `SshLogins.resolve` and the known-hosts check already run on the SSH worker
  thread, so nothing had to move.
- **No agent.** The agent's socket (`SSH_AUTH_SOCK`) lives in Termux's private folder, which Ideate can't reach, so
  `hasAgent` is always false and only the identity files are used.
- **Passphrase keys.** A key with a passphrase can't be used silently: Ideate asks for the passphrase each time
  it connects, as it does on the desktop. It isn't saved for OPEN_SSH hosts.
- **Known hosts.** `~/.ssh/known_hosts` from Termux also counts as trusted, read only, like the desktop's. If
  Termux can't be read for it, the failure is logged and ignored, so hosts that don't use `~/.ssh` still connect.
- **Timing.** Every read prints a line to the log, e.g. `Termux read ~/.ssh/config: 140 ms`, to measure how
  much the RUN_COMMAND round trip costs on the phone.
- **Needs.** Termux installed, Ideate holding Termux's RUN_COMMAND permission, and `allow-external-apps = true` in
  `~/.termux/termux.properties` (the same as for starting the backend). The radio button is checked each time the
  New connection dialog opens, so granting the permission while the app runs is enough.

## Addendum (2026-11-23): Termux's ssh-agent can't be shared over an abstract socket

The idea: Termux runs `ssh-agent` and a small bridge that listens on an abstract Unix socket
(a socket with a name but no file, e.g. `@ideate-ssh-agent`), checks the caller's user id with
`SO_PEERCRED` and forwards only Ideate's connections to the agent. Ideate would then log in with
Termux's keys without the key leaving Termux and without a RUN_COMMAND call per login.

Tested on the S24+ (Android SDK 37), both ends in real app processes:

| | Process | SELinux label | User id |
|---|---|---|---|
| Listener (`python3`, started through RUN_COMMAND) | Termux | `untrusted_app_27:s0:c148,c257,c512,c768` | 10404 |
| Client (`LocalSocket`, `Namespace.ABSTRACT`) | Ideate debug build | `untrusted_app_34` | Ideate's |
| Control client (`python3` in Termux's sshd) | Termux | `runas_app:s0:c148,c257,c512,c768` | 10404 |

- Ideate's `connect` failed with `java.io.IOException: Permission denied`; the listener never saw
  a connection. Abstract sockets have no file permissions, so this is SELinux refusing one app
  connecting to another app's socket. The denial isn't printed to logcat on this phone.
- The control client in Termux's own user connected and got the answer.

So the agent can only be reached through RUN_COMMAND, one call per agent message (list keys, then
sign). That keeps the key in Termux and lets `ssh-add` unlock a passphrase key once, but it
doesn't save time over reading the key file.

## Addendum (2026-11-23): Termux's ssh-agent through the localhost bridge

The abstract-socket attempt above failed because Android blocks one app from connecting to another
app's Unix socket. Localhost TCP between apps works, so Termux runs `ssh-agent-bridge`: it
listens on `127.0.0.1`, wants a secret token, and relays to Termux's ssh-agent socket. The bridge
itself is documented in the intellij-backend-android repo, `docs/ssh-agent-bridge.md`. In Termux you
need `intellij-backend ssh-agent start` and `ssh-add` once.

Protocol (fixed):

| Step | Example |
|---|---|
| Termux file `~/.ssh/agent-bridge` (`/data/data/com.termux/files/home/.ssh/agent-bridge`), one line `<port> <token>` | `5980 3f9a…c21e` (the token is 64 lowercase hex characters) |
| Ideate connects to `127.0.0.1:<port>` and sends the token and a newline | `3f9a…c21e\n` |
| The bridge answers one byte | `0x00` ok, then the stream is the raw ssh-agent protocol; `T` token rejected; `A` bridge can't reach the agent |
| End of stream or connection refused | the bridge isn't running |

Ideate side (`TermuxAgentBridge` and `TermuxAgentConnection` in `ssh/TermuxAgentBridge.kt`, plain
`java.net`, 2 s connect timeout, 5 s to answer the token):

- **Token cache.** The file is read once through Termux's `cat` and the port and token are kept in
  memory for the app process, so a login costs no RUN_COMMAND call. If the kept token is rejected
  (`T`) or the connection is refused, the cache is dropped, the file is read once more and the
  connection is tried once more. A second `T` is an error. A missing file means no agent. The
  token is never logged.
- **Errors.** `T`: "Termux's agent bridge rejected Ideate's token". `A`: "Termux's agent bridge
  can't reach ssh-agent (run `intellij-backend ssh-agent start`)". An agent error doesn't stop the
  login: the identity files are tried next, and the agent's message is added to the final error if
  they fail too.
- **Order and lazy key files.** For OPEN_SSH the order is still the agent first, then the identity
  files. `OpenSshFiles.hasAgent` became `OpenSshFiles.agent(): AgentProxy?` (the desktop returns
  `AgentProxy.fromEnvironment()` when `SSH_AUTH_SOCK` exists, as before; Android connects through
  the bridge). `SshLogins.resolve` now returns `SshLogin.Agent(connect)` and
  `SshLogin.IdentityFiles(load)`; the connector tries each in turn with its own `client.auth` call
  and reads the key files (one Termux call each) only if the agent isn't there or didn't log in.
  `~/.ssh/config` and `known_hosts` are still read up front. When nothing works the error is a
  `UserAuthException` ("No ssh-agent key and no usable key"), so the host shows the authenticate
  phase instead of `MissingSecret`.
- **Logs.** `Termux agent bridge: connected in N ms` (next to the existing `Termux read …: N ms`)
  and `SSH log-in with Agent succeeded` or `… IdentityFiles succeeded`.
- **Build.** `desktop` and `android` now depend on `com.hierynomus:sshj` themselves, because
  `OpenSshFiles.agent()` returns an SSHJ type.

Tests (`TermuxAgentBridgeTest`, `SshSetupTest`): a fake bridge on an ephemeral port checks the token
line and answers `0x00`, `T` or `A`; after `0x00` it answers a request for identities so
`AgentProxy(connection).identities` works. Also covered: the one re-read and retry, no file, nothing
listening, a malformed file, and that resolving a login reads only `~/.ssh/config` and not the
identity files. Not tested on a phone.

## Addendum (2026-11-23): the New Connection dialog shows ~/.ssh's public key

Choosing the OPEN_SSH login ("Termux's ~/.ssh" on Android, "OpenSSH config and authentication
agent" on the desktop) now shows the public key of `~/.ssh` under its radio button, the same way
"Ideate key" shows Ideate's own key, so the user can add it to the host's
`~/.ssh/authorized_keys`.

- **Which file.** The first existing, non-blank one of `~/.ssh/id_ed25519.pub`, `id_ecdsa.pub`,
  `id_rsa.pub` (`OpenSshPublicKey.FILES`, OpenSSH's default order). It is read through
  `OpenSshFiles.read` on the SSH worker thread, once per dialog opening, and again when the user
  switches to OPEN_SSH after a failed read. On Android each read is a Termux call, so the dialog
  shows `Reading Termux's ~/.ssh…` meanwhile.
- **Texts** (`SshSetup.openSshFolder` and `openSshMakeKeyAdvice` carry the platform parts):

  | State | Android | Desktop |
  |---|---|---|
  | Loading | `Reading Termux's ~/.ssh…` | `Reading ~/.ssh…` |
  | Found | `Key from Termux's ~/.ssh (add it to the host's ~/.ssh/authorized_keys)`, then `ssh-ed25519 AAAAC3Nza… termux-galaxy-s24-plus` and Copy Public Key | same with `Key from ~/.ssh` |
  | No key | `There is no SSH key in Termux's ~/.ssh. A key lets Ideate log in without a password: the host lets you in when the key's public half is in its ~/.ssh/authorized_keys. Make one in Termux with `ssh-keygen -t ed25519` (or run `intellij-backend setup`), then add ~/.ssh/id_ed25519.pub to the host.` | same with `~/.ssh` and `Make one with `ssh-keygen -t ed25519``|
  | Read failed | `Couldn't read Termux's ~/.ssh: <reason>. Connecting may still work through the ssh-agent.` | same with `~/.ssh` |

- **Logging in is unchanged.** A failed or missing key doesn't block Check Connection: the agent
  may still log in.
- **Tests.** `OpenSshPublicKeyTest` covers the file order, the blank file, the missing and the
  failed states with a fake `OpenSshFiles`. Not tested on a phone.

## Addendum (2026-11-23): Ideate starts Termux's ssh-agent when it isn't running

After the phone restarts, or after Android stops Termux, ssh-agent and ssh-agent-bridge are gone,
but `~/.ssh/agent-bridge` still holds the old port and token. Nothing in Termux starts them again by
itself. So when Ideate's "Termux's ~/.ssh" log-in finds no agent, it starts it:

| What Ideate sees | What it does |
|---|---|
| bridge answers `0x00` | uses the agent |
| connection refused (also after reading `~/.ssh/agent-bridge` again), or no such file | runs `intellij-backend ssh-agent start` through RUN_COMMAND, then connects again with the new file |
| bridge answers `A` (it runs, ssh-agent doesn't) | the same |
| bridge answers `T` twice | fails with "Termux's agent bridge rejected Ideate's token" |
| `ssh-agent start` fails (e.g. ssh-agent-bridge not installed) | reads the key files instead, and doesn't run `start` again until Ideate restarts |

`start` has no terminal when Ideate runs it, so it loads only keys without a passphrase. A key with
a passphrase still needs one `ssh-add` in Termux after each restart (the command `start` prints).
Ideate logs `Termux: intellij-backend ssh-agent start took N ms`, or why it failed.

Checked on the S24+: with ssh-agent and the bridge killed (`kill -9`, so the old `~/.ssh/agent-bridge`
stayed), opening the SSH page logged `Termux read ~/.ssh/agent-bridge: 95 ms`, `Termux:
intellij-backend ssh-agent start took 1538 ms`, `Termux read ~/.ssh/agent-bridge: 95 ms`, `Termux
agent bridge: connected in 99 ms`, `SSH log-in with Agent succeeded`; afterwards the agent held the
one key.

## Addendum (2026-11-25): This device

The first connection kind is now labelled "This device" on both platforms, in place of "This phone"
(Android) and "This computer" (desktop). Its icon still follows the platform: the phone outline
(`ideate/phone.svg`) on Android, `expui/nodes/desktop.svg` on the desktop. New Termux history
entries are named like `This device · smoke`; entries saved earlier keep their old names, such as
`This phone · smoke`.

## Addendum (2026-11-25): generic settings-in-use message

The settings-in-use message no longer names the desktop IDE. The process holding the same settings folders can be any other process of that IDE (the desktop IDE, another backend), so the message only says that. The new texts:

- SSH launch (`SshController.launchFailureMessage`): "Another $ideName process is using the same settings, so a backend can't start. Close it, then try again."
- Termux, exit code 4 with empty stderr (`ConnectController`): "Another IntelliJ process is using the same settings, so a backend can't start. Close it, then try again."

The check itself is unchanged: `HostData.launchFailure` still looks for `requires Remote Development backend` in the launch output.

## Addendum 2026-11-26: the SSH page with no hosts

The "No hosts" row in the Step 4 table above was wrong. Gateway 2026.3 does not show the normal page with a note under it. When the recent list is empty, `RemoteRecentConnectionsPanel.createMainPanel` shows `createEmptyRecentProjectsPanel()` instead of `RecentProjectsPanel`, so there is no New Project button in the header and no search row. The page Gateway draws:

| Part | Gateway | Value |
|---|---|---|
| Page border | `BorderFactory.createEmptyBorder(20, 24, 0, 24)` | 20 top, 24 left and right |
| Title | "Recent SSH Projects" (`ssh.recent.projects.title`), `JBFont.h3().asBold()` | |
| Centred group | `panel { … }.customize(UnscaledGaps(137, 150, 0, 150))` | starts 137 under the title |
| Icon | `Ssh_64` (`icons/ssh_64.svg`, `_dark` variant), `AlignX.CENTER` | 64 px |
| Lines | "Work on your code on", "another host using SSH", one row each, `customize(UnscaledGaps(bottom = 15))` | 15 under each line |
| Gap before the button | last line row `bottomGap(BottomGap.MEDIUM)`, button row `topGap(TopGap.MEDIUM)` | 20 + 20 (`IntelliJSpacingConfiguration.verticalMediumGap`) |
| Button | `JBOptionButton`, default style (`DarculaButtonUI.DEFAULT_STYLE_KEY` = true): "New Project" (`ssh.new.project`), drop-down "Connect to Host…" (`ssh.new.host`) | |

Ideate (`SshPage.kt`, `EmptySshPage`) now draws this when there are no hosts: the title (Ideate's `Header` with nothing at the right and `divider = false`, since Gateway's empty panel has no separator under its title), the 64 dp SSH icon from the client's `intellij.platform.daemon.connection.jar`, the two lines and one `DefaultButton` "New Project" that opens Connect to SSH. The "Connect to Host…" drop-down is left out, as on the header's New Project. The old "Work with a project on a machine reachable using SSH" note and the second "New Connection" button are gone.

Correction (2026-11-26): the "15 under each line" in the table above is wrong. In the bytecode, `UnscaledGaps$default(0, 0, 0, 0, 15, null)` has 15 as Kotlin's default-arguments mask (all four gaps left at their default), not a bottom gap, so each line's cell gaps are all 0 (`UnscaledGaps.kt`). The two lines sit with no gap between them, and the gap from the last line to the button is 20 + 20 = 40 (`BottomGap.MEDIUM` on the last line's row, `TopGap.MEDIUM` on the button's row).

## Addendum (2026-11-26, 18:50 IST): `host-launch` prints nothing when it starts a backend

Seen from the Galaxy Tab S6 Lite connecting to the S24 at 18:29 IST. No backend was running for xtool, so Ideate called `host-launch`, and the backend started that same second (`ps` on the S24: `remote-dev-server` from 18:29:22). But `host-launch` exited 0 with an empty stdout, and `WorkerHost.launch` read its output like any other worker command, so it showed **"No reply from the worker:"** with nothing after the colon. The next `host-status` answered exit 14 ("IDE has not been initialized yet"), and Ideate joined the backend at 18:30:13 once it was ready.

| `host-launch` result | Before | Now |
|---|---|---|
| exit 0, empty stdout | "No reply from the worker:" | started; Ideate polls `host-status` |
| a JSON `error` line | "Worker error …" | the same |
| another exit code, no JSON | "No reply from the worker: …" | "Couldn't start the IDE Backend." (stderr in the log) |

`WorkerHost.launch` now runs `host-launch` itself and only fails on a JSON line or a non-zero exit. Tests: `RemoteHostTest.launchWithoutAReplyIsStarted` and `launchErrorsStillFail`. The other worker commands (`installed-ides`, `recent-projects-data`, `active-projects`, `host-status`) did print their JSON reply over SSH on the S24 that day.

## Addendum 2026-11-30: gap above New Project on the empty SSH page (pending row 59)

Measured on a running Gateway 2026.3: on the SSH page with no hosts, the New Project button's box starts 23 pt below the box of the second line ("another host using SSH"), and Darcula draws the button 3 pt inside its box, so the drawn button is 26 pt below the text. The earlier reading of `BottomGap.MEDIUM` + `TopGap.MEDIUM` (20 + 20 = 40) did not match the running app. Ideate's `DefaultButton` is drawn at the edge of its box, so `EmptySshPage` in `SshPage.kt` now uses a 26 dp spacer instead of 40 dp.

## Addendum (2026-12-23, 11:43 IST): a dead SSH connection is opened again (issue 519)

A project's tunnel no longer ends with its SSH connection. Read from Gateway 2026.3 (bytecode): `SshPortForwarder` keeps
one listener, and for every accepted client it sets up a tunnel over an SSH connection that is opened again when it is
dead. A failure is only logged; the next client tries again. Ideate's `SshPortForwarder` does the same:

| Case | What happens |
|---|---|
| The SSH connection ended (network change, sleep) | the tunnel closes, the wire drops and tries again every 4 s; the first try that reaches the host opens a new SSH connection, and the wire resumes over it |
| It looks alive but doesn't answer | the host has 10 s to open the tunnel's channel (`CHANNEL_TIMEOUT_MILLIS`; SSHJ waits 30 s), then the connection is replaced |
| The host can't be reached | tried again with the wire, with no end, as without SSH |
| The backend doesn't listen | the SSH connection stays; tried again with the wire |
| The host refuses the log-in, or its key isn't the known one | not tried again; the session ends and the connect screen says "Connection lost: … Open the project on the SSH page to log in again." |

Nothing is asked from the background: the log-in is the one the connection was opened with (kept in memory only, also a
password that wasn't saved), and a host key counts only if it is already in the known hosts. A log-in that failed because
the network went away or the ssh-agent didn't answer isn't a refusal.

Gateway sends keep-alives (3 unanswered end the connection) only when the user's SSH settings give an interval. Ideate
sends none: the wire has its own check.

Not covered: a backend that restarted on another port. Gateway watches its pid and points the forward at the new port.

Checked: `SshPortForwarderTest` and `RefusedTunnelTest` run a real `sshd` of their own (skipped where `/usr/sbin/sshd` is
missing). `SshTunnelLiveTest`, against a live backend: the host away for 20 s while the user types; the same session
went on over a new SSH connection, and the backend had the text once. Not tried: the SSH page itself, Android, a real
network change.

## Addendum (2026-12-24, 14:29 IST): a backend restarted on another port is followed (issue 540)

While an SSH project's connection is down, `ConnectController.limitResume` asks the host for the project's backend every
10 s (`SshController.backendMoved`, the `host-status` call that opening a project uses), only while the app is in front.

| The host's answer | Ideate |
|---|---|
| the same port, e.g. 5990 | goes on resuming |
| no backend, or no answer | goes on resuming: the backend may be starting |
| another port, e.g. 5990 before and 5993 now | ends the session, names lost edits (D28), and opens the project again with the new link |

The new process can't resume the old connection, so the project opens from the start. Gateway watches the backend's pid
instead and points the forward at the new port. The question never asks the user for a password or a host key.

Checked by `MovedBackendTest` with a real `sshd`, where the host's answers are made up. Not tried in the app with a real
restarted backend. The page "This device" isn't covered (issue 683).

## Addendum (2026-12-24, 21:22 IST): the same for This device (issue 683)

A project opened from "This device" on the desktop has no tunnel, and the question for the port was never asked. Now
`limitResume` asks this computer every 10 s, with the same three outcomes as in the table above.

| Connection | Asked for the backend's new port |
|---|---|
| SSH host | yes (issue 540) |
| This device on the desktop | yes, by running the same commands in this computer's shell |
| Termux on Android | no: `RUN_COMMAND` starts Termux when it isn't running, so the question would bring it back after the user has ended it |
| a join link | no: it names no host to ask |

The way out with Termux: close the project and open it again from "This device". That always runs
`intellij-backend status --json` first (`ConnectController.termuxStatus`) and connects with the link the backend has now;
a saved identity counts only for the same port (`joinTermux`).

Checked by `MovedBackendTest` with made-up answers; not tried in the app with a real backend.
