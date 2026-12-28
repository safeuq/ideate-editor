package io.github.safeuq.ideate.client.session

import com.jetbrains.rd.util.lifetime.Lifetime
import com.jetbrains.rd.util.reactive.ISource
import com.jetbrains.rd.util.reactive.adviseOnce

/** The markup model each gutter mark came in, by "source:id" as ClientSession's highlights. */
internal class GutterMarkups<M> {
  private val bySourceAndId = mutableMapOf<String, M>()

  fun put(source: String, id: Long, markup: M) {
    bySourceAndId["$source:$id"] = markup
  }

  operator fun get(key: String): M? = bySourceAndId[key]

  fun remove(source: String, id: Long) {
    bySourceAndId.remove("$source:$id")
  }

  /** By the markup, not its source: every document's own markup has the source `document`. */
  fun removeMarkup(markup: M) {
    bySourceAndId.values.removeAll { it === markup }
  }
}

/**
 * One call under its own lifetime nested in [parent]: [start] begins it, [handler] gets its first
 * answer, and the call's lifetime then ends, so the handler does not stay until [parent] ends.
 */
internal fun <T> adviseOnce(
  parent: Lifetime,
  start: (Lifetime) -> ISource<T>,
  handler: (T) -> Unit,
) {
  val call = parent.createNested()
  start(call).adviseOnce(call) {
    try {
      handler(it)
    } finally {
      call.terminate()
    }
  }
}
