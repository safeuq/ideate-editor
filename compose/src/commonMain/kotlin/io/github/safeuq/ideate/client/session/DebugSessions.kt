package io.github.safeuq.ideate.client.session

import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

/** The `XDebugSessionDto` of a `ProcessStarted` event; null for the other session events. */
internal fun startedDebugSession(event: JsonElement): JsonElement? =
  event.jsonObject
    .takeIf {
      it.getValue("type").jsonPrimitive.content.endsWith(".ProcessStarted")
    }
    ?.getValue("sessionDto")

/** What the status bar says about a debug [session] (`XDebugSessionDto`), e.g. for "Main". */
internal fun debugSessionNotice(session: JsonElement): String {
  val name = session.jsonObject.getValue("sessionName").jsonPrimitive.content
  return "Debugging $name. Ideate can't show debug sessions yet"
}
