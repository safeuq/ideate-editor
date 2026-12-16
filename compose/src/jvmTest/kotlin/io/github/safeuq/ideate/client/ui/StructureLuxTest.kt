package io.github.safeuq.ideate.client.ui

import io.github.safeuq.ideate.client.session.BackendToolWindow
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** Which Structure window Ideate shows: the backend's Lux one or its own tree. */
class StructureLuxTest {
  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/475
   *
   * A backend that lists `Structure` (mode `PROJECTOR_INSTANCING`) serves it as Lux, with its tabs,
   * eye menu and bean labels, so Ideate shows that one, as JetBrains Client does.
   */
  @Test
  fun aListedStructureWindowIsShownAsLux() {
    val windows =
      listOf(
        BackendToolWindow("Gradle", "Gradle", null, "RIGHT"),
        BackendToolWindow("Structure", "Structure", null, "LEFT", split = true),
      )
    assertTrue(structureIsLux(windows))
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/478
   *
   * With `remoteDev.toolwindow.structure.lux.enabled` off the backend's mode is `FALLBACK` and it
   * does not list Structure; Ideate keeps its own tree, as JetBrains Client keeps its frontend one.
   */
  @Test
  fun anUnlistedStructureWindowKeepsTheNativeTree() {
    assertFalse(structureIsLux(listOf(BackendToolWindow("Gradle", "Gradle", null, "RIGHT"))))
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/478
   *
   * With the flag off the backend doesn't list Structure, so its stripe button went missing and the
   * native tree could not be opened; Ideate registers its own, as JetBrains Client does.
   */
  @Test
  fun anUnlistedStructureWindowStillHasItsButton() {
    val buttons = toolWindowButtons(listOf(BackendToolWindow("Gradle", "Gradle", null, "RIGHT")))
    assertEquals(listOf("Structure"), buttons.byPlace[Place.LEFT_BOTTOM]?.map { it.id })
  }
}
