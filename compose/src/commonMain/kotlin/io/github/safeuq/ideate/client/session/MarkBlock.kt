package io.github.safeuq.ideate.client.session

import java.util.concurrent.atomic.AtomicReference
import java.util.concurrent.atomic.AtomicReferenceArray

/**
 * Up to [SIZE] highlights of one layer, by start. [marks] never change: the screen reads them while
 * the next state is made, which IntelliJ's tree needs its lock for (D113).
 */
internal class MarkBlock(val marks: List<Kept>) {
  /** How far all [marks] have moved. Only the markup that keeps the block reads and changes it. */
  var shift = 0
  var hasRemoved = false

  private val first = marks.first()
  private val firstStart = first.mark.start
  /** `IntervalTreeImpl`'s `maxEnd`: a mark can reach far behind the last start. */
  private val lastEnd = marks.maxOf { maxOf(it.mark.start, it.mark.end) }
  private val isValid = marks.all { it.mark.start <= it.mark.end }
  val hasDiffMarks = marks.any { it.mark.diffMark != null }

  val start
    get() = firstStart + shift

  val end
    get() = lastEnd + shift

  fun endAt(shift: Int) = lastEnd + shift

  private val ofRaw = AtomicReferenceArray<List<Kept>>(RawKind.entries.size)
  private val ofDrawn = AtomicReferenceArray<List<Kept>>(MarkKind.entries.size)

  fun ofKind(kind: RawKind): List<Kept> =
    ofRaw[kind.ordinal] ?: marks.filter { kind.has(it.mark) }.also { ofRaw[kind.ordinal] = it }

  fun ofKind(kind: MarkKind, scheme: EditorScheme): List<Kept> =
    ofDrawn[kind.ordinal]
      ?: marks.filter { kind.has(it.drawn(scheme)) }.also { ofDrawn[kind.ordinal] = it }

  private val problems = AtomicReference<Map<Severity, Int>>()

  /**
   * How many problems of each severity. Counted once, as `TrafficLightRenderer.incErrorCount`
   * counts a highlighter once: a letter only moves the block, or makes the one it is typed in anew.
   */
  fun problemCounts(scheme: EditorScheme): Map<Severity, Int> =
    problems.get()
      ?: ofKind(MarkKind.PROBLEM, scheme)
        .mapNotNull { problemSeverity(it.drawn(scheme)) }
        .groupingBy { it }
        .eachCount()
        .also { problems.set(it) }

  /** With other [marks] at the same shift. */
  fun with(marks: List<Kept>) = MarkBlock(marks).also { it.shift = shift }

  /** True if [kept], which has no block yet, comes behind this block's first. */
  fun isBefore(kept: Kept): Boolean {
    val byLayer = first.mark.layer.compareTo(kept.mark.layer)
    val byStart = if (byLayer != 0) byLayer else start.compareTo(kept.mark.start)
    return (if (byStart != 0) byStart else first.arrival.compareTo(kept.arrival)) < 0
  }

  /** As it is now, without what reaches out of a text of [length]; null if nothing is left. */
  fun within(length: Int): MarkPiece? {
    if (isValid && start >= 0 && end <= length) return MarkPiece(this, shift)
    val inside = marks.filter {
      it.mark.start + shift in 0..it.mark.end + shift && it.mark.end + shift <= length
    }
    return if (inside.isEmpty()) null else MarkPiece(MarkBlock(inside), shift)
  }

  companion object {
    const val SIZE = 256

    /** [sorted] in blocks of one layer each. */
    fun of(sorted: List<Kept>): List<MarkBlock> {
      val blocks = ArrayList<MarkBlock>()
      var from = 0
      while (from < sorted.size) {
        val layer = sorted[from].mark.layer
        var to = from
        while (to < sorted.size && sorted[to].mark.layer == layer) to++
        // Halves rather than a full block and a rest: the next one that comes doesn't split again.
        val parts = (to - from + SIZE - 1) / SIZE
        for (part in 0 until parts) {
          val start = from + (to - from) * part / parts
          val end = from + (to - from) * (part + 1) / parts
          blocks += MarkBlock(ArrayList(sorted.subList(start, end)))
        }
        from = to
      }
      return blocks
    }
  }
}

/** A block where it was when it was asked for. */
internal class MarkPiece(val block: MarkBlock, val shift: Int) {
  fun placed(marks: List<Kept>): List<Kept> =
    if (shift == 0) marks else marks.map { it.at(it.mark.movedBy(shift)) }

  /** [marks] of this block as they are drawn. */
  fun drawn(marks: List<Kept>, scheme: EditorScheme): List<Highlight> = marks.map {
    it.drawn(scheme).movedBy(shift)
  }
}

/** What the session itself looks for among a file's marks. */
internal enum class RawKind(val has: (ClientSession.RawHighlight) -> Boolean) {
  COMMENT({ mark -> mark.hasKeyOf(ClientSession.COMMENT_KEYS) }),
  STRING({ mark -> mark.hasKeyOf(ClientSession.STRING_KEYS) }),
  STICKY_LINE(
    { mark ->
      mark.keyChains.any { it.firstOrNull() == ClientSession.STICKY_LINE_MARKER }
    },
  ),
  GUTTER_ICON({ it.gutterIcon != null }),
  CHANGE({ it.changeType != null }),
  FOLD({ it.fold != null }),
  CODE_VISION({ it.codeVision != null }),
  DIFF({ it.diffMark != null }),
  /** A field of the live template being filled in; gone when the template ends. */
  TEMPLATE({ it.modelName == "LiveTemplateHighlighterModel" }),
}

private fun ClientSession.RawHighlight.hasKeyOf(keys: Set<String>) = keyChains.any { chain ->
  chain.any { it in keys }
}

/** What a part of the screen looks for in the whole file, not only in the lines it shows. */
internal enum class MarkKind(val has: (Highlight) -> Boolean) {
  HINT({ it.hint != null }),
  CODE_VISION({ it.codeVision != null }),
  PROBLEM({ it.info != null }),
  /** IntelliJ keeps these in a tree of their own (`ErrorStripeMarkersModel`). */
  STRIPE({ it.errorStripeColor != null }),
  GUTTER_FILL({ it.gutterFill != null }),
}

/** The marks one editor shows, out of one or more markups. */
internal class ShownMarks(private val pieces: List<MarkPiece>) {
  fun all(): List<ClientSession.RawHighlight> = inOrder { it.marks }

  internal fun blocks(): List<MarkBlock> = pieces.map { it.block }

  fun ofKind(kind: RawKind): List<ClientSession.RawHighlight> = inOrder { it.ofKind(kind) }

  private fun inOrder(of: (MarkBlock) -> List<Kept>): List<ClientSession.RawHighlight> =
    pieces.flatMap { it.placed(of(it.block)) }.sortedWith(Kept.ORDER).map { it.mark }

  /** With [marks], which come behind those at the same place. */
  operator fun plus(marks: List<ClientSession.RawHighlight>): ShownMarks {
    if (marks.isEmpty()) return this
    val late = marks.mapIndexed { index, mark -> Kept(mark.id, LATE + index, mark) }
    return ShownMarks(
      pieces + MarkBlock.of(late.sortedWith(Kept.ORDER)).map { MarkPiece(it, 0) },
    )
  }

  fun stickyRanges(): List<StickyRange> =
    StickyRanges(pieces.filter { it.block.ofKind(RawKind.STICKY_LINE).isNotEmpty() })

  fun without(kind: RawKind): ShownMarks =
    ShownMarks(
      pieces.mapNotNull { piece ->
        val left = piece.block.marks - piece.block.ofKind(kind).toSet()
        when (left.size) {
          piece.block.marks.size -> piece
          0 -> null
          else -> MarkPiece(MarkBlock(left), piece.shift)
        }
      },
    )

  /** As they are drawn, in drawing order; none without a [scheme]. */
  fun highlights(scheme: EditorScheme?): List<Highlight> {
    if (scheme == null || pieces.isEmpty()) return emptyList()
    val innerMarks = ofKind(RawKind.DIFF).filter { it.diffMark?.block == false }
    // A diff mark's colour depends on the other marks, so it is drawn anew each time.
    return Highlights(
      pieces.map { piece ->
        if (!piece.block.hasDiffMarks) return@map piece
        val placed = piece.placed(piece.block.marks)
        val drawn = DiffMarks.toHighlights(placed.map { it.mark }, scheme, innerMarks)
        MarkPiece(MarkBlock(placed.zip(drawn) { kept, highlight -> kept.drawnAs(highlight) }), 0)
      },
      scheme,
    )
  }

  private companion object {
    const val LATE = 1 shl 30
  }
}

/**
 * The drawn marks of one editor. As a list it has all of them in drawing order and then makes each
 * one, so what is asked for with every letter asks for a range ([touching]) or a kind ([ofKind]),
 * as IntelliJ asks its tree (`processOverlappingWith`). [over] lie on top of the file's own.
 */
internal class Highlights(
  private val pieces: List<MarkPiece>,
  private val scheme: EditorScheme,
  private val over: List<Highlight> = emptyList(),
) : AbstractList<Highlight>() {
  override val size = pieces.sumOf { it.block.marks.size } + over.size

  private val all by lazy {
    val placed = pieces.flatMap { it.block.marks.map { kept -> Found(kept, it.shift) } }
    inOrder(placed) + over
  }

  override fun get(index: Int) = all[index]

  override fun iterator() = all.iterator()

  private class Found(val kept: Kept, val shift: Int)

  private fun inOrder(found: List<Found>): List<Highlight> =
    found.sortedWith(FOUND_ORDER).map { it.kept.drawn(scheme).movedBy(it.shift) }

  /** Those that have a place in common with [from]..[to], or end or start there; of one [kind]. */
  fun touching(from: Int, to: Int, kind: MarkKind? = null): List<Highlight> {
    val found = ArrayList<Found>()
    for (piece in pieces) {
      if (piece.block.endAt(piece.shift) < from) continue
      val marks = if (kind == null) piece.block.marks else piece.block.ofKind(kind, scheme)
      for (kept in marks) {
        if (kept.mark.start + piece.shift > to) break
        if (kept.mark.end + piece.shift >= from) found += Found(kept, piece.shift)
      }
    }
    return inOrder(found) + over.touching(from, to, kind)
  }

  /** Each of [kind] in no order, not moved to its place: that would make every one anew. */
  fun eachOfKind(kind: MarkKind, action: (Highlight, start: Int) -> Unit) {
    for (piece in pieces) for (kept in piece.block.ofKind(kind, scheme)) {
      action(kept.drawn(scheme), kept.mark.start + piece.shift)
    }
    for (highlight in over) if (kind.has(highlight)) action(highlight, highlight.start)
  }

  fun ofKind(kind: MarkKind): List<Highlight> =
    inOrder(
      pieces.flatMap { it.block.ofKind(kind, scheme).map { kept -> Found(kept, it.shift) } },
    ) + over.filter(kind.has)

  fun problemCounts(): Map<Severity, Int> {
    val counts = LinkedHashMap<Severity, Int>()
    for (piece in pieces) {
      for ((severity, count) in piece.block.problemCounts(scheme)) {
        counts[severity] = (counts[severity] ?: 0) + count
      }
    }
    for (severity in over.mapNotNull(::problemSeverity)) {
      counts[severity] = (counts[severity] ?: 0) + 1
    }
    return counts
  }

  fun with(marks: List<Highlight>) = Highlights(pieces, scheme, over + marks)

  /** Blocks that are the same objects at the same place needn't be looked into. */
  override fun equals(other: Any?): Boolean {
    if (other !is Highlights) return super.equals(other)
    if (other === this) return true
    if (size != other.size || pieces.size != other.pieces.size || over != other.over) return false
    return pieces.indices.all { index ->
      val mine = pieces[index]
      val its = other.pieces[index]
      if (mine.block === its.block && scheme === other.scheme) mine.shift == its.shift
      else
        mine.block.marks.size == its.block.marks.size &&
          mine.block.marks.indices.all {
            val first = mine.block.marks[it].drawn(scheme).movedBy(mine.shift)
            first == its.block.marks[it].drawn(other.scheme).movedBy(its.shift)
          }
    }
  }

  override fun hashCode() = super.hashCode()

  private companion object {
    val FOUND_ORDER =
      Comparator<Found> { first, second ->
        val byLayer = first.kept.mark.layer.compareTo(second.kept.mark.layer)
        val byStart =
          if (byLayer != 0) byLayer
          else
            (first.kept.mark.start + first.shift).compareTo(second.kept.mark.start + second.shift)
        if (byStart != 0) byStart else first.kept.arrival.compareTo(second.kept.arrival)
      }
  }
}

/**
 * The scopes for sticky lines, by start. The panel asks only for those at its rows ([touching]), as
 * `StickyLinesModelImpl.processStickyLines` does; the whole list is made only for who reads it.
 */
internal class StickyRanges(private val pieces: List<MarkPiece>) : AbstractList<StickyRange>() {
  private val all by lazy { touching(0, Int.MAX_VALUE) }

  override val size
    get() = all.size

  override fun get(index: Int) = all[index]

  fun touching(from: Int, to: Int): List<StickyRange> {
    val found = LinkedHashSet<StickyRange>()
    for (piece in pieces) {
      if (piece.block.endAt(piece.shift) < from) continue
      for (kept in piece.block.ofKind(RawKind.STICKY_LINE)) {
        if (kept.mark.start + piece.shift > to) break
        if (kept.mark.end + piece.shift >= from)
          found += StickyRange(kept.mark.start + piece.shift, kept.mark.end + piece.shift)
      }
    }
    return found.sortedBy { it.start }
  }

  /**
   * As [Highlights.equals], block by block: after a letter all scopes below it have moved, and two
   * whole lists would be made to find that out (issue 911).
   */
  override fun equals(other: Any?): Boolean {
    if (other !is StickyRanges) return super.equals(other)
    if (other === this) return true
    return pieces.size == other.pieces.size &&
      pieces.indices.all { index ->
        val mine = pieces[index]
        val its = other.pieces[index]
        if (mine.block === its.block) return@all mine.shift == its.shift
        val marks = mine.block.ofKind(RawKind.STICKY_LINE)
        val itsMarks = its.block.ofKind(RawKind.STICKY_LINE)
        marks.size == itsMarks.size &&
          marks.indices.all {
            val first = marks[it].mark
            val second = itsMarks[it].mark
            first.start + mine.shift == second.start + its.shift &&
              first.end + mine.shift == second.end + its.shift
          }
      }
  }

  override fun hashCode() = super.hashCode()
}

/** [StickyRanges.touching], also for a plain list. */
internal fun List<StickyRange>.stickyTouching(from: Int, to: Int): List<StickyRange> =
  if (this is StickyRanges) touching(from, to) else filter { it.start <= to && it.end >= from }

/** [Highlights.touching], also for a plain list. */
internal fun List<Highlight>.touching(
  from: Int,
  to: Int,
  kind: MarkKind? = null,
): List<Highlight> =
  if (this is Highlights) touching(from, to, kind)
  else filter { it.start <= to && it.end >= from && kind?.has(it) != false }

/** [Highlights.eachOfKind], also for a plain list. */
internal fun List<Highlight>.eachOfKind(kind: MarkKind, action: (Highlight, start: Int) -> Unit) =
  if (this is Highlights) eachOfKind(kind, action)
  else forEach { if (kind.has(it)) action(it, it.start) }

/** [Highlights.ofKind], also for a plain list. */
internal fun List<Highlight>.ofKind(kind: MarkKind): List<Highlight> =
  if (this is Highlights) ofKind(kind) else filter(kind.has)

/** A severity's id and its value. */
internal typealias Severity = Pair<String, Int>

/**
 * The severity [highlight] counts with in the editor's problem counter, else null. It counts the
 * document's project markup only, never an editor's own.
 */
private fun problemSeverity(highlight: Highlight): Severity? =
  highlight.info
    ?.takeIf { !highlight.editorMarkup && it.severity >= ProblemsView.FILE_LEVEL }
    ?.let { it.severityId to it.severity }

/** [Highlights.problemCounts], also for a plain list. */
internal fun List<Highlight>.problemCounts(): Map<Severity, Int> =
  if (this is Highlights) problemCounts()
  else mapNotNull(::problemSeverity).groupingBy { it }.eachCount()

/** These and [marks] on top of them. */
internal fun List<Highlight>.with(marks: List<Highlight>): List<Highlight> =
  when {
    marks.isEmpty() -> this
    this is Highlights -> with(marks)
    else -> this + marks
  }

private fun Highlight.movedBy(shift: Int) =
  if (shift == 0) this else copy(start = start + shift, end = end + shift)
