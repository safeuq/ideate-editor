package io.github.safeuq.ideate.client.session

import com.jetbrains.rd.ide.model.RdDocumentVersion
import com.jetbrains.rd.ide.model.RdFileEditorCompositeId
import com.jetbrains.rd.ide.model.RdFileIdNew
import com.jetbrains.rd.ide.model.RdProjectId
import fleet.rpc.RemoteApi
import fleet.rpc.RemoteApiDescriptor
import fleet.rpc.client.proxy.ServiceProxy
import fleet.rpc.core.InstanceId
import fleet.util.UID
import io.github.safeuq.ideate.client.kernel.JsonWithFlows
import io.github.safeuq.ideate.client.testing.FakeBackend
import io.github.safeuq.ideate.client.testing.addSolution
import io.github.safeuq.ideate.client.testing.answerFileOpen
import io.github.safeuq.ideate.client.testing.openDocument
import io.github.safeuq.ideate.client.testing.setCompositeEditor
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals
import kotlin.test.assertNotNull
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.cancel
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.launch
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonObject

/**
 * How a [ClientSession] ties [BreakpointMoves] to its editors, its state and the debugger's
 * services: `breakpointMoves`, `moveBreakpoints` and `followBreakpoint`.
 */
class BreakpointMovesSessionTest {
  private val fakeBackend = FakeBackend()
  private val path = "/home/demo/Main.java"
  private var text = "int a;\nint b;\nint c;\nint d;\n"
  private val breakpointId = JsonPrimitive("b1")
  private val key = breakpointId.toString()
  private lateinit var session: ClientSession

  /** What the backend sends in the breakpoint's `state` flow. */
  private val states = Channel<JsonWithFlows>(Channel.UNLIMITED)

  private class Call(val method: String, val arguments: List<Any?>) {
    val answer = CompletableDeferred<Any?>()
  }

  /** The calls that move or remove a breakpoint; the test answers them. */
  private val calls = LinkedBlockingQueue<Call>()
  private val removed = CopyOnWriteArrayList<Any?>()

  private val services =
    object : ServiceProxy {
      override fun <A : RemoteApi<*>> proxy(
        remoteApiDescriptor: RemoteApiDescriptor<A>,
        route: UID,
        instanceId: InstanceId,
      ): A = remoteApiDescriptor.clientStub { method, arguments ->
        when (method) {
          "initialize" -> Unit
          "getBreakpoints" -> initialBreakpoints()
          "setLine",
          "updatePosition" -> Call(method, arguments.toList()).also(calls::add).answer.await()
          "removeBreakpoint" -> removed += arguments.single()
          // The rest isn't asked for here.
          else -> awaitCancellation()
        }
      }
    }

  @AfterTest fun closeBackend() = fakeBackend.close()

  private fun json(text: String): JsonElement = Json.parseToJsonElement(text)

  private fun state(line: Int, requestId: Long, enabled: Boolean = true) =
    """{"requestId":$requestId,"enabled":$enabled,"isTemporary":false,
      "lineBreakpointInfo":{"fileUrl":"file://$path","line":$line}}"""

  private fun initialBreakpoints() =
    JsonWithFlows(
      json(
        """{"initialBreakpoints":[{"id":$breakpointId,"typeId":"java-line",
          "initialState":${state(line = 1, requestId = 0)},"state":"states"}]}""",
      ),
      mapOf("states" to states.receiveAsFlow()),
    )

  /** The project with [path] open, the caret at its start and a breakpoint on `int b;`. */
  private fun open() {
    lateinit var project: RdProjectId
    lateinit var composite: RdFileEditorCompositeId
    fakeBackend.backend { protocol ->
      val solution = protocol.addSolution(1, "/home/demo")
      solution.isLoaded.set(true)
      project = solution.projectId
      composite = protocol.answerFileOpen(project, path, 7, 24)
    }
    fakeBackend.settle()
    session = fakeBackend.session("/home/demo", initialFile = path, services = services)
    fakeBackend.settle()
    fakeBackend.backend { protocol ->
      protocol.openDocument(
        project,
        path,
        text,
        fileId = RdFileIdNew(7, 7, 0),
        withCaret = true,
      )
      protocol.setCompositeEditor(composite, 24)
    }
    fakeBackend.settle()
    waitFor("the breakpoint") { shown()?.line == 1 }
  }

  private fun shown() = session.state.value.breakpoints.breakpoints[key]

  /** The services' answers come on threads of their own, which `settle` doesn't wait for. */
  private fun waitFor(what: String, met: () -> Boolean) {
    val deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(5)
    while (!met()) {
      check(System.nanoTime() < deadline) { "Waited 5 s for $what" }
      Thread.sleep(5)
    }
  }

  private fun nextCall(): Call =
    assertNotNull(calls.poll(5, TimeUnit.SECONDS), "The backend wasn't told")

  private fun send(state: String) {
    states.trySend(JsonWithFlows(json(state), emptyMap())).getOrThrow()
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/719
   *
   * Enter above a breakpoint moves it at once and tells the backend, with the version of the text
   * the line is in. A refused line is sent again. The backend's older state changes what it says,
   * but not the line; a newer one does.
   */
  @Test
  fun aBreakpointMovesWithTheTextAndTheBackendIsTold() {
    open()
    session.type('\n')
    fakeBackend.settle()
    assertEquals(2, shown()?.line)

    val move = nextCall()
    assertEquals("setLine", move.method)
    val (id, requestId, line, version) = move.arguments
    assertEquals(listOf<Any?>(breakpointId, 2), listOf(id, line))
    val before = Breakpoints.patchVersion(RdDocumentVersion(0, 0))
    assertNotEquals(before["version"], (version as JsonElement).jsonObject["version"])

    send(state(line = 1, requestId = 0, enabled = false))
    waitFor("the older state") { shown()?.enabled == false }
    assertEquals(2, shown()?.line)

    move.answer.complete(false)
    val again = nextCall()
    assertEquals(move.arguments, again.arguments)
    again.answer.complete(true)

    send(state(line = 5, requestId = (requestId as Long) + 1))
    waitFor("the newer state") { shown()?.line == 5 }
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/719
   *
   * An edit in a line above that keeps the lines tells the backend that the text changed.
   */
  @Test
  fun aBreakpointThatStaysOnItsLineIsToldToo() {
    open()
    session.type('x')
    fakeBackend.settle()
    assertEquals("updatePosition", nextCall().method)
    assertEquals(1, shown()?.line)
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/719
   *
   * A breakpoint goes with its deleted line, here and in the backend.
   */
  @Test
  fun aBreakpointGoesWithItsDeletedLine() {
    open()
    session.moveCaret(text.indexOf("int b;"))
    session.deleteLine()
    fakeBackend.settle()
    assertEquals(null, shown())
    waitFor("the backend to be told") { removed.toList() == listOf<Any?>(breakpointId) }
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/927
   *
   * Lines typed above a breakpoint are shown together, and it moves in the very state that has
   * them: before, it stood on another line for a moment, at the end of a file on none.
   */
  @Test
  fun aBreakpointMovesInTheStateWithTheText() {
    open()
    session.moveCaret(text.indexOf("int b;"))
    fakeBackend.settle()
    val linesOfIt = CopyOnWriteArrayList<String?>()
    val watching = CoroutineScope(Dispatchers.Unconfined)
    watching.launch {
      session.state.collect { state ->
        val lines = state.editors.single().text.lines()
        state.breakpoints.breakpoints[key]?.let { linesOfIt += lines.getOrNull(it.line) }
      }
    }
    fakeBackend.client { repeat(6) { session.key(EditorKey.ENTER) } }
    fakeBackend.settle()
    watching.cancel()
    assertEquals(7, shown()?.line)
    assertEquals(setOf<String?>("int b;"), linesOfIt.toSet())
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/927
   *
   * The same on the file's last line: no state has the breakpoint behind the end of its text.
   */
  @Test
  fun aBreakpointOnTheLastLineIsNeverBehindTheText() {
    text = "int a;\nint b;"
    aBreakpointMovesInTheStateWithTheText()
  }
}
