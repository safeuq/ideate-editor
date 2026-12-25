package io.github.safeuq.ideate.client.session

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonPrimitive

class EvaluateDialogTest {
  /** The open fields' texts by their keys. */
  private val texts = mutableMapOf<String, String>()
  /** The fields asked for that aren't there yet. */
  private val opening = mutableListOf<() -> Unit>()
  private val places = mutableListOf<DebugPosition?>()
  private val history = mutableListOf<String>()
  private val evaluated = mutableListOf<String>()
  private val watched = mutableListOf<String>()
  private val selected = mutableListOf<String>()
  private var dropped = 0
  private var fields = 0
  private var state: EvaluateDialogState? = null

  private val JsonObject.text
    get() = getValue("expression").jsonPrimitive.content

  private val dialog =
    EvaluateDialog(
      object : EvaluateDialog.Parts {
        override var shown: EvaluateDialogState? by ::state

        override fun expression(editor: String) = texts[editor]?.let { expressionJson(it) }

        override fun openEditor(
          id: String,
          position: DebugPosition?,
          expression: JsonObject,
          onShown: (editor: String) -> Unit,
        ) {
          places += position
          val editor = "field${++fields}"
          opening += {
            texts[editor] = expression.text
            onShown(editor)
          }
        }

        override fun closeEditor(editor: String) {
          texts -= editor
        }

        override fun selectAll(editor: String) {
          selected += editor
        }

        override fun clearSelection(editor: String) {
          selected -= editor
        }

        override fun addToHistory(expression: JsonObject) {
          history += expression.text
        }

        override fun evaluate(id: String, expression: JsonObject): ValueTree {
          evaluated += expression.text
          return ValueTree(DebugVariables(JsonNull).evaluatingInDialog()) { _, _ -> }
        }

        override fun dropResult() {
          dropped++
        }

        override fun addToWatches(id: String, expression: JsonObject) {
          watched += expression.text
        }
      },
    )

  private fun fieldsCome() {
    val now = opening.toList()
    opening.clear()
    now.forEach { it() }
  }

  private fun line(line: Int) = DebugPosition(JsonPrimitive("file"), line, line * 10)

  private fun tab(id: String = "one", line: Int? = 1, stopped: Boolean = false) =
    DebugTab(
      id,
      "Main",
      stopped = stopped,
      pause = line?.let { DebugPause(JsonPrimitive(it), null, position = line(it)) },
    )

  private fun open(text: String?, id: String = "one") {
    dialog.open(id, line(1), text)
    fieldsCome()
  }

  private fun type(text: String) {
    texts[assertNotNull(state?.editor)] = text
  }

  /**
   * The dialog opens with the text, all of it selected, and evaluates nothing before Evaluate.
   *
   * Bug: https://github.com/safeuq/ideate-editor/issues/755
   */
  @Test
  fun onlyEvaluateEvaluates() {
    open("names")
    assertEquals(mapOf("field1" to "names"), texts)
    assertEquals(listOf("field1"), selected)
    type("names.size()")
    assertEquals(emptyList(), evaluated)
    assertNull(state?.result)

    dialog.evaluate()
    assertEquals(listOf("names.size()"), evaluated)
    assertEquals(listOf("names.size()"), history)
    assertEquals(emptyList(), selected)
    assertEquals("field1", state?.editor)
    val first = assertNotNull(state?.result)
    dialog.evaluate()
    assert(state?.result !== first)
  }

  /**
   * ⇧⌘⏎ adds a watch, and evaluates nothing.
   *
   * Bug: https://github.com/safeuq/ideate-editor/issues/755
   */
  @Test
  fun aWatchIsAddedWithoutEvaluating() {
    open(null)
    dialog.addToWatches()
    assertEquals(emptyList(), watched)
    type("total")
    dialog.addToWatches()
    assertEquals(listOf("total"), watched)
    assertEquals(emptyList(), evaluated)
  }

  /**
   * One dialog for each window (D83): the open one gets the new expression, and what was typed in
   * it goes to the recent expressions, evaluated or not.
   *
   * Bug: https://github.com/safeuq/ideate-editor/issues/755
   */
  @Test
  fun theOpenDialogGetsTheNewExpression() {
    open("names")
    dialog.evaluate()
    val result = state?.result
    type("typed")
    open("total")
    assertEquals(mapOf("field2" to "total"), texts)
    assertEquals(listOf("names", "typed"), history)
    assertSame(result, state?.result)
    assertEquals(2, state?.asked)

    // Without an expression at the caret the text stays.
    open(null)
    assertEquals(mapOf("field2" to "total"), texts)
    assertEquals(3, state?.asked)

    // Another program's: nothing of the first one stays.
    open("other", id = "two")
    assertEquals(mapOf("field3" to "other"), texts)
    assertEquals(listOf("names", "typed", "total"), history)
    assertNull(state?.result)
    assertEquals("two", state?.id)
  }

  /**
   * A step gives the field a document for the new place, with the same text; the result stays, also
   * while the program runs.
   *
   * Bug: https://github.com/safeuq/ideate-editor/issues/755
   */
  @Test
  fun aStepKeepsTheTextAndTheResult() {
    open("names")
    dialog.evaluate()
    val result = state?.result
    type("names.get(0)")
    dialog.follow(listOf(tab(line = null)))
    dialog.follow(listOf(tab(line = 1)))
    assertEquals(0, opening.size)

    dialog.follow(listOf(tab(line = 2)))
    dialog.follow(listOf(tab(line = 3)))
    // The field for line 2 comes too late.
    fieldsCome()
    assertEquals(listOf(line(1), line(2), line(3)), places.toList())
    assertEquals(mapOf("field3" to "names.get(0)"), texts)
    assertEquals(emptyList(), selected)
    assertSame(result, state?.result)
    assertEquals(1, evaluated.size)
  }

  /**
   * The dialog goes with its session, not with another one; what was typed is kept.
   *
   * Bug: https://github.com/safeuq/ideate-editor/issues/755
   */
  @Test
  fun theDialogClosesWithItsSession() {
    open("names")
    dialog.follow(listOf(tab(), tab("two", stopped = true)))
    assertNotNull(state)
    dialog.follow(listOf(tab(stopped = true)))
    assertNull(state)
    assertEquals(emptyMap(), texts)
    assertEquals(listOf("names"), history)
    assertEquals(1, dropped)

    // A field that comes after the dialog went is closed at once.
    dialog.open("one", line(1), "late")
    dialog.close()
    fieldsCome()
    assertEquals(emptyMap(), texts)
    assertNull(state)
  }
}
