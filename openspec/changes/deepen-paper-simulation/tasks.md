# Tasks: deepen-paper-simulation

**Ships as:** `feat(honeypot)`. Proposal pull request `docs(openspec): propose align-simulation-across-pods and deepen-paper-simulation`; code pull request `feat(honeypot): add legacy ping, plugin channels and daily restart`.

**Dependencies**

- Implemented after `align-simulation-across-pods` is merged (manual check of the merge). Group 3 (restart) needs its pure set and the cap of its ramp.
- The proposal pull request is merged before group 1 starts (manual).
- Groups 1 and 2 have no dependency on each other and can run in parallel. Group 3 needs group 1 only for the shared helper. Group 4 needs groups 1 to 3.
- Red-green order inside each group: the failing test is written first, then the production code, then the refactor.
- Every test follows F.I.R.S.T.: injected `java.time.Clock`, no sleeps, no socket where a byte-level test is enough, no network, one behaviour per test.
- Before any Gradle run, check `MemAvailable` in `/proc/meminfo` (at least 4 GB) and run `heavy ./gradlew <task> --max-workers=2`.
- The code pull request contains no file under `openspec/`. Checkboxes are ticked in a follow-up pull request.

## 1. Legacy ping (red, green)

Test class: `LegacyRecognitionTest` (pure, byte arrays) and `LegacyResponderTest` (a channel fake, no socket).

- [ ] 1.1 Red: the first read `[0xFE]` is recognised as beta; `[0xFE, 0x01]` as 1.4; `[0xFE, 0x01, 0xFA, ...]` as 1.6.
- [ ] 1.2 Red: a first read `[0xFE, 0x01, 0x00, ...]` (a modern handshake of 254 bytes) is not recognised and is passed on unchanged.
- [ ] 1.3 Red: any first byte other than `0xFE` is passed on unchanged.
- [ ] 1.4 Red: the beta answer contains the MOTD, the online count and the maximum of the status, and the 1.4 answer contains `Paper <version>` with the protocol.
- [ ] 1.5 Red: the responder writes its answer once and then returns end of stream to the reader.
- [ ] 1.6 Red: during a downtime the responder writes nothing and returns end of stream.
- [ ] 1.7 Green: `LegacyRecognition` (pure) and a responder in `traffic/` that wraps the first read of the accepted channel; `LegacyPing` builds the bytes from the status values.

## 2. Plugin channels (red, green)

Test class: `ChannelRegistrationTest` (Minestom test `Env`, `env.tick()`).

- [ ] 2.1 Red: after the visitor is spawned, a `minecraft:register` message follows the brand message and its payload is the null-separated list `worldedit:cui` only.
- [ ] 2.2 Red: a plugin message on `worldedit:cui` or on any other channel produces no `client_brand`, no `payload` and no reply.
- [ ] 2.3 Red: a plugin message on `minecraft:brand` still produces exactly one `client_brand` record.
- [ ] 2.4 Green: `Simulation.onSpawn` sends the register message after the brand; `onPluginMessage` keeps the brand filter.

## 3. Daily restart schedule (red, green)

Test class: `RestartScheduleTest` (pure, injected clock) and `RestartConfigTest`.

- [ ] 3.1 Red: the restart instant for the default is 04:00 in `Europe/Berlin` on a given date; an empty value yields no schedule.
- [ ] 3.2 Red: an invalid value (`4 am`) fails with a message naming `LANIUS_RESTART_AT`.
- [ ] 3.3 Red: the downtime is between 45 and 90 seconds for 365 consecutive dates, and equal for two instances with the same seed.
- [ ] 3.4 Red: the state is `DOWN` from `T` to `T + D` and `RAMP` for 600 seconds after it, and the cap follows the formula of design.md, decision 4.
- [ ] 3.5 Red: at the spring DST day the restart at 04:00 local is well defined (the instant is the one `ZonedDateTime` gives).
- [ ] 3.6 Red: a restart at 23:59 is found across midnight (the previous date is searched).
- [ ] 3.7 Green: `Restart` (pure) and `LaniusConfig.restartAt`.

## 4. Countdown, kick, downtime and probes (red, green)

Test class: `RestartBehaviourTest` (Minestom test `Env`, `env.tick()`, injected clock, recording chat sink).

- [ ] 4.1 Red: the countdown lines for 15, 5, 1 minutes and 10 to 1 seconds are broadcast once each for one date.
- [ ] 4.2 Red: a process that starts at 03:58 does not replay the lines it has passed.
- [ ] 4.3 Red: a visitor connected at 03:59:59 is disconnected at 04:00 with `Server closed`, once, and one `disconnect` record exists.
- [ ] 4.4 Red: a public status ping during the downtime gets no status, the connection is closed, and the `handshake` event carries `lanius.downtime` `true`.
- [ ] 4.5 Red: a public login during the downtime is refused; the `login` event exists with `lanius.downtime` `true`; `lanius.logins` is not incremented.
- [ ] 4.6 Red: an internal-address status ping during the downtime is answered as normal (probe case).
- [ ] 4.7 Red: with 100 connections during the downtime, no metric name or label is new (compare with the snapshot of the merged contract).
- [ ] 4.8 Red: after the downtime the count is 20 at 04:06 for a target of 40, and equals the curve at 04:11.
- [ ] 4.9 Green: `Honeypot` (ping, configuration and legacy paths) and `Simulation` (countdown, kick, ramp cap) call the pure schedule; `Fields` gains `PING_KIND` and `DOWNTIME`.

## 5. Telemetry contract (red, green)

Test class: `DeepenTelemetryTest` (in-memory metric and log exporters, one per test).

- [ ] 5.1 Red: a legacy ping of the beta form writes one `handshake` event with intent `legacy` and `lanius.ping_kind` `beta`, and increments `lanius.handshakes` with `intent` `legacy` and `protocol_version` `legacy`.
- [ ] 5.2 Red: the set of metric names and attribute keys equals the contract of the merged change (snapshot test), including after a legacy ping.
- [ ] 5.3 Red: no password text appears in any legacy or restart record.
- [ ] 5.4 Green: attributes added to `Telemetry`/`Fields` only; no new instrument.

## 6. Documentation

- [ ] 6.1 README: the legacy forms and the recognition rule, the channel list with its sources (design.md, decision 3), the restart schedule, the downtime and its effect on external monitors, and `LANIUS_RESTART_AT`.
- [ ] 6.2 README: the known limitations of design.md (1.6 data not read, long modern handshake misread risk, protocol differences).

## 7. Verification

- [ ] 7.1 Run the targeted tests of groups 1 to 5 with `heavy ./gradlew test --max-workers=2`, then `heavy ./gradlew check --max-workers=2`. Verification: both are green.
- [ ] 7.2 (manual) Ping the instance with a 1.6 client, a 1.4 client and a beta ping tool, and check the answers match the modern status at the same second. Record the output in the code pull request.
- [ ] 7.3 (manual) Capture `minecraft:register` from a real Paper server with WorldEdit installed and compare the identifier form with `worldedit:cui` (design.md, decision 3). Record the result in the code pull request.
- [ ] 7.4 (manual) Confirm in Kubernetes-FLUX that the probes reach Lanius from internal addresses. Record the result in the code pull request.
- [ ] 7.5 (manual) Test with a real client that a modern handshake of about 250 characters in the server address is answered normally (decision 1 risk).

## 8. Open the code pull request

- [ ] 8.1 Open the code pull request from a branch of `main` with the title `feat(honeypot): add legacy ping, plugin channels and daily restart`. The description is in English, follows the repository's pull request template, and names the three additions and the downtime's effect on external monitors. It reports the results of task 7 and states the known limitations. It contains no file under `openspec/` and no session attribution line. Verification: the CI checks are green, and `git diff --name-only origin/main` shows no path starting with `openspec/`.
