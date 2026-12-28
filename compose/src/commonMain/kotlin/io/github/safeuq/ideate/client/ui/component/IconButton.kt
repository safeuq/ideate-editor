package io.github.safeuq.ideate.client.ui.component

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import io.github.safeuq.ideate.client.ui.LocalIcons
import io.github.safeuq.ideate.client.ui.theme.Islands
import io.github.safeuq.ideate.client.ui.theme.LafManager
import kotlin.math.abs

/**
 * IntelliJ's `ActionButton` (platform/platform-impl/src/com/intellij/openapi/actionSystem/impl/
 * ActionButton.java, painted by `IdeaActionButtonLook`), Jewel's `IconButton`: an icon in a square
 * that lights up on hover and press. [selected] keeps it filled, as a `ToggleAction` that is on.
 *
 * [iconPath] is a path in the icons jar, e.g. `expui/general/closeSmall.svg`; [hoveredIconPath]
 * swaps it while the pointer is over the button (the tab close button's `closeSmallHovered.svg`).
 * Draws nothing when the icon isn't in the jar.
 */
@Composable
fun IconButton(
  iconPath: String,
  contentDescription: String,
  onClick: () -> Unit,
  modifier: Modifier = Modifier,
  size: Dp = IconButtonLook.size,
  iconSize: Dp = IconButtonLook.iconSize,
  selected: Boolean = false,
  hoveredIconPath: String? = null,
  /** False greys the icon out and ignores the pointer, as a disabled action's button is. */
  enabled: Boolean = true,
  /** For a button wider than high, e.g. the run widget's 34 × 32. */
  width: Dp = size,
  /**
   * A filled button, e.g. the run widget's running Run (green) and Stop (red): the hover and
   * pressed backgrounds are blended over it, as `RunWidgetButtonLook` does. Not when disabled.
   */
  fill: Color? = null,
  /**
   * Paints the icon's strokes in this colour, as IntelliJ's `toStrokeIcon`: an icon with a stroke
   * variant is drawn from it, e.g. `expui/run/run.svg` (a green outline around a pale green fill)
   * from `expui/run/run_stroke.svg` (a white outline only).
   */
  tint: Color? = null,
  /**
   * Takes the focus from Tab and a D-pad, with a focus ring: for Ideate's own pages (the connect
   * pages, the folder chooser), which have no other key path. Off in the IDE screen, as
   * ActionButton.
   */
  focusable: Boolean = false,
  /**
   * A text field's extension button (`TextFieldWithPopupHandlerUI.IconButton`), e.g. the join
   * link's eye: a 1 px `Component.focusColor` ring when focused and no press fill. A toolbar button
   * instead fills with the hover background when focused (ActionButton's SELECTED state).
   */
  inField: Boolean = false,
) {
  val interaction = remember { MutableInteractionSource() }
  val hovered by interaction.collectIsHoveredAsState()
  val pressed by interaction.collectIsPressedAsState()
  val focused by interaction.collectIsFocusedAsState()
  val path = if (hovered && hoveredIconPath != null) hoveredIconPath else iconPath
  val icons = LocalIcons.current
  val icon =
    tint?.let { icons.painter(path.removeSuffix(".svg") + "_stroke.svg") }
      ?: icons.painter(path)
      ?: return
  val background =
    when {
      !enabled -> Color.Transparent
      fill != null && pressed -> Islands.color("RunWidget.pressedBackground").compositeOver(fill)
      fill != null && hovered -> Islands.color("RunWidget.hoverBackground").compositeOver(fill)
      fill != null -> fill
      !inField && (pressed || selected) -> IconButtonLook.pressedBackground
      hovered || (focusable && focused && !inField) -> IconButtonLook.hoverBackground
      else -> Color.Transparent
    }
  Box(
    modifier
      .size(width, size)
      .then(
        if (inField && focusable && focused)
          Modifier.border(1.dp, Islands.focusBorder, IconButtonLook.shape)
        else Modifier,
      )
      .background(background, IconButtonLook.shape)
      .hoverable(interaction)
      // Not focusable, as ActionButton (setFocusable(ScreenReader.isActive())): a click must not
      // take the keys from the editor, which gets them back when a menu it opened closes (row 124).
      // Except with [focusable], on Ideate's own pages.
      .focusProperties { canFocus = focusable }
      .clickable(
        interactionSource = interaction,
        indication = null,
        enabled = enabled,
        onClick = onClick,
      ),
    contentAlignment = Alignment.Center,
  ) {
    Image(
      icon,
      contentDescription = contentDescription,
      modifier = Modifier.size(iconSize),
      colorFilter =
        tint?.let { ColorFilter.tint(if (enabled) it else headerDisabledColor(it)) }
          ?: disabledIconFilter.takeIf { !enabled },
    )
  }
}

/**
 * `IconLoader.getDisabledIcon`: the theme's `grayFilter`, which makes every colour nearly the same
 * gray.
 */
internal val disabledIconFilter: ColorFilter
  get() = if (LafManager.currentTheme.isDark) darkGrayFilter else lightGrayFilter

// `grayFilter` in darcula.theme.json and intellijlaf.theme.json.
private val darkGrayFilter = ColorFilter.colorMatrix(grayFilter(brightness = -70, contrast = -70))
private val lightGrayFilter = ColorFilter.colorMatrix(grayFilter(brightness = 33, contrast = -35))

/**
 * `HeaderToolbarButtonLook.getDisabledIcon`: the main toolbar has a filter of its own,
 * `GrayFilter(0, 0, 30)`, a gray as bright as [color] at 30 % opacity.
 */
internal fun headerDisabledColor(color: Color): Color {
  val gray = 0.30f * color.red + 0.59f * color.green + 0.11f * color.blue
  return Color(gray, gray, gray, alpha = 0.3f)
}

/** `GrayFilter.filterRGB` as a matrix; [contrast] is 0 or less, as in both themes. */
internal fun grayFilter(brightness: Int, contrast: Int): ColorMatrix {
  val cubic = brightness * brightness * brightness / 10_000f
  val kept = 1 + contrast / 100f
  val scale = kept / (1 + abs(cubic))
  val offset = scale * maxOf(cubic, 0f) * 255 + 127 * (1 - kept)
  val row = floatArrayOf(0.30f * scale, 0.59f * scale, 0.11f * scale, 0f, offset)
  return ColorMatrix(row + row + row + floatArrayOf(0f, 0f, 0f, 1f, 0f))
}

/** `ActionButtonLook.paintDownArrow`: a group's small arrow, 1 px right of and below the icon. */
@Composable
internal fun BoxScope.DownArrow(enabled: Boolean = true) {
  LocalIcons.current.painter("expui/general/dropdown.svg")?.let {
    Image(
      it,
      contentDescription = null,
      Modifier.align(Alignment.Center).offset(1.dp, 1.dp).size(IconButtonLook.iconSize),
      colorFilter = disabledIconFilter.takeIf { !enabled },
    )
  }
}

internal object IconButtonLook {
  val size = 22.dp // ActionToolbar.DEFAULT_MINIMUM_BUTTON_SIZE 22,22
  val iconSize = 16.dp
  // ActionButton.hoverBackground = toolbar-bg-hovered = core-bg-transparent-hovered =
  // transparent-white-20
  val hoverBackground
    get() = Islands.color("ActionButton.hoverBackground")

  // ActionButton.pressedBackground = toolbar-bg-pressed = core-bg-transparent-pressed =
  // transparent-white-40; also a selected toggle (ActionButtonLook paints PUSHED that way)
  val pressedBackground
    get() = Islands.color("ActionButton.pressedBackground")

  val shape =
    RoundedCornerShape(4.dp) // IdeaActionButtonLook: DarculaUIUtil.BUTTON_ARC = Button.arc 8
}
