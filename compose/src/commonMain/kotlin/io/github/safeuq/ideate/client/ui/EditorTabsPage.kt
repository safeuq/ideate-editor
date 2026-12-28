package io.github.safeuq.ideate.client.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import io.github.safeuq.ideate.client.IdeateBundle
import io.github.safeuq.ideate.client.session.CloseButtonPosition
import io.github.safeuq.ideate.client.session.EditorTabsOptions
import io.github.safeuq.ideate.client.session.PopupRow
import io.github.safeuq.ideate.client.session.TAB_LIMITS
import io.github.safeuq.ideate.client.session.TabAfterClosing
import io.github.safeuq.ideate.client.session.TabPlacement
import io.github.safeuq.ideate.client.ui.component.CheckboxRow
import io.github.safeuq.ideate.client.ui.component.ComboBox
import io.github.safeuq.ideate.client.ui.component.RadioButtonRow
import io.github.safeuq.ideate.client.ui.component.TextField
import io.github.safeuq.ideate.client.ui.theme.Islands
import io.github.safeuq.ideate.client.ui.theme.LocalClientFonts
import io.github.safeuq.ideate.client.ui.theme.label
import io.github.safeuq.ideate.client.ui.theme.medium

/**
 * What the user changed on the Editor Tabs page, saved by OK or Apply. Each change is a step from
 * the options that count now, so one that changes elsewhere meanwhile (Project's Enable Preview
 * Tab) keeps its new value.
 */
internal class EditorTabsPageChanges {
  private var changes by
    mutableStateOf(emptyMap<String, (EditorTabsOptions) -> EditorTabsOptions>())

  /** As typed; null: not touched. */
  var limitText by mutableStateOf<String?>(null)

  /** `intTextField`'s check. */
  val isLimitValid: Boolean
    get() = limitText?.let { it.toIntOrNull() in TAB_LIMITS } != false

  /** [now] with the changes. A number out of range becomes the nearest one, as `bindIntText`. */
  fun shown(now: EditorTabsOptions): EditorTabsOptions {
    val limit = limitText?.toIntOrNull()?.coerceIn(TAB_LIMITS)
    return changes.values
      .fold(now) { options, change -> change(options) }
      .let { if (limit == null) it else it.copy(limit = limit) }
  }

  /** The last change under [name] counts. */
  fun change(name: String, step: (EditorTabsOptions) -> EditorTabsOptions) {
    changes = changes + (name to step)
  }

  fun isModified(now: EditorTabsOptions): Boolean =
    shown(now) != now || limitText.let { it != null && it != now.limit.toString() }

  fun apply(now: EditorTabsOptions, save: (EditorTabsOptions) -> Unit) {
    if (shown(now) != now) save(shown(now))
    reset()
  }

  fun reset() {
    changes = emptyMap()
    limitText = null
  }
}

/**
 * Settings | Editor | General | Editor Tabs (`EditorTabsConfigurable`). Without the options Ideate
 * doesn't have: tabs at the left or right, several rows, "Mark modified" and closing unchanged
 * files first (docs/plans/editor-tabs.md). The distances are JetBrains Client's (the same
 * document).
 */
@Composable
internal fun EditorTabsPage(now: EditorTabsOptions, changes: EditorTabsPageChanges) {
  val options = changes.shown(now)
  // `enabledIf` of the rows that say how the tabs look.
  val hasTabs = options.placement != TabPlacement.NONE
  @Composable
  fun checkbox(
    text: String,
    checked: Boolean,
    top: Dp,
    enabled: Boolean = true,
    change: (EditorTabsOptions, Boolean) -> EditorTabsOptions,
  ) =
    CheckboxRow(
      text,
      checked,
      Modifier.padding(start = 36.dp, top = top).heightIn(min = 25.dp),
      enabled = enabled,
    ) { on ->
      changes.change(text) { change(it, on) }
    }
  Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(bottom = 10.dp)) {
    Group(IdeateBundle.message("group.tab.appearance"), top = 11.dp) {
      val placements = TabPlacement.entries
      ComboBoxRow(
        IdeateBundle.message("combobox.editor.tab.placement"),
        placements.map { it.label() },
        placements.indexOf(options.placement),
        91.dp,
        top = 5.dp,
      ) { chosen ->
        changes.change("combobox.editor.tab.placement") {
          it.copy(placement = placements[chosen])
        }
      }
      // A label, not a choice of its own, as long as there is no "Multiple rows".
      BasicText(
        IdeateBundle.message("radio.one.row"),
        Modifier.padding(start = 40.dp, top = 9.dp, end = 16.dp, bottom = 4.dp),
        style = LocalClientFonts.current.label(labelColor(hasTabs)),
      )
      for (squeezes in listOf(false, true)) RadioButtonRow(
        if (squeezes) IdeateBundle.message("radio.squeeze.tabs")
        else IdeateBundle.message("radio.scroll.tabs.panel"),
        options.squeezes == squeezes,
        Modifier.padding(start = 60.dp, bottom = 4.dp).heightIn(min = 25.dp),
        enabled = hasTabs,
      ) {
        changes.change("radio.one.row") { it.copy(squeezes = squeezes) }
      }
      checkbox(
        IdeateBundle.message("checkbox.show.pinned.tabs.in.a.separate.row"),
        options.separatesPinned,
        8.dp,
        hasTabs,
      ) { it, on ->
        it.copy(separatesPinned = on)
      }
      checkbox(
        IdeateBundle.message("checkbox.show.file.icon.in.editor.tabs"),
        options.showsFileIcon,
        4.dp,
        hasTabs,
      ) { it, on ->
        it.copy(showsFileIcon = on)
      }
      checkbox(
        IdeateBundle.message("checkbox.show.file.extension.in.editor.tabs"),
        options.showsExtension,
        4.dp,
        hasTabs,
      ) { it, on ->
        it.copy(showsExtension = on)
      }
      checkbox(
        IdeateBundle.message("checkbox.show.directory.for.non.unique.files"),
        options.showsDirectory,
        4.dp,
        hasTabs,
      ) { it, on ->
        it.copy(showsDirectory = on)
      }
      checkbox(
        IdeateBundle.message("checkbox.show.tabs.tooltips"),
        options.showsTooltip,
        4.dp,
        hasTabs,
      ) { it, on ->
        it.copy(showsTooltip = on)
      }
      val positions = CloseButtonPosition.entries
      ComboBoxRow(
        IdeateBundle.message("tabs.close.button.placement") + ":",
        positions.map { it.label() },
        positions.indexOf(options.closeButton),
        86.dp,
        top = 13.dp,
        enabled = hasTabs,
      ) { chosen ->
        changes.change("tabs.close.button.placement") {
          it.copy(closeButton = positions[chosen])
        }
      }
    }
    Group(IdeateBundle.message("group.tab.order"), top = 29.dp) {
      checkbox(
        IdeateBundle.message("checkbox.sort.tabs.alphabetically"),
        options.sortsAlphabetically,
        8.dp,
      ) { it, on ->
        it.withSorting(on)
      }
      checkbox(
        IdeateBundle.message("checkbox.open.new.tabs.at.the.end"),
        options.opensAtTheEnd,
        4.dp,
      ) { it, on ->
        it.copy(opensAtTheEnd = on)
      }
    }
    Group(IdeateBundle.message("group.tab.opening.policy"), top = 28.dp) {
      checkbox(IdeateBundle.message("checkbox.smart.tab.preview"), options.opensPreviews, 8.dp) {
        it,
        on ->
        it.copy(opensPreviews = on)
      }
      BasicText(
        IdeateBundle.message("checkbox.smart.tab.preview.inline.help"),
        Modifier.padding(start = 64.dp, top = 2.dp, end = 16.dp).widthIn(max = 560.dp),
        style = LocalClientFonts.current.medium(Islands.contextHelpForeground),
      )
    }
    Group(IdeateBundle.message("group.tab.closing.policy"), top = 34.dp) {
      Row(
        Modifier.padding(start = 40.dp, top = 9.dp),
        verticalAlignment = Alignment.CenterVertically,
      ) {
        BasicText(
          IdeateBundle.message("editbox.tab.limit"),
          Modifier.padding(end = 3.dp),
          style = LocalClientFonts.current.label(),
        )
        Box(Modifier.padding(3.dp).width(44.dp)) {
          TextField(
            changes.limitText ?: options.limit.toString(),
            { changes.limitText = it },
            error = !changes.isLimitValid,
          )
        }
      }
      BasicText(
        IdeateBundle.message("label.when.closing.active.editor"),
        Modifier.padding(start = 40.dp, top = 9.dp, end = 16.dp, bottom = 4.dp),
        style = LocalClientFonts.current.label(),
      )
      for (choice in TabAfterClosing.entries) RadioButtonRow(
        when (choice) {
          TabAfterClosing.LEFT -> IdeateBundle.message("radio.activate.left.neighbouring.tab")
          TabAfterClosing.RIGHT -> IdeateBundle.message("radio.activate.right.neighbouring.tab")
          TabAfterClosing.LAST_USED ->
            IdeateBundle.message("radio.activate.most.recently.opened.tab")
        },
        options.afterClosing == choice,
        Modifier.padding(start = 60.dp, bottom = 4.dp).heightIn(min = 25.dp),
      ) {
        changes.change("label.when.closing.active.editor") { it.copy(afterClosing = choice) }
      }
    }
  }
}

/** A label and its combo box; [onChoose] gets the row's index. */
@Composable
private fun ComboBoxRow(
  label: String,
  choices: List<String>,
  selected: Int,
  width: Dp,
  top: Dp,
  enabled: Boolean = true,
  onChoose: (Int) -> Unit,
) =
  Row(
    Modifier.padding(start = 40.dp, top = top),
    verticalAlignment = Alignment.CenterVertically,
  ) {
    BasicText(
      label,
      Modifier.padding(end = 3.dp),
      style = LocalClientFonts.current.label(labelColor(enabled)),
    )
    ComboBox(
      choices[selected],
      width,
      rows = { choices.map { PopupRow(null, it) } },
      selected = { selected },
      enabled = enabled,
      onChoose = onChoose,
    )
  }

private fun labelColor(enabled: Boolean) = if (enabled) Islands.text else Islands.textDisabled

/** `Panel.group`: a `TitledSeparator` and the rows under it. */
@Composable
private fun Group(title: String, top: Dp, content: @Composable ColumnScope.() -> Unit) = Column {
  Row(
    Modifier.padding(start = 16.dp, top = top, end = 16.dp).heightIn(min = 17.dp),
    verticalAlignment = Alignment.CenterVertically,
  ) {
    BasicText(title, style = LocalClientFonts.current.label())
    Box(
      Modifier.padding(start = 6.dp).fillMaxWidth().height(1.dp).background(Islands.borders),
    )
  }
  content()
}

/** `EditorTabPlacement.asTabPlacement`. */
private fun TabPlacement.label() =
  when (this) {
    TabPlacement.TOP -> IdeateBundle.message("combobox.tab.placement.top")
    TabPlacement.BOTTOM -> IdeateBundle.message("combobox.tab.placement.bottom")
    TabPlacement.NONE -> IdeateBundle.message("combobox.tab.placement.none")
  }

private fun CloseButtonPosition.label() =
  when (this) {
    CloseButtonPosition.LEFT -> IdeateBundle.message("combobox.tab.placement.left")
    CloseButtonPosition.RIGHT -> IdeateBundle.message("combobox.tab.placement.right")
    CloseButtonPosition.NONE -> IdeateBundle.message("combobox.tab.placement.none")
  }
