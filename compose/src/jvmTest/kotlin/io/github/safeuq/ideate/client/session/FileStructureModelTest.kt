package io.github.safeuq.ideate.client.session

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject

/**
 * The File Structure popup's tree, filters and typing.
 *
 * Bug: https://github.com/safeuq/ideate-editor/issues/677
 */
class FileStructureModelTest {
  private val sent = mutableListOf<String>()
  private val model = FileStructureModel { name, isEnabled, isAutoClicked ->
    sent += "$name $isEnabled $isAutoClicked"
  }

  private fun names() = model.rows().map { "  ".repeat(it.depth) + it.element.name }

  private fun load(selection: Int? = null) {
    model.setModel(Json.parseToJsonElement(MODEL).jsonObject)
    model.setNodes(Json.parseToJsonElement("null"))
    assertTrue(model.isUpdatePending)
    model.setNodes(Json.parseToJsonElement(nodes(selection)))
    assertFalse(model.isUpdatePending)
  }

  /** Bug: https://github.com/safeuq/ideate-editor/issues/677 */
  @Test
  fun showsTheTreeWithTheCaretsElementSelected() {
    load(selection = 3)
    assertEquals(listOf("Greeter", "  greet(): void", "  name: String"), names())
    assertEquals(3, model.selectedId)
  }

  /** Bug: https://github.com/safeuq/ideate-editor/issues/677 */
  @Test
  fun typingKeepsMatchesAndWhatIsAboveThem() {
    load()
    model.search("nam")
    assertEquals(listOf("Greeter", "  name: String"), names())
    assertEquals(3, model.selectedId)
    assertEquals(listOf(0..2), model.rows().last().matches)
    model.search("")
    assertEquals(3, names().size)
  }

  /** Bug: https://github.com/safeuq/ideate-editor/issues/677 */
  @Test
  fun aSearchWithoutAMatchTurnsOnInheritedMembersAndBackspaceTurnsThemOff() {
    load()
    model.setDeferredNodes(Json.parseToJsonElement(DEFERRED))
    model.search("hashC")
    assertEquals(listOf("Greeter", "  hashCode(): int"), names())
    assertEquals(listOf("Inherited true true"), sent)
    model.search("hash")
    assertEquals(listOf("Inherited true true", "Inherited false true"), sent.take(2))
  }

  /** Bug: https://github.com/safeuq/ideate-editor/issues/677 */
  @Test
  fun inheritedMembersWaitForTheirNodes() {
    load()
    model.toggle(model.actions.single { it.name == "Inherited" })
    assertTrue(model.isUpdatePending)
    model.setDeferredNodes(Json.parseToJsonElement(DEFERRED))
    assertFalse(model.isUpdatePending)
    assertEquals(
      listOf("Greeter", "  greet(): void", "  name: String", "  hashCode(): int"),
      names(),
    )
  }

  /**
   * The caret in a method of an inner class: the class, closed otherwise, is opened. Closing it
   * selects it, as `JTree` does, and nothing opens it again.
   *
   * Bug: https://github.com/safeuq/ideate-editor/issues/677
   */
  @Test
  fun opensTheParentsOfTheCaretsElement() {
    load()
    val inner =
      """[${element(1, 0, 0, "Greeter")},${element(5, 1, 0, "Polite")},${element(6, 5, 0, "bow()")},${element(7, 5, 1, "title")}]"""
    fun send(selection: Int?) =
      model.setNodes(
        Json.parseToJsonElement(
          """{"editorSelectionId":$selection,"nodes":$inner,"nodeProviders":[]}""",
        ),
      )
    send(null)
    assertEquals(listOf("Greeter", "  Polite"), names())
    model.select(-1)
    send(6)
    assertEquals(listOf("Greeter", "  Polite", "    bow()", "    title"), names())
    assertEquals(6, model.selectedId)
    model.toggleExpanded(5)
    assertEquals(5, model.selectedId)
    model.toggle(model.actions.first())
    assertEquals(listOf("Greeter", "  Polite"), names())
  }

  /** The typed text's matches one after the other, and round the ends. */
  @Test
  fun arrowsGoFromMatchToMatch() {
    load()
    model.search("e")
    model.selectFirstMatch()
    val first = model.selectedId
    model.selectNextMatch(-1)
    val last = model.selectedId
    assertEquals(3, last)
    model.selectNextMatch(1)
    assertEquals(first, model.selectedId)
    model.selectLastMatch()
    assertEquals(last, model.selectedId)
  }

  /** "Show fields" is reverted: on by default, and unchecking it turns the filter on. */
  @Test
  fun aFilterHidesItsElements() {
    load()
    val fields = model.actions.single { it.name == "SHOW_FIELDS" }
    assertTrue(model.isChecked(fields))
    model.toggle(fields)
    assertFalse(model.isChecked(fields))
    assertEquals(listOf("Greeter", "  greet(): void"), names())
    assertEquals(listOf("SHOW_FIELDS false false"), sent)
  }

  private companion object {
    private const val PACKAGE = "com.intellij.platform.structureView.impl.uiModel"

    private fun element(id: Int, parent: Int, index: Int, name: String, isField: Boolean = false) =
      """{"id":$id,"parentId":$parent,"index":$index,"speedSearchText":"$name","presentation":{"icon":null,"presentableText":"$name","locationString":null},"autoExpand":false,"alwaysShowsPlus":false,"alwaysLeaf":false,"filterResults":[${!isField}]}"""

    val MODEL =
      """{"rootNode":${element(0, -1, 0, "Greeter.java")},"smartExpand":true,"minimumAutoExpandDepth":2,"rootNodeShown":false,"actions":[
        {"type":"$PACKAGE.SorterTreeActionDto","actionType":"SORTER","name":"ALPHA_COMPARATOR","isReverted":false,"presentationDto":{"icon":null,"text":"Sort Alphabetically","description":null},"isEnabledByDefault":false},
        {"type":"$PACKAGE.FilterTreeActionDto","order":0,"actionType":"FILTER","name":"SHOW_FIELDS","isReverted":true,"presentationDto":{"icon":null,"text":"Show Fields","description":null},"isEnabledByDefault":true,"shortcutsIds":null,"actionIdForShortcut":null,"checkboxText":"Show Fields"},
        {"type":"$PACKAGE.NodeProviderTreeActionDto","actionType":"FILTER","name":"Inherited","isReverted":false,"presentationDto":{"icon":null,"text":"Inherited","description":null},"isEnabledByDefault":false,"shortcutsIds":null,"actionIdForShortcut":"FileStructurePopup","checkboxText":"Inherited members"}
      ]}"""

    fun nodes(selection: Int?) =
      """{"editorSelectionId":$selection,"nodes":[${element(1, 0, 0, "Greeter")},${element(3, 1, 1, "name: String", isField = true)},${element(2, 1, 0, "greet(): void")}],"nodeProviders":[],"deferredProviderNodes":"x","rootNode":null}"""

    val DEFERRED =
      """{"nodeProviders":[{"providerName":"Inherited","nodes":[${element(4, 1, 2, "hashCode(): int")}]}],"nodes":[${element(1, 0, 0, "Greeter")},${element(3, 1, 1, "name: String", isField = true)},${element(2, 1, 0, "greet(): void")}]}"""
  }
}
