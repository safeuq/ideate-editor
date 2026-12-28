package io.github.safeuq.ideate.client.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.round
import androidx.compose.ui.window.PopupPositionProvider
import io.github.safeuq.ideate.client.IdeateBundle
import io.github.safeuq.ideate.client.session.PopupList
import io.github.safeuq.ideate.client.session.PopupRow
import io.github.safeuq.ideate.client.ui.component.AppPopup
import io.github.safeuq.ideate.client.ui.component.keep
import io.github.safeuq.ideate.client.ui.keymap.KeymapManager
import io.github.safeuq.ideate.client.ui.popup.ClientListPopupView
import io.github.safeuq.ideate.client.ui.popup.MouseMoves
import io.github.safeuq.ideate.client.ui.theme.HIGH_CONTRAST
import io.github.safeuq.ideate.client.ui.theme.IdeScale
import io.github.safeuq.ideate.client.ui.theme.LafManager
import io.github.safeuq.ideate.client.ui.theme.QuickChangeLookAndFeel
import kotlinx.coroutines.delay

/** One list of [QuickSwitchScheme]. */
internal class SchemeStep(
  val title: String,
  val list: PopupList,
  /** What the row at the same place in [list] does. */
  val choices: List<() -> Unit>,
  /** Runs when a row has been selected for half a second. */
  val preview: ((index: Int) -> Unit)? = null,
  /** Runs when the list closes without a choice. */
  val cancelled: () -> Unit = {},
)

/**
 * In the middle of the window. After a zoom the row under the pointer is still under it, so the
 * pointer doesn't select another one (`QuickChangeIdeScaleAction.PopupSession`).
 */
internal class ZoomedUnderPointer : PopupPositionProvider {
  /** The pointer in the list; the list's place and the zoom when it was there. */
  private class Seen(val pointer: Offset, val place: IntOffset, val factor: Float)

  private var seen: Seen? = null
  private var place = IntOffset.Zero

  /** The pointer moved to [pointer] in the list, or left it: null. */
  fun pointerAt(pointer: Offset?) {
    seen = pointer?.let { Seen(it, place, IdeScale.factor) }
  }

  override fun calculatePosition(
    anchorBounds: IntRect,
    windowSize: IntSize,
    layoutDirection: LayoutDirection,
    popupContentSize: IntSize,
  ): IntOffset {
    val kept = seen?.let { it.place - (it.pointer * (IdeScale.factor / it.factor - 1)).round() }
    return (kept?.let { windowSize.keep(it.x, it.y, popupContentSize) }
        ?: CenteredInWindow.calculatePosition(
          anchorBounds,
          windowSize,
          layoutDirection,
          popupContentSize,
        ))
      .also { place = it }
  }
}

/**
 * IntelliJ's `QuickChangeSchemesAction` (Quick Switch Scheme, ⌃`): a numbered list of what can be
 * switched, then the list of the chosen one, as each of its `QuickSwitchSchemeAction`s opens. Theme
 * (`QuickChangeLookAndFeel`) Keymap (`QuickChangeKeymapAction`) and Zoom only; the others and the
 * rows for plugins are left out (docs/plans/frontend-actions.md).
 */
class QuickSwitchScheme(private val openKeymapSettings: () -> Unit) {
  internal var step by mutableStateOf<SchemeStep?>(null)
    private set

  fun perform(actionId: String): Boolean {
    val list =
      when (actionId) {
        "QuickChangeScheme" -> ::schemes
        "SwitchIdeScaleAction" -> ::zooms
        THEME -> ::themes
        KEYMAP -> ::keymaps
        else -> return false
      }
    close()
    step = list()
    return true
  }

  fun choose(row: PopupRow) {
    val chosenFrom = step ?: return
    step = null
    chosenFrom.choices[chosenFrom.list.rows.indexOf(row)]()
  }

  fun close() {
    step?.cancelled?.invoke()
    step = null
  }

  private fun schemes(): SchemeStep {
    val rows =
      listOf(
        // QuickChangeLookAndFeel.isEnabled: not while the theme follows the system's.
        PopupRow(
          null,
          IdeateBundle.message("quick.switch.theme"),
          number = "1",
          enabled = !LafManager.autodetect,
        ),
        PopupRow(null, IdeateBundle.message("quick.switch.keymap"), number = "2"),
        PopupRow(null, IdeateBundle.message("quick.switch.zoom"), number = "3"),
      )
    return SchemeStep(
      IdeateBundle.message("quick.switch.title"),
      PopupList(rows, listPopup = true, searchEnabled = true),
      listOf({ step = themes() }, { step = keymaps() }, { step = zooms() }),
    )
  }

  private fun themes(): SchemeStep {
    val initial = LafManager.currentTheme
    val themes = LafManager.themes
    val rows = themes.mapIndexed { index, theme ->
      // High Contrast ends the Islands themes' group (ThemeListProviderImpl).
      val startsGroup = index > 0 && themes[index - 1] == HIGH_CONTRAST
      PopupRow(null, theme.name, header = "".takeIf { startsGroup }, number = numberOf(index))
    }
    return SchemeStep(
      IdeateBundle.message("quick.switch.theme"),
      PopupList(rows, listPopup = true, searchEnabled = true).also {
        it.selected = themes.indexOf(initial)
      },
      themes.map { { QuickChangeLookAndFeel.switchLafAndUpdateUI(it) } },
      // `ide.instant.theme.switch`, on by default.
      preview = { themes.getOrNull(it)?.let(QuickChangeLookAndFeel::switchLafAndUpdateUI) },
      cancelled = { QuickChangeLookAndFeel.switchLafAndUpdateUI(initial) },
    )
  }

  /** `QuickChangeIdeScaleAction`: the zoom of the selected row shows, Escape takes it back. */
  private fun zooms(): SchemeStep {
    val initial = IdeScale.percent
    return SchemeStep(
      IdeateBundle.message("quick.switch.zoom"),
      PopupList(
          IdeScale.STEPS.map { PopupRow(null, "$it%") },
          listPopup = true,
          searchEnabled = true,
        )
        .also { it.selected = IdeScale.STEPS.indexOf(initial) },
      IdeScale.STEPS.map { { IdeScale.zoomTo(it) } },
      preview = { IdeScale.STEPS.getOrNull(it)?.let(IdeScale::zoomTo) },
      cancelled = { IdeScale.zoomTo(initial) },
    )
  }

  private fun keymaps(): SchemeStep {
    val current = KeymapManager.activeKeymap
    val keymaps = KeymapManager.popupKeymaps()
    val rows = keymaps.mapIndexed { index, keymap ->
      PopupRow(
        CURRENT_ICON.takeIf { keymap == current },
        keymap.presentableName(),
        number = numberOf(index),
      )
    }
    val configure =
      PopupRow(
        null,
        IdeateBundle.message("quick.switch.configure.keymap"),
        header = "",
        number = numberOf(rows.size),
      )
    return SchemeStep(
      IdeateBundle.message("quick.switch.keymap"),
      PopupList(rows + configure, listPopup = true, searchEnabled = true).also { list ->
        // DEFAULT_PRESELECT_ACTION: the first one that isn't the current one.
        list.selected = list.rows.indexOfFirst { it.iconPath == null }
      },
      keymaps.map { { KeymapManager.setActiveKeymap(it) } } + openKeymapSettings,
    )
  }

  internal companion object {
    /** `QuickChangeLookAndFeel` and `QuickChangeKeymapAction`: their list alone. */
    const val THEME = "ChangeLaf"
    const val KEYMAP = "ChangeKeymap"

    /** `AllIcons.Actions.Forward`. */
    private const val CURRENT_ICON = "expui/general/right.svg"

    /** `ActionStepBuilder`: 1 to 9, then 0; the rest keep the column empty. */
    private fun numberOf(index: Int): String = if (index < 10) "${(index + 1) % 10}" else ""
  }
}

/** The open list of [host], in the middle of the window (`showCenteredInCurrentWindow`). */
@Composable
fun QuickSwitchSchemePopup(host: QuickSwitchScheme) {
  val step = host.step ?: return
  key(step) {
    LaunchedEffect(step.list.selected) {
      delay(PREVIEW_DELAY)
      step.preview?.invoke(step.list.selected)
    }
    val position = remember { ZoomedUnderPointer() }
    val mouse = remember { MouseMoves(position::pointerAt) }
    AppPopup(position, onDismissRequest = host::close) {
      Box(mouse.modifier) {
        ClientListPopupView(
          step.list,
          onChoose = host::choose,
          onCancel = host::close,
          title = step.title,
        )
      }
    }
  }
}

/** `QuickChangeLookAndFeelService.preparePopup`'s delay before it shows the selected theme. */
private const val PREVIEW_DELAY = 500L
