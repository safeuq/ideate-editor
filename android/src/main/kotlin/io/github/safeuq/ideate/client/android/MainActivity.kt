package io.github.safeuq.ideate.client.android

import android.content.Context
import android.content.Intent
import android.graphics.BitmapFactory
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.core.content.edit
import io.github.safeuq.ideate.client.IdeateBundle
import io.github.safeuq.ideate.client.connect.ConnectApp
import io.github.safeuq.ideate.client.connect.ConnectController
import io.github.safeuq.ideate.client.connect.ConnectionHistory
import io.github.safeuq.ideate.client.connect.KeptEdits
import io.github.safeuq.ideate.client.connect.PrivateText
import io.github.safeuq.ideate.client.connect.SshSetup
import io.github.safeuq.ideate.client.connect.StoredFolder
import io.github.safeuq.ideate.client.connect.StoredText
import io.github.safeuq.ideate.client.connect.WindowBoundsStore
import io.github.safeuq.ideate.client.session.ActionHistory
import io.github.safeuq.ideate.client.session.DoNotAskNotifications
import io.github.safeuq.ideate.client.session.DownloadFolders
import io.github.safeuq.ideate.client.session.EncryptedPasswordStore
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
import io.github.safeuq.ideate.client.ui.DarkBars
import io.github.safeuq.ideate.client.ui.keymap.AbbreviationManager
import io.github.safeuq.ideate.client.ui.keymap.KeymapManager
import io.github.safeuq.ideate.client.ui.lux.PngDecoder
import io.github.safeuq.ideate.client.ui.lux.pngDecoder
import io.github.safeuq.ideate.client.ui.theme.IdeScale
import io.github.safeuq.ideate.client.ui.theme.LafManager

/**
 * The connections window: the connect screen (link prompt, backends on this phone, history;
 * docs/connections.md), shared with the desktop ([ConnectApp]). A session opens in
 * [EditorActivity]. For scripted runs: `adb shell am start -n
 * io.github.safeuq.ideate.client.android/.MainActivity --es joinLink '<link>'
 * [--es openFile '<path>']` connects at once.
 */
class MainActivity : ComponentActivity() {
  private lateinit var controller: ConnectController

  /** This window's [IdeateProcess.connections]: a join link connects in [controller]. */
  private val openIntent: (Intent) -> Unit = { intent ->
    intent.getStringExtra("joinLink")?.let { link ->
      controller.connectLink(link, intent.getStringExtra("openFile"))
    }
  }

  /** The restored editor window is on top of this one (this window has stopped). */
  private var editorCovers by mutableStateOf(false)
  private val termuxPermission =
    registerForActivityResult(ActivityResultContracts.RequestPermission()) { controller.refresh() }
  private val askTermuxPermission = { termuxPermission.launch(AndroidTermux.PERMISSION) }

  override fun onCreate(savedInstanceState: Bundle?) {
    edgeToEdge(DarkBars.ofConnectionsWindow())
    super.onCreate(savedInstanceState)
    // The launcher icon, when the task was started some other way (`adb shell am start -n`): its
    // intent doesn't match the task's first one, so Android stacks a second connections window
    // over the editor, with a controller of its own. Close it: the editor below shows again.
    if (
      !isTaskRoot &&
        intent.action == Intent.ACTION_MAIN &&
        intent.hasCategory(Intent.CATEGORY_LAUNCHER)
    ) {
      finish()
      return
    }
    reportLuxScreen()
    // A connections window already lives (issue 364: one controller per process): it takes this
    // intent, e.g. `am start … --es joinLink`, and this one closes, so the editor above it stays.
    IdeateProcess.connections?.let { live ->
      live(intent)
      finish()
      return
    }
    window.isNavigationBarContrastEnforced = false
    // Lux dialogs' images (ui/lux/LuxImages.kt).
    pngDecoder = PngDecoder { bytes ->
      BitmapFactory.decodeByteArray(bytes, 0, bytes.size)?.asImageBitmap()
    }
    movePrivateTexts(this)
    // IntelliJ's laf.xml (LafManager), read once per process before the first composition.
    if (LafManager.storage == null) {
      val lafText = preferenceText("ideate", "laf.xml")
      LafManager.storage = lafText
      LafManager.loadState(lafText.read())
    }
    // IntelliJ's keymap.xml (KeymapManager), read once per process.
    if (KeymapManager.storage == null) {
      val keymapText = preferenceText("ideate", "keymap.xml")
      KeymapManager.storage = keymapText
      KeymapManager.folder = StoredFolder(filesDir.resolve("keymaps"))
      KeymapManager.loadUserKeymaps()
      KeymapManager.loadState(keymapText.read())
    }
    // IntelliJ's abbrevs.xml (AbbreviationManager), read once per process.
    if (AbbreviationManager.storage == null) {
      val abbreviationsText = preferenceText("ideate", "abbrevs.xml")
      AbbreviationManager.storage = abbreviationsText
      AbbreviationManager.loadState(abbreviationsText.read())
    }
    // IntelliJ's ActionHistoryManager: the Actions tab's recent actions.
    if (ActionHistory.storage == null) {
      val actionHistoryText = preferenceText("ideate", "action-history.xml")
      ActionHistory.storage = actionHistoryText
      ActionHistory.loadState(actionHistoryText.read())
    }
    // JetBrains Client's SearchEverywhereConfiguration and FindSettings: Search Everywhere's
    // filters.
    if (SearchSettings.storage == null) {
      val searchSettingsText = preferenceText("ideate", "search-everywhere.json")
      SearchSettings.storage = searchSettingsText
      SearchSettings.loadState(searchSettingsText.read())
    }
    // JetBrains Client's "Narrow down on typing" of the File Structure popup.
    if (FileStructurePopupState.storage == null) {
      val fileStructureText = preferenceText("ideate", "file-structure-popup.json")
      FileStructurePopupState.storage = fileStructureText
      FileStructurePopupState.loadState(fileStructureText.read())
    }
    if (FullValuePopupState.storage == null) {
      val fullValueText = preferenceText("ideate", "full-value-popup.json")
      FullValuePopupState.storage = fullValueText
      FullValuePopupState.loadState(fullValueText.read())
    }
    if (SwitcherPopupState.storage == null) {
      val switcherText = preferenceText("ideate", "switcher-popup.json")
      SwitcherPopupState.storage = switcherText
      SwitcherPopupState.loadState(switcherText.read())
    }
    if (IdeScale.storage == null) {
      val zoomText = preferenceText("ideate", "ide-scale")
      IdeScale.storage = zoomText
      IdeScale.loadState(zoomText.read())
    }
    // IntelliJ's SettingsEditor properties: the Settings window's last page and split.
    if (SettingsDialogState.storage == null) {
      val settingsDialogText = preferenceText("ideate", "settings-dialog.json")
      SettingsDialogState.storage = settingsDialogText
      SettingsDialogState.loadState(settingsDialogText.read())
    }
    if (ToolWindowDefaultLayoutManager.storage == null) {
      val layoutsText = preferenceText("ideate", "tool-window-layouts.json")
      ToolWindowDefaultLayoutManager.storage = layoutsText
      ToolWindowDefaultLayoutManager.loadState(layoutsText.read())
    }
    // Not in "ideate", which is backed up.
    if (PasswordAccess.storage == null) {
      val passwordAccessText = preferenceText("connection", "passwordAccess")
      PasswordAccess.storage = passwordAccessText
      PasswordAccess.loadState(passwordAccessText.read())
      val passwords =
        EncryptedPasswordStore(
          AndroidSecretStore(this, "saved-passwords", "ideate-saved-passwords"),
        )
      PasswordAccess.newStore = { passwords }
    }
    // JetBrains Client's TrustedDomainsSettings.
    if (TrustedDomains.storage == null) {
      val trustedDomainsText = preferenceText("connection", "trustedDomains")
      TrustedDomains.storage = trustedDomainsText
      TrustedDomains.loadState(trustedDomainsText.read())
    }
    if (DoNotAskNotifications.storage == null) {
      // It names hosts and projects, so it stays out of the backup, as the trusted domains do.
      val doNotAskText = preferenceText("connection", "doNotAskNotifications")
      DoNotAskNotifications.storage = doNotAskText
      DoNotAskNotifications.loadState(doNotAskText.read())
    }
    if (NotificationsConfiguration.storage == null) {
      val notificationsText = preferenceText("ideate", "notifications.json")
      NotificationsConfiguration.storage = notificationsText
      NotificationsConfiguration.loadState(notificationsText.read())
    }
    // Once per process, as each can have a download running.
    if (DownloadFolders.unfinished == null)
      DownloadFolders.start(cacheDir.resolve("downloads"), android.os.Process.myPid().toLong()) {
        false
      }
    val fonts = AndroidResources.fonts(this)
    val icons =
      AndroidResources.SvgIcons(AndroidResources.iconJar(this), resources.displayMetrics.density)
    // A project's window that stayed open has kept the session (issue 794).
    val kept = IdeateProcess.controller
    var editorIsOpen = kept?.session != null && IdeateProcess.editorIsOpen
    controller = kept ?: newController()
    IdeateProcess.opened(this)
    // One that comes back still has its first intent, whose link is connected already.
    if (kept == null || savedInstanceState == null) openIntent(intent)

    IdeateProcess.controller = controller
    IdeateProcess.connections = openIntent
    IdeateProcess.askTermuxPermission = askTermuxPermission
    IdeateProcess.fonts = fonts
    IdeateProcess.icons = icons
    IdeateProcess.windowBounds = WindowBoundsStore(preferenceText("connection", "windowBounds"))
    // The editor window was open when Android ended the process: it opens again at once with its
    // saved screen, and this window shows nothing until it covers it.
    val restored = kept == null && restoresSavedScreen(intent, controller)

    setContent {
      // A session shows in the editor window (EditorActivity); this one stays the connections
      // window.
      val connected = controller.session != null
      LaunchedEffect(connected) {
        if (connected && !editorIsOpen)
          EditorActivity.start(this@MainActivity, controller.openedAs())
        editorIsOpen = false
      }
      IdeateWindow(fonts, icons, DarkBars::ofConnectionsWindow) {
        if (!(restored && connected && !editorCovers))
          ConnectApp(controller, fonts, Modifier.windowInsetsPadding(appInsets()))
      }
    }
  }

  /** It outlives this window, so nothing in it may hold the activity. */
  private fun newController(): ConnectController {
    val termux = AndroidTermux(applicationContext) { IdeateProcess.askTermuxPermission?.invoke() }
    val termuxSsh = AndroidOpenSshFiles(termux)
    // The same preference files and keys as before the connect screen moved to shared code, so
    // history survives updates.
    return ConnectController(
      history = ConnectionHistory(preferenceText("connection-history", "entries")),
      lastLink = preferenceText("connection", "joinLink"),
      lastFile = preferenceText("connection", "openFile"),
      openEditors =
        OpenEditors(
          preferenceText("connection", "openEditors"),
          JetBrainsWorkspace(emptyList(), filesDir.resolve("jetbrains")),
          uiChoices = preferenceText("connection", "uiChoices"),
        ),
      termux = termux,
      savedSession = PrivateText(noBackupFilesDir.resolve("saved-screen.json")),
      exitChoices = preferenceText("connection", "exitChoices"),
      storedLostEdits = PrivateText(noBackupFilesDir.resolve("lost-edits.json")),
      storedKeptEdits = KeptEdits(noBackupFilesDir.resolve("unconfirmed")),
      ssh =
        SshSetup(
          hosts = preferenceText("ssh", "hosts"),
          knownHosts = preferenceText("ssh", "known_hosts"),
          hiddenProjects = preferenceText("ssh", "hiddenProjects"),
          secrets = AndroidSecretStore(this),
          // Termux's ~/.ssh, offered while Termux is installed and has the permission.
          openSsh = { if (termux.isInstalled && termux.hasPermission) termuxSsh else null },
          openSshLabel = IdeateBundle.message("ssh.openssh.termux.folder"),
          openSshFolder = IdeateBundle.message("ssh.openssh.termux.folder"),
          openSshMakeKeyAdvice = IdeateBundle.message("ssh.openssh.termux.make.key"),
          openSshIsDefault = true,
          // Extra trust only: a Termux failure here must not stop hosts that don't use ~/.ssh.
          alsoKnownHosts = {
            if (termux.isInstalled && termux.hasPermission) {
              runCatching { termuxSsh.knownHosts() }
                .onFailure { failure ->
                  println("Termux known_hosts not read: ${failure.message}")
                }
                .getOrNull()
            } else null
          },
          remoteHostFor = RemoteHosts::forSession,
          deviceName = android.os.Build.MODEL,
        ),
    )
  }

  // A link sent while this window is on top (or brought forward by an intent flag).
  override fun onNewIntent(intent: Intent) {
    super.onNewIntent(intent)
    openIntent(intent)
  }

  // With the screen off the activities stop; a dropped connection is retried once one starts
  // again.
  override fun onStart() {
    super.onStart()
    IdeateProcess.started(1)
  }

  override fun onStop() {
    editorCovers = true
    IdeateProcess.started(-1)
    super.onStop()
  }

  // The session goes on while a project's window is open.
  override fun onDestroy() {
    // A second window closed at once in onCreate has no controller.
    if (!::controller.isInitialized) return super.onDestroy()
    if (IdeateProcess.connections === openIntent) IdeateProcess.connections = null
    if (IdeateProcess.askTermuxPermission === askTermuxPermission)
      IdeateProcess.askTermuxPermission = null
    IdeateProcess.destroyed(this)
    super.onDestroy()
  }

  /** [file] `ideate` is in Android's backups (res/xml/data_extraction_rules.xml), others aren't. */
  private fun preferenceText(file: String, key: String): StoredText {
    val preferences = getSharedPreferences(file, Context.MODE_PRIVATE)
    return object : StoredText {
      override fun read(): String? = preferences.getString(key, null)

      override fun write(text: String) = preferences.edit { putString(key, text) }
    }
  }
}

/**
 * Trusted domains and the windows' places, which name hosts and projects, used to be in the
 * settings' file, which is backed up (issue 684).
 */
internal fun movePrivateTexts(context: Context) {
  val settings = context.getSharedPreferences("ideate", Context.MODE_PRIVATE)
  val connection = context.getSharedPreferences("connection", Context.MODE_PRIVATE)
  for ((old, new) in
    listOf("trusted-domains.json" to "trustedDomains", "window-bounds.json" to "windowBounds")) {
    val text = settings.getString(old, null) ?: continue
    connection.edit(commit = true) { putString(new, text) }
    settings.edit { remove(old) }
  }
  // Up to 18 MB, written again with every other entry (issue 1120); now in saved-screen.json.
  if ("savedSession" in connection) connection.edit { remove("savedSession") }
}

/**
 * Puts back the screen saved when Android ended the process, unless [intent] was started with a
 * join link: that connection is the one wanted.
 */
internal fun restoresSavedScreen(intent: Intent, controller: ConnectController): Boolean =
  intent.getStringExtra("joinLink") == null && controller.restoreSaved()
