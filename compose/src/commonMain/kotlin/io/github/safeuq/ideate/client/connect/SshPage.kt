package io.github.safeuq.ideate.client.connect

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.safeuq.ideate.client.IdeateBundle
import io.github.safeuq.ideate.client.ssh.LoginMethod
import io.github.safeuq.ideate.client.ssh.OpenSshKeyState
import io.github.safeuq.ideate.client.ui.LocalIcons
import io.github.safeuq.ideate.client.ui.MenuItem
import io.github.safeuq.ideate.client.ui.component.CheckboxRow
import io.github.safeuq.ideate.client.ui.component.DefaultButton
import io.github.safeuq.ideate.client.ui.component.OutlinedButton
import io.github.safeuq.ideate.client.ui.component.RadioButtonRow
import io.github.safeuq.ideate.client.ui.component.TextField
import io.github.safeuq.ideate.client.ui.dialog.DialogAction
import io.github.safeuq.ideate.client.ui.dialog.DialogWrapper
import io.github.safeuq.ideate.client.ui.dialog.MessageDialog
import io.github.safeuq.ideate.client.ui.dialog.MessageKind
import io.github.safeuq.ideate.client.ui.theme.ClientFonts
import io.github.safeuq.ideate.client.ui.theme.Islands
import io.github.safeuq.ideate.client.ui.theme.LocalClientFonts
import io.github.safeuq.ideate.client.ui.theme.editor
import io.github.safeuq.ideate.client.ui.theme.label
import io.github.safeuq.ideate.client.ui.theme.uiWrappedText
import kotlinx.coroutines.delay

/**
 * Gateway's SSH page (captured from Gateway 2026.3, 2026-11-17): "Recent SSH Projects" with New
 * Project, a search row, then one group per host (`user@host`, its state at the right, Reconnect,
 * Open Project, the host menu) with the host's recent projects under it. With no hosts it shows
 * [EmptySshPage] instead, as Gateway does.
 */
@Composable
internal fun SshPage(state: SshPageState, actions: SshActions, styles: ConnectStyles) {
  var search by remember { mutableStateOf("") }
  // The host whose error popup is open, from a tap on its
  // "Host unreachable".
  var shownError by remember { mutableStateOf<SshHostView?>(null) }
  // Gateway's polling while the page shows: every 10 s, unreachable hosts every 30 s.
  LaunchedEffect(Unit) {
    actions.poll(true)
    var tick = 0
    while (true) {
      delay(10_000)
      tick++
      actions.poll(tick % 3 == 0)
    }
  }
  if (state.hosts.isEmpty()) {
    EmptySshPage(actions, styles)
    return
  }
  Header(IdeateBundle.message("ssh.recent.projects"), styles) {
    OutlinedButton(IdeateBundle.message("connect.new.project"), onClick = actions.newConnection)
  }
  SearchRow(search, { search = it }, styles)
  Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
    state.hosts.forEachIndexed { index, host ->
      if (index > 0)
        Box(Modifier.padding(top = 12.dp).fillMaxWidth().height(1.dp).background(Gateway.divider))
      HostSection(host, host.entry.name, search, actions, styles) {
        shownError = it
      }
    }
  }
  shownError?.let { host ->
    MessageDialogOk(
      ConnectMessage(host.error.orEmpty(), MessageKind.ERROR, title = host.entry.name),
    ) {
      shownError = null
    }
  }
}

/**
 * Gateway's SSH page with no hosts (`RemoteRecentConnectionsPanel.createEmptyRecentProjectsPanel`):
 * the title without New Project or the search row, then the 64 px SSH icon, "Work on your code on"
 * / "another host using SSH" and one default New Project button, centred. Gaps from Gateway: the
 * group starts 137 below the title and the two lines sit with no gap between them. Measured on a
 * running Gateway 2026.3 (2026-11-30), the New Project button's box starts 23 pt below the second
 * line's box, and Darcula draws the button 3 pt inside its box, so the drawn button is 26 pt below
 * the text. Ideate's DefaultButton is drawn at the edge of its box, so the spacer is 26 dp. (The
 * earlier reading of `BottomGap.MEDIUM` + `TopGap.MEDIUM` = 40 did not match the running app.)
 * Gateway's button also has a "Connect to Host…" drop-down; Ideate's New Project has none, so it is
 * left out here too.
 */
@Composable
private fun EmptySshPage(actions: SshActions, styles: ConnectStyles) {
  Header(IdeateBundle.message("ssh.recent.projects"), styles, divider = false) {}
  Column(
    Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(top = 137.dp),
    horizontalAlignment = Alignment.CenterHorizontally,
  ) {
    LocalIcons.current.painter("icons/ssh_64.svg")?.let {
      Image(it, contentDescription = null, modifier = Modifier.size(64.dp))
    }
    Spacer(Modifier.height(6.dp))
    BasicText(IdeateBundle.message("ssh.empty.line1"), style = styles.body)
    BasicText(IdeateBundle.message("ssh.empty.line2"), style = styles.body)
    Spacer(Modifier.height(26.dp))
    DefaultButton(IdeateBundle.message("connect.new.project"), onClick = actions.newConnection)
  }
}

/** One host's group on the SSH page: its line ([HostHeader]) and its recent projects. */
@Composable
internal fun HostSection(
  host: SshHostView,
  title: String,
  search: String,
  actions: SshActions,
  styles: ConnectStyles,
  onShowError: (SshHostView) -> Unit,
) {
  HostHeader(host, title, removable = true, actions, styles, onShowError)
  val reachable = host.phase == SshHostView.Phase.READY
  val projects =
    host.projects.filter {
      search.isBlank() || it.projectPath.contains(search.trim(), ignoreCase = true)
    }
  if (reachable && host.projects.isEmpty())
    Notice(IdeateBundle.message("ssh.projects.after.first.connection"), styles)
  projects.forEach { project ->
    ProjectRowView(
      ProjectRow(
        title = project.projectPath,
        ide =
          host.ides
            .firstOrNull { it.idePath == project.idePath }
            ?.let { "${it.name} ${it.version}" },
        running = project.running,
        lastActive = project.dateLastOpened,
        onOpen = { actions.openProject(host.entry, project) },
        onStop = if (project.running) ({ actions.stopProject(host.entry, project) }) else null,
        onRemove = { actions.removeRecent(host.entry, project) },
        enabled = reachable,
        middleEllipsis = true,
      ),
      styles,
    )
  }
}

/** A host's line above its projects: its name, its state, Reconnect, Open Project and the menu. */
@Composable
internal fun HostHeader(
  host: SshHostView,
  title: String,
  removable: Boolean,
  actions: SshActions,
  styles: ConnectStyles,
  onShowError: (SshHostView) -> Unit,
) {
  val (status, color) =
    when (host.phase) {
      SshHostView.Phase.CONNECTING ->
        IdeateBundle.message("connect.progress.connecting") to Islands.textSecondary
      SshHostView.Phase.READY -> null to Islands.textSecondary
      SshHostView.Phase.UNREACHABLE -> IdeateBundle.message("ssh.host.unreachable") to Gateway.error
      SshHostView.Phase.AUTHENTICATE ->
        IdeateBundle.message("ssh.host.authenticate") to Islands.link
    }
  HostGroup(
    title,
    styles,
    icons =
      buildList {
        if (host.phase == SshHostView.Phase.UNREACHABLE) {
          add(
            HeaderIcon("expui/general/refresh.svg", IdeateBundle.message("ssh.reconnect")) {
              actions.reconnect(host.entry)
            },
          )
        }
        add(
          HeaderIcon("expui/general/add.svg", IdeateBundle.message("ssh.open.project")) {
            actions.newProjectOn(host.entry)
          },
        )
      },
    menu =
      listOfNotNull(
        MenuItem(IdeateBundle.message("ssh.reconnect")) { actions.reconnect(host.entry) },
        MenuItem(IdeateBundle.message("ssh.open.project")) { actions.newProjectOn(host.entry) },
        if (removable)
          MenuItem(IdeateBundle.message("ssh.remove.host")) { actions.removeHost(host.entry) }
        else null,
      ),
    status = status,
    statusColor = color,
    onStatusClick =
      when {
        host.phase == SshHostView.Phase.AUTHENTICATE -> ({
            actions.authenticateHost(host.entry)
          })
        host.phase == SshHostView.Phase.UNREACHABLE && host.error != null -> ({
            onShowError(host)
          })
        else -> null
      },
  )
}

/** The SSH dialogs, the folder browser and the progress popup, above whichever page shows. */
@Composable
internal fun SshOverlays(state: SshPageState, actions: SshActions, fonts: ClientFonts) {
  var browsing by remember { mutableStateOf(false) }
  when (val dialog = state.dialog) {
    is SshDialog.NewConnection ->
      NewConnectionDialog(
        dialog,
        state.offersOpenSsh,
        state.openSshLabel,
        state.openSshFolder,
        state.openSshMissingKeyText,
        actions,
        fonts,
      )
    is SshDialog.ChooseIde ->
      if (browsing || dialog.folderOnly) {
        FolderChooser(
          title =
            if (dialog.folderOnly) IdeateBundle.message("connect.select.folder")
            else IdeateBundle.message("ssh.choose.remote.project"),
          initialPath = dialog.projectPath.ifBlank { dialog.home },
          listFolders = actions.listFolders(dialog.host),
          onChoose = { folder ->
            browsing = false
            actions.projectPathChanged(folder)
            if (dialog.folderOnly) actions.startAndConnect()
          },
          onCancel = { if (dialog.folderOnly) actions.cancelDialog() else browsing = false },
          root = dialog.root,
          home = dialog.home,
          refused = dialog.error.takeIf { dialog.folderOnly },
          onRefusedClosed = actions.dialogErrorClosed,
        )
      } else ChooseIdeDialog(dialog, actions, fonts, onBrowse = { browsing = true })
    is SshDialog.Authenticate -> AuthenticateDialog(dialog, actions, fonts)
    null -> Unit
  }
  state.progress?.let { StartProgress(it.title, it.detail, fonts, actions.cancelProgress) }
  state.message?.let { message -> MessageDialogOk(message, actions.dismissMessage) }
  // Last, so it is above the Connect to SSH dialog that is waiting for the answer.
  state.question?.let { question -> QuestionDialog(question, actions) }
}

/**
 * A host key question (unknown or changed key) in IntelliJ's message dialog, while the connection
 * waits. It used to show in the page, under the modal Connect to SSH dialog, where its buttons
 * couldn't be reached.
 */
@Composable
private fun QuestionDialog(question: Question, actions: SshActions) {
  val cancel =
    DialogAction(
      IdeateBundle.message("dialog.cancel"),
      isCancel = true,
      onClick = actions.cancelQuestion,
    )
  // Gateway's title; Cancel starts focused, so a stray Enter doesn't trust a key.
  MessageDialog(
    title = IdeateBundle.message("ssh.connecting.title"),
    message = question.text,
    kind = question.kind,
    actions = listOf(DialogAction(question.confirm, onClick = actions.answerQuestion), cancel),
    onCancel = actions.cancelQuestion,
    focused = cancel,
  )
}

/**
 * Gateway's "Connect to SSH": Username, Host, Port, how to log in, Check Connection and Continue.
 */
@Composable
private fun NewConnectionDialog(
  dialog: SshDialog.NewConnection,
  offersOpenSsh: Boolean,
  openSshLabel: String,
  openSshFolder: String,
  openSshMissingKeyText: String,
  actions: SshActions,
  fonts: ClientFonts,
) {
  val form = dialog.form
  DialogWrapper(
    IdeateBundle.message("ssh.connect.title"),
    actions =
      listOf(
        DialogAction(
          if (dialog.checking) IdeateBundle.message("ssh.checking.connection")
          else IdeateBundle.message("ssh.check.connection"),
        ) {
          if (!dialog.checking) actions.checkAndContinue()
        },
        DialogAction(
          IdeateBundle.message("dialog.cancel"),
          isCancel = true,
          onClick = actions.cancelDialog,
        ),
      ),
    onCancel = actions.cancelDialog,
    error = dialog.error,
    onErrorClosed = actions.dialogErrorClosed,
  ) {
    LabeledField(
      IdeateBundle.message("ssh.form.username"),
      form.user,
      { actions.formChanged(form.copy(user = it)) },
    )
    LabeledField(
      IdeateBundle.message("ssh.form.host"),
      form.host,
      { actions.formChanged(form.copy(host = it)) },
    )
    LabeledField(
      IdeateBundle.message("ssh.form.port"),
      form.port,
      { actions.formChanged(form.copy(port = it)) },
    )
    BasicText(IdeateBundle.message("ssh.form.authentication"), style = fonts.label())
    RadioButtonRow(
      IdeateBundle.message("ssh.form.ideate.key"),
      form.method == LoginMethod.GENERATED_KEY,
    ) {
      actions.formChanged(form.copy(method = LoginMethod.GENERATED_KEY))
    }
    if (form.method == LoginMethod.GENERATED_KEY) {
      dialog.publicKey?.let { publicKey -> PublicKeyBlock(publicKey, fonts) }
    }
    RadioButtonRow(
      IdeateBundle.message("ssh.form.private.key"),
      form.method == LoginMethod.KEY_FILE,
    ) {
      actions.formChanged(form.copy(method = LoginMethod.KEY_FILE))
    }
    if (form.method == LoginMethod.KEY_FILE) {
      LabeledField(
        IdeateBundle.message("ssh.form.private.key.text"),
        form.privateKey,
        { actions.formChanged(form.copy(privateKey = it)) },
        singleLine = false,
        keyboardType = KeyboardType.Password,
      )
      LabeledField(
        IdeateBundle.message("ssh.form.passphrase"),
        form.passphrase,
        { actions.formChanged(form.copy(passphrase = it)) },
        secret = true,
      )
    }
    RadioButtonRow(IdeateBundle.message("ssh.form.password"), form.method == LoginMethod.PASSWORD) {
      actions.formChanged(form.copy(method = LoginMethod.PASSWORD))
    }
    if (form.method == LoginMethod.PASSWORD) {
      LabeledField(
        IdeateBundle.message("ssh.password.prompt"),
        form.password,
        { actions.formChanged(form.copy(password = it)) },
        secret = true,
      )
      CheckboxRow(IdeateBundle.message("ssh.form.save.password"), form.savePassword) { checked ->
        actions.formChanged(form.copy(savePassword = checked))
      }
    }
    if (offersOpenSsh) {
      RadioButtonRow(openSshLabel, form.method == LoginMethod.OPEN_SSH) {
        actions.formChanged(form.copy(method = LoginMethod.OPEN_SSH))
      }
      if (form.method == LoginMethod.OPEN_SSH) {
        val note = fonts.uiWrappedText(color = Islands.textSecondary)
        when (val key = dialog.openSshKey) {
          null -> {}
          OpenSshKeyState.Loading ->
            BasicText(
              IdeateBundle.message("ssh.form.openssh.reading", openSshFolder),
              style = note,
              modifier = Modifier.padding(start = 28.dp),
            )
          is OpenSshKeyState.Found -> {
            BasicText(
              IdeateBundle.message("ssh.form.openssh.key", openSshFolder),
              style = note,
              modifier = Modifier.padding(start = 28.dp),
            )
            PublicKeyBlock(key.line, fonts)
          }
          OpenSshKeyState.Missing ->
            BasicText(
              openSshMissingKeyText,
              style = note,
              modifier = Modifier.padding(start = 28.dp),
            )
          is OpenSshKeyState.Failed ->
            BasicText(
              IdeateBundle.message("ssh.form.openssh.failed", openSshFolder, key.reason),
              style = note,
              modifier = Modifier.padding(start = 28.dp),
            )
        }
      }
    }
  }
}

/** A public key line and its Copy button, indented under its radio button. */
@Composable
private fun PublicKeyBlock(publicKey: String, fonts: ClientFonts) {
  val clipboard = LocalClipboardManager.current
  BasicText(
    publicKey,
    style = fonts.editor(Islands.textSecondary).copy(fontSize = 11.sp),
    modifier = Modifier.padding(start = 28.dp),
  )
  Box(Modifier.padding(start = 28.dp)) {
    OutlinedButton(IdeateBundle.message("ssh.form.copy.public.key")) {
      clipboard.setText(AnnotatedString(publicKey))
    }
  }
}

/** Gateway's "Choose IDE and Project": IDE version, Project directory, Start IDE and Connect. */
@Composable
private fun ChooseIdeDialog(
  dialog: SshDialog.ChooseIde,
  actions: SshActions,
  fonts: ClientFonts,
  onBrowse: () -> Unit,
) {
  DialogWrapper(
    IdeateBundle.message("ssh.choose.ide.title"),
    actions =
      listOf(
        DialogAction(
          IdeateBundle.message("ssh.choose.ide.start"),
          onClick = actions.startAndConnect,
        ),
        DialogAction(
          IdeateBundle.message("dialog.cancel"),
          isCancel = true,
          onClick = actions.cancelDialog,
        ),
      ),
    onCancel = actions.cancelDialog,
    error = dialog.error,
    onErrorClosed = actions.dialogErrorClosed,
  ) {
    BasicText(
      if (dialog.host.id == LOCAL_HOST_ID) THIS_DEVICE else dialog.host.name,
      style = fonts.label(Islands.textSecondary),
    )
    BasicText(IdeateBundle.message("ssh.choose.ide.version"), style = fonts.label())
    dialog.ides.forEach { ide ->
      RadioButtonRow(
        IdeateBundle.message("ssh.choose.ide.installed", ide.name, ide.version, ide.buildNumber),
        ide == dialog.ide,
      ) {
        actions.ideChosen(ide)
      }
    }
    if (dialog.firstAction != null) return@DialogWrapper
    BasicText(IdeateBundle.message("ssh.choose.ide.project.directory"), style = fonts.label())
    Row(verticalAlignment = Alignment.CenterVertically) {
      Box(Modifier.weight(1f)) {
        TextField(dialog.projectPath, actions.projectPathChanged)
      }
      Spacer(Modifier.width(6.dp))
      OutlinedButton("…", onClick = onBrowse)
    }
  }
}

/** Gateway's "Authentication": "Authenticating to:", then Password or Key passphrase. */
@Composable
private fun AuthenticateDialog(
  dialog: SshDialog.Authenticate,
  actions: SshActions,
  fonts: ClientFonts,
) {
  var typed by remember(dialog) { mutableStateOf("") }
  DialogWrapper(
    IdeateBundle.message("ssh.authentication.title"),
    actions =
      listOf(
        DialogAction(IdeateBundle.message("ssh.authentication.authenticate")) {
          actions.authenticate(typed)
        },
        DialogAction(
          IdeateBundle.message("dialog.cancel"),
          isCancel = true,
          onClick = actions.cancelDialog,
        ),
      ),
    onCancel = actions.cancelDialog,
    error = dialog.error,
    onErrorClosed = actions.dialogErrorClosed,
  ) {
    BasicText(
      IdeateBundle.message("ssh.authentication.to", dialog.host.name),
      style = fonts.uiWrappedText(),
    )
    LabeledField(dialog.prompt, typed, { typed = it }, secret = true)
  }
}

@Composable
private fun LabeledField(
  label: String,
  value: String,
  onChange: (String) -> Unit,
  secret: Boolean = false,
  singleLine: Boolean = true,
  keyboardType: KeyboardType = KeyboardType.Unspecified,
) {
  Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
    BasicText(label, style = LocalClientFonts.current.label())
    TextField(
      value,
      onChange,
      secret = secret,
      singleLine = singleLine,
      keyboardOptions = KeyboardOptions(keyboardType = keyboardType),
    )
  }
}
