package io.github.safeuq.ideate.client.desktop

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsOwner
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.hasTestTag

/**
 * The tag `LuxPaneView` puts on the pane its backend-painted panel renders into
 * (compose/src/commonMain/kotlin/io/github/safeuq/ideate/client/ui/lux/LuxDialogView.kt, the `Box`
 * in `LuxPaneView`). The backend paints a tool window's toolbar as pixels of that pane's bitmap, so
 * the live tests click at the pane's top-left plus a fixed offset instead of fixed window pixels
 * (docs/plans/regression-tests.md, addendum of 2026-12-09).
 */
internal const val LUX_PANE_TAG = "LuxPane"

/**
 * The point [offsetX] × [offsetY] logical px from the top-left of the largest pane tagged
 * [LUX_PANE_TAG] — the pane under test, as several can be composed at once (Project, Run, a diff).
 * [owners] is the `ComposeWindow`'s semantics tree; its bounds are in physical pixels, so the
 * pane's top-left is divided by the pane's own layout density (`layoutInfo.density`) to land in the
 * logical coordinates the input events use.
 */
internal fun panePoint(
  owners: Collection<SemanticsOwner>,
  offsetX: Float,
  offsetY: Float,
): Offset {
  val panes = owners.flatMap { owner -> taggedPanes(owner.rootSemanticsNode) }
  val pane =
    panes.maxByOrNull { it.boundsInRoot.width * it.boundsInRoot.height }
      ?: error("no pane tagged \"$LUX_PANE_TAG\" in ${owners.size} semantics owner(s)")
  val density = pane.layoutInfo.density.density
  val topLeft = Offset(pane.boundsInRoot.left / density, pane.boundsInRoot.top / density)
  return topLeft + Offset(offsetX, offsetY)
}

/**
 * [panePoint] for a Compose test: the panes of the test's composition, found by the tag. The test
 * harness composes at density 1, so no scale conversion is needed here.
 */
internal fun ComposeUiTest.panePoint(offsetX: Float, offsetY: Float): Offset {
  val nodes = onAllNodes(hasTestTag(LUX_PANE_TAG)).fetchSemanticsNodes()
  val pane =
    nodes.maxByOrNull { it.boundsInRoot.width * it.boundsInRoot.height }
      ?: error("no pane tagged \"$LUX_PANE_TAG\" in the composition")
  return Offset(pane.boundsInRoot.left + offsetX, pane.boundsInRoot.top + offsetY)
}

/**
 * The centre of the first node under [owners]' semantics trees whose text is exactly [text], in the
 * logical coordinates the input events use (the node's own layout density converts its
 * physical-pixel bounds). For a control the backend paints that nevertheless carries semantics —
 * the Project tool window's title, say.
 */
internal fun nodePoint(owners: Collection<SemanticsOwner>, text: String): Offset {
  val matches =
    owners
      .flatMap { owner -> allNodes(owner.rootSemanticsNode) }
      .filter { node ->
        node.config.contains(SemanticsProperties.Text) &&
          node.config.get(SemanticsProperties.Text).any { it.text == text }
      }
  val node = matches.firstOrNull() ?: error("no semantics node with the text \"$text\"")
  val density = node.layoutInfo.density.density
  val bounds = node.boundsInRoot
  return Offset(
    (bounds.left + bounds.width / 2) / density,
    (bounds.top + bounds.height / 2) / density,
  )
}

/**
 * The centre of the tool window bar's button whose content description is [name], in the logical
 * coordinates the input events use, or null if the bar has not listed it yet. The main toolbar has
 * a Run and a Build button too, so — as `RunTabsLiveTest`'s `stripeIndex` does — the bar is the
 * node on the left edge or the bottom edge (`positionInRoot` is in physical pixels, the same
 * thresholds suffice for the rule). Returns the first match, as `stripeIndex` does.
 */
internal fun stripeCenter(owners: Collection<SemanticsOwner>, name: String): Offset? {
  val stripe =
    owners
      .flatMap { owner -> allNodes(owner.rootSemanticsNode) }
      .filter { node ->
        node.config.contains(SemanticsProperties.ContentDescription) &&
          node.config.get(SemanticsProperties.ContentDescription).any { it == name }
      }
      .firstOrNull {
        it.positionInRoot.x < 100f ||
          it.positionInRoot.y > 700f // the left bar, or a phone's bottom bar
      } ?: return null
  val density = stripe.layoutInfo.density.density
  val bounds = stripe.boundsInRoot
  return Offset(
    (bounds.left + bounds.width / 2) / density,
    (bounds.top + bounds.height / 2) / density,
  )
}

/** Every semantics node under [node], the node itself included. */
private fun allNodes(node: SemanticsNode): List<SemanticsNode> = buildList {
  add(node)
  for (child in node.children) addAll(allNodes(child))
}

/** Every semantics node under [node] tagged [LUX_PANE_TAG], the node itself included. */
private fun taggedPanes(node: SemanticsNode): List<SemanticsNode> = buildList {
  if (
    node.config.contains(SemanticsProperties.TestTag) &&
      node.config.get(SemanticsProperties.TestTag) == LUX_PANE_TAG
  )
    add(node)
  for (child in node.children) addAll(taggedPanes(child))
}
