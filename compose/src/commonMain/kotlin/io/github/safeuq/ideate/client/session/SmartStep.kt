package io.github.safeuq.ideate.client.session

import kotlin.math.abs
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

/** A call that Smart Step Into can go into (`XSmartStepIntoTargetDto`). */
data class SmartStepTarget(
  /** `XSmartStepIntoTargetId`. */
  val id: JsonElement,
  val text: String,
  val iconPath: String?,
  /** Where the call is in the paused line's file; null when the debugger can't say. */
  val start: Int?,
  val end: Int?,
)

/**
 * The calls Smart Step Into offers, until the user takes one (`SmartStepData`): in the text when
 * each has a place there, else in a popup.
 */
data class SmartStep(val targets: List<SmartStepTarget>, val chosen: Int = 0) {
  val isInText: Boolean
    get() = targets.all { it.start != null }

  /** The target at [offset]; the shortest one where they lie in each other. */
  fun at(offset: Int): Int? =
    targets.indices
      .filter { isInText && offset >= targets[it].start!! && offset < targets[it].end!! }
      .minByOrNull { targets[it].end!! - targets[it].start!! }

  /** `SmartStepData.selectNext`: ← and →, from the last one to the first. */
  fun next(forward: Boolean): SmartStep =
    copy(chosen = (chosen + if (forward) 1 else -1).mod(targets.size))

  /**
   * `SmartStepData.selectNext` for ↑ and ↓: the closest target of the next line that has one, else
   * as ← and →. [placeOf] gives an offset's line and its x there.
   */
  fun nextLine(down: Boolean, placeOf: (offset: Int) -> Pair<Int, Float>): SmartStep {
    val places = targets.map { placeOf(it.start!!) }
    val (line, x) = places[chosen]
    val others = places.map { it.first }.filter { if (down) it > line else it < line }
    val nextLine = (if (down) others.minOrNull() else others.maxOrNull()) ?: return next(down)
    return copy(
      chosen =
        places.indices.filter { places[it].first == nextLine }.minBy { abs(places[it].second - x) },
    )
  }

  companion object {
    /** The first target of the backend's [answer] is chosen, wherever it is in the text. */
    fun of(answer: List<SmartStepTarget>): SmartStep {
      val step = SmartStep(answer)
      if (answer.isEmpty() || !step.isInText) return step
      val sorted = answer.sortedWith(compareBy({ it.start!! }, { it.end!! - it.start!! }))
      return SmartStep(sorted, sorted.indexOf(answer.first()))
    }

    /** Null when the debugger has no answer: Step Into then. */
    fun targets(answer: JsonElement?): List<SmartStepTarget>? {
      if (answer == null || answer is JsonNull) return null
      return answer.jsonArray.map { target ->
        val fields = target.jsonObject
        val range = fields["textRange"] as? JsonObject
        SmartStepTarget(
          fields.getValue("id"),
          fields.getValue("text").jsonPrimitive.contentOrNull.orEmpty(),
          iconPath(fields["iconId"]),
          range?.getValue("startOffset")?.jsonPrimitive?.int,
          range?.getValue("endOffset")?.jsonPrimitive?.int,
        )
      }
    }
  }
}
