package io.github.safeuq.ideate.client.session

import com.jetbrains.rd.ide.model.ActionBehaviourSpecificationModel
import com.jetbrains.rd.ide.model.ActionModel
import com.jetbrains.rd.ide.model.OwnerAccessRequirementsModel
import com.jetbrains.rd.ide.model.PresentationModel
import kotlin.test.Test
import kotlin.test.assertEquals

/** Which of a backend window's header actions Ideate shows ([shownOnClient]). */
class HeaderActionShownTest {
  private fun action(text: String, behaviour: ActionBehaviourSpecificationModel?) =
    ActionModel(
      PresentationModel(0x3, text, null, null, emptyList(), false),
      emptyList(),
      OwnerAccessRequirementsModel(),
      behaviour,
      false,
      false,
      false,
      "\$Anonymous\$$text",
    )

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/477
   *
   * Structure's gear list holds Expand All and Collapse All (`FrontendOnly`, no client action
   * behind them) and the two navigation toggles; JetBrains Client shows only the toggles.
   */
  @Test
  fun frontendOnlyHeaderActionsAreLeftOut() {
    val actions =
      listOf(
        action("Expand All", ActionBehaviourSpecificationModel.FrontendOnly),
        action("Collapse All", ActionBehaviourSpecificationModel.FrontendOnly),
        action("Navigate with Single Click", null),
        action("Always Select Opened Element", ActionBehaviourSpecificationModel.BackendOnly),
      )

    assertEquals(
      listOf("Navigate with Single Click", "Always Select Opened Element"),
      actions.filter(::shownOnClient).map { it.presentation.text },
    )
  }
}
