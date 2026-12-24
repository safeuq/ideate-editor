package io.github.safeuq.ideate.client.ui.component

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.key
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp
import io.github.safeuq.ideate.client.session.SplitTree

/**
 * The parts of [node], each drawn by [part], with dividers of [gap] between them. A split keeps its
 * place in the composition while its divider moves.
 *
 * [isStacked]: every split is drawn one above the other, where there is no room side by side. With
 * [only] that part alone is seen; the others keep their state and their size.
 */
@Composable
internal fun <P : Any> SplitTreeView(
  node: SplitTree<P>,
  onProportion: (divider: Pair<P, P>, proportion: Float) -> Unit,
  gap: Dp,
  modifier: Modifier = Modifier,
  gapColor: Color = paneGapColor(),
  isStacked: Boolean = false,
  only: P? = null,
  part: @Composable (P, Modifier) -> Unit,
) {
  val half: @Composable (SplitTree<P>) -> Unit = {
    SplitTreeView(it, onProportion, gap, Modifier.fillMaxSize(), gapColor, isStacked, only, part)
  }
  when (node) {
    is SplitTree.Part -> key(node.part) { part(node.part, modifier) }
    is SplitTree.Split ->
      key(node.divider) {
        SplitPane(
          node.stacked || isStacked,
          node.proportion,
          onProportion = { onProportion(node.divider, it) },
          modifier,
          gap = gap,
          gapColor = gapColor,
          only = only?.let { if (it in node.first.parts()) SplitSide.FIRST else SplitSide.SECOND },
          first = { half(node.first) },
          second = { half(node.second) },
        )
      }
  }
}
