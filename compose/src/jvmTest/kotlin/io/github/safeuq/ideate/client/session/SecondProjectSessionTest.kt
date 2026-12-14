package io.github.safeuq.ideate.client.session

import com.jetbrains.rd.ide.model.ActionRegistrationModel
import com.jetbrains.rd.util.lifetime.LifetimeDefinition
import com.jetbrains.rd.util.reactive.Signal
import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * Row 114: the second project opened from the project widget was blank. Its session joins the open
 * connection and advises the same `registerActions` signal as the first project's session; rd threw
 * "Duplicate handler" for the app-wide keymap's handler and the session never made its models.
 */
class SecondProjectSessionTest {
  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/225
   *
   * Every project session on one connection advises action registrations.
   */
  @Test
  fun everyProjectSessionOnOneConnectionAdvisesActionRegistrations() {
    val registerActions = Signal<List<ActionRegistrationModel>>()
    val calls = mutableListOf<Int>()
    repeat(3) { session ->
      // Throws "Duplicate handler" for the second session without the fix.
      adviseActionRegistrations(registerActions, LifetimeDefinition(), ActionSearch())
      registerActions.advise(LifetimeDefinition()) { calls += session }
    }
    registerActions.fire(emptyList())
    assertEquals(listOf(0, 1, 2), calls)
  }
}
