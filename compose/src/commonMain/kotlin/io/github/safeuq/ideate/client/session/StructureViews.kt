package io.github.safeuq.ideate.client.session

import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

/**
 * A file's second structure view, as IntelliJ's `StructureViewWrapperImpl` shows a
 * `StructureViewComposite`: one tab per view, Logical first, then Physical
 * (docs/plans/structure-views.md). The backend's rd tree is the composite's first view, Logical
 * when the file has one; the Physical tree comes from `StructureTreeApi`
 * (`BackendStructureTreeService` builds the Physical view there).
 */
object StructureViews {
  /** `StructureViewBundle`'s `structureview.tab.logical` and `.physical`. */
  const val LOGICAL = "Logical"
  const val PHYSICAL = "Physical"

  /**
   * A `TreeNodesDto` as a [StructureTree] of [path]: the root first, then pre-order with each
   * parent's children by their `index` (the backend's sorted order). Offsets are -1: a row
   * navigates with `navigateToElement` and the node's id. Null for a `null` element (the flow's
   * first).
   */
  fun physicalTree(path: String, treeNodes: JsonElement, rootShown: Boolean): StructureTree? {
    val dto = treeNodes as? JsonObject ?: return null
    val root = dto["rootNode"] as? JsonObject ?: return null
    val elements = dto["nodes"]?.jsonArray.orEmpty().map { it.jsonObject }
    val children =
      elements
        .groupBy { it.number("parentId") }
        .mapValues { (_, list) -> list.sortedBy { it.number("index") } }
    val nodes = mutableListOf<StructureNode>()
    fun visit(element: JsonObject): Int {
      val position = nodes.size
      nodes += StructureNode(element.number("id"), name(element), icons(element), -1, emptyList())
      val childPositions = children[element.number("id")].orEmpty().map(::visit)
      nodes[position] = nodes[position].copy(children = childPositions)
      return position
    }
    visit(root)
    return StructureTree(path, nodes, rootShown)
  }

  /** The model's `rootNodeShown`; false when it's missing, as for the rd tree. */
  fun rootNodeShown(model: JsonElement?): Boolean =
    (model as? JsonObject)?.get("rootNodeShown")?.jsonPrimitive?.content == "true"

  /**
   * Whether [rdTree] is another view than [physical], so the file has two: their nodes' names below
   * the root differ, order aside (the backend sorts only the Physical one). For a file without a
   * Logical view both are built from the same model and match.
   */
  fun differ(rdTree: StructureTree, physical: StructureTree): Boolean =
    rdTree.nodes.drop(1).map { it.name }.sorted() != physical.nodes.drop(1).map { it.name }.sorted()

  private fun name(element: JsonObject): String {
    val presentation = element["presentation"] as? JsonObject
    return presentation?.text("presentableText") ?: element.text("speedSearchText").orEmpty()
  }

  private fun icons(element: JsonObject): List<String> =
    listOfNotNull(iconPath((element["presentation"] as? JsonObject)?.get("icon")))

  private fun JsonObject.number(key: String): Int = getValue(key).jsonPrimitive.int

  private fun JsonObject.text(key: String): String? =
    (get(key) as? kotlinx.serialization.json.JsonPrimitive)?.takeIf { it.isString }?.content
}
