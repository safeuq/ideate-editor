package io.github.safeuq.ideate.client.ui.component

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.jetbrains.rd.ide.model.KeyStrokeModel
import io.github.safeuq.ideate.client.IdeateBundle
import io.github.safeuq.ideate.client.session.KeyStrokes
import io.github.safeuq.ideate.client.ui.IS_MAC
import io.github.safeuq.ideate.client.ui.dialog.gestureText
import io.github.safeuq.ideate.client.ui.keymap.KeyStrokeText
import io.github.safeuq.ideate.client.ui.keymap.KeymapShortcut
import io.github.safeuq.ideate.client.ui.keymap.MouseStroke
import io.github.safeuq.ideate.client.ui.theme.ClientFonts
import io.github.safeuq.ideate.client.ui.theme.Islands
import io.github.safeuq.ideate.client.ui.theme.LocalClientFonts
import io.github.safeuq.ideate.client.ui.theme.medium
import io.github.safeuq.ideate.client.ui.theme.withLargerText

/** One piece of a row's shortcuts, as `ShortcutTextList`'s elements. */
internal sealed interface KeyCapElement {
  val width: Dp

  data class Cap(val text: String, override val width: Dp, val abbreviation: Boolean = false) :
    KeyCapElement

  /** "or" between two shortcuts, "or 2 more", "…". */
  data class Text(val text: String, override val width: Dp) : KeyCapElement

  data class Gap(override val width: Dp) : KeyCapElement
}

private val ONE_CHARACTER_WIDTH = 20.dp
private val TEXT_GAP = 4.dp
private val BETWEEN_CAPS = 3.dp
private val AROUND_OR = 8.dp

/**
 * `ShortcutTextList` for [shortcuts], then [abbreviations]: all of them when they fit [maxWidth];
 * else the first ones and "or 2 more"; "…" when not even one fits; nothing when that doesn't fit
 * either.
 */
internal fun keyCapElements(
  shortcuts: List<KeymapShortcut>,
  maxWidth: Dp,
  capTextWidth: (String) -> Dp,
  textWidth: (String) -> Dp,
  mac: Boolean = IS_MAC,
  abbreviations: Collection<String> = emptyList(),
): List<KeyCapElement> {
  val or = IdeateBundle.message("or.separator")
  val caps =
    shortcuts.map { shortcut ->
      buildList {
        shortcut.keyTexts(mac).forEachIndexed { position, text ->
          if (position > 0) add(KeyCapElement.Gap(BETWEEN_CAPS))
          val width =
            if (text.length == 1) ONE_CHARACTER_WIDTH else capTextWidth(text) + TEXT_GAP * 2
          add(KeyCapElement.Cap(text, width))
        }
      }
    } +
      abbreviations.map {
        listOf(KeyCapElement.Cap(it, capTextWidth(it) + TEXT_GAP * 2, abbreviation = true))
      }
  val blocks = caps.mapIndexed { index, block ->
    if (index == 0) block else listOf(KeyCapElement.Text(or, textWidth(or) + AROUND_OR * 2)) + block
  }
  if (blocks.flatten().width() <= maxWidth) return blocks.flatten()
  for (shown in blocks.size - 1 downTo 1) {
    val more = IdeateBundle.message("shortcuts.or.more", blocks.size - shown)
    val elements =
      blocks.take(shown).flatten() +
        KeyCapElement.Gap(AROUND_OR) +
        KeyCapElement.Text(more, textWidth(more))
    if (elements.width() <= maxWidth) return elements
  }
  val tiny = IdeateBundle.message("shortcuts.tiny.info")
  return listOf(KeyCapElement.Text(tiny, textWidth(tiny))).filter { it.width <= maxWidth }
}

internal fun List<KeyCapElement>.width(): Dp = fold(0.dp) { sum, element -> sum + element.width }

/** `getShortcutTexts`: one text per key, e.g. ⌥ ⌘ L, or Ctrl Alt L off a Mac. */
internal fun KeymapShortcut.keyTexts(mac: Boolean = IS_MAC): List<String> =
  when (this) {
    is KeymapShortcut.Keyboard ->
      listOfNotNull(model.firstKeyStroke, model.secondKeyStroke).flatMap { stroke ->
        val key = keyText(stroke, mac)
        modifierTexts(stroke, key, mac) + key
      }
    is KeymapShortcut.Gesture -> listOf(gestureText(this, mac))
    is KeymapShortcut.Mouse -> {
      val (modifiers, click) = mouseParts(mac)
      modifiers + click
    }
  }

/** `KeymapUtil.getShortcutText`: `⌥⌘L`, `⌘K, ⌘C`, `⌘Button 4 Click`. */
internal fun KeymapShortcut.text(mac: Boolean = IS_MAC): String =
  when (this) {
    is KeymapShortcut.Keyboard ->
      listOfNotNull(model.firstKeyStroke, model.secondKeyStroke).joinToString(", ") { stroke ->
        KeyStrokes.text(stroke, mac) ?: KeyStrokeText.toText(stroke)
      }
    is KeymapShortcut.Gesture -> gestureText(this, mac)
    is KeymapShortcut.Mouse -> {
      val (modifiers, click) = mouseParts(mac)
      if (mac) modifiers.joinToString("") + click else (modifiers + click).joinToString("+")
    }
  }

private fun keyText(stroke: KeyStrokeModel, mac: Boolean): String {
  val plain = KeyStrokeModel(stroke.keyChar, stroke.keyCode, 0, stroke.onKeyRelease)
  return KeyStrokes.text(plain, mac) ?: KeyStrokeText.toText(plain)
}

private fun modifierTexts(stroke: KeyStrokeModel, key: String, mac: Boolean): List<String> {
  val modifiers = KeyStrokes.text(stroke, mac)?.removeSuffix(key).orEmpty()
  return if (mac) modifiers.map(Char::toString) else modifiers.split('+').filter(String::isNotEmpty)
}

/**
 * `KeymapUtil.parseMouseShortcut` and `getMouseShortcutText`: `control alt button1 doubleClick` is
 * ⌃ ⌥ and "Double Click". `Force touch` is a `PressureShortcut`, which has only its name.
 */
private fun KeymapShortcut.Mouse.mouseParts(mac: Boolean): Pair<List<String>, String> {
  val words = keystroke.split(' ').filter(String::isNotEmpty)
  val button =
    words.firstNotNullOfOrNull { word ->
      word.takeIf { it.startsWith("button") }?.removePrefix("button")?.toIntOrNull()
    } ?: return emptyList<String>() to keystroke
  val double = words.any { it.equals("doubleClick", ignoreCase = true) }
  val modifierWords = words.filterNot {
    it.startsWith("button") || it.equals("doubleClick", ignoreCase = true)
  }
  val stroke = KeyStrokeText.parse((modifierWords + "A").joinToString(" "))
  val modifiers = stroke?.let { modifierTexts(it, "A", mac) }.orEmpty()
  val name =
    when (button) {
      1 -> ""
      2 -> IdeateBundle.message("mouse.button.middle")
      3 -> IdeateBundle.message("mouse.button.right")
      else -> IdeateBundle.message("mouse.button.other", button)
    }
  val click =
    if (button == MouseStroke.WHEEL_UP)
      IdeateBundle.message("mouse.wheel.rotate.up.shortcut.text", "")
    else if (button == MouseStroke.WHEEL_DOWN)
      IdeateBundle.message("mouse.wheel.rotate.down.shortcut.text", "")
    else if (double) IdeateBundle.message("mouse.double.click.shortcut.text", name)
    else IdeateBundle.message("mouse.click.shortcut.text", name)
  return modifiers to click
}

/** The caps' own font, `JBFont.medium().asBold()`. */
internal fun ClientFonts.keyCap(): TextStyle =
  medium(Islands.shortcutForeground).copy(fontWeight = FontWeight.SemiBold)

/** [elements] as `ShortcutTextList.draw` paints them: caps 18 high with corners of 8 across. */
@Composable
internal fun ShortcutKeyCaps(elements: List<KeyCapElement>, modifier: Modifier = Modifier) {
  val fonts = LocalClientFonts.current
  val shape = RoundedCornerShape(4.dp)
  val height = 18.dp.withLargerText()
  Row(modifier.height(height), verticalAlignment = Alignment.CenterVertically) {
    for (element in elements) when (element) {
      is KeyCapElement.Gap -> Spacer(Modifier.width(element.width))
      is KeyCapElement.Text ->
        Box(Modifier.width(element.width), Alignment.Center) {
          BasicText(element.text, style = fonts.medium(), maxLines = 1, softWrap = false)
        }
      is KeyCapElement.Cap ->
        Box(
          Modifier.width(element.width)
            .height(height)
            .background(
              if (element.abbreviation) Islands.abbreviationBackground
              else Islands.shortcutBackground,
              shape,
            )
            .border(
              1.dp,
              if (element.abbreviation) Islands.abbreviationBorder else Islands.shortcutBorder,
              shape,
            ),
          Alignment.Center,
        ) {
          val style = fonts.keyCap()
          BasicText(
            element.text,
            style =
              if (element.abbreviation) style.copy(color = Islands.abbreviationForeground)
              else style,
            maxLines = 1,
            softWrap = false,
          )
        }
    }
  }
}
