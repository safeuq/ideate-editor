package io.github.safeuq.ideate.client.session

import io.github.safeuq.ideate.client.kernel.CREATE_DOCUMENT_PARAMETERS
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.put

class ExpressionDocumentsTest {
  private val fileId = buildJsonObject { put("serializedValue", "RErg") }
  private val logpoint =
    LineBreakpoint(
      id = buildJsonObject { put("uid", 3) },
      path = "/p/src/Main.java",
      line = 4,
      enabled = true,
      temporary = false,
      suspendPolicy = "NONE",
      logMessage = true,
    )

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/444
   *
   * The Log box asks for its document as JetBrains Client does (traced 2026-12-16): CODE_FRAGMENT.
   * The client sends the file's language (`{"id":"JAVA"}`); with no other expression to take it
   * from, Ideate sends null and the backend's editors provider decides (deviation D16).
   */
  @Test
  fun logBoxDocumentIsTheClientsCall() {
    val call =
      ExpressionDocuments.createDocumentArgs(
        "8rginu2qkk8kps6rb0cu",
        logpoint,
        ExpressionField.LOGPOINT,
        firstNonSpaceOffset = 122,
        fileId = fileId,
      )
    assertEquals(
      """{"frontendDocumentId":{"uid":"8rginu2qkk8kps6rb0cu"},"breakpointId":{"uid":3},""" +
        """"expression":{"expression":"","language":null,"customInfo":null,"mode":"EXPRESSION"},""" +
        """"sourcePosition":{"line":4,"offset":122,"fileId":{"serializedValue":"RErg"},"textRangeDto":null},""" +
        """"evaluationMode":"CODE_FRAGMENT"}""",
      call.toString(),
    )
    // The kernel sends the values in this order (XBreakpointApi.createDocument's parameters).
    assertEquals(CREATE_DOCUMENT_PARAMETERS, call.keys.toList())
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/589
   *
   * "Evaluate and log" is an EXPRESSION, as `XDebuggerExpressionComboBox`: as a CODE_FRAGMENT the
   * backend underlined `total` as "Not a statement".
   */
  @Test
  fun evaluateAndLogIsAnExpression() {
    val call =
      ExpressionDocuments.createDocumentArgs(
        "f",
        logpoint,
        ExpressionField.LOG,
        firstNonSpaceOffset = 122,
        fileId = fileId,
      )
    assertEquals(JsonPrimitive("EXPRESSION"), call["evaluationMode"])
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/444
   *
   * A field with text sends the breakpoint's own expression (its mode kept); Condition is
   * EXPRESSION.
   */
  @Test
  fun conditionSendsTheBreakpointsExpression() {
    val condition =
      Json.parseToJsonElement(
          """{"expression":"i > 1","language":{"id":"JAVA"},"customInfo":null,"mode":"EXPRESSION"}""",
        )
        .jsonObject
    val call =
      ExpressionDocuments.createDocumentArgs(
        "f",
        logpoint.copy(condition = condition),
        ExpressionField.CONDITION,
        firstNonSpaceOffset = 122,
        fileId = fileId,
      )
    assertEquals(condition, call["expression"])
    assertEquals(JsonPrimitive("EXPRESSION"), call["evaluationMode"])
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/444
   *
   * sourcePosition's offset is the line's first non-space character, as traced (122 = 116 + 6).
   */
  @Test
  fun offsetIsTheLinesFirstNonSpaceCharacter() {
    val text = "class Main {\n  void f() {\n\t  int i;\n}\n"
    assertEquals(29, ExpressionDocuments.firstNonSpaceOffset(text, 2))
    // A blank line: its end.
    assertEquals(4, ExpressionDocuments.firstNonSpaceOffset("a\n  \nb", 1))
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/444
   *
   * An empty field takes the language of the breakpoint's other expression, never the file's
   * extension: a logpoint in a Groovy file still gets its field (D16).
   */
  @Test
  fun anEmptyFieldTakesTheOtherExpressionsLanguage() {
    val condition =
      Json.parseToJsonElement(
          """{"expression":"i > 1","language":{"id":"Groovy"},"customInfo":null,"mode":"EXPRESSION"}""",
        )
        .jsonObject
    val call =
      ExpressionDocuments.createDocumentArgs(
        "f",
        logpoint.copy(path = "/p/src/Main.groovy", condition = condition),
        ExpressionField.LOG,
        firstNonSpaceOffset = 0,
        fileId = fileId,
      )
    assertEquals(
      """{"id":"Groovy"}""",
      call["expression"]?.jsonObject?.get("language").toString(),
    )
  }
}
