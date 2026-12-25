package io.github.safeuq.ideate.client.session

/**
 * How an area is split, as IntelliJ's `Splitter`s nest: one [Part], or a [Split] of two. A tree
 * never changes, each function gives the new one. No part is in it twice.
 */
sealed interface SplitTree<P : Any> {
  data class Part<P : Any>(val part: P) : SplitTree<P>

  /** Two parts with a divider between them; [stacked]: [first] above [second], else beside it. */
  data class Split<P : Any>(
    val stacked: Boolean,
    val first: SplitTree<P>,
    val second: SplitTree<P>,
    val proportion: Float = 0.5f,
  ) : SplitTree<P> {
    /** The parts on both sides of the divider: they name this split while its divider moves. */
    val divider: Pair<P, P>
      get() = first.parts().last() to second.parts().first()
  }

  /** First to last (`getOrderedWindows`, `getOrderedCells`). */
  fun parts(): List<P> =
    when (this) {
      is Part -> listOf(part)
      is Split -> first.parts() + second.parts()
    }

  /** Every split, each one before those in it. */
  fun splits(): List<Split<P>> =
    when (this) {
      is Part -> emptyList()
      is Split -> listOf(this) + first.splits() + second.splits()
    }

  /** The same splits with other parts, made first to last. */
  fun <R : Any> map(transform: (P) -> R): SplitTree<R> =
    when (this) {
      is Part -> Part(transform(part))
      is Split -> Split(stacked, first.map(transform), second.map(transform), proportion)
    }

  /** Like [map]; a part made null goes and its sibling takes the room. Null when all are gone. */
  fun <R : Any> mapNotNull(transform: (P) -> R?): SplitTree<R>? =
    when (this) {
      is Part -> transform(part)?.let { Part(it) }
      is Split -> {
        val newFirst = first.mapNotNull(transform)
        val newSecond = second.mapNotNull(transform)
        if (newFirst == null || newSecond == null) newFirst ?: newSecond
        else Split(stacked, newFirst, newSecond, proportion)
      }
    }

  /** The split that holds [node] itself; null for the whole tree. */
  fun parentOf(node: SplitTree<P>): Split<P>? =
    if (this !is Split) null
    else if (first == node || second == node) this
    else first.parentOf(node) ?: second.parentOf(node)

  fun parentOf(part: P): Split<P>? = parentOf(Part(part))

  /** What shares a split with [part]; null when nothing is split. */
  fun siblingOf(part: P): SplitTree<P>? =
    parentOf(part)?.let { if (it.first == Part(part)) it.second else it.first }

  fun replace(old: SplitTree<P>, new: SplitTree<P>): SplitTree<P> =
    when {
      this == old -> new
      this is Split -> copy(first = first.replace(old, new), second = second.replace(old, new))
      else -> this
    }

  /** [new] after [part], or before it with [newFirst]; half and half. */
  fun split(part: P, new: P, stacked: Boolean, newFirst: Boolean = false): SplitTree<P> =
    replace(
      Part(part),
      if (newFirst) Split(stacked, Part(new), Part(part))
      else Split(stacked, Part(part), Part(new)),
    )

  /** [part] goes and its sibling takes the room; the only part stays. */
  fun remove(part: P): SplitTree<P> {
    val parent = parentOf(part) ?: return this
    return replace(parent, checkNotNull(siblingOf(part)))
  }

  fun withProportion(divider: Pair<P, P>, proportion: Float): SplitTree<P> =
    when (this) {
      is Part -> this
      is Split ->
        if (this.divider == divider) copy(proportion = proportion)
        else
          copy(
            first = first.withProportion(divider, proportion),
            second = second.withProportion(divider, proportion),
          )
    }
}
