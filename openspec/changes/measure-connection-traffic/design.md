## Context

Lanius counts connections, logins, commands and payloads today, but not bytes. The maintainers want two numbers: how much traffic each client causes, and how much of the 1 Gbit/s uplink of the Helsinki edge the honeypot uses. The change builds on `add-honeypot-server`: session identifiers, the `disconnect` record and the telemetry contract are already defined there.

Minestom version: `net.minestom:minestom` `2026.10.07-26.2` (`gradle/libs.versions.toml`). The investigation used the sources jar of that version.

Findings in that version:

- `PlayerSocketConnection.read` reads from the socket with `readBuffer.readChannel(channel)`. `NetworkBufferImpl.readChannel` returns the number of bytes the socket delivered. This happens before decryption and decompression. Encryption (AES-CFB8) and compression change the content, not the length of the stream, so the count equals the bytes of the Minecraft stream.
- `PlayerSocketConnection.flushSync` writes with `buffer.writeChannel(channel)` (or the leftover buffer). `writeChannel` advances the read index by the number of bytes written but does not return that number. The bytes written are the difference of the read index before and after.
- The `SocketChannel` is created in `network/socket/Server` (accept loop) and passed to the `PlayerSocketConnection` constructor. The field is `private final`. `getChannel()` is public but read-only.
- Public hooks that exist do not carry byte counts:
  - `PacketListenerManager.processClientPacket`: decoded packets only. Bytes of packets that do not parse are dropped by the reader.
  - `PlayerPacketOutEvent` (experimental): requires a `Player`. Status pings and the login-phase disconnect message never reach it.
  - `ServerFlag.PROXY_PROTOCOL`: parses a header, it counts nothing.
- `Server` and `ServerProcessImpl` are created inside Minestom. Lanius has no factory or extension point to supply its own socket layer.
- Lanius creates a `Session` lazily, when the handshake arrives (`Sessions.forConnection`). Bytes of a connection that never sends a handshake therefore have no session yet. The byte hook must key the tally by connection from accept on.

## Goals / Non-Goals

**Goals**

- Count every byte that crosses the socket of an accepted connection, including connections that end during handshake or login and bytes that do not parse.
- Carry the per-session totals on the `disconnect` record, next to `client.address`.
- Export a counter that rises smoothly while long connections are open.
- Document what the numbers mean for the uplink estimate.

**Non-Goals**

- Exact wire accounting (TCP/IP headers, retransmissions). See the estimate section.
- Per-address metric labels.
- Changes to protocol behaviour, timing or the packets Lanius sends.

## Telemetry contract additions

This extends the contract of `add-honeypot-server`. Names are fixed; the additions are not breaking for Strix.

**Metric** (OpenTelemetry counter, monotonic, **no unit set**):

| OTel name | Attributes |
|---|---|
| `lanius.bytes` | `direction` in {in, out} |

Mimir series: `lanius_bytes_total{direction}`. Setting a unit such as `By` would add a `_bytes` infix to the Prometheus name (`lanius_bytes_bytes_total`), so the unit stays empty. Attributes of `lanius.bytes` are exactly `direction`. No address, country, session identifier or ASN.

**Logs**, `disconnect` only:

- `lanius.bytes_in` (long): payload bytes received on the session's connection, from accept to disconnect.
- `lanius.bytes_out` (long): payload bytes sent on the session's connection.
- `client.address` (string): the same source address as on the handshake record of the session. Strix sums per-client traffic in Loki by this attribute without a join.

Other event records do not carry the byte attributes.

## Decisions

### 1. Byte hook: the raw socket calls, reached through a public Minestom hook

**Context and problem:** the counts must come from the socket calls themselves, so that bytes of connections that end before any packet is parsed are counted. Minestom 2026.10.07-26.2 has no public listener for them.

**Decision drivers:**

- Exact byte counts, including bytes that do not parse (scanner junk).
- Counts from accept on, keyed by connection, not by handshake.
- No fork of Minestom and no Java agent (context of this repository and decision 2 of `add-honeypot-server`).
- Stable across Minestom releases: a public API, pinned in the version catalog.

**Considered options:**

- **A. Public Minestom hook that reports bytes read and written per connection, requested upstream.** Chosen. Exact and supported. The code pull request waits until a Minestom release with the hook is pinned (task group 0). Lanius consumes it through a small adapter that the spike can test.
- **B. Reflection on the private `channel` field of `PlayerSocketConnection`, replacing it with a `SocketChannel` decorator.** Rejected. Lanius has no hook before the first read of the read thread, so the swap races with the first read. It also depends on internal fields of one release.
- **C. Fork Minestom and add the hook locally.** Rejected. It contradicts the upstream-only setup of this repository and creates a maintenance branch.
- **D. Java agent that instruments `PlayerSocketConnection.read` and `flushSync`.** Rejected for now. It is exact, but it reintroduces an agent that decision 2 of `add-honeypot-server` rejected, and it needs bytecode-level tests. The maintainers can choose it if option A does not come in time.
- **E. Public events only:** `PacketListenerManager` for inbound packets, `PlayerPacketOutEvent` for outbound, sizes from re-serialising the packets. Rejected. It misses bytes that do not parse, status and login outbound bytes (no `Player` yet), and it spends CPU to re-encode packets.
- **F. Measure outside Lanius:** byte counters on the edge (nftables counters or conntrack accounting on the Helsinki nodes or fw01). Exact on the wire, including headers and traffic dropped by the rate limit, and it needs no code change. It gives no per-connection values in Lanius records and no per-client attribute. Not a replacement for this change; recommended as the reference for the uplink estimate (open question 3).

**Decision:** A. Lanius needs one narrow interface from Minestom: a callback per successful socket read and per successful socket write, with the byte count, delivered with the connection it belongs to. The interface is wrapped in an adapter that holds no state beyond the `ByteTally` of the connection.

**Consequences:**

- The code pull request is blocked until the upstream hook is released and pinned. Task 0.2 tracks that.
- The spike (task 0.3) verifies that the hook count equals the bytes a raw client receives or sends, for a status ping, a login that is kicked and a full login.
- If option A is not available in time, the maintainers choose D or F. Either choice goes into this design through a new proposal pull request before the code pull request starts.

### 2. Totals per connection: a tally created at accept

**Context and problem:** the totals must include bytes before the handshake, and they must be readable from the read and write threads without a lock on the hot path.

**Decision drivers:** thread safety, no lost bytes between the counter and the record, testability without sockets.

**Considered options:**

- **A. A `ByteTally` per connection, created on accept, with two `AtomicLong` totals and a reported mark per direction.** Chosen. `takeDelta()` returns the increase since the last call. The session takes the delta for the counter and the total for its record.
- **B. Update the counter on every read and write.** Rejected. It writes to the SDK on every packet of every connection, and scanner volume makes that costly.
- **C. Keep the totals only in the session and report them at disconnect.** Rejected. Long connections would show nothing until they end.

**Decision:** A. The session is created on accept (task 3.1). `Sessions` gets a connection-keyed lookup that the byte hook uses before the handshake arrives. This is a behaviour change for the timeline: every accepted connection now has a session and writes a `disconnect` record, as `add-honeypot-server` already requires.

**Consequences:** log volume grows with the number of TCP connections, not only with the number of handshakes. Measured in rollout (risk below).

### 3. Counter updates while the connection is open

**Context and problem:** rates over 5 minutes must not stair-step for connections that last an hour, and no byte may be counted twice.

**Decision drivers:** smooth rates, exact totals, no wall-clock reads in tests.

**Considered options:**

- **A. A Minestom scheduler task every 200 ticks (10 seconds at the server tick rate), the same mechanism as `Sessions.sweep`.** Chosen. For each open session it adds `takeDelta()` of each direction to `lanius.bytes`. At disconnect the remaining delta is added before the `disconnect` record is written.
- **B. A separate timer thread with `Clock`.** Rejected. It adds a thread and a second time source; tests would need wall-clock waits.
- **C. Update only at disconnect.** Rejected by the requirement of this change.

**Decision:** A. Under the `Env` test harness the flush is driven by `env.tick()`, so the tests need no sleep.

**Consequences:**

- The counter lags the live connection by at most 10 seconds.
- If the process stops abruptly, up to 10 seconds of each open session is lost from the counter, and the disconnect totals are missing for sessions that never close. Graceful shutdown closes every session and writes the remainder.
- Invariant (tested): the counter increases by exactly `lanius.bytes_in` and `lanius.bytes_out` of each session, summed over its lifetime.

## Behaviour

- Each read and write of the socket adds its byte count to the connection's tally. A count of zero or the end of stream adds nothing.
- The counting is passive. It does not change what is read or written, does not delay writes and does not disconnect a client.
- If the collector is unreachable, the counter writes are dropped by the SDK like all other metrics; the tally keeps counting in memory and the disconnect record still carries the totals. Counting continues when the collector comes back.

## Estimate of the uplink share

The honeypot's replies leave through its uplink, the scanners' traffic arrives on the downlink. For a full-duplex 1 Gbit/s link, each direction has its own capacity, so the meaningful shares are per direction.

Uplink share (fraction of 1 Gbit/s, five-minute average, summed over all replicas):

```
sum(rate(lanius_bytes_total{direction="out"}[5m])) * 8 / 1e9
```

Downlink share: the same with `direction="in"`.

The combined expression the maintainers asked for, `sum(rate(lanius_bytes_total[5m]))*8/1e9`, gives the total load of both directions. It is a load figure, not the utilisation of one direction.

What the numbers are, and are not:

- They are **payload bytes of the Minecraft stream** (after the kernel removed TCP and IP headers, after encryption, before any compression by the client).
- They **exclude TCP/IP overhead**, about 40 to 60 bytes per TCP segment, so small packets (status pings, scanners that send a few bytes) are underestimated relative to wire usage.
- They **exclude TCP retransmissions** and SYN, FIN and ACK segments that carry no payload.
- They **exclude traffic dropped before `accept`**, for example by the fw01 rate limit or by the kernel under a SYN flood. The estimate is therefore a lower bound for traffic that reached the pod.
- They **include only the replicas that run**; `sum` over the series covers all replicas. A pod restart resets its counter, which `rate()` handles.

These limits go into the README (task 5.1) and into the statistics page of `add-stats-api`, so that no one reads the estimate as the link's exact usage.

## Risks / Trade-offs

- **Blocked hook.** Option A depends on Minestom. Mitigation: task group 0, and a decision among D and F if the hook is late.
- **Log volume.** Every TCP connection writes a `disconnect` record. Scanners that connect and send nothing add records to Loki, which keeps them for 7 days, and to Strix, which keeps them for 365 days. Mitigation: measure the record rate in the first week after rollout; the flush and session cap of `add-honeypot-server` bound open sessions.
- **Estimate misread.** Readers may take the payload estimate for wire usage. Mitigation: the README and the Strix page state the limits above.
- **Loss on crash.** See decision 3.

## Migration Plan

1. Merge this proposal (`docs(openspec): propose measure-connection-traffic`).
2. Resolve the hook (task group 0). Pin a Minestom release that provides it.
3. Merge the code pull request `feat(honeypot)`.
4. Release with release-please; roll out; watch the `disconnect` record rate and `lanius_bytes_total` for one week.

**Rollback:** revert the code change and pin the previous image tag. The counter stops; the `disconnect` attributes disappear. Strix treats missing attributes as unknown.

## Open Questions

1. Does Minestom accept the public byte hook of option A, and in which release? The answer decides whether the code pull request can start, or whether option D or F is chosen.
2. Is a 10-second update interval enough? Shorter intervals add writes, not series.
3. Should an edge-level counter (option F) be the reference for the uplink share, with this change as the per-client breakdown?
