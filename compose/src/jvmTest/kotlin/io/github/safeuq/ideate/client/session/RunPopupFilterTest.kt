package io.github.safeuq.ideate.client.session

import com.jetbrains.rd.ide.model.ActionBehaviourSpecificationModel
import com.jetbrains.rd.ide.model.ActionModel
import com.jetbrains.rd.ide.model.ActionTimestampSetModel
import com.jetbrains.rd.ide.model.AsyncActionGroupExpandResponse
import com.jetbrains.rd.ide.model.GroupIdAndChildrenModel
import com.jetbrains.rd.ide.model.NameBooleanValue
import com.jetbrains.rd.ide.model.NameStringValue
import com.jetbrains.rd.ide.model.OwnerAccessRequirementsModel
import com.jetbrains.rd.ide.model.PresentationModel
import com.jetbrains.rd.ide.model.ToggleActionModel
import io.github.safeuq.ideate.client.ui.MenuItem
import kotlin.test.Test
import kotlin.test.assertEquals

/** The run popup's rows by SEARCH_TAG and its "All Configurations" toggle (MenuTree, row 48). */
class RunPopupFilterTest {
  private fun row(id: String, tag: String?) =
    ActionModel(
      PresentationModel(
        0x3,
        id,
        null,
        null,
        listOfNotNull(tag?.let { NameStringValue(it, "SEARCH_TAG") }),
        false,
      ),
      emptyList(),
      OwnerAccessRequirementsModel(),
      ActionBehaviourSpecificationModel.BackendOnly,
      false,
      false,
      false,
      id,
    )

  private fun toggle(selected: Boolean) =
    ToggleActionModel(
      PresentationModel(
        0x3,
        "All Configurations",
        null,
        null,
        listOf(NameBooleanValue(selected, "selected")),
        false,
      ),
      emptyList(),
      OwnerAccessRequirementsModel(),
      ActionBehaviourSpecificationModel.BackendOnly,
      false,
      false,
      false,
      ALL_CONFIGURATIONS_TOGGLE,
    )

  private val rows =
    listOf(
      row("Beta", "recent"),
      row("Pinned", "pinned"),
      row("Alpha", "regular-hide"),
      row("Shown", "regular-show"),
      row("Dupe", "regular-dupe"),
      row("Hidden", "hidden"),
      row("Current File", null),
    )

  private fun shown(toggle: ToggleActionModel?): List<String> {
    val tree =
      MenuTree("popup@RunToolbarPopup", ActionTimestampSetModel(emptyList()), { null }, {}) { _, _
        ->
      }
    tree.add(
      AsyncActionGroupExpandResponse(
        emptyList(),
        listOf(GroupIdAndChildrenModel("Group", rows + listOfNotNull(toggle))),
        emptyList(),
      ),
    )
    return tree.entries("Group", inUnshownGroup = false).filterIsInstance<MenuItem>().map {
      it.id!!
    }
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/169 Bug:
   * https://github.com/safeuq/ideate-editor/issues/170
   *
   * Collapsed shows recent pinned regular show and untagged.
   *
   * Bug: https://github.com/safeuq/ideate-editor/issues/93
   *
   * With the toggle closed, recent, pinned, regular-show and untagged rows show.
   */
  @Test
  fun collapsedShowsRecentPinnedRegularShowAndUntagged() {
    assertEquals(
      listOf("Beta", "Pinned", "Shown", "Current File", ALL_CONFIGURATIONS_TOGGLE),
      shown(toggle(selected = false)),
    )
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/169 Bug:
   * https://github.com/safeuq/ideate-editor/issues/170
   *
   * Expanded shows all but hidden.
   *
   * Bug: https://github.com/safeuq/ideate-editor/issues/93
   *
   * With the toggle open, all rows but hidden ones show, as IntelliJ's shouldBeShowing.
   */
  @Test
  fun expandedShowsAllButHidden() {
    assertEquals(
      listOf("Beta", "Pinned", "Alpha", "Shown", "Dupe", "Current File", ALL_CONFIGURATIONS_TOGGLE),
      shown(toggle(selected = true)),
    )
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/93
   *
   * A menu without the toggle shows all but hidden rows.
   */
  @Test
  fun withoutTheToggleAllButHiddenShow() {
    assertEquals(listOf("Beta", "Pinned", "Alpha", "Shown", "Dupe", "Current File"), shown(null))
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/169 Bug:
   * https://github.com/safeuq/ideate-editor/issues/170
   *
   * The toggle keeps the popup open.
   *
   * Bug: https://github.com/safeuq/ideate-editor/issues/93
   *
   * The "All Configurations" row keeps the popup open (KeepPopupOnPerform.Always).
   */
  @Test
  fun theToggleKeepsThePopupOpen() {
    assertEquals(true, shownItems().single { it.id == ALL_CONFIGURATIONS_TOGGLE }.keepOpen)
  }

  private fun shownItems(): List<MenuItem> {
    val tree = MenuTree("p", ActionTimestampSetModel(emptyList()), { null }, {}) { _, _ -> }
    tree.add(
      AsyncActionGroupExpandResponse(
        emptyList(),
        listOf(GroupIdAndChildrenModel("G", listOf(toggle(false)))),
        emptyList(),
      ),
    )
    return tree.entries("G", inUnshownGroup = false).filterIsInstance<MenuItem>()
  }
}
