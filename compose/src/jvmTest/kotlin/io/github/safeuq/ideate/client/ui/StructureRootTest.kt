package io.github.safeuq.ideate.client.ui

import io.github.safeuq.ideate.client.session.StructureNode
import io.github.safeuq.ideate.client.session.StructureTree
import kotlin.test.Test
import kotlin.test.assertEquals

/** The Structure tree's top rows, as JetBrains Client's (`ProtocolStructureViewBuilder`). */
class StructureRootTest {
  private val nodes =
    listOf(
      StructureNode(10, "Main.java", emptyList(), 0, listOf(1)),
      StructureNode(11, "Main", emptyList(), 0, listOf(2)),
      StructureNode(12, "main(String[]): void", emptyList(), 30, emptyList()),
    )

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/474
   *
   * The file row is hidden (`isRootNodeShown` is false), so the class is the top row.
   */
  @Test
  fun theFileRootIsHidden() {
    val tree = toProjectTree(StructureTree("/p/Main.java", nodes), emptyMap(), emptySet(), null)
    assertEquals(listOf("Main"), tree.children(null).map { it.fragments.single().text })
    assertEquals(listOf(12), tree.children(11).map { it.id })
    assertEquals(setOf(11, 12), tree.nodes.keys)
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/474
   *
   * A model that shows its root keeps the file row on top.
   */
  @Test
  fun aShownRootStaysOnTop() {
    val tree =
      toProjectTree(
        StructureTree("/p/Main.java", nodes, rootShown = true),
        emptyMap(),
        emptySet(),
        null,
      )
    assertEquals(listOf("Main.java"), tree.children(null).map { it.fragments.single().text })
  }
}
