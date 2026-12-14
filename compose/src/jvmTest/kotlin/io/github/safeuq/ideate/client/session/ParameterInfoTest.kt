package io.github.safeuq.ideate.client.session

import com.jetbrains.rd.ide.model.HtmlRawSignatureItem
import com.jetbrains.rd.ide.model.ParameterInfoContext
import com.jetbrains.rd.ide.model.Range
import com.jetbrains.rd.ide.model.RawParameterPresentationItem
import com.jetbrains.rd.ide.model.RawSignaturePresentationItem
import com.jetbrains.rd.ide.model.SignatureItem
import kotlin.test.Test
import kotlin.test.assertEquals

class ParameterInfoTest {
  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/190
   *
   * Signature item bolds the current parameter without the space before it.
   */
  @Test
  fun signatureItemBoldsTheCurrentParameterWithoutTheSpaceBeforeIt() {
    // As the backend sent it for `builder.insert(0, greeting)` with the caret on `greeting`.
    val item =
      SignatureItem(
        "int offset, @Nullable Object obj",
        listOf(0, 11),
        listOf(11, 32),
        1,
        false,
        false,
      )
    assertEquals(
      SignatureRow("int offset, @Nullable Object obj", 12 until 32),
      ParameterInfo.toRow(item),
    )
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/190
   *
   * An index past the parameters bolds nothing.
   */
  @Test
  fun anIndexPastTheParametersBoldsNothing() {
    val item = SignatureItem("int ch", listOf(0), listOf(6), 1, true, true)
    assertEquals(
      SignatureRow("int ch", null, deprecated = true, disabled = true),
      ParameterInfo.toRow(item),
    )
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/190
   *
   * A method without parameters shows IntelliJ's placeholder.
   */
  @Test
  fun aMethodWithoutParametersShowsIntelliJsPlaceholder() {
    val item = SignatureItem("", emptyList(), emptyList(), 0, false, false)
    assertEquals(SignatureRow("<no parameters>", null), ParameterInfo.toRow(item))
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/190
   *
   * Html items lose their tags and keep the bold part.
   */
  @Test
  fun htmlItemsLoseTheirTagsAndKeepTheBoldPart() {
    val item = HtmlRawSignatureItem("a: Int, <b>b: List&lt;String&gt;</b>", 1, false, false)
    assertEquals(SignatureRow("a: Int, b: List<String>", 8 until 23), ParameterInfo.toRow(item))
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/190
   *
   * Raw presentation items join their parameters.
   */
  @Test
  fun rawPresentationItemsJoinTheirParameters() {
    val item =
      RawSignaturePresentationItem(
        listOf(
          RawParameterPresentationItem("<i>a</i>: Int", null, false),
          RawParameterPresentationItem("b: String", null, false),
        ),
        ", ",
        1,
        false,
        false,
      )
    assertEquals(SignatureRow("a: Int, b: String", 8 until 17), ParameterInfo.toRow(item))
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/190
   *
   * A context gives one row per signature and the call range.
   */
  @Test
  fun aContextGivesOneRowPerSignatureAndTheCallRange() {
    val context =
      ParameterInfoContext(
        listOf(SignatureItem("int ch", listOf(0), listOf(6), 0, false, false)),
        0,
        Range(193, 195),
        false,
        true,
      )
    assertEquals(
      ParameterInfoState("/p/Main.java", 193, 195, listOf(SignatureRow("int ch", 0 until 6)), 0),
      ParameterInfo.toState("/p/Main.java", context),
    )
  }
}
