package io.github.safeuq.ideate.client.session

import com.jetbrains.rd.ide.model.ActionModelWithId
import com.jetbrains.rd.ide.model.ActionRegistrationModel
import com.jetbrains.rd.ide.model.ActionRegistrationUpdate
import java.lang.ref.WeakReference

/**
 * Tells the backend which of its made-up action ids Ideate uses, as JetBrains Client's
 * `FrontendRegistrar` (intellij.rd.client, com.jetbrains.rdclient.actions.cwm).
 *
 * An action the backend has no fixed id for gets a dynamic one, e.g. `d@:252:DefaultActionGroup:…`.
 * The backend forgets it 30 s later (`DynamicActionsIdHolder`) unless the client confirms it with
 * `syncRegisteredActions`; a button or menu with that id then does nothing. Once confirmed, the
 * backend keeps the action until the client gives the id back.
 *
 * JetBrains Client holds its action objects weakly and gives an id back when its object is
 * collected. Ideate makes no such objects, but its buttons, menu rows and the backend's controls
 * all hold the very string that came in the model, so that string is what is watched here.
 *
 * One for a connection: several projects can hold the same id. Touched only on the rd thread.
 */
internal class FrontendRegistrar {
  /** By id, every string with it that came from the backend: an answer brings a new one. */
  private val dynamicActions = mutableMapOf<String, MutableList<WeakReference<String>>>()
  private val confirmed = mutableSetOf<String>()

  /** [actions] as they came from the backend. */
  fun registerActions(actions: List<ActionRegistrationModel>) {
    for (action in actions) {
      val id = (action as? ActionModelWithId)?.actionId ?: continue
      // The key is a copy: as the key itself, the watched string would never be collected.
      if (id.startsWith(DYNAMIC_PREFIX))
        dynamicActions.getOrPut(String(id.toCharArray())) { mutableListOf() } += WeakReference(id)
    }
  }

  /** What changed since the last call: ids now in use, and ids nothing holds any more. */
  fun drainDynamicActionUpdates(): ActionRegistrationUpdate? {
    dynamicActions.values.forEach { strings -> strings.removeAll { it.get() == null } }
    dynamicActions.values.removeAll { it.isEmpty() }
    val added = dynamicActions.keys - confirmed
    val removed = confirmed - dynamicActions.keys
    if (added.isEmpty() && removed.isEmpty()) return null
    confirmed += added
    confirmed -= removed
    return ActionRegistrationUpdate(added.toList(), removed.toList())
  }

  companion object {
    /** `ActionProvider.isDynamicId` (intellij.rd.platform). */
    private const val DYNAMIC_PREFIX = "d@:"

    /** `FrontendActionsRegistrationHost.bindModel` sends the updates this often. */
    const val UPDATE_MILLIS = 10_000L
  }
}
