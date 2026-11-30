package io.github.safeuq.ideate.client.session

/**
 * Pairs a diff viewer's sides (`DiffViewerContentModel.editorId`) with the `kind Diff` text
 * controls of the same id (docs/plans/diff-viewer.md). The two can arrive in either order: a
 * control that comes before its viewer waits here, and the viewer claims it when it arrives. Ids
 * are [embeddedEditorKey]s, e.g. `kernel:ipba0onca3gepgpb8qi3`.
 */
class DiffPairing {
  /** Controls no viewer wants yet, with what to do once one does. */
  private val waiting = mutableMapOf<String, () -> Unit>()
  /** Ids of the sides of the diff viewers shown. */
  private val wanted = mutableSetOf<String>()

  /** A control arrived: [claim] runs now if a viewer wants [id], else when one does. */
  fun controlArrived(id: String, claim: () -> Unit) {
    if (id in wanted) claim() else waiting[id] = claim
  }

  fun controlGone(id: String) {
    waiting.remove(id)
  }

  /** A viewer with these sides arrived: claims the controls that came first. */
  fun viewerArrived(ids: List<String>) {
    wanted += ids
    ids.mapNotNull { waiting.remove(it) }.forEach { it() }
  }

  fun viewerGone(ids: List<String>) {
    wanted -= ids.toSet()
  }
}
