package io.github.safeuq.ideate.client.session

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.unit.IntRect
import com.intellij.psi.codeStyle.NameUtil
import com.intellij.util.text.Matcher
import com.intellij.util.text.matching.MatchingMode
import com.jetbrains.ide.model.uiautomation.BeAbstractText
import com.jetbrains.ide.model.uiautomation.BeAlignment
import com.jetbrains.ide.model.uiautomation.BeBehaviorControl
import com.jetbrains.ide.model.uiautomation.BeComboBox
import com.jetbrains.ide.model.uiautomation.BeContextActionBehavior
import com.jetbrains.ide.model.uiautomation.BeControl
import com.jetbrains.ide.model.uiautomation.BeControlContainer
import com.jetbrains.ide.model.uiautomation.BeControlSize
import com.jetbrains.ide.model.uiautomation.BeControlSizeCustom
import com.jetbrains.ide.model.uiautomation.BeDynamicControlContainer
import com.jetbrains.ide.model.uiautomation.BeEditorFragment
import com.jetbrains.ide.model.uiautomation.BeEditorImpl
import com.jetbrains.ide.model.uiautomation.BeEmptyData
import com.jetbrains.ide.model.uiautomation.BeGrid
import com.jetbrains.ide.model.uiautomation.BeGridLayoutPanel
import com.jetbrains.ide.model.uiautomation.BeHeader
import com.jetbrains.ide.model.uiautomation.BeHintLabel
import com.jetbrains.ide.model.uiautomation.BeHtmlViewer
import com.jetbrains.ide.model.uiautomation.BeIcon
import com.jetbrains.ide.model.uiautomation.BeIdeToolbar
import com.jetbrains.ide.model.uiautomation.BeLabel
import com.jetbrains.ide.model.uiautomation.BeMargin
import com.jetbrains.ide.model.uiautomation.BeMarginModifier
import com.jetbrains.ide.model.uiautomation.BeRichText
import com.jetbrains.ide.model.uiautomation.BeShortcutListener
import com.jetbrains.ide.model.uiautomation.BeSpacer
import com.jetbrains.ide.model.uiautomation.BeStyleControl
import com.jetbrains.ide.model.uiautomation.BeTextBox
import com.jetbrains.ide.model.uiautomation.BeTreeGrid
import com.jetbrains.ide.model.uiautomation.BeTreeGridLine
import com.jetbrains.ide.model.uiautomation.BeneluxView
import com.jetbrains.ide.model.uiautomation.DialogResult
import com.jetbrains.ide.model.uiautomation.UIElementId
import com.jetbrains.ide.model.uiautomation.ValidationStates
import com.jetbrains.ide.model.uiautomation.ValidationTrigger
import com.jetbrains.ide.model.uiautomation.uIAutomationInteractionModel
import com.jetbrains.rd.framework.IProtocol
import com.jetbrains.rd.ide.model.AbstractColor
import com.jetbrains.rd.ide.model.ActionModelWithId
import com.jetbrains.rd.ide.model.ActionPopupContent
import com.jetbrains.rd.ide.model.ActionRegistrationModel
import com.jetbrains.rd.ide.model.AvatarIconModel
import com.jetbrains.rd.ide.model.BeAbstractPopup
import com.jetbrains.rd.ide.model.BeBalloon
import com.jetbrains.rd.ide.model.BeHint
import com.jetbrains.rd.ide.model.BeHintCollection
import com.jetbrains.rd.ide.model.BeHintDisplayFlags
import com.jetbrains.rd.ide.model.BeIntentionPopupLine
import com.jetbrains.rd.ide.model.BeListPopupLine
import com.jetbrains.rd.ide.model.BePopupPositionComponentContext
import com.jetbrains.rd.ide.model.BePopupPositionContext
import com.jetbrains.rd.ide.model.BePopupPositionDataContextContext
import com.jetbrains.rd.ide.model.BePopupPositionDirectTransferContext
import com.jetbrains.rd.ide.model.BePopupPositionEditorAnchorContext
import com.jetbrains.rd.ide.model.BePopupPositionEditorContext
import com.jetbrains.rd.ide.model.BePopupPositionEditorGutterContext
import com.jetbrains.rd.ide.model.BePopupPositionMousePositionContext
import com.jetbrains.rd.ide.model.BePopupPositionScreenPointContext
import com.jetbrains.rd.ide.model.DefaultPopupContent
import com.jetbrains.rd.ide.model.DeferredIconModel
import com.jetbrains.rd.ide.model.FontStyle
import com.jetbrains.rd.ide.model.FullProjectAvatarIconPresentationModel
import com.jetbrains.rd.ide.model.IconModel
import com.jetbrains.rd.ide.model.KeyStrokeModel
import com.jetbrains.rd.ide.model.LxEvent
import com.jetbrains.rd.ide.model.LxKeyEvent
import com.jetbrains.rd.ide.model.LxKeyEventType
import com.jetbrains.rd.ide.model.LxPanel
import com.jetbrains.rd.ide.model.LxPoint
import com.jetbrains.rd.ide.model.LxSize
import com.jetbrains.rd.ide.model.NamedColor
import com.jetbrains.rd.ide.model.RowIconModel
import com.jetbrains.rd.ide.model.StepPopupContent
import com.jetbrains.rd.ide.model.WizardPopupContent
import com.jetbrains.rd.ide.model.luxModel
import com.jetbrains.rd.ide.model.shellModel
import com.jetbrains.rd.util.lifetime.Lifetime
import com.jetbrains.rd.util.lifetime.isAlive
import com.jetbrains.rd.util.reactive.IViewableList
import io.github.safeuq.ideate.client.ui.MenuEntry
import io.github.safeuq.ideate.client.ui.component.swingText
import io.github.safeuq.ideate.client.ui.keymap.KeyStrokeText
import io.github.safeuq.ideate.client.ui.lux.luxFactor
import io.github.safeuq.ideate.client.ui.lux.resolveLuxColor
import kotlin.time.Duration.Companion.seconds
import kotlin.time.TimeMark
import kotlin.time.TimeSource

/**
 * "Unit Separator" (\u001F), from `SpeedSearchUtil.getDefaultHardSeparators()`
 * (`intellij-community-263.7307.200/platform/platform-api/src/com/intellij/ui/speedSearch/SpeedSearchUtil.java:31`).
 * SpeedSearchUtil does not resolve on the compose classpath; copy the value.
 */
private const val HARD_SEPARATORS = "\u001F"

/**
 * Port of `SpeedSearch.createNewMatcher` plus the try/catch from `updatePattern`
 * (`intellij-community-263.7307.200/platform/platform-api/src/com/intellij/ui/speedSearch/SpeedSearch.java:142-170`).
 * Returns null when the pattern cannot be built.
 */
internal fun speedSearchMatcher(pattern: String): Matcher? {
  try {
    return NameUtil.MatcherBuilder("*$pattern")
      .withMatchingMode(MatchingMode.IGNORE_CASE)
      .withSeparators(HARD_SEPARATORS)
      .build()
  } catch (_: Exception) {
    return null
  }
}

/**
 * One line of a backend popup, flattened from its `BeControl` tree: a label, or a text box the user
 * types into.
 */
sealed interface PopupItem

class PopupLabel(text: String) : PopupItem {
  var text by mutableStateOf(text)
}

/** A `BeHintLabel` (`HintUtil.createInformationLabel` and the others): [html] on its colour. */
class PopupHintLabel(
  val html: String,
  internal val background: AbstractColor,
  /** In the client's icon jar, e.g. `expui/status/error.svg`. */
  val icon: String?,
) : PopupItem

/**
 * A `BeEditorFragment`: the lines from [startLine] until [endLine] of the text [key]
 * ([SessionState.embeddedEditors]), e.g. a line's coverage report.
 *
 * shortcut: neither gutter nor folding; add them when a hint asks for them.
 */
class PopupFragment(val key: String, val startLine: Int, val endLine: Int) : PopupItem

/** A `BeIdeToolbar`: its [entries] come a moment after the popup. */
class PopupToolbar : PopupItem {
  var entries by mutableStateOf(emptyList<MenuEntry>())
    internal set
}

/**
 * The source of Quick Definition, Quick Type Definition and Show Siblings
 * (`ImplementationViewComponent`): one line about the element, or a combo box with several, over a
 * read-only editor. The backend sends the header and the editor again when they change.
 */
class PopupCode : PopupItem {
  /** The editor's text is in [SessionState.embeddedEditors] under this key; null: not sent yet. */
  var editorKey by mutableStateOf<String?>(null)
    internal set

  /** The only element: its icon and name, and where it is; null with several [results]. */
  var header by mutableStateOf<PopupRow?>(null)
    internal set

  /** The combo box's elements; empty while there is one. */
  var results by mutableStateOf(emptyList<PopupRow>())
    internal set

  var selected by mutableStateOf(-1)
    internal set

  /** Its actions by key: Edit Source (F4, Enter), the element before (Left) and after (Right). */
  internal var actions: List<Pair<KeyStrokeModel, String>> = emptyList()

  /** The control whose data the [actions] read. */
  internal var contextId: Int? = null

  internal var combo: BeComboBox? = null
}

/** A `BeHtmlViewer`, e.g. the text of `JBPopupFactory.createHtmlTextBalloonBuilder`. */
class PopupHtml(internal val viewer: BeHtmlViewer) : PopupItem {
  var html by mutableStateOf(viewer.text.value.orEmpty())
    internal set
}

/**
 * A `BeTextBox`: [text] mirrors the backend's `text` property both ways; [problem] is the backend's
 * validation message (`validationError` or `validationWarning`), null when it passes.
 */
/**
 * A `BeTreeGrid` list, e.g. New ▸ Java Class's kinds: `PopupList(rows =
 * [Class (class.svg), Interface, Enum, Record, Annotation, Exception])`. [selected] follows each
 * row's `isSelected`, which the backend moves on Up and Down.
 */
class PopupList(
  rows: List<PopupRow>,
  /**
   * A list popup (`WizardPopupContent`, e.g. the welcome screen's New ▾): a tap chooses the row, as
   * a click does in IntelliJ's `ListPopupImpl`, instead of only selecting it.
   */
  internal val wizard: WizardPopupContent? = null,
  /**
   * A list popup that isn't a wizard (`ActionPopupContent`, e.g. the run widget's More Actions): a
   * tap chooses the row too.
   */
  internal val listPopup: Boolean = wizard != null,
  /**
   * The step's `isSearchEnabled`: typing filters the rows, as JetBrains Client's `PopupLineStep`
   * answers `isSpeedSearchEnabled` for IntelliJ's `WizardPopup`. Nothing goes to the backend.
   */
  val searchEnabled: Boolean = false,
  /**
   * The grey text of a search field that is there before anything is typed, e.g. "Search file type"
   * in Project's + (`AbstractPopup.setSpeedSearchAlwaysShown`, `setSpeedSearchEmptyText`); null:
   * the typed text shows only while there is some.
   */
  val searchHint: String? = null,
) : PopupItem {
  var rows by mutableStateOf(rows)
    private set

  /** A list popup opens with its first row selected (`ListPopupImpl.selectFirstSelectableItem`). */
  var selected by mutableStateOf(if (listPopup) rows.indexOfFirst { it.enabled } else -1)

  /** What was typed so far, e.g. `bet`; empty shows every row. */
  var filter by mutableStateOf("")
    private set

  /** Cached speed-search matcher, rebuilt when [filter] changes. */
  private var matcher: Matcher? = null

  /**
   * Whether [row] passes [filter], against its text and the lines under it
   * (`PopupLineStep.getTextFor` joins every text of the line), e.g. `bet` shows `beta` and a row
   * whose path has `/beta-old`.
   */
  fun shows(row: PopupRow): Boolean {
    val currentMatcher = matcher
    return filter.isEmpty() ||
      (currentMatcher != null &&
        (currentMatcher.matches(row.number.orEmpty() + row.text) ||
          row.details.any { currentMatcher.matches(it.text) }))
  }

  /**
   * The backend sent the rows again, e.g. with their names in place of "Loading…"
   * (`ListPopupImpl.onModelChanged`): the selected place stays.
   */
  internal fun replaceRows(rows: List<PopupRow>) {
    val wasEmpty = this.rows.isEmpty()
    this.rows = rows
    if (listPopup && wasEmpty) selected = rows.indexOfFirst { it.enabled && shows(it) }
    else if (selected > rows.lastIndex) selected = rows.lastIndex
  }

  /** [text] is the new [filter]; the first row it shows becomes the selected one. */
  fun type(text: String) {
    filter = text
    matcher = speedSearchMatcher(text)
    selected = rows.indexOfFirst { shows(it) && it.enabled }
  }

  /**
   * The row whose number or letter is [typed], e.g. '2' for "Template Group" in Live Templates' +
   * (`MnemonicsSearch`); null once something is typed into the filter. A grey row's too: its key is
   * taken and does nothing (`onSelectByMnemonic`).
   */
  fun numbered(typed: Char): PopupRow? =
    if (filter.isNotEmpty() || !typed.isLetterOrDigit()) null
    else rows.firstOrNull { it.number.equals(typed.toString(), ignoreCase = true) }

  /** Up ([step] -1) or Down (1) over the rows the filter shows, round at both ends. */
  fun move(step: Int) {
    val visible = rows.indices.filter { shows(rows[it]) && rows[it].enabled }
    if (visible.isEmpty()) return
    val at = visible.indexOf(selected)
    selected = if (at < 0) visible.first() else visible[(at + step).mod(visible.size)]
  }
}

/**
 * One small grey line under a row's text, e.g. `RowDetail("~/work/commons", null)` and
 * `RowDetail("main", "expui/vcs/branch.svg")` for a project on branch `main`. [iconFirst]: at a
 * row's right end its icon is before the text.
 */
data class RowDetail(val text: String, val iconPath: String?, val iconFirst: Boolean = false)

/**
 * A row's spacing as the backend sends it, in IntelliJ's units from the list cell's edge: the
 * `BeStyleControl` margin around the row ([left], [top], [right], [bottom]), the gap between the
 * icon and the text, and the gap above and below each text line. E.g. New Project…: `RowInsets(16,
 * 0, 8, 0, iconGap = 4)`; a project: `RowInsets(16, 6, 16, 6, iconGap = 10, lineGap = 2)`. The
 * defaults are for a row that sends none (New ▸ Java Class's kinds).
 */
data class RowInsets(
  val left: Int = 16,
  val top: Int = 0,
  val right: Int = 16,
  val bottom: Int = 0,
  val iconGap: Int = 6,
  val lineGap: Int = 0,
)

/** One row of a [PopupList]: its icon (a path in the client's icon jar) and text. */
class PopupRow(
  iconPath: String?,
  val text: String,
  /** The backend's line; null for a list the client makes itself (the welcome footer's Theme ▾). */
  internal val line: BeTreeGridLine? = null,
  /** A separator with this title above the row, e.g. "Configuration" over More Actions' Edit…. */
  val header: String? = null,
  /** The lines under [text], e.g. a project's path and its branch in the project widget's popup. */
  val details: List<RowDetail> = emptyList(),
  /** [BeRow.moreIcons]. */
  moreIcons: List<String> = emptyList(),
  /** [BeRow.deferredIcon]: the icon arrives later and replaces [iconPath] or sets [avatar]. */
  internal val deferredIcon: Long? = null,
  val insets: RowInsets = RowInsets(),
  /** [text] in bold, e.g. the bundled keymaps in the Keymap page's combo box. */
  val bold: Boolean = false,
  /** `ListPopupStep.isSelectable`: a greyed row that the pointer and the keys pass over. */
  val enabled: Boolean = true,
  /** [text] in grey unless the row is selected, e.g. a disabled breakpoint; it can be chosen. */
  val grayed: Boolean = false,
  /** In italics after [text], e.g. a breakpoint's description. */
  val comment: String? = null,
  /** [BeRow.number]: "1" in a numbered list popup, in a column of its own before [text]. */
  val number: String? = null,
  /** [BeRow.shortcut], at the row's right end. */
  val shortcut: String? = null,
  /** [BeRow.fragments]: [text] in its parts, e.g. "ShapeTest" and a grey " (first)". */
  val fragments: List<TextFragment> = emptyList(),
  /** [BeRow.location], at the row's right end. */
  val location: RowDetail? = null,
  /** A row of Alt+Enter's list: its submenu opens with ⋮, not with ▸. */
  val isIntention: Boolean = false,
  /**
   * What a choice does in a row the client adds to a backend's list popup, e.g. "Backend Status
   * Details" in the run widget's More Actions on a phone or "Go to Declaration" in a hint's menu;
   * null for the backend's own rows.
   */
  internal val onChoose: (() -> Unit)? = null,
) {
  var iconPath by mutableStateOf(iconPath)

  var moreIcons by mutableStateOf(moreIcons)

  /** The project whose avatar is the row's icon, e.g. `beta` in the project widget's popup. */
  var avatar by mutableStateOf<String?>(null)

  /** The row has a submenu ([BeListPopupLine.hasSubstep]): IntelliJ draws ▸ at its right. */
  val hasSubmenu
    get() = (line as? BeListPopupLine)?.hasSubstep == true
}

/**
 * A Lux panel the backend paints, e.g. New ▸ File's "already exists" hint, or the buttons of a
 * toolbar that is too narrow for them (`ActionToolbarImpl.showAutoPopup`).
 */
class PopupLux(val surface: LuxDialog, private val panel: LxPanel? = null) : PopupItem {
  /** The pointer in it, as `BeneluxViewControl` passes it on. On the rd thread, as [moved]. */
  internal fun event(event: LxEvent) {
    if (panel?.isBound == true) panel.events.fire(event)
  }

  /** One stroke of Escape, for a popup that closes itself. */
  internal fun escape() {
    for (type in listOf(LxKeyEventType.Pressed, LxKeyEventType.Released)) event(
      LxKeyEvent(type, ESCAPE_CODE, ESCAPE_CODE.toChar(), 1, 0),
    )
  }

  /** `BeneluxViewControl.setFocusable`: whether the panel can have the keyboard. */
  internal val canTakeFocus
    get() = panel?.focusableOnFrontend == true

  /** Its place in the window, in backend pixels: where its own tooltips and popups count from. */
  internal fun moved(x: Int, y: Int) {
    surface.x = x
    surface.y = y
    if (panel?.isBound == true) panel.position.set(LxPoint(x.toDouble(), y.toDouble()))
  }

  /** The size the backend gave the popup, e.g. 434 x 34; null: the panel has its preferred one. */
  private var givenSize: LxSize? = null

  /**
   * The backend resizes the popup (`BackendBeAbstractPopup.setSize`), as `PopupViewControl` of
   * JetBrains Client takes it: a [BeControlSizeCustom] as it is, any other as the panel's own size.
   */
  internal fun resize(size: BeControlSize) {
    givenSize =
      (size as? BeControlSizeCustom)
        ?.takeIf { it.width >= 0 && it.height >= 0 }
        ?.let { LxSize(it.width, it.height) }
    fit()
  }

  /**
   * The width the popup keeps free for the panel and the height it can have in Ideate's window, in
   * backend pixels; null until it was laid out.
   */
  private var room: LxSize? = null

  /**
   * The popup is shown where the panel fills [width], or is wider, and can be [height] high at
   * most. On the rd thread, as [moved].
   */
  internal fun giveRoom(width: Int, height: Int) {
    val given = LxSize(width, height)
    if (given == room) return
    room = given
    fit()
  }

  /**
   * Gives the panel its size: the popup is laid out around it. As `LuxFrontendPanelAdapter`, which
   * crops a window to the screen (`ScreenUtil.fitToScreen`) and tells the backend; Ideate draws
   * these popups inside its window, so that is the screen here. The backend's list then scrolls to
   * its last row, e.g. 252 x 539 in a window 480 high gets 252 x 480 (issue 865).
   */
  internal fun fit() {
    val size = givenSize ?: panel?.preferredSize?.valueOrNull ?: return
    val fitted = LuxDialogs.fitToScreen(size)
    val space = room ?: fitted
    panel?.size?.set(LxSize(maxOf(fitted.width, space.width), minOf(fitted.height, space.height)))
  }
}

class PopupTextField(val placeholder: String, internal val box: BeTextBox) : PopupItem {
  var text by mutableStateOf(box.text.value)
  var problem by mutableStateOf<String?>(null)
  var isError by mutableStateOf(false)
  var enabled by mutableStateOf(box.enabled.value)

  /** Follows the text, the check's result and `enabled` as the backend sets them. */
  internal fun bind(lifetime: Lifetime) {
    box.text.advise(lifetime) { new -> if (new != text) text = new }
    box.enabled.advise(lifetime) { enabled = it }
    box.validationResult.advise(lifetime) { result ->
      problem =
        result.resultMessage.takeIf {
          result.state != ValidationStates.validationPassed && it.isNotBlank()
        }
      isError = result.state == ValidationStates.validationError
    }
  }
}

/**
 * A popup the backend sends as a `BeControl` tree (`UIAutomationInteractionModel.activePopups`,
 * docs/lux-protocol.md section 10) rather than as Lux pixels, e.g. New ▸ File's name popup:
 * `BackendPopup(id = 1, title = "New File", items = [PopupTextField(placeholder = "Name")])`.
 */
class BackendPopup
internal constructor(
  val id: Int,
  title: String,
  val items: List<PopupItem>,
  /** `cancelOnClickOutside`: a tap or click outside cancels it. */
  val cancelOnClickOutside: Boolean,
  internal val model: BeAbstractPopup,
  /** The `BeShortcutListener`s found on the way down, by AWT keystroke text ("pressed ENTER"). */
  internal val shortcuts: Map<String, List<BeShortcutListener>>,
  /** For Alt+Enter's list only. */
  internal val previews: IntentionPreviews? = null,
) {
  var title by mutableStateOf(title)

  /**
   * [list] is what the popup is there for, as in Go To > Test's "Choose Test for Square": a click
   * on a row chooses it. Not the kinds under New > Java Class's name field, where IntelliJ's
   * `NewItemWithTemplatesPopupPanel` only selects on a click.
   */
  internal fun isChooser(list: PopupList) = list in items && items.none { it is PopupTextField }

  /** A click chose a row and closes the popup: a double click's second one chooses nothing. */
  internal var isChosen = false

  /** The panel the backend paints when the popup holds nothing else: it fills the popup's frame. */
  val onlyPanel
    get() = (items.singleOrNull() as? PopupLux)?.takeIf { title.isEmpty() }

  /**
   * The painted panel that has the keyboard while the popup has the focus, e.g. Run Inspection by
   * Name's field; null when Ideate draws a field or a list popup's rows itself.
   */
  val focusedPanel
    get() =
      if (!model.settings.isFocused) null
      else
        items.filterIsInstance<PopupLux>().firstOrNull()?.takeIf {
          it.canTakeFocus && items.none { item -> item is PopupTextField || item is PopupList }
        }

  /**
   * A row's submenu open beside it (one at a time, as `WizardPopup`'s child): the row and the
   * submenu's rows.
   */
  var submenu by mutableStateOf<Pair<PopupRow, PopupList>?>(null)

  /**
   * The backend's `minimumSize` width in dp, e.g. 310 for the run widget's More Actions; else 0.
   */
  val minimumWidth: Int
    get() = (model.minimumSize.value as? BeControlSizeCustom)?.width ?: 0

  /**
   * Where the popup's top-left corner goes, in window dp, when the backend placed it next to a Lux
   * component (`BePopupPositionDirectTransferContext`), e.g. New ▾ on the welcome panel: lux 3,
   * (17, 91), just under the New button. Null: the usual place at the top of the window.
   */
  var anchor by mutableStateOf<LxPoint?>(null)

  /**
   * The backend placed it in an editor (`BePopupPositionEditorContext` or
   * `BePopupPositionEditorAnchorContext`), e.g. Alt+Enter's list of intentions: it goes under the
   * caret line, as `PopupFactoryImpl.guessBestPopupLocation` puts it in IntelliJ.
   */
  var atCaret by mutableStateOf(false)

  /**
   * The toolbar button that opened it, in window dp, e.g. the project widget. A press there closes
   * the popup and is not a click (`StackingPopupDispatcherImpl.needStopFurtherEventProcessing`).
   */
  var button: IntRect? = null

  /** It goes over [button], as the status bar's popups do, not under it. */
  var aboveButton = false
}

/** A click on a toolbar button whose popup the backend opens, some time later. */
private class PopupClick(
  /** The button's place in the window, dp. */
  val button: IntRect,
  /** The client's own last row for the popup. */
  val clientRow: PopupRow?,
  val above: Boolean,
) {
  val time = TimeSource.Monotonic.markNow()
  var arrived = false

  /** Clicked again before the popup came: it closes as soon as it does. */
  var closes = false
}

/**
 * The backend's `BeControl` popups, as the JetBrains Client's `PopupViewControl` handles them:
 * shown once `loaded` fires; Enter fires the matching shortcut listeners, or with `closeOnEnter`
 * accepts (`accept` and result OK); Escape and a click outside set result CANCEL; the backend
 * setting result CLOSE, or removing the entry, closes it. Typing sets the text box's `text`.
 *
 * Touched on the rd scheduler thread; [ClientSession] queues the UI's calls there.
 */
internal class BackendPopups(
  private val lifetime: Lifetime,
  private val protocol: IProtocol,
  private val log: (String) -> Unit,
  /** A backend icon's path in the client's icon jar, e.g. `expui/nodes/class.svg`. */
  private val iconPath: (IconModel) -> String?,
  /** A popup is shown with content Ideate can't draw, e.g. a toolbar. */
  private val onUnknownContent: (BackendPopup) -> Unit = {},
  /** The file in whose editor tab a popup placed there goes; null outside the tabs. */
  private val editorPath: (BePopupPositionEditorContext) -> String? = { null },
  private val activeDock: () -> Int? = { null },
  /** Whether the focus is in an editor tab: a popup for "the focused view" goes to its caret. */
  private val isInEditor: () -> Boolean = { true },
  private val registerActions: (List<ActionRegistrationModel>) -> Unit = {},
  /** Whether an action with this id was sent and has no answer yet. */
  private val isActionRunning: (String) -> Boolean = { false },
  /** The previews of the list of intentions with this lifetime; null: it isn't in an editor tab. */
  private val previewsOf: (Lifetime) -> IntentionPreviews? = { null },
  /** Runs an action on the rd thread after so many milliseconds. */
  private val later: (Long, () -> Unit) -> Unit = { _, action -> action() },
  private val publishBalloons: (List<BackendBalloon>) -> Unit = {},
  private val publishHints: (List<BackendHint>) -> Unit = {},
  /** Asks for the items of a hint's toolbar: its group, in a place. */
  private val loadToolbar:
    (groupId: String, place: String, loaded: (List<MenuEntry>) -> Unit) -> Unit =
    { _, _, _ ->
    },
  private val publish: (List<BackendPopup>) -> Unit,
) {
  private val shown = linkedMapOf<Int, BackendPopup>()

  private val balloons = linkedMapOf<Int, BackendBalloon>()

  private val hints = linkedMapOf<Int, BackendHint>()

  /** The last click on each button with a popup of the backend's, by [clickedPopupButton]'s id. */
  private val popupClicks = mutableMapOf<String, PopupClick>()

  /**
   * A click on button [id] ([MORE_RUN_ACTIONS], [NEW_ELEMENT], [ProjectWidget.ACTION] or a status
   * bar widget's id) at [button] (window dp), which opens a popup; it ends with [clientRow]. False
   * when it must not go to the backend: the popup of the click before is still on its way, and this
   * click closes it, as it does when the popup is there (issue 544).
   */
  fun clickedPopupButton(
    id: String,
    button: IntRect,
    clientRow: PopupRow? = null,
    /** The popup goes over the button, not under it (the status bar). */
    above: Boolean = false,
    /** False for a button that may open no popup: then each click goes to the backend. */
    alwaysOpens: Boolean = true,
  ): Boolean {
    val before = popupClicks[id]
    // shortcut: a popup that never comes blocks its button this long; drop the click when the
    // backend's answer has failed, if that ever shows.
    val onItsWay =
      before != null &&
        alwaysOpens &&
        !before.arrived &&
        before.time.elapsedNow() < POPUP_ARRIVES_WITHIN
    if (!onItsWay) popupClicks[id] = PopupClick(button, clientRow, above)
    else {
      before.closes = !before.closes
      log("Backend popup of $id on its way: a second click, closes = ${before.closes}")
    }
    return !onItsWay
  }

  private var editorPopupRow: Pair<PopupRow, TimeMark>? = null

  /**
   * The next list popup the backend opens in the editor starts with [row], the client's own, and a
   * line under it (a hint's menu); null: with its own rows only.
   *
   * shortcut: a popup asked for otherwise within [POPUP_ARRIVES_WITHIN] of a menu that never came
   * gets the row; tell the popups apart if that ever shows.
   */
  fun nextEditorPopupStartsWith(row: PopupRow?) {
    editorPopupRow = row?.let { it to TimeSource.Monotonic.markNow() }
  }

  private fun takeEditorPopupRow(position: BePopupPositionContext?): PopupRow? {
    if (position !is BePopupPositionEditorContext) return null
    return editorPopupRow
      ?.also { editorPopupRow = null }
      ?.takeIf { (_, asked) -> asked.elapsedNow() < POPUP_ARRIVES_WITHIN }
      ?.first
  }

  /**
   * The click that opened a popup with [position], or null: More Actions' and New's popup come with
   * a point, a status bar widget's with the widget's id as the owner, the project widget's with a
   * number as the owner.
   */
  private fun clickOf(position: BePopupPositionContext?): PopupClick? =
    when (position) {
      is BePopupPositionScreenPointContext ->
        listOfNotNull(popupClicks[MORE_RUN_ACTIONS], popupClicks[NEW_ELEMENT])
          .filter { !it.arrived }
          .minByOrNull { it.time.elapsedNow() }
      is BePopupPositionComponentContext -> {
        val owner = position.point.ownerID.let { (it as? UIElementId)?.id ?: it.toString() }
        popupClicks[owner] ?: popupClicks[ProjectWidget.ACTION]
      }
      else -> null
    }?.takeIf { !it.arrived }

  /** Shows [popup], or closes it when its button was clicked again before it came. */
  private fun show(popup: BackendPopup, click: PopupClick?) {
    shown[popup.id] = popup
    if (click != null) {
      popup.button = click.button
      popup.aboveButton = click.above
    }
    click?.arrived = true
    if (click?.closes == true) cancel(popup)
    if (popup.id in shown) publish(shown.values.toList())
  }

  /**
   * The icons the backend has computed for its `DeferredIconModel`s, by id, e.g. 63 → the avatar of
   * `beta`. Kept because an icon can be ready before its popup is shown.
   */
  private val readyIcons = mutableMapOf<Long, IconModel>()

  private val waitingForIcon = mutableMapOf<Long, MutableList<(IconModel) -> Unit>>()

  /** Runs [use] with the icon of `DeferredIconModel` [id], now or when the backend sends it. */
  fun whenIconReady(id: Long, use: (IconModel) -> Unit) {
    readyIcons[id]?.let(use) ?: waitingForIcon.getOrPut(id) { mutableListOf() }.add(use)
  }

  /**
   * A row of a list, with its deferred icon if that is ready already. [lineAbove]: a separator over
   * it also without a title.
   */
  private fun row(
    line: BeTreeGridLine,
    lineAbove: Boolean = false,
    isIntention: Boolean = false,
  ): PopupRow {
    val row = BeRow.of(line, isIntention, iconPath)
    return PopupRow(
        row.icon,
        row.text,
        line,
        row.header ?: "".takeIf { lineAbove },
        row.details,
        row.moreIcons,
        row.deferredIcon,
        row.insets,
        number = row.number,
        shortcut = row.shortcut,
        fragments = row.fragments,
        location = row.location,
        isIntention = isIntention,
      )
      .also {
        it.avatar = row.avatar
        readyIcons[row.deferredIcon]?.let { icon -> showIcon(it, icon) }
      }
  }

  /** [icon] is [row]'s real icon: a project's avatar, or an icon of the client's icon jar. */
  private fun showIcon(row: PopupRow, icon: IconModel) {
    val project = avatarProject(icon)
    if (project != null) row.avatar = project
    else {
      val icons = rowIcons(icon, iconPath)
      row.iconPath = icons.firstOrNull()
      row.moreIcons = icons.drop(1)
    }
  }

  fun bind() {
    // As JetBrains Client: a DeferredIconModel shows its base icon (for a project row an empty
    // 20×20) until the backend sends the real one here.
    protocol.shellModel.deferredIconReady.adviseOn(lifetime, protocol.scheduler) { ready ->
      val icon = ready.icon ?: return@adviseOn
      readyIcons[ready.id] = icon
      waitingForIcon.remove(ready.id)?.forEach { it(icon) }
      shown.values
        .flatMap { it.items }
        .filterIsInstance<PopupList>()
        .flatMap { it.rows }
        .filter { it.deferredIcon == ready.id }
        .forEach { showIcon(it, icon) }
    }
    protocol.shellModel.deferredIconsReclaimed.adviseOn(lifetime, protocol.scheduler) { ids ->
      ids.forEach(readyIcons::remove)
    }
    protocol.uIAutomationInteractionModel.activePopups.view(lifetime) { popupLifetime, id, model ->
      val wizard = model.content as? WizardPopupContent
      val listStep = wizard?.step ?: (model.content as? ActionPopupContent)?.step
      if (listStep != null) {
        model.loaded.advise(popupLifetime) { showList(popupLifetime, id, model, wizard, listStep) }
        model.result.advise(popupLifetime) { result ->
          if (result == DialogResult.CLOSE) closed(id)
        }
        popupLifetime.onTermination { close(id) }
        return@view
      }
      val content = (model.content as? DefaultPopupContent)?.content
      if (content == null) {
        log("Backend popup $id: ${model.content::class.simpleName} not shown")
        return@view
      }
      // Read the tree once it's loaded: New ▸ File's Enter listener is added between the popup
      // appearing in activePopups and `loaded`.
      model.loaded.advise(popupLifetime) {
        if (id in shown) return@advise
        val items = mutableListOf<PopupItem>()
        val shortcuts = mutableMapOf<String, MutableList<BeShortcutListener>>()
        val unknown = mutableListOf<String>()
        flatten(content, items, shortcuts, unknown, popupLifetime)
        items.filterIsInstance<PopupCode>().forEach { it.contextId = content.dataId.valueOrNull }
        if (unknown.isNotEmpty())
          log("Backend popup $id: not shown inside: ${unknown.joinToString()}")
        val popup =
          BackendPopup(
            id,
            model.title?.text?.value.orEmpty(),
            items,
            model.settings.cancelOnClickOutside,
            model,
            shortcuts,
          )
        model.title?.text?.advise(popupLifetime) { popup.title = it }
        popup.focusedPanel?.surface?.focusable = true
        popup.onlyPanel?.let { panel -> model.resize.advise(popupLifetime, panel::resize) }
        place(popup)
        log("Backend popup '${popup.title}'")
        // Which items the popup carries, in order: whether its text is drawn by Ideate (a label or
        // a field) or painted by the backend (Lux), the row 197 question.
        log(
          "Backend popup ${popup.id} items: " +
            popup.items.joinToString(prefix = "[", postfix = "]") {
              it::class.simpleName.orEmpty()
            },
        )
        show(popup, clickOf(model.context.valueOrNull))
        if (unknown.isNotEmpty()) onUnknownContent(popup)
      }
      model.result.advise(popupLifetime) { result -> if (result == DialogResult.CLOSE) closed(id) }
      popupLifetime.onTermination { close(id) }
    }
    protocol.uIAutomationInteractionModel.beBalloons.view(lifetime, ::showBalloon)
    // The client sets it; without it the backend drops its hints. A second project on the same
    // connection finds the first one's.
    val hintCollection = protocol.uIAutomationInteractionModel.hintCollection
    val collection = hintCollection.valueOrNull ?: BeHintCollection().also(hintCollection::set)
    collection.hints.view(lifetime, ::showHint)
    collection.hideAllHints.advise(lifetime) { hints.values.toList().forEach(::hideHint) }
    collection.hideHints.advise(lifetime) { options ->
      hideHints(options.hideOnlyOne, *options.hideMask.toTypedArray())
    }
  }

  /** `LocalHintManager.showEditorHint`, `showHint`. */
  private fun showHint(hintLifetime: Lifetime, id: Int, model: BeHint) {
    hideHints(onlyOne = false, BeHintDisplayFlags.HideByOtherHint)
    val items = mutableListOf<PopupItem>()
    val unknown = mutableListOf<String>()
    flatten(model.content, items, mutableMapOf(), unknown, hintLifetime, inHint = true)
    // shortcut: one for another line of the text stands at the caret; place it there when an
    // action needs it.
    val context = model.context.valueOrNull
    val gutter = context as? BePopupPositionEditorGutterContext
    val path = (context as? BePopupPositionEditorContext)?.let(editorPath)
    val anchor = if (path == null) anchorOf(context) else null
    log(
      "Backend hint $id at ${context?.let { it::class.simpleName }}, " +
        "known = ${path != null || anchor != null}, flags ${model.settings.displayFlags}, " +
        "items ${items.map { it::class.simpleName }}, not shown $unknown",
    )
    // shortcut: none in an editor outside the tabs (console, diff) or at an unknown place; it may
    // also belong to another project's window.
    if (items.isEmpty() || path == null && anchor == null) return
    val hint =
      BackendHint(
        id,
        items,
        path,
        gutter?.line,
        gutter?.horizontalOffset ?: 0,
        anchor,
        activeDock(),
        model,
      )
    hints[id] = hint
    publishHints(hints.values.toList())
    model.onHidden.advise(hintLifetime) { hideHint(hint) }
    hintLifetime.onTermination { removeHint(id) }
  }

  private fun removeHint(id: Int) {
    if (hints.remove(id) != null) publishHints(hints.values.toList())
  }

  /** `HintManagerImpl.hideHints`. */
  private fun hideHints(onlyOne: Boolean, vararg reasons: BeHintDisplayFlags) {
    val going = hints.values.filter { it.goesWith(*reasons) }
    (if (onlyOne) going.take(1) else going).forEach(::hideHint)
  }

  /** The hint closed here: the backend hears of it, and its entry goes. */
  fun hideHint(hint: BackendHint) {
    if (hints[hint.id] !== hint) return
    removeHint(hint.id)
    hint.model.onHidden.fire(Unit)
    protocol.uIAutomationInteractionModel.hintCollection.valueOrNull?.hints?.remove(hint.id)
  }

  /** The backend sets the balloon's place before it sends it. */
  private fun showBalloon(balloonLifetime: Lifetime, id: Int, model: BeBalloon) {
    val items = mutableListOf<PopupItem>()
    val unknown = mutableListOf<String>()
    flatten(model.content, items, mutableMapOf(), unknown, balloonLifetime)
    val context = model.context.valueOrNull
    // shortcut: at the caret also when the backend names another line; place it there when an
    // action needs it.
    val path = (context as? BePopupPositionEditorContext)?.let(editorPath)
    val anchor = if (path == null) anchorOf(context) else null
    log(
      "Backend balloon $id at ${context?.let { it::class.simpleName }}, " +
        "known = ${path != null || anchor != null}, items ${items.map { it::class.simpleName }}, " +
        "not shown $unknown",
    )
    balloons[id] = BackendBalloon(id, items, path, anchor, activeDock(), model)
    publishBalloons(balloons.values.toList())
    balloonLifetime.onTermination { removeBalloon(id) }
  }

  private fun removeBalloon(id: Int) {
    if (balloons.remove(id) != null) publishBalloons(balloons.values.toList())
  }

  /** The balloon closed here: the backend then takes it back. */
  fun hideBalloon(balloon: BackendBalloon) {
    if (balloons[balloon.id] !== balloon) return
    removeBalloon(balloon.id)
    balloon.model.hideWithResult.fire(false)
  }

  private fun flatten(
    control: BeControl,
    items: MutableList<PopupItem>,
    shortcuts: MutableMap<String, MutableList<BeShortcutListener>>,
    unknown: MutableList<String>,
    popupLifetime: Lifetime,
    /** shortcut: a piece of an editor and a toolbar show only in a hint; when a popup has one. */
    inHint: Boolean = false,
  ) {
    if (!inHint && control is BeContextActionBehavior && holdsEditor(control)) {
      items += codeOf(control, popupLifetime)
      return
    }
    when (control) {
      is BeTextBox -> {
        items += PopupTextField(control.placeholder.value, control).also { it.bind(popupLifetime) }
      }
      is BeLabel ->
        items +=
          PopupLabel(control.text.value).also { label ->
            control.text.advise(popupLifetime) { label.text = it }
          }
      is BeHintLabel ->
        items +=
          PopupHintLabel(control.text, control.backgroundColor, control.icon.value?.let(iconPath))
      is BeHtmlViewer ->
        items +=
          PopupHtml(control).also { page ->
            control.text.advise(popupLifetime) { page.html = it.orEmpty() }
          }
      is BeSpacer -> Unit
      is BeEditorFragment -> {
        val editor = control.editor as? BeEditorImpl
        if (!inHint || editor == null)
          unknown += "BeEditorFragment of ${control.editor::class.simpleName}"
        else
          items +=
            PopupFragment(embeddedEditorKey(editor.editorId), control.startLine, control.endLine)
      }
      is BeIdeToolbar ->
        if (inHint) items += PopupToolbar().also { loadToolbar(control, it) }
        else unknown += "BeIdeToolbar"
      is BeTreeGrid -> {
        val children = control.fakeRoot.children
        val list = PopupList(children.toList().map(::row))
        // By the line, not its number: the backend may send the rows again.
        fun follow(line: BeTreeGridLine) {
          line.isSelected.advise(popupLifetime) { selected ->
            val index = list.rows.indexOfFirst { it.line === line }
            if (index < 0) return@advise
            if (selected) list.selected = index else if (list.selected == index) list.selected = -1
          }
        }
        children.toList().forEach(::follow)
        followRows(popupLifetime, children) {
          val lines = children.toList()
          list.replaceRows(lines.map(::row))
          lines.forEach(::follow)
        }
        items += list
      }
      // New ▸ Java Class: the name field above the list of kinds (Class, Interface, …).
      is BeGrid ->
        control.items.valueOrNull.orEmpty().forEach { element ->
          flatten(element.content, items, shortcuts, unknown, popupLifetime, inHint)
        }
      // A Lux panel inside the popup, e.g. New ▸ File's "already exists" hint. As JetBrains
      // Client's
      // BeneluxViewControl: show it, give it the size it asks for, and paint what it draws.
      is BeneluxView -> {
        val panel = protocol.luxModel.components[control.luxId] as? LxPanel
        if (panel == null) {
          unknown += "BeneluxView ${control.luxId} (no LxPanel)"
        } else {
          val surface = LuxDialog(control.luxId, false, true, true, "", 0, 0)
          surface.focusable = false // a hint or tooltip leaves the keyboard where it is
          // The popup is laid out around the panel, so it gets the size it asks for (with either
          // layout source; the client does the same).
          val item = PopupLux(surface, panel)
          panel.preferredSize.advise(popupLifetime) { item.fit() }
          panel.size.advise(popupLifetime) { size ->
            surface.width = size.width
            surface.height = size.height
          }
          panel.inputLocation.advise(popupLifetime) { surface.caret = it }
          panel.cursor.advise(popupLifetime) { surface.cursor = it }
          panel.graphics.drawOperations.advise(popupLifetime) { operations ->
            surface.paint(operations)
          }
          // Like a Lux window (LuxDialogs): drawn only once it has a screen and a place on it.
          if (panel.graphicsConfiguration.valueOrNull == null)
            panel.graphicsConfiguration.set(LuxDialogs.CONFIGURATION)
          if (panel.position.valueOrNull == null) panel.position.set(LxPoint(0.0, 0.0))
          panel.visible.set(true)
          items += item
        }
      }
      is BeBehaviorControl -> {
        control.behavior.filterIsInstance<BeShortcutListener>().forEach { listener ->
          listener.shortcuts.forEach { shortcuts.getOrPut(it) { mutableListOf() } += listener }
        }
        flatten(control.content, items, shortcuts, unknown, popupLifetime, inHint)
      }
      // BeStyleControl (margins, colors) and other wrappers: their content is what shows.
      is BeControlContainer ->
        flatten(control.content, items, shortcuts, unknown, popupLifetime, inHint)
      else -> unknown += control::class.simpleName.orEmpty()
    }
  }

  private fun holdsEditor(control: BeControl): Boolean =
    when (control) {
      is BeEditorImpl -> true
      is BeDynamicControlContainer -> control.content.valueOrNull?.let(::holdsEditor) == true
      is BeGrid -> control.items.valueOrNull.orEmpty().any { holdsEditor(it.content) }
      is BeBehaviorControl -> holdsEditor(control.content)
      is BeControlContainer -> holdsEditor(control.content)
      else -> false
    }

  private fun codeOf(control: BeContextActionBehavior, popupLifetime: Lifetime): PopupCode {
    val code = PopupCode()
    val actions = control.actions.toList()
    registerActions(actions.map { it.action })
    code.actions = actions.flatMap { action ->
      val id = (action.action as? ActionModelWithId)?.actionId ?: return@flatMap emptyList()
      action.shortcut?.shortcuts.orEmpty().mapNotNull { text ->
        KeyStrokeText.parse(text)?.let { it to id }
      }
    }
    follow(control.content, code, popupLifetime)
    return code
  }

  /** Fills [code] from [control], and again whenever the backend sets another part of it. */
  private fun follow(control: BeControl, code: PopupCode, partLifetime: Lifetime) {
    when (control) {
      is BeEditorImpl -> code.editorKey = embeddedEditorKey(control.editorId)
      is BeComboBox -> followResults(control, code, partLifetime)
      is BeDynamicControlContainer ->
        control.content.view(partLifetime) { lifetime, content -> follow(content, code, lifetime) }
      is BeGrid ->
        control.items.view(partLifetime) { lifetime, cells ->
          val parts = cells.map { it.content }
          if (parts.isNotEmpty() && parts.all { it is BeAbstractText }) {
            code.header = resultRow(parts)
            code.results = emptyList()
            code.combo = null
          } else parts.forEach { follow(it, code, lifetime) }
        }
      is BeBehaviorControl -> follow(control.content, code, partLifetime)
      is BeControlContainer -> follow(control.content, code, partLifetime)
      else -> Unit
    }
  }

  private fun followResults(combo: BeComboBox, code: PopupCode, partLifetime: Lifetime) {
    fun reload() {
      code.results =
        combo.values.toList().map { value ->
          // In one more container after the first choice.
          val row = generateSequence(value) { (it as? BeControlContainer)?.content }.last()
          resultRow((row as? BeGrid)?.items?.valueOrNull?.map { it.content } ?: listOf(row))
        }
      if (code.results.isNotEmpty()) code.header = null
    }
    code.combo = combo
    reload()
    followRows(partLifetime, combo.values, ::reload)
    combo.selectedIndex.advise(partLifetime) { code.selected = it ?: -1 }
  }

  /**
   * An element's name in the first of [cells] and its place in the last, as `LeftRightRenderer`
   * shows them. The insets are the ones of the combo box's list in JetBrains Client.
   */
  private fun resultRow(cells: List<BeControl>): PopupRow {
    val name = BeRow.of(cells.take(1), iconPath = iconPath)
    val place = BeRow.of(cells.drop(1).takeLast(1), iconPath = iconPath)
    return PopupRow(
        name.icon,
        name.text,
        moreIcons = name.moreIcons,
        insets = RowInsets(left = 11, right = 19, iconGap = 2),
        fragments = name.fragments,
        location = RowDetail(place.text, place.icon, iconFirst = true).takeIf { place.text != "" },
      )
      .also { row ->
        name.deferredIcon?.let { id -> whenIconReady(id) { icon -> showIcon(row, icon) } }
      }
  }

  /** Another element of [code]'s combo box: the backend then sends its text. */
  fun chooseResult(code: PopupCode, index: Int) {
    val combo = code.combo ?: return
    if (index !in combo.values.indices) return
    combo.selectedIndex.set(index)
  }

  private fun loadToolbar(control: BeIdeToolbar, toolbar: PopupToolbar) {
    val groupId = (control.group.presentation as? ActionModelWithId)?.actionId
    val place = control.place.value
    if (groupId == null || place == null) return log("A popup's toolbar without a group or place")
    loadToolbar(groupId, place) { toolbar.entries = it }
  }

  /**
   * A list popup's [step] (its rows), as JetBrains Client's `WizardPopupProvider` shows it with a
   * `DefaultLineStep`. A row with a submenu ([BeListPopupLine.hasSubstep]) replaces the rows with
   * its `nextStep` once the backend sends it.
   */
  private fun showList(
    popupLifetime: Lifetime,
    id: Int,
    model: BeAbstractPopup,
    wizard: WizardPopupContent?,
    step: StepPopupContent,
  ) {
    val click = clickOf(model.context.valueOrNull)
    val clientRow = click?.clientRow
    val firstRow = takeEditorPopupRow(model.context.valueOrNull)
    // The backend sends Alt+Enter's list before it answers the action. The rows' class isn't
    // enough: HTML's intentions have no `ModCommandAction`, so aren't BeIntentionPopupLines.
    // shortcut: a row that only opens its submenu (`AbstractEmptyIntentionAction`) gets ⋮ too,
    // until the backend's model says which rows are final.
    val isAskedByAltEnter = isActionRunning("ShowIntentionActions")
    fun rows(): List<PopupRow> {
      val lines = step.items.toList().filterIsInstance<BeListPopupLine>()
      val isIntentions = isAskedByAltEnter || lines.any { it is BeIntentionPopupLine }
      val rows =
        lines
          .mapIndexed { index, line -> row(line, firstRow != null && index == 0, isIntentions) }
          .filterNot {
            (clientRow != null || firstRow != null) && it.text == EMPTY_MENU_FILLER
          }
      return listOfNotNull(firstRow) + rows + listOfNotNull(clientRow)
    }
    val list =
      PopupList(
        rows(),
        wizard,
        listPopup = true,
        searchEnabled = step.isSearchEnabled.value,
        searchHint = model.settings.run { speedSearchEmptyText.takeIf { speedSearchAlwaysShown } },
      )
    val popup =
      BackendPopup(
        id,
        step.title.ifBlank { model.title?.text?.value.orEmpty() },
        listOf(list),
        model.settings.cancelOnClickOutside,
        model,
        emptyMap(),
        if (isAskedByAltEnter) previewsOf(popupLifetime) else null,
      )
    place(popup)
    log("Backend list popup '${popup.title}': ${list.rows.joinToString { it.text }}")
    followRows(popupLifetime, step.items) {
      list.replaceRows(rows())
      log("Backend list popup '${popup.title}' again: ${list.rows.joinToString { it.text }}")
    }
    show(popup, click)
  }

  /**
   * Runs [reload] a moment after [lines] changed. The backend clears a list and adds every row
   * again when one of them changes, e.g. when the names of `PsiElementBackgroundListCellRenderer`'s
   * "Loading…" rows are there; JetBrains Client also takes the changes together after 50 ms.
   */
  private fun followRows(
    popupLifetime: Lifetime,
    lines: IViewableList<*>,
    reload: () -> Unit,
  ) {
    var following = false
    var waiting = false
    lines.advise(popupLifetime) {
      if (!following || waiting) return@advise
      waiting = true
      later(ROWS_CHANGE_TOGETHER_MS) {
        waiting = false
        if (popupLifetime.isAlive) reload()
      }
    }
    // The rows that are there already came with the advise.
    following = true
  }

  /**
   * [popup]'s [BackendPopup.anchor], when the backend placed it at a point of a Lux component it
   * paints (see [anchorOf]).
   */
  private fun place(popup: BackendPopup) {
    val context = popup.model.context.valueOrNull
    if (context is BePopupPositionEditorContext || context is BePopupPositionEditorAnchorContext) {
      popup.atCaret = true
      return
    }
    // shortcut: asked for in a tool window it goes to the top of the window; put it under the
    // selected row, as `showInBestPositionFor`, when an action there is used often.
    if (
      context is BePopupPositionDataContextContext &&
        popup.items.any { it is PopupCode } &&
        isInEditor()
    ) {
      popup.atCaret = true
      return
    }
    anchorOf(context)?.let { popup.anchor = it }
      ?: log("Backend popup ${popup.id} placed by ${context?.let { it::class.simpleName }}")
  }

  /**
   * Where a backend popup or menu with [position] goes, in window dp, or null when Ideate can't
   * place it: a Lux component's place in the window (an `LxPanel`'s `position`, e.g. the welcome
   * panel's, set by `ProjectViews.resizePanel`) plus the point.
   */
  /**
   * Where the pointer is, in window dp (ClientScreen tracks it), as PopupViewControl.showPopup's
   * MouseInfo.getPointerInfo(): where a popup the backend placed "at the mouse" goes.
   */
  var mousePoint: LxPoint? = null

  internal fun anchorOf(position: BePopupPositionContext?): LxPoint? {
    pointAnchor(position, mousePoint)?.let {
      return it
    }
    val context = position as? BePopupPositionDirectTransferContext ?: return null
    val panel = protocol.luxModel.components[context.luxId] as? LxPanel
    val origin = panel?.position?.valueOrNull
    if (origin == null) {
      log("Backend popup placed at lux ${context.luxId}, which Ideate doesn't show")
      return null
    }
    return LxPoint((origin.x + context.x) * luxFactor, (origin.y + context.y) * luxFactor)
  }

  private fun close(id: Int) {
    if (shown.remove(id) != null) publish(shown.values.toList())
  }

  /**
   * The backend set result CLOSE: hidden, and removed from `activePopups`, as JetBrains Client's
   * `ThinClientPopupsHost.showBePopup` does. The backend runs a list popup's chosen action only
   * once the entry is gone (`BackendBeAbstractPopup`: the final runnable, on the model's removal);
   * before this, New ▸ Markdown File closed the list and created nothing.
   */
  private fun closed(id: Int) {
    close(id)
    protocol.uIAutomationInteractionModel.activePopups.remove(id)
  }

  /**
   * The user typed into [field]: the backend's text box gets it (`updateSourceTrigger` TextChanged)
   * and checks it, as `TextBoxControlJb.init` asks for on every change and when the field opens.
   * With the text it already has only the check runs, e.g. "Invalid port" for "".
   */
  fun type(field: PopupTextField, text: String) {
    if (field.box.text.value != text) field.box.text.set(text)
    field.box.revalidate.fire(ValidationTrigger.ValueChanged)
  }

  /**
   * A tap on [row]: it becomes the list's selected row, as a click selects it in IntelliJ. In a
   * chooser popup that also chooses it, the way Enter does (`PopupChooserBuilder`'s
   * `mouseReleased`), unless [onlySelect]: Shift, Ctrl or Meta was held.
   */
  fun select(list: PopupList, row: PopupRow, onlySelect: Boolean = false) {
    if (list.listPopup) return choose(list, list.wizard, row)
    list.rows.forEach { each -> if (each !== row) each.line?.isSelected?.set(false) }
    row.line?.isSelected?.set(true)
    val popup = shown.values.firstOrNull { it.isChooser(list) } ?: return
    if (onlySelect || popup.isChosen) return
    popup.isChosen = popup.model.settings.closeOnEnter
    log("Backend popup ${popup.id}: a click chose row ${list.rows.indexOf(row)}")
    enter(popup)
  }

  /**
   * The ▸ of [row] clicked: its submenu, not a choice. As JetBrains Client's
   * `DefaultLineStep.onChosen(line, finalChoice = false)`: every row is collapsed and its
   * `nextStep` cleared, this row is expanded, and the `nextStep` the backend then sends is shown.
   */
  fun expand(list: PopupList, row: PopupRow) {
    val line = row.line as? BeListPopupLine ?: return
    val popup = shown.values.firstOrNull { list in it.items } ?: return
    log("Backend list popup ${popup.id}: opened the submenu of '${row.text}'")
    list.rows.forEach { each ->
      (each.line as? BeListPopupLine)?.let {
        it.isExpanded.value = false
        it.nextStep.set(null)
      }
    }
    line.isExpanded.value = true
    showNextStep(popup, list.wizard, row, line)
  }

  /** Left or Escape in [popup]'s submenu, or a click outside it: only the submenu closes. */
  fun closeSubmenu(popup: BackendPopup) {
    val (row, _) = popup.submenu ?: return
    popup.submenu = null
    (row.line as? BeListPopupLine)?.isExpanded?.value = false
  }

  /**
   * [line]'s `nextStep` beside [row] once the backend sends it, as `ListPopupImpl.handleNextStep`
   * opens the `AsyncPopupStep` as a child popup: the first list stays. The step's rows come just
   * after the step itself (seen live: the step with no items, then three adds), so the submenu is
   * built again as each arrives, while the popup is open and the row's submenu is the one asked.
   */
  private fun showNextStep(
    popup: BackendPopup,
    wizard: WizardPopupContent?,
    row: PopupRow,
    line: BeListPopupLine,
  ) {
    line.nextStep.advise(lifetime) { next ->
      next?.items?.advise(lifetime) {
        if (shown[popup.id] == null || !line.isExpanded.value) return@advise
        val rows = next.items.toList().filterIsInstance<BeListPopupLine>().map(::row)
        // No wizard: its selectedValueChanged counts the first list's rows.
        popup.submenu = row to PopupList(rows, listPopup = true)
        log("Backend list popup ${popup.id} submenu: ${rows.joinToString { it.text }}")
      }
    }
  }

  /** A list popup's row chosen, as `DefaultLineStep.onChosen` does. */
  private fun choose(list: PopupList, wizard: WizardPopupContent?, row: PopupRow) {
    val line = row.line as? BeListPopupLine ?: return
    val popup =
      shown.values.firstOrNull { list in it.items || it.submenu?.second === list } ?: return
    // The backend counts its own rows only.
    wizard?.selectedValueChanged?.fire(list.rows.filter { it.line != null }.indexOf(row))
    // A click on a row or Enter is a final choice even when the row has a submenu
    // (`ListPopupImpl.handleFinalChoices`: only the row's arrow opens it), e.g. Alt+Enter's
    // "Initialize variable 'gre'", whose submenu holds its options. As JetBrains Client's
    // DefaultLineStep, the signal is the choice; the backend then closes the popup (result CLOSE,
    // see
    // [closed]) and runs the action once the entry is removed. A row that is only a submenu (an
    // action group) answers with its next step instead, shown in place of the rows.
    log("Backend list popup ${popup.id}: chose '${row.text}'")
    if (line.hasSubstep) {
      line.isExpanded.value = true
      showNextStep(popup, wizard, row, line)
    }
    line.signal.fire(Unit)
  }

  /** A key the backend listens for, by AWT keystroke text (`pressed UP`): its listeners fire. */
  fun key(popup: BackendPopup, keystroke: String) {
    popup.shortcuts[keystroke].orEmpty().forEach { it.reaction.fire(BeEmptyData()) }
  }

  /** Enter: the shortcut listeners for it, or, with `closeOnEnter`, accept. */
  fun enter(popup: BackendPopup) {
    val listeners = popup.shortcuts["pressed ENTER"].orEmpty()
    when {
      listeners.isNotEmpty() -> listeners.forEach { it.reaction.fire(BeEmptyData()) }
      popup.model.settings.closeOnEnter -> {
        popup.model.accept.fire(Unit)
        popup.model.result.set(DialogResult.OK)
      }
      else -> popup.model.accept.fire(Unit)
    }
  }

  /**
   * Escape, Back or a click outside: cancelled, then closed, as `PopupProvider`'s cancel callback
   * does. The popups opened after it (New ▸ File's error hint) go with it.
   *
   * [byKey] is Escape or Back. A popup without `cancelKeyEnabled` stays then: its painted panel
   * gets the Escape and closes it itself (`RunAnythingPopupUI`).
   */
  fun cancel(popup: BackendPopup, byKey: Boolean = false) {
    shown.values
      .toList()
      .dropWhile { it !== popup }
      .asReversed()
      .forEach { each ->
        log("Backend popup ${each.id} cancelled")
        if (!byKey || each.model.settings.cancelKeyEnabled) {
          each.model.result.set(DialogResult.CANCEL)
          each.model.result.set(DialogResult.CLOSE)
        } else if (each === popup) each.focusedPanel?.escape()
      }
  }
}

/** AWT's `VK_ESCAPE`, also the character of the key. */
private const val ESCAPE_CODE = 27

/** How long a list's changes are collected before its rows are shown again. */
private const val ROWS_CHANGE_TOGETHER_MS = 50L

/** A backend popup that takes longer is not waited for: the next click asks for a new one. */
private val POPUP_ARRIVES_WITHIN = 10.seconds

/**
 * IntelliJ's `Utils.EMPTY_MENU_FILLER`, the one row of an empty menu.
 *
 * shortcut: the English text (`empty.menu.filler`); a backend with a language pack keeps its row.
 */
private const val EMPTY_MENU_FILLER = "Nothing here"

/** The project an [AvatarIconModel] is the avatar of, e.g. `beta`; null for any other icon. */
internal fun avatarProject(icon: IconModel?): String? =
  ((icon as? AvatarIconModel)?.presentation as? FullProjectAvatarIconPresentationModel)?.name

/** [icon]'s pictures side by side: those of a `RowIcon`, e.g. a class and its visibility. */
private fun rowIcons(icon: IconModel, iconPath: (IconModel) -> String?): List<String> =
  if (icon is RowIconModel) icon.subNodes.mapNotNull(iconPath) else listOfNotNull(iconPath(icon))

/**
 * The icon and text of a [BeTreeGridLine], e.g. a New ▸ Java Class kind (BeStyleControl → BeGrid
 * [BeIcon, BeLabel]) or a Packages pane row (BeGrid [BeIcon, BeRichText], the rich text in parts
 * such as `src` and a grey ` smoke`). A row without text is the placeholder IntelliJ puts under a
 * node until its children load (a BeSpacer).
 */
internal class BeRow(
  val icon: String?,
  val fragments: List<TextFragment>,
  val header: String? = null,
  /**
   * A [BeGridLayoutPanel]'s text cells after the first, one line each with the cell's own icon,
   * e.g. a project's path, then its branch with the branch icon.
   */
  val details: List<RowDetail> = emptyList(),
  /** The id of the row's [DeferredIconModel]: `ShellModel.deferredIconReady` brings the icon. */
  val deferredIcon: Long? = null,
  /**
   * The project whose avatar is the row's icon, when the backend sends the `AvatarIconModel` with
   * the row instead of deferring it (seen 2026-11-24 for the popup opened from the second project).
   */
  val avatar: String? = null,
  val insets: RowInsets = RowInsets(),
  /**
   * The number (or letter) that chooses the row in a numbered list popup, e.g. "1" before "Live
   * Template": `PopupListElementRenderer`'s `myMnemonicLabel`, which the backend sends as a text of
   * its own in [MNEMONIC_COLOR].
   */
  val number: String? = null,
  /**
   * The keys of the row's action, e.g. " ⇧⌘N" of New Scratch File: `myShortcutLabel` of
   * `PopupListElementRenderer`, whose spaces are its distance from the text.
   */
  val shortcut: String? = null,
  /**
   * The right-aligned text behind the row's text and its icon, e.g. the module of a test in Go to
   * Test's list: `TargetPresentation.locationText`, as `GotoTargetRendererNew` lays it out.
   */
  val location: RowDetail? = null,
  /** The pictures beside [icon] when it is a `RowIcon`, e.g. the green lock of a public class. */
  val moreIcons: List<String> = emptyList(),
) {
  val text
    get() = fragments.joinToString("") { it.text }

  companion object {
    /** `JBUI.CurrentTheme.Popup.mnemonicForeground()`'s key. */
    private const val MNEMONIC_COLOR = "Popup.mnemonicForeground"

    /**
     * [isIntention]: a row of Alt+Enter's list, which JetBrains Client draws without its insets.
     */
    fun of(
      line: BeTreeGridLine,
      isIntention: Boolean = false,
      iconPath: (IconModel) -> String?,
    ) = of(line.columnElements, isIntention, iconPath)

    fun of(
      cells: List<BeControl>,
      isIntention: Boolean = false,
      iconPath: (IconModel) -> String?,
    ): BeRow {
      var icon: String? = null
      var moreIcons = emptyList<String>()
      var header: String? = null
      val details = mutableListOf<RowDetail>()
      var margin: BeMargin? = null
      var iconGap: Int? = null
      var lineGap = 0
      var deferredIcon: Long? = null
      var avatar: String? = null
      var number: String? = null
      var shortcut: String? = null
      var shortcutMargin: BeMargin? = null
      var location: RowDetail? = null
      val fragments = mutableListOf<TextFragment>()
      fun special(model: IconModel?) {
        if (icon == null && model != null) {
          val icons = rowIcons(model, iconPath)
          icon = icons.firstOrNull()
          moreIcons = icons.drop(1)
        }
        if (model is DeferredIconModel) deferredIcon = model.id
        avatarProject(model)?.let { avatar = it }
      }
      /** The texts and the icon of a cell that isn't part of the row's own text and icon. */
      fun apart(cell: BeControl, look: (BeControl) -> Unit): Pair<List<TextFragment>, String?> {
        val rowIcon = Triple(icon, deferredIcon, avatar)
        val rowMoreIcons = moreIcons
        val count = fragments.size
        icon = null
        look(cell)
        val added = fragments.subList(count, fragments.size)
        val found = added.toList() to icon
        added.clear()
        icon = rowIcon.first
        moreIcons = rowMoreIcons
        deferredIcon = rowIcon.second
        avatar = rowIcon.third
        return found
      }
      fun look(each: BeControl) {
        when (each) {
          is BeHeader -> header = each.text.value
          // Before the text: the first margin is the row's (New Project…: 16, 0, 8, 0), the next
          // one is around the icon, whose right side is the gap to the text (4).
          is BeStyleControl -> {
            // A heading's own margin is not the row's, e.g. 0, 3, 0, 3 around Choose Target's
            // "Tests".
            val styled =
              (each.margin.value as? BeMarginModifier)?.margin.takeIf { each.content !is BeHeader }
            if (styled != null && fragments.none { it.text.isNotEmpty() }) {
              if (margin == null) margin = styled
              else if (iconGap == null) iconGap = styled.right.multiplier
            } else if (styled != null && margin != null) {
              // Behind the text of an action's row: its keys, or a BeSpacer without them.
              shortcutMargin = styled
              (each.content as? BeLabel)?.let {
                shortcut = it.text.value
                return
              }
            }
            look(each.content)
          }
          is BeIcon -> {
            special(each.icon.valueOrNull)
          }
          // JetBrains Client's PopupLineStep.getIconFor takes the first BeAbstractText (label or
          // rich text) with an icon, e.g. More Actions' "Debug 'Forever'" label carries the debug
          // icon.
          is BeLabel -> {
            special(each.icon.value)
            // shortcut: an HTML name's text only, no bold or code; carry the styles when a name has
            // any.
            fragments += TextFragment(swingText(each.text.value).text, 0, null)
          }
          is BeRichText -> {
            // Gradle's rows carry the icon on the text, e.g. `icons/expui/gradle.svg` on
            // "gradle-smoke" and `expui/build/taskGroup.svg` on "Tasks".
            special(each.icon.value)
            each.text.valueOrNull?.parts.orEmpty().forEach { part ->
              if ((part.foregroundColor as? NamedColor)?.name == MNEMONIC_COLOR) {
                number = part.text
                return@forEach
              }
              fragments +=
                TextFragment(
                  part.text,
                  when (part.fontStyle) {
                    FontStyle.Bold -> 1
                    FontStyle.Italic -> 2
                    else -> 0
                  },
                  // E.g. a NamedColor for the grey path after a Project Files root.
                  resolveLuxColor(part.foregroundColor)?.toArgb()?.toLong()?.and(0xFFFFFFFFL),
                )
            }
          }
          is BeGrid ->
            each.items.valueOrNull.orEmpty().forEach { cell ->
              val atRight =
                cell.alignment == BeAlignment.Right && fragments.any { it.text.isNotEmpty() }
              val before = location
              if (before == null && !atRight) return@forEach look(cell.content)
              val (texts, cellIcon) = apart(cell.content, ::look)
              val text = before?.text.orEmpty() + texts.joinToString("") { it.text }
              if (text.isNotEmpty()) location = RowDetail(text, before?.iconPath ?: cellIcon)
            }
          // A row of the project widget's popup, as ProjectToolbarWidgetAction's renderer lays it
          // out: cells [avatar, "commons", "~/work/commons", branch icon + "main"]. Each text cell
          // after the name is a line of its own under it, and its icon is that line's, not the
          // row's (the branch icon is not the project's icon).
          // ponytail: lines by cell order; read `grids` (each grid's x and y) when a row lays its
          // cells out another way.
          is BeGridLayoutPanel ->
            each.items.valueOrNull.orEmpty().forEach { cell ->
              if (fragments.none { it.text.isNotEmpty() }) {
                look(cell.content)
                // The avatar's cell has the gap to the name on its right (8), and JetBrains Client
                // draws the name as a SimpleColoredComponent, 2 further in; the name's cell has the
                // gap above and below each line (2).
                val gaps = cell.gridConstraints.gaps
                if (fragments.none { it.text.isNotEmpty() }) iconGap = gaps.right.multiplier + 2
                else lineGap = gaps.top.multiplier
                return@forEach
              }
              val (texts, cellIcon) = apart(cell.content, ::look)
              if (texts.isNotEmpty())
                details += RowDetail(texts.joinToString("") { it.text }, cellIcon)
            }
          is BeControlContainer -> look(each.content)
          else -> Unit
        }
      }
      cells.forEach(::look)
      val sent =
        RowInsets().let { default ->
          RowInsets(
            margin?.left?.multiplier ?: default.left,
            margin?.top?.multiplier ?: default.top,
            margin?.right?.multiplier ?: default.right,
            margin?.bottom?.multiplier ?: default.bottom,
            iconGap ?: default.iconGap,
            lineGap,
          )
        }
      val shortcutRight = shortcutMargin?.right?.multiplier
      // JetBrains Client draws icon, text and keys as a SimpleColoredComponent each, with insets of
      // its own: the icon 2 further in, the text 9 further from it, 3 behind the keys. A numbered
      // list has its own measures (Look.numberStart).
      val insets =
        if (shortcutRight == null || number != null || isIntention) sent
        else
          sent.copy(
            left = sent.left + 2,
            right = sent.right + shortcutRight + 3,
            iconGap = sent.iconGap + 9,
          )
      return BeRow(
        icon,
        fragments,
        header,
        details,
        deferredIcon,
        avatar,
        insets,
        number,
        shortcut,
        location,
        moreIcons,
      )
    }
  }
}

/**
 * Where a popup placed by a point goes, in window dp, or null for another kind of context. A popup
 * the client asked for with a click: the backend answers with the point of that click (the run
 * widget's More Actions, `BePopupPositionScreenPointContext`), in the coordinates the click was
 * sent in. "At the mouse" (`BePopupPositionMousePositionContext`, a two-target gutter icon's Choose
 * Implementation list): where the pointer is, [mousePoint], as PopupViewControl.showPopup's
 * MouseInfo.getPointerInfo().
 */
internal fun pointAnchor(position: BePopupPositionContext?, mousePoint: LxPoint?): LxPoint? =
  when (position) {
    is BePopupPositionScreenPointContext ->
      LxPoint(position.x.toDouble() * luxFactor, position.y.toDouble() * luxFactor)
    is BePopupPositionMousePositionContext -> mousePoint
    else -> null
  }
