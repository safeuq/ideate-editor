package io.github.safeuq.ideate.client.session

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.jetbrains.codeWithMe.model.RemoteControlEditorColorScheme
import com.jetbrains.codeWithMe.model.RemoteControlKeymap
import com.jetbrains.codeWithMe.model.RemoteControlSession
import com.jetbrains.codeWithMe.model.RemoteControlUiTheme
import com.jetbrains.codeWithMe.model.RemoteGraphicsConfigurationModel
import com.jetbrains.codeWithMe.model.RemoteGraphicsDeviceModel
import com.jetbrains.codeWithMe.model.codeWithMeUnattendedHostControlModel
import com.jetbrains.rd.framework.IProtocol
import com.jetbrains.rd.ide.model.LxAbstractComponent
import com.jetbrains.rd.ide.model.LxAffineTransform
import com.jetbrains.rd.ide.model.LxCacheableImage
import com.jetbrains.rd.ide.model.LxDialog
import com.jetbrains.rd.ide.model.LxDrawImageCommand
import com.jetbrains.rd.ide.model.LxDrawOperation
import com.jetbrains.rd.ide.model.LxEvent
import com.jetbrains.rd.ide.model.LxFrame
import com.jetbrains.rd.ide.model.LxPoint
import com.jetbrains.rd.ide.model.LxRect
import com.jetbrains.rd.ide.model.LxSize
import com.jetbrains.rd.ide.model.LxWindow
import com.jetbrains.rd.ide.model.LxWindowEvent
import com.jetbrains.rd.ide.model.LxWindowEventType
import com.jetbrains.rd.ide.model.luxModel
import com.jetbrains.rd.util.lifetime.Lifetime
import com.jetbrains.rd.util.reactive.viewNotNull
import io.github.safeuq.ideate.client.ui.keymap.Keymap
import io.github.safeuq.ideate.client.ui.keymap.KeymapManager
import io.github.safeuq.ideate.client.ui.lux.LuxDiffBase
import io.github.safeuq.ideate.client.ui.lux.LuxImages
import io.github.safeuq.ideate.client.ui.lux.addLuxScreenListener
import io.github.safeuq.ideate.client.ui.lux.luxScreenScale
import io.github.safeuq.ideate.client.ui.lux.luxScreenSize
import io.github.safeuq.ideate.client.ui.theme.LafManager
import io.github.safeuq.ideate.client.ui.theme.UiTheme
import java.util.concurrent.ConcurrentLinkedQueue

/**
 * A backend dialog shown over Lux (docs/lux-protocol.md): the backend lays it out and paints it as
 * draw operations; the UI replays [batches] in order onto the dialog's canvas and sends input back
 * through [ClientSession.luxEvent]. [width] × [height] are backend pixels, which Ideate shows as dp
 * (the graphics device it reports has scale 1).
 *
 * Example: Rename on `smoke.iml`, `LuxDialog(id = 2, modal = true, popup = false, undecorated =
 * false, title = "Rename", width = 358, height = 254)`.
 */
class LuxDialog(
  val id: Int,
  val modal: Boolean,
  /**
   * A popup window (`LxWindow`, e.g. New ▸ File's name popup): no title row. It closes when its
   * window loses the focus, not on a click outside (docs/lux-protocol.md, 2026-11-21).
   */
  val popup: Boolean,
  /**
   * The backend paints the title itself, as IntelliJ's alerts (`Messages`, e.g. Delete's "Delete
   * directory …?") do: no title row.
   */
  val undecorated: Boolean,
  title: String,
  width: Int,
  height: Int,
) {
  var title by mutableStateOf(title)
  var width by mutableIntStateOf(width)
  var height by mutableIntStateOf(height)
  /**
   * Where the backend put the window on the screen it was told about, e.g. (282, 242) for Rename
   * and (290, 467) for its Scope list, just under the combo. Mouse events carry it added to their
   * point (`xAbs`, `yAbs`), and a popup goes at its offset from its dialog.
   */
  var x by mutableIntStateOf(0)
  var y by mutableIntStateOf(0)
  /**
   * Where the caret of the text field with the focus is, in the panel (`LxPanel.inputLocation`,
   * e.g. `LxRect(12, 40, 1, 18)`); null when the focus isn't on text.
   */
  var caret by mutableStateOf<LxRect?>(null)
  val acceptsText: Boolean
    get() = caret != null

  /**
   * The backend's `LxWindow.focusableWindowState`, e.g. true for a tooltip and for the Git branches
   * list. A popup's window takes the focus only when this is true, as JetBrains Client's
   * `LuxFrontendWindowAdapter` does with `setFocusableWindowState`; a window that is not focusable
   * never blocks the mouse for what is under it.
   */
  var focusableWindowState by mutableStateOf(false)
  /**
   * Controls the client draws itself inside the panel (`LxPanel.localComponents`), e.g. the Run
   * window's console at `LxRect(0, 28, 900, 272)`; see [LuxPanelHost].
   */
  var locals by mutableStateOf(emptyList<PanelLocal>())
  /** `LxPanel.focusableOnFrontend`: false for a panel that a press leaves without the focus. */
  var focusable by mutableStateOf(true)
  /** Bumped when [batches] gets more; the UI drains the queue then. */
  var version by mutableIntStateOf(0)
  internal val batches = ConcurrentLinkedQueue<List<LxDrawOperation>>()

  /** Outlives the painter: turning a phone makes a new one, and the backend sends only changes. */
  val diffBase = LuxDiffBase()

  /** The next batch to paint, oldest first; null when all are painted. */
  fun nextBatch(): List<LxDrawOperation>? = batches.poll()
}

/**
 * The backend's dialogs over Lux. JetBrains Client's part (`LuxClientService`, `LuxFrontendDialog`)
 * for what Ideate shows: modal and non-modal `LxDialog`s. Popups and the backend's own frames
 * (`LxFrame` with `isMainWindow`) aren't shown.
 *
 * Touched on the rd scheduler thread.
 */
internal class LuxDialogs(
  private val lifetime: Lifetime,
  private val protocol: IProtocol,
  private val log: (String) -> Unit,
  /** Runs an action on the protocol's thread. */
  private val onRd: (() -> Unit) -> Unit,
  /** A URL the backend wants opened on this device (`RemoteControlSession.openUrl`). */
  private val openUrl: (String) -> Unit,
  /** The theme's editor scheme for the backend; null until its schemes are here. */
  private val editorScheme: (UiTheme) -> RemoteControlEditorColorScheme? = { null },
  private val publish: (List<LuxDialog>) -> Unit,
) {
  /** The image cache the painters share; `LuxModel.cleanImagesFromCache` empties parts of it. */
  val images = LuxImages()
  private val components = mutableMapOf<Int, LxAbstractComponent>()
  private val dialogs = linkedMapOf<Int, LuxDialog>()

  /**
   * `RemoteControlSession.setHostTheme` with a `RemoteControlUiTheme`: the theme's id, name and raw
   * theme.json, which the backend's `UnattendedHostRemoteControlHandler` loads and switches to, and
   * its editor scheme: the backend paints the edges of the editors in its panels with it (issue
   * 656). No UI font.
   */
  private fun sendHostTheme(session: RemoteControlSession, theme: UiTheme) {
    log("Host theme: ${theme.id}")
    sentScheme = editorScheme(theme)
    session.setHostTheme.fire(
      RemoteControlUiTheme(theme.id, theme.themeJson(), sentScheme, theme.name, null, null),
    )
  }

  private var sentScheme: RemoteControlEditorColorScheme? = null

  /**
   * `RemoteControlSession.setHostEditorColorScheme`, as `UnattendedHostSession` does on
   * `EditorColorsManager.TOPIC`: the backend sends the schemes after the first theme went out. Only
   * a changed one, since the backend answers with a scheme of its own ("_@client_Islands Light").
   */
  fun editorSchemesChanged() {
    val session = protocol.codeWithMeUnattendedHostControlModel.session.value ?: return
    val scheme = editorScheme(LafManager.currentTheme) ?: return
    if (scheme == sentScheme) return
    sentScheme = scheme
    log("Host editor scheme: ${scheme.baseName}")
    session.setHostEditorColorScheme.fire(scheme)
  }

  /**
   * `RemoteControlSession.setHostKeymap`, as JetBrains Client's `UnattendedHostSession`
   * (`updateHostKeymap`): the backend uses its own keymap of that name, or else loads the XML.
   */
  private fun sendHostKeymap(session: RemoteControlSession, keymap: Keymap) {
    log("Host keymap: ${keymap.name}")
    session.setHostKeymap.fire(toModel(keymap))
  }

  fun bind() {
    // Lux binds windows only for a client that reported its screens
    // (RemoteGraphicsEnvironment.handleNewSession sets LuxHostConnection.attached).
    protocol.codeWithMeUnattendedHostControlModel.session.viewNotNull(lifetime) {
      sessionLifetime,
      session ->
      session.graphicsDevices.set(
        listOf(RemoteGraphicsDeviceModel(DEVICE, listOf(CONFIGURATION), 0)),
      )
      // As JetBrains Client's UnattendedHostSession: the theme on connect and on every
      // LafManagerListener.lookAndFeelChanged, so the backend repaints its Lux panels in it.
      sendHostTheme(session, LafManager.currentTheme)
      sessionLifetime.onTermination(
        LafManager.addListener { theme -> onRd { sendHostTheme(session, theme) } },
      )
      // A new font size on Android: the screen again, then for each component (below).
      sessionLifetime.onTermination(
        addLuxScreenListener {
          onRd {
            log("Lux screen: ${luxScreenSize.width} × ${luxScreenSize.height} at $luxScreenScale")
            session.graphicsDevices.set(
              listOf(RemoteGraphicsDeviceModel(DEVICE, listOf(CONFIGURATION), 0)),
            )
          }
        },
      )
      session.openUrl.advise(sessionLifetime) { openUrl(it.url) }
      // The keymap too, on connect and on every KeymapManagerListener event.
      sendHostKeymap(session, KeymapManager.activeKeymap)
      sessionLifetime.onTermination(
        KeymapManager.addListener { keymap -> onRd { sendHostKeymap(session, keymap) } },
      )
    }
    val lux = protocol.luxModel
    lux.cleanImagesFromCache.advise(lifetime) { ids -> images.remove(ids) }
    lux.components.view(lifetime) { componentLifetime, id, component ->
      componentLifetime.onTermination(
        addLuxScreenListener {
          onRd {
            if (component.isBound && component.graphicsConfiguration.valueOrNull != null)
              component.graphicsConfiguration.set(CONFIGURATION)
          }
        },
      )
      // The backend sends an icon's pixels once, in the first frame that draws it, then refers to
      // it by id. That frame may belong to a component Ideate doesn't draw (the backend's main
      // window with its toolbar), so keep the pixels of every component's frames, or a later
      // panel's icons (the Run toolbar) are "unknown cached images".
      // ponytail: the pixels of a frame that Ideate draws too are decoded twice.
      component.graphics.drawOperations.advise(componentLifetime) { operations ->
        for (operation in operations) {
          val image = (operation.command as? LxDrawImageCommand)?.image as? LxCacheableImage
          if (image != null) images.store(image.id, image.content)
        }
      }
      // Dialogs, and popups (an LxWindow that isn't a frame); not the backend's frames.
      if (component !is LxWindow || (component is LxFrame && component !is LxDialog)) return@view
      components[id] = component
      val frame = component as? LxDialog
      val dialog =
        LuxDialog(
          id,
          frame?.modality == true,
          frame == null,
          frame?.undecorated == true,
          frame?.title?.valueOrNull.orEmpty(),
          0,
          0,
        )
      frame?.title?.advise(componentLifetime) { dialog.title = it }
      component.inputLocation.advise(componentLifetime) { dialog.caret = it }
      component.focusableWindowState.advise(componentLifetime) { focusable ->
        dialog.focusableWindowState = focusable
      }
      component.position.advise(componentLifetime) { position ->
        dialog.x = position.x.toInt()
        dialog.y = position.y.toInt()
      }
      // The screen first: DialogWrapper caps a window's minimum size at its screen
      // (DialogWrapperPeerImpl.MyDialog.validate), and AWT's Window.setSize won't go below that
      // minimum.
      if (component.graphicsConfiguration.valueOrNull == null)
        component.graphicsConfiguration.set(CONFIGURATION)
      if (component.position.valueOrNull == null) component.position.set(LxPoint(0.0, 0.0))
      // Like LuxFrontendPanelAdapter: every preferred size packs the window again, also after it
      // shows, is fitted to the screen and written back as its size. The backend's own window size
      // is not taken: for the decompiler's licence dialog its DialogWrapper kept 555 × 158 ("has
      // changed after showing … resetting it back") while the content needed 555 × 389, which cut
      // the buttons off. It is drawn no smaller than its minimum, as the backend window can't be.
      // Example: "Trust and Open Project" asks for 637 × 201 with a minimum of 637 × 201; once the
      // backend caps the minimum at the 393 dp phone, it is 393 × 201.
      fun fit() {
        val preferred = component.preferredSize.valueOrNull ?: return
        val fitted = fitToScreen(preferred)
        val minimum = component.minimumSize.valueOrNull
        dialog.width = maxOf(fitted.width, minimum?.width ?: 0)
        dialog.height = maxOf(fitted.height, minimum?.height ?: 0)
        if (component.size.valueOrNull != fitted) component.size.set(fitted)
      }
      component.preferredSize.advise(componentLifetime) { fit() }
      component.minimumSize.advise(componentLifetime) { fit() }
      component.graphics.drawOperations.advise(componentLifetime) { operations ->
        dialog.batches += operations
        dialog.version++
      }
      component.visible.advise(componentLifetime) { visible ->
        if (visible && dialogs.put(id, dialog) == null) {
          log(
            "Backend ${if (dialog.popup) "popup" else "dialog '${dialog.title}'"} (${dialog.width} × ${dialog.height})",
          )
          publish(dialogs.values.toList())
          // Without focus the backend's dialog ignores keys and draws no caret (recorded). A popup
          // leaves the focus with its dialog, as an OS does for a combo's list: the combo keeps it.
          // A focusable popup with no dialog open has a window of its own, which gets the focus as
          // an AWT window does on show (JetBrains Client reports it).
          if (!dialog.popup || (dialog.focusableWindowState && dialogs.values.none { !it.popup })) {
            send(id, LxWindowEvent(LxWindowEventType.Activated, null))
            send(id, LxWindowEvent(LxWindowEventType.GainedFocus, null))
          }
        } else if (!visible && dialogs.remove(id) != null) publish(dialogs.values.toList())
      }
      componentLifetime.onTermination {
        components.remove(id)
        if (dialogs.remove(id) != null) {
          log("Backend dialog '${dialog.title}' closed")
          publish(dialogs.values.toList())
        }
      }
    }
  }

  /** [event] to dialog [id]'s backend window; dropped when it closed meanwhile. */
  fun send(id: Int, event: LxEvent) {
    components[id]?.events?.fire(event)
  }

  internal companion object {
    /**
     * One screen of [luxScreenSize] at [luxScreenScale]; a backend pixel (component bounds, events)
     * is [luxFactor] dp. Its size bounds how big the backend makes a dialog; Ideate centres its
     * dialogs itself.
     */
    internal val CONFIGURATION: RemoteGraphicsConfigurationModel
      get() {
        val scale = luxScreenScale.toDouble()
        val transform = LxAffineTransform(doubleArrayOf(scale, 0.0, 0.0, scale, 0.0, 0.0))
        return RemoteGraphicsConfigurationModel(
          "ideate",
          LxRect(0, 0, luxScreenSize.width, luxScreenSize.height),
          transform,
          transform,
        )
      }

    /**
     * [preferred] cropped to the screen, as LuxFrontendPanelAdapter packs a Lux window and then
     * calls `ScreenUtil.fitToScreen` before writing its size back; the backend then lays the window
     * out at that size. Example on a 411 × 842 dp phone: "Trust and Open Project" asks for 637 ×
     * 201 and gets 411 × 201.
     */
    internal fun fitToScreen(preferred: LxSize): LxSize =
      LxSize(
        preferred.width.coerceAtMost(luxScreenSize.width),
        preferred.height.coerceAtMost(luxScreenSize.height),
      )

    private const val DEVICE = "ideate"
  }
}

/**
 * `UnattendedHostSession.convertKeymapToModel`: the keymap's name, its XML (empty for `$default`)
 * and its parent, converted the same way, so the whole chain goes along.
 */
internal fun toModel(keymap: Keymap): RemoteControlKeymap {
  val parent = KeymapManager.parentOf(keymap)
  return RemoteControlKeymap(
    keymap.name,
    keymap.xmlText(),
    keymap.parentName,
    parent?.let(::toModel),
  )
}
