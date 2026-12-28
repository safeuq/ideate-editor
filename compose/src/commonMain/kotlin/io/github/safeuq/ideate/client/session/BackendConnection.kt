package io.github.safeuq.ideate.client.session

import com.intellij.platform.split.protocol.DefaultSplitMarshallersProvider
import com.jetbrains.codeWithMe.model.portForwardingModel
import com.jetbrains.ide.model.highlighterRegistration.ColorsSchemeModel
import com.jetbrains.ide.model.highlighterRegistration.DefaultRegistryModel
import com.jetbrains.ide.model.highlighterRegistration.HighlightSeverityModel
import com.jetbrains.ide.model.highlighterRegistration.highlighterRegistrationHostModel
import com.jetbrains.rd.framework.IMarshaller
import com.jetbrains.rd.framework.IProtocol
import com.jetbrains.rd.framework.IdKind
import com.jetbrains.rd.framework.Identities
import com.jetbrains.rd.framework.MarshallersProvider
import com.jetbrains.rd.framework.Protocol
import com.jetbrains.rd.framework.RdId
import com.jetbrains.rd.framework.Serializers
import com.jetbrains.rd.framework.base.WireBase
import com.jetbrains.rd.ide.model.BasicIdeRootMarshallersProvider
import com.jetbrains.rd.ide.model.RdRetryTimestamp
import com.jetbrains.rd.ide.model.asyncActionsModel
import com.jetbrains.rd.ide.model.fleetRpcModel
import com.jetbrains.rd.util.lifetime.Lifetime
import com.jetbrains.rd.util.lifetime.LifetimeDefinition
import com.jetbrains.rd.util.reactive.IScheduler
import com.jetbrains.rd.util.reactive.Property
import com.jetbrains.rd.util.threading.SingleThreadScheduler
import io.github.safeuq.ideate.client.connection.ClientCertificate
import io.github.safeuq.ideate.client.connection.Connection
import io.github.safeuq.ideate.client.connection.JoinLink
import io.github.safeuq.ideate.client.connection.SplitWire
import io.github.safeuq.ideate.client.session.terminal.RunningShells
import java.io.IOException
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlin.concurrent.thread
import kotlin.concurrent.timer
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject

/**
 * The connection to a backend and its rd protocol. The backend lists every open project on it
 * (`solutionModel.solutions`), so it is to be shared by the sessions of all open projects
 * (docs/plans/shared-connection.md); for now each [ClientSession] makes its own.
 */
class BackendConnection(
  private val link: JoinLink,
  /** A stored identity to use [link]'s join token again; null makes a new one. */
  private val identity: ClientCertificate?,
  /** False while the app is in the background; the wire checks nothing then (SplitWire). */
  private val inForeground: () -> Boolean,
  private val log: (String) -> Unit,
) {
  private val lifetimeDefinition = LifetimeDefinition()

  /** Ends with the connection; everything bound to the protocol hangs off it. */
  val lifetime: Lifetime = lifetimeDefinition

  /** The rd thread's scheduler; null until [open] has connected. */
  @Volatile
  var scheduler: IScheduler? = null
    private set

  /**
   * This client's id as the backend knows it, e.g. `F4A9…0AE9-1797403784407`: the
   * `UNIQUE_IDENTIFIER` of the certificate the backend accepted ([ClientCertificate.clientId]),
   * which the backend takes as the connection's `ClientId`. JetBrains Client puts it in the text
   * controls it makes itself (`KernelAwareTextControlId.clientId`). Null until [open] or [openOn].
   */
  @Volatile
  var clientId: String? = null
    private set

  @Volatile private var protocol: IProtocol? = null
  @Volatile private var splitWire: SplitWire? = null

  /**
   * True while the connection is down and the wire tries to get a new one (`IWire.connected` in
   * JetBrains Client); false before the first connection. Changes on the rd thread.
   */
  val disconnected = Property(false)

  /**
   * The files with edits the backend never confirmed, e.g. `Main.java`, once the connection is lost
   * for good.
   */
  @Volatile
  var lostFiles: List<UnconfirmedFile> = emptyList()
    private set

  /**
   * Hears of edits that waited for the user's answer about a file outside the project and can't go
   * to the backend; called on the rd thread.
   */
  @Volatile internal var editsRefused: (UnconfirmedFile) -> Unit = {}

  private val unconfirmedEdits =
    java.util.concurrent.CopyOnWriteArrayList<() -> List<UnconfirmedFile>>()
  private val lostListeners = java.util.concurrent.CopyOnWriteArrayList<(Throwable) -> Unit>()

  // The rest is touched only on the rd thread, and is the same for every session on the
  // connection.

  /** The last id of the request sequence all sessions share (`RdRequestHolder.requestId`). */
  var requestIds = 0L

  /** The backend's retry timestamp for that sequence. */
  var retryTimestamp = RdRetryTimestamp(0, 0)

  /** The ids of the client's editing commands: one chain for all editors of all projects. */
  val commands = CommandChain()
  private var factoryIds = 0

  /**
   * An id for one project's main toolbar (`AsyncActionUpdateRequest.factoryId`): the backend keeps
   * a toolbar's components by it, so with one id for two projects the first project's widget button
   * became the second's (seen 2026-11-24).
   */
  fun nextFactoryId(): Int = ++factoryIds

  /**
   * The debug sessions of every project shown here, by project id: a project can be closed from
   * another one's window.
   */
  internal val debugSessions = ConcurrentHashMap<String, DebugSessions>()

  /** The session whose project kernel holds the connection's `RemoteTopicApi` subscription. */
  var remoteTopicsOwner: ClientSession? = null

  /** Every installed editor scheme the backend has sent, by name. */
  val schemes = mutableMapOf<String, ColorsSchemeModel>()

  /** The severities the backend sent last (it sends the whole list once). */
  var severities: List<HighlightSeverityModel> = emptyList()
    private set

  private var registry: DefaultRegistryModel? = null

  /**
   * The highlighter registry, set on the protocol by the first session that asks: a second `set`
   * would take the schemes away from the first.
   */
  fun registry(protocol: IProtocol): DefaultRegistryModel =
    registry
      ?: DefaultRegistryModel().also { created ->
        registry = created
        protocol.highlighterRegistrationHostModel.registry.set(created)
        created.colorsScheme.advise(lifetime) { scheme -> schemes[scheme.name] = scheme }
        created.severities.advise(lifetime) { severities = it }
      }

  /** The backend's dynamic action ids in use, by all projects shown here. */
  internal val backendActionIds = BackendActionIds()

  /** The options on the backend's Settings pages, for its searches. */
  internal val searchableOptions =
    SearchableOptionsProvider(
      lifetime,
      onRd = { action -> scheduler?.queueUnlessStopped(log) { action() } },
      log = { log(it) },
    )

  /** The ports the backend forwards to this machine, for the connection. */
  internal val portForwarding = PortForwards(log)

  /** The answers to the backend's requests for saved passwords. */
  internal val savedPasswords =
    SavedPasswords(lifetime, link.fingerprint, link.origin, PasswordAccess.newStore(), log)

  /** IJent on the backend's machine, deployed once per connection. */
  internal val backendMachine = BackendMachine(lifetime, log)

  private var fleet: FleetRpc? = null

  /** The Fleet RPC channel, one for the connection. */
  fun fleet(protocol: IProtocol): FleetRpc =
    fleet
      ?: FleetRpc(
          protocol.fleetRpcModel,
          lifetime,
          requireNotNull(scheduler) { "The connection has no rd scheduler yet" },
          { if (requestIds == 0L) -1 else requestIds },
          log,
        )
        .also { fleet = it }

  private val completionHandlers = mutableListOf<(JsonObject) -> Unit>()
  private var completionSubscribed = false

  /**
   * The connection's one `commandFlow` of the completion service. The backend keeps one per client
   * and closes the earlier one when a second is opened, so every project's completion sends here.
   */
  val completionCommands: FleetRpc.OutgoingStream by lazy {
    requireNotNull(fleet) { "The Fleet RPC channel is made before completion" }
      .openStream(COMPLETION_SERVICE, "commandFlow", "commands")
  }

  /**
   * Completion's `responseFlow`, which the backend keeps once per client: subscribed by the first
   * project's completion, and every element goes to each project's [handler] until
   * [sessionLifetime] ends (a handler ignores what is not its own).
   */
  fun completionResponses(sessionLifetime: Lifetime, handler: (JsonObject) -> Unit) {
    completionHandlers += handler
    sessionLifetime.onTermination { completionHandlers -= handler }
    if (completionSubscribed) return
    completionSubscribed = true
    requireNotNull(fleet) { "The Fleet RPC channel is made before completion" }
      .subscribe(COMPLETION_SERVICE, "responseFlow", JsonObject(emptyMap())) { element ->
        completionHandlers.toList().forEach { it(element.jsonObject) }
      }
  }

  /** [files] tells which files have unconfirmed edits; called on the rd thread. */
  fun unconfirmedEdits(sessionLifetime: Lifetime, files: () -> List<UnconfirmedFile>) {
    unconfirmedEdits += files
    sessionLifetime.onTermination { unconfirmedEdits -= files }
  }

  /**
   * For a session that joins a connection another session opened: [onReady] with the protocol on
   * the rd thread, and [onLost] when the wire fails or closes, until [sessionLifetime] ends.
   */
  fun attach(
    sessionLifetime: Lifetime,
    onLost: (Throwable) -> Unit,
    onReady: (IProtocol) -> Unit,
  ) {
    val ready = requireNotNull(protocol) { "The connection is not open yet; nothing to attach to" }
    val rdScheduler = requireNotNull(scheduler) { "The connection has no rd scheduler yet" }
    lostListeners += onLost
    sessionLifetime.onTermination { lostListeners -= onLost }
    rdScheduler.queue { onReady(ready) }
  }

  /**
   * Connects and blocks until the backend has accepted: then [onAccepted] with the identity it
   * accepted, on the calling thread, and [onReady] with the protocol on the rd thread. [onLost]
   * when the wire fails or closes later.
   */
  fun open(
    onAccepted: (ClientCertificate) -> Unit,
    onLost: (Throwable) -> Unit,
    onReady: (IProtocol) -> Unit,
  ) {
    val certificate =
      identity ?: ClientCertificate.create(link, System.getProperty("user.name") ?: "android")
    val connection = Connection.open(link, certificate, log)
    onAccepted(certificate)
    val wire =
      SplitWire(
        connection,
        inForeground,
        // The client keeps 100 MB; a phone's heap is too small for that (docs/deviations.md D29).
        minOf(SplitWire.UNCONFIRMED_LIMIT_BYTES, Runtime.getRuntime().maxMemory() / 8),
        resume = { received -> Connection.open(link, certificate, log, received) },
      ) { failure ->
        connectionLost(failure ?: IllegalStateException("Connection closed"), onLost)
      }
    splitWire = wire
    lifetime.onTermination { wire.terminate() }
    openOn(
      wire,
      SingleThreadScheduler(lifetime, "rd"),
      certificate.clientId,
      onReady,
      started = wire::start,
    )
  }

  /**
   * The client's rd protocol on [wire] for the client [clientId], with no socket: [open] passes the
   * [SplitWire], a test the client side of a fake backend (docs/plans/protocol-replay-tests.md,
   * phase 1). [started] runs on the calling thread right after the protocol is made, before
   * [scheduler] and the protocol are set: [open] starts its wire there, in the order it always had.
   * Then [onReady] with the protocol on [rdScheduler].
   */
  internal fun openOn(
    wire: WireBase,
    rdScheduler: IScheduler,
    clientId: String,
    onReady: (IProtocol) -> Unit,
    started: () -> Unit = {},
  ) {
    this.clientId = clientId
    val protocol =
      Protocol(
        "ThinClient",
        Serializers(ProtocolMarshallers),
        Identities(IdKind.Client),
        rdScheduler,
        wire,
        lifetime,
      )
    started()
    scheduler = rdScheduler
    this.protocol = protocol
    var wasConnected = false
    wire.connected.advise(lifetime) { connected ->
      rdScheduler.queueUnlessStopped(log) {
        wasConnected = wasConnected || connected
        disconnected.set(wasConnected && !connected)
      }
    }
    rdScheduler.queue {
      // As FrontendPortForwardingListener: bound when the connection is, before anything asks the
      // backend to forward a port (docs/plans/ijent.md, step 1).
      portForwarding.bindModel(lifetime, protocol.portForwardingModel)
      sendActionUpdates(protocol, rdScheduler)
      onReady(protocol)
    }
  }

  private fun sendActionUpdates(protocol: IProtocol, rdScheduler: IScheduler) {
    val registered = protocol.asyncActionsModel.syncRegisteredActions
    val timer =
      timer("dynamic actions", daemon = true, period = BackendActionIds.UPDATE_MILLIS) {
        rdScheduler.queueUnlessStopped(log) {
          backendActionIds.drainDynamicActionUpdates()?.let(registered::fire)
        }
      }
    lifetime.onTermination { timer.cancel() }
  }

  private fun unconfirmedFiles() =
    unconfirmedEdits
      .flatMap { it() }
      // A tab and a Unified diff can both have some of the same file.
      .distinctBy { it.path to it.oldestRequest }

  /**
   * The files with unconfirmed edits now, to [answer] on the rd thread; none once the connection
   * has ended.
   */
  internal fun askUnconfirmedEdits(answer: (List<UnconfirmedFile>) -> Unit) {
    val queued = scheduler?.queueUnlessStopped(log) { answer(unconfirmedFiles()) }
    if (queued != true) answer(emptyList())
  }

  /** Waits for what is queued on the rd thread, e.g. a session's last save. Not on that thread. */
  internal fun finishQueued() {
    val done = CountDownLatch(1)
    if (scheduler?.queueUnlessStopped(log, done::countDown) == true)
      done.await(FINISH_QUEUED_MS, TimeUnit.MILLISECONDS)
  }

  /** Keeps [lostFiles] and tells every session. */
  internal fun connectionLost(cause: Throwable, onLost: (Throwable) -> Unit) {
    val tell = {
      onLost(cause)
      lostListeners.forEach { it(cause) }
    }
    // On the rd thread, where the edits are; with that stopped the session ended on purpose.
    val queued =
      scheduler?.queueUnlessStopped(log) {
        lostFiles = unconfirmedFiles()
        tell()
      }
    if (queued != true) tell()
  }

  /** Ends the tries to get the connection back: from here on it is lost, as [open]'s `onLost`. */
  fun giveUp() {
    splitWire?.close(IOException("No connection to IDE Backend"))
  }

  /**
   * Ends the connection. Callers are on the UI thread (Back, a reconnect replacing a session), but
   * ending the lifetime makes rd send each model's last state through the wire
   * (`RdExtBase.sendState` → `SplitWire.send`), and Android refuses network use on the main thread
   * (`NetworkOnMainThreadException`, seen on Back). So it ends on a thread of its own, after the
   * terminals' shells ([RunningShells.end]): what ends them goes through this connection. While it
   * is down nothing can end them, and they go on running.
   */
  fun close() {
    thread(name = "client-session-stop", isDaemon = true) {
      finishQueued()
      if (!disconnected.value) backendMachine.outcome.getNow(null)?.shells?.end()
      lifetimeDefinition.terminate()
    }
  }

  /** The app quits while [close] still waits for a shell: ends the connection without that wait. */
  fun closeNow() {
    thread(name = "client-session-stop-now", isDaemon = true) {
      finishQueued()
      lifetimeDefinition.terminate()
    }
  }
}

/** How long the end of a connection waits for what is still queued on the rd thread. */
private const val FINISH_QUEUED_MS = 1_000L

internal object ProtocolMarshallers : MarshallersProvider {
  override fun getMarshaller(id: RdId): IMarshaller<*>? =
    BasicIdeRootMarshallersProvider.getMarshaller(id)
      ?: DefaultSplitMarshallersProvider.getMarshaller(id)
}
