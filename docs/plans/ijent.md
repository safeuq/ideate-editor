# IJent: how JetBrains Client reaches the backend machine, and what moving Ideate's terminal onto it takes

Issue 492, the cwd row. The user's decision (2026-12-21): research IJent now, with no starting-folder stopgap. This file follows [`terminal-parity.md`](terminal-parity.md), section "What moving Ideate to that path would take". That section left item 1, the IJent client, as the big unknown. It is traced here.

Sources:
- JetBrains Client 263.7307.200 jars, read with `javap`. The protobuf descriptors were printed from the jar's own classes, with the client's JBR.
- One logged scratch client (own config, system, log and plugins paths) joined to the scratch backend on 127.0.0.1:6010 (`-Didea.log.trace.categories=protocol.SEND,protocol.RECV`). Nothing was typed into a shell.
- That log holds the TLS keys, so it was read only through a masking filter and deleted afterwards. No key or certificate appears here.

## 1. Who does what

| Step | Side | Class (263) | What happens |
|---|---|---|---|
| 1 | client | `RdProtocolEelMachine` (`intellij.rd.eel.frontend.jar`) | `MutualTlsCertificatesFactory.generateCertificates()` (BouncyCastle) makes a CA, a server certificate and key, and a client certificate and key: `MutualTlsCertificates(authority, certificateAuthorityPem, serverCertificatePem, serverPrivateKeyPem, clientCertificatePem, clientPrivateKeyPem)` |
| 2 | client | `RdIjentDeployingStrategy.deploy` | Fleet RPC `com.intellij.rd.eel.rpc.IjentDeployRemoteApi.deployIjent(IjentTlsServerBootstrap(pem))`. `pem` = `serverBootstrapPem()` = server certificate + server key + CA certificate. The client keeps its own key. |
| 3 | backend | `IjentDeployRemoteApiImpl.doDeploy` (`intellij.rd.eel.backend.jar`) | `IjentExecFileProvider.getIjentBinary(platform)`, started with `IjentProcessUtil.getIjentGrpcArgv(…, TcpDeployInfo.localRandom())`: `grpc-server --use-tls` on a random 127.0.0.1 port. How the PEM reaches the process (stdin or a file) was not checked; the log shows only the masked RPC argument. |
| 4 | backend | `forwardIjentPort`, `awaitPortForwardedToClientWithTimeout` | `GlobalPortForwardingManager.tryForwardPort(port, NON_USER_TCP, DIRECT)`, then waits until the client reports a listening port |
| 5 | both | RD `PortForwardingModel` (root ext `ThinClient.PortForwardingModel`, `intellij.platform.split.protocol.jar`) | the port forward, below |
| 6 | backend → client | RPC result | `IjentConnectionResult(forwardedPort, osFamily, arch, parentPidToWatch)` |
| 7 | client | `TcpDeployInfo.localFixedPort(forwardedPort)` → `IjentConnectionStrategy.Tcp` → `GrpcIjentApiPosix` | gRPC over mutual TLS to `127.0.0.1:<forwardedPort>`, service `ijent_grpc.IjentGrpc` |

The live run's timeline. Times are from client start.

| Time | Event |
|---|---|
| 2.4 s | RECV `PortForwardingModel.enabled = true` |
| 2.8 s | SEND Fleet call `IjentDeployRemoteApi.deployIjent {tlsServerBootstrap: {pem: <masked>}}`. This happens on connect, before any terminal opens. |
| 3.4 s | RECV `connectionEvents` `RdPortDestinationAttached(key = {portId = {hostPortNumber = 64019, uuid = aaf9fd5d-…}, connectionId = ""})` |
| 3.4 s | RECV `ports` Add `RdForwardedPortDescriptor(type = NON_USER_TCP, directionType = DIRECT, portNumber = 64019, portStrategy = REASSIGN_WHEN_BUSY, desiredSocketAddress = 127.0.0.1:64019)` |
| 3.4 s | client opens a local server socket; SEND `frontendPortStates` Add `RdPortStateListening(socketAddress = 127.0.0.1:64023)`. The log says "Started port forwarding session: LISTENING - 127.0.0.1:64023 -> 64019". |
| 3.5 s | RECV deploy result `{forwardedPort: 64023, osFamily: "darwin", arch: "arm64", parentPidToWatch: 52257}`. 52257 is the backend JVM. |
| 3.8 s | client connects to its own 64023; SEND `connectionEvents` `RdConnectionOpened(clientInitiatedPortNumber = 64029, key = {portId, connectionId = "711741c5-…"})` |
| 3.8 s | RECV `RdConnectionReady(key)` |
| from 17 s | `trafficToDestination` (client → IJent) and `trafficToListener` (IJent → client): `RdConnectionTraffic(key, counter, bytes)`, TLS records, so the gRPC calls inside can't be read in the log |

On the backend machine, the child of the backend JVM was `…/IntelliJ IDEA.app/Contents/lib/ijent/ijent-aarch64-apple-darwin-release` (13 MB resident).

## 2. The wire protocol (`ijent_grpc`, files `IjentGrpcService.proto`, `Processes.proto`, `Primitives.proto`)

The process calls a terminal needs:

```
rpc StartProcess(stream MessageToProcess) returns (stream MessageFromProcess)
rpc AttachProcessStdout(Pid) returns (stream MessageFromProcessStream)
rpc AttachProcessStderr(Pid) returns (stream MessageFromProcessStream)
rpc ResizePty(ResizePtyRequest) returns (ResizePtyResponse)
rpc KillProcess(Pid) returns (Nothing)
rpc InterruptProcess(Pid) returns (Nothing)
rpc SendUnixSignal(UnixSignalRequest) returns (Nothing)
rpc GetUserLoginShell(Nothing) returns (Path)
rpc GetEnvVariables(GetEnvVariablesRequest) returns (GetEnvVariablesResponse)

message MessageToProcess   { oneof message { StartProcessRequest start_process = 1; bytes stdin = 2; Nothing stdin_eof = 3; } }
message MessageFromProcess { oneof message { Pid start_success = 1; ErrnoMessage start_failure = 2; ExitStatus exit_status = 3; } }
message StartProcessRequest {
  repeated string argv = 1;
  repeated EnvEntry env = 2;            // EnvEntry { string key = 1; string value = 2; }
  Path working_directory = 3;
  oneof pty_or_stderr_redirection { Pty pty = 4; bool redirect_stderr = 5; }
}
message Pty { uint32 columns = 1; uint32 rows = 2; bool echo = 3; }
message Pid { int64 pid = 1; }
message MessageFromProcessStream { oneof message { bytes data = 1; Nothing eof = 2; } }
message ResizePtyRequest  { Pid pid = 1; uint32 columns = 2; uint32 rows = 3; }
message ResizePtyResponse { oneof response { bool ok = 1; bool unknown_pid = 2; bool no_pty = 3; ErrnoMessage errno = 4; } }
message ExitStatus { oneof status { int32 code = 1; string signal = 2; Nothing other = 3; } }
message ErrnoMessage { int32 errno = 1; string message = 2; FsErrorKind kind = 3; }
```

A terminal session over this API looks like this. The values are an example.

| Step | Call | Example |
|---|---|---|
| start | `StartProcess` stream, first message `start_process` | `argv = ["/bin/zsh", "-l"]`, `env = [{TERM, xterm-256color}, {INTELLIJ_TERMINAL_COMMAND_BLOCKS_REWORKED, 1}, …]`, `working_directory = /Users/me/project`, `pty = {columns: 120, rows: 30, echo: false}` |
| started | first reply | `start_success {pid: 4711}` |
| output | `AttachProcessStdout(4711)` | `data` chunks, then `eof`. With a PTY, stderr is on the same stream. |
| input | further `StartProcess` messages | `stdin = "ls\r"` bytes; `stdin_eof` on close |
| resize | `ResizePty` | `{pid: 4711, columns: 100, rows: 40}` → `ok: true` |
| exit | last `StartProcess` reply | `exit_status {code: 0}` or `{signal: "SIGKILL"}` |
| close tab | `KillProcess(4711)` | |

The JBC classes to follow: `GrpcIjentApiPosix`, `GrpcIjentChildPosixProcess` and `ChannelBuilderResult` (`com.intellij.platform.ijent.impl.base`).

## 3. Head's three questions

**(1) Termux backend.** The IntelliJ Linux aarch64 distribution ships `lib/ijent/ijent-aarch64-unknown-linux-musl-release` (13.3 MB), which `file` reports as "ELF 64-bit LSB executable, ARM aarch64, statically linked". Static means no glibc and no loader, so the Bionic library swap doesn't matter to it.
- Not yet known: whether it starts under Termux on the phone (Android's exec rules for app folders, seccomp) and whether the Android install keeps `lib/ijent`. The intellij-backend-android repo never mentions it.
- How to check without typing into a shell: after step 2 below, connect Ideate to the phone's backend and read the backend's idea.log for the deploy result or its error. That is a run on the phone, so it's intellij-android's or the user's call.
- If it fails, nothing else in this plan works on the phone. Ideate would keep the current `RdTerminalSession` path there.

**(2) Size of Ideate's Android app** (current debug APK: 59.6 MB). JetBrains Client stores its jars uncompressed. The "deflated" column below is each jar re-zipped at `-9`, which is close to what an APK holds before R8.

| Jar (JBC 263 lib) | As shipped | Deflated | Needed for |
|---|---|---|---|
| `intellij.libraries.grpc.jar` | 9.9 MB | 3.8 MB | gRPC core, plus 6 MB of Google API protos Ideate doesn't need |
| `intellij.libraries.grpc.netty.shaded.jar` | 23.8 MB | 9.9 MB | the transport JBC uses |
| `intellij.libraries.protobuf.jar` | 5.1 MB | 1.8 MB | messages |
| `intellij.libraries.guava.jar` | 6.6 MB | 3.0 MB | needed by grpc-api (`Preconditions`) |
| `intellij.libraries.bouncy.castle.provider.jar` | 16.0 MB | 8.6 MB | certificate generation; only `cert`, `asn1` and `operator` (2.6 MB as shipped) are used |
| `intellij.platform.ijent.impl.jar` | 10.4 MB | 3.9 MB | the generated messages and stubs (7.6 MB of `proto/` classes as shipped) |
| all six | 71.8 MB | 31.0 MB | |

- Taking whole jars would add about 31 MB to the APK. That is too much.
- A slice like `sliceUtilJars` (in Ideate's root `build.gradle.kts`) would take only `Processes`, `Primitives` and the `IjentGrpc` stub classes from the ijent jar, and only BouncyCastle's `cert`, `asn1` and `operator` packages.
- On Android, the transport could be `grpc-okhttp` instead of netty. That would add a new dependency in place of a JBC jar, so it's head's call.
- A rough figure for that path is 4–6 MB. It has to be measured after the slice is built, the same way.
- The desktop app links the JBC lib folder already (`fleetJars`), so the JBC jars can be added to that list without copying anything.

**(3) macOS backends.** `lib/ijent` also has `ijent-aarch64-apple-darwin-release` (Mach-O arm64, 12.5 MB). The live run against the Mac backend deployed it and returned `osFamily = "darwin", arch = "arm64"`. The user's main backend is covered.

## 4. What Ideate already has, and what is new

| Piece | Ideate today | New work |
|---|---|---|
| Fleet RPC calls | yes (`FleetRpc`, `FindInFilesKernel`, `StructureTreeApi`) | one more `RemoteApi`: `IjentDeployRemoteApi` (`deployIjent`, `backendPid`) |
| RD models | binds `ThinClient` exts from `intellij.platform.split.protocol.jar` (already linked) | bind `PortForwardingModel` (root ext) and run its frontend side |
| JediTerm screen, reader, view, Find, links | yes | unchanged: only where the bytes come from changes |
| gRPC, protobuf, BouncyCastle | no | added, on desktop from the JBC lib folder, on Android as a slice (above) |
| OSC 1341 shell integration | no | `TerminalShellIntegrationController`'s events, for the working directory |

## 5. The plan, in order

Sizes are relative to row 5a (the hyperlinks RPC).

| # | Step | Copy from (JBC 263) | Size | Test that fails without it |
|---|---|---|---|---|
| 1 | Port forward, frontend side. On `ports` Add with `DIRECT`: listen on 127.0.0.1 (`REASSIGN_WHEN_BUSY`: next free port if taken), `frontendPortStates` = `RdPortStateListening`. Per accepted socket: `RdConnectionOpened(clientInitiatedPortNumber, key{portId, new uuid})`, wait for `RdConnectionReady`, then pump `RdConnectionTraffic(key, counter, bytes)` both ways; the shutdown and `RdConnectionClosed` events end it. | `ThinClientPortForwardingManager`, `FrontendPortForwardingListener`, `PerClientPortListener` | 1.5× 5a | replay of the recorded event order against a fake backend: bytes written to the local socket come out as `trafficToDestination` in order |
| 2 | Deploy: certificates, `deployIjent`, read `IjentConnectionResult` | `RdProtocolEelMachine`, `RdIjentDeployingStrategy`, `MutualTlsCertificatesFactory` | 1× 5a | a generated `serverBootstrapPem` parses as certificate + key + CA; the fake backend gets one `deployIjent` |
| 3 | gRPC channel over mutual TLS to `127.0.0.1:forwardedPort`, authority from `MutualTlsCertificates.authority` | `ChannelBuilderResult`, `IjentConnectionStrategy.Tcp` | 1× 5a | a local test gRPC server with the generated certificates accepts the client and rejects one without the client certificate |
| 4 | PTY process: `StartProcess`, `AttachProcessStdout`, stdin, `ResizePty`, exit, `KillProcess`, behind the `TtyConnector` `TerminalTab` already uses | `GrpcIjentChildPosixProcess`, `ReworkedLocalTerminalRunner.createTtyConnector` | 1.5× 5a | against the local test server: start sends argv, env, folder and PTY size; resize sends `ResizePty`; exit status reaches the tab |
| 5 | Startup options as `ReworkedLocalTerminalRunner` builds them: `getProjectOptions`, `customizeExecOptions`, integration scripts from the backend's plugin folder, `INTELLIJ_TERMINAL_COMMAND_BLOCKS_REWORKED=1` | `ReworkedLocalTerminalRunner.configureStartupOptions`, `LocalShellIntegrationInjector` | 1× 5a | the built argv and env match a recorded JBC `StartProcessRequest` (from the protocol, not the encrypted log) |
| 6 | OSC 1341 → working directory → links | `TerminalShellIntegrationController`, `addWorkingDirectoryListener` | 0.5× 5a | `initialized` / `command_finished` with a cwd set the links document's directory |
| 7 | Tabs in Ideate, `getStoredTabs` on restart; drop `TerminalSessions.bind` for IJent sessions; keep the classic path when the deploy fails (Termux, or an old backend) | `TerminalToolWindowTabsManager` | 1× 5a | deploy failure falls back to `RdTerminalSession`; stored tabs come back with name, command and folder |
| 8 | Android packaging: the slices, then measure the APK again | Ideate's `sliceUtilJars` | 0.5× 5a | build check: the APK grows by less than an agreed limit |

Total: about 8× row 5a.
- Steps 1–3 are the risky part and can be checked live before any terminal code changes. Ideate deploys IJent, and its log shows the gRPC `IjentInfo` answer.
- Rows 7 (▾ shells) and 17 (tabs after restart) of #492 get easier after step 5, and the cwd row is settled by step 6.

## 6. Open questions for head and the user

1. Termux: who runs the phone check after step 2 (section 3, question 1)?
2. Android transport: reuse JBC's `grpc.netty.shaded`, which costs about 10 MB deflated, or add `grpc-okhttp` as a new dependency?
3. Keep the classic `RdTerminalSession` as the fallback for the rest of the app's life, or only until Termux is known to work?

## Addendum (2026-12-21, 19:12 IST): steps 1 and 2 built and checked live

Built after JetBrains Client, with its names:

| Step | Ideate class | JBC class it follows | Test |
|---|---|---|---|
| 1 | `ThinClientPortForwardingManager`, `ServerSocketWrapper` (`session/PortForwarding.kt`), bound in `BackendConnection.openOn` | `ThinClientPortForwardingManager`, `ServerSocketWrapper` | `PortForwardingTest`: a busy port is reassigned, bytes go both ways, EOF arrives |
| 2 | `RdProtocolEelMachine`, `MutualTlsCertificatesFactory`, `MutualTlsCertificates` (`session/Ijent.kt`); `IjentDeployRemoteApiDescriptor` (`kernel/IjentDeployRemoteApi.kt`), called through `SearchKernel.deployIjent` | `RdProtocolEelMachine`, `RdIjentDeployingStrategy`, `MutualTlsCertificatesFactory`, `IjentDeployRemoteApi` | `IjentDeployTest`: the certificates finish a mutual TLS 1.3 handshake to `localhost`; a client without a certificate is refused; wire JSON as traced |

The certificates are as JBC makes them: Ed25519 keys, a CA `CN=ijent-ca-<uuid>`, a server certificate `CN=localhost` with SANs `localhost`, `127.0.0.1`, `::1` (server auth), and a client certificate `CN=ijent-client-<uuid>` (client auth), valid from one day ago for 90 days. `deployIjent` gets `{pem: server certificate + server key + CA}`. Neither class prints a key in `toString`.

Live run against the scratch backend on 127.0.0.1:6010 (Mac, the backend and IJent on the same machine):

```
Port Forwarding. Received new direct forwarding request for address: <RdSocketAddress(networkInterface=127.0.0.1, port=65005)>
Started port forwarding session: LISTENING - 127.0.0.1:65006 -> 65005
IJent: deployed on darwin/arm64, reachable at 127.0.0.1:65006
```

- 65005 was busy because IJent itself listens there on the same Mac, so Ideate took 65006 (`REASSIGN_WHEN_BUSY`), as JBC did (64019 → 64023 in the trace). The backend answered with Ideate's port.
- `openssl s_client -connect 127.0.0.1:65006` (no client certificate) got a TLS 1.3 handshake from IJent through the forward, so bytes cross both ways.

Found for step 3:
- **IJent outlives the backend.** After the backend was stopped, the `ijent-aarch64-apple-darwin-release grpc-server` process was re-parented to launchd and kept running. JBC's client tells IJent what to watch over gRPC (`IjentGrpc.SetParentProcessToWatch(ParentProcessToWatch)`, with `IjentConnectionResult.parentPidToWatch`). Step 3 has to make that call right after the channel opens.
- JBC's generated stubs (`com.intellij.platform.ijent.impl.proto.IjentGrpcGrpc`, 1,372 classes under `proto/`) use plain `io.grpc` and full `com.google.protobuf`, so they can run on `grpc-okhttp` without being regenerated.
- Ed25519 in TLS on Android (Conscrypt) is not checked yet. Step 3's test runs on the JVM only, so the phone run is the check.

## Addendum (2026-12-21 19:24 IST): step 2 checked on the phone (S24, Termux)

Setup: `intellij-backend start ~/scratch/ijent-check` on the S24 (SM-S926B, Termux, JBR 25 for bionic), an SSH tunnel from the Mac's 127.0.0.1:6040 to the phone's 127.0.0.1:5990, and desktop Ideate at cda5c456 (`:desktop:hotRunAgent` with scratch `-PideateData` / `-PjetbrainsConfig`).

Ideate's log, after Trust Project:

```
Port Forwarding. Received new direct forwarding request for address: <RdSocketAddress(networkInterface=127.0.0.1, port=37597)>
Started port forwarding session: LISTENING - 127.0.0.1:37597 -> 37597
IJent: deployed on linux/arm64, reachable at 127.0.0.1:37597
```

- The backend started the bundled static binary on the phone: `…/idea-IU-263.7307.200/lib/ijent/ijent-aarch64-unknown-linux-musl-release grpc-server --address=127.0.0.1 --use-tls --no-shutdown-on-disconnect`. It runs on Android without changes.
- On the Mac, 37597 was free, so the forward kept the phone's port number.
- `openssl s_client -connect 127.0.0.1:37597` on the Mac (no client certificate) got IJent's TLS certificate (`CN=localhost`). So bytes cross both hops: SSH tunnel → RD port forward → IJent on the phone.
- The backend's `idea.log` (`~/.cache/JetBrains/IntelliJIdea2026.3/log/idea.log`) has no line about the deploy at INFO level.
- **Unlike the Mac run, IJent did not outlive the backend here.** After `intellij-backend stop`, no `lib/ijent/` process was left: the script ends the launcher's process group, and IJent is in it. Step 3's `SetParentProcessToWatch` is still needed for backends stopped another way.
- Not checked yet: Ed25519 TLS on Android (Conscrypt). This run's client was the desktop JVM, so that check waits for the Android app (step 3 onwards).

Run notes:
- The backend asks "Trust and Open Project" for a folder it hasn't seen before. The agent MCP's `click` answered it.
- `:desktop:run` and plain `:desktop:hotRun` ignore `-PideateData` and `-PjetbrainsConfig`; only `hotRunAgent` and the tests get the scratch folders (`useScratchFolders`). Use `hotRunAgent` for agent runs.

## Addendum (2026-12-21, 19:21 IST): step 3 built and checked live, with the APK size

Built after JetBrains Client (`GrpcIjentSessionProviderKt`), in `session/Ijent.kt`:

| Ideate | JBC | What it does |
|---|---|---|
| `legacyTcpChannelBuilder` | `legacyTcpChannelBuilder` + `withIjentKeepAlive` | `127.0.0.1:<forwardedPort>`, mutual TLS, `overrideAuthority("localhost")`, keep-alive 10 s, timeout 5 s. On `OkHttpChannelBuilder` where JBC uses netty (head's call). |
| `createClientTlsContext` | `createClientTlsContext` | trusts only the CA; the client certificate and key are this end's identity. The PEMs are read with the platform's own `KeyFactory("Ed25519")` and handed to gRPC as `KeyManager`/`TrustManager`s, so gRPC never parses an Ed25519 key itself. |
| `handshake` | `createLegacyImpl$handshake` (not decompilable; order from the calls around it) | `IjentInfo`, then the protocol hash checked against `IJENT_PROTOCOL_HASH` (JBC's `checkProtocolHash` constant, `be00bfab…35e7`), then `SetParentProcessToWatch(parentPidToWatch)`. 30 s deadline per call. |
| `RdProtocolEelMachine.connect` | `RdIjentDeployingStrategy` → session | runs on its own thread after the deploy; the channel closes with the connection's lifetime. A failure logs "IJent: connection failed, the terminal keeps its classic session: …". |

The messages and the stub are JBC's own generated classes: the root task `ijentProtoJar` copies only `com/intellij/platform/ijent/impl/proto/**` (1,372 classes) out of `intellij.platform.ijent.impl.jar`. Ideate uses the plain `IjentGrpcGrpc` stubs. JBC's coroutine stubs (`IjentGrpcGrpcKt`) would need grpc-kotlin, which Ideate doesn't have.

Tests (`IjentDeployTest`): a local gRPC server on `OkHttpServerBuilder` with the server half of the certificates and `ClientAuth.REQUIRE`:
- the handshake gets `IjentInfo` and the server receives the parent pid;
- a client without the client certificate is refused;
- an IJent with another protocol hash is refused before it's told what to watch.

Each was break-checked: dropping `SetParentProcessToWatch` fails the first test, and dropping the hash check fails the second.

Live run against the scratch backend on 127.0.0.1:6010:

```
Started port forwarding session: LISTENING - 127.0.0.1:49439 -> 49438
IJent: deployed on darwin/arm64, reachable at 127.0.0.1:49439
IJent: connected, pid 12503, aarch64, protocol be00bfab7e33
```

- The handshake took 250 ms after the deploy answered.
- After the backend was stopped, IJent (pid 12503) exited within about 4 s. Before step 3 it kept running under launchd, so `SetParentProcessToWatch` is what ends it.

### APK size (`unzip -v`, debug APK, both packaged from scratch)

| APK | File size | Entries (compressed) | dex files |
|---|---|---|---|
| origin/main cda5c456 (steps 1–2) | 60,985,596 bytes | 60,912,483 bytes, 225 files | 19, 54,710,996 bytes |
| with step 3 | 70,199,387 bytes | 70,128,885 bytes, 241 files | 20, 63,890,856 bytes |
| change | **+9.2 MB (+15 %)** | +16 files: `classes20.dex`, 11 `google/protobuf/*.proto`, 4 `META-INF/services/io.grpc.*` | +9.2 MB, all dex (debug dex is stored, not compressed) |

- An APK rebuilt over an older one is larger than its entries: AGP's incremental packaging left 6.7 MB of free space in it (76,849,829 bytes before `packageDebug --rerun`). Measure only clean packages.
- What the 9.2 MB is made of, as class bytes before dexing:

| Jar | Classes | Note |
|---|---|---|
| `ijent-proto.jar` (JBC's `proto/` package) | 7.9 MB | every IJent message: file system, processes, ports, watch… |
| `guava-33.3.1-android` | 6.4 MB | needed by grpc-api, new to the APK |
| `protobuf-java-3.25.5` | 5.3 MB | full runtime: JBC's messages are full, not lite |
| `grpc-core`, `-api`, `-okhttp`, `-stub`, `-util`, `-protobuf(-lite)` 1.73.0 | 2.9 MB | |
| `okio-jvm-3.4.0` | 0.8 MB | grpc-okhttp |

- That is above the 4–6 MB estimate in section 3. Ways to cut it, none done yet (head's call):
  1. R8 shrinking for the release APK. Ideate runs none today; it would remove most of guava and the unused messages, but needs keep rules for rd's and Fleet's reflection.
  2. A smaller proto slice: only the messages the terminal calls reach, with hand-written `MethodDescriptor`s in place of `IjentGrpcGrpc`. Hard, because the generated file descriptors refer to every message.

## Addendum (2026-12-21, 19:36 IST): Ed25519 is not available on Android 14

`IjentTlsTest` (android/src/androidTest, run with `connectedDebugAndroidTest`) runs step 3's handshake on the device against a local `OkHttpServerBuilder`. On Pixel_3a_API_34 (Android 14, API 34) it fails before any TLS starts:

```
java.security.NoSuchAlgorithmException: Ed25519 KeyFactory not available
```

- `keyManagers()` can't read the client key, because the platform has no Ed25519 `KeyFactory`.
- In the app this lands in the existing fallback: "IJent: connection failed, the terminal keeps its classic session: …", and the classic terminal is used.
- JetBrains Client uses Ed25519 for all three certificates, but it runs only on desktop JVMs, which have Ed25519.
- Loading the key through BouncyCastle doesn't help: Conscrypt would still have to sign the TLS handshake with it.

Head's decision: on Android only, all three certificates use ECDSA P-256 with SHA256withECDSA. Desktop keeps Ed25519, as JetBrains Client does. This becomes a numbered entry in docs/deviations.md. The order is:
1. A desktop live run with P-256 forced, to check that IJent (rustls) accepts it.
2. The Android build, then `IjentTlsTest` un-ignored and run on the emulator.

The test stays `@Ignore` until then.

## Addendum (2026-12-21, 19:40 IST): P-256 on Android (deviation D18), checked on desktop and on the emulator

- `MutualTlsCertificatesFactory.KeyType.forPlatform()` picks Ed25519 where the platform has an Ed25519 `KeyFactory` (desktop JVMs, as JetBrains Client does). Elsewhere it picks ECDSA P-256 signed with SHA256withECDSA (Android 14). `keyManagers()` reads the key with the algorithm of its certificate's public key. Deviation D18 in docs/deviations.md.
- IJent accepts P-256. In a desktop live run against the scratch backend on 6010, with P-256 forced by a local edit that was not committed:

  ```
  IJent: deployed on darwin/arm64, reachable at 127.0.0.1:50864
  IJent: connected, pid 42968, aarch64, protocol be00bfab7e33
  ```

  IJent exited within about 6 s of the backend stopping.
- On Pixel_3a_API_34 (Android 14), `IjentTlsTest` is no longer ignored and passes 1/1. With Ed25519 forced it fails with `NoSuchAlgorithmException: 1.3.101.112 KeyFactory not available`.
- `IjentDeployTest.theChannelHandshakesOverMutualTlsWithP256` runs the same handshake with P-256 on the JDK.
- Not checked: the phone itself, where Termux's IJent is the server. That is the same rustls code as on desktop.

## Addendum (2026-12-21, 19:56 IST): step 4 built and checked live

What was built:
- `IjentChildPtyProcessAdapter` (compose, `session/terminal`) is JetBrains Client's `IjentChildPtyProcessAdapter` as a `java.lang.Process`. JetBrains Client spreads it over three classes, one per Eel layer (`IjentChildPtyProcessAdapter`, `IjentChildProcessAdapterDelegate`, `GrpcIjentChildProcessDelegate`). Ideate has no Eel layer, so the gRPC calls sit in the one class.
  - Start: the `StartProcess` stream's first message, answered by `start_success`. A `start_failure` throws with its errno and message.
  - Output: `AttachProcessStdout(pid)` read as an `InputStream`. Input: `stdin` messages on the start stream.
  - Resize: `ResizePty`; anything but `ok` throws, as JetBrains Client's does.
  - Exit: `exit_status`, read as JetBrains Client reads it: a code as it is, a signal as 128 + its Linux number (`SIGKILL` → 137), anything else -1.
  - `destroy` sends SIGTERM (`EelPosixProcess.terminate`); `destroyForcibly` is `KillProcess`.
  - Android's `java.lang.Process` has only the Java 8 methods, so the class overrides none of the Java 9 ones (`onExit`, `pid`, `supportsNormalTermination`): the first suite run failed in `compileAndroidMain` on them. Callers wait on its `exitCode` future; `pid()` keeps the JDK default, which throws, as JetBrains Client's does for a remote process.
- `LocalTerminalTtyConnector` is JetBrains Client's class of that name over JediTerm's `ProcessTtyConnector`. Closing a tab runs `kill -HUP <pid>` through IJent and waits 5 s, then `KillProcess`, as `terminateRemotePosixProcess` does.
- `TerminalTab` now takes any `TtyConnector`; the rd session's wiring moved to `bindRdSession`.
- `TerminalSessions.open` starts the shell through IJent when `RdProtocolEelMachine.channel` is set. Otherwise it opens the classic rd session and logs "IJent: not connected, the terminal opens a classic session". A start that fails also falls back, with "IJent: the shell didn't start, …" in the log.
- Step 4's start options are the backend user's login shell (`GetUserLoginShell`), `TERM=xterm-256color`, no folder, at the view's size. Step 5 replaces them with `configureStartupOptions`.

Tests (`IjentTerminalTest`, 4, against a local gRPC server that answers as IJent):

| Test | Checks | Fails without |
|---|---|---|
| `theShellStartsWithItsOptionsAndItsOutputReachesTheTab` | argv, folder, env, PTY 120×30 sent; output on the tab's screen; keys on stdin | the PTY rows (break-checked) |
| `aResizeSendsResizePty` | `ResizePty {pid 4711, 100, 40}` | the connector's resize (break-checked) |
| `theExitStatusReachesTheTabAndClosesIt` | `SIGKILL` → "the shell exited with 137", tab gone | the 128 offset (break-checked) |
| `closingTheTabSendsSighup` | `kill -HUP 4711` started, no PTY | the `kill` call (break-checked) |

Live check against the scratch backend on 6010, through `hotRunAgent` with scratch folders:

| Action | Result |
|---|---|
| Open the Terminal tool window after "IJent: connected" | "Terminal IjentSession#… started: [/bin/zsh] through IJent, pid 65617"; the user's zsh prompt shows |
| `echo ijent-ok $((6*7)); stty size` | `ijent-ok 42`, `10 141` (the view's grid) |
| Drag the tool window taller, `stty size` | `19 141`: the resize reached the PTY |
| Second tab, then its × | "removed", then "the shell exited with 1"; pid 66731 gone (SIGHUP) |
| `exit 3` in the first tab | "the shell exited with 3", the tab closed, pid 65617 gone |
| Same run with the channel forced to null (an uncommitted edit, since restored) | "IJent: not connected, the terminal opens a classic session", then the classic tab works (`classic-ok 42`) |

Seen in the live check, left for later steps:
- The IJent shell starts in IJent's own folder (the backend's working folder, here `~/Files/XFlow/Claude`), not the project. Step 5 passes `startingDirectory`.
- An IJent tab is titled "Local", where the classic tab shows the folder (`..ve492/project`). The title is step 7's.
- The first tab opens when the project binds. When IJent isn't connected by then, that first tab is a classic one. Step 7 decides whether to wait, as JetBrains Client does.

## Addendum (2026-12-21, 20:01 IST): the classic terminal is deprecated, kept as the fallback

By the user's request, the classic-terminal code (`RdTerminalSession` over `solution.terminalModel`, JetBrains Client's `ThinClientTerminalHost` path) is marked `@Deprecated` at the default WARNING level: `RdTtyConnector`, `bindRdSession`, `TerminalSessions.openClassic`, `sessionId` and `newClientSession`. They share one message, `CLASSIC_TERMINAL_DEPRECATION` in `RdTtyConnector.kt`.
- It is kept, not removed, because it is the only terminal when IJent can't deploy or connect: a backend without `IjentDeployRemoteApi`, a machine IJent doesn't run on (Termux isn't checked), or a failed shell start (section 6, question 3). Sessions the backend opens itself (`origin = Host`, e.g. Open in Terminal) also still arrive this way until step 7.
- The build doesn't treat warnings as errors, so the call sites carry no `@Suppress`; `compileKotlinJvm` shows 7 warnings for them.

## Addendum (2026-12-21, 20:21 IST): step 5 built and checked live

**Source of the integration scripts.** The scripts are copied into `compose/src/commonMain/resources/shell-integrations/`. They come from intellij-community 263.7307.200, `plugins/terminal/resources/shell-integrations` (local copy: `/Users/safeuq/Files/Libraries/intellij-community-263.7307.200`). `diff -r` against JetBrains Client 263.7307.200's shipped `plugins/terminal/shell-integrations` shows no difference. Desktop and Android read the same copy as classpath resources.

The classpath can't list a folder, so `shell-integrations/index.txt` lists the 20 files. When the version changes, copy the folder again from the new sources and run this inside the folder to rebuild the list:

```
find . -type f ! -name index.txt | sed 's|^\./||' | LC_ALL=C sort > index.txt
```

**What JetBrains Client does on a start.** These come from a scratch JetBrains Client run against my backend (own config paths, terminal debug log; env values masked, the log deleted after reading). A new tab started:
- command `[/bin/zsh, --login, -i]`, in the project's folder on the backend;
- after uploading the `zsh` folder to an IJent temp folder (`/var/folders/…/T/6uel9N`), which took 205 ms;
- with these env keys: `PATH`, `SHELL=/bin/zsh`, `JETBRAINS_INTELLIJ_ZSH_DIR=<tmp>`, `ZDOTDIR=<tmp>/zdotdir`, `INTELLIJ_TERMINAL_COMMAND_BLOCKS_REWORKED=1`, `FIG_TERM=1`, `PROCESS_LAUNCHED_BY_CW=1`, `PROCESS_LAUNCHED_BY_Q=1`, `TERM=xterm-256color`, `COLORTERM=truecolor`, `TERMINAL_EMULATOR=JetBrains-JediTerm`, `TERM_SESSION_ID=<uuid>`, `LC_CTYPE=UTF-8`, `SSH_AUTH_SOCK`.

IJent's minimal env was only `{PATH, SHELL}`. `SSH_AUTH_SOCK` is not in the community sources, so the backend's `customizeExecOptions` adds it.

IJent's `GetEnvVariables` answers each variable as the bytes `KEY=VALUE`. They are split at the first `=`, and a line with no `=` is skipped with a warning. This is from `GrpcIjentExecApiDelegate.makeEnvironmentVariablesDeferred` in the 263.7307.200 `intellij.platform.ijent.impl.jar`.

What was built (compose, `session/terminal`), named after the JetBrains Client classes:
- `ReworkedLocalTerminalRunner.configureStartupOptions` runs `LocalTerminalDirectRunner`'s steps in order:
  1. `LocalOptionsConfigurer`.
  2. `LocalShellIntegrationInjector`. The "Shell integration" option defaults to on, and Ideate has no settings page for it.
  3. `applyExecOptionsCustomizers`.
  - `TerminalPSReadLineUpdateUtil` does nothing for another machine, so it is left out.
  - A new tab's base options are empty, as in `startTerminalProcess`.
- `LocalOptionsConfigurer` picks the folder, the command and the env:
  - The folder: the requested folder if it is a folder there (or a file's folder). Otherwise the saved starting folder, then the project's folder (`RdCodeWithMeProject.hostProjectBasePath`), then the user's home. Ideate has no `TerminalWorkingDirectoryCustomizer`s.
  - The command: the shell path, or `findDefaultShellPath`, which takes the first regular file among the minimal env's `SHELL`, `/bin/zsh` on a Mac and `/bin/bash`, else `/bin/sh`. `LocalTerminalStartCommandBuilder.convertShellPathToCommand` then adds `--login -i` for bash, zsh and fish.
  - The env, as `getTerminalEnvironment` builds it, in this order:
    1. the minimal env, with `EnvironmentRestorer` putting back each `INTELLIJ_ORIGINAL_ENV_<NAME>`;
    2. the terminal's own variables;
    3. `LC_CTYPE=UTF-8` on a Mac. The `terminal.character.encoding` advanced setting has no page in Ideate, so its default is used, with a `shortcut:` comment;
    4. the user's env.
- `LocalShellIntegrationInjector` uploads the shell's folder (`bash/`, `zsh/`, `fish/` or `powershell/`) once per IJent channel:
  - The calls are `CreateTemporaryEntry` (a folder, deleted on exit), then `OpenFile` with `createParents`, `Write` (repeated until every byte is written) and `CloseFile`.
  - On a later start, the cached folder is checked with `stat`. If its file is gone, for example after a temp cleanup, the folder is uploaded again, as `incrementalWalkingTransfer` would do.
  - It then changes the command and env, as in JetBrains Client:
    - bash: `--rcfile <tmp>/bash-integration.bash` instead of `--login`, plus `LOGIN_SHELL=1`;
    - zsh: `ZDOTDIR` and `JETBRAINS_INTELLIJ_ZSH_DIR`;
    - fish: `--init-command=source …`, with no command blocks;
    - PowerShell: `-NoExit -ExecutionPolicy Bypass -File …`.
  - A failed upload logs "Terminal: unable to upload shell integration …" and the shell starts without the integration, as in JetBrains Client.
- Two kernel calls were added, both with the project's id:
  - `TerminalProjectOptionsRemoteApi.getProjectOptions` (`SearchKernel.terminalProjectOptions`);
  - `TerminalExecOptionsCustomizationRemoteApi.customizeExecOptions` (`SearchKernel.customizeTerminalExecOptions`).
  - Without a project kernel, the options stay as they are, as in JetBrains Client when the service isn't there.
- The project options are read at every start. JetBrains Client copies them once (`TerminalProjectOptionsMigration`) into its own settings, which Ideate doesn't have. This is not a deviation: the shell gets the same path, folder and env (head, 2026-12-21).
- D19 (decided by head): paths in the shell command are checked and expanded on the backend's machine, not on the client's disk. The shell path is checked with IJent `stat`, and `~` in a user's `--rcfile` is expanded with IJent `getUserHome`. Example values are in `docs/deviations.md`.
- `IjentChildPtyProcessAdapter.userLoginShell`, step 4's shortcut, is removed.
- Android: AGP leaves hidden files out of the APK by default (`**/.*` and `**/.*/**` in its default packaging excludes, AGP 9.3.0 `PackagingOptionsUtilsKt`). So `zsh/zdotdir/.zshenv`, `.zshrc`, `.zprofile` and `.zlogin` were missing, and `:android:checkApkResources` failed on them. `android/build.gradle.kts` now removes those two patterns. The APK gains only those four files (395 bytes): before and after builds of the same commit compared entry by entry.

Tests: `ReworkedLocalTerminalRunnerTest` has 11 tests. They run against a local gRPC server that answers IJent's `stat`, `getUserHome`, `getEnvVariables` and file calls for a Mac backend. Its `Write` takes at most 1,000 bytes per call, so the writer has to loop.
- A new tab matches the recorded JetBrains Client start: the same argv, folder and env keys, `ZDOTDIR` inside the uploaded folder, and `.zshenv` byte for byte the bundled file.
- The others cover: one upload per IJent; bash `--rcfile`; fish with no command blocks; the spaced shell path (D19); `~` expanded with the backend's home (D19); the project's options; `EnvironmentRestorer`; a failed upload; the backend's customization; and command splitting and quoting.
- Break-checks: each change below made the named test fail, and each change was then undone.

| Change | Test that failed |
|---|---|
| Shell path checked on the client's disk | `aSpacedShellPathOnTheBackendStaysOneArgument` |
| `~` expanded with the client's home | `aUsersRcfileExpandsWithTheBackendsHome` |
| `restoreOverriddenVars` not called | `aNewTabStartsAsJetBrainsClientDid` |
| a single `Write` per file | `aNewTabStartsAsJetBrainsClientDid` |
| no cache | `theScriptsUploadOncePerIjent` |
| command blocks set for fish | `fishGetsAnInitCommandWithoutCommandBlocks` |

**Live check (desktop, my backend on port 6010).**
- The log showed "Terminal: shell integration zsh uploaded in 161ms", then "started: [/bin/zsh, --login, -i] through IJent".
- In the tab:
  - `pwd` printed the project's folder.
  - `TERMINAL_EMULATOR=JetBrains-JediTerm`, `LC_CTYPE=UTF-8`, and `SSH_AUTH_SOCK` was set (from the backend's customization).
  - `whence -w __jetbrains_intellij_command_preexec` printed `function`, so the integration loaded.
  - The user's own zsh setup ran too: their prompt and startup output showed.
- `INTELLIJ_TERMINAL_COMMAND_BLOCKS_REWORKED`, `ZDOTDIR` and `JETBRAINS_INTELLIJ_ZSH_DIR` read empty inside the shell. That is expected: the scripts unset them once they have loaded (`command-block-support-reworked.zsh` line 4, `zsh-integration.zsh` line 66, and `ZDOTDIR` is put back to the user's own in `source-original.zsh`).

## Addendum (2026-12-21, 20:36 IST): step 6 built and checked live

What was built (compose, `session/terminal`), named after the JetBrains Client classes:
- `TerminalShellIntegrationController` (`TerminalShellIntegrationController.kt`) is JetBrains Client's class of that name. It parses the OSC 1341 commands of the integration scripts, which JediTerm hands over split at `;`. For example, `ESC ] 1341 ; command_finished ; exit_code=0 ; current_directory=2f70726f6a656374 BEL` gives `commandFinished(…, 0, "/project")`. Values are hex of UTF-8 bytes, decoded with `java.util.HexFormat` as there (Android has it from API 34, Ideate's `minSdk`).
  - The events are passed to a `TerminalShellIntegrationEventsListener`, JetBrains Client's interface of that name.
  - As there, a `command_finished` with no `command_started` before it is dropped.
  - An unknown or broken event is logged ("Terminal: unknown shell integration event …"), not thrown into JediTerm's thread.
- `addWorkingDirectoryListener` is the shell-integration half of JetBrains Client's (`TerminalWorkingDirectoryTracker.kt`): the folder from `initialized` and `command_finished`. The other half asks the OS for the process's folder, and JetBrains Client's `ProcessInfoUtil.doGetCwd` returns null for an `IjentChildPtyProcessAdapter` ("Use shell integration instead"), so an IJent shell has only this source there too.
- `TerminalTab` installs the controller with JediTerm's `addCustomCommandListener`, as `createJediTerminalSession` does. It sends `TerminalHyperlinksInputEvent.WorkingDirectoryChanged{workingDirectory}` to the links session before the output, as `trackOutputModelChanges` does:
  - The first folder is awaited for up to 5 s before any `ContentUpdated` is sent. After 5 s without one, the output goes anyway.
  - After that, each change is sent once, before the next content update. The same folder again is not sent.
  - Only a shell started with the integration (`ShellStartupOptions.shellIntegration`) waits. A shell without it (a failed upload, or a classic session) would never send a folder, so its output isn't held back.

Tests:
- `TerminalShellIntegrationControllerTest` (2): the folder from `initialized` and `command_finished`, including a non-ASCII one, and a `command_finished` with no command; unknown and broken events are logged.
- `IjentTerminalTest` (3 new, 7 in all, against the fake IJent with a fake links session):
  - `theShellsFolderReachesTheLinksBeforeTheOutput`: output printed before `initialized` waits; the first event is `WorkingDirectoryChanged`.
  - `aCommandThatChangesTheFolderSendsItAgain`: `ls` with the same folder sends no folder; `cd sub` sends `/project/sub`.
  - `withoutTheIntegrationTheOutputIsNotHeldBack`.
- Break-checks: each change below made the named test fail, and each change was then undone.

| Change | Test that failed |
|---|---|
| no wait for the first folder | `theShellsFolderReachesTheLinksBeforeTheOutput` |
| no `addCustomCommandListener` | `theShellsFolderReachesTheLinksBeforeTheOutput`, `aCommandThatChangesTheFolderSendsItAgain` |
| the same folder sent again | `aCommandThatChangesTheFolderSendsItAgain` |
| wait even without the integration | `withoutTheIntegrationTheOutputIsNotHeldBack` |
| `command_finished` without a command kept | `theFolderComesFromInitializedAndCommandFinished` |

**Live check (desktop, my backend on port 6010), with a temporary log line that was removed before the commit:**

| Time | Typed | Sent to the links session |
|---|---|---|
| 20:35:41.582 (1.1 s after the start) | nothing, first prompt | `WorkingDirectoryChanged <scratch>/live492/project` |
| 20:35:48.635 | `cd src` | `WorkingDirectoryChanged <scratch>/live492/project/src` |
| (none) | `ls` | nothing |
| 20:35:52.766 | `cd ..` | `WorkingDirectoryChanged <scratch>/live492/project` |

The backend logged no `Failed to parse path` (`TerminalHyperlinkFilterContextImpl`).

**Finding: in 263, file paths are invisible links, so none show yet.**
- Typed live: `echo $PWD/Main.java:1 https://example.com Main.java:1` in `src`. Only the URL showed as a link.
- Why: in 263 the backend's file-path filter is `TerminalGenericFileFilter`. It makes **invisible** links (`createInvisibleLink`), and with `terminal.hyperlinks.on.hover` (default true) only for the line under the mouse (`TerminalHoverHyperlinkFilterProvider`, `FrontendInvisibleHyperlinksProcessing`). That is true for absolute paths too.
- Relative paths are resolved from `TerminalHyperlinkFilterContext.currentWorkingDirectory`, which `WorkingDirectoryChanged` sets. So step 6 gives the folder those links need, but they appear only once invisible, hover-found links are built (#492, the invisible-links row).

## Addendum (2026-12-21, 20:43 IST): step 7 research, what JetBrains Client does with tabs

All from intellij-community 263.7307.200 (`plugins/terminal/frontend`), the JetBrains Client 263.7307.200 jars (read only), and the workspace file of the scratch JetBrains Client run of 15:44 (`jbc492/config/workspace/<project id>.xml`).

**Where the tabs are kept.** In 263 the tab list is kept on the client, not the backend: `TerminalTabsStorage` is a project service stored in `PRODUCT_WORKSPACE_FILE`, the same workspace file whose editor tabs Ideate already reads and writes (`JetBrainsWorkspace`). The scratch run wrote:

```
<component name="TerminalTabsStorage">
  <option name="tabs">
    <TerminalSessionPersistedTab name="Remote" workingDirectory="/$tcp.ij/rd-<uuid>-posix<scratch>/live492/project" processType="SHELL">
      <option name="envVariables"><map /></option>
    </TerminalSessionPersistedTab>
    <TerminalSessionPersistedTab name="Remote (2)" workingDirectory="…same…" processType="SHELL">…</TerminalSessionPersistedTab>
  </option>
</component>
```

- Fields (`TerminalSessionPersistedTab`): `name`, `isUserDefinedName` (left out when false), `shellCommand`, `workingDirectory`, `envVariables`, `processType`.
- `workingDirectory` is the shell's current folder (from OSC 1341, step 6) when known, else the folder it was started in (`computePersistedTab`). It is kept as the eel path: `/$tcp.ij/` (`TcpEelConstants.TCP_PATH_PREFIX`), then the machine's name `rd-<uuid>-posix` (`RdEelConsts.internalName(rdMachineId)`, `RdProtocolEelMachineHolder.getOrCreate`), then the backend's path. `rdMachineId` is sent by the backend: the protocol root extension `HostInfoModel.hostIdeInfo.rdMachineId` (`intellij.platform.split.protocol.jar`, read by `FrontendRdEelInitializer`). It is stable: a temporary log printed `23888a6f-a97e-4246-b9a9-20a835ed6667` at 20:51, the same id JetBrains Client stored at 15:44, with several backend restarts in between. It is also the first part of the backend's project id (`23888a6f-…:3MDuM4gn…`, see `OpenEditors`). JetBrains Client accepts a stored path only when its machine id equals the current one (`RdEelMachineResolver.isExpectedMachineId`, `RdEelTransportRegistry.checkHost`); Ideate does the same, so a tab stored against another backend machine is not restored with that folder.
- The list is saved again 300 ms after any tab is added or removed, or a title or folder changes (`installTerminalTabsPersistence`, `sample(300.milliseconds)`).

**`getStoredTabs` is a one-time move, not the restore.** `TerminalTabsStorageRemoteApi.getStoredTabs(projectId)` returns the tabs an older backend kept. `TerminalTabsStorageMigration.getBackendTabsOnce` calls it once per project. It skips a new project and a missing backend connection, waits at most 2 s, and then sets the project property `terminal.tabs.storage.migrated.from.backend.2026.2` so it never asks again. Backend folders are turned into the eel path form above.

**Restore.** On the first show of the Terminal tool window (`onToolWindowShown`), the stored tabs are added as pending tabs before any open tab. A pending tab shows its name only, and its shell starts when it is first selected (`installPendingTabsBuilding`). Only the selected one starts right away. If the window is still empty after that, one new tab opens. Ideate already opens its first tab at that point (`TerminalToolWindow`'s `LaunchedEffect(state.terminalsReady)`).

**Title.** `TerminalTitle.buildTitle` gives the user's name for the tab, else the program's title (OSC 0/2, cut to 30) while a command runs, else the default name. The defaults are `showApplicationTitle = true` and `WHEN_COMMAND_RUNNING`. "Command runs" means the shell integration is between `command_started` and `command_finished` (`isCommandRunning`, `titleStateFlow`). The default name is `TerminalOptionsProvider.tabName`: "Remote" in split mode ("Local" only in a monolith), made unique as "Remote (2)", "Remote (3)", … (`createDefaultTabName`, `UniqueNameGenerator`).
- Ideate's IJent tab is titled "Local" and ignores the program's title (`setWindowTitle` does nothing). Both differ from JetBrains Client.

**The rd sessions map stays bound.** JetBrains Client 263 still binds `ThinClientTerminalHost` to `solution.terminalModel` on every project (`ThinClientTerminalSessionListener.projectSessionInitialized` → `bindWithModel`). It opens a tab for each session that doesn't start with its own client id, which is the backend's sessions (`origin = Host`). IJent tabs were never in that map. So the plan's "drop `TerminalSessions.bind` for IJent sessions" means nothing to drop: `bind` stays for the backend's sessions, as in JetBrains Client.

**The first tab and IJent.** In JetBrains Client the reworked terminal's start waits for the backend's eel machine, with no time limit and no classic fallback. Ideate opens a classic tab when IJent isn't connected yet at the first tab. Step 7 makes the first tab wait until IJent either connects or fails. Each failure already logs "IJent: … failed, the terminal keeps its classic session", and only after a failure does the classic tab open (the fallback the user asked to keep).

**Step 7 work list, in order:**
1. IJent tab title: default "Remote", "Remote (2)", … plus the program's title while a command runs. `TerminalTitle.kt` keeps `terminalTabTitle`.
2. The first tab waits for IJent's outcome (`RdProtocolEelMachine` gets an outcome future completed on connect and on every failure).
3. `TerminalTabsStorage` in `JetBrainsWorkspace` (read and save, the XML above). Saved 300 ms after changes.
4. Restore on the first show as pending tabs, started when first selected. The one-time `getStoredTabs` move is guarded by the same property.
5. Tests for each, break-checked; a live check with a restart.

## Addendum (2026-12-21, 21:00 IST): step 7, part 1 built (title and the first tab's wait)

Head's answers to the step-7 questions:
1. Keep the tabs as JetBrains Client does, in `TerminalTabsStorage` in the workspace file `JetBrainsWorkspace` already shares, so the two restore each other's tabs. The machine id is stable (see the research addendum), so the stored `/$tcp.ij/rd-<uuid>-posix…` paths match.
2. No timer on the wait, as JetBrains Client. Each step under it must end on its own, and the tab shows JetBrains Client's waiting state meanwhile.
3. The one-time `getStoredTabs` move is copied as is, with the same property in the workspace file's `PropertiesComponent`.

**Title (work list item 1).** An IJent tab's default name is "Remote", then the first free "Remote (2)", "Remote (3)", … among the open and waiting tabs (`uniqueTabName` in `TerminalTitle.kt`, as `TerminalTitleUtils.createDefaultTabName`). The program's title (OSC 0/2) shows only between `command_started` and `command_finished` (`TerminalTab.updateClientTitle`). A classic tab keeps the backend's `title` property.

**How each step under the wait ends (work list item 2).** `RdProtocolEelMachine.outcome` is a `CompletableFuture<IjentMachine?>`:

| Step | Ends with | Outcome |
|---|---|---|
| `deployIjent` call | the backend's answer, or a failure (the call throws) | connect, or null |
| `deployIjent` job cancelled (the kernel's scope ends with the project, before the connection) | `invokeOnCompletion` with a cause | null |
| the port forward | made by the backend inside the deploy call (`Started port forwarding session` comes before the answer) | part of the call |
| the handshake (`IjentInfo`, `SetParentProcessToWatch`) | each call has a 30 s deadline | the machine, or null |
| no kernel id for the project (no deploy) | `unavailable("the project has no kernel id")` | null |
| the connection closes | `lifetime.onTerminationIfAlive` | null |

So no step can wait forever, and none needed its own limit.

**The waiting state.** JetBrains Client shows no message or spinner: `createTerminalView` puts the tab with its empty output editor in place at once, and the session's start blocks in `eelDescriptor.toEelApi()` (`terminalStartup.kt`) until the machine is there. Ideate does the same: `TerminalSessions.open` adds a pending tab (`TerminalTabState(id, "Remote", TerminalScreen.EMPTY)`) at once, then waits for `outcome` on its own thread. With a machine, the shell starts in that tab (same id); with null, the pending tab goes and a classic session opens, which the log says. Closing a pending tab removes it, and nothing starts when the deploy ends. The view measures the empty screen meanwhile, so the shell starts at the view's size, as JetBrains Client's `calculateSizeFromComponent`.

**Tests**, each break-checked (the mutation made the named test fail):
- `IjentDeployTest.eachWayTheDeployEndsEndsTheWait`: connected, another IJent, no kernel, the session closing, and a lifetime already ended.
- `TerminalFirstTabTest`: the pending tab shows, a second one is "Remote (2)", null opens a classic session, closing while waiting starts nothing.
- `TerminalTitleTest.aNewTabTakesTheFirstFreeName`, `IjentTerminalTest.theTabsAreNamedRemoteThenRemoteTwo` and `theProgramsTitleShowsOnlyWhileACommandRuns`.
- The deploy's own `onFailure` line has no test: it needs a `SearchKernel`; the job-cancelled path next to it is the same one-line completion.

**Live check** (backend on 6010, desktop app): IJent deployed at 20:59:18.859, connected at 19.211, and the first tab started through IJent at 19.580, titled "Remote". No "IJent: not connected" line; before this change the first tab at startup opened classic.

Still to build in step 7: the tab storage, the restore as pending tabs, and the one-time move (work list items 3 and 4).

## Addendum (2026-12-21, 21:52 IST): step 7, part 2 built (tab storage, restore, the one-time move)

Head's answers to the two deviations (2026-12-21): writing on change is approved as **D20**, which covers the editor tabs, layout and tool window options too, since none of them had an entry. Waiting on a background thread with no modal is approved as **D21**, with the tabs' loading state shown during the move, not an empty window. Both are in `docs/deviations.md`.

**Storage (work list item 3).** `JetBrainsWorkspace.readTerminalTabs` / `saveTerminalTabs` read and write `TerminalTabsStorage` in the same workspace file as the editor tabs, in JetBrains Client's format (the XML in the research addendum). Defaults are left out (null fields, and `isUserDefinedName` false), `shellCommand` is written as `<option value="…"/>` items, and the component is removed when there are no tabs. `readProjectProperty` / `saveProjectProperty` keep the move's flag in the project's `.idea/workspace.xml` `PropertiesComponent`. That is JSON in CDATA (`{"keyToString": {"terminal.tabs.storage.migrated.from.backend.2026.2": "true", …}}`); the other keys stay, and an older file's `<property name value>` elements are read too. `TerminalTabsStorage` (session/terminal) is JetBrains Client's class: the first read loads the state, or the moved tabs when the move gives any; it writes only on change (D20). The JDK's DOM writer puts attributes in name order (`name`, `processType`, `workingDirectory`), where JetBrains Client keeps field order. XML readers look attributes up by name, so the two still read each other's files.

**Saving.** `TerminalSessions` keeps each tab's requested options, as `TerminalSessionPersistedTab(name, envVariables = {}, processType = SHELL)`, and saves 300 ms after a tab is added, closed or renamed, or its folder changes. The folder is the shell's current one when known (OSC 1341), as `/$tcp.ij/rd-<rdMachineId>-posix<path>`. Saving starts only after the first show's restore, so a tab opened before or during it can't write over the stored tabs. It stops when the project's lifetime ends, so tabs closing with the project don't empty the store. Classic tabs are not stored; the backend restores them itself.

**Restore (work list item 4).** `TerminalToolWindow` calls `ClientSession.terminalToolWindowShown` once the terminals are ready, which is JetBrains Client's `onToolWindowShown`. That runs `TerminalSessions.toolWindowShown` on a thread of its own. The first time, it restores the stored tabs, placed before any open tab. Each one shows its stored name and an empty screen, and starts only when first selected (`TerminalTabSelection` → `ClientSession.selectTerminal` → `TerminalSessions.select`, as `installPendingTabsBuilding`). A restored tab starts with its stored shell command, env and folder; a folder stored on another machine is dropped and logged, as `RdEelMachineResolver.isExpectedMachineId`. If the window is empty while the stored tabs load (D21), a waiting tab "Remote" shows. The restored tabs replace it in one change, or it starts as the new tab when there are none. Restored tabs keep the selection; with none, the first of them is selected.

**The move.** `TerminalTabsStorageMigration.getBackendTabsOnce` is JetBrains Client's. If the flag is set, it returns nothing. Without a kernel connection, it sets the flag and returns nothing. Otherwise it calls `TerminalTabsStorageRemoteApi.getStoredTabs(projectId)` (a new `TerminalTabsStorageApiDescriptor` on the kernel), waits at most 2 s, and sets the flag whatever the result. The backend's folders become `/$tcp.ij/rd-<id>-posix<path>`. Only the count is logged, because a tab's env can hold secrets.

**Two bugs found live, each fixed with a test:**
- *Both restored tabs started.* For one frame after the restore, the window showed its fallback (the last tab) before the selection effect picked the first, and the start was keyed on the shown tab. Now `TerminalTabSelection` keys the start on the settled `selectedId`, and closing the selected tab selects the shown one, which then starts. `TerminalTabSelectionTest` covers both. Keying on the shown tab fails both tests; without the move on close, the close test fails.
- *The first restored tab lost its folder* ("the stored folder isn't on this backend's machine", although it was). `protocol.hostInfoModel` is an rd extension made on first access (`getOrCreateExtension`, per `javap`). It was first accessed only when a tab started, off the rd thread, and that first read was empty; a second tab a moment later read the id. It is now made in `createModels`, as `FrontendRdEelInitializer` reads it on connect, and `ClientSession.rdMachineId` reads that model. `HostMachineIdTest` checks the id is there at the first read off the rd thread. **That test does not fail without the fix:** `FakeBackend`'s wire delivers at once, so the late model still gets the value in time. The fix is shown by the live run below.

**Tests**, each break-checked (the mutation made the named test fail):
- `TerminalTabsStorageTest`: the move runs once and its tabs replace the stored ones (mapped paths, written); no connection, a failure, and a 2 s timeout each set the flag (the flag set outside `finally` fails it); a stored folder is used only on its own machine (dropping the machine check fails it).
- `TerminalTabsRestoreTest`: stored tabs come back and start when first selected (no start on select fails it); restored tabs go before open ones; a waiting tab shows while they load (no waiting tab fails it); with no stored tabs the waiting tab is the new tab; nothing is saved before the restore; a tab opened during the restore keeps the stored tabs (no `persisting` gate fails it); a closed tab leaves the store; the project closing keeps the store (no lifetime check fails it).
- `JetBrainsWorkspaceTest`: reads JetBrains Client's stored tabs (as written at 15:44, plus a renamed tab with a command and env) and writes them back; defaults are left out (writing `isUserDefinedName="false"` fails it); the editor tabs stay; no tabs removes the component. A project property keeps the other keys and reads the older `<property>` form.
- `TerminalTabSelectionTest`, `HostMachineIdTest`: above.

**Live check** (backend on 6010, desktop app, `-PjetbrainsConfig=<ui-scratch>/run-ijent/jb`):
1. First run, 21:43: the move ran once (`migrated tabs: 0`), the flag was written, and the first tab started through IJent. `cd src` in it, then `+`: the store held "Remote" at `…/live492/project/src` and "Remote (2)" at `…/live492/project`, both `/$tcp.ij/rd-23888a6f-…-posix…`.
2. Backend and app restarted, 21:44 (before the two fixes): both tabs came back, but both started, and the first one to start logged the folder message.
3. Backend and app restarted, 21:51 (with the fixes): "2 stored tabs restored", one start only, "Remote" in `…/project/src`; selecting "Remote (2)" started it at 21:51:32.98 in `…/project`. No folder message.

Not checked: JetBrains Client reading a store Ideate wrote. That needs a scratch JetBrains Client run, cleared with the other sessions first.

## Addendum (2026-12-21, 21:56 IST): `HostMachineIdTest` does fail without its fix

The part 2 addendum says `HostMachineIdTest` does not fail without the `hostInfoModel` fix. That was wrong: the break-check was incomplete. It changed only `ClientSession.rdMachineId` to read `luxProtocol?.hostInfoModel` at the time of the read, and left `hostInfo = protocol.hostInfoModel` in `createModels`, so the client still created the model early. With that line also removed, the model exists only from the late read, and `theMachineIdIsThereAtTheFirstRead` fails with `expected: <23888a6f-a97e-4246-b9a9-20a835ed6667> but was: <null>`. That is the live failure. The fake backend sends the id only once the client's model exists (`connected`), and that takes a round trip through the backend's scheduler, so the read that creates the model finds it empty. No change to `FakeBackend` is needed.

## Addendum (2026-12-21, 23:34 IST): a restored tab's shell started at 80 × 24

Seen live: in a restored "Remote" tab, `stty size` printed `24 80` in a view about 150 columns wide, so every line wrapped at column 80 and the right half of the terminal stayed empty.

Cause: the terminal view sends its size once (`LaunchedEffect(tab.id, actions, columns, rows)` in `TerminalView`), and for a restored or waiting tab that happens before the tab has started. `TerminalSessions.resize` looked the tab up first and returned when it wasn't there, so `lastSize` was never saved. When the tab was then selected, `newTabOptions` used the `TermSize(80, 24)` default.

Fix: `resize` saves `lastSize` before looking up the tab. Test: `IjentTerminalTest.aSizeSentBeforeTheTabStartsIsTheStartSize` fails without the fix (it gets `columns=80, rows=24`) and passes with it. `newTabOptions` is now `internal` so the test can read the start size.

## Addendum (2026-12-21, 23:40 IST): the 80 × 24 start had a second cause

With 0c2f49fd in place, the live run still showed `stty size` = `24 80` in the selected restored tab. The tab starts at once when the tool window opens: `start` makes the start options with `lastSize` as it is then (often still unset), and the shell integration upload plus `StartProcess` take about half a second. A size the view sends during that time saves `lastSize` but finds no tab, and nothing sends it on later.

Fix: `openIjent` applies `lastSize` once the tab is in `tabs`, as `bind` already does for a backend session. `TerminalTab.resize` does nothing when the size is unchanged, so a start that already had the right size sends no `ResizePty`. Test: `IjentTerminalTest.aSizeSentWhileTheShellStartsReachesIt` fails without the fix (no `ResizePty` arrives) and passes with it.

## Addendum (2026-12-21, 23:46 IST): invisible file links on the hovered line (#492 row 62)

JetBrains Client finds file-path links only for the line under the mouse (`terminal.hyperlinks.on.hover` = true in 263). Ideate now does the same, copying `FrontendInvisibleHyperlinksProcessing.kt` (`InvisibleHyperlinksOnHover`):

| JetBrains Client | Ideate |
|---|---|
| `hoverState` = (hovered line, `modCount`), `collectLatest` | `TerminalHyperlinksDocument.hover` / `hoverRequest`; the kernel side uses `collectLatest` (`SearchKernel.terminalHyperlinks`) |
| `TerminalHoverLineRequest(text, startOffset, id, retainedIds)` | the same JSON, `startOffset` absolute (`discardedChars` + offset in the document) |
| `TerminalHyperlinksSessionRemoteApi.findInvisibleHyperlinks` | the same rpc call; the reply goes back as `ideate.InvisibleHyperlinksFound` |
| lines of the last `HOVER_CACHED_LINES` = 50 hovers kept, all dropped on a text change | `cachedLines`, cleared when `update` sees changed text |
| a reply for an older `modCount` dropped | the same, and a reply whose id isn't the pending request's |
| results overlapped by an OSC 8 link dropped (`isOverlappedBy`) | `terminalShownLinkSpans` drops them by id |
| invisible: plain until hovered, `getDefaultHoveredLinkAttrs` on hover, link style while Cmd is held; Cmd-click follows | `TerminalHyperlink.invisible`; the same styles; a plain click does nothing, Cmd-click calls `handleHyperlinkClick` |

Tests (each fails with its check removed; break-checks L1–L8): `TerminalHyperlinksTest.hoveringALineAsksForItsInvisibleLinks`, `hoveredLinesAreKeptUpToTheLimit`, `aStaleReplyIsDropped`, `TerminalScreenTest.anOsc8LinkHidesAnInvisibleLinkUnderIt`.

Live check (compose-control): `echo Main.java:1 x $PWD/Main.java:1` in a Remote tab with its folder at `src`. Hovering the output line sent one request; the backend answered with two invisible links, one for each path. The hovered absolute path is underlined. A plain click opened nothing. Cmd-click opened `Main.java` at `1:1` (an editor tab named `Main.java` in the semantic tree).

As in JetBrains Client, the hover style is worked out on a mouse move (`EditorHyperlinkInteraction.linkHovered` is called from the mouse-motion listener). So a link that arrives for a still pointer shows its style on the next move.

The live check also showed that the view gets events from two pointers (the agent's and the real cursor resting over the window), which clear each other's hover. That is a property of the test setup, not of the app. Still separate: the "Open ⌘Click" hint (row 59) and links on the alternate screen.

## Addendum (2026-12-21, 23:54 IST): #499, the test gRPC servers could lose their clients to another program

`IjentTerminalTest` and `ReworkedLocalTerminalRunnerTest` sometimes failed on the first gRPC call of a test, only in a full suite run. The terminal tests alone passed 15 runs of 15. The full suite failed on its first run, with a second form of the same failure:

| Run | Test | Failure |
|---|---|---|
| #499 report | `IjentTerminalTest.theExitStatusReachesTheTabAndClosesIt` | `INTERNAL: error in frame handler`, an `IOException` from grpc-okhttp's HTTP/2 frame reader (`Http2.java:599`) |
| full suite, 2026-12-21 | `ReworkedLocalTerminalRunnerTest.aSpacedShellPathOnTheBackendStaysOneArgument` | `UNAVAILABLE`, caused by `ConnectException: Operation timed out` after 7.8 s, connecting to `127.0.0.1:<the test server's port>` |

Cause: the fixtures started their servers with `OkHttpServerBuilder.forPort(0, …)`, which is `new InetSocketAddress(0)`: the wildcard address, a dual-stack `[::]` socket. The clients connect to `127.0.0.1`. On macOS another program can still bind `127.0.0.1` on that same port (Java sets `SO_REUSEADDR`), and the kernel then gives it the IPv4 connections. Checked with two sockets (Python, this Mac):

| Server bound to | Second bind of `127.0.0.1:<same port>` (`SO_REUSEADDR`) | Who accepts a connection to `127.0.0.1:<port>` |
|---|---|---|
| `[::]:50328` | succeeds | the second socket |
| `127.0.0.1:<port>` | `[Errno 48] Address already in use` | the server |

The kernel's free-port picker never hands out such a port by itself (0 hits in 3,000 binds in either order), so the other program must ask for the port by number. This Mac has many programs that do that on loopback: 13 `idea` and 12 `java` listeners during the check, and IntelliJ's built-in server, for example, tries 63342, 63343, … inside the free-port range. Whatever answers then either speaks something other than gRPC (the frame error) or doesn't accept (the connect time-out). The app itself is not affected: `ServerSocketWrapper.createListeningSocket` (port forwarding) binds `127.0.0.1`.

Fix: `loopbackServerBuilder` (jvmTest, `session/LoopbackGrpcServer.kt`) starts the test servers on `127.0.0.1`, port 0. `IjentTerminalTest`, `ReworkedLocalTerminalRunnerTest` and `IjentDeployTest` use it. Test: `LoopbackGrpcServerTest.anotherLoopbackListenerCannotTakeTheServersPort` binds a second `127.0.0.1` listener on the server's port with `reuseAddress`. It fails with the old `forPort(0, …)` (the bind succeeds) and passes with the fix.

## Addendum (2026-12-22, 00:02 IST): step 8, the IJent messages cut down to what Ideate reaches

The root `sliceUtilJars` task (`SliceUtilJars` in `build.gradle.kts`) now takes two inputs, `followedPrefix` and `classLimit`, and a second task, `sliceIjentProtoJar`, uses it on `ijent-proto.jar`. It starts from compose's compiled JVM classes and keeps every class under `com/intellij/platform/ijent/impl/proto/` they reach, following references inside that package. Desktop and Android now take the slice (`ijentProtoSliceFile`); the compose module still compiles and tests against the full jar.

| | Full `ijent-proto.jar` | Slice |
|---|---|---|
| Classes | 1,372 | 674 |
| Class bytes | 7.9 MB | 5.6 MB |
| Jar on disk | — | 1.85 MB |

The stub class `IjentGrpcGrpc` is reached, and its method descriptors name every service message, so the cut is about half and not more. That is the limit noted in item 2 of the 9.2 MB addendum.

Debug APK, packaged cleanly both times (`assembleDebug`, then `packageDebug --rerun`):

| | Before (origin/main f10062f2) | After |
|---|---|---|
| APK | 70,452,916 bytes | 69,650,220 bytes |
| dex, stored | 64,074,908 bytes | 63,258,652 bytes |
| Saving | | 802,696 bytes (dex −816,256) |

- Build check: the plan's "the APK grows by less than an agreed limit" has no agreed number. In its place the slice task fails when it keeps more than `classLimit = 720` classes, the same check as `SLICE_LIMIT` for the util slice. The agreed APK limit stays open (#492 row added).
- Reflection check: protobuf finds message classes by their dotted names. The dotted form `com.intellij.platform.ijent.impl.proto.` appears in the jar only inside `IjentGrpcGrpcKt$IjentGrpcCoroutineStub`, which Ideate does not use.
- `:android:compileDebugAndroidTestKotlin` and `:desktop:compileKotlin` pass against the slice; the Android test `IjentTlsTest` uses only the handshake messages.
- Live, desktop (app built from this change, scratch backend): "IJent: connected", and a new terminal tab started zsh through IJent and ran commands.
- IJent still adds about 8.4 MB to the APK (guava, protobuf-java, grpc). R8 or other cuts stay head's call, as before.
- In the same run, hover file links showed no underline and Cmd-click on `Main.java:3` left the caret at 1:1. That is not caused by the slice (links go through the Fleet kernel, not IJent); it is #500.

## Addendum (2026-12-22, 00:12 IST): #500, hover links and Cmd-click saw the tab as it was when the pointer first moved

Cause: `TerminalView`'s pointer handlers are `pointerInput(tab.id)` blocks. Compose starts such a block at its first pointer event and keeps it running until the key changes; a new composition with the same key and the same lambda class does not restart it (Compose 1.13, `SuspendingPointerInputModifierNodeImpl.update`). The blocks read `tab.screen`, `linkSpans` and `metrics` (through `linkAt`, `cellAt` and `top`) as plain values, so they kept the ones from the composition in which the pointer first moved over the tab.

| What the handler read | Effect |
|---|---|
| `linkSpans` from before the hovered line's links arrived | no underline on hover; Cmd-click found no link, the caret stayed at 1:1 |
| `tab.screen` from before new output | the hovered row past the old last row counted as "no text", so no hover request |
| `screen` in `cellAt` | a drag selection was clamped to the old screen's rows |

The 2026-12-21 check worked because that run's pointer first moved over the tab after the output was there, so the handlers started with it; the debug lines did not change this.

Fix: `screen`, `metrics` and `linkSpans` are read through `rememberUpdatedState`, so the running handlers see the current values; the two `tab.screen` reads in the handlers use `screen`.

Tests (`TerminalPointerStateTest`, the pointer moved once before the state changes, as in the app): `aLinkThatArrivesLaterIsFollowed` and `aRowAddedLaterIsAHoveredLine`. Both fail without the fix (`expected: <[7]> but was: <[]>`; `hovered lines: [0]`) and pass with it.

Live, normal build, through compose-control (scratch backend, IJent tab, pointer over the terminal before the output): `echo $PWD/Main.java:3` after `clear`, hovering the path underlines it; Cmd-click opens `Main.java` with the caret at 3:1.

## Addendum (2026-12-23, 09:24 IST): what happens to a shell when the connection drops

Measured on the Mac with a print-only script in the terminal. The connection ran through a local proxy, which was then cut. JetBrains Client and IJent are 263.7307.200.

| Client | After the drop | The running command |
|---|---|---|
| JetBrains Client, cut and back at once | resumes the same connection within a second | keeps running, no line missing |
| JetBrains Client, proxy down for 61 s | the same | keeps running, no line missing (line 69 after 3:26) |
| Ideate, classic session | a new session; the backend's terminals show up again | keeps running, no signal |
| Ideate, IJent | a new session, a new IJent, a new shell | gets HUP when the new session deploys IJent (16 s after the cut) |

So moving to IJent made this worse in Ideate, and JetBrains Client doesn't lose the shell.

**What ends the shell.** Not the drop: IJent runs with `--no-shutdown-on-disconnect`, and the shell lived on for the 16 s until Ideate was connected again. The backend ends it. `IjentDeployRemoteApiImpl.getOrDeployIjent` keeps one deployment and reuses it when `isReusableFor` holds: the process is alive and the client sends the same certificate PEM. Otherwise it logs "Redeploying IJent: the client presented a new certificate set" and destroys the old one. Ideate makes new certificates for each connection. JetBrains Client keeps them for the app's life, one set per machine (`RdProtocolEelMachineHolder.getOrCreate(rdMachineId)`). "Once per connection" in `RdProtocolEelMachine`'s KDoc is therefore not what JetBrains Client does.

**Attaching again works.** Checked with a throwaway edit that kept the certificates and sent request ids:

- The backend answered with the same IJent (same pid), behind a new forwarded port.
- A plain `AttachProcessStdout(pid)` is refused: `ALREADY_EXISTS: output Stdout of process 4815 is already attached`.
- The same call with the first call's `x-request-id` and `x-stream-resume-from: <messages received>` went on at the next line, with nothing lost.
- Input goes only over the `StartProcess` stream. Resuming that one gave no error, but no input was sent over it, so this is not proven.

**How JetBrains Client does it, in two layers:**

1. The wire. `Thin Client Seamless Reconnection` keeps the wire and its models, opens a new transport, sends `WIRE_EXIST` = 1 and sends the unconfirmed frames again. Nothing above the wire notices. Ideate sends 0 and starts a new session.
2. gRPC. `GrpcIjentReconnectingInterceptor` gives each call an `x-request-id` and opens it again on a new transport (`x-stream-resume-from`, `x-client-stream-resume-from`, `x-resume-opener`, `AcknowledgeStream`, `CloseClientStream`). It is needed when the channel itself fails, e.g. by the keep-alive (10 s, then 5 s).

**Not measured:** how long the backend keeps a dropped wire; outages over 61 s; Android; which of the two layers carried the 61 s outage.

## Addendum (2026-12-23, 09:44 IST): issue 516, commit 1: the wire survives a drop

**The client during an outage** (JetBrains Client 263.7307.200, scratch backend, connection through a proxy that was stopped and started; seen with intellij-inspector):

| Checked | Seen |
|---|---|
| 33 s and 60 s down, text inserted meanwhile | the same connection goes on; the text is in the editor once; the running print script went on |
| The backend refuses (its buffer limit set to 200 bytes) | the client connects from the start in the same window, about 2.5 s later ("Try hard reconnection"); the inserted text is **gone, with no message** |
| How long the backend keeps the connection | its log starts one check, "Wire Buffer Size", every 5 s, and no check of the time. 60 s went well although `rdct.connection.rd.reconnection.timeout.seconds` was 20. Longer is not tried. |
| Sign before the first edit | the toolbar's connection widget (`ConnectionLabelDropdown`): its icon becomes a red "!" and a red "No connection" label stands before the host name (seen 9 s after the drop) |
| After an edit | a second strip under the editor's own: "No connection to IDE Backend. Changes in the document might be lost. Trying to reconnect…" (`FrontendDisconnectedRequestListener`) |
| Dialog or popup | none |
| Search Everywhere | opens and takes text; no results, no message |
| Run, Debug, More | greyed out |
| Completion | not checked |
| Tries | one at once, then every 4 s, no end |

Sizes: strip 37 high, padding 10/12, icon 16, 8 between icon and text, Inter 13, no rounded box. Label: 15 high, 7 left and right of the text, font 12 (one less than the toolbar's), ends fully rounded, `UnattendedHostStatus.dangerBackground`/`dangerForeground`; icon 16 with 10 before and 5 after.

**What must survive:**

| State | Where it lives | Closed on a drop by (before) | JetBrains Client's class |
|---|---|---|---|
| Unconfirmed frames, their numbers, the received count | nowhere (`SplitWire` kept only the numbers) | – | `ServiceMessageProcessor` |
| The wire | `SplitWire` | its reader, on any failure | `SecureWireOverStreamTransport.replaceTransport` |
| Transport index | `Connection.open` | – | `ThinClientSeamlessReconnectionHelper` |
| rd protocol and models | `BackendConnection` lifetime | `ConnectController.connectionLost` closes the session | the wire's lifetime; a drop only sets `connected` = false |
| Fleet RPC, port forwards | `BackendConnection` | the same | the same: both run over rd |
| IJent certificates | `RdProtocolEelMachine` | the same | `RdProtocolEelMachineHolder` (commit 2) |

**Changes:**

1. `ServiceMessageProcessor` (new) numbers and keeps the frames, sends the unconfirmed ones again on a new connection, and drops doubled ones.
2. `Connection.open(received)` sends `WIRE_EXIST` = 1 and the received count. `WireMismatchException` when the backend has no wire or the counts don't fit.
3. `SplitWire` replaces its connection after an `IOException`: at once, then every 4 s, waiting in the background. Every other end closes it as before, and today's full reconnect runs once: a mismatch, a terminated wire (458, D23), a restarted backend.
4. A missing frame closes the wire. JetBrains Client only logs it; the models would be wrong from there on.
5. The limit for kept frames is the client's 104857600 bytes on the desktop and lower on Android (its own D entry).
6. While disconnected: the red icon and label in the toolbar, the strip after an edit. The popup stays for the full reconnect only.
7. A full reconnect that loses unconfirmed edits says so and names the files (D entry: the client is silent).
8. Quit, Close Project and Close and Stop treat a disconnected wire as gone and don't wait for the backend's answer.

## Addendum (2026-12-23, 10:55 IST): issue 516, commit 1: checked live, and commit 2 dropped

**Decision (head):** the gRPC calls are not opened again (commit 2). Instead the channel to IJent has no keep-alive
(D30). The channel goes to a local port forwarded inside the wire. While the wire is down its socket stays open, so only
the keep-alive (10 s, then 5 s) ended it. Seen: with the keep-alive a 60 s outage closed the channel after 13 s, the
shell counted as exited and its tab closed. Commit 2 would be needed only if the channel ever ran outside the wire.

**Checked on the Mac** (desktop app, scratch backend 263.7307.200, connection through a proxy that was stopped and started):

| Outage or case | Seen |
|---|---|
| 1 s and 60 s, edits meanwhile | same session, each edit there once (with the keep-alive still on: the shell survived the 1 s only) |
| 90 s, print script running | same shell, no line missing; typing afterwards reaches the shell |
| 10 minutes, print script running | the same |
| A shell that ends during the 10 minutes | its tab closes 0.1 s after the resume |
| 300 MB of output, 45 s | gRPC's flow control stops the command until the connection is back; nothing piles up, so the backend's 100 MB limit isn't reached |
| Completion asked for while disconnected | nothing opens; after the resume the list opens for the typed text, nothing is inserted, Escape closes it |
| The backend refuses (its limit set to 200 bytes), one edit unconfirmed | full reconnect 0.7 s after the refusal, "Changes Lost" names `Main.java`, the editor has the backend's text, the tab has a new shell |
| The backend restarted meanwhile | connect screen: "Changes Lost", then "The backend was restarted…" |
| JetBrains Client joins during the outage | the backend declines it ("User Declined") and keeps the place for Ideate, which resumes |
| Quit while disconnected | quits in about 1 s, no question |
| IJent paused (`kill -STOP`) | a tab closes at once, the window stays usable, Quit asks as usual and takes about 1 s |
| IJent killed | its tabs close at once |

Found and fixed on the way:

- Closing a TLS socket reads until the other side closes too, up to the socket's timeout. After a refusal that was
  15 s. `Connection.close` sets a 1 ms timeout first.
- The `ps` that decides whether closing asks waited 30 s for its start and 10 s for its output; now 10 s in all.
- Run, Debug, Stop and More are off while disconnected, as in the client: a click would run much later.

A tab without the shell integration closes only after those 10 s while IJent doesn't answer. A new tab opened while
disconnected fails after 30 s (from the code, not tried). Not tested: outages over 10 minutes, SSH, Android.

## Addendum (2026-12-23, 13:42 IST): the shells end before the connection (issue 558)

After Terminate the program went on running on the backend's machine. IJent runs with
`--no-shutdown-on-disconnect`, so only `kill -HUP` ends a shell, and that call goes through the
connection. The connection's end closed IJent's channel first, about 30 ms after the call began.

| | What happens at the app's exit |
|---|---|
| JetBrains Client | `LocalTerminalTtyConnector.closeSafely` runs `NonCancellable` in the application's scope, which the exit waits for: `kill -HUP`, 5 s for the shell to end, then SIGKILL |
| Ideate before | `kill -HUP` on a daemon thread, the channel closed at the same time |
| Ideate now | `BackendConnection.close` first hangs up every shell of the connection and waits for the exits (`RunningShells.end`), at most 6 s; then the connection ends |

- Every way out goes through `BackendConnection.close`: Close Project, Quit, the close button, Back.
- A shell that ends this way keeps its tab, so the tab is stored and comes back at the next connect.
- Quit waits up to 8 s instead of 2 s, but only when a shell ignores the hang-up or the network
  is gone without the app knowing it yet.
- While the connection is known to be down there is no wait. The shells then go on running until the
  backend stops: nothing can reach them.

**Tests:** `IjentTerminalTest.theShellEndsBeforeTheConnection`,
`.aLostConnectionEndsWithoutWaitingForTheShell`.

**Live (desktop, `sh busy.sh`, close button, Terminate, Close and Keep Running):** the program was
gone in 10 of 10 rounds; without the wait it was still running in 5 of 5. The tab came back each time.

## Addendum (2026-12-24, 14:04 IST): shells left behind end at the next connect (issue 563)

Leaving a session while its connection is down leaves the terminal's shells running: nothing reaches the backend. They end as
soon as any client connects again, since that client brings new certificates and the backend then replaces IJent
(`getOrDeployIjent`, "Redeploying IJent: the client presented a new certificate set"). Ideate makes new ones for each
connection, JetBrains Client for each start of the app.

Live on the desktop, through a proxy: connection cut at 14:03:25, project window closed about 40 s later, the shell went on;
opened again from the history in the same app at 14:04:10, and the shell was gone 1 s later.

A connection that drops and comes back in the same session is resumed instead (issue 516) and keeps its shells. So nothing
was changed for issue 563. Without another connect the shells run until the backend ends. That JetBrains Client does the same
is read from its code, not checked live.
