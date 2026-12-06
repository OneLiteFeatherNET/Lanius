# Tasks: measure-connection-traffic

**Ships as:** `feat(honeypot)`. Proposal pull request `docs(openspec): propose measure-connection-traffic`; code pull request `feat(honeypot): measure traffic per connection`.

**Dependencies**

- No upstream dependency. Minestom 2026.10.07-26.2 is used unchanged.
- Groups 1 to 5 follow red-green order inside each group; the tests of group 3 come before any production code of group 3.
- Outbound to Strix (`add-stats-api`): the `disconnect` attributes `lanius.bytes_in`, `lanius.bytes_out` and `client.address`, and the counter `lanius_bytes_total{direction}`, are the contract.
- The code pull request contains no file under `openspec/`. Checkboxes are ticked in a follow-up pull request.
- Before any Gradle run, check `MemAvailable` in `/proc/meminfo` (at least 4 GB) and run `heavy ./gradlew <task> --max-workers=2`.

## 1. Byte tally (red, green)

- [ ] 1.1 Red: test `ByteTally` (no sockets, no clock): inbound and outbound are kept separately, and a zero count adds nothing.
- [ ] 1.2 Red: test that concurrent adds from two threads, joined before the assertion, sum exactly to the totals.
- [ ] 1.3 Red: test `takeDelta()`: it returns the increase since the previous call per direction, a second call without traffic returns zero, and the deltas sum to the totals.
- [ ] 1.4 Green: `ByteTally` with two `AtomicLong` totals and a reported mark per direction.

## 2. Telemetry contract (red, green)

- [ ] 2.1 Red: test with `InMemoryMetricReader` that the counter `lanius.bytes` exists, has an empty unit, and has the single attribute key `direction` with values `in` and `out`.
- [ ] 2.2 Green: `Telemetry.bytes(direction, delta)`.
- [ ] 2.3 Red: test that `Fields` defines `lanius.bytes_in` and `lanius.bytes_out` as long keys.
- [ ] 2.4 Green: the keys.

## 3. Injected socket layer (red, green)

No Minestom class is subclassed, copied or reflected. The tests use fake delegates, not sockets.

- [ ] 3.1 Red: test `CountingSocketChannel` with a scripted fake `SocketChannel` delegate: `read` and `write` (single and scattering variants) return the delegate's count unchanged and add it to the tally in the right direction; end of stream and -1 add nothing.
- [ ] 3.2 Green: `CountingSocketChannel`, a delegating subclass of `SocketChannel` that counts `read` and `write` and forwards everything else.
- [ ] 3.3 Red: test that `CountingServerSocketChannel.accept()` returns a `CountingSocketChannel` whose tally is registered with the injected registry, and that a `null` accept (non-blocking mode) returns `null`.
- [ ] 3.4 Green: `CountingServerSocketChannel`.
- [ ] 3.5 Red: test `CountingSelectorProvider` with an injected fake delegate provider: `openServerSocketChannel()` and `openServerSocketChannel(ProtocolFamily)` return counting channels; `openSocketChannel()`, `openDatagramChannel()`, `openPipe()` and `openSelector()` return the delegate's objects unwrapped.
- [ ] 3.6 Green: `CountingSelectorProvider`. Its no-argument constructor (used by the JDK) takes the platform provider from `sun.nio.ch.DefaultSelectorProvider.get()`; a package-private constructor takes an injected delegate for tests.
- [ ] 3.7 Red: test that `META-INF/services/java.nio.channels.spi.SelectorProvider` lists `CountingSelectorProvider` (`ServiceLoader` on the test classpath; no socket opened).
- [ ] 3.8 Green: the service file in `src/main/resources`.

## 4. Sessions from accept, flush and close (red, green)

Each test uses a fresh `Env` instance and the injected `Clock`, `Supplier<UUID>` and registry; ticks are driven with `env.tick()`.

- [ ] 4.1 Red: test that an accept creates a session with the identifier from the injected supplier, the accept instant from the injected clock and `client.address` from the remote address; two accepts get different identifiers.
- [ ] 4.2 Green: `ChannelRegistry` creates the session at accept; `Sessions` is keyed by channel, not by connection.
- [ ] 4.3 Red: test that a handshake attaches its `PlayerConnection` to the session of the same channel, and that the handshake record carries the same `client.address` as the session.
- [ ] 4.4 Green: the attachment through `PlayerSocketConnection.getChannel()`.
- [ ] 4.5 Red: test that every 200 ticks the flush adds only the delta of each open session to `lanius.bytes`, and that a later flush does not add bytes already reported.
- [ ] 4.6 Green: the flush, registered on the scheduler like `Sessions.sweep`.
- [ ] 4.7 Red: test that closing the channel adds the remaining delta before the disconnect record is written, that the sum of counter increments of a session equals its `lanius.bytes_in` and `lanius.bytes_out`, and that a second close writes nothing.
- [ ] 4.8 Red: test that the `disconnect` record carries `lanius.bytes_in`, `lanius.bytes_out` and `client.address` for a client disconnect, an idle kick, a ping-only close and a connection that never handshakes.
- [ ] 4.9 Green: the close of the session on channel close; the existing triggers (`disconnect()`, the idle sweep, shutdown) keep calling `connection.disconnect()`.

## 5. Startup self-check (red, green)

- [ ] 5.1 Red: test the self-check decision with a fake registry: zero inbound or zero outbound bytes gives a failure result that names the byte counting; both non-zero gives success.
- [ ] 5.2 Green: the self-check decision as a pure function, called by `Main`.
- [ ] 5.3 Integration (real loopback socket, run through `heavy`): with the injected provider active, a real Minestom server started on a free port passes the self-check, and the self-check connection is absent from the counter and from every record. Wait on the blocking receive with a timeout; no fixed sleeps.
- [ ] 5.4 Integration: with the provider not installed, `Main` exits with a non-zero status and the error names the byte counting.

## 6. Runtime wiring and configuration

- [ ] 6.1 Gradle: `--add-exports=java.base/sun.nio.ch=ALL-UNNAMED` for the `Test` task and the run task. Verification: the test task runs with the provider installed.
- [ ] 6.2 Dockerfile: the same flag in the `ENTRYPOINT`. Verification: the container starts and passes the self-check (task 5.3 image variant).
- [ ] 6.3 Verification: `heavy ./gradlew build --max-workers=2` is green.

## 7. Documentation

- [ ] 7.1 README: the `lanius.bytes` counter, the `disconnect` attributes, the uplink formula with both directions, the direction split, and the limits of the estimate (payload bytes, no TCP/IP overhead, no retransmissions, no traffic dropped before accept).
- [ ] 7.2 Verification: a reviewer checks the README formula against the metric name `lanius_bytes_total` and finds the direction split.

## 8. Open the code pull request

- [ ] 8.1 Open the code pull request from a branch of `main` with the title `feat(honeypot): measure traffic per connection`. The description is in English, names the injection point (`CountingSelectorProvider`, `ServerSocketChannel.open` in Minestom's `Server.init`), reports the results of task 5.3, and states the limits of the estimate. It contains no file under `openspec/` and no session attribution line. Verification: `pr-lint` and `java` are green, and `git diff --name-only main` shows no path starting with `openspec/`.
