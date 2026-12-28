package io.github.safeuq.ideate.client.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.paddingFrom
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.movableContentOf
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.FirstBaseline
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.max
import androidx.compose.ui.unit.min
import com.jetbrains.rd.ide.model.LxEvent
import com.jetbrains.rd.ide.model.LxKeyEvent
import com.jetbrains.rd.ide.model.LxKeyEventType
import com.jetbrains.rd.ide.model.LxMouseEvent
import com.jetbrains.rd.ide.model.LxMouseEventType
import io.github.safeuq.ideate.client.IdeateBundle
import io.github.safeuq.ideate.client.session.ClientSession
import io.github.safeuq.ideate.client.session.LatestAfterDelay
import io.github.safeuq.ideate.client.session.OpenPage
import io.github.safeuq.ideate.client.session.ProjectTree
import io.github.safeuq.ideate.client.session.SearchableOptions
import io.github.safeuq.ideate.client.session.SessionState
import io.github.safeuq.ideate.client.session.SettingsDialogState
import io.github.safeuq.ideate.client.session.SettingsNode
import io.github.safeuq.ideate.client.session.SettingsOpen
import io.github.safeuq.ideate.client.session.SettingsTree
import io.github.safeuq.ideate.client.session.TextFragment
import io.github.safeuq.ideate.client.session.TreeNode
import io.github.safeuq.ideate.client.session.TrustedDomains
import io.github.safeuq.ideate.client.ui.component.FieldLook
import io.github.safeuq.ideate.client.ui.component.IconButton
import io.github.safeuq.ideate.client.ui.component.Link
import io.github.safeuq.ideate.client.ui.component.SearchTextField
import io.github.safeuq.ideate.client.ui.component.SpinningProgress
import io.github.safeuq.ideate.client.ui.component.SplitPane
import io.github.safeuq.ideate.client.ui.component.swingText
import io.github.safeuq.ideate.client.ui.dialog.DialogAction
import io.github.safeuq.ideate.client.ui.dialog.DialogButtons
import io.github.safeuq.ideate.client.ui.dialog.DialogLook
import io.github.safeuq.ideate.client.ui.dialog.DialogTitleBar
import io.github.safeuq.ideate.client.ui.dialog.DialogWindow
import io.github.safeuq.ideate.client.ui.dialog.MessageDialog
import io.github.safeuq.ideate.client.ui.dialog.MessageKind
import io.github.safeuq.ideate.client.ui.dialog.dialogFrame
import io.github.safeuq.ideate.client.ui.dialog.runDefault
import io.github.safeuq.ideate.client.ui.keymap.KeymapManager
import io.github.safeuq.ideate.client.ui.keymap.KeymapSchemes
import io.github.safeuq.ideate.client.ui.lux.KEY_ENTER
import io.github.safeuq.ideate.client.ui.lux.KEY_ESCAPE
import io.github.safeuq.ideate.client.ui.lux.LuxPaneView
import io.github.safeuq.ideate.client.ui.lux.PopupOwner
import io.github.safeuq.ideate.client.ui.lux.dialogPopup
import io.github.safeuq.ideate.client.ui.lux.popupsInDialog
import io.github.safeuq.ideate.client.ui.lux.topmostDialog
import io.github.safeuq.ideate.client.ui.theme.Islands
import io.github.safeuq.ideate.client.ui.theme.LocalClientFonts
import io.github.safeuq.ideate.client.ui.theme.label
import io.github.safeuq.ideate.client.ui.theme.textAdvance
import io.github.safeuq.ideate.client.ui.theme.uiWrappedText
import io.github.safeuq.ideate.client.ui.theme.withLargerText
import java.io.IOException
import kotlin.math.ceil
import kotlinx.coroutines.delay

/**
 * IntelliJ's Settings dialog (SettingsDialog, SettingsEditor) with the backend's pages only (row
 * 157, phase 2): left the search field and the page tree, right the breadcrumb and the page, OK /
 * Cancel / Apply below. Sizes in [SettingsLook]. [onClose] hides the window after the session was
 * told.
 */
@Composable
fun SettingsWindow(
  state: SessionState,
  session: ClientSession,
  open: SettingsOpen,
  /** The [EditorFrame.dock] of the window it belongs to. */
  dock: Int? = null,
  onClose: () -> Unit,
) {
  var roots by remember { mutableStateOf<List<SettingsNode>?>(null) }
  var selectedId by remember { mutableStateOf<String?>(null) }
  var expanded by remember { mutableStateOf(emptySet<String>()) }
  var query by remember { mutableStateOf(open.filter.orEmpty()) }
  // The options on the pages, for the search field: asked for with its first text.
  var options by remember { mutableStateOf<SearchableOptions?>(null) }
  var optionsLoading by remember { mutableStateOf(false) }
  val pagesWithOptions =
    remember(options, query) {
      options?.takeIf { query.isNotBlank() }?.pagesWith(query).orEmpty()
    }
  // SettingsFilter.update colors the field then.
  val nothingFound =
    remember(roots, query, pagesWithOptions) {
      roots?.let { SettingsTree.filter(it, query, pagesWithOptions).isEmpty() } ?: false
    }
  // The user typed; a text the window opens with keeps the page it opens on.
  var queryTyped by remember { mutableStateOf(false) }
  var page by remember { mutableStateOf<OpenPage?>(null) }
  var proportion by remember { mutableFloatStateOf(SettingsDialogState.splitterProportion) }
  // The tree view's minimum width: only grows while the window is open (SettingsTreeView.java:838).
  var treeLeast by remember { mutableStateOf(0.dp) }
  // On a narrow window: the page is shown instead of the tree (SettingsPanes).
  var pageOpen by remember { mutableStateOf(false) }

  fun select(id: String) {
    val all = roots ?: return
    selectedId = id
    SettingsDialogState.selectedConfigurable(id)
    expanded = expanded + SettingsTree.path(all, id).dropLast(1).map { it.id }
  }

  LaunchedEffect(query.isBlank()) {
    if (query.isBlank() || options != null || optionsLoading) return@LaunchedEffect
    optionsLoading = true
    session.loadSearchableOptions {
      options = it
      optionsLoading = false
    }
  }
  LaunchedEffect(query, pagesWithOptions, roots) {
    if (!queryTyped) return@LaunchedEffect
    delay(SettingsLook.FILTER_DELAY_MS)
    val page = SettingsTree.pageFor(roots.orEmpty(), query, pagesWithOptions, selectedId)
    if (page != null && page != selectedId) select(page)
  }

  // close() ran (OK or Cancel); otherwise leaving the composition (the project closed, the screen
  // changed) does what Cancel does.
  val closed = remember { booleanArrayOf(false) }
  // On the rd thread: the tree arrives once, then the first page is selected (SettingsEditor).
  DisposableEffect(Unit) {
    // The backend's `navigate` (a page's link to another page): select it when it is in the tree.
    session.openSettings(
      defaultProject = open.defaultProject,
      navigate = { id ->
        if (roots?.let { SettingsTree.find(it, id) } != null) {
          select(id)
          pageOpen = true
        }
      },
    ) { tree ->
      val shown =
        if (open.groupNames.isEmpty()) tree.roots
        else SettingsTree.forGroups(tree.roots, open.groupNames)
      roots = shown
      val requested = open.configurableId?.let { SettingsTree.find(shown, it) }
      pageOpen = requested != null
      (requested ?: SettingsTree.firstPage(shown, SettingsDialogState.selectedConfigurable))?.let {
        select(it.id)
      }
    }
    onDispose { if (!closed[0]) session.closeSettings(ok = false) }
  }
  // ConfigurableEditor's 1000 ms re-check after input on the page (ConfigurableEditor.java:69).
  val scope = rememberCoroutineScope()
  val recheck =
    remember(scope) {
      LatestAfterDelay<String>(scope, SettingsLook.RECHECK_DELAY_MS) {
        session.recheckSettingsPage(it)
      }
    }
  RecheckAfterPopups(state.luxDialogs.map { it.id } + state.backendPopups.map { it.id }) {
    selectedId?.let(recheck::queue)
  }
  val status = session.settingsStatus
  // The Keymap page's changes, kept while other pages are shown.
  val keymaps = remember { KeymapSchemes() }
  DisposableEffect(keymaps) {
    val removeListener = KeymapManager.addListener { keymaps.savedChanged() }
    onDispose { removeListener() }
  }
  // The Trusted Domains page's changes; null: none.
  var trustedDomains by remember { mutableStateOf<List<String>?>(null) }
  fun trustedDomainsModified() =
    trustedDomains?.let { it.toSet() != TrustedDomains.domains.toSet() } == true
  fun applyTrustedDomains() {
    if (trustedDomainsModified()) trustedDomains?.let(TrustedDomains::replace)
    trustedDomains = null
  }
  val notifications = remember { NotificationsPageChanges() }
  val editorTabs = remember { EditorTabsPageChanges() }
  val tabsOptions = state.splitters.options
  var saveFailure by remember { mutableStateOf<String?>(null) }

  val selected = selectedId?.let { id -> roots?.let { SettingsTree.find(it, id) } }
  DisposableEffect(selected?.id) {
    page = null
    val shown = selected?.takeIf { it.hasPage && !it.isClientPage }
    if (shown != null)
      session.showSettingsPage(shown.id) { opened -> if (selectedId == opened.id) page = opened }
    onDispose { if (shown != null) session.leaveSettingsPage(shown.id) }
  }

  FoundOption(
    foundText(query, selected?.displayName),
    selected?.id,
    page?.id == selected?.id && page?.content != null,
    session::showFoundOption,
  )

  /** False, with [saveFailure] shown, when a keymap's file could not be written. */
  fun applyKeymaps(): Boolean =
    try {
      keymaps.apply()
      true
    } catch (writeFailure: IOException) {
      saveFailure =
        IdeateBundle.message("keymap.not.saved", writeFailure.message ?: "$writeFailure")
      false
    }

  fun close(ok: Boolean) {
    // A held key may come back from the page more than once.
    if (closed[0]) return
    // The window stays open with its changes, as IntelliJ's does on a ConfigurationException.
    if (ok && !applyKeymaps()) return
    if (ok) {
      applyTrustedDomains()
      notifications.apply()
      editorTabs.apply(tabsOptions, session::setEditorTabsOptions)
    }
    closed[0] = true
    SettingsDialogState.splitterProportion(proportion)
    session.closeSettings(ok)
    onClose()
  }

  fun search(text: String) {
    query = text
    queryTyped = true
  }

  /** `SettingsEditor.cancel`: with a text in the search field, Escape only empties that. */
  fun escape() = if (query.isNotEmpty()) search("") else close(ok = false)

  val actions =
    listOf(
      DialogAction(IdeateBundle.message("dialog.ok")) { close(ok = true) },
      DialogAction(IdeateBundle.message("dialog.cancel"), isCancel = true) { close(ok = false) },
      DialogAction(
        IdeateBundle.message("dialog.apply"),
        enabled =
          status.applyEnabled ||
            keymaps.isModified ||
            trustedDomainsModified() ||
            notifications.isModified ||
            editorTabs.isModified(tabsOptions),
      ) {
        applyKeymaps()
        applyTrustedDomains()
        notifications.apply()
        editorTabs.apply(tabsOptions, session::setEditorTabsOptions)
        session.applySettingsPages()
      },
    )

  saveFailure?.let { failure ->
    val dismiss = { saveFailure = null }
    MessageDialog(
      IdeateBundle.message("keymap.display.name"),
      failure,
      MessageKind.ERROR,
      listOf(DialogAction(IdeateBundle.message("dialog.ok"), onClick = dismiss)),
      onCancel = dismiss,
    )
  }

  // Never larger than Ideate's window: the client's 900 × 700, cut to fit.
  val windowSize = LocalWindowInfo.current.containerSize
  val (windowWidth, windowHeight) =
    with(LocalDensity.current) { windowSize.width.toDp() to windowSize.height.toDp() }
  // Clear of the strip where the app draws the window's title bar (the window's buttons), as
  // TitleBarSpacer measures it; the dialog is centred, so the same room is left at the bottom.
  val titleStrip =
    LocalTitleBarArea.current?.let { maxOf(it.height, Islands.toolbarHeight) } ?: 0.dp
  // The client's title: "Settings – vcs-demo"; the default project's stays "Settings".
  val title =
    state.project.projectName
      ?.takeUnless { open.defaultProject }
      ?.let {
        IdeateBundle.message("settings.title.project", it)
      } ?: IdeateBundle.message("settings.title")
  DialogWindow(
    actions,
    onCancel = ::escape,
    focusFrame = false,
    popup = dialogPopup(state, session, PopupOwner.SETTINGS),
    docks = false,
  ) {
    SettingsFrame(
      title,
      actions,
      min(SettingsLook.width, windowWidth),
      min(SettingsLook.height, windowHeight - titleStrip * 2),
    ) { lowRoom ->
      // The page area takes what the title, the banner and the button row leave.
      val narrow = windowWidth < PHONE_SMALLEST_SIDE
      SettingsPanes(
        narrow,
        pageOpen,
        onPageOpen = { pageOpen = it },
        proportion = proportion,
        onProportion = { proportion = it },
        treeLeast = treeLeast,
        modifier = Modifier.weight(1f),
        tree = {
          Column(Modifier.fillMaxSize()) {
            Box(Modifier.padding(SettingsLook.searchPadding)) {
              SettingsSearchField(
                query,
                ::search,
                isLoading = optionsLoading,
                nothingFound = nothingFound,
                onMove = { step ->
                  SettingsTree.neighbor(
                      SettingsTree.filter(roots.orEmpty(), query, pagesWithOptions),
                      expanded.takeIf { query.isBlank() },
                      selectedId,
                      step,
                    )
                    ?.let(::select)
                },
              )
            }
            SettingsTreeView(
              roots.orEmpty(),
              query,
              pagesWithOptions,
              selectedId,
              expanded,
              onToggle = { id -> expanded = if (id in expanded) expanded - id else expanded + id },
              onSelect = ::select,
              onOpen = { pageOpen = true },
              onLeastWidth = { treeLeast = settingsTreeLeastWidth(it, treeLeast) },
            )
          }
        },
        page = {
          Column(Modifier.fillMaxSize()) {
            val revertEnabled =
              when (selected?.id) {
                SettingsTree.KEYMAP -> keymaps.isModified
                SettingsTree.TRUSTED_DOMAINS -> trustedDomainsModified()
                SettingsTree.NOTIFICATIONS -> notifications.isModified
                SettingsTree.EDITOR_TABS -> editorTabs.isModified(tabsOptions)
                else -> status.revertEnabled
              }
            val revert: () -> Unit =
              when (selected?.id) {
                SettingsTree.KEYMAP -> keymaps::reset
                SettingsTree.TRUSTED_DOMAINS -> { ->
                  trustedDomains = null
                }
                SettingsTree.NOTIFICATIONS -> notifications::reset
                SettingsTree.EDITOR_TABS -> editorTabs::reset
                else -> session::revertSettingsPage
              }
            if (narrow)
              NarrowBanner(
                selected?.displayName.orEmpty(),
                revertEnabled,
                revert,
                onBack = { pageOpen = false },
              )
            else
              Banner(
                selectedId?.let { id -> roots?.let { SettingsTree.path(it, id) } }.orEmpty(),
                revertEnabled,
                revert,
              )
            Box(Modifier.weight(1f).fillMaxWidth()) {
              when {
                selected == null -> Unit
                !selected.hasPage -> PageLinks(selected, onSelect = ::select)
                selected.id == SettingsTree.KEYMAP -> KeymapPage(keymaps, session, lowRoom)
                selected.id == SettingsTree.TRUSTED_DOMAINS ->
                  TrustedDomainsPage(trustedDomains ?: TrustedDomains.domains) {
                    trustedDomains = it
                  }
                selected.id == SettingsTree.EDITOR_TABS -> EditorTabsPage(tabsOptions, editorTabs)
                selected.id == SettingsTree.NOTIFICATIONS ->
                  NotificationsPage(
                    session.notifications.groups.collectAsState().value.values,
                    notifications,
                    open.option,
                  )
                else ->
                  PageBody(
                    page,
                    state,
                    session,
                    onUnusedKey = { key ->
                      if (key.type == LxKeyEventType.Pressed && key.modifiers == 0)
                        when (key.keyCode) {
                          KEY_ESCAPE -> escape()
                          KEY_ENTER -> actions.runDefault()
                        }
                    },
                  ) { event ->
                    if (rechecksPage(event)) recheck.queue(selected.id)
                  }
              }
            }
          }
        },
      )
    }
    if (topmostDialog(state) == PopupOwner.SETTINGS)
      BackendOverlays(state, session, Modifier.overWindow(), dock)
  }
}

/**
 * The text to look for on the page [pageName]: none when [query] is the start of its name
 * (`AdvancedSettingsConfigurable.enableSearch`, here for every page: docs/deviations.md D99).
 * Otherwise a page found by its name keeps the filter of the search before it.
 */
internal fun foundText(query: String, pageName: String?): String {
  val text = query.trim()
  return if (pageName?.startsWith(text, ignoreCase = true) == true) "" else text
}

/**
 * Has the backend show the option found with [text] on its page [pageId], as SettingsEditor's
 * `SpotlightPainter`: after the last letter, and at once when a page is chosen. Later is too late:
 * the backend filters a page 0.2 s after it opened with the text it has then, and never again for a
 * page that is found by its name. Once more when the page [isThere], because the backend listens
 * from the first page's content on. Without a search too: the backend keeps the text of the last
 * Settings window. The text stays while the user works on the page, unlike IntelliJ's
 * `installSpotlightRemover`: without it Inspections and Advanced Settings show their whole list
 * again, with another row under the pointer (docs/deviations.md D99).
 */
@Composable
internal fun FoundOption(
  text: String,
  pageId: String?,
  isThere: Boolean,
  show: (String) -> Unit,
) {
  var shownOn by remember { mutableStateOf<Pair<String?, Boolean>?>(null) }
  LaunchedEffect(text, pageId, isThere) {
    val opened = shownOn != pageId to isThere
    shownOn = pageId to isThere
    if (pageId == null) return@LaunchedEffect
    if (text.isNotEmpty() && !opened)
      delay(SettingsLook.FILTER_DELAY_MS + SettingsLook.SPOTLIGHT_DELAY_MS)
    show(text)
  }
}

/**
 * The search field over the tree (`SettingsSearch`). Escape clears its text first, and closes the
 * window only when it is empty; Up and Down move the tree's selection by [onMove] (-1, 1) while the
 * focus stays here (`preprocessEventForTextField`).
 */
@Composable
internal fun SettingsSearchField(
  query: String,
  onQuery: (String) -> Unit,
  /** The options on the pages are still on their way. */
  isLoading: Boolean,
  nothingFound: Boolean,
  onMove: (Int) -> Unit,
) =
  SearchTextField(
    query,
    onQuery,
    Modifier.fillMaxWidth().onPreviewKeyEvent { event ->
      val down = event.type == KeyEventType.KeyDown
      when (event.key) {
        Key.Escape -> query.isNotEmpty().also { if (it && down) onQuery("") }
        Key.DirectionUp -> true.also { if (down) onMove(-1) }
        Key.DirectionDown -> true.also { if (down) onMove(1) }
        else -> false
      }
    },
    background = if (nothingFound && !isLoading) Islands.searchNotFound else null,
    trailing =
      if (isLoading) {
        { SpinningProgress(16.dp, Modifier.testTag("settings-options-loading")) }
      } else null,
  )

/**
 * The window's frame: the title, [content] and the buttons, no higher than the room the dialog has.
 * With the soft keyboard open that can be too little for a page, e.g. 120 dp on a phone held
 * sideways, of which the title and the buttons take 80: then [content] gets it all, and `lowRoom`
 * true. They are back once the keyboard is closed (docs/deviations.md, D43).
 */
@Composable
internal fun SettingsFrame(
  title: String,
  actions: List<DialogAction>,
  width: Dp,
  height: Dp,
  softKeyboardHeight: Int = WindowInsets.ime.getBottom(LocalDensity.current),
  content: @Composable ColumnScope.(lowRoom: Boolean) -> Unit,
) {
  BoxWithConstraints {
    val room = min(height, maxHeight)
    val lowRoom = lowRoom(room, width, softKeyboardHeight)
    Column(Modifier.width(width).height(room).dialogFrame()) {
      if (!lowRoom) DialogTitleBar(title)
      content(lowRoom)
      if (!lowRoom) {
        // The COMPACT south panel's line and buttons, as DialogWrapper's.
        Box(Modifier.fillMaxWidth().height(1.dp).background(Islands.southPanelDivider))
        DialogButtons(actions, Modifier.padding(SettingsLook.southPadding))
      }
    }
  }
}

/**
 * Whether the title and the buttons would leave a page less than four rows of [room] while the soft
 * keyboard is open. Decided once for each opening, closing and turning of the screen ([width]),
 * when the keyboard has stopped moving, so that nothing flickers.
 */
@Composable
private fun lowRoom(room: Dp, width: Dp, softKeyboardHeight: Int): Boolean {
  val currentRoom by rememberUpdatedState(room)
  val currentHeight by rememberUpdatedState(softKeyboardHeight)
  val row = SettingsLook.rowHeight.withLargerText()
  val button = FieldLook.height.withLargerText()
  val open = softKeyboardHeight > 0
  var low by remember { mutableStateOf(false) }
  LaunchedEffect(open, width) {
    do {
      val before = currentHeight
      delay(SettingsLook.KEYBOARD_STILL_MS)
    } while (currentHeight != before)
    val around =
      SettingsLook.titleBarHeight + 1.dp + SettingsLook.bannerHeight + 1.dp + 22.dp + button
    low = open && currentRoom - around < row * 4
  }
  return low
}

/**
 * The window's two parts: the tree and the page side by side, as SettingsEditor's splitter. A
 * [narrow] window shows one of them over the whole width: the tree, or with [pageOpen] the page,
 * from where the banner's arrow and Android's Back return to the tree at the same scroll place. A
 * window that gets narrow keeps showing the page. JetBrains Client has no such form
 * (docs/deviations.md, D36).
 */
@Composable
internal fun SettingsPanes(
  narrow: Boolean,
  pageOpen: Boolean,
  onPageOpen: (Boolean) -> Unit,
  proportion: Float,
  onProportion: (Float) -> Unit,
  treeLeast: Dp,
  modifier: Modifier = Modifier,
  tree: @Composable () -> Unit,
  page: @Composable () -> Unit,
) {
  // Keeps the tree's scroll place while the page covers it.
  val treeState = rememberSaveableStateHolder()
  // Movable, so the page keeps its state (its search, what is unfolded) when [narrow] changes.
  val latestPage by rememberUpdatedState(page)
  val movablePage = remember { movableContentOf { latestPage() } }
  if (!narrow) SideEffect { if (!pageOpen) onPageOpen(true) }
  if (narrow) {
    LocalBackHandler.current(pageOpen) { onPageOpen(false) }
    Box(modifier) {
      if (pageOpen) movablePage() else treeState.SaveableStateProvider("tree") { tree() }
    }
  } else
    SplitPane(
      stacked = false,
      proportion = proportion,
      onProportion = onProportion,
      modifier = modifier,
      // OnePixelSplitter (SettingsEditor.java line 383).
      gap = 1.dp,
      gapColor = Islands.borders,
      firstLeast = treeLeast,
      first = { treeState.SaveableStateProvider("tree") { tree() } },
      second = movablePage,
    )
}

/** SettingsTreeView: top-level rows bold (line 762), the rest regular; Ideate's tree rows. */
@Composable
internal fun SettingsTreeView(
  roots: List<SettingsNode>,
  query: String,
  /** The ids of the pages with [query] in one of their options. */
  pagesWithOptions: Set<String>,
  selectedId: String?,
  expanded: Set<String>,
  onToggle: (String) -> Unit,
  onSelect: (String) -> Unit,
  /** A click on a row, or Enter on one without children, after [onSelect]. */
  onOpen: () -> Unit,
  /** Each shown row's width as the client's renderer gives it, for [settingsTreeLeastWidth]. */
  onLeastWidth: (List<Dp>) -> Unit,
) {
  val shown =
    remember(roots, query, pagesWithOptions) {
      SettingsTree.filter(roots, query, pagesWithOptions)
    }
  val filtering = query.isNotBlank()
  val nodes = remember(shown) { mutableListOf<Pair<SettingsNode, TreeNode>>() }
  val tree =
    remember(shown, selectedId, expanded) {
      nodes.clear()
      val expandedRows = mutableSetOf<Int>()
      var selectedRow: Int? = null
      fun add(level: List<SettingsNode>, parentRow: Int?) {
        for (node in level) {
          val row = nodes.size
          val treeNode =
            TreeNode(
              id = row,
              parentId = parentRow,
              fragments =
                listOf(TextFragment(node.displayName, if (parentRow == null) 1 else 0, null)),
              iconPaths = emptyList(),
              hasChildren = node.children.isNotEmpty(),
              isDirectory = false,
              path = null,
              sortKey = row,
            )
          nodes += node to treeNode
          if (node.id == selectedId) selectedRow = row
          // While searching every kept row shows, as SettingsFilter expands the matches.
          if (filtering || node.id in expanded) expandedRows += row
          add(node.children, row)
        }
      }
      add(shown, null)
      ProjectTree(nodes.associate { it.second.id to it.second }, expandedRows, selectedRow)
    }
  fun settingsId(node: TreeNode) = nodes[node.id].first.id
  // The rows the client's renderer is asked for: every row on an expanded path (the tree's layout
  // cache sizes them all), each in its own font (top level bold, line 762).
  val measurer = rememberTextMeasurer()
  val labelStyle = LocalClientFonts.current.label()
  val density = LocalDensity.current
  BoxWithConstraints(Modifier.fillMaxSize()) {
    val rows = remember(tree) { tree.visibleRows() }
    val scrollBar =
      if (SettingsLook.treeRowHeight * rows.size > maxHeight) SettingsLook.treeScrollBar else 0.dp
    LaunchedEffect(rows, scrollBar, labelStyle, density) {
      onLeastWidth(
        rows.map { (node, depth) ->
          val level = depth - 1
          val style =
            if (level == 0) labelStyle.copy(fontWeight = FontWeight.SemiBold) else labelStyle
          settingsTreeRowWidth(
            level,
            measurer.settingsTreeTextWidth(node.fragments.first().text, style, density),
            scrollBar,
          )
        },
      )
    }
    ProjectTreeView(
      tree,
      onToggle = { onToggle(settingsId(it)) },
      onSelect = { onSelect(settingsId(it)) },
      onOpen = {
        onSelect(settingsId(it))
        onOpen()
      },
      onClick = { onOpen() },
      modifier = Modifier.fillMaxSize(),
      rowHeight = SettingsLook.treeRowHeight,
      topInset = 0.dp,
      textBaseline = SettingsLook.treeTextBaseline,
      wideSelection = true,
    )
  }
}

/**
 * A row's text (`MyRenderer.myTextLabel`): a `SimpleColoredComponent` with no side ipad, so the
 * advance and the border's 1 each side, rounded up. E.g. "Build, Execution, Deployment" 184.3
 * → 187.
 */
fun TextMeasurer.settingsTreeTextWidth(text: String, style: TextStyle, density: Density): Dp =
  ceil(textAdvance(text, style, density) + 2).dp

/**
 * One row's width as SettingsTreeView.MyRenderer reports it (SettingsTreeView.java:827-846):
 * `getLeftMargin(level)` (3 + level × (11 + ICON_GAP 5)), then the renderer's preferred width: its
 * border 10 each side, the node icon slot 16 (the chevron, or an empty one as wide) and the
 * BorderLayout gap ICON_GAP − 1, the text, then the tree's insets (none) and the vertical scroll
 * bar's width while it shows; capped at 300. Example: "Build, Execution, Deployment" at level 0,
 * 187 wide, with the 14 scroll bar: 3 + 10 + 16 + 4 + 187 + 10 + 14 = 244.
 */
internal fun settingsTreeRowWidth(level: Int, text: Dp, scrollBar: Dp): Dp {
  // ponytail: no project icon slot (EAST, 4 + 16): Ideate doesn't know which pages are
  // project-level yet; add it with the icon.
  val leftMargin = (3 + level * (11 + 5)).dp
  val renderer = 10.dp + 16.dp + 4.dp + text + 10.dp
  return min(leftMargin + renderer + scrollBar, 300.dp)
}

/**
 * The tree view's minimum width: the widest of [rows], never below [current], as SettingsTreeView
 * only raises `view.setMinimumSize` (SettingsTreeView.java:838-843).
 */
internal fun settingsTreeLeastWidth(rows: List<Dp>, current: Dp): Dp =
  rows.fold(current) { widest, row -> max(widest, row) }

/**
 * SettingsEditor's banner (`createHeaderPanel`, line 526): the page's path as bold crumbs
 * (`Breadcrumbs.getFontStyle` BOLD, line 129), each with Breadcrumbs' gaps, and its separator: the
 * tip of a `>` 9 wide and as tall as the crumb (Breadcrumbs.createPath / paint, 30 % of it shown).
 */
@Composable
private fun Banner(path: List<SettingsNode>, revertEnabled: Boolean, onRevert: () -> Unit) {
  val fonts = LocalClientFonts.current
  val style = fonts.label().copy(fontWeight = FontWeight.Bold)
  val color = Islands.text
  // SimpleBanner's left panel: FlowLayout(CENTER, 0, 0) with the crumbs, then
  // ConfigurableEditorBanner's ActionLink for myResetAction (ConfigurableEditorBanner.java:32),
  // always there, drawn disabled while the action is (SettingsEditor.isResetActionEnabled :671).
  // The crumbs' baseline at SettingsLook.crumbBaseline in the 36 high banner.
  Row(
    Modifier.fillMaxWidth()
      .height(SettingsLook.bannerHeight)
      .wrapContentHeight(Alignment.Top)
      .padding(SettingsLook.bannerPadding)
      .paddingFrom(FirstBaseline, SettingsLook.crumbBaseline),
  ) {
    path.forEachIndexed { index, node ->
      Box(
        Modifier.alignByBaseline()
          .drawBehind {
            if (index == 0) return@drawBehind
            val right = SettingsLook.crumbRightGap.toPx()
            // The tip right of `bounds.x - (0.3 * rightGap + leftGap)`, i.e. this crumb's start.
            clipRect(left = -0.3f * right, right = 0f, top = 0f, bottom = size.height) {
              drawLine(color, Offset(-right, 0f), Offset(0f, size.height / 2), 1.dp.toPx())
              drawLine(color, Offset(0f, size.height / 2), Offset(-right, size.height), 1.dp.toPx())
            }
          }
          .padding(SettingsLook.crumbPadding),
      ) {
        BasicText(node.displayName, style = style, maxLines = 1)
      }
    }
    Link(
      IdeateBundle.message("settings.revert.changes"),
      onClick = onRevert,
      enabled = revertEnabled,
      modifier = Modifier.alignByBaseline(),
    )
  }
}

/** The banner on a narrow window: an arrow back to the tree and the page's own name, cut to fit. */
@Composable
private fun NarrowBanner(
  name: String,
  revertEnabled: Boolean,
  onRevert: () -> Unit,
  onBack: () -> Unit,
) {
  Row(
    Modifier.fillMaxWidth()
      .heightIn(min = SettingsLook.bannerHeight)
      .padding(SettingsLook.bannerPadding),
    horizontalArrangement = Arrangement.spacedBy(SettingsLook.crumbLeftGap),
    verticalAlignment = Alignment.CenterVertically,
  ) {
    IconButton("expui/general/chevronLeft.svg", IdeateBundle.message("settings.back"), onBack)
    BasicText(
      name,
      Modifier.weight(1f),
      style = LocalClientFonts.current.label().copy(fontWeight = FontWeight.Bold),
      maxLines = 1,
      overflow = TextOverflow.Ellipsis,
    )
    Link(IdeateBundle.message("settings.revert.changes"), onRevert, enabled = revertEnabled)
  }
}

/**
 * Runs [recheck] when one of the backend's popups or dialogs over the page opens or closes, for
 * ConfigurableEditor.isPopupOverEditor (ConfigurableEditor.java:222): a choice in a combo's list is
 * a press in the popup, which the page's own input ([rechecksPage]) doesn't show. [shown]: the ids
 * of the open ones.
 */
@Composable
internal fun RecheckAfterPopups(shown: List<Int>, recheck: () -> Unit) {
  LaunchedEffect(shown) { recheck() }
}

/**
 * ConfigurableEditor.eventDispatched (ConfigurableEditor.java:200-216): mouse pressed, released or
 * dragged, key pressed or released on the page ask for the delayed re-check.
 */
internal fun rechecksPage(event: LxEvent): Boolean =
  when (event) {
    is LxMouseEvent ->
      event.type == LxMouseEventType.Pressed ||
        event.type == LxMouseEventType.Released ||
        event.type == LxMouseEventType.Dragged
    is LxKeyEvent -> event.type == LxKeyEventType.Pressed || event.type == LxKeyEventType.Released
    else -> false
  }

/**
 * ConfigurableEditor.createDefaultContent for a node without a page body (a group, General, Color
 * Scheme): createConfigurablesListPanel's description and one link per child.
 */
@Composable
private fun PageLinks(node: SettingsNode, onSelect: (String) -> Unit) {
  val fonts = LocalClientFonts.current
  Column(
    Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(SettingsLook.linksPadding),
  ) {
    node.description?.let {
      // A JLabel: `<html>` text is rendered as HTML (the groups' descriptions are).
      BasicText(swingText(it), style = fonts.uiWrappedText())
      Spacer(Modifier.height(SettingsLook.descriptionGap))
    }
    Column(Modifier.padding(start = SettingsLook.linksIndent)) {
      for (child in node.children) {
        Link(child.displayName, onClick = { onSelect(child.id) })
        Spacer(Modifier.height(SettingsLook.linkGap))
      }
    }
  }
}

/**
 * A backend page: its Lux panel as tool windows draw theirs, under ThinClientRemoteConfigurable's
 * JBLoadingPanel while the content loads. [onInput] sees each event sent to the page. [onUnusedKey]
 * gets the keys the page had no use for, as `LuxEventSynchronizer.attachPanel` gives them to the
 * dialog's own shortcuts: the page's open popup or edited cell takes Escape first.
 */
@Composable
private fun PageBody(
  page: OpenPage?,
  state: SessionState,
  session: ClientSession,
  onUnusedKey: (LxKeyEvent) -> Unit,
  onInput: (LxEvent) -> Unit,
) {
  val surface = page?.surface
  val currentOnUnusedKey by rememberUpdatedState(onUnusedKey)
  LaunchedEffect(surface) { surface?.unusedKeys?.collect { currentOnUnusedKey(it) } }
  Box(Modifier.fillMaxSize()) {
    if (page != null && surface != null)
      LuxPaneView(
        surface,
        state,
        onResize = { x, y, width, height ->
          session.resizeSettingsPanel(page, x, y, width, height)
        },
        onRepaint = { session.repaintSettingsPanel(page) },
        send = { event ->
          onInput(event)
          session.settingsPanelEvent(page, event)
        },
        session = session,
        modifier = Modifier.fillMaxSize().clipToBounds(),
        popups =
          if (popupsInDialog(state) == PopupOwner.SETTINGS) state.luxDialogs.filter { it.popup }
          else emptyList(),
      )
    LoadingLayer(loading = page == null || page.content == null)
  }
}

/**
 * LoadingDecorator's layer as JBLoadingPanel makes it (`JBLoadingPanel(BorderLayout(), disposable)`
 * in ThinClientRemoteConfigurable.createComponent): start delay -1, so it shows at once
 * (LoadingDecorator.kt:157); no dimmed layer, as `overlayBackground` is null and `startLoading()`
 * takes no snapshot (JBLoadingPanel.kt:75-76, LoadingDecorator.kt:245-263); the big spinner over
 * "Loading…" in the context-help colour, 6 apart, inside a 10 border (customizeLoadingLayer,
 * LoadingDecorator.kt:136-147); on stop it fades out in 500 ms (LoadingLayerAnimator, :280-287).
 */
@Composable
private fun LoadingLayer(loading: Boolean) {
  val fonts = LocalClientFonts.current
  AnimatedVisibility(
    visible = loading,
    enter = EnterTransition.None,
    exit = fadeOut(tween(SettingsLook.LOADING_FADE_MS)),
    modifier = Modifier.fillMaxSize(),
  ) {
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
      Column(
        Modifier.padding(10.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(6.dp),
      ) {
        SpinningProgress(32.dp)
        BasicText(
          IdeateBundle.message("settings.loading"),
          style = fonts.label(Islands.contextHelpForeground),
        )
      }
    }
  }
}

/**
 * IntelliJ 263.7307.200's sizes, platform-impl/…/options/newEditor/; dp = IntelliJ's px. Where
 * marked "client", measured in JetBrains Client 263.7307.200's Settings dialog (Inter 13, normal
 * density, macOS); docs/plans/settings-and-project-structure.md has the table. IntelliJ has no
 * compact value for any of these (SettingsTree.rowHeight and the borders below don't change), so
 * compact density uses the same.
 */
internal object SettingsLook {
  /**
   * Client: the dialog opens at its minimum 900 × 700, title bar included
   * (`rootPane.setMinimumSize(new JBDimension(900, 700))`, SettingsDialog.java:141).
   */
  val width = 900.dp
  val height = 700.dp
  /** Client: the macOS title bar (JRootPane's top inset) 29: 28 here and the 1 line under it. */
  val titleBarHeight
    get() = DialogLook.titleHeight

  /** A list's row, for the least room a page is left ([lowRoom]). */
  val rowHeight = 24.dp
  /** The soft keyboard's animation is over when its height was the same for so long. */
  const val KEYBOARD_STILL_MS = 100L

  /**
   * Client: the tree side 244 wide with this install's pages, the splitter's first component's
   * minimum (its widest row, [settingsTreeRowWidth], kept by HONOR_THE_FIRST_MIN_SIZE) beating the
   * 0.2 proportion. The window uses the computed width; this is the value it gives here.
   */
  val treeWidth = 244.dp
  /** Client: the tree's JBScrollBar, 14 wide, counted in the tree's minimum while it shows. */
  val treeScrollBar = 14.dp
  /** Client: `SettingsTree.rowHeight` 25. */
  val treeRowHeight = 25.dp
  /** Client: the row text's baseline 17 below the row's top. */
  val treeTextBaseline = 17.dp
  /**
   * `searchPanel.setBorder(JBUI.Borders.empty(7, 5, 6, 5))`, SettingsEditor.java line 376, plus the
   * SearchTextField's own 3 around its drawn 28 high box (ours has none): the row 47 high, the box
   * 228 × 28 at (8, 39).
   */
  val searchPadding = PaddingValues(start = 8.dp, top = 10.dp, end = 8.dp, bottom = 9.dp)
  /** Client: ConfigurableEditorBanner's row 36 high (centered layout). */
  val bannerHeight = 36.dp
  /** `JBUI.Borders.empty(5, 6, 6, 10)`, SettingsEditor.java line 526 (centered layout). */
  val bannerPadding = PaddingValues(start = 6.dp, end = 10.dp)
  /** Client: the breadcrumb's baseline 22 below the banner's top (y 51 in the dialog). */
  val crumbBaseline = 22.dp
  /**
   * DialogWrapper's COMPACT south panel, line + `JBUI.Borders.empty(8, 12)`
   * (DialogWrapper.java:841), plus each button's 3 border around its drawn 72 × 28: the row 51
   * high, OK's drawn right edge 15 from the dialog's.
   */
  val southPadding = PaddingValues(start = 15.dp, top = 11.dp, end = 15.dp, bottom = 11.dp)
  /** Breadcrumbs: `LEFT_RIGHT` 5 and `TOP_BOTTOM` 3 (lines 68-69), gaps left 5 and right 9. */
  val crumbLeftGap = 5.dp
  val crumbRightGap = 9.dp
  val crumbPadding =
    PaddingValues(
      start = crumbLeftGap + 5.dp,
      top = 3.dp,
      end = 5.dp + crumbRightGap,
      bottom = 3.dp,
    )
  /** `JBUI.Borders.empty(11, 16, 16, 16)`, ConfigurableEditor.java line 309. */
  val linksPadding = PaddingValues(start = 16.dp, top = 11.dp, end = 16.dp, bottom = 16.dp)
  /** ConfigurablesListPanel.kt: `UnscaledGaps(bottom = 11)` under the description. */
  val descriptionGap = 11.dp
  /**
   * Kotlin UI DSL `indent {}`: `SpacingConfiguration.horizontalIndent` (SpacingConfiguration.kt
   * line 125): `CheckBox.iconSize` 18 − `CheckBox.borderInsets.left` 1 + `CheckBox.textIconGap` 5
   * (the code's defaults).
   */
  val linksIndent = 22.dp
  /** ConfigurablesListPanel.kt: `UnscaledGaps(bottom = 4)` under each link. */
  val linkGap = 4.dp
  /** ConfigurableEditor's `DebouncedUpdates.forScope(…, 1000)`, ConfigurableEditor.java:69. */
  const val RECHECK_DELAY_MS = 1000L
  /** `SettingsFilter.update`'s wait after a typed letter. */
  const val FILTER_DELAY_MS = 100L
  /** `SpotlightPainter`'s `updateRequests.debounce(200)`. */
  const val SPOTLIGHT_DELAY_MS = 200L
  /** LoadingLayerAnimator's `cycleDuration` 500, LoadingDecorator.kt:285. */
  const val LOADING_FADE_MS = 500
}
