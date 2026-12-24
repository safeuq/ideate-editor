package io.github.safeuq.ideate.client.session

import com.jetbrains.ide.model.uiautomation.BeAlignment
import com.jetbrains.ide.model.uiautomation.BeBackendIdeAction
import com.jetbrains.ide.model.uiautomation.BeButton
import com.jetbrains.ide.model.uiautomation.BeCommonBehavior
import com.jetbrains.ide.model.uiautomation.BeControl
import com.jetbrains.ide.model.uiautomation.BeFontSize
import com.jetbrains.ide.model.uiautomation.BeGrid
import com.jetbrains.ide.model.uiautomation.BeHeader
import com.jetbrains.ide.model.uiautomation.BeIcon
import com.jetbrains.ide.model.uiautomation.BeLabel
import com.jetbrains.ide.model.uiautomation.BeLink
import com.jetbrains.ide.model.uiautomation.BeMarginModifier
import com.jetbrains.ide.model.uiautomation.BePredefinedBehaviorButton
import com.jetbrains.ide.model.uiautomation.BeProgress
import com.jetbrains.ide.model.uiautomation.BeProgressColor
import com.jetbrains.ide.model.uiautomation.BeRichText
import com.jetbrains.ide.model.uiautomation.BeScrollablePanel
import com.jetbrains.ide.model.uiautomation.BeSizingType
import com.jetbrains.ide.model.uiautomation.BeSpacer
import com.jetbrains.ide.model.uiautomation.BeStyleControl
import com.jetbrains.ide.model.uiautomation.BeTab
import com.jetbrains.ide.model.uiautomation.BeTabbedControl
import com.jetbrains.ide.model.uiautomation.BeTextBox
import com.jetbrains.ide.model.uiautomation.BeTextControlWithLanguage
import com.jetbrains.ide.model.uiautomation.BeToolbar
import com.jetbrains.ide.model.uiautomation.BeTreeGrid
import com.jetbrains.ide.model.uiautomation.BeTreeGridLine
import com.jetbrains.ide.model.uiautomation.ControlVisibility
import com.jetbrains.ide.model.uiautomation.DefiniteProgress
import com.jetbrains.ide.model.uiautomation.GridOrientation
import com.jetbrains.rd.ide.model.AbstractColor
import com.jetbrains.rd.ide.model.ActionBaseModel
import com.jetbrains.rd.ide.model.ActionRegistrationModel
import com.jetbrains.rd.ide.model.GatewayCustomizationModel
import com.jetbrains.rd.ide.model.GatewayHostnameDisplayKind
import com.jetbrains.rd.ide.model.IconModel
import com.jetbrains.rd.ide.model.NamedColor
import com.jetbrains.rd.util.lifetime.Lifetime
import com.jetbrains.rd.util.lifetime.SequentialLifetimes

/** The connection widget's button, e.g. `expui/fileTypes/shell.svg` and `127.0.0.1`. */
data class ConnectionWidgetLook(val iconPath: String?, val name: String)

/** What the connection widget's popup shows: the [header] and the [tabs] Ideate can draw. */
data class ConnectionDetails(val header: PanelNode?, val tabs: List<PanelTab>)

/**
 * A tab. The backend fills its [content] once it is selected ([ClientSession.selectPanelTab]);
 * [index] is its place among all of the backend's tabs.
 */
data class PanelTab(
  val title: String,
  val content: PanelNode,
  val index: Int = 0,
  internal val control: BeTabbedControl? = null,
)

/** A backend panel's `BeControl` tree, reduced to what is drawn. */
sealed interface PanelNode

/** A `BeGrid`: its cells below ([vertical]) or beside each other. */
data class PanelGrid(val vertical: Boolean, val cells: List<PanelCell>) : PanelNode

/**
 * A grid's cell. [content] null: nothing to draw (a spacer, a hidden control), but the gap around
 * it stays, as in JetBrains Client's `GridViewControl`. [fill]: takes the room the others leave.
 */
data class PanelCell(val content: PanelNode?, val fill: Boolean)

/** A `BeStyleControl`'s margin, e.g. 25, 10, 25, 0 around the header's first row. */
data class PanelMargin(
  val left: Int,
  val top: Int,
  val right: Int,
  val bottom: Int,
  val content: PanelNode?,
) : PanelNode

/**
 * A label, e.g. `Total latency:`. [controlId] names the ones the client fills in or hides by itself
 * (`PopupCustomValuesKt`), e.g. `PingLabel`. [secondary]: in `Component.infoForeground`.
 */
data class PanelText(
  val controlId: String,
  val text: String,
  val iconPath: String? = null,
  val bold: Boolean = false,
  val secondary: Boolean = false,
  /** Over as many lines as it needs. */
  val wraps: Boolean = false,
  /** `JBFont.small()` (`BeFontSize.SMALLER`). */
  val small: Boolean = false,
  /** The backend's own colour, e.g. `JBColor.GRAY` for "Remote" in the Ports tab. */
  internal val color: AbstractColor? = null,
) : PanelNode

/** A text field, e.g. the maximum heap size; [ClientSession.popupType] sends what is typed. */
data class PanelTextField(val field: PopupTextField) : PanelNode

/**
 * A read-only editor, e.g. the end of the backend's log in the Output tab. It can hold the join
 * link: never log it.
 */
data class PanelReadOnlyText(val text: String) : PanelNode {
  override fun toString() = "PanelReadOnlyText(${text.length} characters)"
}

/** A button with a text, e.g. Save; [ClientSession.clickPanelButton] sends the click. */
data class PanelButton(
  val text: String,
  internal val button: BeButton,
  val enabled: Boolean = true,
) : PanelNode

/** A link, e.g. `http://localhost:8080`; [ClientSession.clickPanelLink] sends the click. */
data class PanelLink(val text: String, internal val link: BeLink) : PanelNode

/** An icon with a tooltip, e.g. a port's state. */
data class PanelIcon(val iconPath: String?, val tooltip: String) : PanelNode

/** A `BeToolbar`: its [buttons] above the [content]. */
data class PanelToolbar(val buttons: List<PanelToolbarButton>, val content: PanelNode?) : PanelNode

/**
 * A toolbar's button: [button] takes the click, e.g. Delete, or it opens the menu of the backend's
 * action group [groupId], e.g. Add ([ClientSession.panelMenu]).
 */
data class PanelToolbarButton(
  val text: String,
  val iconPath: String?,
  val enabled: Boolean,
  internal val button: BeButton? = null,
  internal val groupId: String? = null,
)

/** A `BeTreeGrid` shown as a list without a header, e.g. the forwarded ports. */
data class PanelTable(
  val columns: List<PanelColumn>,
  val rows: List<PanelTableRow>,
  val emptyText: String,
) : PanelNode

/** [fill]: shares the width the other columns leave. [right]: its cells are at the right. */
data class PanelColumn(val fill: Boolean, val right: Boolean)

/** [ClientSession.selectPanelRow] selects it. */
data class PanelTableRow(
  val cells: List<PanelNode?>,
  val selected: Boolean,
  internal val line: BeTreeGridLine,
)

/** Empty room, 24×24: the header's ⋮ button, which Ideate leaves out (deviations.md, D40). */
data object PanelButtonRoom : PanelNode

/** A progress bar, e.g. 83.5 percent in yellow. */
data class PanelMeter(val percent: Double, val color: BeProgressColor) : PanelNode

/**
 * The main toolbar's first widget and its popup, as JetBrains Client's
 * `UnattendedHostMenuLabelAction` and `PopupKt` read them from
 * `solution.gatewayCustomizationModel`: `clientBranding` for the button, `backendControlCenterUi`
 * for the popup. [hostName] is what the client calls the backend's machine
 * (`ConnectionInfoProvider.backendName`); it replaces `#GTW_CLIENT_HOSTNAME#` in the backend's
 * texts. Called on the protocol thread.
 */
internal class ConnectionWidget(
  private val hostName: String,
  private val iconPath: (IconModel) -> String?,
  private val publishLook: (ConnectionWidgetLook) -> Unit,
  private val publishDetails: (ConnectionDetails) -> Unit,
  /** Keeps the backend's made-up ids alive ([FrontendRegistrar.registerActions]). */
  private val registerActions: (List<ActionRegistrationModel>) -> Unit,
) {
  private var binding = false

  /** One for each text box, so a typed text stays when the panel is read again. */
  private val fields = mutableMapOf<BeTextBox, PopupTextField>()

  fun bind(lifetime: Lifetime, model: GatewayCustomizationModel) {
    val branding = model.clientBranding
    branding.advise(lifetime) { look ->
      fun publish() {
        // UnattendedHostMenuLabelAction.getHostname and update.
        val name =
          when (look.hostnameShowKind) {
            GatewayHostnameDisplayKind.ShowHostnameOnNavbar -> look.hostnameShort.valueOrNull
            else -> null
          }
        val text = name?.let(::withHostName) ?: look.name
        val limit = look.hostnameShortMaxLength.valueOrNull ?: Int.MAX_VALUE
        publishLook(
          ConnectionWidgetLook(
            iconPath(look.icon),
            if (text.length > limit) text.take(limit) + "…" else text,
          ),
        )
      }
      publish()
      look.hostnameShort.advise(lifetime) { publish() }
      look.hostnameShortMaxLength.advise(lifetime) { publish() }
    }

    val panel = model.backendControlCenterUi
    fun publish() {
      if (binding) return
      val tabs = panel.tabs.valueOrNull?.tabs?.toList().orEmpty()
      publishDetails(
        ConnectionDetails(
          panel.header.valueOrNull?.let { read(it) },
          tabs.mapIndexedNotNull { index, tab ->
            if (!canDraw(tab.content) && !isEmpty(tab.content)) null
            else
              read(tab.content)?.let {
                PanelTab(tab.tabName.text.value, it, index, panel.tabs.valueOrNull)
              }
          },
        ),
      )
    }
    /** Follows what [start] adds; its many first values publish once. */
    fun follow(start: () -> Unit) {
      val nested = binding
      binding = true
      start()
      binding = nested
      publish()
    }
    panel.header.advise(lifetime) { header ->
      follow { watch(lifetime, header, ::follow, ::publish) }
    }
    panel.tabs.advise(lifetime) { tabs ->
      follow {
        tabs.tabs.view(lifetime) { tabLifetime: Lifetime, tab: Pair<Int, BeTab> ->
          follow { watch(tabLifetime, tab.second.content, ::follow, ::publish) }
        }
      }
    }
  }

  private fun withHostName(text: String) = text.replace("#GTW_CLIENT_HOSTNAME#", hostName)

  private fun watch(
    lifetime: Lifetime,
    control: BeControl,
    follow: (() -> Unit) -> Unit,
    changed: () -> Unit,
  ) {
    control.visible.advise(lifetime) { changed() }
    when (control) {
      is BeGrid -> {
        val itemLifetimes = SequentialLifetimes(lifetime)
        control.items.advise(lifetime) { items ->
          val itemLifetime = itemLifetimes.next()
          follow { items.forEach { watch(itemLifetime, it.content, follow, changed) } }
        }
      }
      is BeStyleControl -> watch(lifetime, control.content, follow, changed)
      is BeScrollablePanel -> watch(lifetime, control.content, follow, changed)
      is BeTextBox -> {
        val field = PopupTextField(control.placeholder.value, control)
        fields[control] = field
        lifetime.onTermination { fields.remove(control) }
        field.bind(lifetime)
      }
      is BeTextControlWithLanguage -> control.textControl.text.advise(lifetime) { changed() }
      is BeButton -> control.enabled.advise(lifetime) { changed() }
      is BeBackendIdeAction -> registerActions(listOfNotNull(control.presentation))
      is BeIcon -> {
        control.icon.advise(lifetime) { changed() }
        control.tooltip.advise(lifetime) { changed() }
      }
      is BeToolbar -> {
        control.leftItems.view(lifetime) { itemLifetime, item ->
          follow { watch(itemLifetime, item.second, follow, changed) }
          itemLifetime.onTermination { changed() }
        }
        watch(lifetime, control.content, follow, changed)
      }
      is BeTreeGrid -> {
        control.emptyText.advise(lifetime) { changed() }
        control.fakeRoot.children.view(lifetime) { lineLifetime, item ->
          val line = item.second
          follow {
            line.isSelected.advise(lineLifetime) { changed() }
            line.columnElements.forEach { watch(lineLifetime, it, follow, changed) }
          }
          lineLifetime.onTermination { changed() }
        }
      }
      is BeHeader -> control.text.advise(lifetime) { changed() }
      is BeLabel -> {
        control.text.advise(lifetime) { changed() }
        control.icon.advise(lifetime) { changed() }
      }
      is BeRichText -> control.text.advise(lifetime) { changed() }
      is BeProgress -> {
        control.color.advise(lifetime) { changed() }
        val progressLifetimes = SequentialLifetimes(lifetime)
        control.execute.advise(lifetime) { progress ->
          val progressLifetime = progressLifetimes.next()
          (progress as? DefiniteProgress)?.fraction?.advise(progressLifetime) { changed() }
          changed()
        }
      }
      else -> Unit
    }
  }

  /** Not selected yet: the backend has sent the tab's title only. */
  private fun isEmpty(control: BeControl) =
    control is BeGrid && control.items.valueOrNull.isNullOrEmpty()

  /** Whether [read] knows every control in [control], a table's cells aside, and there is one. */
  private fun canDraw(control: BeControl): Boolean =
    when (control) {
      is BeGrid ->
        control.items.valueOrNull.orEmpty().let { items ->
          items.isNotEmpty() && items.all { canDraw(it.content) }
        }
      is BeStyleControl -> canDraw(control.content)
      is BeScrollablePanel -> canDraw(control.content)
      is BeToolbar -> canDraw(control.content)
      else ->
        control is BeLabel ||
          control is BeTreeGrid ||
          control is BeIcon ||
          control is BeLink ||
          control is BeRichText ||
          control is BeHeader ||
          control is BeProgress ||
          control is BeTextBox ||
          control is BeButton ||
          isReadOnlyText(control) ||
          control is BeSpacer
    }

  /** The kind for which `TextControlWithLanguageViewControl` makes a `MethodSignatureComponent`. */
  private fun isReadOnlyText(control: BeControl) =
    control is BeTextControlWithLanguage && control.textControl.settings.readonly.value

  private fun read(control: BeControl): PanelNode? {
    // The client decides about this one itself (PanelText.controlId).
    val visible = control.visible.valueOrNull ?: ControlVisibility.Visible
    val id = control.controlId.value
    if (visible != ControlVisibility.Visible && id != NO_CONNECTION_LABEL) return null
    return when (control) {
      is BeGrid ->
        PanelGrid(
          control.orientation == GridOrientation.Vertical,
          control.items.valueOrNull.orEmpty().map {
            PanelCell(read(it.content), it.size.unit == BeSizingType.Fill)
          },
        )
      is BeStyleControl -> {
        val margin = (control.margin.value as? BeMarginModifier)?.margin
        val content = read(control.content)
        if (margin == null) content
        else
          PanelMargin(
            margin.left.multiplier,
            margin.top.multiplier,
            margin.right.multiplier,
            margin.bottom.multiplier,
            content,
          )
      }
      is BeHeader ->
        PanelText(id, control.text.value, control.icon.value?.let(iconPath), bold = true)
      is BeLabel ->
        PanelText(
          id,
          withHostName(
            if (control.wrapText) plainText(control.text.value).trim() else control.text.value,
          ),
          control.icon.value?.let(iconPath),
          wraps = control.wrapText,
        )
      is BeRichText -> {
        val parts = control.text.valueOrNull?.parts.orEmpty()
        PanelText(
          id,
          parts.joinToString("") { it.text },
          control.icon.value?.let(iconPath),
          secondary =
            parts.any { (it.foregroundColor as? NamedColor)?.name == "Component.infoForeground" },
          small = control.settings.fontSize.valueOrNull == BeFontSize.SMALLER,
          color = parts.firstNotNullOfOrNull { it.foregroundColor }?.takeIf { it !is NamedColor },
        )
      }
      is BeProgress ->
        PanelMeter(
          (control.execute.value as? DefiniteProgress)?.fraction?.valueOrNull ?: 0.0,
          control.color.valueOrNull ?: BeProgressColor.Default,
        )
      // The panel around only sets the scroll bars, which the client's popup has itself.
      is BeScrollablePanel -> read(control.content)
      is BeTextBox -> fields[control]?.let(::PanelTextField)
      is BeTextControlWithLanguage -> PanelReadOnlyText(control.textControl.text.value)
      is BeButton -> {
        val text = textOf(control)
        if (text.isEmpty()) PanelButtonRoom else PanelButton(text, control, control.enabled.value)
      }
      is BeLink -> PanelLink(control.content, control)
      is BeIcon ->
        PanelIcon(control.icon.valueOrNull?.let(iconPath), control.tooltip.value.orEmpty())
      is BeToolbar ->
        PanelToolbar(control.leftItems.mapNotNull(::toolbarButton), read(control.content))
      is BeTreeGrid ->
        PanelTable(
          control.configuration.columnDefinitions.map {
            PanelColumn(it.size.unit == BeSizingType.Fill, it.alignment == BeAlignment.Right)
          },
          control.fakeRoot.children.map { line ->
            PanelTableRow(line.columnElements.map(::read), line.isSelected.value, line)
          },
          control.emptyText.value?.text?.parts.orEmpty().joinToString("") { it.text },
        )
      // A spacer.
      else -> null
    }
  }

  private fun textOf(button: BeButton) = (button.content as? BeLabel)?.text?.value.orEmpty()

  private fun toolbarButton(control: BeControl): PanelToolbarButton? =
    when (control) {
      is BeBackendIdeAction ->
        (control.presentation as? ActionBaseModel)?.let { action ->
          PanelToolbarButton(
            action.presentation.text.orEmpty(),
            action.presentation.icon?.icon?.let(iconPath),
            control.enabled.value,
            groupId = action.actionId,
          )
        }
      is BePredefinedBehaviorButton ->
        PanelToolbarButton(
          textOf(control),
          // AllIcons.General.Remove; the backend sends no icon for a predefined button.
          "expui/general/remove.svg"
            .takeIf {
              control.predefinedBehavior == BeCommonBehavior.TABLE_DELETE
            },
          control.enabled.value,
          button = control,
        )
      else -> null
    }

  companion object {
    const val NO_CONNECTION_LABEL = "NoConnectionLabel"
  }
}
