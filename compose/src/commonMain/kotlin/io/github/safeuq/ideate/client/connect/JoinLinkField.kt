package io.github.safeuq.ideate.client.connect

import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.editableText
import androidx.compose.ui.semantics.inputText
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.OffsetMapping
import androidx.compose.ui.text.input.TransformedText
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import io.github.safeuq.ideate.client.IdeateBundle
import io.github.safeuq.ideate.client.ui.component.IconButton
import io.github.safeuq.ideate.client.ui.component.TextField

internal const val JOIN_LINK_FIELD_TAG = "joinLinkField"
internal const val JOIN_LINK_REVEAL_TAG = "joinLinkReveal"

/**
 * Shows every join link's `jt` value in [link] as dots, one per character so the caret offsets stay
 * the same: `tcp://127.0.0.1:5990#jt=1988c27d…&p=IU` → `tcp://127.0.0.1:5990#jt=••••••••…&p=IU`.
 * Every one, not the first only: a link pasted inside another, and the error that names both, has
 * two (issue 466). The echo char is `JBPasswordField`'s `•`.
 */
internal object JoinLinkMask : VisualTransformation {
  private val token = Regex("(?<=#jt=)[^&\\s]+")

  fun mask(link: String): String = token.replace(link) { "•".repeat(it.value.length) }

  override fun filter(text: AnnotatedString) =
    TransformedText(AnnotatedString(mask(text.text)), OffsetMapping.Identity)
}

/**
 * The connect page's Join link field (issues 283 and 302): the token masked until the reveal button
 * shows it. JetBrains Client has no such field; the button is IntelliJ's text field extension
 * (`TextFieldWithPopupHandlerUI.IconButton`), deviation D13 in docs/deviations.md, sizes in
 * docs/plans/join-link-mask.md.
 *
 * Screen readers and the semantic tree get only the masked link, also while it is revealed: this
 * modifier sits outside BasicTextField's own, so it overwrites `editableText` and `inputText` (the
 * raw value, which Compose sets even under a visual transformation).
 */
@Composable
internal fun JoinLinkField(value: String, onValueChange: (String) -> Unit) {
  var revealed by remember { mutableStateOf(false) }
  TextField(
    value,
    onValueChange,
    Modifier.testTag(JOIN_LINK_FIELD_TAG).semantics {
      val masked = AnnotatedString(JoinLinkMask.mask(value))
      editableText = masked
      inputText = masked
    },
    // Holds a token, so it is a password field for the keyboard, also while the token is shown.
    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
    visualTransformation = if (revealed) VisualTransformation.None else JoinLinkMask,
    trailingIcon = {
      IconButton(
        if (revealed) "expui/actions/toggleVisibility.svg" else "expui/general/show.svg",
        if (revealed) IdeateBundle.message("connect.link.token.hide")
        else IdeateBundle.message("connect.link.token.show"),
        { revealed = !revealed },
        // The field's row pads 9 at its end; the extension button ends 6 from the field's edge
        // with getIconGap() 5 before it: 2 + 3 of start padding, moved 3 to the end. Required
        // 20 high, past the row's vertical padding, as IntelliJ centres it in a compact field too.
        Modifier.padding(start = 2.dp)
          .offset(x = 3.dp)
          .requiredSize(20.dp)
          .testTag(JOIN_LINK_REVEAL_TAG),
        size = 20.dp,
        focusable = true,
        inField = true,
      )
    },
  )
}
