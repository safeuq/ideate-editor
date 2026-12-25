package io.github.safeuq.ideate.client.ui.component

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.safeuq.ideate.client.ui.theme.Islands
import io.github.safeuq.ideate.client.ui.theme.LocalClientFonts
import io.github.safeuq.ideate.client.ui.theme.label
import io.github.safeuq.ideate.client.ui.theme.stringWidth
import io.github.safeuq.ideate.client.ui.theme.withLargerText
import kotlin.math.floor

/**
 * IntelliJ's default button: the dialog's OK, filled with the accent (`DarculaButtonUI` with
 * `JButton.isDefaultButton`; Jewel's `DefaultButton` in `ui/component/Button.kt`).
 */
@Composable
fun DefaultButton(
  text: String,
  modifier: Modifier = Modifier,
  enabled: Boolean = true,
  onClick: () -> Unit,
) = Button(text, onClick, modifier, enabled, default = true)

/**
 * IntelliJ's ordinary button: outlined, filled with `Button.startBackground` (`DarculaButtonUI`),
 * which is white in the light themes and transparent in Islands Dark.
 */
@Composable
fun OutlinedButton(
  text: String,
  modifier: Modifier = Modifier,
  enabled: Boolean = true,
  /** The find bar's Replace buttons: 24 high in the small font (JetBrains Client: 68, 81, 68). */
  small: Boolean = false,
  onClick: () -> Unit,
) = Button(text, onClick, modifier, enabled, default = false, small = small)

/**
 * IntelliJ's `FixedSizeButton`: "…" beside a field, as wide as it is high; [name] is for a screen
 * reader. It never has the focus.
 */
@Composable
fun FixedSizeButton(name: String, onClick: () -> Unit) =
  Box(
    Modifier.size(ButtonLook.height)
      .border(1.dp, Islands.controlBorder, RoundedCornerShape(ButtonLook.radius))
      .focusProperties { canFocus = false }
      .clickable(
        remember { MutableInteractionSource() },
        indication = null,
        role = Role.Button,
        onClick = onClick,
      )
      .clearAndSetSemantics { contentDescription = name },
    contentAlignment = Alignment.Center,
  ) {
    // DarculaButtonUI.paintContents: the icon's place is taken by a text.
    BasicText("...", style = LocalClientFonts.current.label(Islands.text))
  }

@Composable
private fun Button(
  text: String,
  onClick: () -> Unit,
  modifier: Modifier,
  enabled: Boolean,
  default: Boolean,
  small: Boolean = false,
) {
  val fonts = LocalClientFonts.current
  val interaction = remember { MutableInteractionSource() }
  val focused by interaction.collectIsFocusedAsState()
  val shape = RoundedCornerShape(ButtonLook.radius)
  val background =
    when {
      !enabled -> Color.Transparent
      default -> Islands.controlBrandBackground
      // shortcut: the small button keeps no fill, until IntelliJ's is measured.
      small -> Color.Transparent
      else -> Islands.color("Button.startBackground")
    }
  val border =
    when {
      !enabled -> ButtonLook.disabledBorder
      // Focused: the border turns the dialog color and the focus ring goes around it.
      focused -> ButtonLook.focusedBorder
      default -> Islands.controlBrandBackground
      else -> Islands.controlBorder
    }
  val content =
    when {
      !enabled -> Islands.textDisabled
      default -> Islands.textOverAccent
      else -> Islands.text
    }
  Box(
    modifier
      .defaultMinSize(
        if (small) ButtonLook.smallMinWidth else ButtonLook.minWidth,
        (if (small) ButtonLook.smallHeight else ButtonLook.height).withLargerText(),
      )
      .drawBehind {
        if (!focused) return@drawBehind
        // DarculaButtonPainter: a 2 px ring in the focus color just outside the button.
        val ring = ButtonLook.focusWidth.toPx()
        drawRoundRect(
          Islands.focusBorder,
          topLeft = Offset(-ring / 2, -ring / 2),
          size = Size(size.width + ring, size.height + ring),
          cornerRadius = CornerRadius(ButtonLook.radius.toPx() + ring / 2),
          style = Stroke(ring),
        )
      }
      .background(background, shape)
      .border(1.dp, border, shape)
      .clickable(
        interactionSource = interaction,
        indication = null,
        enabled = enabled,
        onClick = onClick,
      )
      .padding(
        horizontal = if (small) ButtonLook.smallHorizontalPadding else ButtonLook.horizontalPadding,
      ),
    contentAlignment = Alignment.Center,
  ) {
    val style = if (small) fonts.label(content).copy(fontSize = 11.sp) else fonts.label(content)
    BasicText(text, Modifier.stringWidth(text, style), style = style, maxLines = 1)
  }
}

/** A button's width for a label [textWidth] wide: the 14 padding each side, at least 72. */
internal fun buttonWidth(textWidth: Dp): Dp =
  maxOf(ButtonLook.minWidth, textWidth + ButtonLook.horizontalPadding * 2)

/**
 * A message dialog button's width (`AlertDialog.createJButtonForAction`): [buttonWidth], then wider
 * so the text starts at least 20 from the button's edge. The client centres the text in the width
 * less the 3 right inset only (`UIUtil.getButtonTextHorizontalOffset`), so the offset it checks is
 * (width + 3 - text) / 2 here, without the insets. E.g. Cancel 42 → 80, Close and Stop 94 → 132,
 * Close and Keep Running 150 → 188, as JetBrains Client measured.
 */
internal fun alertButtonWidth(textWidth: Dp): Dp {
  val width = buttonWidth(textWidth)
  val offset = floor((width.value + 3 - textWidth.value) / 2)
  return width + (2 * maxOf(0f, 20 - offset)).dp
}

/** DarculaButtonUI and the Islands Dark theme (ManyIslandsDark.theme.json). */
private object ButtonLook {
  val radius = 4.dp // Button.arc 8, an arc diameter
  val minWidth = 72.dp // Button.minimumSize 72,28
  val height // Button.minimumSize 72,28; compact 72,24
    get() = Islands.byDensity(28.dp, 24.dp)

  val horizontalPadding = 14.dp // DarculaButtonUI.HORIZONTAL_PADDING
  val smallMinWidth = 68.dp
  val smallHeight = 24.dp
  val smallHorizontalPadding = 12.dp
  val focusWidth = 2.dp // DarculaUIUtil.BW (focus ring)
  val focusedBorder
    get() = Islands.color("Button.focusedBorderColor") // control-bg / dialog-bg

  val disabledBorder
    get() = Islands.color("Button.disabledBorderColor") // control-border-disabled
}
