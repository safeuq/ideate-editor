package io.github.safeuq.ideate.client.session

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import io.github.safeuq.ideate.client.connect.StoredText
import io.github.safeuq.ideate.client.ui.Place
import io.github.safeuq.ideate.client.ui.Side
import io.github.safeuq.ideate.client.ui.ToolWindow
import io.github.safeuq.ideate.client.ui.groupsTabs
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/** One window of a named layout, with the fields of IntelliJ's `ToolWindowDescriptor`. */
@Serializable
data class ToolWindowDescriptor(
  val id: String,
  val order: Int = -1,
  val paneId: String? = null,
  val anchor: Anchor = Anchor.LEFT,
  val isAutoHide: Boolean = false,
  val floatingBounds: List<Int>? = null,
  val isMaximized: Boolean = false,
  /** `ToolWindowType`, e.g. FLOATING: kept, but Ideate shows every window docked (D35). */
  val type: String? = null,
  val internalType: String? = null,
  val contentUiType: ContentUiType = ContentUiType.TABBED,
  val isActiveOnStart: Boolean = false,
  val isVisible: Boolean = false,
  val isShowStripeButton: Boolean = true,
  val weight: Float = 0.33f,
  val sideWeight: Float = 0.5f,
  val isSplit: Boolean = false,
) {
  enum class Anchor {
    TOP,
    LEFT,
    BOTTOM,
    RIGHT,
  }

  enum class ContentUiType {
    TABBED,
    COMBO,
  }

  val place: Place
    get() = Place.of(anchor.name, isSplit)
}

/** `ToolWindowLayoutDescriptor`; [v2] is the new UI's, and [unifiedWeights] by side: `left`. */
@Serializable
data class ToolWindowLayoutDescriptor(
  val v2: List<ToolWindowDescriptor> = emptyList(),
  val unifiedWeights: Map<String, Float> = emptyMap(),
)

/** `ToolWindowLayoutStorageManagerState`: the named layouts and the one in use. */
@Serializable
data class ToolWindowLayouts(
  val activeLayoutName: String = ToolWindowDefaultLayoutManager.INITIAL_LAYOUT_NAME,
  val layouts: Map<String, ToolWindowLayoutDescriptor> = emptyMap(),
)

/**
 * IntelliJ's `ToolWindowDefaultLayoutManager`: the named layouts of Window | Layouts. Kept as
 * `tool-window-layouts.json` in Ideate's own data, in the format of IntelliJ's
 * `options/window.layouts.xml`. That file is only read, and only until the first change here
 * (docs/deviations.md, D86).
 */
object ToolWindowDefaultLayoutManager {
  const val INITIAL_LAYOUT_NAME = "Custom"
  const val FACTORY_DEFAULT_LAYOUT_NAME = ""

  /** The registry's `ide.max.tool.window.layout.name.length`. */
  const val MAX_NAME_LENGTH = 50

  /** `DefaultToolWindowLayoutBuilderImpl.addPlatformDefaultsV2`: every window closed. */
  val FACTORY_DEFAULT =
    ToolWindowLayoutDescriptor(
      side(ToolWindowDescriptor.Anchor.LEFT, 0.25f, "Project", "Commit", "Structure") +
        side(
          ToolWindowDescriptor.Anchor.RIGHT,
          0.25f,
          "Notifications",
          "AIAssistant",
          "Database",
          "Gradle",
          "Maven",
        ) +
        side(
          ToolWindowDescriptor.Anchor.BOTTOM,
          0.33f,
          "Version Control",
          "Problems",
          "Problems View",
          "Terminal",
          "Services",
        ),
    )

  private val noState = ToolWindowLayouts(layouts = mapOf(INITIAL_LAYOUT_NAME to FACTORY_DEFAULT))

  private val json = Json { ignoreUnknownKeys = true }

  /** Where the state goes after each change. Set once at startup. */
  @Volatile var storage: StoredText? = null

  var state by mutableStateOf(noState)
    private set

  /**
   * [own] is what [storage] had; without it, or when it can't be read, [intelliJ] is asked for the
   * text in IntelliJ's file. Nothing is written.
   */
  fun loadState(own: String?, intelliJ: () -> String? = { null }) {
    state = parse(own) ?: parse(intelliJ()) ?: noState
  }

  private fun parse(text: String?): ToolWindowLayouts? {
    val read = text?.let {
      runCatching { json.decodeFromString<ToolWindowLayouts>(it) }.getOrNull()
    }
    val layouts = read?.layouts.orEmpty() - FACTORY_DEFAULT_LAYOUT_NAME
    if (read == null || layouts.isEmpty()) return null
    // As `loadState`: the active layout is always one of the list.
    val active = read.activeLayoutName
    return if (active == FACTORY_DEFAULT_LAYOUT_NAME || active in layouts)
      read.copy(layouts = layouts)
    else read.copy(layouts = layouts + (active to FACTORY_DEFAULT))
  }

  /** `getLayoutCopy`. */
  val activeLayout: ToolWindowLayoutDescriptor
    get() = state.layouts[state.activeLayoutName]?.takeIf { it.v2.isNotEmpty() } ?: FACTORY_DEFAULT

  /** `getLayoutNames`, in the order of the menu. */
  val layoutNames: List<String>
    get() = state.layouts.keys.sorted()

  fun activate(name: String) {
    require(name == FACTORY_DEFAULT_LAYOUT_NAME || name in state.layouts) { "No layout $name" }
    change(state.copy(activeLayoutName = name))
  }

  /** `setLayout`: also makes [name] the active one. */
  fun setLayout(name: String, layout: ToolWindowLayoutDescriptor) {
    require(name != FACTORY_DEFAULT_LAYOUT_NAME) { "The factory default can't be changed" }
    change(ToolWindowLayouts(name, state.layouts + (name to layout)))
  }

  fun renameLayout(oldName: String, newName: String) {
    val layout = requireNotNull(state.layouts[oldName]) { "No layout $oldName to rename" }
    change(
      ToolWindowLayouts(
        if (state.activeLayoutName == oldName) newName else state.activeLayoutName,
        state.layouts - oldName + (newName to layout),
      ),
    )
  }

  fun deleteLayout(name: String) {
    require(name != state.activeLayoutName) { "The current layout $name can't be deleted" }
    change(state.copy(layouts = state.layouts - name))
  }

  private fun change(changed: ToolWindowLayouts) {
    state = changed
    storage?.write(json.encodeToString(changed))
  }

  /**
   * What a project never shown before starts with; null for IntelliJ's standard layout, which is
   * what a screen shows without one. [isScreenUsed]: the screen shows another project's windows, so
   * it needs the standard layout too.
   */
  fun layoutForNewProject(isScreenUsed: Boolean = false): SavedLayout? =
    activeLayout
      .takeIf { isScreenUsed || it != FACTORY_DEFAULT }
      ?.let { layout ->
        val saved = layout.v2.toSavedLayout(layout.unifiedWeights)
        // Nothing open in it: Project opens, as `openProjectViewIfNeeded` does.
        if (saved.visible.isEmpty()) saved.copy(visible = setOf(ToolWindow.PROJECT.id)) else saved
      }

  /**
   * The active layout for a project that has [windows] and shows [current], as
   * `ToolWindowManagerImpl.setLayout`: a window the layout doesn't list gets its standard place;
   * when the standard one doesn't list it either, it closes and loses its bar button.
   */
  fun layoutFor(windows: Collection<ToolWindow>, current: SavedLayout?): SavedLayout {
    val layout = activeLayout
    val listed = layout.v2.map { it.id }.toSet()
    val others =
      windows
        .filter { it.id !in listed }
        .map { window ->
          FACTORY_DEFAULT.v2.firstOrNull { it.id == window.id }
            ?: descriptor(window.id, window.place, current)
              .copy(isVisible = false, isShowStripeButton = false)
        }
    return (layout.v2 + others)
      .toSavedLayout(layout.unifiedWeights)
      .copy(moreSide = current?.moreSide)
  }

  /**
   * [layout] as a named one. What Ideate can't show, e.g. a floating window's bounds, stays as the
   * active layout has it.
   */
  fun descriptorOf(layout: SavedLayout): ToolWindowLayoutDescriptor {
    val before = activeLayout.v2.associateBy { it.id }
    return ToolWindowLayoutDescriptor(
      layout.places.map { (id, place) -> descriptor(id, place, layout, before[id]) },
      activeLayout.unifiedWeights + layout.unifiedWeights,
    )
  }

  private fun descriptor(
    id: String,
    place: Place,
    layout: SavedLayout?,
    before: ToolWindowDescriptor? = null,
  ): ToolWindowDescriptor {
    val base = before ?: ToolWindowDescriptor(id)
    val isVisible = layout != null && id in layout.visible
    return base.copy(
      order = layout?.orders?.get(id) ?: base.order,
      anchor = ToolWindowDescriptor.Anchor.valueOf(place.side.name),
      isSplit = place.split,
      isVisible = isVisible,
      isShowStripeButton = id !in layout?.hiddenButtons.orEmpty(),
      weight =
        layout?.windowWeights?.get(id)
          ?: layout?.unifiedWeights?.get(place.side.key)?.takeIf { isVisible }
          ?: base.weight,
      sideWeight = layout?.sideWeights?.get(id) ?: base.sideWeight,
      contentUiType =
        if (layout.groupsTabs(id)) ToolWindowDescriptor.ContentUiType.COMBO
        else ToolWindowDescriptor.ContentUiType.TABBED,
    )
  }

  private fun List<ToolWindowDescriptor>.toSavedLayout(unifiedWeights: Map<String, Float>) =
    SavedLayout(
      visible = filter { it.isVisible }.map { it.id }.toSet(),
      // `setLayout` sizes a side by its open window's own weight; a side with none open has the
      // unified one, else the default.
      unifiedWeights =
        Side.entries.associate { side ->
          side.key to
            (firstOrNull { it.isVisible && it.place.side == side }?.weight
              ?: unifiedWeights[side.key]
              ?: ToolWindowDescriptor("").weight)
        },
      sideWeights = associate { it.id to it.sideWeight },
      places = associate { it.id to it.place },
      windowWeights = associate { it.id to it.weight },
      orders = filter { it.order >= 0 }.associate { it.id to it.order },
      hiddenButtons = filterNot { it.isShowStripeButton }.map { it.id }.toSet(),
      grouped =
        associate { it.id to (it.contentUiType == ToolWindowDescriptor.ContentUiType.COMBO) },
    )

  /** The key in `unified_weights`: `left`. */
  private val Side.key
    get() = name.lowercase()

  private fun side(anchor: ToolWindowDescriptor.Anchor, weight: Float, vararg ids: String) =
    ids.mapIndexed { order, id ->
      ToolWindowDescriptor(
        id,
        order,
        anchor = anchor,
        contentUiType =
          if (null.groupsTabs(id)) ToolWindowDescriptor.ContentUiType.COMBO
          else ToolWindowDescriptor.ContentUiType.TABBED,
        weight = weight,
        isSplit = id == "Structure",
      )
    }
}
