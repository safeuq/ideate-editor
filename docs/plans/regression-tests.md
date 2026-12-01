# A test for every fixed bug, and a downloaded backend for the tests that need one (pending rows 113 and 116)

Started 2026-12-02 01:49 IST. The user asked for a test for each case we fix, so a later change does not break it
again, and for the backend to be downloaded the way JetBrains Client is when a test needs one. This is the proposal
as given to the user; they asked for it to be saved as a plan. **Nothing here is built yet.** The licence question
in "Not known yet" must be answered before any code is written.

Standing rule since 2026-12-01 (pending row 113): every bug fix lands with a test that fails without the fix. Where
that is not possible, the pending row says why in one sentence. Reports give totals (total / passed / skipped /
failed), not "pass".

## Two kinds of test

| Kind | Needs a backend | Runs in | Use it for |
|---|---|---|---|
| Replay test (row 113) | No | `:compose:jvmTest`, before every push | Bugs caused by the order of backend messages. Example: row 112, where a file had composite id 24 and got a second one, 29, after a diff tab |
| Backend test (row 116) | Yes | a new task `:compose:backendTest`, run on demand and before each release DMG | Bugs where the backend's own answer matters. Example: row 101, where the backend refused every select because Ideate guessed the editor id (`text-editor#3` guessed, `text-editor#2` real) |

How to choose: write a replay test when the bug can be shown by feeding recorded messages into `ClientSession` or
`EditSession`. Write a backend test only when that is not possible. A replay test takes milliseconds; a backend
takes about a minute to start.

`backendTest` is never part of `:compose:jvmTest`, so the run before each push stays fast and needs no download.

## Replay tests (row 113)

A test helper feeds `ClientSession` / `EditSession` a recorded order of protocol events (deferred composite, text
control, composite model, patches, answers) with no backend. The order is written by hand or taken from an app log
(`~/Library/Logs/Ideate/ideate.log`, row 115). First cases: row 112's two composites for one file, and row 101's
editor id arriving after the text control.

Still to be written before this is built, as row 113 says: which seams `ClientSession` needs, what one recorded
event looks like, and how a log line maps to one. That goes into this file as an addendum.

## Downloading the backend (row 116)

Checked on 2026-12-02 against `https://download.jetbrains.com` (HEAD requests) and the releases list at
`https://data.services.jetbrains.com/products/releases?code=IIU&type=release,eap,rc`:

| What | File | Result | Size |
|---|---|---|---|
| JetBrains Client (downloaded today) | `idea/code-with-me/JetBrainsClient-263.7307.200-aarch64.sit` | 200 | 923,913,247 bytes |
| IntelliJ IDEA 2026.3 (build 263.7307.200), Apple silicon | `idea/idea-2026.3-aarch64.dmg` | 200 | 1,559,271,818 bytes |
| Its checksum | `idea/idea-2026.3-aarch64.dmg.sha256` | 200 | 90 bytes |
| The same, Intel Mac | `idea/idea-2026.3.dmg` | in the releases list | 1,617,547,564 bytes |
| Linux | `idea/idea-2026.3.tar.gz`, `idea/idea-2026.3-aarch64.tar.gz` | in the releases list | about 1.66 GB |
| By build number: `idea/idea-263.7307.200-aarch64.dmg`, `idea/ideaIU-263.7307.200-aarch64.dmg`, the `.tar.gz` and `.sit` forms | | 404 | |
| A zip-style macOS archive: `idea/idea-2026.3-aarch64.sit` | | 404 | |

Two differences from the client download:

- **The name.** A release is named by version (`idea-2026.3-aarch64.dmg`). Only preview builds are named by build
  number (`idea-263.8311.100-aarch64.dmg` for the 2026.3.1 release candidate). So the build number in
  `jetbrains.client.build` cannot be used to form the name.
- **The format.** macOS has a `.dmg` only. The client's `.sit` is a zip archive and is unpacked with
  `/usr/bin/unzip`; a `.dmg` has to be mounted.

Changes, all in `ideate-gradle/src/main/kotlin/io/github/safeuq/ideate/gradle/JetBrainsClientPlugin.kt` unless
named otherwise:

1. **New property** `jetbrains.backend.version=2026.3` in `gradle.properties`, next to
   `jetbrains.client.build=263.7307.200`.
2. **A folder the developer names wins**, in the client's order: `-Pjetbrains.backend.home=…`,
   `jetbrains.backend.home` in `local.properties`, the `JETBRAINS_BACKEND_HOME` variable. Example value:
   `/Users/<name>/Applications/IntelliJ IDEA.app`. Nothing is downloaded then.
3. **Download when none is named**: the existing Ivy repository "JetBrains IDE Installers" gets a second
   `includeModule("idea", "idea")`; the notation is group `idea`, name `idea`, version `2026.3`, classifier
   `aarch64` on Apple silicon, ext `dmg`. A second artifact transform, `ExtractIntelliJIdea`, mounts the `.dmg`
   read-only (`hdiutil attach -nobrowse -readonly -mountpoint <folder>`), copies `IntelliJ IDEA.app` into Gradle's
   transform cache with `ditto` (it keeps symbolic links), and unmounts it in a `finally`.
4. **Build check**: fail when `Contents/Resources/product-info.json` of the result does not carry the
   `buildNumber` of `jetbrains.client.build`, naming both values.
5. **Resolved only when needed**: the backend is resolved by the `backendTest` task, not while Gradle configures
   the build. The client is resolved on every build; 1.56 GB must not be added to that.
6. macOS only for now, as the client download is.

## What a backend test does

1. Starts `<backend>/Contents/bin/remote-dev-server.sh run <fixture project> --port <free port>` with
   `IJ_JAVA_OPTIONS` setting `-Didea.config.path`, `-Didea.system.path`, `-Didea.log.path`, `-Didea.plugins.path`
   (all under `compose/build/backend-test/`) and `-Didea.project.path=<scratch folder>`.
2. Reads the join link with `remote-dev-server.sh status <fixture project>` into a variable. It is a secret: never
   printed, never written to a report.
3. Connects a `ClientSession` with no window, does the steps of the bug, and checks the result.
4. Stops the backend with `remote-dev-server.sh stop <fixture project>` with the same `IJ_JAVA_OPTIONS`.

One backend is shared by all tests of a run. The fixture project is a small Java project in the test resources,
copied to a scratch folder before the backend opens it. The tests never use ports 5993 or 5996, the user's own
backend, or the folder `~/Library/Application Support/JetBrains/IntelliJIdea2026.3`.

## Not known yet

- **Licence.** Not checked: whether a downloaded IntelliJ IDEA with an empty config folder accepts a client without
  a licence. Every test backend so far ran from the user's installed copy. If it refuses, the download alone gives
  no working backend and item 2 (a named folder) is the only way. Check this first, on port 5997.
- **When backend tests run.** Suggested: on demand and before each release DMG, not before every push. The user has
  not decided.

## Order of work

1. Check the licence point.
2. Write the replay helper's detail (seams, event format, log mapping) into this file.
3. Build the replay helper with rows 112 and 101 as first cases.
4. Add the backend download and `backendTest` with one first case.
