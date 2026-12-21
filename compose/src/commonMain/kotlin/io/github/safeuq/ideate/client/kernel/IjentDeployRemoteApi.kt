package io.github.safeuq.ideate.client.kernel

import fleet.rpc.RemoteApiDescriptor
import fleet.rpc.RemoteKind
import kotlinx.serialization.Serializable

/**
 * IntelliJ's `IjentDeployRemoteApi` (intellij.rd.eel, com.intellij.rd.eel.rpc): `deployIjent`
 * starts IJent on the backend's machine with the server half of the client's certificates, forwards
 * its port to the client and answers where it is (docs/plans/ijent.md, step 2).
 */
internal val IjentDeployRemoteApiDescriptor: RemoteApiDescriptor<DebuggerJsonApi> =
  DebuggerApiDescriptor(
    "com.intellij.rd.eel.rpc.IjentDeployRemoteApi",
    mapOf(
      signature(
        "deployIjent",
        RemoteKind.Data(IjentConnectionResult.serializer()),
        "tlsServerBootstrap" to RemoteKind.Data(IjentTlsServerBootstrap.serializer()),
      ),
    ),
  )

/**
 * The server's certificate, its private key and the CA certificate, as PEM. Not a data class: its
 * `toString` must not print the key.
 */
@Serializable internal class IjentTlsServerBootstrap(val pem: String)

/**
 * Where the backend's IJent is: [forwardedPort] on this machine's 127.0.0.1 (the client's end of
 * the port forward), its machine, e.g. `darwin`/`arm64`, and the backend's process id, which IJent
 * watches. E.g. `{forwardedPort: 64023, osFamily: "darwin", arch: "arm64", parentPidToWatch:
 * 52257}`.
 */
@Serializable
internal data class IjentConnectionResult(
  val forwardedPort: Int,
  val osFamily: String,
  val arch: String,
  val parentPidToWatch: Long,
)
