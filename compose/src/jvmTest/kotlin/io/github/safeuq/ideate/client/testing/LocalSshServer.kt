package io.github.safeuq.ideate.client.testing

import io.github.safeuq.ideate.client.connect.SshSetup
import io.github.safeuq.ideate.client.ssh.HostKeyCheck
import io.github.safeuq.ideate.client.ssh.KnownHosts
import io.github.safeuq.ideate.client.ssh.LoginMethod
import io.github.safeuq.ideate.client.ssh.RemoteHost
import io.github.safeuq.ideate.client.ssh.SecretNames
import io.github.safeuq.ideate.client.ssh.SshHostEntry
import io.github.safeuq.ideate.client.ssh.SshKeys
import io.github.safeuq.ideate.client.ssh.SshLogin
import io.github.safeuq.ideate.client.ssh.SshPortForwarder
import io.github.safeuq.ideate.client.ssh.SshSession
import java.io.Closeable
import java.io.File
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import java.nio.file.attribute.PosixFilePermissions
import java.util.concurrent.TimeUnit
import kotlin.concurrent.thread
import kotlin.io.path.createTempDirectory
import kotlin.io.path.setPosixFilePermissions
import kotlin.test.assertEquals
import org.junit.jupiter.api.Assumptions.assumeTrue

/**
 * A real `sshd` on a free port of this computer, with keys and settings of its own (the user's
 * `~/.ssh` isn't read), and a server behind it that answers each line with the same line. The test
 * is skipped where there is no `sshd`.
 */
internal class LocalSshServer : Closeable {
  private val folder = createTempDirectory("ideate-sshd").toFile()
  // On 127.0.0.1, where the tests connect: macOS lets another program take the same port there when
  // this socket listens on all addresses (issue 545).
  private val port = loopbackSocket().use { it.localPort }
  private val login = SshKeys.generateEd25519("Ideate test")
  private val knownHostsText = MemoryText()
  private val knownHosts = KnownHosts(knownHostsText)
  private var server: Process? = null
  private var forwarder: SshPortForwarder? = null
  private var session: SshSession? = null

  /** The backend's stand-in. */
  private val echo = loopbackSocket()

  init {
    assumeTrue(File(SSHD).canExecute(), "No $SSHD")
    thread(isDaemon = true) {
      while (true) {
        val accepted = runCatching { echo.accept() }.getOrNull() ?: break
        thread(isDaemon = true) {
          runCatching { accepted.use { it.getInputStream().copyTo(it.getOutputStream()) } }
        }
      }
    }
    changeHostKey()
    acceptLogins(true)
    start()
  }

  fun changeHostKey() = secret("host-key", SshKeys.generateEd25519("host").privateKey)

  fun acceptLogins(accept: Boolean) =
    secret("authorized", if (accept) login.publicKey + "\n" else "")

  fun stopEcho() = echo.close()

  override fun close() {
    forwarder?.close()
    session?.close()
    stop()
    echo.close()
    folder.deleteRecursively()
  }

  /** A working forward to the echo server. */
  fun forward(): SshPortForwarder {
    val opened = forward(echo.localPort)
    assertEquals("ready", askOnce(opened.localPort, "ready"))
    // sshd starts more than one process for a connection.
    do {
      val before = connections()
      Thread.sleep(200)
    } while (connections() != before)
    return opened
  }

  /** A forward to [remotePort] of this computer, e.g. a backend's. */
  fun forward(remotePort: Int): SshPortForwarder {
    val opened =
      SshSession.open(
        "127.0.0.1",
        port,
        System.getProperty("user.name"),
        SshLogin.PrivateKey(login.privateKey),
      ) { host, port, key ->
        knownHosts.trust(host, port, key)
        true
      }
    session = opened
    val known = HostKeyCheck { host, port, key ->
      knownHosts.check(host, port, key) == KnownHosts.Verdict.KNOWN
    }
    return opened.forward(remotePort, hostKeys = known).also { forwarder = it }
  }

  /** This server as a saved host of the SSH page, which [remoteHost] answers for. */
  fun asHost(remoteHost: RemoteHost): Pair<SshHostEntry, SshSetup> {
    // Trusts the host key.
    forward(echo.localPort).close()
    val entry =
      SshHostEntry(
        "test",
        "127.0.0.1",
        port,
        System.getProperty("user.name"),
        LoginMethod.KEY_FILE,
      )
    val secrets = MemorySecrets()
    secrets.write(SecretNames.key(entry), login.privateKey)
    return entry to
      SshSetup(
        hosts = MemoryText(),
        knownHosts = knownHostsText,
        hiddenProjects = MemoryText(),
        secrets = secrets,
        openSsh = { null },
        remoteHostFor = { session ->
          object : RemoteHost by remoteHost {
            override val origin = session.origin
          }
        },
        deviceName = "desktop",
      )
  }

  /** [SshSession.origin] of a new connection. */
  fun origin(): String {
    forward(echo.localPort).close()
    return session!!.use { it.origin }
  }

  fun askOnce(port: Int, line: String) = Socket("127.0.0.1", port).use { it.ask(line) }

  /** The answer to [line]; null when the tunnel was closed instead. */
  fun Socket.ask(line: String): String? {
    runCatching { getOutputStream().write("$line\n".toByteArray()) }
    return answer()
  }

  fun Socket.answer(): String? {
    soTimeout = 25_000
    return try {
      getInputStream().bufferedReader().readLine()
    } catch (closed: java.net.SocketTimeoutException) {
      throw AssertionError("neither answered nor closed", closed)
    } catch (_: java.io.IOException) {
      null
    }
  }

  private fun secret(name: String, text: String) {
    val file = File(folder, name)
    file.writeText(text)
    file.toPath().setPosixFilePermissions(PosixFilePermissions.fromString("rw-------"))
  }

  fun start() {
    File(folder, "config")
      .writeText(
        """
        Port $port
        ListenAddress 127.0.0.1
        HostKey ${folder.path}/host-key
        AuthorizedKeysFile ${folder.path}/authorized
        PidFile none
        StrictModes no
        PasswordAuthentication no
        KbdInteractiveAuthentication no
        """
          .trimIndent() + "\n",
      )
    server =
      ProcessBuilder(SSHD, "-D", "-e", "-f", "${folder.path}/config")
        .redirectErrorStream(true)
        .redirectOutput(File(folder, "log"))
        .start()
    val deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(10)
    while (runCatching { Socket("127.0.0.1", port).close() }.isFailure) {
      check(System.nanoTime() < deadline) { "sshd didn't start: ${File(folder, "log").readText()}" }
      Thread.sleep(20)
    }
    // The probe's own process.
    while (connections().isNotEmpty() && System.nanoTime() < deadline) Thread.sleep(20)
  }

  fun stop() {
    val running = server ?: return
    val all = connections() + running.toHandle()
    all.forEach { it.destroyForcibly() }
    running.waitFor(10, TimeUnit.SECONDS)
  }

  /** The processes that serve the open connections. */
  fun connections(): List<ProcessHandle> = server!!.descendants().toList()

  fun endConnections() =
    connections().forEach {
      it.destroyForcibly()
      it.onExit().get(10, TimeUnit.SECONDS)
    }

  fun signal(name: String, process: ProcessHandle) {
    ProcessBuilder("kill", "-$name", "${process.pid()}").start().waitFor()
  }

  private companion object {
    const val SSHD = "/usr/sbin/sshd"
  }

  private fun loopbackSocket() = ServerSocket(0, 50, InetAddress.getByName("127.0.0.1"))
}
