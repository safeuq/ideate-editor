package io.github.safeuq.ideate.client.session

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonNull

class StructureViewsTest {
  /**
   * The `TreeNodesDto` the backend sent for a Spring bean's Physical view (2026-12-16, icons left
   * out): the class, then its method and field in the backend's sorted order, which is not the
   * order of the list.
   *
   * Bug: https://github.com/safeuq/ideate-editor/issues/241
   */
  @Test
  fun physicalTreeFollowsParentsAndIndexes() {
    val tree =
      StructureViews.physicalTree(PATH, Json.parseToJsonElement(TREE_NODES), rootShown = false)!!

    assertEquals(
      listOf("GreetingService.java", "GreetingService", "welcome(): String", "greeter: Greeter"),
      tree.nodes.map { it.name },
    )
    assertEquals(
      listOf(listOf(1), listOf(2, 3), emptyList(), emptyList()),
      tree.nodes.map { it.children },
    )
    assertEquals(listOf(0, 1, 2, 3), tree.nodes.map { it.id })
    assertTrue(tree.nodes.all { it.offset == -1 })
    assertEquals(PATH, tree.path)
  }

  /**
   * The flow's first element is `null`.
   *
   * Bug: https://github.com/safeuq/ideate-editor/issues/241
   */
  @Test
  fun aNullElementIsNoTree() {
    assertNull(StructureViews.physicalTree(PATH, JsonNull, rootShown = false))
  }

  /**
   * A Spring bean's rd tree is its Logical view (Autowires, Methods, …), so it differs from the
   * Physical one; a plain class's rd tree has the same nodes in another order.
   *
   * Bug: https://github.com/safeuq/ideate-editor/issues/241
   */
  @Test
  fun treesDifferOnlyWhenTheirNodesDo() {
    val physical =
      StructureViews.physicalTree(PATH, Json.parseToJsonElement(TREE_NODES), rootShown = false)!!
    val logical =
      tree("", "GreetingService", "Autowires", "Greeter", "Methods", "welcome(): String")
    val sameInSourceOrder =
      tree("GreetingService.java", "GreetingService", "greeter: Greeter", "welcome(): String")

    assertTrue(StructureViews.differ(logical, physical))
    assertFalse(StructureViews.differ(sameInSourceOrder, physical))
  }

  /**
   * The model's `rootNodeShown` (false for the Physical view: IntelliJ hides the file row) goes
   * into the tree; a model without it hides the root too.
   *
   * Bug: https://github.com/safeuq/ideate-editor/issues/474
   */
  @Test
  fun rootShownComesFromTheModel() {
    assertFalse(
      StructureViews.rootNodeShown(Json.parseToJsonElement("""{"rootNodeShown":false}""")),
    )
    assertTrue(StructureViews.rootNodeShown(Json.parseToJsonElement("""{"rootNodeShown":true}""")))
    assertFalse(StructureViews.rootNodeShown(null))
    val tree =
      StructureViews.physicalTree(PATH, Json.parseToJsonElement(TREE_NODES), rootShown = true)!!
    assertTrue(tree.rootShown)
  }

  private fun tree(vararg names: String) =
    StructureTree(
      PATH,
      names.mapIndexed { index, name -> StructureNode(index, name, emptyList(), 0, emptyList()) },
    )

  private companion object {
    const val PATH = "/project/src/demo/GreetingService.java"

    val TREE_NODES =
      """
      {"editorSelectionId":null,"nodes":[
        {"id":1,"parentId":0,"index":0,"speedSearchText":"GreetingService","presentation":{"icon":null,"presentableText":"GreetingService","locationString":null,"textAttributesKey":null,"locationPrefix":" (","locationSuffix":")","coloredText":[]},"autoExpand":false,"alwaysShowsPlus":true,"alwaysLeaf":false,"filterResults":[]},
        {"id":3,"parentId":1,"index":1,"speedSearchText":"greeter: Greeter","presentation":{"icon":null,"presentableText":"greeter: Greeter","locationString":null,"textAttributesKey":null,"locationPrefix":" (","locationSuffix":")","coloredText":[]},"autoExpand":false,"alwaysShowsPlus":false,"alwaysLeaf":false,"filterResults":[]},
        {"id":2,"parentId":1,"index":0,"speedSearchText":"welcome(): String","presentation":{"icon":null,"presentableText":"welcome(): String","locationString":null,"textAttributesKey":null,"locationPrefix":" ","locationSuffix":"","coloredText":[]},"autoExpand":false,"alwaysShowsPlus":false,"alwaysLeaf":false,"filterResults":[]}
       ],
       "nodeProviders":[],"deferredProviderNodes":"rjbbied0luq14ca9vhkm",
       "rootNode":{"id":0,"parentId":-1,"index":0,"speedSearchText":"GreetingService.java","presentation":{"icon":null,"presentableText":"GreetingService.java","locationString":null,"textAttributesKey":null,"locationPrefix":null,"locationSuffix":null,"coloredText":[]},"autoExpand":false,"alwaysShowsPlus":true,"alwaysLeaf":false,"filterResults":[]}}
      """
        .trimIndent()
  }
}
