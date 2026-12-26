package io.github.safeuq.ideate.client.ssh

import com.hierynomus.sshj.userauth.agent.AgentProxy
import com.hierynomus.sshj.userauth.agent.AuthAgent
import java.io.Closeable
import java.io.IOException
import java.security.MessageDigest
import java.security.PublicKey
import java.security.Security
import java.util.Base64
import java.util.concurrent.TimeUnit
import kotlin.concurrent.thread
import net.schmizz.sshj.DefaultConfig
import net.schmizz.sshj.SSHClient
import net.schmizz.sshj.common.Buffer
import net.schmizz.sshj.common.IOUtils
import net.schmizz.sshj.common.SecurityUtils
import net.schmizz.sshj.connection.channel.direct.DirectConnection
import net.schmizz.sshj.transport.verification.HostKeyVerifier
import net.schmizz.sshj.userauth.UserAuthException
import net.schmizz.sshj.userauth.method.AuthPassword
import net.schmizz.sshj.userauth.method.AuthPublickey
import net.schmizz.sshj.userauth.password.PasswordUtils
import org.bouncycastle.jce.provider.BouncyCastleProvider

/** How Ideate logs in to a host (docs/ssh-connections.md, "Decisions"). */
sealed interface SshLogin {
  data class Password(val password: String) : SshLogin

  /**
   * An OpenSSH private key ("-----BEGIN OPENSSH PRIVATE KEY-----"): Ideate's own or an imported
   * one.
   */
  data class PrivateKey(val privateKey: String, val passphrase: String? = null) : SshLogin

  /**
   * The keys in an ssh-agent, like Gateway's OPEN_SSH mode. [connect] gives the agent (null when
   * there is none) and is called only when this login is tried.
   */
  data class Agent(val connect: () -> AgentProxy?) : SshLogin

  /**
   * OPEN_SSH mode's identity files, read by [load] only when this login is tried: on Android each
   * read is a Termux call, and the agent usually logs in first. Unreadable keys are skipped.
   */
  data class IdentityFiles(val load: () -> List<PrivateKey>) : SshLogin
}

/**
 * Asked about every host key; returns whether to trust it. [KnownHosts] does the usual check;
 * [SshSession.fingerprint] gives what to show the user.
 */
fun interface HostKeyCheck {
  fun accept(host: String, port: Int, key: PublicKey): Boolean
}

/** A command's exit code and output. */
data class ExecResult(val exitCode: Int, val stdout: String, val stderr: String)

/**
 * One SSH connection to a host, over SSHJ (the library JetBrains Gateway uses). Blocking calls; use
 * it off the UI thread.
 */
class SshSession
private constructor(
  private val client: SSHClient,
  val host: String,
  val port: Int,
  private val user: String,
  /** Kept in memory only, for [reopen]: a typed password isn't saved anywhere else. */
  private val logins: List<SshLogin>,
  hostKey: PublicKey,
) : Closeable {
  /**
   * [RemoteHost.origin]: the key this connection's check accepted and the name it logged in with.
   */
  val origin = "ssh:${sha256(hostKey)}:$user"

  /**
   * Runs [command] the way Gateway runs its worker: through the user's login shell, so the PATH and
   * variables of the user's profile apply (Termux sets IDEA_JDK there), with a marker line so that
   * motd and rc-file output before it is dropped.
   */
  fun execInLoginShell(command: String, timeoutSeconds: Long = 30): ExecResult {
    val result =
      exec("\"\$SHELL\" -lc ${shellQuote("echo $OUTPUT_MARKER && $command")}", timeoutSeconds)
    val stdout =
      result.stdout.substringAfter("$OUTPUT_MARKER\n", missingDelimiterValue = result.stdout)
    return result.copy(stdout = stdout)
  }

  /** Runs [command] as the SSH server's exec request (the user's shell with `-c`). */
  fun exec(command: String, timeoutSeconds: Long = 30): ExecResult =
    client.startSession().use { session ->
      val running = session.exec(command)
      var stderr = ""
      val stderrReader =
        thread(name = "ssh-stderr", isDaemon = true) {
          stderr = IOUtils.readFully(running.errorStream).toString(Charsets.UTF_8)
        }
      val stdout = IOUtils.readFully(running.inputStream).toString(Charsets.UTF_8)
      running.join(timeoutSeconds, TimeUnit.SECONDS)
      stderrReader.join(TimeUnit.SECONDS.toMillis(timeoutSeconds))
      ExecResult(
        checkNotNull(running.exitStatus) { "No exit status from '$command' on $host:$port" },
        stdout,
        stderr,
      )
    }

  /** A channel to [remotePort] as seen from the host, e.g. its loopback's 5990. */
  internal fun openChannel(remoteHost: String, remotePort: Int): DirectConnection =
    client.newDirectConnection(remoteHost, remotePort)

  /** [SshPortForwarder] to [remotePort] on the host's loopback. */
  fun forward(
    remotePort: Int,
    remoteHost: String = "127.0.0.1",
    hostKeys: HostKeyCheck,
  ): SshPortForwarder = SshPortForwarder(this, remotePort, remoteHost, hostKeys)

  /** A new connection to the same host with the log-in this one was opened with. */
  internal fun reopen(hostKeys: HostKeyCheck) = open(host, port, user, logins, hostKeys)

  val isConnected: Boolean
    get() = client.isConnected && client.isAuthenticated

  override fun close() = client.close()

  companion object {
    /**
     * Gateway's marker (`REMOTE_EXEC_OUTPUT_MARKER_`), so output parsing matches its worker calls.
     */
    const val OUTPUT_MARKER = "REMOTE_EXEC_OUTPUT_MARKER_"

    /** Gateway's connection check timeout (`gateway.ssh.connection.check.timeout`). */
    const val CONNECT_TIMEOUT_MILLIS = 5_000

    /** SSHJ's own transport timeout, used once connected. */
    private const val TRANSPORT_TIMEOUT_MILLIS = 30_000

    /**
     * How long the host may take to open a channel (SSHJ: 30 s). After a network change the old
     * connection looks alive and never answers; this is how long the project's tunnel waits for it.
     */
    private const val CHANNEL_TIMEOUT_MILLIS = 10_000

    /** Longer than the host key question waits for an answer (SshController: 120 s). */
    private const val HOST_KEY_ANSWER_MILLIS = 130_000

    /** Connects and logs in with [login]; fails with the server's or SSHJ's message. */
    fun open(host: String, port: Int, user: String, login: SshLogin, hostKeys: HostKeyCheck) =
      open(host, port, user, listOf(login), hostKeys)

    /**
     * Connects and tries [logins] in order until the server accepts one, as OpenSSH tries the
     * agent's keys and then the identity files. Fails with the server's or SSHJ's message.
     */
    fun open(
      host: String,
      port: Int,
      user: String,
      logins: List<SshLogin>,
      hostKeys: HostKeyCheck,
    ): SshSession {
      require(host.isNotBlank()) { "No host" }
      require(user.isNotBlank()) { "No user name for $host" }
      require(logins.isNotEmpty()) { "No log-in method for $user@$host" }
      useFullBouncyCastle()
      val client = SSHClient(DefaultConfig())
      var accepted: PublicKey? = null
      client.connectTimeout = CONNECT_TIMEOUT_MILLIS
      client.addHostKeyVerifier(
        object : HostKeyVerifier {
          override fun verify(hostname: String, port: Int, key: PublicKey): Boolean =
            hostKeys.accept(hostname, port, key).also { if (it) accepted = key }

          override fun findExistingAlgorithms(hostname: String, port: Int): List<String> =
            emptyList()
        },
      )
      try {
        // The key exchange waits for [hostKeys], which may ask the user (up to 2 minutes); SSHJ's
        // 30 s transport timeout failed the connection while the question was still open.
        client.transport.timeoutMs = HOST_KEY_ANSWER_MILLIS
        client.connect(host, port)
        client.transport.timeoutMs = TRANSPORT_TIMEOUT_MILLIS
        client.connection.timeoutMs = CHANNEL_TIMEOUT_MILLIS
        var agentFailure: IOException? = null
        var authFailure: UserAuthException? = null
        for (login in logins) {
          // The agent connection used by this login, closed once it is done: through Termux's
          // bridge
          // each open connection keeps a process running there.
          var agent: AgentProxy? = null
          val methods =
            when (login) {
              is SshLogin.Password ->
                listOf(AuthPassword(PasswordUtils.createOneOff(login.password.toCharArray())))
              is SshLogin.PrivateKey ->
                // The only login: its error is the answer. Otherwise a bad key is skipped.
                if (logins.size == 1) listOf(authKey(client, login).getOrThrow())
                else listOfNotNull(authKey(client, login).getOrNull())
              is SshLogin.IdentityFiles ->
                login.load().mapNotNull { authKey(client, it).getOrNull() }
              is SshLogin.Agent ->
                try {
                  login
                    .connect()
                    ?.also { agent = it }
                    ?.let { AuthAgent.fromIdentities(it) }
                    .orEmpty()
                } catch (failure: IOException) {
                  // Try the identity files too; the failure is reported if they don't log in.
                  println("SSH agent unusable: ${failure.message}")
                  agentFailure = failure
                  emptyList()
                }
            }
          if (methods.isEmpty()) {
            agent?.let { runCatching { it.close() } }
            continue
          }
          try {
            client.auth(user, methods)
            println("SSH log-in with ${login.javaClass.simpleName} succeeded")
            val hostKey = checkNotNull(accepted) { "No accepted host key for $host:$port" }
            return SshSession(client, host, port, user, logins, hostKey)
          } catch (failure: UserAuthException) {
            authFailure = failure
          } finally {
            agent?.let { runCatching { it.close() } }
          }
        }
        val agentProblem = agentFailure?.let { "; ssh-agent: ${it.message}" }.orEmpty()
        throw UserAuthException(
          (authFailure?.message ?: "No ssh-agent key and no usable key") + agentProblem,
          agentFailure ?: authFailure,
        )
      } catch (failure: Exception) {
        client.close()
        throw failure
      }
    }

    private fun authKey(client: SSHClient, login: SshLogin.PrivateKey) = runCatching {
      AuthPublickey(
        client.loadKeys(
          login.privateKey,
          null,
          login.passphrase?.let { PasswordUtils.createOneOff(it.toCharArray()) },
        ),
      )
    }

    /** As `ssh-keygen -l` shows it, e.g. `SHA256:nThbg6kXUpJWGl7E1IGOCspRomTxdCARLviKw6E5SY8`. */
    private fun sha256(key: PublicKey): String {
      val blob = Buffer.PlainBuffer().putPublicKey(key).compactData
      val hash = MessageDigest.getInstance("SHA-256").digest(blob)
      return "SHA256:" + Base64.getEncoder().withoutPadding().encodeToString(hash)
    }

    /**
     * The MD5 of the key blob in colon-separated hex, as Gateway's host key question shows it, e.g.
     * `c0:ec:02:38:0b:b6:50:91:f8:91:69:eb:54:91:1b:5a`.
     */
    fun fingerprint(key: PublicKey): String = SecurityUtils.getFingerprint(key)

    /** E.g. `ssh-ed25519`, `ecdsa-sha2-nistp256`, `ssh-rsa`. */
    fun keyType(key: PublicKey): String = net.schmizz.sshj.common.KeyType.fromKey(key).toString()

    /**
     * SSHJ asks the JCA for provider "BC". Android ships a cut-down provider under that name
     * (without X25519 or Ed25519), so SSHJ's key exchange fails there; the full BouncyCastle
     * replaces it. It's added last: SSHJ asks for it by name, and lookups by algorithm (the TLS
     * connection's) keep finding the JDK's or Android's providers first.
     */
    @Synchronized
    private fun useFullBouncyCastle() {
      if (Security.getProvider("BC") is BouncyCastleProvider) return
      Security.removeProvider("BC")
      Security.addProvider(BouncyCastleProvider())
    }

    /** POSIX single quotes: `it's` becomes `'it'\''s'`. */
    fun shellQuote(text: String): String = "'" + text.replace("'", "'\\''") + "'"
  }
}
