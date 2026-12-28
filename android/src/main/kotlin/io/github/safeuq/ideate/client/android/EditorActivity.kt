package io.github.safeuq.ideate.client.android

import android.app.Activity
import android.app.ActivityOptions
import android.content.Intent
import android.content.pm.ActivityInfo
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.graphics.Color
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.LocalActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.Density
import io.github.safeuq.ideate.client.connect.AndroidWindowPlace
import io.github.safeuq.ideate.client.connect.ConnectController
import io.github.safeuq.ideate.client.connect.EditorApp
import io.github.safeuq.ideate.client.connect.OpenedAs
import io.github.safeuq.ideate.client.connect.WindowBoundsStore
import io.github.safeuq.ideate.client.session.ClientSession
import io.github.safeuq.ideate.client.ui.DarkBars
import io.github.safeuq.ideate.client.ui.FollowDarkBars
import io.github.safeuq.ideate.client.ui.LocalAppHasFocus
import io.github.safeuq.ideate.client.ui.LocalBackHandler
import io.github.safeuq.ideate.client.ui.LocalBackOfPopup
import io.github.safeuq.ideate.client.ui.LocalDialog
import io.github.safeuq.ideate.client.ui.LocalDownloadChooser
import io.github.safeuq.ideate.client.ui.LocalEditorTextInput
import io.github.safeuq.ideate.client.ui.LocalHardwareKeyboard
import io.github.safeuq.ideate.client.ui.LocalIcons
import io.github.safeuq.ideate.client.ui.LocalKeyboardIsNotOutside
import io.github.safeuq.ideate.client.ui.LocalKeyboardOfPopup
import io.github.safeuq.ideate.client.ui.LocalLandscapeRequest
import io.github.safeuq.ideate.client.ui.LocalPictureDecoder
import io.github.safeuq.ideate.client.ui.LocalPopupKeepsKeyboard
import io.github.safeuq.ideate.client.ui.LocalPopupMovesAtOnce
import io.github.safeuq.ideate.client.ui.LocalPopupProperties
import io.github.safeuq.ideate.client.ui.LocalSoftKeyboardOpen
import io.github.safeuq.ideate.client.ui.LocalTitleBarArea
import io.github.safeuq.ideate.client.ui.PaneWeights
import io.github.safeuq.ideate.client.ui.component.LocalResizePointers
import io.github.safeuq.ideate.client.ui.component.ResizePointers
import io.github.safeuq.ideate.client.ui.lux.setLuxScreen
import io.github.safeuq.ideate.client.ui.theme.ClientFonts
import io.github.safeuq.ideate.client.ui.theme.IdeScale
import io.github.safeuq.ideate.client.ui.theme.LocalClientFonts
import io.github.safeuq.ideate.client.ui.theme.SyncThemeWithOs
import io.github.safeuq.ideate.client.ui.theme.ZoomedWindow
import kotlinx.coroutines.delay
import kotlinx.coroutines.withTimeoutOrNull

/**
 * What [MainActivity] and [EditorActivity] share. The controller, and with it the session, belongs
 * to both: [MainActivity] makes it when there is none, and it is closed once the last window that
 * uses it has gone (issue 794).
 */
internal object IdeateProcess {
  var controller: ConnectController? = null

  /** The windows that use [controller]. */
  private val windows = mutableSetOf<Activity>()

  /** A project's window is open. */
  val editorIsOpen
    get() = windows.any { it is EditorActivity && !it.isFinishing }

  fun opened(window: Activity) {
    windows += window
  }

  /** Not when Android takes [window] away for a while, e.g. for a new font size: it comes back. */
  fun destroyed(window: Activity) {
    if (!windows.remove(window) || windows.isNotEmpty() || !window.isFinishing) return
    controller?.close()
    controller = null
  }

  /** The live connections window's question for Termux's permission. */
  var askTermuxPermission: (() -> Unit)? = null
  var fonts: ClientFonts? = null
  var icons: AndroidResources.SvgIcons? = null
  var windowBounds: WindowBoundsStore? = null

  /**
   * The live connections window's intent handler: a join link connects in its controller. Set while
   * a [MainActivity] lives; a second one hands its intent here and closes (issues 364, 452).
   */
  var connections: ((Intent) -> Unit)? = null
  private var started = 0

  /** A dropped connection is retried only while one of the two activities is on screen. */
  fun started(change: Int) {
    started += change
    if (started == 0) controller?.saveAllDocuments()
    controller?.inForeground = started > 0
  }
}

/**
 * The editor window: the IDE screen for the open session. [MainActivity] starts it when a session
 * opens. Under desktop windowing (Android 15+) it is a task of its own, so the connections window
 * and the editor are two windows; on a phone it sits on top of the connect screen in the same task.
 * It finishes when the session ends (Back, a lost connection that isn't retried).
 */
class EditorActivity : ComponentActivity() {
  /**
   * Sent on to [MainActivity] at once; its finishing must not end a session [MainActivity]
   * restores.
   */
  private var redirected = false

  /** Where the window is, to open there again (`docs/plans/window-bounds.md`). */
  private var place: AndroidWindowPlace? = null
  private var shown: ClientSession? = null

  /**
   * The user works in this window or in a menu, popup or dialog of it: each of those is an Android
   * window of its own that takes the focus from the activity's. For the backend that isn't leaving
   * the IDE, which closes the popups (issue 891).
   */
  internal var isTopResumed by mutableStateOf(false)
    private set

  private val settled = Runnable {
    val state = shown?.state?.value
    place?.settled(desktopWindow(), state?.project?.projectId, state?.project?.shownProject)
  }

  override fun onCreate(savedInstanceState: Bundle?) {
    edgeToEdge(DarkBars.ofEditorWindow())
    super.onCreate(savedInstanceState)
    reportLuxScreen()
    window.isNavigationBarContrastEnforced = false
    val controller = IdeateProcess.controller
    val fonts = IdeateProcess.fonts
    // Recreated by the system after the process ended: the session is gone with it.
    if (controller == null || fonts == null || controller.session == null) {
      redirected = true
      startActivity(Intent(this, MainActivity::class.java))
      finish()
      return
    }
    IdeateProcess.opened(this)
    place = IdeateProcess.windowBounds?.let { AndroidWindowPlace(it, controller.openedAs()) }
    // A move without a resize is no configuration change, but the window is laid out again.
    val view = window.decorView
    view.viewTreeObserver.addOnGlobalLayoutListener {
      view.removeCallbacks(settled)
      view.postDelayed(settled, PaneWeights.SAVE_DELAY_MS)
    }
    setContent {
      val session = controller.session
      SideEffect { if (session != null) shown = session }
      LaunchedEffect(session == null) {
        if (session != null) return@LaunchedEffect
        // The connect screen says why the session ended (deviation D15, docs/deviations.md).
        // Not in one task with it: there it is below and comes back by itself.
        if (IdeateProcess.connections == null && isTaskRoot)
          startActivity(Intent(this@EditorActivity, MainActivity::class.java))
        finish()
      }
      if (session != null)
        IdeateWindow(fonts, checkNotNull(IdeateProcess.icons), DarkBars::ofEditorWindow) {
          CompositionLocalProvider(LocalAppHasFocus provides { isTopResumed }) {
            EditorApp(controller, session, fonts, Modifier.windowInsetsPadding(appInsets()))
          }
        }
    }
  }

  override fun onTopResumedActivityChanged(isTopResumedActivity: Boolean) {
    super.onTopResumedActivityChanged(isTopResumedActivity)
    isTopResumed = isTopResumedActivity
  }

  override fun onStart() {
    super.onStart()
    IdeateProcess.started(1)
  }

  // Android may end the process while the app is away; the screen is kept for the next start.
  override fun onStop() {
    settled.run()
    IdeateProcess.controller?.saveScreen()
    IdeateProcess.started(-1)
    super.onStop()
  }

  // The window was closed (its X under desktop windowing, or swiped away): leave the session, as
  // closing the desktop app's editor window does.
  override fun onDestroy() {
    val controller = IdeateProcess.controller
    if (isFinishing && !redirected && controller?.session != null) controller.leave()
    IdeateProcess.destroyed(this)
    super.onDestroy()
  }

  companion object {
    private const val CAPTION_BAR_WAIT_MS = 500L

    /**
     * Opens the editor from [from]: in a window of its own when [from] is in a window, and on
     * Android's desktop where that window was left.
     */
    suspend fun start(from: Activity, opened: OpenedAs) {
      val intent = Intent(from, EditorActivity::class.java)
      if (from.isInMultiWindowMode)
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_MULTIPLE_TASK)
      // Right after its own start [from]'s window has no caption bar yet.
      if (from.isInMultiWindowMode)
        withTimeoutOrNull(CAPTION_BAR_WAIT_MS) { while (from.desktopWindow() == null) delay(20) }
      val bounds =
        IdeateProcess.windowBounds?.let {
          AndroidWindowPlace.launchBounds(it, opened, from.desktopWindow())
        }
      // Deviation D56 (docs/deviations.md): the system takes the size, and often another place.
      val options = bounds?.let { ActivityOptions.makeBasic().setLaunchBounds(it.toRect()) }
      from.startActivity(intent, options?.toBundle())
    }
  }
}

/**
 * The app's own backgrounds run behind the status and navigation bars on every Android version
 * (Android 15+ does that anyway), with bar icons that suit the colour behind them ([bars]); the
 * content keeps clear of the bars (appInsets). Also lays out into a camera cutout on the short
 * edges, so a phone held sideways has no black strip. Call before `super.onCreate`, and again when
 * the theme changes [bars].
 */
internal fun ComponentActivity.edgeToEdge(bars: DarkBars) =
  enableEdgeToEdge(
    statusBarStyle = SystemBarStyle.auto(Color.TRANSPARENT, Color.TRANSPARENT) { bars.top },
    navigationBarStyle = SystemBarStyle.auto(Color.TRANSPARENT, Color.TRANSPARENT) { bars.bottom },
  )

/**
 * The screen for the backend's panels ([setLuxScreen]): in each activity's `onCreate`, since a new
 * font size starts the activities over (`fontScale` isn't in the manifest's configChanges).
 */
internal fun ComponentActivity.reportLuxScreen() =
  setLuxScreen(
    Density(this),
    resources.configuration.screenWidthDp,
    resources.configuration.screenHeightDp,
  )

/** What every Ideate window's content gets from Android. */
@Composable
internal fun IdeateWindow(
  fonts: ClientFonts,
  icons: AndroidResources.SvgIcons,
  bars: () -> DarkBars,
  content: @Composable () -> Unit,
) {
  SyncThemeWithOs()
  val activity = LocalActivity.current as? ComponentActivity
  FollowDarkBars(bars) { now ->
    activity?.edgeToEdge(now)
    activity?.transparentCaptionBar(now.top)
  }
  val zoom = IdeScale.factor
  val view = LocalView.current
  val popupKeyboard = remember(activity) { activity?.let(::PopupKeyboard) }
  ZoomedWindow {
    CompositionLocalProvider(
      LocalClientFonts provides fonts,
      LocalIcons provides remember(icons, zoom) { icons.zoomed(zoom) },
      LocalPictureDecoder provides AndroidPictureDecoder,
      LocalDownloadChooser provides
        { names, onChoose, onCancel ->
          DownloadDocumentChooser(names, onChoose, onCancel)
        },
      LocalEditorTextInput provides ::editorTextInput,
      LocalSoftKeyboardOpen provides remember(view) { { view.isSoftKeyboardOpen() } },
      LocalHardwareKeyboard provides LocalConfiguration.current.hasHardwareKeyboard(),
      LocalKeyboardIsNotOutside provides { KeyboardIsNotOutside() },
      LocalPopupKeepsKeyboard provides { PopupKeepsKeyboard() },
      LocalPopupMovesAtOnce provides { PopupMovesAtOnce() },
      LocalKeyboardOfPopup provides { popupKeyboard?.Follow() },
      LocalBackOfPopup provides { onBack -> BackOfPopup(onBack) },
      LocalPopupProperties provides ::withBackGesture,
      LocalBackHandler provides { enabled, onBack -> BackHandler(enabled, onBack) },
      LocalDialog provides
        { onDismiss, properties, docks, content ->
          KeyboardAwareDialog(onDismiss, properties, docks, content)
        },
      LocalLandscapeRequest provides { needed -> LandscapeRequest(needed) },
      LocalTitleBarArea provides rememberCaptionBar(),
      // A mouse over a split's border (component/SplitPane.kt).
      LocalResizePointers provides
        ResizePointers(
          sideBySide = PointerIcon(android.view.PointerIcon.TYPE_HORIZONTAL_DOUBLE_ARROW),
          stacked = PointerIcon(android.view.PointerIcon.TYPE_VERTICAL_DOUBLE_ARROW),
        ),
    ) {
      Box(Modifier.backKeyToActivity(), propagateMinConstraints = true) { content() }
    }
  }
}

/**
 * The Back key goes to the activity's back handlers. Compose uses it to leave a focused text field
 * (`getFocusDirection`): the user then pressed Back once more for nothing visible. An Escape no
 * view took ends here for the same reason: the editor keeps the focus, as in IntelliJ.
 */
@Composable
internal fun Modifier.backKeyToActivity(): Modifier {
  val activity = LocalActivity.current ?: return this
  val view = LocalView.current
  // As `Activity.dispatchKeyEvent` does for a key no view took.
  return onKeyEvent {
    it.key == Key.Escape ||
      it.key == Key.Back && it.nativeKeyEvent.dispatch(activity, view.keyDispatcherState, activity)
  }
}

/**
 * [LocalLandscapeRequest] on Android: the first request saves the activity's orientation and asks
 * for landscape (either way round, by the sensor); when the last one leaves, the saved orientation
 * comes back. Example: portrait phone, "Trust and Open Project" opens → landscape; the dialog
 * closes → portrait again. Nothing happens on a device without landscape, in a split screen
 * (Android ignores the request there), or when the screen is already sideways.
 */
@Composable
private fun LandscapeRequest(needed: Boolean) {
  val activity = LocalActivity.current ?: return
  DisposableEffect(activity, needed) {
    if (!needed || !activity.canTurnSideways()) return@DisposableEffect onDispose {}
    if (landscapeRequests++ == 0) {
      orientationBeforeLandscape = activity.requestedOrientation
      activity.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
    }
    onDispose {
      if (--landscapeRequests == 0) activity.requestedOrientation = orientationBeforeLandscape
    }
  }
}

private fun Activity.canTurnSideways(): Boolean =
  landscapeRequests > 0 ||
    (packageManager.hasSystemFeature(PackageManager.FEATURE_SCREEN_LANDSCAPE) &&
      !isInMultiWindowMode &&
      resources.configuration.orientation == Configuration.ORIENTATION_PORTRAIT)

// ponytail: one count for the app; only the editor window shows backend dialogs.
private var landscapeRequests = 0
private var orientationBeforeLandscape = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
