package io.github.safeuq.ideate.client

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.toComposeImageBitmap
import androidx.compose.ui.window.FrameWindowScope
import androidx.compose.ui.window.Window
import androidx.compose.ui.window.WindowState
import androidx.compose.ui.window.application
import io.github.safeuq.ideate.client.connect.ConnectApp
import io.github.safeuq.ideate.client.connect.ConnectController
import io.github.safeuq.ideate.client.connect.ConnectScreen
import io.github.safeuq.ideate.client.connect.ConnectionHistory
import io.github.safeuq.ideate.client.connect.EditorApp
import io.github.safeuq.ideate.client.connect.KeptEdits
import io.github.safeuq.ideate.client.connect.PrivateText
import io.github.safeuq.ideate.client.connect.SshSetup
import io.github.safeuq.ideate.client.connect.StoredFolder
import io.github.safeuq.ideate.client.connect.StoredText
import io.github.safeuq.ideate.client.connect.WindowBounds
import io.github.safeuq.ideate.client.connect.WindowBoundsStore
import io.github.safeuq.ideate.client.desktop.AfterShown
import io.github.safeuq.ideate.client.desktop.ApplicationDeactivation
import io.github.safeuq.ideate.client.desktop.ComponentGallery
import io.github.safeuq.ideate.client.desktop.DesktopOpenSshFiles
import io.github.safeuq.ideate.client.desktop.DesktopResources
import io.github.safeuq.ideate.client.desktop.FileSecretStore
import io.github.safeuq.ideate.client.desktop.IdeateLocals
import io.github.safeuq.ideate.client.desktop.KeepsItsPlace
import io.github.safeuq.ideate.client.desktop.KeychainPasswordStore
import io.github.safeuq.ideate.client.desktop.LocalShell
import io.github.safeuq.ideate.client.desktop.LogFile
import io.github.safeuq.ideate.client.desktop.MacFullScreenControlsManager
import io.github.safeuq.ideate.client.desktop.MacSystemShortcuts
import io.github.safeuq.ideate.client.desktop.PlacedWindow
import io.github.safeuq.ideate.client.desktop.ShownProject
import io.github.safeuq.ideate.client.desktop.Snapshots
import io.github.safeuq.ideate.client.desktop.defaultConnectionsBounds
import io.github.safeuq.ideate.client.desktop.placeAround
import io.github.safeuq.ideate.client.desktop.rememberEditorPlace
import io.github.safeuq.ideate.client.desktop.screens
import io.github.safeuq.ideate.client.session.ActionHistory
import io.github.safeuq.ideate.client.session.ConnectionPopupState
import io.github.safeuq.ideate.client.session.DoNotAskNotifications
import io.github.safeuq.ideate.client.session.DockPlace
import io.github.safeuq.ideate.client.session.DownloadFolders
import io.github.safeuq.ideate.client.session.FileStructurePopupState
import io.github.safeuq.ideate.client.session.FullValuePopupState
import io.github.safeuq.ideate.client.session.JetBrainsWorkspace
import io.github.safeuq.ideate.client.session.NotificationsConfiguration
import io.github.safeuq.ideate.client.session.OpenEditors
import io.github.safeuq.ideate.client.session.PasswordAccess
import io.github.safeuq.ideate.client.session.SearchSettings
import io.github.safeuq.ideate.client.session.SettingsDialogState
import io.github.safeuq.ideate.client.session.SwitcherPopupState
import io.github.safeuq.ideate.client.session.ToolWindowDefaultLayoutManager
import io.github.safeuq.ideate.client.session.TrustedDomains
import io.github.safeuq.ideate.client.ssh.RemoteHosts
import io.github.safeuq.ideate.client.ui.ClientScreen
import io.github.safeuq.ideate.client.ui.EditorDockHost
import io.github.safeuq.ideate.client.ui.LocalAppHasFocus
import io.github.safeuq.ideate.client.ui.LocalBringToFront
import io.github.safeuq.ideate.client.ui.LocalEditorDock
import io.github.safeuq.ideate.client.ui.LocalWindowBounds
import io.github.safeuq.ideate.client.ui.dialog.AssignShortcutDialogs
import io.github.safeuq.ideate.client.ui.keymap.AbbreviationManager
import io.github.safeuq.ideate.client.ui.keymap.KeymapManager
import io.github.safeuq.ideate.client.ui.keymap.SystemShortcuts
import io.github.safeuq.ideate.client.ui.lux.PngDecoder
import io.github.safeuq.ideate.client.ui.lux.luxScreenScale
import io.github.safeuq.ideate.client.ui.lux.pngDecoder
import io.github.safeuq.ideate.client.ui.theme.ClientFonts
import io.github.safeuq.ideate.client.ui.theme.IdeScale
import io.github.safeuq.ideate.client.ui.theme.Islands
import io.github.safeuq.ideate.client.ui.theme.LafManager
import io.github.safeuq.ideate.client.ui.theme.SyncThemeWithOs
import io.github.safeuq.ideate.client.ui.theme.ZoomedWindow
import java.awt.Desktop
import java.awt.GraphicsEnvironment
import java.awt.KeyboardFocusManager
import java.awt.Rectangle
import java.io.File
import java.nio.file.Files
import java.nio.file.attribute.PosixFilePermissions
import javax.swing.SwingUtilities
import kotlin.system.exitProcess
import kotlinx.coroutines.flow.map
import org.jetbrains.skia.Image

/**
 * Desktop entry point: the same connect screen as the Android app (Link, backends on this
 * computer's ports 5990 to 5999, history), without Termux. Usage: `[join link]
 * [absolute file path on the backend to open]`; a link connects at once, as the app's `joinLink`
 * extra does. History is kept in `~/.ideate/`.
 */
fun main(arguments: Array<String>) {
  val dataFolder = dataFolder()

  // The app's log file (row 115); a packaged app's console goes nowhere.
  LogFile.install(
    LogFile.path(dataFolder, dataFolderGiven = System.getProperty("ideate.data") != null),
    dataFolder,
  )
  if (arguments.size > 2) {
    System.err.println(
      "Usage: [join link, e.g. tcp://127.0.0.1:5990#jt=…&fp=…] [file path on the backend to open]",
    )
    exitProcess(2)
  }
  // The protocol jars from JetBrains Client 263.7307.200 are class version 69.
  check(Runtime.version().feature() >= 25) {
    "Needs Java 25 or newer (the protocol jars are Java 25 class files); running ${Runtime.version()}"
  }
  val clientLib =
    File(
      requireNotNull(System.getProperty("jetbrains.client.lib")) {
        "System property jetbrains.client.lib is not set (the Gradle run task sets it)"
      },
    )
  nameApplication()
  useSystemAppearance()
  MacFullScreenControlsManager.configureEnable()
  val fonts = DesktopResources.fonts(clientLib)
  Islands.density = DesktopResources.uiDensity()
  // Lux dialogs' images (ui/lux/LuxImages.kt).
  pngDecoder = PngDecoder { bytes ->
    runCatching { Image.makeFromEncoded(bytes).toComposeImageBitmap() }.getOrNull()
  }
  luxScreenScale =
    GraphicsEnvironment.getLocalGraphicsEnvironment()
      .defaultScreenDevice
      .defaultConfiguration
      .defaultTransform
      .scaleX
      .toFloat()
  // Debug aid: CLIENT_GALLERY=<file.png> renders the shared components and exits.
  System.getenv("CLIENT_GALLERY")?.let { target ->
    ComponentGallery.render(File(target), clientLib, fonts)
    exitProcess(0)
  }

  if (dataFolder.mkdirs()) {
    // The history holds client private keys. Windows has no POSIX permissions; the user's home
    // folder protects it there.
    runCatching {
      Files.setPosixFilePermissions(
        dataFolder.toPath(),
        PosixFilePermissions.fromString("rwx------"),
      )
    }
  }
  // IntelliJ's laf.xml (LafManager), before the first composition.
  val lafText = FileText(dataFolder.resolve("laf.xml"))
  LafManager.storage = lafText
  LafManager.loadState(lafText.read())
  // IntelliJ's keymaps folder and keymap.xml (KeymapManager).
  val keymapText = FileText(dataFolder.resolve("keymap.xml"))
  KeymapManager.storage = keymapText
  KeymapManager.folder = StoredFolder(dataFolder.resolve("keymaps"))
  KeymapManager.loadUserKeymaps()
  KeymapManager.loadState(keymapText.read())
  MacSystemShortcuts.install()
  val mutedShortcutsText = FileText(dataFolder.resolve("muted-shortcut-conflicts.json"))
  SystemShortcuts.storage = mutedShortcutsText
  SystemShortcuts.loadState(mutedShortcutsText.read())
  // IntelliJ's abbrevs.xml (AbbreviationManager).
  val abbreviationsText = FileText(dataFolder.resolve("abbrevs.xml"))
  AbbreviationManager.storage = abbreviationsText
  AbbreviationManager.loadState(abbreviationsText.read())
  // IntelliJ's ActionHistoryManager: the Actions tab's recent actions.
  val actionHistoryText = FileText(dataFolder.resolve("action-history.xml"))
  ActionHistory.storage = actionHistoryText
  ActionHistory.loadState(actionHistoryText.read())
  // JetBrains Client's SearchEverywhereConfiguration and FindSettings: Search Everywhere's filters.
  val searchSettingsText = FileText(dataFolder.resolve("search-everywhere.json"))
  SearchSettings.storage = searchSettingsText
  SearchSettings.loadState(searchSettingsText.read())
  // IntelliJ's SettingsEditor properties: the Settings window's last page and split.
  val settingsDialogText = FileText(dataFolder.resolve("settings-dialog.json"))
  SettingsDialogState.storage = settingsDialogText
  SettingsDialogState.loadState(settingsDialogText.read())
  // JetBrains Client's pin and size of the connection widget's popup.
  val connectionPopupText = FileText(dataFolder.resolve("connection-popup.json"))
  ConnectionPopupState.storage = connectionPopupText
  ConnectionPopupState.loadState(connectionPopupText.read())
  // JetBrains Client's size and "Narrow down on typing" of the File Structure popup.
  val fileStructureText = FileText(dataFolder.resolve("file-structure-popup.json"))
  FileStructurePopupState.storage = fileStructureText
  FileStructurePopupState.loadState(fileStructureText.read())
  val fullValueText = FileText(dataFolder.resolve("full-value-popup.json"))
  FullValuePopupState.storage = fullValueText
  FullValuePopupState.loadState(fullValueText.read())
  val switcherText = FileText(dataFolder.resolve("switcher-popup.json"))
  SwitcherPopupState.storage = switcherText
  SwitcherPopupState.loadState(switcherText.read())
  val zoomText = FileText(dataFolder.resolve("ide-scale.txt"))
  IdeScale.storage = zoomText
  IdeScale.loadState(zoomText.read())
  DownloadFolders.storage = FileText(dataFolder.resolve("download-folder.txt"))
  DownloadFolders.start(dataFolder.resolve("downloads"), ProcessHandle.current().pid()) {
    ProcessHandle.of(it).isPresent
  }
  // JetBrains Client's TrustedDomainsSettings; its own list is read at the first start only.
  val workspace = jetBrainsWorkspace(dataFolder)
  val trustedDomainsText = FileText(dataFolder.resolve("trusted-domains.json"))
  TrustedDomains.storage = trustedDomainsText
  TrustedDomains.loadState(trustedDomainsText.read(), workspace::trustedDomains)
  val passwordAccessText = PrivateText(dataFolder.resolve("password-access.json"))
  PasswordAccess.storage = passwordAccessText
  PasswordAccess.loadState(passwordAccessText.read())
  // Elsewhere passwords stay in memory (Deviation D107, docs/deviations.md).
  if (System.getProperty("os.name").startsWith("Mac"))
    PasswordAccess.newStore = ::KeychainPasswordStore
  // Not a FileText: a write that stops halfway must not lose the layouts.
  val layoutsText = PrivateText(dataFolder.resolve("tool-window-layouts.json"))
  ToolWindowDefaultLayoutManager.storage = layoutsText
  ToolWindowDefaultLayoutManager.loadState(layoutsText.read(), workspace::toolWindowLayouts)
  val doNotAskText = FileText(dataFolder.resolve("do-not-ask-notifications.json"))
  DoNotAskNotifications.storage = doNotAskText
  DoNotAskNotifications.loadState(doNotAskText.read())
  val notificationsText = FileText(dataFolder.resolve("notifications.json"))
  NotificationsConfiguration.storage = notificationsText
  NotificationsConfiguration.loadState(notificationsText.read())
  val controller =
    ConnectController(
      history = ConnectionHistory(FileText(dataFolder.resolve("connection-history.json"))),
      lastLink = FileText(dataFolder.resolve("join-link.txt")),
      lastFile = FileText(dataFolder.resolve("open-file.txt")),
      openEditors =
        OpenEditors(
          FileText(dataFolder.resolve("open-editors.json")),
          workspace,
          uiChoices = FileText(dataFolder.resolve("ui-choices.properties")),
          opensWindows = true,
        ),
      termux = null,
      exitChoices = FileText(dataFolder.resolve("exit-choices.properties")),
      storedLostEdits = PrivateText(dataFolder.resolve("lost-edits.json")),
      storedKeptEdits = KeptEdits(dataFolder.resolve("unconfirmed")),
      ssh =
        SshSetup(
          hosts = FileText(dataFolder.resolve("ssh-hosts.json")),
          knownHosts = FileText(dataFolder.resolve("known_hosts")),
          hiddenProjects = FileText(dataFolder.resolve("hidden-projects.json")),
          secrets = FileSecretStore(dataFolder.resolve("secrets")),
          openSsh = { DesktopOpenSshFiles },
          alsoKnownHosts = DesktopOpenSshFiles::knownHosts,
          remoteHostFor = RemoteHosts::forSession,
          deviceName =
            runCatching { java.net.InetAddress.getLocalHost().hostName.substringBefore('.') }
              .getOrDefault("desktop"),
          // This device page: the same scripts, run by this computer's /bin/sh (none on Windows).
          localHost = if (File("/bin/sh").canExecute()) ({ LocalShell.host() }) else null,
        ),
    )
  arguments.firstOrNull()?.let { link -> controller.connectLink(link, arguments.getOrNull(1)) }

  System.getenv("CLIENT_SNAPSHOT")?.let { target ->
    // Without ConnectApp's and EditorApp's effects: the snapshot composes afresh every few seconds
    // and must not
    // refresh or reconnect.
    Snapshots.start(File(target), clientLib, fonts) {
      val session = controller.session
      if (session == null) ConnectScreen(controller.screenState(), controller.actions, fonts)
      else ClientScreen(session.state.value, session)
    }
  }
  val windowBounds = WindowBoundsStore(FileText(dataFolder.resolve("window-bounds.json")))
  val deactivation = ApplicationDeactivation(controller::saveAllDocuments).apply { install() }
  application {
    // Cmd+Q and the app menu's Quit, as MacOSApplicationProvider: macOS's own quit is cancelled and
    // the app exits by itself, after the exit question. Without it AWT ends the process at once.
    DisposableEffect(Unit) {
      val desktop =
        if (Desktop.isDesktopSupported())
          Desktop.getDesktop().takeIf {
            it.isSupported(Desktop.Action.APP_QUIT_HANDLER)
          }
        else null
      desktop?.setQuitHandler { _, response ->
        response.cancelQuit()
        if (AssignShortcutDialogs.open) return@setQuitHandler
        SwingUtilities.invokeLater {
          controller.quit { SwingUtilities.invokeLater(::exitApplication) }
        }
      }
      onDispose { desktop?.setQuitHandler(null) }
    }
    // Two windows, one at a time, as IntelliJ's welcome frame and project frame: the connections
    // window (FlatWelcomeFrame's default 800 × 650), and the editor window while a session is
    // open. Each opens where it was left. Closing the editor window leaves the session, after the
    // exit question; closing the
    // connections window quits.
    val session = controller.session
    if (session == null) {
      // Deviation D54 (docs/deviations.md): where it was left, not only on the same screen.
      val place = remember {
        PlacedWindow(windowBounds.connections, ::screens, ::defaultConnectionsBounds)
      }
      IdeateWindow(
        place.state,
        clientLib,
        fonts,
        onClose = { controller.quit { SwingUtilities.invokeLater(::exitApplication) } },
      ) {
        KeepsItsPlace(window, place) { if (place.moved) windowBounds.connections = place.current() }
        ConnectApp(controller, fonts)
      }
    } else {
      val place = rememberEditorPlace(windowBounds, controller::openedAs)
      IdeateWindow(
        place.window.state,
        clientLib,
        fonts,
        onClose = controller::closeEditorWindow,
      ) {
        KeepsItsPlace(window, place, session) { shown ->
          shown.state.map { ShownProject(it.project.projectId, it.project.shownProject) }
        }
        CompositionLocalProvider(
          LocalWindowBounds provides windowBounds,
          LocalAppHasFocus provides { deactivation.isActive },
          LocalEditorDock provides
            remember(window, clientLib, fonts) { EditorDockWindows(window, clientLib, fonts) },
        ) {
          EditorApp(
            controller,
            session,
            fonts,
            awaitWindowPlace = { projectId ->
              place.awaitPlace(projectId)
              // The window takes its new size in one frame, and the screen is measured in the next.
              repeat(2) { withFrameNanos {} }
            },
          )
        }
      }
    }
  }
}

@OptIn(androidx.compose.ui.ExperimentalComposeUiApi::class)
@Composable
private fun IdeateWindow(
  windowState: WindowState,
  clientLib: File,
  fonts: ClientFonts,
  onClose: () -> Unit,
  title: String = "Ideate",
  /** The main toolbar is in the title bar's place; else the window has the system's title bar. */
  isTitleMerged: Boolean = true,
  content: @Composable FrameWindowScope.() -> Unit,
) {
  Window(onCloseRequest = onClose, title = title, state = windowState) {
    SyncThemeWithOs()
    // While the window is resized, AWT fills the newly uncovered strip with the window's own
    // background before Compose has drawn the new size; AWT's default is white.
    val windowBackground = Islands.windowBackground
    SideEffect { paintWindowBackground(window, windowBackground) }
    ZoomedWindow {
      IdeateLocals(window, clientLib, fonts, isTitleMerged) {
        CompositionLocalProvider(LocalBringToFront provides { bringToFront(window) }) { content() }
      }
    }
  }
}

/** `DockWindow`s, opened from [main]. */
private class EditorDockWindows(
  private val main: java.awt.Window,
  private val clientLib: File,
  private val fonts: ClientFonts,
) : EditorDockHost {
  /** Without a [place] 1200 × 800 a little right of and below [main], as JetBrains Client. */
  @Composable
  override fun Window(
    title: String,
    place: WindowBounds?,
    onPlaced: (() -> DockPlace) -> Unit,
    onClose: () -> Unit,
    content: @Composable () -> Unit,
  ) =
    AfterShown(main::isShowing) {
      val placed = remember {
        PlacedWindow(place, ::screens, { Rectangle(main.x + 100, main.y + 100, 1200, 800) }).also {
          onPlaced(it::dockPlace)
        }
      }
      IdeateWindow(placed.state, clientLib, fonts, onClose, title, isTitleMerged = false) {
        KeepsItsPlace(window, placed) { placed.current() }
        content()
      }
    }

  override fun placeAround(pointer: Offset, size: Size) = placeAround(pointer, size, screens())
}

/**
 * [window] gets the focus from another window of Ideate, e.g. for a tool window asked for in a
 * dock. Not from its own dialog or popup, and not from another app.
 */
private fun bringToFront(window: java.awt.Window) {
  val focused = KeyboardFocusManager.getCurrentKeyboardFocusManager().focusedWindow ?: return
  if (generateSequence(focused) { it.owner }.last() === window) return
  window.toFront()
  window.requestFocus()
}

/**
 * Where JetBrains Client keeps its per-project files on this computer: the product folders (e.g.
 * `~/Library/Application Support/JetBrains/IntelliJIdea2026.3`) of the OS's JetBrains config
 * folder, newest version first. The system property `ideate.jetbrains.config` names the one folder
 * to use instead, for tests.
 */
internal fun jetBrainsWorkspace(
  dataFolder: File,
  override: String? = System.getProperty("ideate.jetbrains.config"),
  home: String = System.getProperty("user.home"),
): JetBrainsWorkspace {
  override?.let {
    return JetBrainsWorkspace(listOf(File(override)), File(override))
  }
  val configFolders =
    listOfNotNull(
      File(home, "Library/Application Support/JetBrains"),
      File(home, ".config/JetBrains"),
      System.getenv("APPDATA")?.let { File(it, "JetBrains") },
    )
  val productFolders =
    configFolders
      .flatMap { it.listFiles { folder -> folder.isDirectory }.orEmpty().toList() }
      // `IntelliJIdea2026.3` -> `02026.00003`, so the newest sorts first.
      .sortedByDescending { folder ->
        folder.name.dropWhile { !it.isDigit() }.split('.').joinToString(".") { it.padStart(5, '0') }
      }
  return JetBrainsWorkspace(productFolders, dataFolder.resolve("jetbrains"))
}

/** One stored string in a file under `~/.ideate`. */
private class FileText(private val file: File) : StoredText {
  override fun read(): String? = file.takeIf { it.isFile }?.readText()

  override fun write(text: String) = file.writeText(text)
}

/**
 * The AWT window's own background and its content pane's: what AWT shows in a strip that was just
 * uncovered.
 */
internal fun paintWindowBackground(
  window: javax.swing.JFrame,
  color: androidx.compose.ui.graphics.Color,
) {
  val awtBackground = java.awt.Color(color.toArgb())
  window.background = awtBackground
  window.contentPane.background = awtBackground
}

/**
 * Ideate's data folder: `-Dideate.data=<folder>` keeps test runs out of the user's own ~/.ideate
 * (row 111).
 */
internal fun dataFolder(
  override: String? = System.getProperty("ideate.data"),
  home: String = System.getProperty("user.home"),
): File = override?.let(::File) ?: File(home, ".ideate")

/**
 * The name macOS shows for the app, e.g. in the Keychain's question; without it that is the main
 * class, "MainKt". Call before AWT starts.
 */
internal fun nameApplication() {
  System.setProperty("apple.awt.application.name", "Ideate")
}

/**
 * As JetBrains Client's jetbrains_client.vmoptions: AWT's own parts (menus, file choosers) follow
 * macOS's dark or light mode. Call before AWT starts.
 */
internal fun useSystemAppearance() {
  System.setProperty("apple.awt.application.appearance", "system")
}
