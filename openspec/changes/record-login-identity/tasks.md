# Tasks: record-login-identity

**Ships as:** `feat(honeypot)`. Proposal pull request `docs(openspec): propose record-login-identity`; code pull request `feat(honeypot): record usernames and client uuids of every login attempt`.

**Dependencies**

- Within this repository: group 1 (spike) decides the Minestom hooks used by groups 2 to 5. Groups 2 to 5 follow the red-green order inside each group.
- The code pull request contains no file under `openspec/`. Checkboxes are ticked in a follow-up pull request.
- Every test follows F.I.R.S.T.: no sleeps, the Minestom `Env` is driven with `env.tick()`, no network, no system clock.
- Before any Gradle run, check `MemAvailable` in `/proc/meminfo` (at least 4 GB) and run `heavy ./gradlew <task> --max-workers=2`.

## 1. Spike: Minestom hooks (no production code merged)

- [ ] 1.1 In a scratch branch, check whether a public Minestom hook (or a Netty handler added before the packet decoder) receives the raw serverbound frame of the next packet after a handshake whose protocol version differs from `MinecraftServer.PROTOCOL_VERSION`. Verification: a hand-built handshake with protocol version 1 followed by a hand-built LoginStart frame reaches the handler with the raw bytes, and Minestom does not decode that frame.
- [ ] 1.2 Check that the decoded `ClientLoginStartPacket` exposes the UUID for the supported protocol. Verification: a login from the test client logs the UUID the client sent.
- [ ] 1.3 Record the API names found in the description of the code pull request. If the raw frame is not reachable through public API, stop and amend `design.md` through a new proposal pull request before group 2; do not guess a workaround.

## 2. LoginStart parser for foreign protocol versions (red, green)

- [ ] 2.1 Red: test `LoginStartParser` with protocol 47 (1.8) and 758 (1.18.2): the name is read, the UUID is absent, and trailing bytes are ignored.
- [ ] 2.2 Red: test protocol 759 and 760 (1.19 to 1.19.2): the name is read, the UUID is absent even when 16 bytes follow.
- [ ] 2.3 Red: test protocol 761 and above (1.19.3 onward): the name and the 16-byte UUID are read, and the UUID is rendered as a canonical lower-case string.
- [ ] 2.4 Red: test that a name longer than 64 characters is truncated to 64 code points without splitting a surrogate pair, and that an empty name gives the empty string.
- [ ] 2.5 Red: table-driven test of malformed frames: a VarInt longer than 5 bytes, a declared name length above 256 bytes, a frame that ends inside the name, a frame that ends inside the UUID for protocol 761 and above, invalid UTF-8 in the name, and a frame above 1024 bytes. Each case returns the parsed fields and the malformed flag, and never throws.
- [ ] 2.6 Green: implement `LoginStartParser` as a pure class over `byte[]` and the protocol version, without clock or I/O.

## 3. Client UUID kind (red, green)

- [ ] 3.1 Red: test `ClientUuidKind` with a UUID equal to `UUID.nameUUIDFromBytes("OfflinePlayer:" + name)` gives `offline`, and any other UUID gives `other`. The expected offline UUID is a literal computed once with the reference formula and written into the test, not recomputed by the code under test.
- [ ] 3.2 Red: test that an empty name is classified with the offline UUID of the empty name, and that a name longer than 64 characters is classified with its full value, not the truncated attribute value.
- [ ] 3.3 Red: test that no UUID gives no kind (empty result).
- [ ] 3.4 Green: implement `ClientUuidKind` as a pure function.

## 4. Login recording in the honeypot (red, green)

- [ ] 4.1 Red: test with the Minestom `Env` that a login-intent handshake with a foreign protocol version is not kicked during the handshake, and that a following LoginStart frame produces exactly one `login` event with the name, the UUID, the kind, then the OUTDATED_CLIENT kick, all with one session identifier.
- [ ] 4.2 Green: the raw-frame handler and the deferred refusal, as found in the spike.
- [ ] 4.3 Red: test that a LoginStart with an empty name on the supported protocol produces a `login` event with `lanius.username` set to the empty string, followed by the INVALID_USERNAME kick.
- [ ] 4.4 Green: write the `login` event at LoginStart with the empty name.
- [ ] 4.5 Red: test that an admitted login on the supported protocol produces one `login` event (written at LoginStart, not again in the configuration phase) and increments `lanius.logins` once.
- [ ] 4.6 Green: move the event write and keep the admission check and the counter in the configuration phase.
- [ ] 4.7 Red: test that a malformed LoginStart on a foreign protocol produces a `login` event with the fields that could be parsed, disconnects without the OUTDATED_CLIENT message, and that a status ping on another connection is answered afterwards.
- [ ] 4.8 Green: the malformed-input path.
- [ ] 4.9 Red: test that a foreign-protocol connection whose first packet is not LoginStart produces no `login` event and is kicked with OUTDATED_CLIENT.
- [ ] 4.10 Green: the non-LoginStart path.

## 5. Telemetry guarantees (red, green)

- [ ] 5.1 Red: test with `InMemoryMetricReader` that after a refused foreign-version login and a refused empty-name login no metric point carries `lanius.username`, `lanius.client_uuid` or `lanius.client_uuid_kind`, and that `lanius.logins` has not increased.
- [ ] 5.2 Green: fix only what the test shows; no production change is expected.

## 6. Documentation

- [ ] 6.1 README: the `login` attributes, the offline and other kinds, the 7-day Loki retention of usernames and UUIDs, and the statement that UUIDs are never metric labels. Verification: a reviewer compares the README with the telemetry contract in `design.md` and finds no missing attribute.

## 7. Open the code pull request

- [ ] 7.1 Open the code pull request from a branch of `main` with the title `feat(honeypot): record usernames and client uuids of every login attempt`. The description uses the sections of the proposal, in English, with the spike results from task 1.3 and the test results from group 4. It contains no file under `openspec/` and no session attribution line. Verification: `pr-lint` and `java` are green, and `git diff --name-only main` shows no path starting with `openspec/`.
