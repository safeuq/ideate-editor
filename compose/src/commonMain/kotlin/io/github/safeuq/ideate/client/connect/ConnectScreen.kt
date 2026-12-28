package io.github.safeuq.ideate.client.connect

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupProperties
import io.github.safeuq.ideate.client.IdeateBundle
import io.github.safeuq.ideate.client.session.LostEdit
import io.github.safeuq.ideate.client.ui.ContextMenuArea
import io.github.safeuq.ideate.client.ui.LocalIcons
import io.github.safeuq.ideate.client.ui.LocalPopupProperties
import io.github.safeuq.ideate.client.ui.MenuItem
import io.github.safeuq.ideate.client.ui.component.IconButton
import io.github.safeuq.ideate.client.ui.component.Link
import io.github.safeuq.ideate.client.ui.component.Menu
import io.github.safeuq.ideate.client.ui.component.OutlinedButton
import io.github.safeuq.ideate.client.ui.component.SearchHistory
import io.github.safeuq.ideate.client.ui.component.SearchTextField
import io.github.safeuq.ideate.client.ui.component.TextField
import io.github.safeuq.ideate.client.ui.component.calcShownText
import io.github.safeuq.ideate.client.ui.dialog.DialogAction
import io.github.safeuq.ideate.client.ui.dialog.MessageDialog
import io.github.safeuq.ideate.client.ui.dialog.MessageKind
import io.github.safeuq.ideate.client.ui.theme.ClientFonts
import io.github.safeuq.ideate.client.ui.theme.Islands
import io.github.safeuq.ideate.client.ui.theme.LocalClientFonts
import io.github.safeuq.ideate.client.ui.theme.ZoomedLayer
import io.github.safeuq.ideate.client.ui.theme.h3
import io.github.safeuq.ideate.client.ui.theme.label
import io.github.safeuq.ideate.client.ui.theme.uiWrappedText
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.util.Locale
import kotlinx.coroutines.delay

/** The first page's label on both platforms. */
val THIS_DEVICE = IdeateBundle.message("connect.this.device")

/** What the connect screen shows; [ConnectController] owns it. */
data class ConnectScreenState(
  val page: ConnectPage,
  val link: String,
  val file: String,
  val discovered: List<DiscoveredBackend>,
  val history: List<SavedConnection>,
  /**
   * Null where there is no Termux (the desktop): the first page then lists nothing yet
   * (docs/local-backends.md plans it).
   */
  val termux: TermuxAccess?,
  /**
   * Work in progress, e.g. "Retrieving the link from the IDE Backend", shown in the progress popup;
   * taps are ignored meanwhile.
   */
  val busy: String?,
  /** The last error or hint, shown as a message dialog until dismissed. */
  val message: ConnectMessage?,
  /** A yes/no question, e.g. "Take over?" when Termux's backend has another client. */
  val question: Question?,
  /** A project on this phone is being opened: one popup for the whole wait. */
  val opening: OpeningProgress?,
  /** The SSH page (SshController). */
  val ssh: SshPageState = SshPageState(),
  /** `intellij-backend stop` is running for this project: the "Stopping IDE Backend" popup. */
  val stopping: String? = null,
  /** Name and branch of Termux's projects by path, where they are known. */
  val termuxDetails: Map<String, ProjectDetails> = emptyMap(),
  /** Unconfirmed edits that wait for the next connection to their project. */
  val keptEdits: List<KeptEdit> = emptyList(),
  /** Unconfirmed text that is kept without its file's text (docs/deviations.md D28). */
  val lostEdits: List<LostEdit> = emptyList(),
  /** Termux's `intellij-backend` can start without a project: New Project and Clone Repository. */
  val startsWithoutProject: Boolean = false,
)

/**
 * One step of opening a project on this phone, e.g. project `…/Xflow/commons`, detail "Initializing
 * the IDE Backend. This can take up to 3 minutes". [cancellable]: only while `start` runs, as
 * before.
 */
data class OpeningProgress(
  val project: String,
  val detail: String,
  val cancellable: Boolean,
  val title: String? = null,
)

/** The sidebar's connection kinds: this device, Gateway's SSH and Link. */
enum class ConnectPage {
  PHONE,
  SSH,
  LINK,
}

enum class TermuxAccess {
  NOT_INSTALLED,
  NO_PERMISSION,
  READY,
}

/**
 * A message for the connect screen's message dialog, e.g. `Couldn't connect: …` as an error. Its
 * [text] has every join token masked as the link field shows it ([JoinLinkMask]): a failure's own
 * message can quote the whole link, e.g. `Illegal character in fragment at index 161: tcp://…#jt=…`
 * (issue 466).
 */
@ConsistentCopyVisibility
data class ConnectMessage
private constructor(
  val text: String,
  val kind: MessageKind,
  val title: String,
) {
  companion object {
    operator fun invoke(
      text: String,
      kind: MessageKind,
      title: String = IdeateBundle.message("connect.ide.backend"),
    ) = ConnectMessage(JoinLinkMask.mask(text), kind, title)
  }
}

class Question(
  val text: String,
  val confirm: String,
  /** The message dialog's icon: a question, or a warning for a changed host key. */
  val kind: MessageKind = MessageKind.QUESTION,
  /** The message dialog's bold title; the SSH page's host key questions bring their own. */
  val title: String = IdeateBundle.message("connect.ide.backend"),
  val onConfirm: () -> Unit,
)

class ConnectActions(
  val pageChanged: (ConnectPage) -> Unit,
  val linkChanged: (String) -> Unit,
  val fileChanged: (String) -> Unit,
  val connectLink: () -> Unit,
  val openDiscovered: (DiscoveredBackend) -> Unit,
  val openSaved: (SavedConnection) -> Unit,
  val removeSaved: (SavedConnection) -> Unit,
  val allowTermux: () -> Unit,
  /** Opens the chosen folder in Termux's backend, as a click on its row would. */
  val openFolder: (String) -> Unit,
  /** Runs an action, e.g. `NewProject`, in Termux's backend, which needs no project for it. */
  val runWithoutProject: (String) -> Unit,
  val stopTermux: () -> Unit,
  val listFolders: (path: String, onResult: (Result<List<Termux.Folder>>) -> Unit) -> Unit,
  val refresh: () -> Unit,
  val answerQuestion: () -> Unit,
  val cancelQuestion: () -> Unit,
  /** OK, Escape or a click outside the message dialog: clears [ConnectScreenState.message]. */
  val dismissMessage: () -> Unit,
  val cancelStart: () -> Unit,
  /** Deletes [ConnectScreenState.keptEdits] and [ConnectScreenState.lostEdits]. */
  val discardEdits: () -> Unit = {},
  val ssh: SshActions? = null,
)

/**
 * Gateway's welcome window ("Welcome to JetBrains Gateway", 2026.3): connection kinds in a sidebar,
 * recent projects grouped by host on the right. Sizes measured on a 2x screenshot, in dp = pt
 * (docs/intellij-look.md §10). Left out: the logo, All Providers, the settings gear and New
 * Project's drop-down. Upright, the sidebar becomes a tab bar at the bottom (Gateway has no
 * portrait layout).
 */
@Composable
fun ConnectScreen(state: ConnectScreenState, actions: ConnectActions, fonts: ClientFonts) {
  var choosingFolder by remember { mutableStateOf(false) }
  var readingEdits by remember { mutableStateOf(false) }
  BoxWithConstraints(Modifier.fillMaxSize().background(Gateway.background)) {
    // Upright, the sidebar would take a third of the width for two entries: the connection kinds
    // move to a tab bar
    // at the bottom, like the main window's tool window bar, and project rows put the status under
    // the path.
    val portrait = maxHeight > maxWidth
    val styles = ConnectStyles(fonts, twoLineRows = portrait)
    @Composable
    fun Page(modifier: Modifier) =
      Column(modifier) {
        when (state.page) {
          ConnectPage.PHONE -> PhonePage(state, actions, styles, onOpen = { choosingFolder = true })
          ConnectPage.SSH -> actions.ssh?.let { SshPage(state.ssh, it, styles) }
          ConnectPage.LINK -> LinkPage(state, actions, styles)
        }
      }
    @Composable
    fun PageAndEdits(modifier: Modifier) =
      Column(modifier) {
        Page(Modifier.weight(1f).fillMaxWidth())
        val edits = state.keptEdits
        val typed = state.lostEdits
        if (edits.isNotEmpty() || typed.isNotEmpty())
          Link(
            if (edits.isEmpty())
              IdeateBundle.message("connect.kept.edits.on.device", typed.filesOfTyped())
            else IdeateBundle.message("connect.kept.edits", filesOf(edits), projectsOf(edits)),
            onClick = { readingEdits = true },
            Modifier.padding(horizontal = Gateway.contentInset, vertical = 8.dp),
          )
      }
    if (portrait) {
      Column(Modifier.fillMaxSize()) {
        PageAndEdits(Modifier.weight(1f).fillMaxWidth())
        Box(Modifier.fillMaxWidth().height(1.dp).background(Gateway.divider))
        BottomTabs(state.termux != null, state.page, actions.pageChanged, styles)
      }
    } else {
      Row(Modifier.fillMaxSize()) {
        Sidebar(
          state.termux != null,
          state.page,
          actions.pageChanged,
          styles,
          Modifier.width(Gateway.sidebarWidth),
        )
        Box(Modifier.width(1.dp).fillMaxHeight().background(Gateway.divider))
        PageAndEdits(Modifier.weight(1f).fillMaxHeight())
      }
    }
  }
  if (choosingFolder) {
    FolderChooser(
      title = IdeateBundle.message("connect.select.folder"),
      initialPath = "${Termux.HOME}/",
      listFolders = actions.listFolders,
      onChoose = { folder ->
        choosingFolder = false
        actions.openFolder(folder)
      },
      onCancel = { choosingFolder = false },
    )
  }
  state.opening?.let { progress ->
    StartProgress(
      progress.title ?: IdeateBundle.message("connect.progress.connecting.to.backend"),
      progress.detail,
      fonts,
      if (progress.cancellable) actions.cancelStart else null,
    )
  }
  state.stopping?.let {
    StartProgress(
      IdeateBundle.message("connect.stopping.title"),
      IdeateBundle.message("connect.stopping.detail"),
      fonts,
      onCancel = null,
    )
  }
  if (state.opening == null) {
    state.busy?.let { busy ->
      StartProgress(
        IdeateBundle.message("connect.progress.connecting.to.backend"),
        busy,
        fonts,
        onCancel = null,
      )
    }
  }
  if (readingEdits && (state.keptEdits.isNotEmpty() || state.lostEdits.isNotEmpty()))
    KeptEditsDialog(state.keptEdits, state.lostEdits, { readingEdits = false }) {
      readingEdits = false
      actions.discardEdits()
    }
  state.message?.let { message -> MessageDialogOk(message, actions.dismissMessage) }
  state.question?.let { question -> BackendQuestionDialog(question, actions) }
  actions.ssh?.let { ssh -> SshOverlays(state.ssh, ssh, fonts) }
}

/**
 * [message] in IntelliJ's message dialog with one OK button; OK, Escape or a click outside close
 * it.
 */
@Composable
internal fun MessageDialogOk(message: ConnectMessage, onDismiss: () -> Unit) =
  MessageDialog(
    title = message.title,
    message = message.text,
    kind = message.kind,
    actions = listOf(DialogAction(IdeateBundle.message("dialog.ok"), onClick = onDismiss)),
    onCancel = onDismiss,
  )

/**
 * "Take over?" (another client has the backend) and "Take back", in IntelliJ's message dialog like
 * the SSH page's host key question. They used to sit inline under the header. Cancel starts
 * focused, so a stray Enter doesn't disconnect the other device.
 */
@Composable
private fun BackendQuestionDialog(question: Question, actions: ConnectActions) {
  val cancel =
    DialogAction(
      IdeateBundle.message("dialog.cancel"),
      isCancel = true,
      onClick = actions.cancelQuestion,
    )
  MessageDialog(
    title = question.title,
    message = question.text,
    kind = question.kind,
    actions = listOf(DialogAction(question.confirm, onClick = actions.answerQuestion), cancel),
    onCancel = actions.cancelQuestion,
    focused = cancel,
  )
}

/**
 * The two connection kinds side by side; the selected one gets the stripe buttons' selected
 * background.
 */
@Composable
private fun BottomTabs(
  phone: Boolean,
  page: ConnectPage,
  onSelect: (ConnectPage) -> Unit,
  styles: ConnectStyles,
) {
  Row(
    Modifier.fillMaxWidth().height(Gateway.tabBarHeight).padding(horizontal = 4.dp),
    verticalAlignment = Alignment.CenterVertically,
  ) {
    pages(phone).forEach { (target, iconPath, label) ->
      val icon = LocalIcons.current.painter(iconPath)
      Row(
        Modifier.weight(1f)
          .padding(horizontal = 2.dp)
          .height(Gateway.tabHeight)
          .background(
            if (page == target) Gateway.tabSelected else Color.Transparent,
            Gateway.tabShape,
          )
          .clickable { onSelect(target) },
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically,
      ) {
        icon?.let { Image(it, contentDescription = null, modifier = Modifier.size(16.dp)) }
        BasicText(label, style = styles.body, modifier = Modifier.padding(start = 6.dp))
      }
    }
  }
}

/**
 * The connection kinds: page, icon, label. SSH takes Gateway's `ssh.svg`; this device gets a phone
 * (IntelliJ has none, so it's inlined in IconJar) on Android ([phone]: Termux is there), else the
 * platform's desktop icon.
 */
private fun pages(phone: Boolean) =
  listOf(
    Triple(
      ConnectPage.PHONE,
      if (phone) "ideate/phone.svg" else "expui/nodes/desktop.svg",
      THIS_DEVICE,
    ),
    Triple(ConnectPage.SSH, "expui/nodes/ssh.svg", IdeateBundle.message("connect.page.ssh")),
    Triple(ConnectPage.LINK, "markdown/link.svg", IdeateBundle.message("connect.page.link")),
  )

@Composable
private fun Sidebar(
  phone: Boolean,
  page: ConnectPage,
  onSelect: (ConnectPage) -> Unit,
  styles: ConnectStyles,
  modifier: Modifier,
) {
  @Composable
  fun Item(target: ConnectPage, iconPath: String, label: String) {
    val icon = LocalIcons.current.painter(iconPath)
    Row(
      Modifier.fillMaxWidth()
        .height(Gateway.sidebarRowHeight)
        .background(if (page == target) Gateway.selection else Color.Transparent)
        .clickable { onSelect(target) }
        .padding(start = Gateway.sidebarIconInset),
      verticalAlignment = Alignment.CenterVertically,
    ) {
      icon?.let { Image(it, contentDescription = null, modifier = Modifier.size(16.dp)) }
      BasicText(
        label,
        style = styles.sidebarItem,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        modifier = Modifier.padding(start = 6.dp),
      )
    }
  }
  Column(modifier.fillMaxHeight().padding(top = Gateway.sidebarTop)) {
    Box(
      Modifier.height(Gateway.sidebarRowHeight).padding(start = Gateway.sidebarTextInset),
      contentAlignment = Alignment.CenterStart,
    ) {
      BasicText(IdeateBundle.message("connect.connections"), style = styles.secondary)
    }
    val (device, ssh, link) = pages(phone)
    Item(device.first, device.second, device.third)
    Item(ssh.first, ssh.second, ssh.third)
    Box(Modifier.padding(vertical = 7.dp).fillMaxWidth().height(1.dp).background(Gateway.divider))
    Item(link.first, link.second, link.third)
  }
}

/**
 * One project row: Gateway's product icon, the path in link blue, then Running with a stop square
 * or Last active.
 */
internal class ProjectRow(
  val title: String,
  val running: Boolean,
  val lastActive: Long?,
  val onOpen: () -> Unit,
  val onStop: (() -> Unit)?,
  val onRemove: (() -> Unit)?,
  /** False while the host is unreachable: Gateway greys the path and shows no status. */
  val enabled: Boolean = true,
  /** Gateway shortens long remote paths in the middle: `/data/data/c…es/home/Files/…/xtool`. */
  val middleEllipsis: Boolean = false,
  /** The IDE that opens the row, e.g. `IntelliJ IDEA 2026.3`; Gateway shows it as an icon. */
  val ide: String? = null,
)

/**
 * This device on Android: the projects of Termux's backend in the desktop's list
 * ([RecentProjectFilteringTree]). Without Termux it says why there are none.
 */
@Composable
internal fun PhonePage(
  state: ConnectScreenState,
  actions: ConnectActions,
  styles: ConnectStyles,
  onOpen: () -> Unit,
) {
  val local = state.ssh.local
  val ssh = actions.ssh
  if (state.termux == null && local != null && ssh != null)
    return LocalPage(local, state.ssh.localDetails, ssh, styles)
  var search by remember { mutableStateOf("") }
  // Shown once each time the page opens or the access changes, not on every recomposition.
  var termuxDismissed by remember(state.termux) { mutableStateOf(false) }
  val termuxReady = state.termux == TermuxAccess.READY
  val runWithoutProject = actions.runWithoutProject.takeIf { state.startsWithoutProject }
  BoxWithConstraints {
    // Three buttons beside it leave a phone's title no room, held sideways too.
    val areButtonsBelow =
      termuxReady && runWithoutProject != null && maxWidth < THREE_BUTTONS_BESIDE_TITLE
    Column {
      Header(
        if (state.termux != null) IdeateBundle.message("connect.termux.recent.projects")
        else IdeateBundle.message("connect.backends.on", THIS_DEVICE),
        styles,
        divider = !areButtonsBelow,
      ) {
        RowIconButton(
          "expui/general/refresh.svg",
          IdeateBundle.message("connect.refresh"),
          actions.refresh,
        )
        if (termuxReady && !areButtonsBelow) WelcomeButtons(onOpen, runWithoutProject)
      }
      if (areButtonsBelow) {
        Box(Modifier.padding(start = Gateway.contentInset, bottom = 12.dp)) {
          WelcomeButtons(onOpen, runWithoutProject)
        }
        Box(Modifier.fillMaxWidth().height(1.dp).background(Gateway.divider))
      }
    }
  }
  val projects = termuxProjectItems(state, search, actions)
  val selection = remember { RecentProjectSelection() }
  selection.show(projects)
  // No focus at the start as on the desktop: it would bring up the phone's keyboard.
  SearchRow(
    search,
    { search = it },
    styles,
    Modifier.onPreviewKeyEvent(selection::onSearchKey),
  )
  when (state.termux) {
    TermuxAccess.NOT_INSTALLED ->
      if (!termuxDismissed)
        MessageDialogOk(
          ConnectMessage(
            IdeateBundle.message("connect.termux.not.installed"),
            MessageKind.WARNING,
          ),
        ) {
          termuxDismissed = true
        }
    TermuxAccess.NO_PERMISSION ->
      if (!termuxDismissed)
        MessageDialog(
          title = IdeateBundle.message("connect.ide.backend"),
          message = IdeateBundle.message("connect.termux.permission"),
          kind = MessageKind.WARNING,
          actions =
            listOf(
              DialogAction(IdeateBundle.message("connect.termux.permission.allow")) {
                termuxDismissed = true
                actions.allowTermux()
              },
              DialogAction(IdeateBundle.message("dialog.cancel"), isCancel = true) {
                termuxDismissed = true
              },
            ),
          onCancel = { termuxDismissed = true },
        )
    TermuxAccess.READY,
    null -> Unit
  }
  if (projects.isEmpty()) {
    Notice(
      when {
        search.isNotBlank() -> IdeateBundle.message("connect.no.projects")
        termuxReady -> IdeateBundle.message("connect.termux.no.recent.projects")
        state.termux == null -> IdeateBundle.message("connect.use.ssh.or.link")
        else -> IdeateBundle.message("connect.no.projects")
      },
      styles,
    )
  }
  RecentProjectFilteringTree(projects, selection, buttonsAlwaysVisible = true)
}

/** "Recent Termux Projects" and the three buttons need about 600 dp. */
private val THREE_BUTTONS_BESIDE_TITLE = 640.dp

/**
 * `ProjectsTabFactory`'s toolbar: WelcomeScreen.QuickStart.ProjectsState, 6 between the borders.
 * Only Open without [runWithoutProject].
 */
@Composable
private fun WelcomeButtons(onOpen: () -> Unit, runWithoutProject: ((String) -> Unit)?) =
  Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
    runWithoutProject?.let { run ->
      OutlinedButton(
        IdeateBundle.message("connect.new.project"),
        onClick = { run("NewProject") },
      )
    }
    OutlinedButton(IdeateBundle.message("connect.open"), onClick = onOpen)
    runWithoutProject?.let { run ->
      OutlinedButton(
        IdeateBundle.message("connect.clone.repository"),
        onClick = { run("Vcs.VcsClone") },
      )
    }
  }

/**
 * The desktop's This device page: this computer's IDE projects as IntelliJ's welcome screen shows
 * them ([RecentProjectFilteringTree], docs/plans/this-device-projects.md). Polled every 10 s. The
 * host's line shows only while there is something to say: connecting, or an error with Reconnect.
 */
@Composable
internal fun LocalPage(
  local: SshHostView,
  details: Map<String, ProjectDetails>,
  actions: SshActions,
  styles: ConnectStyles,
) {
  var search by remember { mutableStateOf("") }
  var shownError by remember { mutableStateOf<SshHostView?>(null) }
  LaunchedEffect(Unit) {
    while (true) {
      actions.reconnect(localEntry)
      delay(10_000)
    }
  }
  Header(IdeateBundle.message("connect.recent.projects"), styles) {
    WelcomeButtons({ actions.newProjectOn(localEntry) }, actions.runWithoutProject)
  }
  val projects =
    remember(local, details, search) { recentProjectItems(local, details, search, actions) }
  val selection = remember { RecentProjectSelection() }
  selection.show(projects)
  val searchFocus = remember { FocusRequester() }
  LaunchedEffect(Unit) { searchFocus.requestFocus() }
  SearchRow(
    search,
    { search = it },
    styles,
    Modifier.focusRequester(searchFocus).onPreviewKeyEvent(selection::onSearchKey),
  )
  if (local.phase != SshHostView.Phase.READY)
    HostHeader(local, THIS_DEVICE, removable = false, actions, styles) { shownError = it }
  else if (projects.isEmpty())
    Notice(
      IdeateBundle.message(
        if (local.projects.isEmpty()) "ssh.projects.after.first.connection"
        else "connect.no.projects",
      ),
      styles,
    )
  RecentProjectFilteringTree(projects, selection)
  shownError?.let { host ->
    MessageDialogOk(ConnectMessage(host.error.orEmpty(), MessageKind.ERROR, title = THIS_DEVICE)) {
      shownError = null
    }
  }
}

@Composable
private fun LinkPage(state: ConnectScreenState, actions: ConnectActions, styles: ConnectStyles) {
  Header(IdeateBundle.message("connect.link.title"), styles) {}
  Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
    Column(
      Modifier.padding(horizontal = Gateway.contentInset, vertical = 12.dp),
      verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
      BasicText(
        IdeateBundle.message("connect.link.join.link"),
        style = styles.secondary,
      )
      JoinLinkField(state.link, actions.linkChanged)
      BasicText(IdeateBundle.message("connect.link.file.to.open"), style = styles.secondary)
      TextField(state.file, actions.fileChanged)
      OutlinedButton(IdeateBundle.message("connect.link.connect"), onClick = actions.connectLink)
    }
    // Grouped by address, like Gateway groups by user@host; LINK names are `<project> ·
    // <host>:<port>`.
    state.history
      .filter { it.kind == ConnectionKind.LINK }
      .groupBy { "${it.host}:${it.port}" }
      .forEach { (address, entries) ->
        HostGroup(address, styles, icons = emptyList())
        entries.forEach { entry ->
          val title =
            entry.name.substringBefore(" · ").takeIf { entry.name.contains(" · ") } ?: address
          ProjectRowView(
            ProjectRow(
              title,
              false,
              entry.lastConnected,
              { actions.openSaved(entry) },
              null,
              { actions.removeSaved(entry) },
            ),
            styles,
          )
        }
      }
  }
}

@Composable
internal fun Notice(text: String, styles: ConnectStyles, color: Color = Islands.textSecondary) =
  BasicText(
    text,
    style = LocalClientFonts.current.uiWrappedText(color = color),
    modifier = Modifier.padding(horizontal = Gateway.contentInset, vertical = 8.dp),
  )

/**
 * A page title with [trailing] at its right and a line under it. [divider] false leaves the line
 * out: Gateway's empty SSH panel has no separator under its title.
 */
@Composable
internal fun Header(
  title: String,
  styles: ConnectStyles,
  divider: Boolean = true,
  trailing: @Composable () -> Unit,
) {
  Row(
    Modifier.fillMaxWidth()
      .height(Gateway.headerHeight)
      .padding(start = Gateway.contentInset, end = Gateway.headerEndInset),
    verticalAlignment = Alignment.CenterVertically,
  ) {
    BasicText(
      title,
      style = styles.title,
      maxLines = 1,
      overflow = TextOverflow.Ellipsis,
      modifier = Modifier.weight(1f).padding(end = 6.dp),
    )
    trailing()
  }
  if (divider) Box(Modifier.fillMaxWidth().height(1.dp).background(Gateway.divider))
}

/**
 * The search field over Gateway's project list: IntelliJ's welcome screen puts a [SearchTextField]
 * there with its border emptied (`RecentProjectFilteringTree.installSearchField`), and a separator
 * under it. [styles] is unused now; kept so SshPage's call stays the same.
 */
/** Recent searches of the connect screen's pages, shared like Gateway's one search field. */
private val connectSearches = SearchHistory()

@Composable
internal fun SearchRow(
  value: String,
  onChange: (String) -> Unit,
  styles: ConnectStyles,
  modifier: Modifier = Modifier,
) {
  Row(
    Modifier.fillMaxWidth()
      .height(Gateway.searchHeight)
      .padding(start = Gateway.searchIconInset, end = Gateway.contentInset),
    verticalAlignment = Alignment.CenterVertically,
  ) {
    SearchTextField(value, onChange, modifier, history = connectSearches, undecorated = true)
  }
  Box(Modifier.fillMaxWidth().height(1.dp).background(Gateway.divider))
}

internal class HeaderIcon(val path: String, val description: String, val onClick: () -> Unit)

@Composable
internal fun HostGroup(
  host: String,
  styles: ConnectStyles,
  icons: List<HeaderIcon>,
  /** Gateway's state at the right, e.g. red "Host unreachable" or "Connecting…". */
  status: String? = null,
  statusColor: Color = Islands.textSecondary,
  onStatusClick: (() -> Unit)? = null,
  /** Gateway's host gear menu; also the header's right-click / long-press menu. */
  menu: List<MenuItem> = emptyList(),
) {
  var menuOpen by remember { mutableStateOf(false) }
  ContextMenuArea(entries = { menu.takeIf { it.isNotEmpty() } }) {
    Row(
      Modifier.fillMaxWidth()
        .padding(top = 17.dp)
        .height(28.dp)
        .padding(start = Gateway.contentInset, end = Gateway.iconColumnEndInset),
      verticalAlignment = Alignment.CenterVertically,
    ) {
      BasicText(
        host,
        style = styles.host,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        modifier = Modifier.weight(1f),
      )
      status?.let {
        if (onStatusClick != null)
          Link(it, onStatusClick, Modifier.padding(end = 8.dp), style = styles.body)
        else
          BasicText(
            it,
            style = styles.body.copy(color = statusColor),
            maxLines = 1,
            modifier = Modifier.padding(end = 8.dp),
          )
      }
      icons.forEach { icon -> RowIconButton(icon.path, icon.description, icon.onClick) }
      if (menu.isNotEmpty()) {
        Box {
          RowIconButton("expui/general/settings.svg", "Host Settings") { menuOpen = true }
          if (menuOpen) ProjectMenu(onDismiss = { menuOpen = false }, items = menu)
        }
      }
    }
  }
  Spacer(Modifier.height(5.dp))
}

@Composable
internal fun ProjectRowView(row: ProjectRow, styles: ConnectStyles) {
  val icon = LocalIcons.current.painter("expui/nodes/ideaProject.svg")
  var menuOpen by remember { mutableStateOf(false) }
  val status =
    if (!row.enabled) ""
    else if (row.running) IdeateBundle.message("connect.running")
    else
      row.lastActive
        ?.let {
          IdeateBundle.message("connect.last.active", lastActive(it, System.currentTimeMillis()))
        }
        .orEmpty()
  val ideStyle = styles.body.copy(color = Islands.textSecondary)
  val statusStyle =
    styles.body.copy(color = if (row.running) Gateway.running else Islands.textSecondary)
  val menu = projectMenu(row)
  // Gateway gives an unreachable host's rows no menu.
  ContextMenuArea(entries = { menu.takeIf { row.enabled } }) {
    Row(
      Modifier.fillMaxWidth()
        .height(if (styles.twoLineRows) Gateway.twoLineRowHeight else Gateway.projectRowHeight)
        .padding(start = Gateway.contentInset, end = Gateway.iconColumnEndInset),
      verticalAlignment = Alignment.CenterVertically,
    ) {
      icon?.let { Image(it, contentDescription = null, modifier = Modifier.size(16.dp)) }
      val title =
        @Composable { modifier: Modifier ->
          if (row.middleEllipsis) {
            // Gateway's OurTextCutStrategy: the toolkit's middle ellipsis doesn't apply here.
            BoxWithConstraints(modifier) {
              val measurer = rememberTextMeasurer()
              val shown = calcShownText(row.title, styles.body, constraints.maxWidth, measurer)
              Link(
                shown,
                row.onOpen,
                enabled = row.enabled,
                style = styles.body,
                overflow = TextOverflow.Clip,
              )
            }
          } else Link(row.title, row.onOpen, modifier, enabled = row.enabled, style = styles.body)
        }
      if (styles.twoLineRows) {
        Column(Modifier.weight(1f).padding(start = 9.dp)) {
          title(Modifier)
          row.ide?.let { BasicText(it, style = ideStyle, maxLines = 1) }
          BasicText(status, style = statusStyle, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
      } else {
        // The status follows the path; the path gives way when both don't fit, and the icons stay
        // on
        // the right.
        Row(Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically) {
          title(Modifier.padding(start = 9.dp).weight(1f, fill = false))
          row.ide?.let {
            Spacer(Modifier.width(18.dp))
            BasicText(it, style = ideStyle, maxLines = 1)
          }
          Spacer(Modifier.width(18.dp))
          BasicText(status, style = statusStyle, maxLines = 1)
        }
      }
      row.onStop?.let { stop ->
        RowIconButton("expui/run/stop.svg", IdeateBundle.message("connect.stop"), stop)
      }
      if (row.onRemove != null && row.enabled) {
        Box {
          RowIconButton("expui/general/moreVertical.svg", IdeateBundle.message("connect.more")) {
            menuOpen = true
          }
          if (menuOpen) ProjectMenu(onDismiss = { menuOpen = false }, items = menu)
        }
      }
    }
  }
}

/**
 * A project row's menu, for its ⋮ button and for right click / long press. Gateway's ⋮ menu has
 * Open With, Remove from Recent Projects and Collect Host and Client Logs; collecting logs needs
 * the host's log folders and a zip, so it is shown greyed out.
 */
private fun projectMenu(row: ProjectRow) = projectMenu(row.onOpen, row.onStop, row.onRemove)

internal fun projectMenu(
  onOpen: () -> Unit,
  onStop: (() -> Unit)?,
  onRemove: (() -> Unit)?,
): List<MenuItem> = buildList {
  add(MenuItem(IdeateBundle.message("connect.menu.open"), onClick = onOpen))
  onStop?.let { add(MenuItem(IdeateBundle.message("connect.stop"), onClick = it)) }
  onRemove?.let {
    add(MenuItem(IdeateBundle.message("connect.menu.remove.from.recent"), onClick = it))
  }
  add(MenuItem(IdeateBundle.message("connect.menu.collect.logs"), enabled = false))
}

/**
 * Gateway's ⋮ and gear popup, IntelliJ's popup menu ([Menu]); the items are the same ones the
 * right-click / long-press menu shows ([projectMenu], the SSH host menu). Greyed-out items can't be
 * clicked.
 */
@Composable
internal fun ProjectMenu(onDismiss: () -> Unit, items: List<MenuItem>) {
  Popup(
    alignment = Alignment.TopEnd,
    offset = IntOffset(0, with(LocalDensity.current) { 28.dp.roundToPx() }),
    onDismissRequest = onDismiss,
    properties = LocalPopupProperties.current(PopupProperties(focusable = true)),
  ) {
    ZoomedLayer {
      Menu({ items }, rowHeight = Gateway.menuRowHeight, close = onDismiss)
    }
  }
}

/**
 * A trailing row icon (Reconnect, Open Project, Stop, ⋮): IntelliJ's action button, one every 25.5.
 */
@Composable
private fun RowIconButton(path: String, description: String, onClick: () -> Unit) {
  Box(
    Modifier.size(width = Gateway.iconStep, height = 28.dp),
    contentAlignment = Alignment.Center,
  ) {
    IconButton(path, description, onClick, focusable = true)
  }
}

/** IntelliJ's `FileUtil.getLocationRelativeToUserHome`: `/Users/me/Files/x` → `~/Files/x`. */
internal fun locationRelativeToUserHome(path: String, home: String): String {
  val trimmedHome = home.trimEnd('/')
  return when {
    trimmedHome.isEmpty() -> path
    path == trimmedHome -> "~"
    path.startsWith("$trimmedHome/") -> "~" + path.removePrefix(trimmedHome)
    else -> path
  }
}

/**
 * IntelliJ's `DateFormatUtil.formatPrettyDateTime`, which Gateway's "Last active:" uses (Community
 * 263.7307.200): within about an hour "Moments ago", "A minute ago", "52 minutes ago", "1 hour ago"
 * (UtilBundle `date.format.minutes.ago`); then "Today 1:02 pm" or "Yesterday 1:02 pm"; else the
 * short date and time, e.g. "15/11/26, 10:21 am" (in the locale's own formats).
 */
internal fun lastActive(
  thenMillis: Long,
  nowMillis: Long,
  zone: ZoneId = ZoneId.systemDefault(),
  locale: Locale = Locale.getDefault(),
): String {
  val delta = nowMillis - thenMillis
  if (delta in 0..(61 * 60_000L)) {
    return when (val minutes = Math.rint(delta / 60_000.0).toInt()) {
      0 -> IdeateBundle.message("connect.time.moments.ago")
      1 -> IdeateBundle.message("connect.time.minute.ago")
      in 2..59 -> IdeateBundle.message("connect.time.minutes.ago", minutes.toString())
      else -> IdeateBundle.message("connect.time.hour.ago")
    }
  }
  val then = Instant.ofEpochMilli(thenMillis).atZone(zone)
  val today = Instant.ofEpochMilli(nowMillis).atZone(zone).toLocalDate()
  val time = DateTimeFormatter.ofLocalizedTime(FormatStyle.SHORT).withLocale(locale).format(then)
  return when (then.toLocalDate()) {
    today -> IdeateBundle.message("connect.time.today", time)
    today.minusDays(1) -> IdeateBundle.message("connect.time.yesterday", time)
    else -> DateTimeFormatter.ofLocalizedDateTime(FormatStyle.SHORT).withLocale(locale).format(then)
  }
}

/**
 * The connect screen's text, in JBFont sizes (ui/theme/Typography.kt). [twoLineRows]: the status
 * goes under the path, for narrow screens.
 */
internal class ConnectStyles(fonts: ClientFonts, val twoLineRows: Boolean) {
  val body = fonts.label()
  val secondary = fonts.label(Islands.textSecondary)
  val sidebarItem = body
  // JBFont.h3() (label + 3 = 16); semi-bold as measured on Gateway's page titles.
  val title = fonts.h3().copy(fontWeight = FontWeight.SemiBold)
  // Measured on Gateway's host names: 15 semi-bold, between JBFont.h4 (14 bold) and h3.
  val host = fonts.label().copy(fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
}

/**
 * Gateway 2026.3's welcome window: sizes measured on 2x screenshots (dp = pt); colors from the
 * Islands Dark theme keys where one exists (docs/ui-components.md).
 */
internal object Gateway {
  // WelcomeScreen.Details.background, SidePanel.background = dialog-bg = layer-0-bg
  val background
    get() = Islands.islandBackground

  // WelcomeScreen.separatorColor, rewritten by *.separatorColor = popup-border
  val divider
    get() = Islands.popupBorder

  val selection
    get() = Islands.selectionBackground // selected sidebar row, full width, square

  val running
    get() = Islands.textSuccess // a running backend

  val error
    get() = Islands.textError // "Host unreachable"

  val disabledText
    get() = Islands.textDisabled // an unreachable host's paths

  val sidebarWidth = 224.dp
  val tabBarHeight = 40.dp // portrait: like the main window's tool window bar
  val tabHeight = 32.dp
  val tabShape = RoundedCornerShape(6.dp)
  val tabSelected
    get() = Islands.color("MainWindow.Tab.selectedInactiveBackground")

  val twoLineRowHeight = 48.dp
  val sidebarTop = 8.dp // Gateway has its logo here
  val sidebarRowHeight = 33.dp
  val sidebarIconInset = 17.dp
  val sidebarTextInset = 16.dp
  val headerHeight = 64.dp // title centred 37.5 pt down, divider at 63.5
  val headerEndInset = 27.dp // New Project: 27.5 pt from the right
  val contentInset = 25.dp // title, host and project rows start 25 pt in
  val searchHeight = 44.dp
  val searchIconInset = 7.dp
  val projectRowHeight = 39.dp
  val iconStep = 25.5.dp // trailing icons, one every 25.5 pt
  val iconColumnEndInset = 32.dp // last icon centred 44.5 pt from the right
  val menuRowHeight = 24.dp // pointer rows, as the context menu's
}
