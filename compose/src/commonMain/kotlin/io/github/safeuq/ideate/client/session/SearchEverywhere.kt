package io.github.safeuq.ideate.client.session

import com.jetbrains.rd.framework.RdId
import com.jetbrains.rd.ide.model.DualColor
import com.jetbrains.rd.ide.model.RgbaColor
import io.github.safeuq.ideate.client.IdeateBundle
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.add
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.int
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonObject

/**
 * Search Everywhere's tabs, with the backend providers each one asks (`SeProviderIdUtils`):
 * `SeClassesTabFactory`, `SeActionsTabFactory`, `SeTextTabFactory` and so on. The All tab
 * (`SeAllTabFactory`) asks [WILDCARD_ID], which [SortedProviderIds.allTab] resolves.
 */
enum class SearchTab(val providerIds: List<String>) {
  ALL(listOf(WILDCARD_ID)),
  CLASSES(listOf("ClassSearchEverywhereContributor")),
  FILES(listOf("FileSearchEverywhereContributor")),
  SYMBOLS(listOf("SymbolSearchEverywhereContributor")),
  ACTIONS(listOf("ActionSearchEverywhereContributor")),
  TEXT(listOf(TEXT_ID));

  /** The tab's name, as `SeTab.name` shows it. */
  val title: String
    get() =
      when (this) {
        ALL -> IdeateBundle.message("search.everywhere.tab.all")
        CLASSES -> IdeateBundle.message("search.everywhere.tab.classes")
        FILES -> IdeateBundle.message("search.everywhere.tab.files")
        SYMBOLS -> IdeateBundle.message("search.everywhere.tab.symbols")
        ACTIONS -> IdeateBundle.message("search.everywhere.tab.actions")
        TEXT -> IdeateBundle.message("search.everywhere.tab.text")
      }

  /** `SeProviderId.isWildcard` on any of the tab's ids, as `SeTabDelegate` decides it. */
  val isAllTab
    get() = WILDCARD_ID in providerIds

  /**
   * The tab's `SeFilterState` as JSON. The Text tab sends `SeTextFilter(null, null, matchCase,
   * words, regex).toState()` with [options]: `TextSearchContributor` reads its filter with
   * `SeTextFilter.from`, which gives null for `SeFilterState.Empty`. Example: `{"type":
   * "…SeFilterState.Data", "map": {"TEXT_FILTER": ["true"], "MATCH_CASE": ["false"], …}}`.
   */
  fun filter(
    options: TextOptions = TextOptions(),
    target: TargetFilter? = null,
    everywhere: Boolean = false,
    /**
     * The All tab's unticked providers ([withTopHit] applied), e.g. `["TextSearchContributor"]`.
     */
    disabledProviders: List<String> = emptyList(),
  ): JsonObject =
    if (this == TEXT)
      buildJsonObject {
        put("type", "$SEARCH_PACKAGE.SeFilterState.Data")
        putJsonObject("map") {
          put("TEXT_FILTER", buildJsonArray { add("true") })
          put("MATCH_CASE", buildJsonArray { add(options.matchCase.toString()) })
          put("WORDS", buildJsonArray { add(options.words.toString()) })
          put("REGEX", buildJsonArray { add(options.regex.toString()) })
          options.scopeId?.let { put("SELECTED_SCOPE_ID", buildJsonArray { add(it) }) }
          options.fileMask?.let { put("SELECTED_TYPE", buildJsonArray { add(it) }) }
        }
      }
    // SeAllFilterEditor's SeEverywhereFilterImpl(isAllTab = true, isEverywhere,
    // disabled).toState().
    else if (isAllTab)
      buildJsonObject {
        put("type", "$SEARCH_PACKAGE.SeFilterState.Data")
        putJsonObject("map") {
          put("ALL_TAB", buildJsonArray { add("true") })
          put("IS_EVERYWHERE", buildJsonArray { add(everywhere.toString()) })
          // The key's name is the client's; it holds the disabled ids.
          put("ENABLED_PROVIDER_IDS", buildJsonArray { disabledProviders.forEach(::add) })
        }
      }
    // SeTargetsFilter.toState() of SeTargetsFilterEditor (Files, Classes, Symbols).
    else if (target != null)
      buildJsonObject {
        put("type", "$SEARCH_PACKAGE.SeFilterState.Data")
        putJsonObject("map") {
          target.scopeId?.let { put("SELECTED_SCOPE_ID", buildJsonArray { add(it) }) }
          put("IS_AUTO_TOGGLE_POSSIBLE", buildJsonArray { add(target.autoToggle.toString()) })
          put("HIDDEN_TYPES.default", buildJsonArray { target.hiddenTypes.forEach(::add) })
        }
      }
    else buildJsonObject { put("type", "$SEARCH_PACKAGE.SeFilterState.Empty") }

  companion object {
    /** The tabs with `SeTargetsFilterEditor`: a scope chooser and a type filter. */
    val TARGET_TABS = setOf(FILES, CLASSES, SYMBOLS)
  }
}

/**
 * The tab a keymap action opens Search Everywhere on, or null for another action: the client's own
 * `SearchEverywhereAction`, `GotoActionAction`, `TextSearchAction` and the Go to actions, which the
 * backend doesn't register.
 */
internal fun searchTabOf(actionId: String): SearchTab? =
  when (actionId) {
    "SearchEverywhere" -> SearchTab.ALL
    "GotoClass" -> SearchTab.CLASSES
    "GotoFile" -> SearchTab.FILES
    "GotoSymbol" -> SearchTab.SYMBOLS
    "GotoAction" -> SearchTab.ACTIONS
    "TextSearchAction" -> SearchTab.TEXT
    else -> null
  }

/**
 * `SeTargetsFilter` of a Files, Classes or Symbols tab: the chosen scope, `isAutoTogglePossible`,
 * and the type names unticked in the type filter (`HIDDEN_TYPES.default`), e.g. `["Java"]`.
 */
data class TargetFilter(
  val scopeId: String?,
  val autoToggle: Boolean,
  val hiddenTypes: List<String>,
)

/**
 * `SeTypeVisibilityStatePresentation`, one row of the type filter, e.g. `{"name": "Java", "iconId":
 * {…}, "isEnabled": true}`.
 */
data class TypeState(val name: String, val iconPath: String?, val enabled: Boolean) {
  companion object {
    fun from(json: JsonElement?): List<TypeState>? =
      (json as? JsonArray)?.mapNotNull { element ->
        val data = element as? JsonObject ?: return@mapNotNull null
        TypeState(
          data.text("name") ?: return@mapNotNull null,
          iconPath(data["iconId"]),
          data["isEnabled"]?.jsonPrimitive?.content != "false",
        )
      }
  }
}

/**
 * The Text tab's search-field toggles, `SeTextFilterEditor.getSearchFieldActions`:
 * `CaseSensitiveAction`, `WordAction`, `RegexpAction`. JetBrains Client keeps them in the project's
 * `FindManager.findInProjectModel` (`SeTextTab.getTextSearchOptions`), so they stay set between
 * popup openings; Ideate keeps them in [SearchEverywhere] for the project's session.
 */
data class TextOptions(
  val matchCase: Boolean = false,
  val words: Boolean = false,
  val regex: Boolean = false,
  /**
   * The header's scope (`SeTextFilter.selectedScopeId`), e.g. `"18508f60-…_Open Files"`; null until
   * the user picks one in this popup, and then the backend keeps the one it shows selected.
   */
  val scopeId: String? = null,
  /** The header's file type (`SeTextFilter.selectedType`), e.g. `*.java`; null: all file types. */
  val fileMask: String? = null,
)

/** A scope of `SearchScopeData`: [separator] rows are `ScopeSeparator`s, shown as a line. */
data class TextScope(
  val id: String,
  val name: String,
  val separator: Boolean,
  /** `uiNeeded`: the backend asks for a class or a list first, e.g. "Class Hierarchy…". */
  val asksFirst: Boolean = false,
)

/**
 * `SearchScopesInfo` (platform/scopes SearchScopeData.kt) of the Text provider, from
 * `SeRemoteApi.getSearchScopesInfoForProviders`.
 */
data class TextScopes(
  val scopes: List<TextScope>,
  val selectedId: String?,
  /** `everywhereScopeId`, e.g. All Places. */
  val everywhereId: String? = null,
  /** `projectScopeId`, e.g. Project Files. */
  val projectId: String? = null,
) {
  companion object {
    /**
     * From the call's `Map<SeProviderId, SearchScopesInfo>` JSON: the first `SearchScopesInfo` in
     * it, whether the map came as an object or as a `[key, value, …]` array.
     */
    fun from(json: JsonElement?): TextScopes? {
      val info =
        when (json) {
          is JsonObject ->
            if ("scopes" in json) json else return json.values.firstNotNullOfOrNull(::from)
          is JsonArray -> return json.firstNotNullOfOrNull(::from)
          else -> return null
        }
      return TextScopes(
        info["scopes"]!!.jsonArray.mapNotNull { scope ->
          val data = scope.jsonObject
          val id = data.text("scopeId") ?: return@mapNotNull null
          TextScope(
            id,
            data.text("name").orEmpty(),
            data["isSeparator"]?.jsonPrimitive?.content == "true",
            data["uiNeeded"]?.jsonPrimitive?.content == "true",
          )
        },
        info.text("selectedScopeId"),
        info.text("everywhereScopeId"),
        info.text("projectScopeId"),
      )
    }
  }
}

/**
 * The type filter's masks, as `LangFindSettingsImpl` fills `recentFileMasks` from the backend's
 * `IdeLanguageCustomizationApi.getPrimaryIdeLanguagesExtensions` and `JComboboxAction` lists them
 * reversed: e.g. `[java]` gives `*.java, *.properties, *.jsp, *.xml, *.html, *.css`.
 */
fun fileMasks(primaryExtensions: Collection<String>): List<String> {
  val extensions = primaryExtensions.toMutableSet()
  if ("java" in extensions) extensions += listOf("properties", "jsp")
  if ("sql" !in extensions) extensions += listOf("xml", "html", "css")
  if ("py" in extensions) extensions += listOf("ipynb", "pyi", "pyx", "pxd", "pxi")
  return extensions.map { "*.$it" }
}

/**
 * `SeTabDelegate.fixDisabledProviders`: the client's Top Hit goes with the backend's
 * (`TopHitSEContributor-Host`), which is the one the filter lists. Example: `["TopHitSEContributor-
 * Host"]` gives `["TopHitSEContributor-Host", "TopHitSEContributor"]`.
 */
internal fun withTopHit(disabled: List<String>): List<String> {
  val all = disabled.toMutableSet()
  if (TOP_HIT_HOST_ID in all) all += TOP_HIT_ID else all -= TOP_HIT_ID
  return all.toList()
}

/**
 * The All tab's provider filter rows, as `SeAllFilterEditor.getFilterTypesAction` makes them: the
 * names from `getDisplayNameForProviders` without the client's Top Hit, sorted by name. [json] is
 * the call's `Map<SeProviderId, String>`, as `[{"value": id}, name, …]` or `{id: name}`.
 */
fun providerNames(json: JsonElement?): List<Pair<String, String>>? {
  val pairs =
    when (json) {
      is JsonObject ->
        json.entries.mapNotNull { (id, name) -> (name as? JsonPrimitive)?.let { id to it.content } }
      is JsonArray ->
        json.chunked(2).mapNotNull { pair ->
          val id = (pair.getOrNull(0) as? JsonObject)?.text("value") ?: return@mapNotNull null
          val name = (pair.getOrNull(1) as? JsonPrimitive)?.content ?: return@mapNotNull null
          id to name
        }
      else -> return null
    }
  return pairs.filter { it.first != TOP_HIT_ID }.sortedBy { it.second }
}

/** `SeProviderIdUtils.TOP_HIT_ID` and `TOP_HIT_HOST_ID`. */
private const val TOP_HIT_ID = "TopHitSEContributor"
private const val TOP_HIT_HOST_ID = "TopHitSEContributor-Host"

/**
 * `ComboboxActionComponent.getNormalizedText`: the typed mask, or null (all file types) when it is
 * blank or [allFileTypes] itself. Example: `*.kt` → `*.kt`; `""` → null.
 */
fun fileMaskOf(text: String, allFileTypes: String): String? = text.takeUnless {
  it.isBlank() || it == allFileTypes
}

/** `SeProviderIdUtils.WILDCARD_ID`: the All tab's provider id. */
const val WILDCARD_ID = "com.intellij.WildcardProviderId"

/** The actions provider's id, which Ideate runs on the client as JetBrains Client does. */
const val ACTIONS_ID = "ActionSearchEverywhereContributor"

/** `SeProviderIdUtils.TEXT_ID`, `TextSearchContributor.ID`. */
const val TEXT_ID = "TextSearchContributor"

private const val SEARCH_PACKAGE = "com.intellij.platform.searchEverywhere"

/**
 * IntelliJ's `SeSortedProviderIds` (shared/src/providers/SeSortedProviderIds.kt), the parts the All
 * tab reads. Example: essential `[FileSearchEverywhereContributor, …]`.
 */
data class SortedProviderIds(
  val essential: Set<String>,
  val adaptedWithPresentationAllTab: Set<String>,
  val adaptedWithPresentationSeparateTab: Set<String>,
  val nonEssentialNonAdapted: Set<String>,
) {
  /**
   * The All tab's providers, as `SeTabDelegate.initializeProviders` gathers them: essential,
   * nonEssentialNonAdapted and `adaptedWithPresentationOrFetchable(…).allTab`. The fetchable
   * adapted ones need the frontend's own legacy contributors, which Ideate has none of, so only
   * `adaptedWithPresentation.allTab` counts. [FRONTEND_ONLY_IDS] are left out, as
   * `initializeProviders` leaves out `frontendOnlyIds`.
   */
  val allTab: List<String>
    get() =
      (essential + nonEssentialNonAdapted + adaptedWithPresentationAllTab - FRONTEND_ONLY_IDS)
        .toList()

  /**
   * The providers [tab] asks, as `SeTabDelegate.initializeProviders` keeps them: the All tab's
   * [allTab]; another tab's own ids that the backend serves with a presentation (essential,
   * nonEssentialNonAdapted, `adaptedWithPresentation.separateTab`). An adapted provider without
   * one, such as `ActionSearchEverywhereContributor`, needs the frontend's own legacy contributor;
   * Ideate has none, so it is left out and the Actions tab asks nothing.
   */
  fun forTab(tab: SearchTab): List<String> =
    if (tab.isAllTab) allTab
    else
      tab.providerIds.filter {
        it !in FRONTEND_ONLY_IDS &&
          (it in essential ||
            it in nonEssentialNonAdapted ||
            it in adaptedWithPresentationSeparateTab)
      }

  companion object {
    /**
     * Providers that run on the client only, which `SeTabDelegate.initializeProviders` removes
     * (`frontendOnlyIds`) from every backend list: IntelliJ's `SeActionsProviderFactory`. Ideate
     * has no client-side actions provider yet, so these are never asked.
     */
    val FRONTEND_ONLY_IDS = setOf("ActionSearchEverywhereContributor")

    /**
     * When the backend's list can't be had: every tab's own provider as essential, except Actions
     * (adapted, see [forTab]), so Classes, Files, Symbols, Text and All still search.
     */
    val WITHOUT_BACKEND_LIST =
      SortedProviderIds(
        essential =
          SearchTab.entries
            .filter { !it.isAllTab && it != SearchTab.ACTIONS }
            .flatMap { it.providerIds }
            .toSet(),
        adaptedWithPresentationAllTab = emptySet(),
        adaptedWithPresentationSeparateTab = emptySet(),
        nonEssentialNonAdapted = emptySet(),
      )

    /** From `SeSortedProviderIds` JSON, each id as `{"value": "…"}`. */
    fun from(json: JsonObject): SortedProviderIds {
      fun ids(element: JsonElement?) =
        (element as? JsonArray).orEmpty().mapNotNull { it.jsonObject.text("value") }.toSet()
      val withPresentation = json["adaptedWithPresentation"] as? JsonObject
      return SortedProviderIds(
        ids(json["essential"]),
        ids(withPresentation?.get("allTab")),
        // separateTab: SeLegacyTabInfo, e.g. {"providerId": {"value": "…"}, "tabName": "Actions"}
        ids(
          JsonArray(
            (withPresentation?.get("separateTab") as? JsonArray).orEmpty().mapNotNull {
              it.jsonObject["providerId"]
            },
          ),
        ),
        ids(json["nonEssentialNonAdapted"]),
      )
    }
  }
}

/**
 * The backend calls [SearchEverywhere] makes, as
 * [io.github.safeuq.ideate.client.kernel.SearchKernel] does them; an interface so the tests can
 * count them.
 */
interface SearchBackend {
  fun search(
    providerIds: List<String>,
    isAllTab: Boolean,
    filter: JsonObject,
    query: String,
    onItem: (JsonObject) -> Unit,
    /** `SeTransferEnd` ([ended]) or `SeTransferSkippedItem` of one provider. */
    onProvider: (providerId: String, ended: Boolean) -> Unit,
    onEnd: () -> Unit,
  ): Job

  /** [modifiers] as AWT's `InputEvent.getModifiersEx`: with Shift (64) in the right split. */
  fun choose(
    item: JsonObject,
    modifiers: Int,
    query: String,
    isAllTab: Boolean,
    onDone: (Boolean) -> Unit,
  ): Job

  fun availableProviderIds(onResult: (JsonElement?) -> Unit): Job

  /** `SeRemoteApi.getSearchScopesInfoForProviders` for [providerIds], as JSON. */
  fun searchScopes(providerIds: List<String>, onResult: (JsonElement?) -> Unit): Job =
    Job().also {
      onResult(null)
      it.complete()
    }

  /** `IdeLanguageCustomizationApi.getPrimaryIdeLanguagesExtensions`, e.g. `[java]`. */
  fun primaryExtensions(onResult: (List<String>?) -> Unit): Job =
    Job().also {
      onResult(null)
      it.complete()
    }

  /** `SeRemoteApi.getDisplayNameForProviders` for [providerIds], as JSON. */
  fun providerNames(providerIds: List<String>, onResult: (JsonElement?) -> Unit): Job =
    Job().also {
      onResult(null)
      it.complete()
    }

  /**
   * `SeRemoteApi.getTypeVisibilityStatesForProviders` with key `default` for [providerIds]: the
   * `SeTypeVisibilityStatePresentation` list as JSON.
   */
  fun typeStates(providerIds: List<String>, onResult: (JsonElement?) -> Unit): Job =
    Job().also {
      onResult(null)
      it.complete()
    }

  fun endSession()
}

/**
 * The Actions tab's search and run, done on the client ([ActionSearch], [ClientSession]) as
 * JetBrains Client's `SeActionsAdaptedProvider` does them.
 */
interface ActionSearchBackend {
  /**
   * Searches [pattern]; [isCurrent] turns false once a newer query or tab replaced this one, and
   * then no more backend updates are sent for it. [withOptions]: the Settings pages' options too,
   * which may have to be asked for. [answer] gets the rows, twice when they come later
   * ([ActionResults.isLoading]).
   */
  fun search(
    pattern: String,
    includeDisabled: Boolean,
    withOptions: Boolean,
    isCurrent: () -> Boolean,
    answer: (ActionResults) -> Unit,
  )

  /** Runs [actionId] in the place `GoToAction`, after the popup has closed. */
  fun run(actionId: String)

  /** Asks for a shortcut for [actionId], after the popup has closed. */
  fun assignShortcut(actionId: String)

  /** Opens the Settings page [pageId] with [filter] in the window's search field. */
  fun openSettings(pageId: String, filter: String)
}

internal fun canAssignShortcut(row: SearchRow?): Boolean =
  row is ActionItemRow &&
    !row.action.actionId.startsWith(FRONTEND_ONLY_ID_PREFIX) &&
    !row.action.actionId.startsWith(SETTINGS_ID_PREFIX)

/** The open Search Everywhere popup. */
data class SearchPopup(
  val tab: SearchTab,
  val query: String = "",
  val rows: List<SearchRow> = emptyList(),
  val selected: Int = 0,
  /** The backend is still sending rows for [query]. */
  val searching: Boolean = false,
  /** The backend has no provider Ideate can show for [tab]. */
  val unavailable: Boolean = false,
  /** The Actions tab's "Include disabled actions" check box. */
  val includeDisabled: Boolean = false,
  /** The Text tab's toggles in the search field. */
  val textOptions: TextOptions = TextOptions(),
  /** Each tab's scopes from the backend (Text, Files, Classes, Symbols); absent until they came. */
  val scopes: Map<SearchTab, TextScopes> = emptyMap(),
  /** The type filter's rows of Files, Classes and Symbols, as the backend sent them. */
  val types: Map<SearchTab, List<TypeState>> = emptyMap(),
  /** The filters of Files, Classes and Symbols; a tab is absent until its scopes and types came. */
  val targets: Map<SearchTab, TargetFilter> = emptyMap(),
  /** The All tab's "Include non-project items" check box (`SeEverywhereFilter.isEverywhere`). */
  val everywhere: Boolean = false,
  /**
   * The All tab's provider filter rows, (id, name) by name ([providerNames]); empty until the names
   * came.
   */
  val providers: List<Pair<String, String>> = emptyList(),
  /** The All tab's unticked providers, [SearchSettings.disabledProviders]. */
  val disabledProviders: List<String> = emptyList(),
  /** The Text tab's file masks ([fileMasks]); empty until the backend's languages came. */
  val fileMasks: List<String> = emptyList(),
) {
  /**
   * `SeResultListMoreRow`: a spinner row under the results, from the first row until the backend
   * ends the search (`handleEvent` adds it at size 1, `removeLoadingItem` on completion). It is not
   * in [rows], so selection never lands on it, as `getEffectiveModelSize` keeps it out.
   */
  val moreRow: Boolean
    get() = searching && rows.isNotEmpty()
}

/**
 * A result row, one kind per `SeItemPresentation` the backend sends, drawn by the renderer of the
 * same name. [weight]: `SeComposedWeight`'s components as (order, id) to weight; rows are sorted by
 * it. [weightDefaults]: the defaults of those keys, for keys another row lacks.
 */
sealed class SearchRow {
  abstract val uuid: String
  abstract val weight: Map<Pair<Int, String>, Int>
  abstract val weightDefaults: Map<Pair<Int, String>, Int>
}

/**
 * `SeTargetItemPresentation`, as `SeTargetItemPresentationRenderer` draws it: icon, [name] (the
 * matched ranges highlighted on the selected row), [container] in grey, [location] on the right
 * with its icon. Example: `Main.java`, `src/demo`, `smoke`.
 */
data class TargetRow(
  override val uuid: String,
  val iconPath: String?,
  val name: String,
  val nameMatches: List<IntRange>,
  val container: String?,
  val location: String?,
  val locationIconPath: String?,
  override val weight: Map<Pair<Int, String>, Int>,
  override val weightDefaults: Map<Pair<Int, String>, Int>,
) : SearchRow()

/**
 * `SeTextSearchItemPresentation`, as `SeTextSearchItemPresentationRenderer` draws it: the line's
 * [chunks], then [fileString] on the right. Example: `System.out.println("Hi");`, `Main.java 3`.
 */
data class TextRow(
  override val uuid: String,
  val chunks: List<TextChunk>,
  val fileString: String,
  override val weight: Map<Pair<Int, String>, Int>,
  override val weightDefaults: Map<Pair<Int, String>, Int>,
) : SearchRow()

/**
 * `SeBasicItemPresentationImpl` (recent files, run configurations, top hits…), as
 * `SeDefaultListItemRenderer` draws it: icon, the text chunk ([selectedChunk] on the selected row
 * when there is one), [description] on the right in grey. Example: `Main`, description
 * `Application`.
 */
data class BasicRow(
  override val uuid: String,
  val iconPath: String?,
  val chunk: TextChunk,
  val selectedChunk: TextChunk?,
  val description: String?,
  override val weight: Map<Pair<Int, String>, Int>,
  override val weightDefaults: Map<Pair<Int, String>, Int>,
) : SearchRow()

/**
 * A found action ([ActionRow]), drawn as `SeActionItemPresentationRenderer`; [uuid] is its id. Its
 * [weight] is the action's match weight alone, as the adapted actions provider gives it
 * (`FoundItemDescriptor(element, element.matchingDegree)`), so on the All tab it goes in among the
 * backend's rows by weight. Example: "main" → Maintenance (matchWeight 11052) above `Main.java`.
 */
data class ActionItemRow(val action: ActionRow) : SearchRow() {
  override val uuid: String
    get() = action.actionId

  override val weight: Map<Pair<Int, String>, Int>
    get() = mapOf(MATCH_WEIGHT to action.weight)

  override val weightDefaults: Map<Pair<Int, String>, Int>
    get() = mapOf(MATCH_WEIGHT to 0)
}

/** `SeWeightKey.MATCH`: order 0, id "matchWeight", default 0. */
private val MATCH_WEIGHT = 0 to "matchWeight"

/**
 * `SerializableTextChunk`: [text] with its foreground (`ColorId`, null: the list's) and `fontType`
 * (`Font.BOLD` 1, `ITALIC` 2). In a text match the bold chunk is the match.
 */
data class TextChunk(
  val text: String,
  val foreground: ColorRef?,
  val bold: Boolean,
  val italic: Boolean,
)

/**
 * A `ColorId`: a theme key ([key], e.g. `Component.infoForeground`) with its fallback, or a colour
 * without one; [argb] e.g. `0xFFCF8E6D`, and [dark] for a dark theme (`JBColor`).
 */
data class ColorRef(val key: String?, val argb: Long, val dark: Long = argb)

/**
 * The popup's state and its calls to [kernel]: one search per query, the rows in IntelliJ's order,
 * the chosen row opened by the backend.
 */
class SearchEverywhere(
  private val kernel: SearchBackend,
  private val log: (String) -> Unit,
  private val actions: ActionSearchBackend? = null,
  private val update: ((SearchPopup?) -> SearchPopup?) -> Unit,
) {
  private var job: Job? = null

  /**
   * The one `availableProviderIds` call of this popup, started by [open] and cancelled only by
   * [close], as `SeTabDelegate` asks once per delegate, not once per query.
   */
  private var providerIdsJob: Job? = null

  /** The latest search asked for while the provider ids are still on their way. */
  @Volatile private var waiting: Pair<SearchTab, String>? = null

  /** Counts searches, so an answer for an older one is dropped. */
  @Volatile private var generation = 0

  /** The backend's providers once it has said them, for this popup. */
  @Volatile private var available: SortedProviderIds? = null

  /** `SeItemData` JSON by uuid, sent back when a row is chosen. */
  private val items = java.util.concurrent.ConcurrentHashMap<String, JsonObject>()

  /**
   * `SePopupContentPane.updateFrozenCount`: the rows above the list's view plus 1.1 of its visible
   * height, in rows. The popup sets it as it lays out and scrolls.
   */
  @Volatile var rowsToFreeze: Int = 0

  /** `isZeroOffset`: the list is scrolled to its top. The popup sets it as it scrolls. */
  @Volatile var listAtTop: Boolean = true

  /** `SeResultListModel.freezer`: rows above this index stay where they are. */
  @Volatile private var frozen = 0

  /** When the current search started; the freezer turns on `DEFAULT_FREEZING_DELAY_MS` later. */
  @Volatile private var searchStart = kotlin.time.TimeSource.Monotonic.markNow()

  /** `SeResultListModel.pendingReplacementElementUuids`: replaced before they arrived. */
  private val pendingReplaced = java.util.concurrent.ConcurrentHashMap.newKeySet<String>()

  /**
   * `SeResultListModel.shouldFreezeImmediately`: on a tab other than All, the client shows the
   * first batch (`throttledWithAccumulation`: 900 ms or 15 items) and freezes all of it, so the
   * list does not jump on every typed letter. True once that batch is frozen, and always on the All
   * tab.
   */
  @Volatile private var batchFrozen = false

  private fun freezeBatch(rows: Int) {
    frozen = maxOf(frozen, rows)
    batchFrozen = true
  }

  /**
   * `throttleUntilEssentialsArrive` (SeTabVm), only the All tab has essential providers: its rows
   * wait until every essential provider sent one (then 100 ms more), sent 15, or ended, or
   * [ESSENTIALS_TIMEOUT_MS] passed; recent files and commands go after [FAST_PASS_MS]. Null when
   * nothing is held. Locked by `this`.
   */
  // The client's own action rows on the All tab are held too: in IntelliJ the local actions
  // provider's items go through the same throttle.
  private var hold: Hold? = null

  /**
   * The All tab's own action search has not answered yet for this [generation], or the backend's
   * end came first and waits for that answer ([actionsAwaited] then [backendEnded]). In IntelliJ
   * the nothing-found check runs when the tab's results flow ends (SePopupContentPane 419-427: `if
   * (!resultListModel.isValid || resultListModel.isEmpty) { ... autoToggle(true) ... }`), and on
   * the All tab that flow is every provider's items, the local actions provider too (SeTabVm's
   * `tab.getItems(params)`), so the check sees the action rows. Locked by `this`.
   */
  private var actionsAwaited = false
  private var backendEnded: (() -> Unit)? = null

  private inner class Hold(essential: Set<String>) {
    val counts = essential.associateWith { 0 }.toMutableMap()
    var fast: MutableList<() -> Unit>? = mutableListOf()
    val rest = mutableListOf<() -> Unit>()
    var stopScheduled = false
    var fastScheduled = false

    fun add(item: JsonObject, apply: () -> Unit) {
      val fastBatch = fast
      if (fastBatch != null && item.ignoresThrottling()) {
        fastBatch += apply
        if (!fastScheduled) {
          fastScheduled = true
          later(FAST_PASS_MS) { if (hold === this) runFast() }
        }
      } else rest += apply
    }

    fun runFast() {
      fast?.forEach { it() }
      fast = null
    }

    /** `shouldStopThrottlingAfterDelay`'s answer after [providerId]'s event. */
    fun arrived(providerId: String?, ended: Boolean) {
      if (ended) counts.remove(providerId)
      else counts[providerId]?.let { counts[providerId!!] = it + 1 }
      val stopDelay =
        when {
          counts.isEmpty() -> ESSENTIALS_DELAY_MS
          counts.values.all { it >= BATCH_ITEMS } -> 0L
          counts.values.all { it > 0 } -> ESSENTIALS_DELAY_MS
          else -> null
        } ?: return
      if (stopDelay == 0L) release(this)
      else if (!stopScheduled) {
        stopScheduled = true
        later(stopDelay) { release(this) }
      }
    }
  }

  private val timers = kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.Dispatchers.Default)

  private fun later(millis: Long, action: () -> Unit) {
    timers.launch {
      kotlinx.coroutines.delay(millis)
      synchronized(this@SearchEverywhere) { action() }
    }
  }

  /** `sendBatchIfNeeded`: the fast rows, then the rest, one by one; nothing is held after. */
  @Synchronized
  private fun release(held: Hold) {
    if (hold !== held) return
    hold = null
    held.runFast()
    held.rest.forEach { it() }
  }

  /** After a row went in: freeze what the popup shows once the search is 800 ms old. */
  private fun freezeIfDue() {
    if (searchStart.elapsedNow().inWholeMilliseconds >= FREEZING_DELAY_MS)
      frozen = maxOf(frozen, rowsToFreeze)
  }

  /** The Text tab's toggles, kept between popup openings as `findInProjectModel` keeps them. */
  @Volatile private var textOptions = TextOptions()

  /** A toggle in the Text tab's search field changed: search again, as `filterValue` does. */
  fun textOptions(options: TextOptions) {
    textOptions = options
    var current: SearchPopup? = null
    update { popup -> popup?.copy(textOptions = options).also { current = it } }
    current?.let { search(it.tab, it.query) }
  }

  /** Counts the openings: a scopes or masks answer for an earlier opening is dropped (row 136). */
  @Volatile private var opens = 0

  /**
   * The scope name chosen on each of Files, Classes and Symbols, as `SeScopePersistentStorage`
   * keeps it (`SearchEverywhere.PersistedScope.<tabId>` in the project's `PropertiesComponent`) and
   * finds it again by name in the next popup's scopes. Ideate keeps it for the project's session.
   */
  private val persistedScopes = java.util.concurrent.ConcurrentHashMap<SearchTab, String>()

  /** The filters of Files, Classes and Symbols in this popup, mirrored in [SearchPopup.targets]. */
  @Volatile private var targets: Map<SearchTab, TargetFilter> = emptyMap()

  /**
   * The tabs whose scope the user picked in this popup: `SeScopeChooserActionProvider`'s action
   * sets `isAutoToggleEnabled` false then, and the scope no longer switches by itself.
   */
  private val autoToggleOff = java.util.concurrent.ConcurrentHashMap.newKeySet<SearchTab>()

  /**
   * `SeTabVm.lastNotFoundString` per tab of this popup: the query that found nothing and switched
   * the scope to everywhere.
   */
  private val lastNotFound = java.util.concurrent.ConcurrentHashMap<SearchTab, String>()

  /** The All tab's "Include non-project items", new for each popup as `SeAllFilterEditor` is. */
  @Volatile private var everywhere = false

  /**
   * The user changed [tab]'s scope or type filter: search again, as `filterValue` does. A chosen
   * scope is kept by name ([persistedScopes]); the hidden types the backend keeps itself
   * (`SeTargetItemsProvider.persistHiddenTypes` on each search).
   */
  fun targetFilter(tab: SearchTab, filter: TargetFilter) {
    var current: SearchPopup? = null
    update { popup ->
      popup?.copy(targets = popup.targets + (tab to filter)).also { current = it }
    }
    val popup = current ?: return
    synchronized(this) {
      if (filter.scopeId != targets[tab]?.scopeId) autoToggleOff += tab
      targets = popup.targets
    }
    if (filter.scopeId != null)
      popup.scopes[tab]
        ?.scopes
        ?.firstOrNull { it.id == filter.scopeId }
        ?.let {
          persistedScopes[tab] = it.name
        }
    if (popup.tab == tab) search(tab, popup.query)
  }

  /**
   * The All tab's provider filter changed: kept for the app as the client's
   * `SearchEverywhereConfiguration` keeps it, and the All tab searches again without them.
   */
  fun disabledProviders(ids: List<String>) {
    SearchSettings.disabledProviders(ids)
    var current: SearchPopup? = null
    update { popup -> popup?.copy(disabledProviders = ids).also { current = it } }
    current?.takeIf { it.tab.isAllTab }?.let { search(it.tab, it.query) }
  }

  /**
   * The All tab's "Include non-project items" check box: search again. A user's click turns its
   * auto toggle off for this popup (`SeAllTab.setEverywhere`).
   */
  fun everywhere(on: Boolean) {
    synchronized(this) {
      everywhere = on
      autoToggleOff += SearchTab.ALL
    }
    var current: SearchPopup? = null
    update { popup -> popup?.copy(everywhere = on).also { current = it } }
    current?.takeIf { it.tab.isAllTab }?.let { search(it.tab, it.query) }
  }

  /**
   * `SeScopeChooserActionProvider`'s `autoToggle(everywhere)`: switches [tab] between the project
   * scope and the everywhere scope, when the user hasn't picked a scope in this popup, the scope is
   * one of the two (`canToggleEverywhere`) and not already the one asked for. The scope is not kept
   * ([persistedScopes]), as `byUser` is false. `IS_AUTO_TOGGLE_POSSIBLE` goes false in everywhere
   * (`isAutoToggleEnabled && !isEverywhere`). On the All tab it is `SeAllTab.autoToggle`: the
   * "Include non-project items" check box (`canToggleEverywhere` always true). Searches nothing
   * itself.
   */
  @Synchronized
  private fun autoToggle(tab: SearchTab, everywhere: Boolean): Boolean {
    if (tab in autoToggleOff) return false
    if (tab.isAllTab) {
      if (this.everywhere == everywhere) return false
      this.everywhere = everywhere
      update { popup -> popup?.copy(everywhere = everywhere) }
      return true
    }
    // SeActionsFilterEditor's: "Include disabled actions".
    if (tab == SearchTab.ACTIONS) {
      update { popup -> popup?.copy(includeDisabled = everywhere) }
      return true
    }
    val filter = targets[tab] ?: return false
    var info: TextScopes? = null
    update { popup -> popup.also { info = it?.scopes?.get(tab) } }
    val everywhereId = info?.everywhereId ?: return false
    val projectId = info?.projectId ?: return false
    if (everywhereId == projectId || filter.scopeId !in setOf(everywhereId, projectId)) return false
    if ((filter.scopeId == everywhereId) == everywhere) return false
    val next =
      filter.copy(scopeId = if (everywhere) everywhereId else projectId, autoToggle = !everywhere)
    targets = targets + (tab to next)
    update { popup -> popup?.copy(targets = popup.targets + (tab to next)) }
    return true
  }

  /** [tab]'s scopes or types came: once both did, its filter as `SeTargetsFilterEditor` starts. */
  private fun targetInfo(tab: SearchTab, scopes: TextScopes?, types: List<TypeState>?) {
    var ready = false
    update { popup ->
      popup?.let {
        val next =
          it.copy(
            scopes = scopes?.let { info -> it.scopes + (tab to info) } ?: it.scopes,
            types = types?.let { list -> it.types + (tab to list) } ?: it.types,
          )
        val info = next.scopes[tab]
        val states = next.types[tab]
        if (info == null || states == null || tab in next.targets) return@let next
        val selected =
          persistedScopes[tab]?.let { name -> info.scopes.firstOrNull { it.name == name }?.id }
            ?: info.selectedId
        ready = true
        next.copy(
          targets =
            next.targets +
              (tab to
                TargetFilter(
                  selected,
                  selected != info.everywhereId,
                  states.filter { !it.enabled }.map { it.name },
                )),
        )
      }
    }
    if (!ready) return
    var current: SearchPopup? = null
    update { popup -> popup.also { current = it } }
    synchronized(this) {
      targets = current?.targets.orEmpty()
      startWaiting()
    }
  }

  /** The search [search] left waiting, once the provider ids and its tab's filter are here. */
  @Synchronized
  private fun startWaiting() {
    val sorted = available ?: return
    val (latestTab, latestQuery) = waiting ?: return
    if (latestTab in SearchTab.TARGET_TABS && latestTab !in targets) return
    waiting = null
    job = startSearch(sorted.forTab(latestTab), latestTab, latestQuery)
  }

  @Synchronized
  fun open(tab: SearchTab) {
    val opened = ++opens
    // Scope ids are made per session (SeTargetItemsProvider.generateScopeId: a random UUID and the
    // name), so the scope is not kept: the backend remembers the last one (TextSearchContributor's
    // SE_TEXT_SELECTED_SCOPE) and sends it as selectedScopeId, which SeTextFilterEditor starts
    // with.
    textOptions = textOptions.copy(scopeId = null)
    targets = emptyMap()
    autoToggleOff.clear()
    lastNotFound.clear()
    everywhere = false
    update {
      SearchPopup(
        tab,
        textOptions = textOptions,
        disabledProviders = SearchSettings.disabledProviders,
      )
    }
    // SeTextTab's filter editor: the scopes (SeTabDelegate.getSearchScopesInfos) and the masks.
    kernel.searchScopes(SearchTab.TEXT.providerIds) { json ->
      if (opens != opened) return@searchScopes
      TextScopes.from(json)?.let { info ->
        update { it?.copy(scopes = it.scopes + (SearchTab.TEXT to info)) }
      }
    }
    // SeTargetsFilterEditor of Files, Classes and Symbols: their scopes and type rows. Their
    // searches wait for both, as SeTabVm waits for the tab's filter editor; a failed call counts
    // as none.
    SearchTab.TARGET_TABS.forEach { target ->
      kernel.searchScopes(target.providerIds) { json ->
        if (opens != opened) return@searchScopes
        targetInfo(target, TextScopes.from(json) ?: TextScopes(emptyList(), null), null)
      }
      kernel.typeStates(target.providerIds) { json ->
        if (opens != opened) return@typeStates
        targetInfo(target, null, TypeState.from(json).orEmpty())
      }
    }
    kernel.primaryExtensions { extensions ->
      if (opens != opened) return@primaryExtensions
      extensions?.let {
        defaultMasks = fileMasks(it)
        // JComboboxAction lists FindSettings.recentFileMasks reversed: the last used first.
        val masks = SearchSettings.recentFileMasks?.reversed() ?: defaultMasks
        update { popup -> popup?.copy(fileMasks = masks) }
      }
    }
    providerIdsJob?.cancel()
    providerIdsJob = kernel.availableProviderIds { json ->
      if (loggedProviderIds.add(Unit)) log("Search Everywhere: provider ids $json")
      val sorted =
        (json as? JsonObject)?.let(SortedProviderIds::from)
          ?: SortedProviderIds.WITHOUT_BACKEND_LIST
      // Locked with search(): a query typed at the same moment either is the waiting one here or
      // finds the ids itself, and no older search can replace a newer one's job.
      synchronized(this) {
        available = sorted
        startWaiting()
      }
      // SeTabDelegate's getDisplayNameForProviders for the All tab's backend providers, and the
      // client's own actions provider.
      kernel.providerNames(sorted.allTab) { names ->
        if (opens != opened) return@providerNames
        val backend = providerNames(names) ?: return@providerNames
        val local =
          if (actions == null) emptyList() else listOf(ACTIONS_ID to SearchTab.ACTIONS.title)
        update { it?.copy(providers = (backend + local).sortedBy { row -> row.second }) }
      }
    }
    search(tab, "")
  }

  fun query(text: String) {
    var tab: SearchTab? = null
    update { popup -> popup?.copy(query = text).also { tab = popup?.tab } }
    tab?.let { search(it, text) }
  }

  fun tab(tab: SearchTab) {
    var query: String? = null
    update { popup -> popup?.copy(tab = tab).also { query = popup?.query } }
    query?.let { search(tab, it) }
  }

  /** `SeTabsModel.selectNextTab` (vm/SePopupVm.kt): the next tab, from the last to the first. */
  fun selectNextTab(current: SearchPopup) = tab(nextTab(current.tab, 1))

  /** `SeTabsModel.selectPreviousTab`: the tab before, from the first to the last. */
  fun selectPreviousTab(current: SearchPopup) = tab(nextTab(current.tab, -1))

  fun key(key: LookupKey, current: SearchPopup) {
    when (key) {
      LookupKey.UP,
      LookupKey.DOWN -> {
        if (current.rows.isEmpty()) return
        val step = if (key == LookupKey.UP) -1 else 1
        update { it?.copy(selected = (it.selected + step).mod(it.rows.size)) }
      }
      LookupKey.ACCEPT -> current.rows.getOrNull(current.selected)?.let { choose(it, current) }
      LookupKey.CANCEL -> close()
    }
  }

  /**
   * Searches the Actions or All tab's query again, e.g. once the group names have been read (the
   * All tab asks its backend providers again too).
   */
  fun refreshActions() {
    var current: SearchPopup? = null
    update { popup -> popup.also { current = it } }
    current
      ?.takeIf { it.tab == SearchTab.ACTIONS || it.tab.isAllTab }
      ?.let { search(it.tab, it.query) }
  }

  /** The Actions tab's "Include disabled actions" check box, as the user set it. */
  fun includeDisabled(on: Boolean) {
    // SeActionsFilterEditor.setEverywhere: isAutoToggleEnabled = false.
    autoToggleOff += SearchTab.ACTIONS
    var current: SearchPopup? = null
    update { popup -> popup?.copy(includeDisabled = on).also { current = it } }
    current?.let { search(it.tab, it.query) }
  }

  /**
   * Enter or a tap: the backend opens the item and says whether the popup closes. A found action
   * closes the popup first and then runs, as `SeActionsAdaptedProvider.itemSelected`.
   */
  fun choose(row: SearchRow, current: SearchPopup, modifiers: Int = 0) {
    if (row is ActionItemRow && row.action.actionId.startsWith(SETTINGS_ID_PREFIX)) {
      // GotoActionAction.openOptionOrPerformAction: the typed text filters the page tree.
      close()
      actions?.openSettings(settingsPageOf(row.action.actionId), current.query)
      return
    }
    if (row is ActionItemRow) {
      ActionHistory.save(row.action.actionId)
      close()
      actions?.run(row.action.actionId)
      return
    }
    val item = items[row.uuid] ?: return
    kernel.choose(item, modifiers, current.query, current.tab.isAllTab) { closes ->
      if (closes) close()
    }
  }

  /**
   * `ActionSearchEverywhereContributor.showAssignShortcutDialog` for the selected [row], from the
   * footer's link or its ⌥↩. False for a row without an action the keymap knows: one JetBrains
   * Client has and Ideate only lists ([FRONTEND_ONLY_ID_PREFIX]).
   */
  fun assignShortcut(row: SearchRow?): Boolean {
    if (!canAssignShortcut(row)) return false
    close()
    actions?.assignShortcut((row as ActionItemRow).action.actionId)
    return true
  }

  /** The language masks ([fileMasks]), which start the recent list. */
  @Volatile private var defaultMasks: List<String> = emptyList()

  @Synchronized
  fun close() {
    // JComboboxAction.saveMask when the popup goes: FindSettings.fileMask, which keeps it in the
    // recent masks.
    textOptions.fileMask?.let { SearchSettings.addRecentFileMask(it, defaultMasks) }
    job?.cancel()
    providerIdsJob?.cancel()
    providerIdsJob = null
    waiting = null
    generation++
    items.clear()
    available = null
    kernel.endSession()
    update { null }
  }

  @Synchronized
  private fun search(tab: SearchTab, query: String) {
    job?.cancel()
    items.clear()
    pendingReplaced.clear()
    frozen = 0
    // SeTabVm turns throttling off for an empty pattern, so nothing is frozen as a first batch.
    batchFrozen = tab.isAllTab || query.isEmpty()
    hold = null
    searchStart = kotlin.time.TimeSource.Monotonic.markNow()
    waiting = null
    ++generation
    backendEnded = null
    actionsAwaited =
      tab.isAllTab &&
        actions != null &&
        query.isNotBlank() &&
        ACTIONS_ID !in SearchSettings.disabledProviders
    // SeTabVm's searchPatternWithAutoToggle: a query outside the family of the one that found
    // nothing (not containing it, or it was one letter) switches the scope back.
    lastNotFound[tab]?.let { last ->
      if (!(last.length > 1 && query.contains(last))) autoToggle(tab, everywhere = false)
    }
    // SeTabVm searches an empty pattern too: the backend sends recent files for it, and the
    // Actions tab shows recent actions (`processRecentActions`, not on the All tab).
    update { it?.copy(rows = emptyList(), selected = 0, searching = true, unavailable = false) }
    if (tab == SearchTab.ACTIONS && actions != null) return searchActions(actions, query)
    // The ids on their way (open() asked): their callback runs the latest search.
    val known = available
    if (known != null && (tab !in SearchTab.TARGET_TABS || tab in targets))
      job = startSearch(known.forTab(tab), tab, query)
    else waiting = tab to query
    if (actionsAwaited && actions != null) searchActions(actions, query, allTab = true)
  }

  /**
   * The Actions tab on the client. An answer for an older query or tab is dropped by [generation],
   * and [ActionSearchBackend.search] stops that query's updates, as IntelliJ's `mapLatest` cancels
   * the older search (JetBrains Client waits for nothing before it searches either).
   */
  private fun searchActions(actions: ActionSearchBackend, query: String, allTab: Boolean = false) {
    val serial = generation
    var includeDisabled = false
    update { popup -> popup.also { includeDisabled = it?.includeDisabled ?: false } }
    // The All tab has no check box: enabled actions only, each put in among the other rows by
    // weight, as `SeResultListModel` does (`shouldInsertAbove`), with no count limit.
    // The options of the Settings pages are only asked for here, not on the All tab, which nearly
    // every search starts with (docs/deviations.md D61).
    actions.search(
      query,
      includeDisabled && !allTab,
      withOptions = !allTab,
      isCurrent = { generation == serial },
    ) { results ->
      if (generation != serial) return@search
      if (allTab) {
        val apply = {
          update { popup ->
            popup?.copy(
              rows =
                results.rows
                  .filter { it.enabled }
                  .map(::ActionItemRow)
                  .fold(popup.rows.filterNot { it is ActionItemRow }) { rows, row ->
                    insertByWeight(rows, row, ::priorityOf, frozen)
                  },
            )
          }
        }
        // While the essentials throttle holds the backend's rows, these wait with them.
        synchronized(this) {
          val held = hold
          if (held != null) held.rest += apply else apply()
          // The first answer is the one the nothing-found check waits for.
          actionsAwaited = false
          backendEnded?.also { backendEnded = null }?.invoke()
        }
        return@search
      }
      // Only disabled actions matched: ticked by itself for a typed text, unless the user has set
      // the check box (SePopupContentPane, SeActionsFilterEditor.autoToggle).
      val ticked =
        results.autoIncluded &&
          !results.isLoading &&
          query.isNotEmpty() &&
          SearchTab.ACTIONS !in autoToggleOff
      if (ticked) lastNotFound[SearchTab.ACTIONS] = query
      val shown = if (results.autoIncluded && !ticked) emptyList() else results.rows
      update { popup ->
        // The second answer keeps the row the user moved to.
        val moved = popup?.selected ?: 0
        val selected = if (moved > 0) popup?.rows?.getOrNull(moved)?.uuid else null
        popup?.copy(
          rows = shown.map(::ActionItemRow),
          selected = shown.indexOfFirst { it.actionId == selected }.coerceAtLeast(0),
          searching = results.isLoading,
          includeDisabled = includeDisabled || ticked,
        )
      }
    }
  }

  private fun startSearch(allIds: List<String>, tab: SearchTab, query: String): Job? {
    // SeTabDelegate.getItems: the All tab's disabled providers are not asked.
    val disabled = if (tab.isAllTab) withTopHit(SearchSettings.disabledProviders) else emptyList()
    val providerIds = allIds - disabled.toSet()
    if (providerIds.isEmpty()) {
      update { it?.copy(searching = false, unavailable = true) }
      return null
    }
    val serial = generation
    val essential =
      if (tab.isAllTab) available?.essential.orEmpty() intersect providerIds else emptySet()
    val held =
      essential
        .takeIf { it.isNotEmpty() }
        ?.let { Hold(it) }
        ?.also {
          hold = it
          later(ESSENTIALS_TIMEOUT_MS) { release(it) }
        }
    return kernel.search(
      providerIds,
      tab.isAllTab,
      tab.filter(textOptions, targets[tab], everywhere, disabled),
      query,
      onItem = item@{ item ->
          val row = searchRow(item, log)
          if (held != null)
            synchronized(this) {
              if (hold === held) {
                if (row != null) held.add(item) { addRow(item, row) }
                held.arrived(item.providerId(), ended = false)
                return@item
              }
            }
          row ?: return@item
          addRow(item, row)
        },
      onProvider = { providerId, ended ->
        if (held != null) synchronized(this) { if (hold === held) held.arrived(providerId, ended) }
      },
      onEnd = {
        held?.let(::release)
        update { popup -> popup?.copy(searching = false) }
        synchronized(this) {
          if (generation != serial) return@synchronized
          val check = { nothingFound(tab, query) }
          if (actionsAwaited) backendEnded = check else check()
        }
      },
    )
  }

  /**
   * SePopupContentPane, when the results end (the backend's and, on the All tab, the client's own
   * action search): nothing found for a typed query on the tab shown, and `autoToggle(true)`
   * switched to the everywhere scope, so search again there.
   */
  @Synchronized
  private fun nothingFound(tab: SearchTab, query: String) {
    var popup: SearchPopup? = null
    update { it.also { shown -> popup = shown } }
    val shown = popup ?: return
    if (shown.tab == tab && shown.rows.isEmpty() && query.isNotEmpty() && autoToggle(tab, true)) {
      lastNotFound[tab] = query
      search(tab, query)
    }
  }

  /** `SeResultList.handleEvent` for one arrived [item] shown as [row]. */
  private fun addRow(item: JsonObject, row: SearchRow) {
    val replaced =
      keepingRecentFiles(
        item["uuidsToReplace"]?.jsonArray?.map { it.jsonPrimitive.content }.orEmpty().toSet(),
      ) {
        items[it]?.providerId()
      } ?: return
    if (pendingReplaced.remove(row.uuid)) return
    items[row.uuid] = item
    update { popup ->
      popup?.let {
        // An item after the batch's 900 ms is the first one sent on its own.
        if (!batchFrozen && searchStart.elapsedNow().inWholeMilliseconds >= BATCH_MS)
          freezeBatch(it.rows.size)
        pendingReplaced += replaced - it.rows.map(SearchRow::uuid).toSet()
        // indexToAdd's shouldIgnoreFrozenElements: an exact match while the list is at its
        // top may go above the frozen rows.
        val keep = if (listAtTop && item.isExactMatch()) 0 else frozen
        it.copy(rows = replaceOrInsert(it.rows, row, replaced, ::priorityOf, keep)).also { next ->
          if (!batchFrozen && next.rows.size >= BATCH_ITEMS) freezeBatch(next.rows.size)
        }
      }
    }
    freezeIfDue()
  }

  /** [row]'s provider's pin, `SeResultList.prioritizedProvidersPriorities`; 0 for the others. */
  private fun priorityOf(row: SearchRow) = providerPriority(items[row.uuid]?.providerId())

  private companion object {
    /** `SePopupContentPane.DEFAULT_FREEZING_DELAY_MS`. */
    const val FREEZING_DELAY_MS = 800L

    /**
     * `throttlingUtils.kt` `DEFAULT_RESULT_THROTTLING_MS` and
     * `DEFAULT_RESULT_COUNT_TO_STOP_THROTTLING`.
     */
    const val BATCH_MS = 900L
    const val BATCH_ITEMS = 15

    /** SeTabVm `ESSENTIALS_THROTTLE_DELAY` and `FAST_PASS_THROTTLE`. */
    const val ESSENTIALS_DELAY_MS = 100L
    const val FAST_PASS_MS = 100L

    /** Advanced setting `search.everywhere.contributors.wait.timeout`. */
    const val ESSENTIALS_TIMEOUT_MS = 2000L

    /** The provider ids are logged once per run. */
    val loggedProviderIds = java.util.concurrent.ConcurrentHashMap.newKeySet<Unit>()
  }
}

/** [from] moved by [step] tabs, wrapping round as `SeTabsModel` does. */
internal fun nextTab(from: SearchTab, step: Int): SearchTab =
  SearchTab.entries[(from.ordinal + step).mod(SearchTab.entries.size)]

/** Presentation types already logged (one raw sample each), and unknown types already reported. */
private val loggedTypes = java.util.concurrent.ConcurrentHashMap.newKeySet<String>()

/**
 * The row of an `SeItemDataImpl`, e.g. `{"uuid": "8d19…", "presentation": {"type":
 * "…SeTargetItemPresentationImpl", "presentableText": "Main.java", "containerText": "src/demo",
 * …}}`, by its presentation's type. Null, logged once, for a type Ideate doesn't draw.
 */
internal fun searchRow(item: JsonObject, log: (String) -> Unit = {}): SearchRow? {
  val presentation = item["presentation"] as? JsonObject ?: return null
  val type = presentation.text("type").orEmpty().substringAfterLast('.')
  val uuid = item.text("uuid") ?: return null
  val weight = mutableMapOf<Pair<Int, String>, Int>()
  val defaults = mutableMapOf<Pair<Int, String>, Int>()
  (item["composedWeight"] as? JsonObject)?.get("components")?.jsonArray?.forEach { component ->
    val key = component.jsonObject.getValue("key").jsonObject
    val id = key.getValue("order").jsonPrimitive.int to key.text("id").orEmpty()
    weight[id] = component.jsonObject.getValue("weight").jsonPrimitive.int
    defaults[id] = key["defaultWeight"]?.jsonPrimitive?.int ?: 0
  }
  val row =
    when {
      presentation.text("presentableText") != null ->
        TargetRow(
          uuid = uuid,
          iconPath = iconPath(presentation["iconId"]),
          name = presentation.text("presentableText")!!,
          nameMatches =
            (presentation["presentableTextMatchedRanges"] as? JsonArray).orEmpty().map { range ->
              val start = range.jsonObject.getValue("startOffset").jsonPrimitive.int
              start until range.jsonObject.getValue("endOffset").jsonPrimitive.int
            },
          container = presentation.text("containerText"),
          location = presentation.text("locationText"),
          locationIconPath = iconPath(presentation["locationIconId"]),
          weight = weight,
          weightDefaults = defaults,
        )
      type == "SeTextSearchItemPresentation" ->
        TextRow(
          uuid = uuid,
          chunks =
            (presentation["textChunks"] as? JsonArray).orEmpty().map { textChunk(it.jsonObject) },
          fileString = presentation.text("fileString").orEmpty(),
          weight = weight,
          weightDefaults = defaults,
        )
      type == "SeBasicItemPresentationImpl" ->
        BasicRow(
          uuid = uuid,
          iconPath = iconPath(presentation["iconId"]),
          chunk = textChunk(presentation["textChunk"] as? JsonObject ?: return null),
          selectedChunk = (presentation["selectedTextChunk"] as? JsonObject)?.let(::textChunk),
          description = presentation.text("description"),
          weight = weight,
          weightDefaults = defaults,
        )
      else -> {
        if (loggedTypes.add("unknown $type")) log("Search Everywhere: rows of $type not drawn")
        return null
      }
    }
  if (row !is TargetRow && loggedTypes.add(type)) log("Search Everywhere: $type sample $item")
  return row
}

/** A `SerializableTextChunk` JSON. */
internal fun textChunk(fields: JsonObject): TextChunk {
  val fontType = (fields["fontType"] as? JsonPrimitive)?.intOrNull ?: 0
  return TextChunk(
    text = fields.text("text").orEmpty(),
    foreground = colorRef(fields["foregroundColorId"]),
    bold = fontType and 1 != 0,
    italic = fontType and 2 != 0,
  )
}

/**
 * A `ColorId` JSON, `{"serializedValue": "<base 64>"}`. The blob (IntelliJ's binary form) holds
 * either a theme key as UTF-16LE with its fallback colours, or the colour alone, each colour as
 * four little-endian ints R, G, B, A. Examples: `Component.infoForeground` then 120, 120, 120, 255;
 * or 207, 142, 109, 255 (the keyword orange). A `JBColor` is two of them, light and dark: 0, 0, 0,
 * 255 and 187, 187, 187, 255.
 */
internal fun colorRef(json: JsonElement?): ColorRef? {
  val blob =
    ((json as? JsonObject)?.get("serializedValue") as? JsonPrimitive)
      ?.takeIf { it.isString }
      ?.content ?: return null
  val bytes = java.util.Base64.getDecoder().decode(blob)
  fun int(at: Int) =
    (0 until 4).fold(0L) { value, index ->
      value or ((bytes[at + index].toLong() and 0xFF) shl (8 * index))
    }
  // After its type's id and size, else the size counts as a red of 16 before a blue of 255.
  fun after(header: ByteArray): Int? =
    (0..bytes.size - header.size)
      .firstOrNull { at -> header.indices.all { bytes[at + it] == header[it] } }
      ?.plus(header.size)
  val pair = after(colourHeader(DualColor.id, 32))
  val colour =
    pair
      ?: after(colourHeader(RgbaColor.id, 16))
      ?: (0..bytes.size - 16).firstOrNull { at ->
        (0 until 4).all { int(at + it * 4) in 0..255 } && int(at + 12) == 255L
      }
      ?: return null
  fun argb(at: Int) =
    (int(at + 12) shl 24) or (int(at) shl 16) or (int(at + 4) shl 8) or int(at + 8)
  val key =
    Regex("(?:[\\x20-\\x7E]\\x00){4,}")
      .find(String(bytes, Charsets.ISO_8859_1).substring(0, colour))
      ?.value
      ?.filterIndexed { index, _ -> index % 2 == 0 }
  return ColorRef(key, argb(colour), argb(if (pair == null) colour else pair + 16))
}

/** What rd writes before a colour's ints: its type's id and their size, e.g. 16 for `RgbaColor`. */
private fun colourHeader(type: RdId, size: Int): ByteArray =
  ByteBuffer.allocate(12).order(ByteOrder.LITTLE_ENDIAN).putLong(type.hash).putInt(size).array()

/**
 * `SeComposedWeight.compareTo`: key by key in key order (`order`, then `id`), a missing component
 * counting as its key's default weight. Example: {match=11052, notDeprecated=1} is above
 * {match=9000}.
 */
internal fun compareWeights(left: SearchRow, right: SearchRow): Int {
  val defaults = left.weightDefaults + right.weightDefaults
  for (key in
    (left.weight.keys + right.weight.keys).sortedWith(compareBy({ it.first }, { it.second }))) {
    val difference =
      (left.weight[key] ?: defaults[key] ?: 0).compareTo(right.weight[key] ?: defaults[key] ?: 0)
    if (difference != 0) return difference
  }
  return 0
}

/**
 * `SeResultList.prioritizedProviders`: rows of these providers go above all others, the first one
 * highest. `RecentFilesSEContributor` is there because `search.everywhere.recent.at.top` is on by
 * default.
 */
private val PRIORITIZED_PROVIDERS =
  listOf(
    "CalculatorSEContributor",
    "AutocompletionContributor",
    "CommandsContributor",
    RECENT_FILES_ID,
    "TopHitSEContributor",
    "TopHitSEContributor-Host",
  )

/** A provider's pin: 6 for the calculator down to 1 for the backend's top hits, 0 otherwise. */
internal fun providerPriority(providerId: String?): Int =
  PRIORITIZED_PROVIDERS.indexOf(providerId).let {
    if (it < 0) 0 else PRIORITIZED_PROVIDERS.size - it
  }

/** `SeProviderIdUtils.RECENT_FILES_ID`. */
const val RECENT_FILES_ID = "RecentFilesSEContributor"

/** SeTabVm `shouldIgnoreThrottling`: a recent file (recent at top is on) or a command. */
internal fun JsonObject.ignoresThrottling(): Boolean =
  providerId() == RECENT_FILES_ID ||
    (this["additionalInfo"] as? JsonObject)?.text("SeItemDataKeys.IsCommand")?.toBoolean() == true

/** `SeItemDataImpl.isExactMatch`: `additionalInfo["SeItemDataKeys.IsExactMatch"]` is "true". */
internal fun JsonObject.isExactMatch(): Boolean =
  (this["additionalInfo"] as? JsonObject)?.text("SeItemDataKeys.IsExactMatch")?.toBoolean() == true

/** An item's `providerId.value`, e.g. `RecentFilesSEContributor`. */
internal fun JsonObject.providerId(): String? = (this["providerId"] as? JsonObject)?.text("value")

/**
 * [rows] with [row] put in as `shouldInsertAbove` orders the results list: before the first row
 * whose provider has a lower pin ([priorityOf]), or the same pin and a lower weight.
 */
internal fun insertByWeight(
  rows: List<SearchRow>,
  row: SearchRow,
  priorityOf: (SearchRow) -> Int = { 0 },
  /** `frozenCount`: the first rows stay in place; [row] goes below them. */
  frozen: Int = 0,
): List<SearchRow> {
  val priority = priorityOf(row)
  val position =
    (frozen.coerceAtMost(rows.size) until rows.size).firstOrNull {
      val other = priorityOf(rows[it])
      if (other != priority) priority > other else compareWeights(rows[it], row) < 0
    } ?: rows.size
  return rows.toMutableList().apply { add(position, row) }
}

/**
 * `SeResultList.handleEvent`: a row that replaces others takes the place of the first of them still
 * in the list; with none there it goes in by [insertByWeight].
 */
internal fun replaceOrInsert(
  rows: List<SearchRow>,
  row: SearchRow,
  replaced: Set<String>,
  priorityOf: (SearchRow) -> Int = { 0 },
  frozen: Int = 0,
): List<SearchRow> {
  val first = rows.indexOfFirst { it.uuid in replaced }
  if (first < 0) return insertByWeight(rows, row, priorityOf, frozen)
  val kept = rows.filterIndexed { index, it -> index < first || it.uuid !in replaced }
  return kept.toMutableList().apply { add(first, row) }
}

/**
 * `SeResultsAccumulator.filterOutRecentFilesToReplaceIfNecessary` (with the default
 * `search.everywhere.recent.at.top` on): a recent file is never replaced. Of [toReplace], the rows
 * already seen ([providerOf] not null) that are recent files are dropped; when every seen one is a
 * recent file, the new item is dropped (null). Example: the backend's class `Main` replacing the
 * recent `Main.java` is not shown, the file stays.
 */
internal fun keepingRecentFiles(
  toReplace: Set<String>,
  providerOf: (String) -> String?,
): Set<String>? {
  val seen = toReplace.filter { providerOf(it) != null }
  val notRecent = seen.filter { providerOf(it) != RECENT_FILES_ID }
  return when {
    notRecent.size == seen.size -> toReplace
    notRecent.isEmpty() -> null
    else -> notRecent.toSet()
  }
}

/** The string at [key], or null when it is missing or not a string (`null` in the JSON). */
private fun JsonObject.text(key: String) =
  (this[key] as? kotlinx.serialization.json.JsonPrimitive)?.takeIf { it.isString }?.content
