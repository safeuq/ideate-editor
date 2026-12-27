package io.github.safeuq.ideate.client.android

import androidx.compose.ui.window.PopupProperties

/**
 * [LocalPopupProperties][io.github.safeuq.ideate.client.ui.LocalPopupProperties] on Android. By
 * default Compose has the system ignore the Back gesture over the whole popup
 * (`excludeFromSystemGesture`), which is meant for something the user drags at the screen's edge.
 */
internal fun withBackGesture(properties: PopupProperties) =
  PopupProperties(
    focusable = properties.focusable,
    dismissOnBackPress = properties.dismissOnBackPress,
    dismissOnClickOutside = properties.dismissOnClickOutside,
    securePolicy = properties.securePolicy,
    excludeFromSystemGesture = false,
    clippingEnabled = properties.clippingEnabled,
    usePlatformDefaultWidth = properties.usePlatformDefaultWidth,
    windowType = properties.windowType,
    windowToken = properties.windowToken,
  )
