package io.github.safeuq.ideate.client.session

import com.jetbrains.rd.ide.model.FleetTransportMessage
import com.jetbrains.rd.ide.model.fleetRpcModel
import io.github.safeuq.ideate.client.testing.FakeBackend
import java.util.concurrent.CopyOnWriteArrayList
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonObject

/**
 * Bug: https://github.com/safeuq/ideate-editor/issues/906
 *
 * Messages of the backend can hold the name of an account: the log has the method and the kind of
 * error, not the text.
 */
class FleetRpcLogTest {
  /** Bug: https://github.com/safeuq/ideate-editor/issues/906 */
  @Test
  fun noTextOfAMessageIsLogged() =
    FakeBackend().use { fakeBackend ->
      val log = CopyOnWriteArrayList<String>()
      val sent = CopyOnWriteArrayList<String>()
      fakeBackend.backend { protocol ->
        protocol.fleetRpcModel.outgoing.advise(protocol.lifetime) { sent += it.message }
      }
      fakeBackend.connection.attach(fakeBackend.connection.lifetime, {}) { protocol ->
        FleetRpc(
            protocol.fleetRpcModel,
            fakeBackend.connection.lifetime,
            fakeBackend.connection.scheduler!!,
            { 0 },
            log::add,
          )
          .call("some.Service", "someMethod", JsonObject(emptyMap()))
      }
      fakeBackend.settle()
      val call =
        sent
          .map { Json.parseToJsonElement(it).jsonObject.getValue("payload").jsonPrimitive.content }
          .map { Json.parseToJsonElement(it).jsonObject }
          .single { it["method"]?.jsonPrimitive?.content == "someMethod" }
      val failure = buildJsonObject {
        put("type", "call_failure")
        put("requestId", call.getValue("requestId"))
        putJsonObject("error") { put("requestError", "no entry for $ACCOUNT") }
      }
      val envelope = buildJsonObject {
        put("type", "envelope")
        put("payload", failure.toString())
      }
      val messages =
        listOf("$ACCOUNT {", """{"type": "opened", "address": "$ACCOUNT"}""", envelope.toString())
      fakeBackend.backend { protocol ->
        messages.forEach { protocol.fleetRpcModel.incoming.fire(FleetTransportMessage(it)) }
      }
      fakeBackend.settle()
      assertEquals(3, log.size, "$log")
      assertTrue(log.none { ACCOUNT in it }, "$log")
      assertEquals("Fleet RPC call someMethod failed: requestError", log.last())
    }

  private companion object {
    const val ACCOUNT = "made-up-account"
  }
}
