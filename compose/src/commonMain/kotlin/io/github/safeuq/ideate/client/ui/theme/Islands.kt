package io.github.safeuq.ideate.client.ui.theme

import androidx.compose.runtime.Composable
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlin.math.roundToInt
import kotlin.math.sqrt

/**
 * IntelliJ's UI density (Settings | Appearance | UI density). In [COMPACT] IntelliJ replaces every
 * theme key that has a `.compact` twin by that twin, e.g. `Tree.rowHeight` 24 by
 * `Tree.rowHeight.compact` 22.
 */
enum class UiDensity {
  NORMAL,
  COMPACT;

  companion object {
    private val savedOption = Regex("""<option\s+name="UI_DENSITY"\s+value="(\w+)"""")

    /**
     * The density IntelliJ saved in `options/ui.lnf.xml`, e.g. `<option name="UI_DENSITY"
     * value="COMPACT" />`. IntelliJ (`UIDensity`: DEFAULT, COMPACT) leaves the option out while it
     * is DEFAULT.
     */
    fun fromIntelliJSettings(uiLnfXml: String): UiDensity =
      when (val saved = savedOption.find(uiLnfXml)?.groupValues?.get(1)) {
        null,
        "DEFAULT" -> NORMAL
        "COMPACT" -> COMPACT
        else -> error("Unknown UI_DENSITY \"$saved\" in IntelliJ's ui.lnf.xml")
      }
  }
}

/**
 * IntelliJ IDEA 2026.3 "Islands" UI chrome, from the theme files and Swing painting code (values
 * and sources: docs/intellij-look.md, section 11 for the density pairs). Editor text colors don't
 * live here: they come from the backend's color scheme. Sizes that differ between the densities are
 * getters reading [density].
 *
 * Each color is a getter reading its `UIManager` key in [LafManager.currentTheme], so it follows a
 * theme change; the comments say how the key resolves in `ManyIslandsDark.theme.json`'s `colors`
 * map, e.g. `Component.borderColor = control-border = gray-50`.
 */
object Islands {
  /**
   * [key]'s Integer in the current theme, else [default] (IntelliJ's JBUI value, named by the
   * caller).
   */
  fun int(key: String, default: Int): Int = LafManager.currentTheme.int(key) ?: default

  /**
   * [key]'s Insets (top, left, bottom, right) in the current theme, else [default] (IntelliJ's JBUI
   * value, named by the caller).
   */
  fun insets(key: String, default: List<Int>): List<Int> =
    LafManager.currentTheme.insets(key) ?: default

  /**
   * [key] in the current theme, else IntelliJ's default for it ([INTELLIJ_DEFAULTS], the
   * `JBColor.namedColor(key, default)` where IntelliJ reads the key). A key with neither fails.
   */
  fun color(key: String): Color =
    LafManager.currentTheme.color(key)
      ?: INTELLIJ_DEFAULTS[key]?.invoke()
      ?: error("$key is missing from ${LafManager.currentTheme.name}")

  /** IntelliJ's `JBColor(light, dark)`: [light] or [dark] by the current theme. */
  private fun lightOrDark(light: Long, dark: Long) =
    Color(if (LafManager.currentTheme.isDark) dark else light)

  /**
   * Defaults for keys that some non-Islands themes leave out (Dark, Light, Darcula, …), from the
   * place IntelliJ 263.7307.200 reads each one. The Islands themes set all of them, so their
   * colours don't change.
   */
  private val INTELLIJ_DEFAULTS: Map<String, () -> Color> =
    mapOf(
      // ListUiUtil.WithTallRow (Darcula leaves it out)
      "Table.lightSelectionBackground" to { selectionBackground },
      // ParameterInfoComponent (Darcula leaves these out): BORDER_COLOR is
      // ParameterInfo.borderColor, else HintUtil.INFORMATION_BORDER_COLOR.
      "ParameterInfo.borderColor" to
        {
          LafManager.currentTheme.color("InformationHint.borderColor")
            ?: lightOrDark(0xFFE0E0E0, 0xFF5C5E61)
        },
      "ParameterInfo.currentOverloadBackground" to { color("ParameterInfo.borderColor") },
      "ParameterInfo.lineSeparatorColor" to { color("ParameterInfo.borderColor") },
      "ParameterInfo.currentParameterForeground" to { lightOrDark(0xFF1D1D1D, 0xFFE8E8E8) },
      "ParameterInfo.disabledForeground" to { lightOrDark(0xFFA8A8A8, 0xFF777777) },
      // JBUI.CurrentTheme.Link.Foreground.SECONDARY
      "Link.secondaryForeground" to { lightOrDark(0xFF779DBD, 0xFF5676A0) },
      // IdeScaleIndicatorManager (Darcula leaves it out)
      "Editor.Toolbar.borderColor" to { lightOrDark(0xFFEBECF0, 0xFF43454A) },
      // JBUI.CurrentTheme.Editor.Tooltip (Darcula leaves these out)
      "Editor.ToolTip.warningBackground" to { lightOrDark(0xFFFFF6DE, 0xFF3D3223) },
      "Editor.ToolTip.errorBackground" to { Color.Black },
      // XDebuggerUIConstants
      "Debugger.Variables.valueForeground" to { lightOrDark(0xFF800000, 0xFFFF8E8E) },
      "Debugger.Variables.changedValueForeground" to { lightOrDark(0xFF0000FF, 0xFF589DF6) },
      "Debugger.Variables.typeForeground" to { lightOrDark(0xFF808080, 0xFF808080) },
      "Debugger.Variables.collectingDataForeground" to { lightOrDark(0xFFC0C0C0, 0xFFC0C0C0) },
      "Debugger.Variables.errorMessageForeground" to { lightOrDark(0xFFFF0000, 0xFFFF6464) },
      // JBUI.CurrentTheme.Banner
      "Banner.warningBackground" to { lightOrDark(0xFFFFFAEB, 0xFF3D3223) },
      "Banner.foreground" to { lightOrDark(0xFF000000, 0xFFDFE1E5) },
      // StatusLabelColors
      "UnattendedHostStatus.dangerBackground" to { lightOrDark(0xFFE05555, 0xB3E05555) },
      "UnattendedHostStatus.dangerForeground" to { lightOrDark(0xB3FFFFFF, 0xB3FFFFFF) },
      // JBColor.border()
      "Borders.color" to { lightOrDark(0xFFC0C0C0, 0xFF323232) },
      // EditorsSplitters.createSplitter: the line between two editor windows
      "EditorPane.splitBorder" to { color("Borders.color") },
      // JBUI.CurrentTheme.EditorTabs.inactiveUnderlinedTabBackground(): none
      "EditorTabs.inactiveUnderlinedTabBackground" to { Color.Transparent },
      // UIManager.getColor("EditorTabs.underlinedTabBackground"): none
      "EditorTabs.underlinedTabBackground" to { Color.Transparent },
      // JBUI.CurrentTheme.DefaultTabs/EditorTabs.underlinedTabForeground() (JBUI.java:627-628,
      // 752-753): the EditorTabs key, else the DefaultTabs key, else the label foreground.
      "DefaultTabs.underlinedTabForeground" to { text },
      "EditorTabs.underlinedTabForeground" to { color("DefaultTabs.underlinedTabForeground") },
      // IslandsTabTheme.underlinedTabInactiveForeground (IslandsTabPainter.kt:112-113):
      // JBColor(0x000000, 0xFFFFFF).
      "EditorTabs.underlinedTabInactiveForeground" to { lightOrDark(0xFF000000, 0xFFFFFFFF) },
      "EditorTabs.inactiveUnderlinedTabBorderColor" to { Color(0x807F99C3) },
      "EditorTabs.underlinedBorderColor" to { Color(0xFF7F99C3) },
      // EditorTabTheme.borderColor: EditorTabs.borderColor, DefaultTabs.borderColor, border()
      "EditorTabs.underTabsBorderColor" to { color("EditorTabs.borderColor") },
      "EditorTabs.borderColor" to { color("DefaultTabs.borderColor") },
      "DefaultTabs.borderColor" to { color("Borders.color") },
      "EditorTabs.hoverBackground" to { color("DefaultTabs.hoverBackground") },
      // DefaultTabs.hoverBackground(): black at 10 % (light) or 35 % (dark)
      "DefaultTabs.hoverBackground" to { lightOrDark(0x1A000000, 0x59000000) },
      // JBUI.CurrentTheme.EditorTabs.hoverBackground(selected = false, active = false)
      "EditorTabs.hoverInactiveBackground" to { color("DefaultTabs.hoverBackground") },
      // JBUI.CurrentTheme.EditorTabs.inactiveColoredFileBackground()
      "EditorTabs.inactiveColoredFileBackground" to
        {
          color("DefaultTabs.inactiveColoredTabBackground")
        },
      "DefaultTabs.inactiveColoredTabBackground" to { lightOrDark(0x11000000, 0x993C3F41) },
      "EditorTabs.background" to { color("DefaultTabs.background") },
      "DefaultTabs.background" to { lightOrDark(0xFFECECEC, 0xFF3C3F41) },
      "EditorTabs.underlineColor" to { color("DefaultTabs.underlineColor") },
      "EditorTabs.inactiveUnderlineColor" to { color("DefaultTabs.inactiveUnderlineColor") },
      "DefaultTabs.underlineColor" to { lightOrDark(0xFF4083C9, 0xFF4A88C7) },
      "DefaultTabs.inactiveUnderlineColor" to { lightOrDark(0xFF9CA7B8, 0xFF747A80) },
      "ToolWindow.HeaderTab.underlineColor" to { color("DefaultTabs.underlineColor") },
      "ToolWindow.HeaderTab.inactiveUnderlineColor" to
        {
          color("DefaultTabs.inactiveUnderlineColor")
        },
      "ToolWindow.HeaderTab.hoverBackground" to { color("DefaultTabs.hoverBackground") },
      "ToolWindow.HeaderTab.hoverInactiveBackground" to
        {
          color("ToolWindow.HeaderTab.hoverBackground")
        },
      "Label.successForeground" to { lightOrDark(0xFF368746, 0xFF50A661) },
      "Label.errorForeground" to { lightOrDark(0xFFC7222D, 0xFFFF0000) },
      // JBColor(Color.gray.brighter(), Gray.x51)
      "Popup.separatorColor" to { lightOrDark(0xFFB6B6B6, 0xFF515151) },
      "Popup.separatorForeground" to { Color(0xFF808080) },
      // UIUtil: SearchMatch.startColor, else #FFEAA2 at alpha B3
      "SearchMatch.startBackground" to
        {
          LafManager.currentTheme.color("SearchMatch.startColor") ?: Color(0xB3FFEAA2)
        },
      "Slider.buttonColor" to { lightOrDark(0xFFFFFFFF, 0xFF9B9E9E) },
      "StatusBar.Widget.hoverBackground" to { color("ActionButton.hoverBackground") },
      "StatusBar.Widget.hoverForeground" to { color("Label.foreground") },
      // CustomFrameDecorations.separatorForeground() = Separator.color()
      "ToolBar.separatorColor" to { separator },
      // XDebuggerUIConstants.MODIFYING_VALUE_HIGHLIGHT_ATTRIBUTES: JBColor.blue
      "Debugger.Variables.modifyingValueForeground" to { lightOrDark(0xFF0000FF, 0xFF589DF6) },
      // JBUI.CurrentTheme.Tooltip.Actions.BACKGROUND
      "ToolTip.Actions.background" to { lightOrDark(0xFFEBEBEB, 0xFF43474A) },
      // XDebuggerPopupPanel.getKeymapColor
      "ToolTip.Actions.infoForeground" to { lightOrDark(0xFF99A4AD, 0xFF919191) },
      // JBUI.CurrentTheme.Tooltip: GRAYED_FOREGROUND and SEPARATOR_COLOR.
      "ToolTip.grayedForeground" to
        {
          val gray = if (LafManager.currentTheme.isDark) "Gray8" else "Gray7"
          LafManager.currentTheme.color("ColorPalette.$gray") ?: Color(0xFF909090)
        },
      "ToolTip.separatorColor" to { lightOrDark(0xFFD1D1D1, 0xFF545658) },
      // JBHtmlPaneStyleSheetRulesProvider's inlineCodeStyling and blockCodeStyling.
      "Code.Inline.backgroundColor" to { Color(0xFF5A5D6B) },
      "Code.Block.borderColor" to { Color(0xFFEBECF0) },
      "ToolTip.shortcutForeground" to { lightOrDark(0xFF787878, 0xFF999999) },
      // DefaultTabs.borderColor(), else Borders.color
      "ToolWindow.Header.borderColor" to { color("DefaultTabs.borderColor") },
      // JBUI.CurrentTheme.List DEFAULT_RENDERER_HOVER_BACKGROUND
      "Tree.hoverBackground" to { lightOrDark(0xFFEDF5FC, 0xFF464A4D) },
      "List.hoverBackground" to { lightOrDark(0xFFEDF5FC, 0xFF464A4D) },
      "List.hoverInactiveBackground" to { lightOrDark(0xFFF5F5F5, 0xFF464A4D) },
      // RunWidget's icon colours: Color.WHITE
      "RunWidget.iconColor" to { Color.White },
      "RunWidget.runningIconColor" to { Color.White },
      // UIUtil.getLabelInfoForeground: JBColor(Gray._120, Gray._135)
      "Label.infoForeground" to { lightOrDark(0xFF787878, 0xFF878787) },
      // JBUI.CurrentTheme.TabbedPane.UNDERLINE_COLOR: TabbedPane.selectedColor, else 0x4083C9
      "TabbedPane.underlineColor" to
        {
          LafManager.currentTheme.color("TabbedPane.selectedColor") ?: Color(0xFF4083C9)
        },
      // JBUI.CurrentTheme.TabbedPane.HOVER_COLOR: Gray.xD9
      "TabbedPane.hoverColor" to { Color(0xFFD9D9D9) },
      // LineStatusMarkerPopupPanel: the change popup's toolbar and border.
      "VersionControl.MarkerPopup.Toolbar.background" to { color("Panel.background") },
      "VersionControl.MarkerPopup.borderColor" to { lightOrDark(0xFFCECECE, 0xFF4B4B4B) },
      // The breakpoint editor balloon without DebuggerPopup.borderColor: the dialog balloon's
      // ColorUtil.toAlpha(JBColor.DARK_GRAY (Gray._64 / Gray._192), 75)
      // (PopupFactoryImpl.fillDialogBalloonBuilder).
      "DebuggerPopup.borderColor" to { lightOrDark(0x4B404040, 0x4BC0C0C0) },
      // JBColor.PanelBackground
      "MainWindow.background" to { color("Panel.background") },
      "ToolWindow.background" to { color("Panel.background") },
      // JBUI.CurrentTheme.Notification{Warning,Error,Info}.backgroundColor (MessageType's popups)
      "Notification.ToolWindow.warningBackground" to { lightOrDark(0xFFF9F78E, 0xFF5A5221) },
      "Notification.ToolWindow.errorBackground" to { lightOrDark(0xFFFFCCCC, 0xFF704745) },
      "Notification.ToolWindow.informativeBackground" to { lightOrDark(0xFFBAEEBA, 0xFF33412E) },
      // JBUI.CurrentTheme.IconBadge.SUCCESS (BadgeIconSupplier's live indicator in the New UI)
      "IconBadge.successBackground" to { lightOrDark(0xFF55A76A, 0xFF5FAD65) },
      // JBUI.CurrentTheme.IconBadge.ERROR and INFORMATION (the Notifications button)
      "IconBadge.errorBackground" to { lightOrDark(0xFFE55765, 0xFFDB5C5C) },
      "IconBadge.infoBackground" to { lightOrDark(0xFF588CF3, 0xFF548AF7) },
      // NotificationComponent.NEW_COLOR, NEW_HOVER_COLOR and HOVER_COLOR
      "NotificationsToolwindow.newNotification.background" to
        {
          lightOrDark(0xFFE6EEF7, 0xFF45494A)
        },
      "NotificationsToolwindow.newNotification.hoverBackground" to
        {
          lightOrDark(0xFFE6EEF7, 0xFF45494A)
        },
      "NotificationsToolwindow.Notification.hoverBackground" to { color("ToolWindow.background") },
      // paintIslandAreaRaw: JBColor.namedColor("Island.borderColor", getMainBackgroundColor())
      "Island.borderColor" to { color("MainWindow.background") },
      // JBUI.CurrentTheme.ToolWindow.DragAndDrop and stripeSeparatorColor(dnd = true)
      "ToolWindow.Button.DragAndDrop.buttonDropBackground" to
        {
          color("DragAndDrop.areaBackground")
        },
      "DragAndDrop.areaBackground" to { lightOrDark(0xFF3D7DCC, 0xFF404A57) },
      "DragAndDrop.borderColor" to { lightOrDark(0xFF2675BF, 0xFF2F65CA) },
      // IntelliJ writes these two as 0x2675BF26 and 0x2F65CA33 and so loses the alpha.
      "DragAndDrop.rowBackground" to { lightOrDark(0x262675BF, 0x332F65CA) },
      "ToolWindow.Button.DragAndDrop.buttonFloatingBackground" to
        {
          color("ActionButton.pressedBackground")
        },
      "ToolWindow.Button.DragAndDrop.buttonDropBorderColor" to
        {
          lightOrDark(0xFF407BF2, 0xFF548AF7)
        },
      // ScrollBarPainter.THUMB_HOVERED_BACKGROUND, not on a Mac.
      "Button.Split.default.separatorColor" to { lightOrDark(0xFF88ADF7, 0xFF83ACFC) },
      "ScrollBar.Transparent.hoverThumbColor" to { lightOrDark(0x47737373, 0x59A6A6A6) },
      "ToolWindow.DragAndDrop.areaBackground" to { lightOrDark(0xFFA0BDF8, 0xFF366ACF) },
      "ToolWindow.DragAndDrop.hintBackground" to { lightOrDark(0xFFD0DDFC, 0xFF7095DE) },
      "ToolWindow.Stripe.DragAndDrop.separatorColor" to { lightOrDark(0xFF407BF2, 0xFF548AF7) },
    )

  /** [key] in the current theme, or [fallback] when the theme doesn't set it. */
  fun color(key: String, fallback: () -> Color): Color =
    LafManager.currentTheme.color(key) ?: fallback()

  /** [key], or IntelliJ's default for it: [light] or [dark] by the theme, e.g. `0xFFD3D5DB`. */
  private fun color(key: String, light: Long, dark: Long): Color =
    color(key) { Color(if (LafManager.currentTheme.isDark) dark else light) }

  // Project tabs (WindowTabsComponent, IslandsUICustomization.paintProjectTab): the Islands themes
  // set most MainWindow.Tab keys (Islands Dark: foreground text-muted, selectedForeground
  // text-default, selectedBackground tool-window-bg, hoverBackground tab-bg-hovered, separatorColor
  // toolbar-border); the fallbacks are IntelliJ's for the keys a theme leaves out.
  val projectTabSelectedBackground
    get() = color("MainWindow.Tab.selectedBackground") { islandBackground }

  /** Only without Islands: with them the header shows behind the tabs. */
  val projectTabBackground
    get() = color("MainWindow.Tab.background", 0xFF000000, 0xFF131314)

  /** The selected tab without Islands while the window has no focus. */
  val projectTabSelectedInactiveBackground
    get() = color("MainWindow.Tab.selectedInactiveBackground", 0xFF383A42, 0xFF393B40)

  /** Around the selected tab without Islands. */
  val projectTabBorder
    get() = color("MainWindow.Tab.borderColor", 0xFF383A42, 0xFF1E1F22)

  val projectTabHoverBackground
    get() =
      color("MainWindow.Tab.hoverBackground") {
        color("MainToolbar.Dropdown.transparentHoverBackground")
      }

  val projectTabSeparator
    get() = color("MainWindow.Tab.separatorColor", 0xFFD3D5DB, 0xFF43454A)

  val projectTabForeground
    get() = color("MainWindow.Tab.foreground", 0xFFA8ADBD, 0xFFB4B8BF)

  val projectTabSelectedForeground
    get() = color("MainWindow.Tab.selectedForeground", 0xFFC9CCD6, 0xFFCED0D6)

  // Notification balloons (NotificationsManagerImpl, NotificationsUtil) and IntelliJ's defaults.
  val notificationText
    get() = color("Notification.foreground", 0xFF000000, 0xFFBFBFBF)

  val notificationBackground
    get() = color("Notification.background", 0xFFF2F2F2, 0xFF4E5052)

  val notificationBorder
    get() = color("Notification.borderColor", 0xCDB2B2B2, 0xCD565A5C)

  val notificationLink
    get() = color("Notification.linkForeground") { link }

  val notificationMoreText
    get() = color("Notification.MoreButton.foreground", 0xFF666666, 0xFF8C8C8C)

  val notificationMoreBackground
    get() = color("Notification.MoreButton.background", 0xFFE3E3E3, 0xFF3A3C3D)

  val notificationMoreLine
    get() = color("Notification.MoreButton.innerBorderColor", 0xFFDBDBDB, 0xFF353738)

  // Parameter Info (ParameterInfoComponent): IntelliJ's ParameterInfo.* keys; the fallbacks are
  // its defaults (Light / Islands Dark values).
  val parameterInfoBackground
    get() = color("ParameterInfo.background", 0xFFEBECF0, 0xFF393B40)

  val parameterInfoBorder
    get() = color("ParameterInfo.borderColor", 0xFFA8ADBD, 0xFF5A5D63)

  val parameterInfoForeground
    get() = color("ParameterInfo.foreground", 0xFF383A42, 0xFFCED0D6)

  val parameterInfoCurrentParameter
    get() = color("ParameterInfo.currentParameterForeground", 0xFF383A42, 0xFFDFE1E5)

  val parameterInfoDisabled
    get() = color("ParameterInfo.disabledForeground", 0xFFA8ADBD, 0xFF6F737A)

  val parameterInfoCurrentOverload
    get() = color("ParameterInfo.currentOverloadBackground", 0xFFA0BDF8, 0xFF35538F)

  val parameterInfoSeparator
    get() = color("ParameterInfo.lineSeparatorColor", 0xFFEBECF0, 0xFF393B40)

  /** SpinningProgressIcon's colour (`ProgressIcon.color`); Islands Dark leaves the key out. */
  val progressIcon
    get() = color("ProgressIcon.color", 0xFFA8ADBD, 0xFF6F737A)

  val projectTabHoverForeground
    get() = color("MainWindow.Tab.hoverForeground", 0xFFC9CCD6, 0xFFCED0D6)

  /**
   * Set once by the app before its first composition (desktop: IntelliJ's own setting; Android:
   * compact). Changing it later doesn't redraw what is already on screen.
   */
  @Volatile var density = UiDensity.COMPACT

  fun byDensity(normal: Dp, compact: Dp) = if (density == UiDensity.COMPACT) compact else normal

  private fun byDensity(normal: Float, compact: Float) =
    if (density == UiDensity.COMPACT) compact else normal

  val windowBackground
    get() = color("MainWindow.background") // main-window-bg, behind the islands

  // The full-screen traffic lights' circles at rest; the theme doesn't set it, so it is IntelliJ's
  // default (MacFullScreenControlsManager.configureColors).
  val fullScreenControlBackground
    get() = color("MainWindow.FullScreeControl.Background")

  val islandBackground
    get() = color("ToolWindow.background") // layer-0-bg: tool windows and editor

  /** The background of a dialog, and of the trees and lists in it (`UIUtil.getPanelBackground`). */
  val dialogBackground
    get() = color("Panel.background")

  /** `AlertDialog.background`, which Islands Light doesn't set (`AlertMessagesManager`). */
  val alertBackground
    get() = color("AlertDialog.background") { dialogBackground }

  /** Whether the current theme draws islands ([UiTheme.isIslands]). */
  val isIslands
    get() = LafManager.currentTheme.isIslands

  /**
   * `Island.arc` (`IslandsUICustomization.paintIslandAreaRaw`, default 20): 20 (compact 16), 0 in
   * High Contrast.
   */
  private val islandArc
    get() = LafManager.currentTheme.int("Island.arc") ?: 20

  /** With Islands, square islands (`Island.arc` 0, High Contrast) get a border line, not a gap. */
  val isSquareIslands
    get() = isIslands && islandArc == 0

  // Island.arc halved; square panels without Islands.
  val islandRadius
    get() = if (isIslands) (islandArc / 2).dp else 0.dp

  /**
   * paintIslandAreaRaw: with arc > 0 each island fills `Island.borderWidth / 2` around itself with
   * the main background, so two islands are `Island.borderWidth` apart (6, compact 4); with arc 0
   * nothing is filled and islands touch. None without Islands, where panels touch.
   */
  val islandGap
    get() =
      if (isIslands && islandArc > 0) (LafManager.currentTheme.int("Island.borderWidth") ?: 6).dp
      else 0.dp

  /**
   * paintIslandAreaRaw's `offset`, `Island.borderWidth / 2` (3, compact 2): how far inside its
   * component a round island's area starts on every side; half of [islandGap]. 0 for square islands
   * and without Islands.
   */
  val islandInset
    get() = islandGap / 2

  /**
   * How far a round island's content starts inside its painted area: XNextIslandHolder's 3-unit
   * insets minus [islandInset] (0 normal, 1 compact; read on JetBrains Client). 0 for square
   * islands and without Islands.
   */
  val islandContentInset
    get() = if (islandInset > 0.dp) 3.dp - islandInset else 0.dp

  /**
   * Without Islands, the 1 dp line between panels (`OnePixelDivider` from `createCustomDivider`),
   * beside the stripes (`ToolWindowLeftToolbar`'s `customLineRight`) and under the main toolbar
   * (`customLineTop`). With square islands, paintIslandAreaRaw's `drawRect` in `Island.borderColor`
   * round each island: 1 device px, see [panelLineWidth]. 0 with round islands (their border line
   * is in `Island.borderColor` = the background, so invisible).
   */
  val panelLine
    get() = if (!isIslands || isSquareIslands) 1.dp else 0.dp

  /** [panelLine] as drawn: 1 device px for square islands (measured on the client), else as is. */
  @Composable
  fun panelLineWidth(): Dp =
    if (isSquareIslands) with(LocalDensity.current) { 1.toDp() } else panelLine

  /**
   * `JBColor.border()` without Islands, `Island.borderColor` with: the colour of every [panelLine].
   */
  val panelLineColor
    get() = if (isIslands) color("Island.borderColor") else borders

  /**
   * paintIslandAreaRaw's border line (drawLine / drawArc, 1 unit, Island.borderColor) as one shape:
   * the island's area grown by half a unit on every side and moved half a device px right and down
   * (Java2D's stroke normalisation), its corner radius grown by half a unit. At scale 2: one
   * half-covered px outside the left and top edges, the right and bottom ones solid one px further,
   * then a half px (measured on JetBrains Client, row 175). [density]: px per dp. Not ported: the
   * client fills the area outside a corner with quadTo curves, not a circle.
   */
  fun islandEdge(width: Float, height: Float, radius: Float, density: Float): RoundRect {
    val half = 0.5f * density
    val left = 0.5f - half
    return RoundRect(
      left,
      left,
      width + 0.5f + half,
      height + 0.5f + half,
      CornerRadius(radius + half),
    )
  }

  val text
    get() = color("Label.foreground") // *.foreground = text-default = gray-130

  val textSecondary
    get() = color("Component.infoForeground") // *.infoForeground = text-secondary = gray-80

  // UIUtil.getContextHelpForeground = JBUI.CurrentTheme.ContextHelp.FOREGROUND
  val contextHelpForeground
    get() = color("Label.infoForeground", 0xFF787878, 0xFF8C8C8C)

  // ActionButton.iconTextForeground, default UIUtil.getContextHelpForeground
  // (EditorMarkupModelImpl.ICON_TEXT_COLOR) = Label.infoForeground, else #787878 / #8C8C8C
  val iconTextForeground
    get() =
      color("ActionButton.iconTextForeground") {
        color("Label.infoForeground", 0xFF787878, 0xFF8C8C8C)
      }

  val textDisabled
    get() = color("Label.disabledForeground") // *.disabledForeground = text-disabled = gray-60

  val bannerWarningBackground
    get() = color("Banner.warningBackground")

  val bannerForeground
    get() = color("Banner.foreground")

  val dangerStatusBackground
    get() = color("UnattendedHostStatus.dangerBackground")

  val dangerStatusForeground
    get() = color("UnattendedHostStatus.dangerForeground")

  val textError
    get() = color("Label.errorForeground") // Label.errorForeground = text-error

  /** `LightColors.RED`: a search field whose text finds nothing. */
  val searchNotFound
    get() = color("SearchField.errorBackground", 0xFFFFCCCC, 0xFF743A3A)

  val textSuccess
    get() = color("Label.successForeground") // text-success = green-100 (a running backend)

  val textOverAccent
    get() =
      color("Button.default.foreground") // Button.default.foreground = text-over-accent = white

  val link
    get() = color("Link.activeForeground") // Link.activeForeground = text-link = blue-100

  // Component.borderColor, Button.startBorderColor = control-border = gray-50
  val controlBorder
    get() = color("Component.borderColor")

  // Button.default.startBackground = control-brand-bg = blue-80
  val controlBrandBackground
    get() = color("Button.default.startBackground")

  val focusBorder
    get() = color("Component.focusColor") // Component.focusColor = control-brand-border = blue-80

  // EditorTabs.underTabsBorderColor = editor-border = layer-0-border = gray-30
  val underTabsBorder
    get() = color("EditorTabs.underTabsBorderColor")

  // The key caps of the Keymap page (ShortcutTextList); paneBackground() is Panel.background.
  val shortcutForeground
    get() = color("Shortcut.foreground", 0xFF000000, 0xFFDFE1E5)

  val shortcutBackground
    get() = color("Shortcut.background") { color("Panel.background") }

  val shortcutBorder
    get() = color("Shortcut.borderColor") { Color.Transparent }

  // The pad of the mouse shortcut dialog and of Find Shortcut (MouseShortcutPanel).
  val mouseShortcutBackground
    get() = color("Panel.mouseShortcutBackground", 0xFFF5F5F5, 0xFF4B4F52)

  // JBColor drops the alpha of IntelliJ's default.
  val abbreviationForeground
    get() = color("Abbreviation.foreground", 0xFF5D6B2E, 0xFFB8BF40)

  val abbreviationBackground
    get() = color("Abbreviation.background") { Color.Transparent }

  val abbreviationBorder
    get() = color("Abbreviation.borderColor") { Color.Transparent }

  // SimpleColoredComponent: JBColor(Gray._50, Gray._0), the text on a search match.
  val searchMatchText
    get() = Color(if (LafManager.currentTheme.isDark) 0xFF000000 else 0xFF323232)

  // Tree.modifiedItemForeground, else PlatformColors.BLUE: an action whose shortcuts were changed.
  val treeModifiedItem
    get() = color("Tree.modifiedItemForeground", 0xFF0032A0, 0xFF589DF6)

  // Popup.background, PopupMenu.background = popup-bg = gray-30
  val popupBackground
    get() = color("Popup.background")

  // Popup.borderColor, Separator.separatorColor = popup-border = gray-40
  val popupBorder
    get() = color("Popup.borderColor")

  // Separator.separatorColor = popup-border: the line under a dialog's title bar
  // (JBUI.CurrentTheme.CustomFrameDecorations.separatorForeground).
  val separator
    get() = color("Separator.separatorColor") { popupBorder }

  // DialogWrapper.southPanelDivider, else OnePixelDivider.BACKGROUND = Borders.color =
  // dialog-border.
  val southPanelDivider
    get() = color("DialogWrapper.southPanelDivider") { color("Borders.color") }

  /** `JBColor.border()`: `Borders.color`, the 1 dp lines between panels without Islands. */
  val borders
    get() = color("Borders.color")

  // TitlePane.background, else the panel's (CustomFrameDecorations.titlePaneBackground).
  val titlePaneBackground
    get() = color("TitlePane.background") { islandBackground }

  /** `GitIncomingOutgoingColors`: the number of commits to pull, and to push. */
  val incomingCommits
    get() = lightOrDark(light = 0xFF3574F0, dark = 0xFF548AF7)

  val outgoingCommits
    get() = lightOrDark(light = 0xFF369650, dark = 0xFF57965C)

  // *.selectionBackground = selection-bg-active = blue-50
  val selectionBackground
    get() = color("Tree.selectionBackground")

  // *.selectionInactiveBackground = selection-bg-inactive = gray-40
  val selectionInactiveBackground
    get() = color("Tree.selectionInactiveBackground")

  // *.borderColor = tool-window-border = layer-0-border = gray-30: tool window header line,
  // scroll pane borders
  val toolWindowBorder
    get() = color("ToolWindow.Header.borderColor")

  // ToolTip.background and ToolTip.borderColor = feedback-bg = layer-2-bg = gray-40
  val tooltipBackground
    get() = color("ToolTip.background")

  // JBUI.CurrentTheme.Editor.Tooltip.BACKGROUND: Editor.ToolTip.background, else ToolTip.background
  val editorTooltipBackground
    get() = color("Editor.ToolTip.background") { tooltipBackground }

  // ToolTip.shortcutForeground = text-muted = gray-100
  val tooltipShortcut
    get() = color("ToolTip.shortcutForeground")

  val toolbarSeparator
    get() = color("ToolBar.separatorColor") // ToolBar.separatorColor = toolbar-border

  val headerHeight
    get() = byDensity(41.dp, 31.dp) // ToolWindow.Header.height (code default 41, compact 31)

  val headerFontSize
    get() = uiFontSize + byDensity(0f, -1f) // ToolWindow.Header.fontSizeOffset.compact -1

  val editorTabFontSize
    get() = uiFontSize + byDensity(0f, -1f) // EditorTabs.fontSizeOffset.compact -1

  val statusBarFontSize
    get() = uiFontSize + byDensity(0f, -1f) // StatusBar.fontSizeOffset.compact -1

  /** `JBUI.CurrentTheme.EditorTabs.unselectedBlend`, default 1.0. */
  val editorTabUnselectedBlend
    get() = LafManager.currentTheme.float("EditorTabs.unselectedBlend") ?: 1f

  /**
   * Selected editor tab text when the focus is in that editor window
   * (`IslandsTabPainter.getColors`, underlinedTabForeground): `EditorTabs.underlinedTabForeground`,
   * else `DefaultTabs.underlinedTabForeground`, else [text]. A file's own colour, by its status,
   * comes before it.
   */
  val editorTabSelectedForeground
    get() = color("EditorTabs.underlinedTabForeground")

  /**
   * Selected editor tab text when the focus is elsewhere (`IslandsTabPainter.getColors`,
   * underlinedTabInactiveForeground): `EditorTabs.underlinedTabInactiveForeground`, else
   * `JBColor(0x000000, 0xFFFFFF)` (black for a light theme, white for a dark one). A file's own
   * colour, by its status, comes before it.
   */
  val editorTabSelectedInactiveForeground
    get() = color("EditorTabs.underlinedTabInactiveForeground")

  val editorTabUnselectedAlpha
    get() = LafManager.currentTheme.float("EditorTabs.unselectedAlpha") ?: 1f

  /**
   * `Breakpoint.iconHoverAlpha` (EditorGutterComponentImpl.java:987), default 0.5: the ghost
   * breakpoint over a hovered line number. Islands Dark 0.35, Islands Light 0.3.
   */
  val breakpointHoverAlpha
    get() = LafManager.currentTheme.float("Breakpoint.iconHoverAlpha") ?: 0.5f

  /**
   * `Island.inactiveAlpha` (`IslandsUICustomization.kt:134`), default 0.5. How far the islands
   * chrome fades when the window loses focus.
   */
  val inactiveAlpha
    get() = LafManager.currentTheme.float("Island.inactiveAlpha") ?: 0.5f

  /**
   * `ColorUtil.blendColorsInRgb` / `blendRgb` (ColorUtil.java:461): per channel,
   * `round(sqrt(bg*bg*(1-v) + fg*fg*v))` on 0..255 integers.
   */
  fun blendColorsInRgb(background: Color, foreground: Color, value: Float): Color {
    fun to255(chosen: Color, pick: (Color) -> Float): Int = (pick(chosen) * 255).roundToInt()
    fun blend(background: Int, foreground: Int): Int {
      val blended = sqrt(background * background * (1 - value) + foreground * foreground * value)
      return blended.roundToInt().coerceIn(0, 255)
    }
    return Color(
      blend(to255(background, Color::red), to255(foreground, Color::red)),
      blend(to255(background, Color::green), to255(foreground, Color::green)),
      blend(to255(background, Color::blue), to255(foreground, Color::blue)),
    )
  }

  val headerLeftInset = 12.dp

  val treeRowHeight
    get() = byDensity(24.dp, 22.dp) // Tree.rowHeight 24 (compact 22; measured 22)

  val treeTopInset
    get() = byDensity(4.dp, 2.dp) // Tree.border top 4 (compact 2)

  // The selection's right inset: measured 12 on the real client in compact mode, so not
  // Tree.border's 12 (compact 8). Its left inset is treeChevronInset (Gateway, 2026-11-17).
  val treeSideInset = 12.dp

  // Where a top-level row's chevron box starts, and the selection's left edge: measured 9 in
  // compact against Gateway (2026-11-17), Tree.border's 8 plus 1; normal is inferred the same way
  // (12 + 1).
  val treeChevronInset
    get() = byDensity(13.dp, 9.dp)

  val treeIndent = 19.dp // leftChildIndent 7 → 8 + rightChildIndent 11
  val treeIconTextGap = 2.dp // chevron box end to icon: measured
  val treeTextGap = 3.dp // icon to text: measured against Gateway (2026-11-17)
  val treeHover
    get() = color("Tree.hoverBackground") // selection-bg-hovered

  // toolbar-bg-hovered = transparent-white-20. Over a dark header (Light) HeaderToolbarButtonLook
  // takes MainToolbar.Dropdown.transparentHoverBackground, as the project gradient is shown.
  val toolbarHover
    get() =
      if (isDarkHeader) color("MainToolbar.Dropdown.transparentHoverBackground")
      else color("ActionButton.hoverBackground")

  /** `MainToolbar.background`: the main toolbar's fill without Islands. */
  val headerBackground
    get() = color("MainToolbar.background")

  /**
   * IntelliJ's `isDarkHeader()` (`ColorUtil.isDark(MainToolbar.background)`) in a light theme
   * without Islands: Light's toolbar is #27282E, so its icons use their dark variants and its text
   * `MainToolbar.foreground`. Islands keeps its own toolbar.
   */
  val isDarkHeader: Boolean
    get() {
      if (isIslands || LafManager.currentTheme.isDark) return false
      return isDark(headerBackground)
    }

  /** `ColorUtil.isDark`: brightness (299 r + 587 g + 114 b) / 1000 under 128. */
  fun isDark(color: Color): Boolean =
    (color.red * 299 + color.green * 587 + color.blue * 114) * 255 / 1000 < 128

  /** The main toolbar's text: `MainToolbar.foreground` over a dark header, else [text]. */
  val headerText
    get() = if (isDarkHeader) color("MainToolbar.foreground") else text

  /**
   * The editor tabs row, without the 1-unit line under it. Islands, normal: the client's TabLabel
   * is 41 high from the island's top and its last unit is that line (read on JetBrains Client,
   * Islands Dark). Compact: read on JetBrains Client: a 31 high label whose last unit is the line,
   * the shape 3 below the label's top, both [islandContentInset] below the painted island. The same
   * without Islands (read in Dark).
   */
  val tabRowHeight
    get() = byDensity(40.dp, 30.dp)

  /** The height of [rows] of editor tabs with the lines between them. */
  fun tabRowsHeight(rows: Int): Dp = (tabRowHeight + 1.dp) * rows - 1.dp

  val tabHeight = 24.dp

  /** IslandsTabPainter `fullHeight`: the selected editor tab's shape. */
  val editorTabShapeHeight
    get() = byDensity(28.dp, 24.dp)

  /**
   * The shape's top below the row's top. Normal: floor((41 - 28) / 2), IslandsTabPainter's `y`.
   * Compact: read on JetBrains Client: the shape 3 below the label's top, both [islandContentInset]
   * below the painted island (see [tabRowHeight]).
   */
  val editorTabShapeTop
    get() = byDensity(6.dp, 3.dp)

  val tabSelectedBackground
    get() = color("EditorTabs.underlinedTabBackground")

  val tabSelectedBorder
    get() = color("EditorTabs.underlinedBorderColor")

  val tabRadius = 6.dp

  /**
   * Without Islands, the selected editor tab's underline: JBDefaultTabPainter.paintUnderline
   * (platform-api …/tabs/impl/JBDefaultTabPainter.kt:80) uses EditorTabTheme.underlineColor when
   * active, else inactiveUnderlineColor (TabTheme.kt:73, EditorTabs.inactiveUnderlineColor).
   */
  fun editorTabUnderline(focused: Boolean): Color =
    color(if (focused) "EditorTabs.underlineColor" else "EditorTabs.inactiveUnderlineColor")

  // Tool window header tabs (Terminal's shells, Run's "Main", Problems' "File"): IntelliJ paints
  // them with IslandsTabPainter.paintTab (IslandsUICustomization.toolWindowTabPainter), called by
  // TabContentLayout.paintComponent for each ContentTabLabel.
  /** IslandsTabPainter.getHOffsetUnscaled: the pill sits this far inside the label on each side. */
  val headerTabHOffset
    get() = byDensity(4.dp, 2.dp)

  /** IslandsTabPainter.paintTab: the pill is the label's height minus vOffset = max(h - 28, 8). */
  val headerTabFullHeight
    get() = byDensity(28.dp, 24.dp)

  val headerTabMinVOffset
    get() = byDensity(8.dp, 4.dp)

  /** MainToolbar.Button.arc 12 (compact 8), an arc diameter: radius 6 (compact 4). */
  val headerTabRadius
    get() = byDensity(6.dp, 4.dp)

  // ContentLabel.getPreferredSize, new UI: the label's border is ToolWindow.HeaderTab
  // .leftRightInsets (0, 12) on both sides; the close icon starts 8 after the text (size.width - 4)
  // and ends 7 before the label's end (ICONS_GAP 3 + 4). Less the 4 hOffset, inside the pill:
  val headerTabTextInset = 8.dp // pill edge to text
  val headerTabCloseGap = 8.dp // text to the 16 dp close icon
  val headerTabCloseEndInset = 3.dp // close icon to pill edge

  /** BaseLabel's ToolWindow.Header.labelLeftRightInsets (0, 12, 0, 16): title to the first tab. */
  val headerTitleEndInset = 16.dp

  /** The first tab in a header without a title, a split window's other cells (read live). */
  val untitledHeaderTabStart = 4.dp

  /** ContentComboLabel, new UI: headerTabLeftRightInsets().left, then ICONS_GAP to the chevron. */
  val headerComboStartInset = 12.dp
  val headerComboIconGap = 3.dp

  // IslandsTabPainter.getColors; a key the theme leaves out (EditorTabs.regularBackground,
  // regularBorderColor, hoverBorderColor in Islands) paints nothing.
  private fun colorOrTransparent(key: String) = color(key) { Color.Transparent }

  /** Fill and 1 dp border of a header tab, by IslandsTabPainter.getColors. */
  fun headerTabColors(selected: Boolean, active: Boolean, hovered: Boolean): Pair<Color, Color> =
    when {
      selected && active ->
        color("EditorTabs.underlinedTabBackground") to color("EditorTabs.underlinedBorderColor")
      selected && hovered ->
        color("EditorTabs.hoverBackground") to color("EditorTabs.inactiveUnderlinedTabBorderColor")
      selected ->
        color("EditorTabs.inactiveUnderlinedTabBackground") to
          color("EditorTabs.inactiveUnderlinedTabBorderColor")
      hovered ->
        color("EditorTabs.hoverBackground") to colorOrTransparent("EditorTabs.hoverBorderColor")
      else ->
        colorOrTransparent("EditorTabs.regularBackground") to
          colorOrTransparent("EditorTabs.regularBorderColor")
    }

  /** [headerTabColors] for an editor tab whose file has a [fileColor] (`COLOR_TAB_ALPHA`). */
  fun editorTabColors(
    selected: Boolean,
    active: Boolean,
    hovered: Boolean,
    fileColor: Color?,
  ): Pair<Color, Color> {
    val (fill, border) = headerTabColors(selected, active, hovered)
    return when {
      fileColor == null -> fill
      selected -> color("EditorTabs.background")
      else -> fill.compositeOver(fileColor.copy(alpha = 0.4f))
    } to border
  }

  /** The colour inside a selected tab's frame, [editorTabColoredInset] from the shape's edge. */
  fun editorTabColoredInside(active: Boolean, fileColor: Color): Color =
    if (active) fileColor else fileColor.copy(alpha = 0.4f)

  val editorTabColoredInset
    get() = byDensity(3.dp, 2.dp)

  /** `innerArc`, a diameter: the shape's less the inset and 2. */
  val editorTabColoredRadius
    get() = ((tabRadius * 2 - editorTabColoredInset - 2.dp) / 2).coerceAtLeast(0.dp)

  /**
   * An editor tab's fill without Islands: `JBDefaultTabPainter.getCustomBackground` with
   * `EditorTabTheme`. The colour of a hovered selected tab is left out, no theme sets it.
   */
  fun editorTabUnderlineFill(
    selected: Boolean,
    active: Boolean,
    hovered: Boolean,
    fileColor: Color?,
  ): Color {
    if (selected) return fileColor ?: tabSelectedBackground
    val fill =
      fileColor?.let { color("EditorTabs.inactiveColoredFileBackground").compositeOver(it) }
        ?: Color.Transparent
    if (!hovered) return fill
    return color(if (active) "EditorTabs.hoverBackground" else "EditorTabs.hoverInactiveBackground")
      .compositeOver(fill)
  }

  /**
   * Without Islands, `JBDefaultTabPainter` with `ToolWindowTabTheme`: a tab that isn't selected is
   * filled only while hovered (`ToolWindow.HeaderTab.hoverBackground`, or `hoverInactiveBackground`
   * when its tool window isn't active); null: no fill.
   */
  fun headerTabUnderlineHover(selected: Boolean, active: Boolean, hovered: Boolean): Color? =
    if (selected || !hovered) null
    else if (active) color("ToolWindow.HeaderTab.hoverBackground")
    else color("ToolWindow.HeaderTab.hoverInactiveBackground")

  /** The selected tab's underline: `ToolWindow.HeaderTab.underlineColor`, or the inactive one. */
  fun headerTabUnderlineColor(active: Boolean): Color =
    if (active) color("ToolWindow.HeaderTab.underlineColor")
    else color("ToolWindow.HeaderTab.inactiveUnderlineColor")

  /**
   * `ToolWindow.HeaderTab.underlineHeight`, else `DefaultTabs.underlineHeight`, else 3, from the
   * theme's table: High Contrast sets 5.
   */
  val headerTabUnderlineHeight
    get() = int("ToolWindow.HeaderTab.underlineHeight", int("DefaultTabs.underlineHeight", 3)).dp

  /** `ToolWindow.HeaderTab.underlineArc` 4, an arc diameter: radius 2. */
  val headerTabUnderlineRadius = 2.dp

  /**
   * `JBUI.CurrentTheme.EditorTabs.underlineHeight()` (JBUI.java:668): `EditorTabs.underlineHeight`,
   * else `DefaultTabs.underlineHeight`, else 3, with the `.compact` key in compact density. Dark,
   * Light and Light with Light Header set 4 and `.compact` 3; Darcula sets only `.compact` 3; the
   * Islands themes set 4.
   */
  val editorTabUnderlineHeight
    get() = int("EditorTabs.underlineHeight", int("DefaultTabs.underlineHeight", 3)).dp

  /**
   * `EditorTabs.underlineArc` as a radius: the expUI themes and Islands Dark (High Contrast's
   * parent) set 4, Darcula leaves the default 0.
   */
  val editorTabUnderlineRadius
    get() = if (LafManager.currentTheme.id == "Darcula") 0.dp else 2.dp

  val treeSelectionRadius = 4.dp // Tree.Selection.arc 8 passed as arc diameter

  // Main toolbar: MainToolbar.Button.size 30 (code default; compact 26), iconSize 20 (compact
  // 16), Icon.insets 6,5,4,5 (compact 3,4,3,4): height = button + top + bottom inset.
  // MainToolbar.Button.arc.compact 8 (an arc diameter); normal uses the toolbar buttons' 12.
  val toolbarButtonRadius
    get() = byDensity(6.dp, 4.dp)

  // A toolbar dropdown's (project widget, run configurations) padding: MainToolbar.Dropdown
  // .borderInsets, new UI 5,10,5,6 (top, left, bottom, right); its height is the toolbar button's.
  val toolbarDropdownStart = 10.dp
  val toolbarDropdownEnd = 6.dp

  val toolbarButton
    get() = byDensity(30.dp, 26.dp)

  val toolbarIcon
    get() = byDensity(20.dp, 16.dp)

  // A run widget button and its highlight: RunWidget.actionButtonWidth 30 (compact 26), as high
  // as the toolbar's buttons (RunWidget.toolbarHeight 30, compact 26).
  val runButtonWidth
    get() = byDensity(30.dp, 26.dp)

  // Each side of a run widget button, outside its highlight: RunWidget.toolbarBorderDirectionalGap
  // 2 (compact 4). Compact: 4 + 26 + 4 = the 34 measured in JetBrains Client's accessibility tree.
  val runButtonGap
    get() = byDensity(2.dp, 4.dp)

  val toolbarHeight
    get() = byDensity(40.dp, 32.dp) // 30 + 6 + 4; compact 26 + 3 + 3

  val toolbarFontSize
    get() = uiFontSize + byDensity(0f, -1f) // MainToolbar.fontSizeOffset.compact -1

  // Tool window bar: StripeToolbar.Button.size 37,40 (compact 32,32), iconSize 20 (compact 16).
  // Width across the bar, length along it.
  val stripeButtonWidth
    get() = byDensity(37.dp, 32.dp)

  val stripeButtonLength
    get() = byDensity(40.dp, 32.dp)

  val stripeIcon
    get() = byDensity(20.dp, 16.dp)

  // The open window's highlight sits inside the button, inset by
  // StripeToolbar.Button.leftStripeIcon.padding (top, left, bottom, right) 5,5,5,2 (compact
  // 4,5,4,3): 30×30 (compact 24×24).
  val stripeHighlightTop
    get() = byDensity(5.dp, 4.dp)

  /** ToolWindowToolbar's top panel: `JBUI.Borders.customLineTop`, 1 unit above the first button. */
  val stripeTopInset = 1.dp

  val stripeHighlightStart = 5.dp

  val stripeHighlightEnd
    get() = byDensity(2.dp, 3.dp)

  // Button.ToolWindow.arc 12 (compact 8), an arc diameter.
  val stripeHighlightRadius
    get() = byDensity(6.dp, 4.dp)

  // ActionButton.pressedBackground = toolbar-bg-pressed = transparent-white-40: a shown window.
  val stripeHighlight
    get() = color("ActionButton.pressedBackground")

  // ToolWindowLeftToolbar: the button and its 1-unit customLineRight, then, with Islands, the
  // island's area starts [islandInset] further (paintIslandAreaRaw): 41, compact 35; square islands
  // (High Contrast) 38, compact 33.
  // ponytail: without Islands the measured 3 stays (Gateway, 2026-11-17), not re-measured in row
  // 175.
  val stripeThickness
    get() = stripeButtonWidth + if (isIslands) 1.dp + islandInset else 3.dp

  /**
   * ToolWindowLeftToolbar's (and ToolWindowRightToolbar's) own width: the stripe button and its
   * 1-unit customLine, 38 (compact 33), measured on JetBrains Client in row 175.
   */
  val stripeBarWidth
    get() = stripeButtonWidth + 1.dp

  /** Editor.Gutter.emptyAnnotationAreaWidth: 4 (code default), compact 0. */
  val gutterEmptyAnnotationArea
    get() = byDensity(4.dp, 0.dp)

  /**
   * Editor.Gutter.gapAfterVcsMarkersWidth, gapAfterLineNumbersWidth and gapAfterIconsWidth: 4 each
   * (code default), compact 2 (darcula.theme.json).
   */
  val gutterGap
    get() = byDensity(4.dp, 2.dp)
}
