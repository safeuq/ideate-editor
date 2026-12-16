package io.github.safeuq.ideate.client.session

/**
 * The editor's floating toolbar boxes JetBrains Client 263.7307.200 registers
 * (`editorFloatingToolbarProvider` in `JetBrainsClientPlugin.xml` and
 * `intellij.platform.frontend.split.xml`), in their extension order, which is the order of the row.
 * [autoHide] is the provider's `autoHideable`: such a box shows on a pointer move and fades.
 * docs/plans/editor-floating-toolbar.md.
 */
internal enum class FloatingToolbarProvider(val groupId: String, val autoHide: Boolean) {
  /** `DefaultFloatingToolbarProvider`. */
  DEFAULT("EditorContextBarMenu", true),
  /** `OpenInBrowserFloatingToolbarProvider`: one button per browser in web files. */
  OPEN_IN_BROWSER("OpenInBrowserEditorContextBarGroup", true),
  /**
   * `FrontendFloatingToolbarProvider`: Load Maven/Gradle Changes and its ×, while the backend's
   * `CodeWithMeExternalSystemNotificationModel.isNotificationVisible` is true.
   */
  PROJECT_REFRESH("ExternalSystem.ProjectRefreshActionGroup", false),
}

/** `ActionPlaces.CONTEXT_TOOLBAR`, the place of `AbstractFloatingToolbarComponent`. */
internal const val CONTEXT_TOOLBAR_PLACE = "ContextToolbar"
