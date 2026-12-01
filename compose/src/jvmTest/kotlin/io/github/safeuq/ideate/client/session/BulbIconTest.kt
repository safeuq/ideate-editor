package io.github.safeuq.ideate.client.session

import com.jetbrains.ide.model.popups.RdPopupMenuItemKind
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

/** Pending row 102: the bulb's icon follows IntelliJ's `LightBulbUtil.getIcon`. */
class BulbIconTest {
  @Test
  fun anErrorFixGivesTheRedBulb() {
    assertEquals(
      "expui/codeInsight/quickfixBulb.svg",
      bulbIcon(listOf(RdPopupMenuItemKind.Intention, RdPopupMenuItemKind.ErrorFix)),
    )
    assertEquals(
      "expui/codeInsight/intentionBulb.svg",
      bulbIcon(listOf(RdPopupMenuItemKind.Intention)),
    )
    assertNull(bulbIcon(emptyList()))
  }
}
