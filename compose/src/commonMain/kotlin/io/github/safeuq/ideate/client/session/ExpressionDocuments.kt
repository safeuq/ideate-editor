package io.github.safeuq.ideate.client.session

import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put

/**
 * The breakpoint fields that edit an expression on a backend document, with the `EvaluationMode`
 * each one asks for (docs/plans/breakpoint-expression-editor.md). It becomes the mode of the saved
 * expression, and the backend checks a `CODE_FRAGMENT` as statements: `total` alone is then "Not a
 * statement" (issue 589).
 */
enum class ExpressionField(
  val evaluationMode: String,
  /** `XBreakpointActionsPanel.LOG_EXPRESSION_HISTORY_ID`, `CONDITION_HISTORY_ID`. */
  val historyId: String,
) {
  /** The box above a logpoint's line (`XLogpointExpressionEditor`), several lines. */
  LOGPOINT("CODE_FRAGMENT", "breakpointLogExpression"),
  /** "Evaluate and log" (`XDebuggerExpressionComboBox`), of the same expression. */
  LOG("EXPRESSION", "breakpointLogExpression"),
  CONDITION("EXPRESSION", "breakpointCondition"),
}

/**
 * `XBreakpointApi.createDocument`, as JetBrains Client's `FrontendXDebuggerEditorsProvider` sends
 * it through `bindToBackend`.
 *
 * JetBrains Client makes a new document on every `XDebuggerEditorBase.setExpression`. That happens
 * 3 times when the logpoint box opens: once in `XDebuggerExpressionEditor`'s constructor, once in
 * `XLogpointExpressionEditor`'s, and once more when a non-blocking read action runs again. Only the
 * last document gets an editor. Ideate asks once per field, and again only when the breakpoint
 * replaces the field's text (`XLogpointEditor.setExpression`: no unsaved edits, different text).
 * Typing never makes a new document. Neither does the change from `EXPRESSION` to `CODE_FRAGMENT`
 * once the box has text: that arrives in the reply's `expressionFlow` on the same document.
 */
object ExpressionDocuments {
  /**
   * The call's arguments by name, e.g. for an empty logpoint box on line 5 of `Main.java`:
   * `{"frontendDocumentId":{"uid":"8rginu2qkk8kps6rb0cu"},"breakpointId":{"uid":3},
   * "expression":{"expression":"","language":{"id":"JAVA"},"customInfo":null,"mode":"EXPRESSION"},
   * "sourcePosition":{"line":4,"offset":122,"fileId":{…},"textRangeDto":null},
   * "evaluationMode":"CODE_FRAGMENT"}`.
   *
   * [frontendDocumentId] is a fresh UID for this document. [firstNonSpaceOffset] is the offset of
   * the first non-space character on the breakpoint's line (122 = line start 116 + 6 spaces).
   * [fileId] is the `VirtualFileId` JSON that `toggleLineBreakpoint` uses.
   */
  fun createDocumentArgs(
    frontendDocumentId: String,
    breakpoint: LineBreakpoint,
    field: ExpressionField,
    firstNonSpaceOffset: Int,
    fileId: JsonElement,
  ): JsonObject {
    require(frontendDocumentId.isNotEmpty()) { "createDocument needs a frontend document id" }
    val current =
      when (field) {
        ExpressionField.LOGPOINT,
        ExpressionField.LOG -> breakpoint.logExpression
        ExpressionField.CONDITION -> breakpoint.condition
      }
    return buildJsonObject {
      put("frontendDocumentId", buildJsonObject { put("uid", frontendDocumentId) })
      put("breakpointId", breakpoint.id)
      put(
        "expression",
        current
          // XDebuggerEditorBase.setExpression gives an empty expression the file's language
          // (LanguageUtil.getFileLanguage), which Ideate doesn't know: it takes the language of
          // the breakpoint's other expression, else null. Deviation D16: the backend
          // (createBackendDocument) passes a null language on to the editors provider, which
          // takes it from the source position's context.
          ?: expressionJson("", otherLanguage(breakpoint, field) ?: JsonNull),
      )
      put(
        "sourcePosition",
        sourcePositionJson(DebugPosition(fileId, breakpoint.line, firstNonSpaceOffset)),
      )
      put("evaluationMode", field.evaluationMode)
    }
  }

  /**
   * The offset of [line]'s first non-space character in [text] (spaces and tabs skipped), e.g. 122
   * for ` int i` starting at 116; a blank line gives its end. `XSourcePosition` of the breakpoint
   * as the client sends it.
   */
  fun firstNonSpaceOffset(text: String, line: Int): Int {
    var offset = TextAnnotations.lineStarts(text)[line]
    while (offset < text.length && (text[offset] == ' ' || text[offset] == '\t')) offset++
    return offset
  }

  /** The language of [breakpoint]'s expression other than [field]'s, e.g. `{"id":"JAVA"}`. */
  private fun otherLanguage(breakpoint: LineBreakpoint, field: ExpressionField): JsonElement? =
    when (field) {
        ExpressionField.LOGPOINT,
        ExpressionField.LOG -> breakpoint.condition
        ExpressionField.CONDITION -> breakpoint.logExpression
      }
      ?.get("language")
      ?.takeIf { it != JsonNull }
}

/** An `XSourcePositionDto`. */
internal fun sourcePositionJson(position: DebugPosition) = buildJsonObject {
  put("line", position.line)
  put("offset", position.offset)
  put("fileId", position.fileId)
  put("textRangeDto", JsonNull)
}

/** An `XExpressionDto` of a [text] the backend hasn't made an expression of. */
internal fun expressionJson(text: String, language: JsonElement = JsonNull) = buildJsonObject {
  put("expression", text)
  put("language", language)
  put("customInfo", JsonNull)
  put("mode", "EXPRESSION")
}

/** An `XExpressionDto` of a saved expression. */
internal fun expressionJson(expression: RecentExpression) = buildJsonObject {
  put("expression", expression.text)
  put(
    "language",
    expression.languageId?.let { buildJsonObject { put("id", it) } } ?: JsonNull,
  )
  put("customInfo", expression.customInfo)
  put("mode", expression.mode)
}

/** [text] to be saved, with the language and mode of [document], an `XExpressionDto` of it. */
internal fun recentExpression(text: String, document: JsonObject?): RecentExpression {
  val latest = document?.takeIf { it["expression"]?.jsonPrimitive?.contentOrNull == text }
  return RecentExpression(
    text,
    (latest?.get("language") as? JsonObject)?.get("id")?.jsonPrimitive?.contentOrNull,
    latest?.get("customInfo")?.jsonPrimitive?.contentOrNull,
    latest?.get("mode")?.jsonPrimitive?.contentOrNull ?: "EXPRESSION",
  )
}

private val PRIVATE_TEXT =
  Regex(
    "\"(expression|tooltipDescription|userDescription|group)\":\"(?:[^\"\\\\]|\\\\.)*\"",
  )

/**
 * [json] for the log without the texts of expressions and what the user wrote about a breakpoint:
 * they can be private.
 */
internal fun withoutExpressions(json: JsonElement): String =
  json.toString().replace(PRIVATE_TEXT) { "\"${it.groupValues[1]}\":\"…\"" }.take(1500)
