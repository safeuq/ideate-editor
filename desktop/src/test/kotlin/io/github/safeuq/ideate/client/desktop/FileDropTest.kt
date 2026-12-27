package io.github.safeuq.ideate.client.desktop

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.awt.ComposeWindow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.unit.Density
import io.github.safeuq.ideate.client.ui.FileDropTarget
import java.awt.Component
import java.awt.Container
import java.awt.GraphicsEnvironment
import java.awt.Point
import java.awt.Rectangle
import java.awt.datatransfer.DataFlavor
import java.awt.datatransfer.Transferable
import java.awt.dnd.DnDConstants
import java.awt.dnd.DropTarget
import java.awt.dnd.DropTargetContext
import java.awt.dnd.DropTargetDragEvent
import java.awt.dnd.DropTargetDropEvent
import java.io.File
import javax.swing.SwingUtilities
import kotlin.test.Test
import kotlin.test.assertEquals

/** The system's drag of files, made up: no tool of ours can start a real one. */
class FileDropTest {
  private val seen = mutableListOf<String>()
  private val target =
    object : FileDropTarget {
      override fun moved(position: Offset) {
        if (seen.lastOrNull() != "moved") seen += "moved"
      }

      override fun left() {
        if (seen.lastOrNull() != "left") seen += "left"
      }

      override fun dropped(position: Offset, files: List<File>): Boolean {
        seen += "dropped ${files.map { it.name }} at ${position.x.toInt()}"
        return true
      }
    }

  private class Drag(
    context: DropTargetContext,
    sourceActions: Int,
    private val flavor: DataFlavor,
  ) : DropTargetDragEvent(context, Point(50, 50), DnDConstants.ACTION_MOVE, sourceActions) {
    override fun isDataFlavorSupported(df: DataFlavor) = df == flavor

    override fun acceptDrag(dragOperation: Int) = Unit

    override fun rejectDrag() = Unit
  }

  private class Drop(context: DropTargetContext, sourceActions: Int) :
    DropTargetDropEvent(context, Point(50, 50), DnDConstants.ACTION_MOVE, sourceActions) {
    val accepted = mutableListOf<Int>()
    var success: Boolean? = null

    override fun acceptDrop(dropAction: Int) {
      accepted += dropAction
    }

    override fun dropComplete(success: Boolean) {
      this.success = success
    }

    override fun getTransferable() =
      object : Transferable {
        override fun getTransferDataFlavors() = arrayOf(DataFlavor.javaFileListFlavor)

        override fun isDataFlavorSupported(flavor: DataFlavor) =
          flavor == DataFlavor.javaFileListFlavor

        override fun getTransferData(flavor: DataFlavor) = listOf(File("a.txt"), File("b.txt"))
      }
  }

  private fun dropTargets(component: Component): List<DropTarget> =
    listOfNotNull(component.dropTarget) +
      (component as? Container)?.components.orEmpty().flatMap(::dropTargets)

  private fun window(check: (DropTarget) -> Unit) {
    if (GraphicsEnvironment.isHeadless()) return
    lateinit var frame: ComposeWindow
    SwingUtilities.invokeAndWait {
      frame = ComposeWindow()
      frame.bounds = Rectangle(100, 100, 300, 200)
      frame.setContent { Box(fileDrop(target, Density(2f)).fillMaxSize()) }
      frame.isVisible = true
    }
    try {
      Thread.sleep(800)
      SwingUtilities.invokeAndWait { check(dropTargets(frame).single()) }
    } finally {
      SwingUtilities.invokeAndWait { frame.dispose() }
    }
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/938
   *
   * The file manager proposes a move, after which it may delete the files: they are copied.
   */
  @Test
  fun `files that the system would move are copied`() = window { dropTarget ->
    val context = dropTarget.dropTargetContext
    val actions = DnDConstants.ACTION_COPY_OR_MOVE
    dropTarget.dragEnter(Drag(context, actions, DataFlavor.javaFileListFlavor))
    dropTarget.dragOver(Drag(context, actions, DataFlavor.javaFileListFlavor))
    val drop = Drop(context, actions)
    dropTarget.drop(drop)
    assertEquals(DnDConstants.ACTION_COPY, drop.accepted.last())
    assertEquals(true, drop.success)
    assertEquals(listOf("moved", "dropped [a.txt, b.txt] at 100", "left"), seen)
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/938
   *
   * Text, and files that can only be moved, are not for the tree.
   */
  @Test
  fun `text and files that can only be moved are not taken`() = window { dropTarget ->
    val context = dropTarget.dropTargetContext
    dropTarget.dragEnter(Drag(context, DnDConstants.ACTION_COPY, DataFlavor.stringFlavor))
    dropTarget.dragEnter(Drag(context, DnDConstants.ACTION_MOVE, DataFlavor.javaFileListFlavor))
    assertEquals(emptyList(), seen)
  }
}
