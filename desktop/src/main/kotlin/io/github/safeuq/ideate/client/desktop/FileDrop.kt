package io.github.safeuq.ideate.client.desktop

import androidx.compose.foundation.draganddrop.dragAndDropTarget
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.draganddrop.DragAndDropEvent
import androidx.compose.ui.draganddrop.DragAndDropTarget
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.unit.Density
import io.github.safeuq.ideate.client.ui.FileDropTarget
import java.awt.datatransfer.DataFlavor
import java.awt.datatransfer.UnsupportedFlavorException
import java.awt.dnd.DnDConstants
import java.awt.dnd.DropTargetDragEvent
import java.awt.dnd.DropTargetDropEvent
import java.io.File
import java.io.IOException

/** Gives [target] the files that the system's file manager drags, for `LocalFileDrop`. */
@OptIn(ExperimentalComposeUiApi::class)
internal fun fileDrop(target: FileDropTarget, density: Density): Modifier =
  Modifier.dragAndDropTarget(
    shouldStartDragAndDrop = { event ->
      val drag = event.nativeEvent as? DropTargetDragEvent
      drag != null &&
        drag.sourceActions and DnDConstants.ACTION_COPY != 0 &&
        drag.isDataFlavorSupported(DataFlavor.javaFileListFlavor)
    },
    target =
      object : DragAndDropTarget {
        /** In px from the root; Compose's own is internal. */
        private fun position(event: DragAndDropEvent): Offset {
          val native = event.nativeEvent
          val point =
            if (native is DropTargetDropEvent) native.location
            else (native as DropTargetDragEvent).location
          return Offset(point.x * density.density, point.y * density.density)
        }

        override fun onEntered(event: DragAndDropEvent) = target.moved(position(event))

        override fun onMoved(event: DragAndDropEvent) = target.moved(position(event))

        override fun onExited(event: DragAndDropEvent) = target.left()

        override fun onEnded(event: DragAndDropEvent) = target.left()

        override fun onDrop(event: DragAndDropEvent): Boolean {
          val drop = event.nativeEvent as DropTargetDropEvent
          // Compose has accepted what the file manager proposes, often a move, after which it may
          // delete the user's file. The last call counts.
          drop.acceptDrop(DnDConstants.ACTION_COPY)
          val files =
            try {
              drop.transferable.getTransferData(DataFlavor.javaFileListFlavor) as List<*>
            } catch (_: IOException) {
              return false
            } catch (_: UnsupportedFlavorException) {
              return false
            }
          return target.dropped(position(event), files.filterIsInstance<File>())
        }
      },
  )
