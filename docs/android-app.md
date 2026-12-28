# Android app

The split-mode client as an Android app, named Ideate on the phone (applicationId `io.github.safeuq.ideate.client.android`). It uses the `:compose` module shared with the desktop client (connection, session, UI; see [`client.md`](client.md)) and adds only the Android pieces: the connect screen (link prompt, backends on this phone, history; Termux commands), fonts and icons from assets, and the soft keyboard hook. How it works and what was tested: [`split-protocol.md`](split-protocol.md), "The Android app (step 5)".

## Build

Needs:
- the Android SDK, as `sdk.dir` in `local.properties` (see [`client.md`](client.md), "Run") or `ANDROID_HOME`; AGP downloads platform 37 itself;
- Java 17 or newer to run Gradle; IntelliJ's bundled JBR works;
- the Gradle distribution (9.6.0) on disk. The wrapper's own download failed on the Mac: `Downloading from https://services.gradle.org/distributions/gradle-9.6.0-bin.zip failed: timeout (10000ms)` (the zip is served from github.com, which Java on that Mac doesn't reach), while `curl -L` of the same URL worked. Fetch it with curl and put it where the wrapper looks: `~/.gradle/wrapper/dists/gradle-9.6.0-bin/<hash>/gradle-9.6.0-bin.zip` (the `<hash>` folder is the one the failed run created);
- JetBrains Client **263.7307.200**, the same build as the backend. The build takes the protocol jars and the fonts from it, and every SVG from its `lib/` and `plugins/` jars into one `icons.jar` asset (about 6,100 icons, 4.5 MB compressed): the backend names icons by path, and plugin icons (Kotlin's file and class icons are in `intellij.kotlin.base.resources.jar`) aren't in `intellij.platform.icons.jar`. Before this, Kotlin files and other plugin icons showed no icon. The platform jar goes first, so its icons win when two jars have the same path.

```sh
# sdk.dir and jetbrains.client.lib in local.properties, as in client.md
export JAVA_HOME="$HOME/Applications/IntelliJ IDEA.app/Contents/jbr/Contents/Home"
./gradlew :android:assembleDebug        # android/build/outputs/apk/debug/ideate-debug.apk, about 47 MB
adb install -r android/build/outputs/apk/debug/ideate-debug.apk
```

The protocol jars are patched for ART on the way (class file version, `sun.misc.Unsafe` in rd's `UnsafeBuffer`); `android/rd-patch/` holds the shim.

## Run

The app opens on the connect screen, shared with the desktop since 2026-11-17 (`compose/.../connect/`; [`connections.md`](https://github.com/safeuq/intellij-backend-android/blob/main/docs/connections.md)):

| Part | What it does |
|---|---|
| Join link | Paste the link the backend printed, optionally an absolute file path on the backend, and tap **Connect**. |
| On this phone | Backends running here: from Termux (`intellij-backend status --json`, once the app may run Termux commands), or any of the ports 127.0.0.1:5990–5999 that accept a connection. A bare port needs its link pasted. With Termux, the ports are probed only after `status` answers (2 s or more), so Termux's own port never shows as a bare `127.0.0.1:5990` row while it is still answering. |
| History | Connections that worked, newest first. A tap connects again with the stored link and client identity, also after the app was closed. When the backend has restarted, the old link is refused: paste the new one, and the entry is updated. Termux entries ask Termux for the current link, and offer `intellij-backend start <project>` when none is running. |

| Backend | Join link |
|---|---|
| in Termux on the same phone | as printed, `tcp://127.0.0.1:5990#jt=…&fp=…` |
| on a computer, phone or emulator on USB | as printed, after `adb reverse tcp:5990 tcp:5990` |

Termux commands need `allow-external-apps = true` in `~/.termux/termux.properties` (then `termux-reload-settings`); the app asks for Termux's "Run commands in Termux environment" permission when you tap the Termux row.

For scripted runs, the link and file can come as extras; the app then connects at once:

```sh
adb shell "am start -S -n io.github.safeuq.ideate.client.android/.MainActivity --es joinLink 'tcp://127.0.0.1:5990#jt=…&fp=…' --es openFile '/path/on/backend/Main.java'"
```

The client's log (connection steps, errors) goes to logcat under `System.out`: `adb logcat -s System.out`.

The launcher icon brings the app back as it was. Android matches the icon's intent (`act=MAIN cat=LAUNCHER`) against the one that started the task; a task started another way (`adb shell am start -n …/.MainActivity`) doesn't match, and Android used to stack a second connections window, with a second `ConnectController`, over the editor (2026-11-23). `MainActivity` now closes itself at once when it isn't the task's root and was started by the launcher intent, so the editor below shows.

## Screen off and reconnecting

**Why the connection dropped with the screen off.** With the screen off the activity stops and the app is only
"top sleeping". Once the phone dozes, Android cuts such an app off the network, even from a port on the same
phone. The connection then hears nothing for 15 s and ends with `Nothing received for 15 s`. Reproduced on the
emulator (2026-11-17): screen off, `dumpsys battery unplug`, `dumpsys deviceidle force-idle`, and 15 s later the
app was back on the connect screen with that message. The cached-app freezer wasn't the cause: the app stayed
"top sleeping", not frozen.

**The screen stays as it was on reconnect.** When the backend accepts the new session, its state starts empty and fills
in over a second or more. Until then the screen shows the old session's last state (`session/HandOver.kt`): each panel
(tree, editors, tool windows, terminals, status bar, …) keeps the old content until the new session has sent its
first content for that panel, then follows the new one for good. Open editors stay as they were but read-only until the
new session's editor for that file is editable, so nothing typed goes to a document it hasn't loaded. Popups, menus and
failures never carry over. The old state is dropped once every panel has switched, or after 10 s at most. If the connection drops, the screen keeps showing what it showed last (a dropped session clears its own state), also
when the new session breaks while filling in. Pane weights are kept across the swap. Only reconnects inside the running app are covered, not a restart.

The Project tree's open folders and selected row are node ids that the new session doesn't know, so `ConnectController` passes their file paths to the new `ClientSession` (`expandedPaths`, `selectedPath`), which opens and selects those rows as they arrive; the tree switches only once it shows every row the old one showed. A terminal tab of the new session starts at the size the backend already has for it, so its restored screen isn't laid out at 80 × 24 first. Open (2026-11-23): the restored terminal screen comes back top-aligned with long lines cut instead of wrapped, so it doesn't look exactly as before.

**No keep-alive on purpose.** Ideate follows the normal Doze rules: with the screen off the connection may drop,
and it is reconnected when the app comes back. A foreground service would keep the network on in Doze (tried
2026-11-17: forced deep Doze on the emulator for a minute, and about 20 minutes locked on the phone, with no drop).
It was taken out again: Android requires a visible notification for one, and it exempts the app from Doze for the
whole session, using battery for a connection nobody is looking at. Termux keeps the backend itself running with
its own foreground service.

**Reconnecting.** Ideate does what JetBrains Client does (`RdUiBundle`: "No connection to IDE Backend. Trying to
reconnect…"):
- While the app is in the background (the activity is stopped) nothing is tried: under Doze every attempt
  would fail. Compose doesn't run the effect that notices the loss until the activity starts again either.
- When the app is back, the screen stays as it was, under that popup, and the first attempt starts at once.
- It connects again with the same link and client identity after 1 s, 2 s, 4 s, … (at most 10 s apart), for
  2 minutes of the app being in the foreground. Leaving the app during that pauses it; coming back restarts
  the 2 minutes.

For this and any other drop (a network change, a backend on another machine, the backend killed):
- The first session the backend accepts replaces the old one. The Project tree reloads, and the editor
  reopens the file it was opened with.
- After 2 minutes, or on Cancel, it shows the connect screen, where the history entry still reconnects.
- A backend taken over by another client isn't retried; that keeps its "Take back" question.
- While it reconnects, the old session has stopped but its screen is still shown. A tap or key there used to
  reach the old session's stopped rd thread and came up as "Task … rejected from …SingleThreadSchedulerBase…
  [Terminated …]" (desktop, 2026-11-20). Such an action is now dropped and logged ("Session stopped; dropped an
  action"); `StoppedSchedulerTest` covers it.
- Tested on the emulator: the app was paused for 40 s (`kill -STOP` via `run-as`), so the backend closed the
  wire. After the resume the app reconnected in under half a second.

**Back.** Back from a tool window page (phone held upright) goes to the editor. Back from the editor goes to the
connect screen: the session ends, the backend keeps running, and the history entry reconnects.

## Addendum (2026-11-23): the screen stays as it was when the app comes back

What the S24 showed (Termux backend, big project, 2 editors, a terminal): the user left Ideate, used other
apps, and opened it from Recents. Once the editor window had closed (connections screen), once the reconnect
popup sat over a blank screen until the client was back. The process was not killed: Samsung's freezer froze it
(`am_freeze`). After the thaw SplitWire's idle check fired ("Nothing received for 15 s"), and the 2-minute
reconnect window had run out while the app was frozen (it was checked before `inForeground`).

Wishes: no foreground service; no connection checks in the background; when Ideate comes back it shows the last
screen unchanged, and parts change only when the backend sends something different.

What changed:
- **No checks in the background.** `SplitWire` takes `inForeground`. While the app is away, a read timeout no
  longer ends the wire; the ping thread keeps "last activity" at now, so the 15 s start again when the app is back
  (the idle end then comes 15 to 30 s later, because the blocked read still wakes every 15 s). Pings still go out;
  a failed write only starts a reconnect, which waits for the foreground.
- **The 2 minutes count foreground time only** (`ForegroundClock`). A drop while frozen or in the background never
  ends the session or closes the editor window.
- **No 10 s cap on the hand-over.** It ends when every panel has its first value from the new session, or on
  `SessionState.loaded`: the project has loaded and every reopened editor is opened or found gone
  (`ClientSession.markLoaded`, from `isLoaded` and `finishedOpening`). The text of an editor may still be on its
  way then, so an editor stays read-only and old until the new one is editable. Two steps, because the project name,
  tree and terminals arrive some seconds after `loaded` (seen on the emulator: ending the hand-over 2 s after
  `loaded` showed "..." and a blank terminal):
  - 2 s after `loaded` (`SETTLE_MS`): panels the backend never sent (a console that is gone, breadcrumbs of a deleted
    file) show the new, empty value, and an editor the new session doesn't have is dropped.
  - 15 s after that (`FORCE_MS`): the project name, tree, tab icons, scheme, tool windows and terminals too (a
    deleted folder never makes the tree "show every old row").
  A new terminal tab counts as sent only when it has text; before that it is a blank screen.
- **The saved screen.** `SavedScreen` (@Serializable, `session/SavedScreen.kt`) holds the project name, tree,
  open editors (text, caret, highlights, guides), tab icons, selected editor, scheme, tool windows, the open
  tool windows by place, and each terminal's visible lines and cursor (not the 5000-line history). It is a
  `SavedSession` with the link, identity, project and `editorsKey`. `EditorScheme` now keeps flat maps (key to
  style, key to color) instead of the rd models, so it can be saved. Pane sizes and open files were already kept
  per `editorsKey` in `OpenEditors`.
- **When it is written.** `ConnectController.saveScreen()` runs in `EditorActivity.onStop` and writes the
  `connection/savedSession` preference. Not for SSH connections (their local forward is gone with the process).
  It is cleared when the session ends for good: Back (`leave`), 2 foreground minutes without success, a backend that
  was taken over.
- **After process death.** `MainActivity.onCreate` calls `restoreSaved()`. It puts a stand-in `ClientSession` (never
  started) in `session`, shows the saved screen as the hand-over source, and runs the normal `reconnect` loop with the
  saved link and identity, so the reconnect popup sits over the saved screen and the editor window opens at once. The
  recreated `EditorActivity` (`redirected`) must not call `leave()` when it finishes. The connections window shows
  nothing until the editor covers it.
- The screen under the popup is not interactive: the popup is a dialog window that takes all touches.

Tests: `SavedScreenTest` (round trip), `ForegroundClockTest`, `HandOverTest` (settled and forced).

Two more causes found on the emulator (freeze of 60 s, reopen from Recents), both fixed:
- `SplitWire.close` set `connected = false` before telling the session, so rd ended its models and emptied the
  session's state a few ms before `connectionLost` was set; the screen then saved that empty state as "what was
  shown" (title "...", no editor text). It now calls `onClosed` first.
- `collectAsState()` keeps the old session's last value for one frame after `session` changes. The hand-over took
  that full old state for "the new session has sent everything" and switched every panel at once. `EditorApp` now
  reads `session.state.value`, and `handOverFrom` holds the new session with the old state (`incoming`), so a frame
  that still has the old session shows the saved state.
- An editor that had colors waits for the new session's colors as well as its text; the backend's tool windows count
  as arrived when all the old ones are back.

Tested on the emulator (Pixel 3a, API 34; screenshots show the editor, title, tool window bar and terminal
unchanged in every frame):
- Freeze 60 s, reopen from Recents: unchanged; the reconnect popup fades in over the unchanged screen.
- The backend paused 15 s during the reconnect: unchanged for the whole time under the popup; after the reconnect the
  terminal view moves to the backend's own screen (the backend sends the whole scrollback, so the visible lines can
  differ from the saved ones by a few lines).
- `am kill`, reopen from Recents: the editor window with the saved screen and the popup at once, no connections screen;
  the first attempt failed ("Broken pipe"), the second connected with the saved identity 14 s later.
- Back, then the process killed and reopened: the connections screen; the saved entry is empty.

**Backend caveat.** When a client vanishes without closing (reinstalling the APK, a killed process whose socket the
phone still holds open), the backend keeps it as `controllerConnected` and answers a new client, even with its saved
identity, with `USER_DECLINED`. Leaving with Back avoids it. After `am kill` the saved identity was accepted again
within about 14 s (the second attempt), so Ideate's retry loop covers it; a reinstall wipes the identity, which is a
different case (the join token stays bound to the old client until the backend is restarted).

## Addendum (2026-11-23): leaving off the main thread; a stale saved session

- **Back threw `NetworkOnMainThreadException`.** `ClientSession.stop()` ended the rd lifetime on the UI thread, and rd sends each model's last state through the wire while it ends (`RdExtBase.sendState` → `SplitWire.send`). `stop()` now ends the lifetime on a thread of its own. Checked on the emulator: Back logs no exception, and joining again right after is accepted. The backend's status still said `controllerConnected: true`, with `secondsSinceLastControllerActivity` counting from before the test, so that flag is not a sign of a client stuck on the backend; the `USER_DECLINED` seen earlier came after a reinstall killed the app mid-connection.
- **A launch with a `joinLink` extra no longer restores the saved screen.** The restore and the new link both ran; the link connected, but the restored stand-in stayed on screen and kept retrying its old link.
- **A saved link whose backend has restarted is given up at once.** The backend's certificate is new, so every attempt fails with "Server fingerprint … does not match fp …" (`FingerprintTrustManager`). Example: saved `fp=F66A…`, backend now `A2D3…`. The reconnect loop now stops after the first such failure: a Termux backend goes on to `termuxStatus` (Termux gives the new link), a link connection shows "The backend was restarted; connect to it again with its new link." on the connections screen, instead of 2 minutes of "Trying to reconnect".

## Addendum (2026-11-23): the soft keyboard's action key in Search Everywhere

The soft keyboard's action key (bottom right) sends an IME action, not an Enter key event, so Search Everywhere's Enter handling (`onPreviewKeyEvent`, Key.Enter → open the selected row) never saw it. `SearchTextField` takes `onSubmit`; with it the field asks for `ImeAction.Go`, so Gboard shows → instead of the default Done ✓, and the key calls `onSubmit`. Search Everywhere passes "open the selected row", the first one unless the arrows moved it, as Enter does. Checked on the Pixel 3a emulator: "Hello" in Files, → opened Hello.java.

## Addendum (2026-11-23): editor tabs kept in JetBrains Client's files

Ideate keeps each project's open tabs the way JetBrains Client does, in files of the same layout, so the desktop Ideate and an installed JetBrains Client share them for the same backend project (`session/JetBrainsWorkspace.kt`).

| What | Example |
| --- | --- |
| Config root (macOS) | `~/Library/Application Support/JetBrains/IntelliJIdea2026.3` (Linux `~/.config/JetBrains/<product>`, Windows `%APPDATA%\JetBrains\<product>`) |
| Project folder | `<root>/projects/<sha1 of RdProjectId.value>/`, e.g. sha1 of `6d9b208e-6ee1-4ef7-90f7-ad353e610b57:3M6vsUcRFtWmIj7kcJysZPs4ZkY` is `90838c858145b5a10d1aa545ebcbdb58dc32ba48` |
| Project id | `.idea/workspace.xml`: `<component name="ProjectId" id="3M6vsZ6tIYOZU24M22V6piMwnxX" />` (made when missing: `3` + 26 random letters and digits) |
| Tabs | `<root>/workspace/3M6vsZ6tIYOZU24M22V6piMwnxX.xml`, component `FileEditorManager`, first `<leaf>`, one `<file>` per tab with `<entry file="cwm:///abs/backend/path">` |

Root on the desktop: the product folder that already has `projects/<hash>`; else the newest product folder (by version in its name) that has a `projects` folder; else `~/.ideate/jetbrains`. The system property `ideate.jetbrains.config` names one folder to use instead (tests, live checks). On Android the root is the app's `files/jetbrains`, same layout.

Shared: the tab order, the selected tab (`current-in-tab`), each text tab's caret and selection (`<caret line column selection-*>`, a value of 0 left out as IntelliJ does). Kept as they are for a tab we reopen and save again: other editor providers (`split-provider[text-editor;markdown-preview-editor]`), `file-id`, `managing-fs`, `protocol`, `pinned`, `preview`, `relative-caret-position`, the `<tab>` JSON, other leaves and splitters, and every other component of the file. A tab we have no entry for gets `<tab>` with `{"tabTitle":"Name.java"}` only. The leaf's `ideFingerprint` is removed when we rewrite it, so JetBrains works the tab info out again. The file is written to a temporary file and moved over the old one. It is written again with 2-space indent, so attributes may be in another order than IntelliJ wrote them.

Not shared: a tab counts as one column (the scroll position and the selection are shared since 2026-11-23, see the addendum at the end), and split editors are not shown. Tool window pane sizes stay in `open-editors.json`.

Tabs the backend opened (Search Everywhere, Go to Declaration, usages, Run-output links) are saved too: `nameDocument` adds them to the tab order. A project with no `FileEditorManager` leaf yet reopens the tabs the old `openEditors` JSON had, once; the next save writes the XML.

Checked on the Pixel 3a emulator against a Mac backend: Hello.java opened through Search Everywhere, caret moved to 3:19, `files/jetbrains/workspace/<id>.xml` held the tab (`<caret line="2" column="18" .../>`), and after a force stop and reconnect the tab and the caret were back.

## Addendum (2026-11-23): scroll position and selection restored

A tab we reopen now comes back with its selection and its scroll position, not only its caret. Both are read from JetBrains Client's workspace file, so the older lines above ("we centre the caret's line", "a selection is saved but not put back") no longer hold for a tab that has them saved.

- **Selection.** The caret goes back with the selection's other end as the anchor: `selection-start-*` when the caret is at `selection-end-*`, else `selection-end-*`. With no selection the anchor is the caret. A project that only has the old JSON still gets the caret alone.
- **Scroll.** `relative-caret-position` is how far the caret line's top is below the editor's top, in IntelliJ's logical pixels. We count 1 pixel as 1 dp. Example: `relative-caret-position="306"` puts the caret line 306 dp below the top of the editor, so the line shows about a third of the way down on a tall phone. A value of 0 means the caret line is at the very top, and a negative value or one past the editor's height means the caret line is scrolled off screen, as in IntelliJ.
- **Restore.** The saved value goes with the caret that is put back (`EditorFile.caretFromTop`), and the view scrolls so the caret line sits that far below its top (kept inside the file). Only that restore uses it: navigation (Search Everywhere, Go to Declaration) still centres the caret line. A tab saved without `relative-caret-position` is centred, as before.
- **Save.** The view reports the caret line's top minus the view's top whenever the scroll or the caret moves, and the session writes it with the next debounced save. Until a tab has reported one (still being restored, or never shown), the value already in the file stays, so a tab that was never opened is not set to 0.
- **Still not exact.** The value is cut to whole dp, so it can move by 1 dp for each save and restore. A tab counts as one column, as before.

Checked on the Pixel 3a emulator against a Mac backend on port 5994, with a 400-line file: scrolled down, caret on line 224 at about 86 dp from the top, "223" selected, then force stop and reconnect from the history. The file held `<state relative-caret-position="86"><caret line="223" column="19" selection-start-line="223" selection-start-column="16" selection-end-line="223" selection-end-column="19"/>`. After the reconnect the same text was selected and line 224 was at the same place on screen (the file then said 85). The same steps on the build before this change centred the caret line and showed no selection.

## Addendum (2026-11-24, 19:27 IST): the launcher icon

The app had no `android:icon`, so the phone showed Android's default icon. It now uses the chosen
Ideate icon (the dark set: bulb on a black background).

| What | Where |
|---|---|
| Icon resources | `app-icon/dark/android/res`, added as a resource folder of the `main` source set in `android/build.gradle.kts`. Generated by `app-icon/make_icons.py`; not copied into `android/src` |
| Manifest | `android:icon="@mipmap/ic_launcher"` and `android:roundIcon="@mipmap/ic_launcher_round"` on `<application>` |
| What the phone uses | `minSdk` is 34, so always the adaptive icon `mipmap-anydpi-v26/ic_launcher.xml`: background colour `#000000`, the bulb as foreground, and a white outline for themed icons. The plain PNGs beside it are never picked |

Checked on the debug APK: `aapt2 dump badging` reports
`application-icon-640:'res/mipmap-anydpi-v26/ic_launcher.xml'`.

A launcher can keep showing the old icon for a while after an update; if it does, removing the app's
shortcut from the home screen and adding it again, or restarting the phone, makes it read the new one.

## Addendum (2026-12-09, 00:02 IST)

The Android app now compiles against API 37.1 (db499db): android/build.gradle.kts sets
`compileSdk { version = release(37) { minorApiLevel = 1 } }`, AGP 9.3.0's form. Reason: since da30697
(Compose 1.13.0) the androidx 1.13.0 AARs say they need 37.1, and `:android:checkDebugAarMetadata` failed with
"Dependency 'androidx.compose.animation:animation-android:1.13.0' requires libraries and applications that depend
on it to compile against version 37.1 or later of the Android APIs. :android is currently compiled against
android-37.0." (issue 357).

The SDK needs the platform `platforms;android-37.1`. Install it with `sdkmanager "platforms;android-37.1"`.
sdkmanager needs Java 17 or newer; the macOS default Java 11 fails with `UnsupportedClassVersionError`
(class file version 61.0), so set JAVA_HOME to a newer JDK first (the JetBrains Client's JBR works).

A Gradle task `checkApkResources` (group verification) runs after every `:android:assembleDebug` (cbeba38).
It fails when `ideate-debug.apk` lacks any file under `compose/src/commonMain/resources` (24 today: 15 keymaps,
1 messages, 8 themes), and lists the missing paths. Reason: the JVM tests read these from the classpath and
can't see an APK that lost one.

This replaces the first bullet of "Build", which said the Android SDK requirement ends with "AGP downloads
platform 37 itself": the app now compiles against API 37.1 and the SDK must hold `platforms;android-37.1`,
installed with sdkmanager on a Java 17 or newer JDK. That bullet's other statements and the rest of "Build"
stand.

## Addendum (2026-12-16, 08:58 IST): workspace files keep IntelliJ's exact format (issue 363)

The line "attributes may be in another order than IntelliJ wrote them" in the 2026-11-23 addendum no longer holds. Ideate now writes JetBrains Client's workspace files byte for byte the way IntelliJ's `JbXmlOutputter` does (`session/IntelliJXml.kt`, `writeXml`), so a file read and saved with no change comes back identical, and a changed tab changes only its own lines.

| | IntelliJ, and Ideate now | Ideate before (JDK Transformer) |
| --- | --- | --- |
| empty element | `<option name="a" />` | `<option name="a"/>` |
| attribute order | as written, e.g. `<file pinned="true" current-in-tab="true">` | alphabetical: `current-in-tab` before `pinned` |
| last byte | `>` | `\n` |
| text and CDATA | inline, trimmed: `<value>Run</value>`, `<tab><![CDATA[{...}]]></tab>` | same |

- **Attribute order.** The JDK's DOM always lists an element's attributes alphabetically, so the parse is a SAX parse that records each element's attribute names in file order (user data `ATTRIBUTE_ORDER`). The writer follows that list; an attribute Ideate adds goes after the recorded ones.
- **CDATA and comments** reach the DOM only through a `LexicalHandler`, and the SAX parser calls it only when the `http://xml.org/sax/properties/lexical-handler` property is set.
- **Text arrives in pieces.** The JDK parser splits one text at entity references: `x &lt; &gt; y` comes as `x `, `<`, ` `, `>`, ` y`. The pieces are joined into one node; dropping the blank piece wrote `x &lt;&gt; y`. Only a whole blank run between two tags is dropped.
- **Escapes**, as `JDOMUtil.escapeText`: attribute values get `&amp; &lt; &gt; &quot;` plus `&#10;`, `&#13;`, `&#9;`; text gets the first four only.

Tests: `JetBrainsWorkspaceTest.aFileInIntelliJsFormatIsWrittenBackByteForByte`, `onlyTheChangedTabLinesDiffer`, `saveLayoutKeepsTheFormat`.

## Addendum (2026-12-16, 10:01 IST): one connections window without singleTask (issue 452)

c2ed9cd made `MainActivity` `singleTask` so the process has one `ConnectController` (issue 364). On the S24+ that had a side effect: an intent that reaches a `singleTask` activity at the root of its task finishes every activity above it. A launcher tap therefore closed `EditorActivity`, and the session ended. Also, `MainActivity` had no `onNewIntent`, so a join link sent to the running app was dropped.

| Intent, editor open (task: `EditorActivity` over `MainActivity`) | `singleTask` (c2ed9cd) | Now (standard launch mode) |
| --- | --- | --- |
| launcher tap (`MAIN` + `LAUNCHER`, the task's own first intent) | goes to `MainActivity`; `EditorActivity` finished; "Disconnected" | Android only brings the task forward; the editor stays |
| `am start -n …/.MainActivity --es joinLink <link>`, task started from the launcher | dropped | a second `MainActivity` starts on top, hands the intent to `IdeateProcess.connections` (the first one's controller connects the link) and finishes |
| the same, task itself started by `am start -n …/.MainActivity` | dropped | still not seen: the intent equals the task's first one, so Android only brings the task forward |
| a second task restored by DeX | one instance | the second one hands over and finishes, so there's still one controller |

Android starts a new instance on top only when the intent differs from the task's first one (`filterEquals`: action, categories, data, component; extras don't count). A task started from the launcher has `MAIN` + `LAUNCHER`, so a link from `am start -n` differs and gets a fresh `onCreate`. A task started by `am start -n` itself matches, so a second link to it is not seen. `onNewIntent` handles the link when the connections window is on top.

Checked on the S24+ (10:06–10:09 IST): Home and a launcher start with the editor open keep `EditorActivity` RESUMED over one `MainActivity`, with no new connection. A link sent to a launcher-started task reached the live controller, which tried to connect it. That second connection to the same backend was refused (`DECLINED`) and closed the session, which is a separate issue.

Tests: `AndroidWindowsTest.mainActivityIsNotSingleTask`, `secondConnectionsWindowHandsOverAndFinishes`.

## Addendum (2026-12-16, 11:56 IST): the resumed connection lost the saved tabs (issue 451)

After a force-stop, a plain start (`restoreSaved`) reconnected with no tabs. The tabs a link start brought back were fine. Reproduced on the Pixel_3a_API_34 emulator through `adb reverse`, with logcat and the app's `files/jetbrains/workspace/<id>.xml`:

| Moment | `FileEditorManager` leaf | Log |
|---|---|---|
| Main.java open, Home (saved screen written) | Main.java, current | |
| Plain start, session connected (11:51) | `<leaf />` | "Project … added", no "Reopening" |
| Same steps with the fix (11:55) | Main.java | "Reopening 1 editors: …/Main.java", the tab is back |

Cause: between "Project … added" (the project id is known) and `isLoaded` (where `reopenEditors` reads the saved tabs), a few seconds pass. During that time the hand-over still shows the saved screen's Main.java, and its view reports the caret line to the new session (`caretFromTop`). The save that follows a second later wrote the session's tab list, still empty, over the saved one. Desktop never shows a saved screen while a project loads, which is why the desktop live tests (`briefs/451-ResumedTabsLiveTest.kt`, and a run killed with `kill -9` like `am force-stop`) brought the tab back.

Fix: `ClientSession.saveEditors` saves nothing until the project has loaded and its saved tabs were read (`solutionLoaded`). This is the way `FileEditorManagerImpl` loads its state before it ever writes it. Test: `ResumedTabsTest.aSaveBeforeTheProjectLoadsKeepsTheSavedTabs`, which fails without the guard with `[]`.

## Addendum (2026-12-23, 10:45 IST): a dropped connection is resumed (issue 516)

This replaces what this file says about a dropped connection ending the session. The editor stays usable during the outage:

- The toolbar shows a red icon and "No connection" (upright, the icon alone). A file edited meanwhile gets the strip
  "No connection to IDE Backend. Changes in the document might be lost. Trying to reconnect…" from 5 s on.
- Ideate tries at once, then every 4 s, with no end; in the background it waits.
- The popup "No connection to IDE Backend" with its 2 minutes comes only when the backend refuses to resume, e.g.
  because it was restarted. An SSH connection gives up resuming after 2 minutes (issue 519).
- What waits for the backend is limited to an eighth of the heap (D29).

## Addendum (2026-12-23, 11:43 IST): resuming a dropped connection, checked on Android (issue 516)

Debug build of 07c62872 on an emulator (Pixel 3a, API 34), a print script running in the terminal:

| Case | Seen |
|---|---|
| Home for 1 minute, no other app opened | the process isn't frozen (`oom_score_adj` 700); the connection stays |
| Three other apps opened, screen off, 5 minutes | frozen, not ended (`isFrozen=true`, `oom_score_adj` 900 to 910). The backend dropped the connection within 30 s; on return the wire resumed, with the same shell and no line missing |
| Wi-Fi and mobile data off for 70 s, typing meanwhile | the red icon without its label (portrait) and the strip; resumed about 7 s after the network was back, the edit there once |
| Screen off for 90 s with the app in front | the connection stays |
| Process ended by Android (`am kill`) | a new session with the same project and file; the shells are gone |

An SSH connection no longer gives up after 2 minutes ([`ssh-connections.md`](ssh-connections.md), issue 519).

Open: issue 529 (a new process's first TLS handshake can be too slow for the backend), issue 530 (unconfirmed edits when
Android ends the process), issue 531 (ended once for not responding). Not checked on a real phone.

## Addendum (2026-12-23, 12:17 IST): edits lost with the process are named (issue 530)

When the editor window stops, `ConnectController.storeUnconfirmedEdits` stores the names of the files with edits the
backend hasn't confirmed (preference `connection`/`lostEdits`, one per line, never the text), and again each second until
there are none. A start that finds names shows "Changes Lost" (D28) until OK.

Seen on the emulator (API 34), with the connection cut before typing:

| Case | Stored | Shown |
|---|---|---|
| Home | `Main.java` | |
| the process ended (`am kill`), then a start | `Main.java` until OK | "Changes Lost", `Main.java`; the word typed is gone |
| back in the app, the connection back | nothing | no message; the word typed is there |

Not covered: a process that ends while the app is in front (a crash), as the names are stored on the way to the
background only.

## Addendum (2026-12-23, 13:09 IST): leaving a session

- Back from the IDE screen asks when a terminal still runs something ("Process 'sh' Is Running");
  Back on the question is Cancel. With nothing running it leaves at once.
- The app could end itself when a session was left (issue 547): `SearchKernel` handed a message to
  the rd thread after that had stopped, and the `RejectedExecutionException` had no handler. It is
  dropped now, by `queueUnlessStopped`.
- Leaving while disconnected names the files with unconfirmed edits ("Changes Lost", issue 548).
- Swiping the app away keeps those names: the app goes to the background first, which stores them.
  Checked on the emulator (API 34): edit while disconnected, Home, swipe, start again, and the
  message names Main.java once the connection is back.

## Addendum (2026-12-23, 13:39 IST): `MainActivity` is singleTop (issue 559)

With the standard launch mode, a join link sent while the connect page was in front only brought
the page to the front: `onNewIntent` didn't run, though the table of 2026-12-16 says it does.
With `launchMode="singleTop"` Android hands the link to the page. Checked on the
Pixel_3a_API_34 emulator with a link that has no token, twice per build: the build before showed
nothing, this one "Join link has no jt (join token)".

Still not seen: a link sent with the editor in front, when the task itself was started by
`am start -n` (third row of that table). The test is now
`AndroidWindowsTest.mainActivityIsSingleTopNotSingleTask`.

## Addendum (2026-12-23, 21:01 IST): Back asks as the desktop's close button (issue 629)

Replaces "Back" at the top and the first point of "leaving a session": Back from the IDE screen asks about running
terminals, then the backend's "Stop the IDE Backend or Keep It Running". Cancel, or Back on the question, stays. Without a
connection it leaves without the backend's question. Back still closes the keyboard, a popup or a dialog first, and goes
from a tool window page to the editor. Details: [plans/close-project.md](plans/close-project.md).

## Addendum (2026-12-24, 14:11 IST): lost edits are named after a crash too (issue 530)

The names were stored on the way to the background only. Now `ConnectController.storeUnconfirmedEdits` looks each second
for as long as a connection lasts, on Android and on the desktop, and writes only when the names change:

| State | A file is stored |
|---|---|
| connection down, or the app in the background | at the next look |
| connection up, app in front | when two looks in a row find it, so a key press on its way isn't stored |

Leaving or quitting with the connection up removes the names, as those edits are sent. Still only names, never the text.

Live on the desktop: connection cut, "// lost" typed in `Main.java`, the process ended with `kill -9`; the next start said
"Changes Lost", `Main.java`. Typing for about 3 s with the connection up stored nothing. Not tried again on a phone.
Not covered: a crash within the first second after an edit.

## Addendum (2026-12-24, 14:56 IST): the lost text itself is kept (issue 530)

"Changes Lost" now shows the typed text the backend never confirmed, not only the files' names (D28; the user decided it).

| When | `lost-edits.json` |
|---|---|
| Typing with a good connection | no file |
| Disconnected, or the app in the background | written within about a second |
| Connected, but the oldest edit unconfirmed at two looks a second apart | written |
| The backend confirms, or the user presses OK | deleted |

An entry is one place in a file: `{"file":"Main.java","line":7,"text":"int count = 0;"}`. A second loss is added to the first.

- **Where:** `noBackupFilesDir`, which neither a cloud backup nor a device transfer reads. The preferences would be backed up
  (issue 684). A new version replaces the file in one step (`PrivateText`), so a process killed while writing leaves a whole one.
- **Not kept:** text typed into a field without a file. The commit message box and a password field look the same to the client:
  a text control of kind `Unknown`.
- **The dialog** can open while the user types, so its text has the focus: Enter and Escape do nothing there.

## Addendum (2026-12-24, 15:11 IST): what Android may back up (issue 684)

Without rules Android copies every preferences file to the user's cloud backup and to a new device. The manifest now names
`res/xml/data_extraction_rules.xml`, with the same list for `cloud-backup` and `device-transfer`:

| Kept in the backup | Holds |
|---|---|
| `shared_prefs/ideate.xml` | theme and layout, keymap, abbreviations, recent action ids, search filters and file masks, the last settings page |
| `files/keymaps/` | the user's own keymaps |

| Left out | Holds |
|---|---|
| `connection.xml` | the last join link with its token, saved screen, open editors, trusted domains, the windows' places (by host and project) |
| `connection-history.xml` | the history's links |
| `ssh.xml` | hosts, user names, known host keys, hidden projects |
| `ssh-secrets.xml` | keys, passphrases, passwords, encrypted with a key that never leaves the device |
| `files/jetbrains/`, `no_backup/` | workspaces, the lost text |

- **A list of what is taken, not of what is left out:** a file added later stays out until someone names it. So private
  things must not go into the `ideate` preferences. Trusted domains and the windows' places were there and are moved at the
  first start.
- **Not `allowBackup="false"`:** the settings are worth keeping, and on some manufacturers' devices it doesn't stop the
  transfer to a new device (developer.android.com, "Android 12 backup and restore").
- **Only `dataExtractionRules`:** `fullBackupContent` is for Android 11 and lower; Ideate needs Android 14.
- **Secrets from another device** can't be decrypted. They count as not saved, so the password or key is asked for again.
- **An older backup** still has the old files until the next one replaces it: only the latest is stored per device, made
  about once a day when idle on Wi-Fi. Restored by a version with these rules, the old files are skipped:
  `BackupAgent.isFileEligibleForRestore` (Android 14 and 15 sources) checks the installed app's rules.

Tried with unit tests on the merged manifest and the rules, not with a real backup.

## Addendum 2026-12-24 16:19 IST: no method above 255 registers (issue 706)

The app stopped with a `VerifyError` as soon as a file opened, after a small change to `EditorView`: "copy-reference
v0<-v265 type=BooleanConstant". The function had about 305 registers in the dex file. Above 255 the Android compiler (D8
9.3.16, part of the Android Gradle plugin 9.3.0) has to move values between registers, and it put the parameter
`topEndOverlay` and a constant `true` into the same one. Android checks a class when it is first used and refuses it
then. The desktop, the tests and the Android build show nothing of it. D8 9.5.39, 9.6.3 and 9.7.0-alpha04 don't make the
mistake on the same class; that doesn't prove that they can't.

So no method of Ideate's own classes may have more than 255 registers. The full check before a push reads them from the
APK's dex files (`dexdump`) and names each method over the limit. `EditorView` has 201 now. What helped:

| Cause | Registers | Remedy |
|---|---|---|
| Each local variable keeps its register to the end of the function | 1 each | `EditorViewState.kt`: the states in groups (`EditorHover`, `EditorPress`, `EditorCaretMemory`, `EditorFocus`, `EditorLatest`) |
| Compose's `Box` and `Column` are inline | about 20 for each nested one | `OwnMethodBox`, `OwnMethodColumn`: the content is a method of its own |

## Addendum 2026-12-24 17:18 IST: time per key press (issue 710)

UI thread time per typed letter on a Redmi `23076RN4BI`, 20 letters, mean of three rounds (`dumpsys gfxinfo framestats`,
`HandleInputStart` to `SyncQueued` of all frames, divided by the letters):

| File | Build | Before | After |
|---|---|---|---|
| 3,000 lines, 1,202 warnings | debuggable | 223 ms | 189 ms |
| 3,000 lines, 1,202 warnings | not debuggable | 142 ms | 142 ms |
| 292 lines, 70 warnings | debuggable | 245 ms | 241 ms |
| 292 lines, 70 warnings | not debuggable | 129 ms | 128 ms |

"After": the loops over all highlights are functions of their own, because Android never compiles `EditorView` (17,000
code units), and the highlights are compared by content once per key press instead of four times. That helps only the
long file in a debuggable build. The same code in a build that isn't debuggable takes 25 to 47 % less.

In a method sample (debuggable, long file, before) recomposition took 66 % of the UI time, drawing 32 %. A key press
makes 3 to 6 frames.

## Addendum (2026-12-24, 16:46 IST): lost edits go back by themselves (issue 689)

A start that finds kept edits of an SSH host or This device shows no message any more: the connect page has a line for them, and they go back into their files at the next connection to the project (D68, `plans/unconfirmed-edits.md`). "Changes Lost" still shows for a join link, and for what could not go back. The texts are in `noBackupFilesDir/unconfirmed`.

## Addendum (2026-12-24 20:27 IST): no "Changes Lost" any more (issue 727)

What could not go back opens the merge window after the connection (D71). The connect page keeps its line, whose dialog shows the typed text to copy or discard.

## Addendum (2026-12-25, 02:48 IST): the session belongs to all of Ideate's windows (issue 794)

In a free window (tablet, DeX) the connections window and the project are two windows. `MainActivity` made the
`ConnectController` and closed it in its `onDestroy`, so closing the connections window ended the session of the open
project: its window stayed, but no key did anything and nothing said why.

`IdeateProcess` holds the controller now and knows the windows that use it:

| What happens | The session |
|---|---|
| the connections window is closed, a project is open | goes on |
| the connections window is opened again | goes on; the window has the same connections, no second project window opens |
| the last window is closed | ends; the backend is told |
| Android takes a window away for a while (a new font size, short of memory) | goes on; the window finds it again |
| the session ends by itself or by Back, and only the project's window is open | the connections window opens and says so (D15) |

- A window that Android brings back still has its first join link; it isn't connected a second time.
- What the controller keeps comes from the application, not from the activity. Only the question for Termux's permission
  needs a window: `IdeateProcess.askTermuxPermission`.
- Rotation and resizing never took the windows away (`configChanges` in the manifest).
- Tests: `SessionWindowsTest`. Each Android test class has a process of its own now (`forkEvery`): in a shared one the
  second class whose content asks for the focus never got it.

## Addendum (2026-12-25, 05:20 IST): `adb shell input text` loses letters with Gboard (issue 807)

`input text` sends its keys with no time between them. With Gboard a sign or digit after letters then loses the word
before it. The search field of Android's own Settings does the same as Ideate, so it isn't Ideate's:

| Sent in one call | Arrives |
|---|---|
| `abcd` | `abcd` |
| `abc:` | `:` |
| `abc.` | `.` |
| `aa1bb2` | `12` |

In checks, send each letter with its own `input text` call. A hardware keyboard typed on very fast wasn't tried.

## Addendum (2026-12-28, 00:07 IST): a Back swipe that starts over a popup (issue 965)

Compose has Android ignore the Back gesture over a popup's whole area (`PopupProperties.excludeFromSystemGesture`, on by
default). Android honours that for the lowest 200 dp of the area only, so a swipe further up did work. On a phone a popup
is often as wide as the screen, and a swipe low over Recent Files did nothing, while the Back key closed it.

It is switched off for Ideate's popups: common code passes their properties through `LocalPopupProperties`, and Android's
`withBackGesture` changes the one value. A new `Popup` has to do that too. The backend's dialogs (`LuxDialogView`) don't
yet. A press beside a popup still closes it as soon as the finger goes down, as with every Android popup.

Checked on a phone emulator, 393 dp wide, with Recent Files before and after. Test: `BackGestureOverPopupTest`.

## Addendum (2026-12-28, 00:07 IST): the search field and the word the soft keyboard marks (issue 966)

A soft keyboard marks the word being typed (`TextFieldValue.composition`). A field that gives Compose a value without that
mark makes Android start the connection to the keyboard anew; the keyboard marks the word again, and so on without end.
The field of a tree's Speed Search did that: 93 new connections in 3 seconds with `alph` typed in Project, none now.

So a `BasicTextField` that builds its `TextFieldValue` from a plain text has to keep the last value it was given while the
text is the same (`FocusedSearchText`). Checked on a phone emulator with Gboard. Test: `FocusedSearchTextTest`.

## Addendum (2026-12-28, 00:43 IST): the completion list and the soft keyboard when the tablet turns (issue 948)

IntelliJ has no rule for a window whose size changes with the list open. `LookupImpl.addListeners` closes the list when the
text, caret or selection changes without it, on a click in the editor, when the editor stops showing and when the window
is moved. So the list stays open when the tablet turns. A plain Android text field (the search of Android's Settings)
keeps the keyboard on a turn too.

In Ideate each `screenLayout` is a tree of its own. The editor's view moves into the new one, and Compose takes the focus
from a view that moves. For a moment the editor had no focus: Android closed the keyboard for about 1.5 s, and
`EditorView` sometimes closed the list.

- With the keyboard open, the editor takes the focus as soon as it is placed in the new layout
  (`EditorWindowState.takesFocusOncePlaced`).
- With the keyboard closed, it gets the focus a moment later as before (`KeepFocusInNewLayout`). Taken at once, it would
  open the keyboard.
- The list closes only if the editor is still without the focus one frame later.

Checked on a phone emulator set to 1600 x 2560 at 320 dpi with Gboard: list and keyboard open, and keyboard closed with no
list. Not checked: a real tablet, and the list with a hardware keyboard. Tests:
`EditorSplitsTest.lettersTypedWhileATabletTurnsArrive`, `EditorLookupTest.theListStaysOpenWhenTheFocusIsBackAFrameLater`.

## Addendum (2026-12-28, 00:48 IST): the saved connection after a crash, and Escape with the soft keyboard (issues 926, 950)

When the app goes to the background, Ideate saves the connection, and the next start goes back to it if Android ended the
process. A new connection left the older saved one in place. Example: saved with `tcp://192.168.0.105:5990`, then
connected to `tcp://192.168.0.105:5991`, then a crash: the next start went to 5990 and said the backend was restarted.
Now an accepted connection to another backend empties the saved one, and the next start after a crash shows the connect
screen. A reconnect to the same backend keeps it. An SSH connection is never saved, so before this the older one also came
back when Android ended the process in the background.

With the soft keyboard open, the first Escape of a hardware keyboard closes the soft keyboard and the second one goes to
the dialog, popup or editor, as in every Android text field. Seen with Rename and the editor, and in the search of
Android's Settings.

## Addendum (2026-12-29, 01:47 IST): the focus after a connect with a hardware keyboard (issues 867, 984)

After a connect on Android no view had the focus, so that the soft keyboard stays closed. With a hardware keyboard the
letters went nowhere until a tap in the editor. Now the restored editor has the focus when Android reports a keyboard with
letters that isn't folded away (`Configuration.keyboard`, `hardKeyboardHidden`), as on the desktop. Without one nothing
changes. A keyboard attached after the connect gives the editor no focus by itself.

Seen on the tablet with a simulated USB keyboard (`qwerty` in Android's configuration), typing without a tap:

| | Letters sent after the connect | Letters in the file |
|---|---|---|
| before | 16 | 0 |
| now | 20 | 20 |
| now, without a keyboard | 2 (sent by adb) | 0, soft keyboard closed |

The keyboard app shows its small bar while the keyboard is attached. When it is taken away with the focus in the text, the
soft keyboard opens. A letter typed before the file is loaded is lost. Not checked: a real keyboard.

A file opened by keys after a start without any press has the caret and takes the letters, also without a hardware keyboard
(issue 867, by the change for issue 900).

## Addendum (2026-12-29, 04:05 IST): the saved screen holds only what it shows (issue 1120)

"The saved screen" and "When it is written" above are partly out of date. The plan with the measured sizes is
[`plans/saved-screen.md`](plans/saved-screen.md).

- Only the file each editor window shows is saved with its text. The other tabs keep their place, name and pin and come
  back empty until the backend sends them.
- Colours, icons, guides and blame are saved for 300 lines around the caret and around the first row on the screen. Texts
  above lines and folds are saved for the whole file, because they decide where a line stands.
- All files on screen together may need 4 million characters, their marks counted with 200 each. The current window's file
  comes first; one that no longer fits is saved without its text.
- What was typed and not yet confirmed by the backend is written before the screen, and `onStop` waits for it (at most
  one second for the answer). Until now the first look at it still counted Ideate as in front and stored nothing; only
  the second, a second later, did. When the screen can't be saved, a log line says so and nothing else is lost.
- The saved screen opens where the user was reading, also far from the caret.
- It is written to the file `saved-screen.json` in the app's no-backup folder, no longer to the preference
  `connection/savedSession`. An old entry there is removed at the next start, so the first start after the update shows
  the connections page once.
