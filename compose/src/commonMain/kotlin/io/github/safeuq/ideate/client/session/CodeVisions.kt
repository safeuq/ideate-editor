package io.github.safeuq.ideate.client.session

import com.jetbrains.rd.ide.model.CodeVisionAnchorKind
import com.jetbrains.rd.ide.model.CodeVisionEntryBase
import com.jetbrains.rd.ide.model.CodeVisionHighlighterModel
import com.jetbrains.rd.ide.model.CodeVisionProviderModel
import com.jetbrains.rd.ide.model.CodeVisionRelativeOrdering
import com.jetbrains.rd.ide.model.CodeVisionRelativeOrderingAfter
import com.jetbrains.rd.ide.model.CodeVisionRelativeOrderingBefore
import com.jetbrains.rd.ide.model.CodeVisionRelativeOrderingFirst
import com.jetbrains.rd.ide.model.CodeVisionRelativeOrderingLast
import com.jetbrains.rd.ide.model.CounterCodeVisionEntry
import com.jetbrains.rd.ide.model.IconModel
import com.jetbrains.rd.ide.model.RichTextCodeVisionEntry
import com.jetbrains.rd.ide.model.TextCodeVisionEntry
import com.jetbrains.rd.ide.model.ZombieCodeVisionEntry
import kotlinx.serialization.Serializable

/**
 * One text above a declaration or after its line, e.g. "3 usages" or its author: IntelliJ's
 * `CodeVisionEntry`. It belongs to its [Highlight]'s range and takes no place in the document.
 */
@Serializable
data class CodeVisionEntry(
  /** Names the provider, which decides the entry's place and order ([CodeVisionLayout]). */
  val providerId: String,
  val text: String,
  val iconPaths: List<String> = emptyList(),
  /** Empty for none. */
  val tooltip: String = "",
  /** The first rows of its menu. */
  val actions: List<Action> = emptyList(),
  /** From the file's last opening, until the backend has counted again: not clickable. */
  val zombie: Boolean = false,
) {
  /** Without an [id] it is a row that can't be chosen. */
  @Serializable data class Action(val text: String, val id: String?)

  companion object {
    /** The action of the menu's "Configure…" (`CodeVisionHost.settingsLensProviderId`). */
    const val SETTINGS = "!Settings"

    /** Null for a kind Ideate doesn't know, and for one without a text (`ZeroWidth…`). */
    internal fun of(
      model: CodeVisionHighlighterModel,
      iconPaths: (IconModel) -> List<String>,
    ): CodeVisionEntry? {
      val entry: CodeVisionEntryBase = model.codeVisionEntry
      val text =
        when (entry) {
          is TextCodeVisionEntry -> entry.text
          is CounterCodeVisionEntry -> entry.text
          is RichTextCodeVisionEntry -> entry.text.parts.joinToString("") { it.text }
          is ZombieCodeVisionEntry -> entry.text
          else -> null
        }
      if (text.isNullOrBlank()) return null
      return CodeVisionEntry(
        entry.providerId,
        text,
        entry.icon?.let(iconPaths).orEmpty(),
        entry.tooltip,
        entry.extraActions.map { Action(it.displayText, it.actionId) },
        zombie = entry is ZombieCodeVisionEntry,
      )
    }
  }
}

/**
 * Where the entries of each provider go, from the backend's `CodeVisionSettingsModel`; JetBrains
 * Client's `CodeVisionHost` keeps the same.
 */
@Serializable
data class CodeVisionLayout(
  /** The providers' ids, the leftmost first. */
  val order: List<String> = emptyList(),
  /** The providers whose entries stand after the line instead of above it. */
  val afterLine: Set<String> = emptySet(),
  /** Whether an entry of an unknown provider stands after the line. */
  val afterLineByDefault: Boolean = false,
  val mostAbove: Int = 5,
  val mostAfterLine: Int = 5,
  /** The providers' names, for the menu's "Hide" row. */
  val names: Map<String, String> = emptyMap(),
) {
  /** The entries of one line as they show: those above it, then those after it. */
  fun ofLine(entries: List<Highlight>): Pair<List<Highlight>, List<Highlight>> {
    val sorted = entries.sortedBy { order.indexOf(it.codeVision?.providerId) }
    val (after, above) = sorted.partition { isAfterLine(it.codeVision?.providerId) }
    return above.take(mostAbove) to after.take(mostAfterLine)
  }

  fun isAfterLine(providerId: String?): Boolean =
    if (providerId in order) providerId in afterLine else afterLineByDefault

  companion object {
    /**
     * [positions] is the user's place per provider group, [standard] the one for the rest
     * (`CodeVisionHost.getAnchorForProvider`).
     */
    internal fun of(
      providers: Map<String, CodeVisionProviderModel>,
      positions: Map<String, CodeVisionAnchorKind>,
      standard: CodeVisionAnchorKind,
      mostAbove: Int,
      mostAfterLine: Int,
    ) =
      CodeVisionLayout(
        sortedIds(providers.map { (id, provider) -> id to provider.orderingConstraints }),
        providers
          .filterValues { provider ->
            val place =
              listOfNotNull(positions[provider.groupId], provider.anchor).firstOrNull {
                it != CodeVisionAnchorKind.Default
              } ?: standard
            place == CodeVisionAnchorKind.Right
          }
          .keys
          .toSet(),
        standard == CodeVisionAnchorKind.Right,
        mostAbove,
        mostAfterLine,
        providers.mapValues { it.value.displayName },
      )

    /** `getTopSortedIdList` of `EditorCodeVisionContext.kt`, step by step. */
    internal fun sortedIds(
      providers: List<Pair<String, List<CodeVisionRelativeOrdering>>>,
    ): List<String> {
      val first = "!first!"
      val last = "!last!"
      val after = mutableMapOf(first to mutableListOf(last))
      fun follow(earlier: String, later: String) =
        after.getOrPut(earlier) { mutableListOf() }.add(later)
      for ((id, orderings) in providers) for (ordering in orderings) {
        when (ordering) {
          is CodeVisionRelativeOrderingBefore -> follow(id, ordering.id)
          is CodeVisionRelativeOrderingAfter -> follow(ordering.id, id)
          is CodeVisionRelativeOrderingFirst -> follow(first, id)
          is CodeVisionRelativeOrderingLast -> follow(last, id)
          // A kind of a newer IDE: the provider keeps its place in the list.
          else -> Unit
        }
      }
      val seen = mutableSetOf<String>()
      val sorted = mutableListOf<String>()
      fun visit(id: String) {
        if (!seen.add(id)) return
        after[id]?.forEach(::visit)
        if (id != first && id != last) sorted += id
      }
      visit(last)
      providers.forEach { visit(it.first) }
      visit(first)
      return sorted.reversed()
    }
  }
}
