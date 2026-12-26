package io.github.safeuq.ideate.client.ui.component

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.safeuq.ideate.client.IdeateBundle
import io.github.safeuq.ideate.client.session.PopupList
import io.github.safeuq.ideate.client.session.PopupRow
import io.github.safeuq.ideate.client.ui.DropDownPosition
import io.github.safeuq.ideate.client.ui.LocalIcons
import io.github.safeuq.ideate.client.ui.popup.ClientListPopupView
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
 * IntelliJ's `JBOptionButton` (`DarculaOptionButtonUI`, measured in docs/plans/dialog-look.md): a
 * button with an arrow that shows [options], variants of its own action, in a list. It is one stop
 * for Tab; Down opens the list too. The [default] one is filled.
 */
@Composable
internal fun OptionButton(
  text: String,
  options: List<PopupRow>,
  modifier: Modifier = Modifier,
  enabled: Boolean = true,
  default: Boolean = false,
  onClick: () -> Unit,
) = Button(text, onClick, modifier, enabled, default, options = options)

/** Only the arrow of an [OptionButton], for [options] that have no button of their own. */
@Composable
internal fun ArrowButton(
  options: List<PopupRow>,
  modifier: Modifier = Modifier,
  list: MutableState<Boolean> = remember { mutableStateOf(false) },
  /** The backend keeps the focus: whether it is on the arrow. Null: Compose has it. */
  focusShown: Boolean? = null,
) {
  ButtonFrame(
    { list.value = true },
    modifier.opensWithDown(list).width(ButtonLook.arrowWidth).semantics {
      contentDescription = IdeateBundle.message("option.button.arrow")
    },
    minWidth = ButtonLook.arrowWidth,
    focusShown = focusShown,
  ) {
    Arrow(Islands.text)
    OptionList(options, list)
  }
}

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
  options: List<PopupRow>? = null,
) {
  val fonts = LocalClientFonts.current
  val content =
    when {
      !enabled -> Islands.textDisabled
      default -> Islands.textOverAccent
      else -> Islands.text
    }
  val list = remember { mutableStateOf(false) }
  ButtonFrame(
    onClick,
    if (options == null) modifier else modifier.opensWithDown(list),
    enabled,
    default,
    small,
    minWidth =
      when {
        options != null -> ButtonLook.minWidth + optionArrowWidth
        small -> ButtonLook.smallMinWidth
        else -> ButtonLook.minWidth
      },
  ) {
    val style = if (small) fonts.label(content).copy(fontSize = 11.sp) else fonts.label(content)
    val label =
      @Composable {
        BasicText(
          text,
          Modifier.padding(
              horizontal =
                if (small) ButtonLook.smallHorizontalPadding else ButtonLook.horizontalPadding,
            )
            .stringWidth(text, style),
          style = style,
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
        )
      }
    if (options == null) label()
    else {
      Row(verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.weight(1f).padding(end = 3.dp), contentAlignment = Alignment.Center) {
          label()
        }
        val separator =
          if (default && enabled) Islands.color("Button.Split.default.separatorColor")
          else Islands.controlBorder
        Box(
          Modifier.size(ButtonLook.arrowWidth, ButtonLook.height.withLargerText())
            .drawBehind {
              val inset = 4.dp.toPx()
              drawRect(
                separator,
                Offset(0f, inset),
                Size(1.dp.toPx(), size.height - inset * 2),
              )
            }
            .focusProperties { canFocus = false }
            .clickable(
              remember { MutableInteractionSource() },
              indication = null,
              enabled = enabled,
              role = Role.DropdownList,
            ) {
              list.value = true
            }
            .semantics { contentDescription = IdeateBundle.message("option.button.arrow") },
          contentAlignment = Alignment.Center,
        ) {
          Arrow(content)
        }
      }
      OptionList(options, list)
    }
  }
}

/** Down opens the [list], as `BasicOptionButtonUI.installPopup` registers it. */
private fun Modifier.opensWithDown(list: MutableState<Boolean>) = onKeyEvent { event ->
  val down = event.key == Key.DirectionDown
  if (down && event.type == KeyEventType.KeyDown) list.value = true
  down
}

/** `General.ChevronDown` in [color], as `Button.Split.default.iconColor` colours it. */
@Composable
private fun Arrow(color: Color) {
  LocalIcons.current.painter("expui/general/chevronDown.svg")?.let {
    Image(it, null, Modifier.size(16.dp), colorFilter = ColorFilter.tint(color))
  }
}

/** [options] under the button around it, 9 lower, at least as wide; over it without room. */
@Composable
private fun BoxScope.OptionList(options: List<PopupRow>, open: MutableState<Boolean>) {
  if (!open.value) return
  val density = LocalDensity.current
  var width by remember { mutableStateOf(0.dp) }
  Box(Modifier.matchParentSize().onSizeChanged { width = with(density) { it.width.toDp() } }) {
    val gap = with(density) { ButtonLook.listGap.roundToPx() }
    AppPopup(
      remember(gap) { DropDownPosition(beside = false, gap = gap) },
      onDismissRequest = { open.value = false },
    ) {
      val list = remember { PopupList(options, listPopup = true) }
      ClientListPopupView(
        list,
        onChoose = { row ->
          open.value = false
          row.onChoose?.invoke()
        },
        onCancel = { open.value = false },
        minimumWidth = width,
      )
    }
  }
}

/** `DarculaButtonPainter`: one fill, one border and one focus ring around [content]. */
@Composable
private fun ButtonFrame(
  onClick: () -> Unit,
  modifier: Modifier,
  enabled: Boolean = true,
  default: Boolean = false,
  small: Boolean = false,
  minWidth: Dp = ButtonLook.minWidth,
  focusShown: Boolean? = null,
  content: @Composable BoxScope.() -> Unit,
) {
  val interaction = remember { MutableInteractionSource() }
  val hasFocus by interaction.collectIsFocusedAsState()
  val focused = focusShown ?: hasFocus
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
  Box(
    modifier
      .defaultMinSize(
        minWidth,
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
      .then(if (focusShown == null) Modifier else Modifier.focusProperties { canFocus = false })
      .clickable(
        interactionSource = interaction,
        indication = null,
        enabled = enabled,
        onClick = onClick,
      ),
    contentAlignment = Alignment.Center,
    content = content,
  )
}

/** What an [OptionButton] is wider than the same button without options: 3 and the arrow's 28. */
internal val optionArrowWidth = 3.dp + ButtonLook.arrowWidth

/** An [ArrowButton]'s width. */
internal val arrowButtonWidth = ButtonLook.arrowWidth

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

  val arrowWidth = 28.dp // Component.arrowAreaWidth
  val listGap = 9.dp // JBOptionButton.showPopupYOffset 6 and the button's 3 inset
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
