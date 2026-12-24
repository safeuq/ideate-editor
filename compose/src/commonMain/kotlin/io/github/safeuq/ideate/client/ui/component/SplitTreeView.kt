package io.github.safeuq.ideate.client.ui.component

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.key
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.Dp
import io.github.safeuq.ideate.client.session.SplitTree

/**
 * The parts of [node], each drawn by [part], with dividers of [gap] between them. A split keeps its
 * place in the composition while its divider moves.
 */
@Composable
internal fun <P : Any> SplitTreeView(
  node: SplitTree<P>,
  onProportion: (divider: Pair<P, P>, proportion: Float) -> Unit,
  gap: Dp,
  modifier: Modifier = Modifier,
  part: @Composable (P, Modifier) -> Unit,
) {
  when (node) {
    is SplitTree.Part -> key(node.part) { part(node.part, modifier) }
    is SplitTree.Split ->
      key(node.divider) {
        SplitPane(
          node.stacked,
          node.proportion,
          onProportion = { onProportion(node.divider, it) },
          modifier,
          gap = gap,
          first = { SplitTreeView(node.first, onProportion, gap, Modifier.fillMaxSize(), part) },
          second = { SplitTreeView(node.second, onProportion, gap, Modifier.fillMaxSize(), part) },
        )
      }
  }
}
