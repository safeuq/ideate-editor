package io.github.safeuq.ideate.client.session

import com.jetbrains.ide.model.uiautomation.BeneluxView
import com.jetbrains.rd.ide.model.LxEvent
import com.jetbrains.rd.ide.model.LxPanel
import com.jetbrains.rd.ide.model.RdFileEditorCompositeId
import com.jetbrains.rd.ide.model.TopBottomComponentUpdate
import com.jetbrains.rd.ide.model.TopBottomComponentUpdateType
import com.jetbrains.rd.util.lifetime.Lifetime
import com.jetbrains.rd.util.lifetime.LifetimeDefinition

/** What the backend paints over ([top]) or under a file's text: all its notes in one [panel]. */
data class EditorStrip(val top: Boolean, val panel: LuxDialog)

/**
 * The strips of the open editors, as JetBrains Client's `FrontendFileEditorHost` adds and removes
 * them (`EditorComposite.addTopComponent`, `addBottomComponent`): in the order they come, without a
 * border of the client's. The backend sends one painted panel for all notes over a text and changes
 * its height as notes come and go. A strip ends with its composite. On the rd thread.
 */
internal class EditorStrips(
  private val luxPanel: (Int) -> LxPanel?,
  private val log: (String) -> Unit,
  private val changed: () -> Unit,
) {
  private class Shown(
    val componentId: String,
    val strip: EditorStrip,
    val host: LuxPanelHost,
    val lifetime: LifetimeDefinition,
  )

  private val shown = mutableMapOf<RdFileEditorCompositeId, MutableList<Shown>>()

  fun of(compositeId: RdFileEditorCompositeId): List<EditorStrip> =
    shown[compositeId].orEmpty().map { it.strip }

  /** The panel [luxId], for its size and events; null once it is gone. */
  fun host(luxId: Int): LuxPanelHost? =
    shown.values.firstNotNullOfOrNull { strips ->
      strips.firstOrNull { it.strip.panel.id == luxId }?.host
    }

  /** An editor's composite arrived, with nothing over its text yet. */
  fun follow(compositeId: RdFileEditorCompositeId, compositeLifetime: Lifetime) {
    shown[compositeId] = mutableListOf()
    compositeLifetime.onTermination {
      shown.remove(compositeId)
      changed()
    }
  }

  fun update(
    compositeId: RdFileEditorCompositeId,
    compositeLifetime: Lifetime,
    updates: Array<TopBottomComponentUpdate>,
  ) {
    val strips = shown[compositeId] ?: return
    for (update in updates) {
      strips
        .firstOrNull { it.componentId == update.componentId }
        ?.let {
          strips -= it
          it.lifetime.terminate()
        }
      if (update.updateType == TopBottomComponentUpdateType.REMOVE) continue
      val view = update.beControl as? BeneluxView
      val panel = view?.let { luxPanel(it.luxId) }
      if (panel == null) {
        log("Composite $compositeId: no painted panel for ${update.beControl}")
        continue
      }
      val lifetime = compositeLifetime.createNested()
      val host = LuxPanelHost(panel, lifetime, view.luxId, log, showWhenSized = true)
      strips += Shown(update.componentId, EditorStrip(update.isTop, host.surface), host, lifetime)
    }
    changed()
  }

  fun event(luxId: Int, event: LxEvent) {
    host(luxId)?.event(event)
  }
}
