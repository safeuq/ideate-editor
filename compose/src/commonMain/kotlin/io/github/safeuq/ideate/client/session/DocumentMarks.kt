package io.github.safeuq.ideate.client.session

/**
 * A document's highlights as the backend sent them, moved along with the text. Each markup has its
 * own list ([Markup]), as `DocumentMarkupModel` and an editor's `MarkupModelImpl` do, and each list
 * stays in the order it is drawn in: by layer, then start, then arrival. A letter in a file with
 * 100,000 highlights then neither picks an editor's own out of all of them nor sorts them again.
 *
 * A markup's name is `document`, `editor`, `editor#<tab index>` or `diff:<side key>`.
 */
internal class DocumentMarks {
  internal class Kept(val arrival: Int, var mark: ClientSession.RawHighlight) {
    var isRemoved = false
  }

  private val markups = LinkedHashMap<String, Markup>()
  private var arrived = 0

  val markupNames: Set<String>
    get() = markups.keys

  fun markup(name: String): Markup = markups.getOrPut(name) { Markup() }

  /** Changes every highlight, e.g. to where it is after an edit. */
  fun move(change: (ClientSession.RawHighlight) -> ClientSession.RawHighlight) =
    markups.values.forEach { it.move(change) }

  /** What the markups that [isShown] names hold within the text's [length], in drawing order. */
  fun inOrder(length: Int, isShown: (String) -> Boolean): List<ClientSession.RawHighlight> {
    val lists = markups.filterKeys(isShown).values.map { it.inOrder() }.filter { it.isNotEmpty() }
    // Each list is in order already, so the sort only merges them.
    val kept = lists.singleOrNull() ?: lists.flatten().sortedWith(ORDER)
    val marks = ArrayList<ClientSession.RawHighlight>(kept.size)
    for (one in kept) {
      val mark = one.mark
      if (mark.start in 0..mark.end && mark.end <= length) marks += mark
    }
    return marks
  }

  /** What each diff side's own markup holds, by side key. */
  fun bySide(length: Int): Map<String, List<ClientSession.RawHighlight>> =
    markups.keys
      .mapNotNull { name -> DiffMarks.sideKeyOf(name)?.let { it to name } }
      .associate { (side, name) -> side to inOrder(length) { it == name } }

  inner class Markup {
    private val byId = HashMap<Long, Kept>()
    private val ordered = ArrayList<Kept>()
    private var isInOrder = true
    private var hasRemoved = false

    operator fun get(id: Long): ClientSession.RawHighlight? = byId[id]?.mark

    /** One that is here already keeps its place among those of the same layer and start. */
    operator fun set(id: Long, mark: ClientSession.RawHighlight) {
      val known = byId[id]
      if (known != null) known.mark = mark
      else
        Kept(arrived++, mark).let {
          byId[id] = it
          ordered += it
        }
      isInOrder = false
    }

    fun remove(id: Long): ClientSession.RawHighlight? {
      val gone = byId.remove(id) ?: return null
      gone.isRemoved = true
      hasRemoved = true
      return gone.mark
    }

    fun clear() {
      byId.clear()
      ordered.clear()
      isInOrder = true
      hasRemoved = false
    }

    fun move(change: (ClientSession.RawHighlight) -> ClientSession.RawHighlight) {
      for (kept in ordered) kept.mark = change(kept.mark)
      // Two can fall together when the text between them goes: the layer decides then.
      isInOrder = false
    }

    /** The list to read, until the next change. */
    fun inOrder(): List<Kept> {
      if (hasRemoved) ordered.removeAll { it.isRemoved }
      hasRemoved = false
      // A list that is nearly in order takes one comparison for each highlight.
      if (!isInOrder) ordered.sortWith(ORDER)
      isInOrder = true
      return ordered
    }
  }

  private companion object {
    /** Without `compareBy`, which makes an object for each number it compares. */
    val ORDER =
      Comparator<Kept> { first, second ->
        val byLayer = first.mark.layer.compareTo(second.mark.layer)
        val byStart = if (byLayer != 0) byLayer else first.mark.start.compareTo(second.mark.start)
        if (byStart != 0) byStart else first.arrival.compareTo(second.arrival)
      }
  }
}
