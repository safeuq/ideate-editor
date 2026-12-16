package io.github.safeuq.ideate.client.session

import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

/**
 * The breakpoint fields that edit an expression on a backend document, with the `EvaluationMode`
 * each one asks for. The modes are the ones JetBrains Client sends
 * (docs/plans/breakpoint-expression-editor.md): the logpoint box and the "Evaluate and log" field
 * are multi-line editors (`CODE_FRAGMENT`), and the condition is one line (`EXPRESSION`).
 */
enum class ExpressionField(val evaluationMode: String) {
  LOG("CODE_FRAGMENT"),
  CONDITION("EXPRESSION"),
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
   * [frontendDocumentId] is a fresh UID for this document. [language] is the file's language id
   * (`JAVA`), used when the breakpoint has no expression yet. [firstNonSpaceOffset] is the offset
   * of the first non-space character on the breakpoint's line (122 = line start 116 + 6 spaces).
   * [fileId] is the `VirtualFileId` JSON that `toggleLineBreakpoint` uses.
   */
  fun createDocumentArgs(
    frontendDocumentId: String,
    breakpoint: LineBreakpoint,
    field: ExpressionField,
    language: String,
    firstNonSpaceOffset: Int,
    fileId: JsonElement,
  ): JsonObject {
    require(frontendDocumentId.isNotEmpty()) { "createDocument needs a frontend document id" }
    val current =
      when (field) {
        ExpressionField.LOG -> breakpoint.logExpression
        ExpressionField.CONDITION -> breakpoint.condition
      }
    return buildJsonObject {
      put("frontendDocumentId", buildJsonObject { put("uid", frontendDocumentId) })
      put("breakpointId", breakpoint.id)
      put(
        "expression",
        current
          ?: buildJsonObject {
            // XDebuggerEditorBase.setExpression: an empty expression in the file's language.
            put("expression", "")
            put("language", buildJsonObject { put("id", language) })
            put("customInfo", JsonNull)
            put("mode", "EXPRESSION")
          },
      )
      put(
        "sourcePosition",
        buildJsonObject {
          put("line", breakpoint.line)
          put("offset", firstNonSpaceOffset)
          put("fileId", fileId)
          put("textRangeDto", JsonNull)
        },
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

  /**
   * The language id of the file at [path] (`Language.getID()`), which an empty field's expression
   * carries: `JAVA` for `.java`, as traced; `kotlin` for `.kt`/`.kts`.
   */
  // shortcut: Java and Kotlin only (the languages with logpoints in IntelliJ IDEA); take the id
  // from
  // the backend's file type when another language needs it.
  fun languageOf(path: String): String =
    when (path.substringAfterLast('.')) {
      "java" -> "JAVA"
      "kt",
      "kts" -> "kotlin"
      else -> error("No expression language for $path: only .java and .kt files have one")
    }
}
