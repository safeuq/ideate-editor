package io.github.safeuq.ideate.client.session

/**
 * A document's highlights as the backend sent them, moved along with the text. Each markup has its
 * own blocks ([Markup]), as `DocumentMarkupModel` and an editor's `MarkupModelImpl` have their own
 * trees.
 *
 * A markup's name is `document`, `editor`, `editor#<tab index>` or `diff:<side key>`.
 */
internal class DocumentMarks {
  private val markups = LinkedHashMap<String, Markup>()
  private var arrived = 0

  /** What the marks are drawn with; another one lets go of all that is drawn. */
  var scheme: EditorScheme? = null
    set(value) {
      if (field === value) return
      field = value
      markups.values.forEach { it.drawAgain() }
    }

  val markupNames: Set<String>
    get() = markups.keys

  fun markup(name: String): Markup = markups.getOrPut(name) { Markup() }

  /** Moves every highlight to where it is after [edits]. */
  fun move(edits: List<EditSession.TextEdit>) = markups.values.forEach { it.move(edits) }

  /** What the markups that [isShown] names hold within the text's [length]. */
  fun shown(length: Int, isShown: (String) -> Boolean): ShownMarks =
    ShownMarks(markups.filterKeys(isShown).values.flatMap { it.pieces(length) })

  /** [shown] as one list, in drawing order. */
  fun inOrder(length: Int, isShown: (String) -> Boolean): List<ClientSession.RawHighlight> =
    shown(length, isShown).all()

  /** What each diff side's own markup holds, by side key. */
  fun bySide(length: Int): Map<String, List<ClientSession.RawHighlight>> =
    markups.keys
      .mapNotNull { name -> DiffMarks.sideKeyOf(name)?.let { it to name } }
      .associate { (side, name) -> side to inOrder(length) { it == name } }

  /**
   * The highlights in blocks, in drawing order. A letter makes the blocks around it anew and only
   * counts up [MarkBlock.shift] of those behind it, as `IntervalTreeImpl` writes a node's `delta`
   * (D113). Changes wait in [added] and [MarkBlock.hasRemoved] until the next question.
   */
  inner class Markup {
    private val byId = HashMap<Long, Kept>()
    private var blocks: List<MarkBlock> = emptyList()
    private val added = ArrayList<Kept>()

    operator fun get(id: Long): ClientSession.RawHighlight? = byId[id]?.placed()

    /** One that is here already keeps its place among those of the same layer and start. */
    operator fun set(id: Long, mark: ClientSession.RawHighlight) {
      val known = byId[id]
      known?.takeOut()
      val kept = Kept(id, known?.arrival ?: arrived++, mark)
      byId[id] = kept
      added += kept
    }

    fun remove(id: Long): ClientSession.RawHighlight? {
      val gone = byId.remove(id) ?: return null
      gone.takeOut()
      return gone.placed()
    }

    fun clear() {
      byId.clear()
      added.clear()
      blocks = emptyList()
    }

    fun drawAgain() {
      blocks = blocks.map { block -> own(block.with(block.marks.map { it.undrawn() })) }
    }

    fun move(edits: List<EditSession.TextEdit>) {
      settle()
      edits.forEach(::move)
    }

    private fun move(edit: EditSession.TextEdit) {
      val editEnd = edit.offset + edit.removedLength
      val alone = listOf(edit)
      val moved = ArrayList<MarkBlock>(blocks.size)
      val touched = ArrayList<Kept>()
      // Two can fall together when the text between them goes: the arrival decides then.
      fun closeTouched() {
        MarkBlock.of(touched.sortedWith(Kept.ORDER)).mapTo(moved, ::own)
        touched.clear()
      }
      for (block in blocks) {
        val isBehind = block.start > editEnd
        if (isBehind || block.end < edit.offset) {
          closeTouched()
          if (isBehind) block.shift += edit.insertedLength - edit.removedLength
          moved += block
        } else block.marks.mapTo(touched) { it.at(it.mark.movedBy(block.shift).shifted(alone)) }
      }
      closeTouched()
      blocks = moved
    }

    /** The blocks to read, until the next change. */
    fun pieces(length: Int): List<MarkPiece> {
      settle()
      return blocks.mapNotNull { it.within(length) }
    }

    private fun settle() {
      if (blocks.any { it.hasRemoved })
        blocks = blocks.mapNotNull { block ->
          if (!block.hasRemoved) block
          else
            block.marks
              .filter { !it.isRemoved }
              .takeIf { it.isNotEmpty() }
              ?.let { own(block.with(it)) }
        }
      if (added.isEmpty()) return
      val waiting = added.filter { !it.isRemoved }.sortedWith(Kept.ORDER)
      added.clear()
      val merged = ArrayList<MarkBlock>(blocks.size)
      var next = 0
      for (index in -1..blocks.lastIndex) {
        val block = blocks.getOrNull(index)
        val behind = blocks.getOrNull(index + 1)
        val from = next
        while (next < waiting.size && behind?.isBefore(waiting[next]) != true) next++
        val here = waiting.subList(from, next)
        when {
          here.isEmpty() -> block?.let(merged::add)
          block == null -> MarkBlock.of(here).mapTo(merged, ::own)
          else -> {
            val shift = block.shift
            val both = block.marks + here.map { it.at(it.mark.movedBy(-shift)) }
            MarkBlock.of(both.sortedWith(Kept.ORDER)).mapTo(merged) { part ->
              part.shift = shift
              own(part)
            }
          }
        }
      }
      blocks = merged
    }

    private fun own(block: MarkBlock): MarkBlock {
      for (kept in block.marks) {
        kept.block = block
        byId[kept.id] = kept
      }
      return block
    }
  }
}

/** One highlight; its place counts from its block's shift. */
internal class Kept(val id: Long, val arrival: Int, val mark: ClientSession.RawHighlight) {
  // Only the markup that keeps it reads and writes these two.
  var block: MarkBlock? = null
  var isRemoved = false
  private var drawn: Highlight? = null

  /** Drawn once; [scheme] is always its [DocumentMarks.scheme]. */
  fun drawn(scheme: EditorScheme): Highlight = drawn ?: mark.toHighlight(scheme).also { drawn = it }

  fun drawnAs(highlight: Highlight) = Kept(id, arrival, mark).also { it.drawn = highlight }

  fun undrawn() = Kept(id, arrival, mark)

  /** The same highlight as [moved], which is [mark] at another place. */
  fun at(moved: ClientSession.RawHighlight): Kept =
    if (moved === mark) this
    else
      Kept(id, arrival, moved).also {
        it.drawn = drawn?.copy(start = moved.start, end = moved.end)
      }

  fun placed() = mark.movedBy(block?.shift ?: 0)

  fun takeOut() {
    isRemoved = true
    block?.hasRemoved = true
  }

  companion object {
    /**
     * By layer, then start, then arrival. Without `compareBy`, which makes an object for each
     * number.
     */
    val ORDER =
      Comparator<Kept> { first, second ->
        val byLayer = first.mark.layer.compareTo(second.mark.layer)
        val byStart = if (byLayer != 0) byLayer else first.mark.start.compareTo(second.mark.start)
        if (byStart != 0) byStart else first.arrival.compareTo(second.arrival)
      }
  }
}
