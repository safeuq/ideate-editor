package io.github.safeuq.ideate.client.session

import com.jetbrains.ide.model.uiautomation.BeButton
import com.jetbrains.ide.model.uiautomation.BeControl
import com.jetbrains.ide.model.uiautomation.BeFontSize
import com.jetbrains.ide.model.uiautomation.BeGrid
import com.jetbrains.ide.model.uiautomation.BeHeader
import com.jetbrains.ide.model.uiautomation.BeLabel
import com.jetbrains.ide.model.uiautomation.BeMarginModifier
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
import com.jetbrains.ide.model.uiautomation.ControlVisibility
import com.jetbrains.ide.model.uiautomation.DefiniteProgress
import com.jetbrains.ide.model.uiautomation.GridOrientation
import com.jetbrains.rd.ide.model.GatewayCustomizationModel
import com.jetbrains.rd.ide.model.GatewayHostnameDisplayKind
import com.jetbrains.rd.ide.model.IconModel
import com.jetbrains.rd.ide.model.NamedColor
import com.jetbrains.rd.util.lifetime.Lifetime
import com.jetbrains.rd.util.lifetime.SequentialLifetimes

/** The connection widget's button, e.g. `expui/fileTypes/shell.svg` and `127.0.0.1`. */
data class ConnectionWidgetLook(val iconPath: String?, val name: String)

/**
 * What the connection widget's popup shows: the [header] and the [tabs] Ideate can draw. Ports and
 * Output need controls it has no drawing for yet, so they are missing here
 * (docs/plans/connection-widget.md).
 */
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
) : PanelNode

/** A text field, e.g. the maximum heap size; [ClientSession.popupType] sends what is typed. */
data class PanelTextField(val field: PopupTextField) : PanelNode

/** A button with a text, e.g. Save; [ClientSession.clickPanelButton] sends the click. */
data class PanelButton(val text: String, internal val button: BeButton) : PanelNode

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
            val title = tab.tabName.text.value
            if (!canDraw(tab.content) && !(isEmpty(tab.content) && title in DRAWN_WHEN_FILLED)) null
            else read(tab.content)?.let { PanelTab(title, it, index, panel.tabs.valueOrNull) }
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
        control.text.advise(lifetime) { text -> if (text != field.text) field.text = text }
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

  /** Whether [read] knows every control in [control] and there is one (Ports' grid is empty). */
  /** Not selected yet: the backend has sent the tab's title only. */
  private fun isEmpty(control: BeControl) =
    control is BeGrid && control.items.valueOrNull.isNullOrEmpty()

  private fun canDraw(control: BeControl): Boolean =
    when (control) {
      is BeGrid ->
        control.items.valueOrNull.orEmpty().let { items ->
          items.isNotEmpty() && items.all { canDraw(it.content) }
        }
      is BeStyleControl -> canDraw(control.content)
      is BeScrollablePanel -> canDraw(control.content)
      else ->
        control is BeLabel ||
          control is BeRichText ||
          control is BeHeader ||
          control is BeProgress ||
          control is BeTextBox ||
          control is BeButton ||
          control is BeSpacer
    }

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
      is BeButton -> {
        val text = (control.content as? BeLabel)?.text?.value.orEmpty()
        if (text.isEmpty()) PanelButtonRoom else PanelButton(text, control)
      }
      // A spacer, and the header's toolbar, which has no actions here.
      else -> null
    }
  }

  companion object {
    const val NO_CONNECTION_LABEL = "NoConnectionLabel"

    /**
     * The tabs Ideate can draw that are empty until they are selected. Until then nothing but the
     * title says which tab it is.
     *
     * shortcut: the English title; goes away when Ports and Output can be drawn (568, 569).
     */
    val DRAWN_WHEN_FILLED = setOf("Settings")
  }
}
