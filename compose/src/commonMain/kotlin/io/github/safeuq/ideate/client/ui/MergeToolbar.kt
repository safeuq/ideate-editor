package io.github.safeuq.ideate.client.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.intellij.diff.util.ThreeSide
import io.github.safeuq.ideate.client.IdeateBundle
import io.github.safeuq.ideate.client.session.MergeState
import io.github.safeuq.ideate.client.ui.component.IconButton
import io.github.safeuq.ideate.client.ui.component.IconButtonLook
import io.github.safeuq.ideate.client.ui.component.disabledIconFilter
import io.github.safeuq.ideate.client.ui.theme.Islands
import io.github.safeuq.ideate.client.ui.theme.LocalClientFonts
import io.github.safeuq.ideate.client.ui.theme.label
import io.github.safeuq.ideate.client.ui.theme.medium

/**
 * The toolbar over the three texts (`MergeThreesideViewer.createToolbarActions`), measured in
 * JetBrains Client (docs/plans/merge-window.md, "The toolbar"). Without the comparison, folding and
 * settings buttons. [reset] asks before it takes back what was chosen. [isStacked]: the label is
 * left out, and [MergeDifferenceBar] has the previous and next buttons and the status.
 */
@Composable
internal fun MergeToolbar(
  round: MergeRound,
  enabled: Boolean,
  isStacked: Boolean,
  reset: () -> Unit,
) {
  // Read, so that each change of the result or its caret shows.
  round.revision
  val state = round.state
  val model = round.model
  DiffToolbarPanel(7.dp) {
    if (!isStacked) {
      DifferenceButtons(round, enabled)
      ToolbarLine()
      BasicText(
        IdeateBundle.message("merge.apply.non.conflicting"),
        Modifier.padding(end = 3.dp),
        style = LocalClientFonts.current.medium(),
        maxLines = 1,
      )
    }
    @Composable
    fun apply(side: ThreeSide, icon: String, text: String) =
      IconTextButton(icon, text, enabled && model.hasNonConflicting(side)) {
        round.actOnAll { applyNonConflicting(side) }
      }
    apply(
      ThreeSide.LEFT,
      "expui/diff/applyNotConflictsLeft.svg",
      IdeateBundle.message("merge.apply.left"),
    )
    Spacer(Modifier.width(4.dp))
    apply(
      ThreeSide.BASE,
      "expui/diff/applyNotConflicts.svg",
      IdeateBundle.message("merge.apply.all"),
    )
    Spacer(Modifier.width(4.dp))
    apply(
      ThreeSide.RIGHT,
      "expui/diff/applyNotConflictsRight.svg",
      IdeateBundle.message("merge.apply.right"),
    )
    ToolbarLine()
    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
      IconButton(
        "expui/diff/magicResolveToolbar.svg",
        IdeateBundle.message("merge.resolve.all"),
        { round.actOnAll { resolveAll() } },
        enabled = enabled && model.canResolveAny,
      )
      IconButton(
        "expui/diff/revert@14x14.svg",
        IdeateBundle.message("merge.reset"),
        reset,
        enabled = enabled && state.changes.any { it.isResolved },
        iconSize = 14.dp,
      )
    }
    if (!isStacked) {
      Spacer(Modifier.weight(1f))
      MergeStatus(state)
    }
  }
}

/** Below the stacked texts: the previous and the next difference, and how many are left. */
@Composable
internal fun MergeDifferenceBar(round: MergeRound, enabled: Boolean) {
  round.revision
  Row(
    Modifier.fillMaxWidth().height(40.dp).padding(horizontal = 16.dp),
    Arrangement.SpaceBetween,
    Alignment.CenterVertically,
  ) {
    DifferenceButtons(round, enabled)
    MergeStatus(round.state)
  }
}

@Composable
private fun DifferenceButtons(round: MergeRound, enabled: Boolean) =
  DifferenceButtons({ enabled && round.hasDifference(it) }, { round.nextDifference(it) })

/**
 * Previous and next difference (`DiffPreviousDifferenceAction`, `DiffNextDifferenceAction`), off
 * where [has] says there is none.
 */
@Composable
internal fun DifferenceButtons(
  has: (forward: Boolean) -> Boolean,
  goTo: (forward: Boolean) -> Unit,
) =
  Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
    IconButton(
      "expui/general/up.svg",
      IdeateBundle.message("merge.previous"),
      { goTo(false) },
      enabled = has(false),
    )
    IconButton(
      "expui/general/down.svg",
      IdeateBundle.message("merge.next"),
      { goTo(true) },
      enabled = has(true),
    )
  }

/**
 * The panel of a diff's and the merge window's toolbar, measured in docs/plans/diff-viewer.md,
 * issues 1016 and 1027: round and [inset] from the edges in the Islands themes
 * (`DiffToolbarIslandPanelUI`), a flat row in the others (`DiffToolbarPlainPanelUI`).
 */
@Composable
internal fun DiffToolbarPanel(inset: Dp, content: @Composable RowScope.() -> Unit) {
  val shape = RoundedCornerShape(5.dp)
  val border = Islands.color("Borders.color")
  val look =
    if (Islands.isIslands)
      Modifier.padding(start = inset, top = 2.dp, end = inset)
        .height(40.dp)
        .background(Islands.color("Editor.SearchField.background"), shape)
        .border(1.dp, Islands.color("Editor.SearchField.borderColor") { border }, shape)
        .padding(horizontal = 9.dp)
    else
      Modifier.height(34.dp)
        .background(Islands.color("Panel.background"))
        .padding(horizontal = inset + 3.dp)
  Row(
    Modifier.fillMaxWidth().then(look),
    verticalAlignment = Alignment.CenterVertically,
    content = content,
  )
}

/** `MyMergeStatusPanel`: green with a tick when nothing is left. */
@Composable
private fun MergeStatus(state: MergeState) =
  Row(verticalAlignment = Alignment.CenterVertically) {
    val isDone = state.changesLeft == 0
    if (isDone)
      LocalIcons.current.painter("expui/general/greenCheckmark.svg")?.let {
        Image(it, null, Modifier.padding(end = 4.dp).size(IconButtonLook.iconSize))
      }
    BasicText(
      IdeateBundle.message(
        "merge.status",
        state.changesLeft - state.conflictsLeft,
        state.conflictsLeft,
      ),
      style =
        LocalClientFonts.current.label(
          if (isDone) Islands.color("VersionControl.Merge.Status.NoConflicts.foreground")
          else Islands.text,
        ),
      maxLines = 1,
    )
  }

/** `ActionToolbarImpl`'s separator. */
@Composable
private fun ToolbarLine() =
  Box(
    Modifier.padding(horizontal = 5.dp).size(1.dp, 20.dp).background(Islands.toolbarSeparator),
  )

/** `ActionButtonWithText` with `USE_SMALL_FONT_IN_TOOLBAR`. */
@Composable
private fun IconTextButton(icon: String, text: String, enabled: Boolean, onClick: () -> Unit) {
  val interaction = remember { MutableInteractionSource() }
  val isHovered by interaction.collectIsHoveredAsState()
  val isPressed by interaction.collectIsPressedAsState()
  Row(
    Modifier.height(IconButtonLook.size)
      .background(
        when {
          !enabled -> Color.Transparent
          isPressed -> IconButtonLook.pressedBackground
          isHovered -> IconButtonLook.hoverBackground
          else -> Color.Transparent
        },
        IconButtonLook.shape,
      )
      .hoverable(interaction)
      // As [IconButton]: a click doesn't take the keys from the texts.
      .focusProperties { canFocus = false }
      .clickable(interaction, indication = null, enabled = enabled, onClick = onClick)
      .padding(horizontal = 4.dp),
    Arrangement.spacedBy(2.dp),
    Alignment.CenterVertically,
  ) {
    LocalIcons.current.painter(icon)?.let {
      Image(
        it,
        null,
        Modifier.size(IconButtonLook.iconSize),
        colorFilter = disabledIconFilter.takeIf { !enabled },
      )
    }
    BasicText(
      text,
      style = LocalClientFonts.current.medium(if (enabled) Islands.text else Islands.textDisabled),
      maxLines = 1,
    )
  }
}
