## Context

Lanius counts connections, logins, commands and payloads, but not bytes. The maintainers want two numbers: how much traffic each client causes, and how much of the 1 Gbit/s uplink of the Helsinki edge the honeypot uses. The change builds on `add-honeypot-server`: session identifiers, the `disconnect` record and the telemetry contract are defined there.

Minestom version: `net.minestom:minestom` `2026.10.07-26.2` (`gradle/libs.versions.toml`). The investigation used the sources jar of that version and the JDK 25.0.3 sources.

The byte counts must come from the socket calls themselves, so that bytes of connections kicked during handshake or login, and bytes that do not parse as packets, are counted. Those calls are made by Minestom in `PlayerSocketConnection`:

- `read(...)` calls `readBuffer.readChannel(channel)`, which calls `channel.read(ByteBuffer)` on the `SocketChannel` created in the accept loop.
- `flushSync()` calls `buffer.writeChannel(channel)`, which calls `channel.write(ByteBuffer)`.

Both run on virtual threads; the accept loop creates the channel and then the connection.

## Goals / Non-Goals

**Goals**

- Count every byte that crosses the socket of an accepted connection, from accept on, including bytes before any handshake.
- Carry per-session totals and `client.address` on the `disconnect` record.
- Export `lanius.bytes` per direction, updated about every 10 seconds while connections are open.
- Fail loudly at startup if the counting no longer applies after a Minestom upgrade. A silent zero is not acceptable.
- Leave Minestom's protocol behaviour, packet handling and lifecycle unchanged.

**Non-Goals**

- Exact wire accounting (TCP/IP headers, retransmissions). See the estimate section.
- Per-address metric labels.
- Changes to what Lanius sends to clients.
- Upstream changes to Minestom (rejected, see below).

## Telemetry contract additions

This extends the contract of `add-honeypot-server`. Names are fixed; the additions are not breaking for Strix.

**Metric** (OpenTelemetry counter, monotonic, **no unit set**):

| OTel name | Attributes |
|---|---|
| `lanius.bytes` | `direction` in {in, out} |

Mimir series: `lanius_bytes_total{direction}`. A unit such as `By` would add a `_bytes` infix (`lanius_bytes_bytes_total`), so the unit stays empty. The only attribute is `direction`. No address, country, session identifier or ASN.

**Logs**, `disconnect` only:

- `lanius.bytes_in` (long): payload bytes received on the session's socket, from accept to close.
- `lanius.bytes_out` (long): payload bytes sent on the session's socket.
- `client.address` (string): the source address of the socket. It equals the `client.address` of the session's handshake record when there is one, so Strix sums per-client traffic in Loki without a join.

Other event records do not carry the byte attributes.

## Decisions

### 1. Injection point: a JDK SelectorProvider that wraps accepted sockets

**Context and problem:** Minestom creates the `SocketChannel` of each connection inside its own accept loop and passes it into `PlayerSocketConnection`. Lanius has to see the channel before the first read, without a race and without touching Minestom internals.

**Decision drivers:**

- No first-read race: the counting object exists before the connection does.
- Minestom internals untouched: no reflection on private fields, no copies of Minestom loops.
- Stable across Minestom upgrades, and loud when it stops working.
- Testable without sockets where possible.

**How Minestom gets its channels (verified in 2026.10.07-26.2):**

- `network/socket/Server.init(SocketAddress)` calls `ServerSocketChannel.open(family)`, which is `SelectorProvider.provider().openServerSocketChannel(family)` in the JDK.
- `Server.start()` runs the accept loop: `serverSocket.accept()`, then `configureSocket(client)` (uses `channel.getLocalAddress()` and `channel.socket()`), then `new PlayerSocketConnection(client, client.getRemoteAddress(), readThread, writeThread)`.
- `PlayerSocketConnection.getChannel()` is public and returns the same object.

**Considered options:**

- **A. JDK `SelectorProvider` service (SPI), wrapping the server socket and every socket it accepts.** Chosen. Lanius registers a `SelectorProvider` subclass in `META-INF/services/java.nio.channels.spi.SelectorProvider`. `SelectorProvider.provider()` loads it (the shadow jar already merges service files). Its `openServerSocketChannel(ProtocolFamily)` and `openServerSocketChannel()` return a `CountingServerSocketChannel`, whose `accept()` returns a `CountingSocketChannel` that creates the tally at accept. All other provider methods, including `openSocketChannel()` used by the OTLP HTTP client, are passed through unwrapped, so only accepted (inbound) sockets are counted.
  - Minestom internal API touched: none.
  - JDK internal API touched: one class, `sun.nio.ch.DefaultSelectorProvider`, to obtain the platform provider that Lanius delegates to. Calling `SelectorProvider.provider()` from the provider's own constructor would recurse, so the platform provider must come from the JDK's internal default. This needs `--add-exports java.base/sun.nio.ch=ALL-UNNAMED` at runtime (Dockerfile entrypoint and test task). The JDK is pinned to 25 by the toolchain.
  - Failure mode if Minestom changes: if Minestom stops calling `ServerSocketChannel.open` or its accept path changes, no connection is wrapped. The startup self-check (decision 4) then fails, and the honeypot refuses to start. If the JDK removes the internal class, the build or start fails.
- **B. Own accept loop with the public `PlayerSocketConnection` constructor and public `read`, `flushSync`, `isOnline`, `cleanup` methods.** Rejected. It is public API, but it means copying about 60 lines of `Server.playerReadLoop` and `playerWriteLoop` (error handling, stop behaviour, thread creation) and running Minestom's `Server` not at all. Lanius would have to stop Minestom's `ServerProcess` from binding its own port. A change in Minestom's loop semantics would then alter Lanius silently.
- **C. Subclass `PlayerSocketConnection` or supply a connection factory.** Not possible. `Server.start` constructs `PlayerSocketConnection` directly; there is no factory. The class is public and not final, but nothing creates a subclass.
- **D. Replace Minestom's `Server` or `ServerProcess`.** Not possible. `Server` is `public final`. `ServerProcessImpl` is package-private and created by `MinecraftServer.updateProcess`, which is `@ApiStatus.Internal`. `ServerProcessImpl` constructs `new Server(packetParser)` in its constructor, and `start(SocketAddress)` calls `server.init` and `server.start`.
- **E. Reflection on the private `channel` field of `PlayerSocketConnection`, swapping in a decorator.** Rejected. The swap would have to happen before the read thread's first read, and Lanius has no hook at that point. It also depends on a private field of one release.
- **F. Java agent that rewrites `PlayerSocketConnection`.** Rejected. It reintroduces the agent that decision 2 of `add-honeypot-server` rejected and needs bytecode tests.
- **G. Upstream Minestom hook.** Rejected. The maintainers decided it is practically impossible to get upstream.
- **H. Public packet events** (`PacketListenerManager`, `PlayerPacketOutEvent`). Rejected. They see only parsed packets, not junk bytes, and `PlayerPacketOutEvent` needs a `Player`, so status and login-phase outbound bytes are missing.

**Decision:** A.

**Consequences:**

- The count of a socket starts with its accept. Reads and writes go through `CountingSocketChannel.read` and `write`, which delegate to the real channel and add the returned count to the tally. No Minestom code changes.
- Lanius needs a static seam: the registry that the provider reports to is installed by `Main` at startup. Tests construct the provider with an explicit registry and never use the static seam, so test independence holds.
- The runtime flag `--add-exports java.base/sun.nio.ch=ALL-UNNAMED` is required in the Dockerfile and in the Gradle test task.

### 2. Totals and sessions: the registry creates the session at accept

**Context and problem:** `add-honeypot-server` requires a session for every accepted connection, but the current code creates sessions only when the handshake arrives (`Sessions.forConnection`). A connection that never handshakes has no `PlayerConnection` key for `Sessions`. The byte tally must exist from accept on.

**Decision drivers:** bytes of every connection are counted; the session identifier and accept instant come from the injected `Supplier<UUID>` and `Clock`; a handshake attaches to the session it already has.

**Considered options:**

- **A. `ChannelRegistry` creates a `Session` at accept, holding the `ByteTally`, the remote address and the accept instant. The handshake and login attach the `PlayerConnection` to the session, found through `PlayerSocketConnection.getChannel()`.** Chosen. Every accepted connection then has a session and a `disconnect` record, as `add-honeypot-server` requires, and `client.address` is known at accept.
- **B. Keep lazy sessions; only count bytes at accept.** Rejected. Connections without a handshake would count bytes with no session to write them to. The `disconnect` totals would be missing for exactly the scanner traffic the change measures.

**Decision:** A. The session close is triggered by the channel close, not by `Session.close` from the existing triggers. Minestom closes the channel after the last flush of a connection that was disconnected, so the totals in the record include the kick message and the last reply. The existing triggers (`disconnect()`, the idle sweep, shutdown) keep calling `connection.disconnect()`.

**Consequences:** `Sessions` changes from a lazy map keyed by `PlayerConnection` to a registry keyed by channel. The existing tests of the session and the honeypot change with it. Every TCP connection writes exactly one `disconnect` record. Bytes written by a reply that completes at the same moment as the close can be counted after the record, by at most one call per direction; design.md does not try to prevent that.

### 3. Counter updates while connections are open

**Decision drivers:** smooth rates for connections that last an hour; no double counts; no wall-clock reads in tests.

**Considered options:**

- **A. A Minestom scheduler task every 200 ticks (10 s at 20 TPS), registered like `Sessions.sweep`.** Chosen. For each open session it adds `takeDelta()` of each direction to `lanius.bytes`. At close, the session adds its remaining delta before writing the `disconnect` record.
- **B. A separate timer thread with its own clock.** Rejected. It adds a thread and a second time source, and tests would need waits.
- **C. Update only at close.** Rejected by the requirement of this change.

**Consequences:** the counter lags an open connection by at most 10 seconds. If the process dies abruptly, at most 10 seconds of each open session is lost from the counter, and open sessions write no record. Graceful shutdown closes every session. The invariant tested: the counter increases by exactly `lanius.bytes_in` and `lanius.bytes_out` of each session over its lifetime.

### 4. Startup self-check: refuse to start when counting does not apply

**Context and problem:** a Minestom upgrade can change the accept path. The counters would then stay at zero and nothing would fail. The requirement is a loud failure.

**Decision:** after `ServerProcess.start` has bound the port, `Main` runs a self-check. It opens a plain `java.net.Socket` to the bound loopback address, sends a status handshake and a status request, reads the status response with a timeout, and then asserts that the registry has counted at least one inbound and one outbound byte for a channel from that connection's local port. If not, Lanius logs an error that names the injection and exits with a non-zero status.

The self-check connection is recognised by its local port, which is known once the socket is connected. Channels from that port are excluded from export and from the `disconnect` records. Its bytes are not part of any real count.

**Consequences:** a failed self-check stops the start, so a broken Minestom upgrade is visible at deployment, not in Mimir weeks later. The self-check is an integration test as well (task 5.3), run through `heavy` with a real loopback socket.

### 5. Reuse for `record-login-identity`

The parallel change `record-login-identity` needs raw bytes before Minestom's packet decoder runs, for example to record the first bytes of the handshake as sent. The same provider and `CountingSocketChannel` see those bytes first, before `PlayerSocketConnection` decodes them, so the layer can be reused there. This change does not add that capture; `record-login-identity` decides it.

## Behaviour

- Each successful read and write on the wrapped channel adds its byte count to the tally of the session. Zero bytes and end of stream add nothing.
- The counting is passive: no byte is changed, delayed or dropped, and a failure to export a counter neither closes a connection nor stops counting.
- If the collector is unreachable, the SDK drops counter writes as for every metric; the tally still counts in memory, and the `disconnect` record still carries the totals.

## Estimate of the uplink share

The honeypot's replies leave through its uplink, scanners' traffic arrives on the downlink. For a full-duplex 1 Gbit/s link each direction has its own capacity, so the meaningful shares are per direction.

Uplink share (fraction of 1 Gbit/s, five-minute average, summed over all replicas):

```
sum(rate(lanius_bytes_total{direction="out"}[5m])) * 8 / 1e9
```

Downlink share: the same with `direction="in"`.

The combined expression `sum(rate(lanius_bytes_total[5m]))*8/1e9` gives the total load of both directions. It is a load figure, not one direction's utilisation.

What the numbers are and are not:

- They are **payload bytes of the Minecraft stream** as the socket delivers them: after the kernel removed TCP and IP headers, before any protocol-level processing. Encryption and compression keep the stream length, so the counts equal the stream bytes.
- They **exclude TCP/IP overhead**, about 40 to 60 bytes per TCP segment, so small packets (status pings, scanners that send a few bytes) are underestimated relative to wire usage.
- They **exclude TCP retransmissions** and SYN, FIN and ACK segments without payload.
- They **exclude traffic dropped before `accept`**, for example by the fw01 rate limit or by the kernel under a SYN flood. The estimate is a lower bound for traffic that reached the pod.
- They **cover only the replicas that run**; `sum` over the series covers all replicas. A pod restart resets its counter, which `rate()` handles.

The README (task 5.1) and the statistics page of `add-stats-api` state these limits.

## Risks / Trade-offs

- **Minestom changes the accept path.** The startup self-check refuses to start (decision 4). Upgrades are then checked by a failing deployment, not by silent zeros.
- **JDK internal class.** `sun.nio.ch.DefaultSelectorProvider` is internal. The JDK is pinned to 25 by the toolchain; the self-check covers a changed JDK too. Mitigation: a single file (`CountingSelectorProvider`) contains the only use.
- **Log volume.** Every TCP connection writes a `disconnect` record, including scanners that connect and send nothing. Loki keeps them 7 days, Strix 365 days. Mitigation: measure the record rate in the first week after rollout.
- **Estimate misread.** Readers may take the payload estimate for wire usage. Mitigation: the limits above in the README and in Strix.
- **Loss on crash.** See decision 3.

## Migration Plan

1. Merge this proposal (`docs(openspec): propose measure-connection-traffic`).
2. Merge the code pull request `feat(honeypot)`. It is not blocked on any upstream release.
3. Release with release-please; roll out; watch the `disconnect` record rate and `lanius_bytes_total` for one week.

**Rollback:** revert the code change and pin the previous image tag. The counter stops and the `disconnect` attributes disappear; Strix treats missing attributes as unknown.

## Open Questions

1. Should connections that never handshake write a `disconnect` record with `client.address` and byte totals (this design), or only count bytes? The record is what `add-honeypot-server` requires for every accepted connection; the maintainers should confirm the volume.
2. Is a 10-second update interval enough for the rate graphs?
3. Should an edge-level counter on the Helsinki nodes (nftables or conntrack) be the reference for the uplink share, with this change as the per-client breakdown?
