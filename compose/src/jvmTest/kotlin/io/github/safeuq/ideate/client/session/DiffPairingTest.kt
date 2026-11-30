package io.github.safeuq.ideate.client.session

import kotlin.test.Test
import kotlin.test.assertEquals

class DiffPairingTest {
  @Test
  fun controlsBeforeViewer() {
    val pairing = DiffPairing()
    val claimed = mutableListOf<String>()
    pairing.controlArrived("kernel:left") { claimed += "left" }
    pairing.controlArrived("kernel:right") { claimed += "right" }
    pairing.controlArrived("kernel:other") { claimed += "other" }
    assertEquals(emptyList(), claimed)
    pairing.viewerArrived(listOf("kernel:left", "kernel:right"))
    assertEquals(listOf("left", "right"), claimed)
  }

  @Test
  fun viewerBeforeControls() {
    val pairing = DiffPairing()
    val claimed = mutableListOf<String>()
    pairing.viewerArrived(listOf("kernel:left", "kernel:right"))
    pairing.controlArrived("kernel:right") { claimed += "right" }
    pairing.controlArrived("kernel:left") { claimed += "left" }
    assertEquals(listOf("right", "left"), claimed)
  }

  @Test
  fun goneControlOrViewerIsNotClaimed() {
    val pairing = DiffPairing()
    val claimed = mutableListOf<String>()
    pairing.controlArrived("kernel:left") { claimed += "left" }
    pairing.controlGone("kernel:left")
    pairing.viewerArrived(listOf("kernel:left"))
    pairing.viewerGone(listOf("kernel:left"))
    pairing.controlArrived("kernel:left") { claimed += "late" }
    assertEquals(emptyList(), claimed)
  }
}
