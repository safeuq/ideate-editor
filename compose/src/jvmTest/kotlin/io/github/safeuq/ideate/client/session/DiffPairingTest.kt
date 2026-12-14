package io.github.safeuq.ideate.client.session

import kotlin.test.Test
import kotlin.test.assertEquals

class DiffPairingTest {
  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/269
   *
   * Controls before viewer.
   */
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

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/269
   *
   * Viewer before controls.
   */
  @Test
  fun viewerBeforeControls() {
    val pairing = DiffPairing()
    val claimed = mutableListOf<String>()
    pairing.viewerArrived(listOf("kernel:left", "kernel:right"))
    pairing.controlArrived("kernel:right") { claimed += "right" }
    pairing.controlArrived("kernel:left") { claimed += "left" }
    assertEquals(listOf("right", "left"), claimed)
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/269
   *
   * Gone control or viewer is not claimed.
   */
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
