package io.github.safeuq.ideate.client.desktop

import java.io.BufferedReader
import java.io.Writer
import java.net.URI
import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpResponse
import java.net.http.HttpTimeoutException
import java.nio.file.Files
import java.nio.file.Path
import java.time.Duration
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

/** `./gradlew :desktop:agentWindowMcp`: the `ideate-window` MCP server over stdio. */
fun main() {
  val portFile =
    Path.of(
      requireNotNull(System.getProperty("ideate.agent.mcp.portFile")) {
        "ideate.agent.mcp.portFile is not set; run ./gradlew :desktop:agentWindowMcp"
      },
    )
  AgentWindowBridge(portFile).run(System.`in`.bufferedReader(), System.out.writer())
}

/**
 * Stdio MCP in front of the app's HTTP agent MCP server, the way Compose Hot Reload's
 * `hotMcpServer` finds the app through `main.pid`: the app writes its port into [portFile], and
 * every `tools/call` reads it again and is forwarded to `http://127.0.0.1:<port>/mcp`. Every other
 * message is answered here by an [AgentMcpServer] with no window, so the tool list is there before
 * the app starts.
 */
class AgentWindowBridge(private val portFile: Path) {
  private val localServer = AgentMcpServer()
  private val httpClient = HttpClient.newHttpClient()

  fun run(input: BufferedReader, output: Writer) {
    for (line in input.lineSequence()) {
      if (line.isBlank()) continue
      val reply =
        try {
          val message = Json.parseToJsonElement(line).jsonObject
          if (message["method"]?.jsonPrimitive?.contentOrNull == "tools/call") {
            forward(line, message["id"] ?: JsonNull)
          } else {
            localServer.handle(line)
          }
        } catch (failure: Exception) {
          System.err.println("agentWindowMcp: cannot handle $line: $failure")
          localServer.handle(line)
        }
      if (reply != null) output.write(reply.replace("\n", "") + "\n")
      output.flush()
    }
  }

  private fun forward(line: String, id: JsonElement): String =
    try {
      val (port, processId) =
        Files.readString(portFile).trim().split(" ").let { it[0].toInt() to it[1].toLong() }
      check(ProcessHandle.of(processId).isPresent) { "the app (process $processId) has exited" }
      val httpRequest =
        HttpRequest.newBuilder(URI("http://127.0.0.1:$port/mcp"))
          .timeout(ANSWER_TIMEOUT)
          .header("Content-Type", "application/json")
          .POST(HttpRequest.BodyPublishers.ofString(line))
          .build()
      httpClient.send(httpRequest, HttpResponse.BodyHandlers.ofString()).body()
    } catch (timeout: HttpTimeoutException) {
      // The app is up but its event thread doesn't answer; one stuck call must not stop the loop.
      System.err.println("agentWindowMcp: no answer: $timeout")
      toolError(id, NO_ANSWER)
    } catch (failure: Exception) {
      // Soft path: no port file, one left by an app that exited (dead process id, refused
      // connection), or one caught half-written. The agent gets a tool error it can act on instead
      // of a dead MCP server.
      System.err.println("agentWindowMcp: the app is not reachable: $failure")
      toolError(id, NOT_RUNNING)
    }

  private fun toolError(id: JsonElement, text: String) =
    """{"jsonrpc":"2.0","id":$id,"result":{"content":[{"type":"text","text":"$text"}],"isError":true}}"""

  companion object {
    val ANSWER_TIMEOUT: Duration = Duration.ofSeconds(30)
    const val NO_ANSWER = "The Ideate app didn't answer within 30 seconds; its window may be stuck"
    const val NOT_RUNNING =
      "The Ideate app isn't running in this worktree; start it with ./gradlew :desktop:hotRunAgentAsync"
  }
}
