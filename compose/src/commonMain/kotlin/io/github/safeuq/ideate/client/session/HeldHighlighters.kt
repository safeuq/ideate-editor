package io.github.safeuq.ideate.client.session

import com.jetbrains.rd.ide.model.HighlighterElement

/**
 * One markup's highlighters on their way to the editor. One that [waits] is kept back until [flush]
 * finds that it needn't any more. One for a text not here yet: the backend's colours for version 8
 * can come before the change that makes version 8, and would be at the wrong places of version 7.
 * And a new error while the user types.
 *
 * As JetBrains Client's `ProtocolSuppressableMarkupModel`, which its
 * `PatchEngineSynchronizationMarkupSuppressor` tells what waits.
 */
internal class HeldHighlighters(
  private val waits: (HighlighterElement) -> Boolean,
  private val added: (List<HighlighterElement>) -> Unit,
  private val updated: (List<HighlighterElement>) -> Unit,
) {
  private val toAdd = LinkedHashMap<Long, HighlighterElement>()
  private val toUpdate = LinkedHashMap<Long, HighlighterElement>()

  fun add(elements: List<HighlighterElement>) {
    val (early, here) = elements.partition(waits)
    early.associateByTo(toAdd) { it.highlighter.id }
    if (here.isNotEmpty()) added(here)
  }

  fun update(elements: List<HighlighterElement>) {
    // One not added yet is added as it is after the update.
    val (unknown, known) = elements.partition { it.highlighter.id in toAdd }
    unknown.associateByTo(toAdd) { it.highlighter.id }
    val (early, here) = known.partition(waits)
    toUpdate.keys.removeAll(here.map { it.highlighter.id }.toSet())
    early.associateByTo(toUpdate) { it.highlighter.id }
    if (here.isNotEmpty()) updated(here)
  }

  fun remove(ids: List<Long>) {
    toAdd.keys.removeAll(ids.toSet())
    toUpdate.keys.removeAll(ids.toSet())
  }

  fun clear() {
    toAdd.clear()
    toUpdate.clear()
  }

  /** The text changed or the typing stopped: those that needn't wait any more go on. */
  fun flush() {
    val adds = toAdd.values.toList()
    val updates = toUpdate.values.toList()
    clear()
    add(adds)
    update(updates)
  }
}
