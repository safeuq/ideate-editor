package io.github.safeuq.ideate.client.session

import com.jetbrains.rd.ide.model.ActionBaseModel
import com.jetbrains.rd.ide.model.ActionBehaviourSpecificationModel
import com.jetbrains.rd.ide.model.ActionModel
import com.jetbrains.rd.ide.model.ActionReferenceModel
import com.jetbrains.rd.ide.model.ActionRegistrationModel
import com.jetbrains.rd.ide.model.GroupModel
import com.jetbrains.rd.ide.model.OwnerAccessRequirementsModel
import com.jetbrains.rd.ide.model.PresentationModel
import com.jetbrains.rd.ide.model.SeparatorModel
import kotlin.test.Test
import kotlin.test.assertEquals

/** The Keymap page's tree, as `ActionTreeGroupUtil.createMainGroup` builds it. */
class KeymapTreeTest {
  private fun presentation(text: String, popup: Boolean = false) =
    PresentationModel(if (popup) 0x7 else 0x3, text, null, null, emptyList(), false)

  private fun action(id: String, text: String) =
    ActionModel(
      presentation(text),
      emptyList(),
      OwnerAccessRequirementsModel(),
      ActionBehaviourSpecificationModel.BackendOnly,
      false,
      false,
      false,
      id,
    )

  private fun group(id: String, text: String) =
    GroupModel(
      false,
      presentation(text),
      emptyList(),
      OwnerAccessRequirementsModel(),
      ActionBehaviourSpecificationModel.BackendOnly,
      false,
      false,
      false,
      id,
    )

  private fun children(vararg ids: String): List<ActionRegistrationModel> = ids.map {
    if (it == "-") SeparatorModel(null) else ActionReferenceModel(it)
  }

  /** One line per row, indented by its depth: "Copy (EditorCopy)", "-" for a separator. */
  private fun lines(rows: List<KeymapTreeRow>, indent: String = ""): List<String> =
    rows.flatMap { row ->
      when (row) {
        is KeymapTreeRow.Action -> {
          val inherited = row.inheritedFrom?.let { " inherited from $it" }.orEmpty()
          listOf("$indent${row.name} (${row.id})$inherited")
        }
        is KeymapTreeRow.Group -> listOf("$indent${row.name}:") + lines(row.children, "$indent  ")
        KeymapTreeRow.Separator -> listOf("$indent-")
      }
    }

  private val registered: Map<String, ActionBaseModel> =
    listOf(
        group("MainMenu", ""),
        group("EditMenu", "_Edit"),
        group("CodeMenu", "_Code"),
        group("Unnamed", ""),
        group("Other.KeymapGroup", ""),
        group("Zoom", "Zoom"),
        group("Appearance", "Appearance"),
        group("GenerateGroup", "Generate"),
        group("EditorActions", "Editor Actions"),
        action("\$Copy", "_Copy"),
        action("\$Paste", "_Paste"),
        action("Borrower", "Borrower"),
        action("ReformatCode", "_Reformat Code"),
        action("EditorUp", "Up"),
        action("EditorDown", "Down"),
        action("ZoomIn", "Zoom In"),
        action("Font", "Font"),
        action("GenerateGetter", "Getter"),
        action("IntentionActionAsAction_b", "Fix"),
        action("Zebra", "Zebra"),
        action("Apple", "Apple"),
        action("NoText", ""),
        action("GotoFile", "File..."),
        action("Sync", "Sync"),
      )
      .associateBy { it.actionId }

  private val tree =
    keymapTree(
      mapOf(
        "MainMenu" to children("EditMenu", "CodeMenu"),
        "EditMenu" to children("\$Paste", "Unnamed", "-", "-", "Borrower", "Zebra", "-"),
        "Unnamed" to children("-", "\$Copy", "-"),
        "CodeMenu" to children("ReformatCode", "\$Copy", "NotRegistered"),
        "Other.KeymapGroup" to children("Zoom", "Appearance"),
        "Zoom" to children("ZoomIn"),
        "Appearance" to children("Font"),
        "GenerateGroup" to children("GenerateGetter"),
        "EditorActions" to children("EditorUp", "EditorDown", "EditorPageDown", "NoName"),
        "ExternalSystem.Actions" to children("Sync", "Borrower"),
      ),
      registered,
      mapOf("GotoFile" to "Code"),
      inheritedFrom = { mapOf("Borrower" to "ReformatCode", "Sync" to "ExpandAll")[it] },
    ) {
      it != "Borrower"
    }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/323
   *
   * The groups in the client's order. Editor actions by id; a menu's nameless group gives its rows
   * to the menu with its first separator, none is last or doubled; an action in two menus is in
   * both; Other has its groups by name, then by text every action that is nowhere else, without
   * Generate's. Page Down is only named by its group: its text is Ideate's (issue 553).
   */
  @Test
  fun `the tree has createMainGroup's groups and order`() {
    assertEquals(
      """
      Editor Actions:
        Down (EditorDown)
        Page Down (EditorPageDown)
        Up (EditorUp)
        NoName (NoName)
      Main Menu:
        Edit:
          Paste (${'$'}Paste)
          -
          Copy (${'$'}Copy)
          -
          Zebra (Zebra)
        Code:
          Reformat Code (ReformatCode)
          Copy (${'$'}Copy)
          File... (GotoFile)
      Tool Windows:
      External Tools:
      External Build Systems:
        Sync (Sync) inherited from Expand All
        Borrower (Borrower) inherited from Reformat Code
      Macros:
      Intentions:
        Fix (IntentionActionAsAction_b)
      Quick Lists:
      Other:
        Appearance:
          Font (Font)
        Zoom:
          Zoom In (ZoomIn)
        Apple (Apple)
        NoText (NoText)
      """
        .trimIndent()
        .lines(),
      lines(tree),
    )
  }
}
