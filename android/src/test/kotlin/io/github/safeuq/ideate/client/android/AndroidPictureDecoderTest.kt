package io.github.safeuq.ideate.client.android

import kotlin.test.assertEquals
import kotlin.test.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class AndroidPictureDecoderTest {
  private fun svg(before: String, color: String) =
    AndroidPictureDecoder.decodeSvg(
      "$before<svg xmlns=\"http://www.w3.org/2000/svg\" width=\"64\" height=\"32\">" +
        "<rect width=\"9\" height=\"9\" fill=\"$color\"/></svg>",
    )

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/739
   *
   * AndroidSVG leaves out what a file's own entities stand for, so a red square was black. Such a
   * file isn't drawn, and the view says so.
   */
  @Test
  fun anSvgWithEntitiesIsNotDrawnWrongly() {
    assertEquals(64 to 32, svg("", "#f00")?.let { it.width to it.height })
    assertNull(svg("<!DOCTYPE svg [<!ENTITY red \"#f00\">]>", "&red;"))
  }
}
