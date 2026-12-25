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
  private val fragments = mutableListOf<String>()
  /** The modes the fields were asked for with. */
  private val modes = mutableListOf<EvaluationMode>()
  private val carets = mutableMapOf<String, Int>()
  private var kept = EvaluationMode.EXPRESSION
  private val evaluated = mutableListOf<String>()
  private val evaluatedModes = mutableListOf<String>()
  private val watched = mutableListOf<String>()
  private val selected = mutableListOf<String>()
  private val opened = mutableListOf<JsonObject>()
  private var dropped = 0
  private var fields = 0
  private var state: EvaluateDialogState? = null

  private val JsonObject.text
    get() = getValue("expression").jsonPrimitive.content

  private val dialog =
    EvaluateDialog(
      object : EvaluateDialog.Parts {
        override var shown: EvaluateDialogState? by ::state
        override var keptMode: EvaluationMode by ::kept

        override fun expression(editor: String) = texts[editor]?.let { expressionJson(it) }

        override fun openEditor(
          id: String,
          position: DebugPosition?,
          expression: JsonObject,
          mode: EvaluationMode,
          onShown: (editor: String) -> Unit,
        ) {
          places += position
          opened += expression
          modes += mode
          assertEquals(mode.name, expression.getValue("mode").jsonPrimitive.content)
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

        override fun caret(editor: String) = carets[editor] ?: 0

        override fun moveCaret(editor: String, offset: Int) {
          carets[editor] = offset
        }

        override fun clearSelection(editor: String) {
          selected -= editor
        }

        override fun addToHistory(expression: JsonObject, mode: EvaluationMode) {
          (if (mode == EvaluationMode.EXPRESSION) history else fragments) += expression.text
        }

        override fun evaluate(id: String, expression: JsonObject): ValueTree {
          evaluated += expression.text
          evaluatedModes += expression.getValue("mode").jsonPrimitive.content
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
    dialog.open(id, line(1), text?.let { RecentExpression(it) })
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
    dialog.open("one", line(1), RecentExpression("late"))
    dialog.close()
    fieldsCome()
    assertEquals(emptyMap(), texts)
    assertNull(state)
  }

  /**
   * The other mode keeps the text, the caret and the result, and the next dialog opens in it. A
   * code fragment goes out as one, has a history of its own and is no watch.
   *
   * Bug: https://github.com/safeuq/ideate-editor/issues/755
   */
  @Test
  fun aCodeFragmentIsEvaluatedAsOne() {
    open("names")
    dialog.evaluate()
    val result = assertNotNull(state?.result)
    carets[assertNotNull(state?.editor)] = 3
    dialog.switchMode()
    fieldsCome()
    val editor = assertNotNull(state?.editor)
    assertEquals(EvaluationMode.CODE_FRAGMENT, state?.mode)
    assertEquals("names", texts[editor])
    assertEquals(3, carets[editor])
    assertSame(result, state?.result)
    assertEquals(emptyList(), fragments)

    type("int two = 2;\ntwo * 2")
    dialog.evaluate()
    dialog.addToWatches()
    assertEquals(listOf("EXPRESSION", "CODE_FRAGMENT"), evaluatedModes)
    assertEquals(listOf("names"), history)
    assertEquals(listOf("int two = 2;\ntwo * 2"), fragments)
    assertEquals(emptyList(), watched)

    dialog.close()
    open("total")
    assertEquals(EvaluationMode.CODE_FRAGMENT, state?.mode)
    assertEquals(emptyList(), selected)
  }

  /**
   * Several selected lines open as a code fragment, which isn't the user's choice: the next
   * expression changes the open dialog back.
   *
   * Bug: https://github.com/safeuq/ideate-editor/issues/755
   */
  @Test
  fun severalLinesAreACodeFragment() {
    open("int two = 2;\ntwo")
    assertEquals(EvaluationMode.CODE_FRAGMENT, state?.mode)
    assertEquals(EvaluationMode.EXPRESSION, kept)
    open("names")
    assertEquals(EvaluationMode.EXPRESSION, state?.mode)
    assertEquals(listOf("int two = 2;\ntwo"), fragments)
    assertEquals(EvaluationMode.entries.reversed(), modes)
  }

  /**
   * The expression of a value keeps what the debugger needs with it, e.g. its imports, and one that
   * is a code fragment opens as such.
   *
   * Bug: https://github.com/safeuq/ideate-editor/issues/863
   */
  @Test
  fun aValuesExpressionStaysWhole() {
    dialog.open("one", line(1), RecentExpression("total", "JAVA", "java.util.List"))
    fieldsCome()
    assertEquals("java.util.List", opened.last().getValue("customInfo").jsonPrimitive.content)
    dialog.open("one", line(1), RecentExpression("total", mode = "CODE_FRAGMENT"))
    fieldsCome()
    assertEquals(EvaluationMode.CODE_FRAGMENT, state?.mode)
    assertEquals(EvaluationMode.EXPRESSION, kept)
  }
}
