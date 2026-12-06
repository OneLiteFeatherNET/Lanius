# Tasks: measure-connection-traffic

**Ships as:** `feat(honeypot)`. Proposal pull request `docs(openspec): propose measure-connection-traffic`; code pull request `feat(honeypot): measure traffic per connection`.

**Dependencies**

- Group 0 decides the byte hook (design.md, decision 1). No production code starts before it is resolved.
- Groups 1 to 4 follow red-green order inside each group.
- Outbound to Strix (`add-stats-api`): the `disconnect` attributes `lanius.bytes_in`, `lanius.bytes_out` and `client.address`, and the counter `lanius_bytes_total{direction}`, are the contract.
- The code pull request contains no file under `openspec/`. Checkboxes are ticked in a follow-up pull request.
- Before any Gradle run, check `MemAvailable` in `/proc/meminfo` (at least 4 GB) and run `heavy ./gradlew <task> --max-workers=2`.

## 0. Byte hook decision and spike

- [ ] 0.1 (manual) Decide the hook with the maintainers: option A (public Minestom hook, chosen), D (Java agent) or F (edge counters). If the decision changes design.md, amend it through a new proposal pull request before group 1.
- [ ] 0.2 (manual) Request the public byte hook from Minestom (issue or pull request against the read and flush paths of `PlayerSocketConnection`). Verification: a Minestom release that exposes the hook is pinned in `gradle/libs.versions.toml`.
- [ ] 0.3 Spike, scratch branch, not merged: with a raw test client, compare the bytes the hook reports with the bytes the client sends and receives, for a status ping, a login that is kicked, and a full login. Verification: the counts agree in all three cases; the result goes into the code pull request description.

## 1. Byte tally (red, green)

- [ ] 1.1 Red: test `ByteTally` (no sockets, no clock): inbound and outbound are kept separately; zero adds nothing.
- [ ] 1.2 Red: test that concurrent adds from two threads, joined before the assertion, sum exactly to the totals.
- [ ] 1.3 Red: test `takeDelta()`: it returns the increase since the previous call per direction, a second call with no traffic returns zero, and the deltas sum to the totals.
- [ ] 1.4 Green: implement `ByteTally` with two `AtomicLong` totals and a reported mark per direction.

## 2. Telemetry contract (red, green)

- [ ] 2.1 Red: test with `InMemoryMetricReader` that the counter `lanius.bytes` exists, that its unit is empty, and that its only attribute key is `direction` with values `in` and `out`.
- [ ] 2.2 Green: `Telemetry.bytes(direction, delta)` on the counter.
- [ ] 2.3 Red: test that `Fields` defines `lanius.bytes_in` and `lanius.bytes_out` as long keys.
- [ ] 2.4 Green: the keys.

## 3. Session accounting (red, green)

- [ ] 3.1 Red: test that a connection gets its session and tally on accept, before any handshake, so that bytes counted before the handshake are kept.
- [ ] 3.2 Green: session creation on accept; `Sessions` gets a connection-keyed lookup for the hook.
- [ ] 3.3 Red: test with the `Env` harness and `env.tick()` (no sleep): every 200 ticks, the flush adds only the delta of each open session to `lanius.bytes`, and a later flush adds no bytes already reported.
- [ ] 3.4 Green: the flush is a scheduler task registered like `Sessions.sweep`.
- [ ] 3.5 Red: test that a disconnect adds the remaining delta to the counter before its record is written, that the sum of counter increments of a session equals its `lanius.bytes_in` and `lanius.bytes_out`, and that a second close adds nothing.
- [ ] 3.6 Green: the flush at close.
- [ ] 3.7 Red: test that the `disconnect` record carries `lanius.bytes_in`, `lanius.bytes_out` and `client.address` equal to the address of the session's handshake record, for a client disconnect, an idle kick and a ping-only close.
- [ ] 3.8 Green: the disconnect attributes.

## 4. Hook adapter (red, green)

- [ ] 4.1 Red: test the adapter with simulated hook calls (no socket): a count of N adds N to the connection's tally in the right direction, a count of zero or the end of stream adds nothing, and the adapter does not write to the buffer or the channel.
- [ ] 4.2 Green: the adapter over the hook of the pinned Minestom release.
- [ ] 4.3 Integration (Testcontainers or a real local socket, run through `heavy`): a status ping and a kicked login produce a `disconnect` record whose byte totals equal the byte counts measured by the test client. Wait on the blocking receive with a timeout; no fixed sleeps.

## 5. Documentation

- [ ] 5.1 README: the `lanius.bytes` counter, the `disconnect` attributes, the uplink formula with both directions, and the limits of the estimate (payload bytes, no TCP/IP overhead, no retransmissions, no traffic dropped before accept).
- [ ] 5.2 Verification: a reviewer evaluates the README formula against the metric name `lanius_bytes_total` and finds the direction split.

## 6. Open the code pull request

- [ ] 6.1 Open the code pull request from a branch of `main` with the title `feat(honeypot): measure traffic per connection`. The description is in English, names the hook and the spike results from 0.3, and states the limits of the estimate. It contains no file under `openspec/` and no session attribution line. Verification: `pr-lint` and `java` are green, and `git diff --name-only main` shows no path starting with `openspec/`.
