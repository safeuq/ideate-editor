package io.github.safeuq.ideate.client.session

import io.grpc.ServerCredentials
import io.grpc.okhttp.OkHttpServerBuilder
import java.net.InetAddress
import java.net.InetSocketAddress

/**
 * A test gRPC server on 127.0.0.1 and a free port, for clients that connect to 127.0.0.1.
 *
 * `OkHttpServerBuilder.forPort(0, …)` listens on the wildcard address (`[::]`, both IPv4 and IPv6).
 * On macOS another program can then still bind 127.0.0.1 on the same port, and the kernel gives it
 * the client's IPv4 connections (#499). Listening on 127.0.0.1 makes that second bind fail instead.
 */
fun loopbackServerBuilder(credentials: ServerCredentials): OkHttpServerBuilder =
  OkHttpServerBuilder.forPort(InetSocketAddress(InetAddress.getLoopbackAddress(), 0), credentials)
