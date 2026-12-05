# Tasks: add-honeypot-server

**Ships as:** `feat(honeypot)`. Proposal pull request `docs(openspec): propose add-honeypot-server`; code pull request `feat(honeypot): add the lanius honeypot server`.

**Dependencies**

- Within this repository: group 1 (spike) decides the Minestom APIs used by groups 2 to 5. Groups 2 to 5 follow the red-green order inside each group.
- Outbound to Kubernetes-FLUX (`add-minecraft-honeypot`): the release 0.1.0 and the published image (`harbor.onelitefeather.dev/onelitefeather/lanius`) are prerequisites for the Flux code pull request. They are done there in group 2 of that change, after this code pull request is merged, because the last task of this file opens the code pull request.
- Outbound to Strix (`add-stats-api`): the metric and log names in design.md are the contract; Strix's queries are written against them, including the `lanius.session_id` attribute and the `lanius.duration_ms` attribute of the disconnect record.
- The code pull request contains no file under `openspec/`. Checkboxes are ticked in a follow-up pull request.
- Before any Gradle run, check `MemAvailable` in `/proc/meminfo` (at least 4 GB) and run `heavy ./gradlew <task> --max-workers=2`.

## 0. Proposal and repository setup

- [ ] 0.1 (manual) Open the pull request `chore(openspec): initialise openspec` from branch `chore/openspec-init`. It contains `openspec/config.yaml`, `openspec/specs/.gitkeep`, `openspec/changes/archive/.gitkeep` and `.gitignore`. Merge it. Verification: `openspec/config.yaml` on `main` declares `schema: spec-driven`.
- [ ] 0.2 (manual) Open the proposal pull request `docs(openspec): propose add-honeypot-server` from branch `docs/openspec-propose`. It contains only `openspec/changes/add-honeypot-server/`. Merge it before group 2 starts. Verification: `openspec validate add-honeypot-server --strict` passes on `main`.
- [ ] 0.3 Open the bootstrap pull request `ci(release): bootstrap release-please, commit lint and renovate`. It adds `release-please-config.json` (release-type `simple`, changelog sections as in the grus repository), `.release-please-manifest.json` with `"." : "0.0.0"`, `commitlint.config.mjs` (copied from grus), `renovate.json` (extends the OneLiteFeatherNET renovate preset), `.github/workflows/pr-lint.yml` and `.github/workflows/release-please.yml`. Verification: the `pr-lint` check passes on its own title.
- [ ] 0.4 (manual) Repository settings: branch protection on `main` requiring the `pr-lint` and `java` checks, and secrets for the Harbor push as used by the other OneLiteFeatherNET repositories. Verification: a test pull request without the checks cannot merge.

## 1. Spike: Minestom capabilities (no production code merged)

- [ ] 1.1 In a scratch branch, run a Minestom server pinned to the version used by grus (`2026.10.07-26.2`) that logs the handshake intent (status, login, transfer), the protocol version and the server address the client sent. Verification: a status ping (`mcstatus`) and a login from a test client log the expected values.
- [ ] 1.2 Check how the client brand arrives (plugin message `minecraft:brand` during login or configuration) and whether a public event exposes it. Verification: two clients (vanilla and a modded one) log different brands.
- [ ] 1.3 Check the chat event, the command dispatch (including unknown commands) and the server list ping hook (MOTD, player count, protocol). Verification: each hook logs the value it carries.
- [ ] 1.4 Check that offline login is the default (no Mojang authentication initialised) and that an empty instance container works without persistence. Verification: a login with an arbitrary name spawns the player.
- [ ] 1.5 Record the API names found in the description of the code pull request. If a value is not reachable through public API, stop and amend design.md through a new proposal pull request before group 2; do not guess a workaround.

## 2. Telemetry contract as code (red, green)

- [ ] 2.1 Red: test `BrandNormalizer`: lower case, trimmed, charset `[a-z0-9._-]`, maximum 32 characters, empty or missing gives `none`, other values give `other`, and known brands such as `vanilla`, `fabric` and `lunarclient` are kept.
- [ ] 2.2 Red: table-driven test `CommandNormalizer`: first token, leading slash and namespace prefix removed, allowlist applied, everything else `other`.
- [ ] 2.3 Red: test `PayloadDetector`: `${jndi:...}` detected case-insensitively, `http://` and `https://` detected as `url`, text longer than 256 characters is `oversized`, each kind counted once per text.
- [ ] 2.4 Green: implement the three as pure classes without clock or I/O.
- [ ] 2.5 Red: test with `InMemoryMetricReader` (from `opentelemetry-sdk-testing`) that the six counters exist with the exact names of the contract and exactly the attribute keys of the contract, and that no metric carries an IP address, username, raw text or ASN attribute.
- [ ] 2.6 Green: a `Telemetry` facade that owns the counters.
- [ ] 2.7 Red: test with `InMemoryLogRecordExporter` that each event (handshake, login, client_brand, chat, command, payload, disconnect) has the attributes of the contract, that `lanius.text` is truncated to 256 characters, `lanius.client_brand` to 64 and `lanius.server_address` to 255, and that `/login`, `l`, `register` and `reg` log only the command name. This is the privacy test: a password never appears in any log record.
- [ ] 2.8 Green: the event logger on the OpenTelemetry logs API.
- [ ] 2.9 Red then green: SDK wiring with `AutoConfiguredOpenTelemetrySdk` reads `OTEL_SERVICE_NAME` and the OTLP endpoint from the configuration properties passed in by the test (no process environment access in the test).
- [ ] 2.10 Red: test that each accepted connection gets a session identifier from an injected `Supplier<UUID>`: two connections get different identifiers, a ping-only connection gets one too, and every log record of a connection carries `lanius.session_id`. The metric attribute keys stay as in 2.5, so the identifier appears in no metric.
- [ ] 2.11 Green: the session object, created on accept, holding the identifier and the accept instant from the injected `Clock`.
- [ ] 2.12 Red: test that the records of one session keep non-decreasing timestamps when the injected clock moves backwards, and that records of one session reach the exporter in the order they were emitted.
- [ ] 2.13 Green: the per-session emitter (timestamp clamp, lock on the session).
- [ ] 2.14 Red: test that exactly one `disconnect` record is written per session, with `lanius.duration_ms` equal to the injected elapsed time, for a client disconnect, an idle kick and a ping-only close, and that a second close of the same session writes nothing.
- [ ] 2.15 Green: the disconnect handling of the session.

## 3. Geo enrichment (red, green)

- [ ] 3.1 Red: test a `GeoLookup` interface with a `NoGeo` implementation that returns `unknown` and adds no `geo.*` attributes.
- [ ] 3.2 Red: test the MaxMind-backed adapter with a test database (MaxMind test data, Apache-2.0, under `src/test/resources`): a known test address gives the upper-case country code and the ASN and organisation. Then run the same test once with a real DB-IP Lite country file (manual, not committed) to verify the format is read. Record the result in the code pull request.
- [ ] 3.3 Green: the adapter. Red then green: a missing or corrupt file at startup logs a warning and the application starts without geo enrichment (test with a temporary directory, no network).

## 4. Protocol behaviour in the Minestom test environment (red, green)

Each test uses a fresh server instance from the Minestom testing `Env`, drives the ticks explicitly with `env.tick()`, and injects a `java.time.Clock`.

- [ ] 4.1 Red: a status ping returns the configured MOTD and maximum player count, the MOTD does not contain the OneLiteFeather name by default, and the handshake event is recorded with intent `status` and the protocol version.
- [ ] 4.2 Green: the ping handling.
- [ ] 4.3 Red: an offline login with any valid username is accepted, the player spawns in the void world, the login event is written and `lanius.logins` increments with the country from a stub lookup.
- [ ] 4.4 Green: the login path and the void world (air chunks, no persistence).
- [ ] 4.5 Red: the login beyond the player cap is refused with the configured message, and the refusal is not counted as a login.
- [ ] 4.6 Green: the cap.
- [ ] 4.7 Red: with the injected clock advanced by the test (no sleep), an idle player is disconnected after `LANIUS_IDLE_TIMEOUT` and a disconnect event with the session identifier and `lanius.duration_ms` is written.
- [ ] 4.8 Green: the idle tracker reads only the injected clock.
- [ ] 4.9 Red: chat is recorded, truncated to 256 characters, `lanius.chat_messages` increments, and nothing is broadcast to other players.
- [ ] 4.10 Green: the chat handling.
- [ ] 4.11 Red: `/pl`, `/plugins`, `/op`, `/help`, `/login x` and `/register y` return the fixed replies, the argument of `/login` and `/register` is never echoed back, an unknown command returns the unknown-command text with no effect, and `lanius.commands` carries the normalised name.
- [ ] 4.12 Green: the command replies.
- [ ] 4.13 Red: payloads in username, chat, command text and the handshake server address produce payload events and increment `lanius.payloads` with the correct `kind` and `source`.
- [ ] 4.14 Green: payload detection wiring.
- [ ] 4.15 Red: handshake intents `login`, `transfer` and `unknown` are normalised to the contract values, and unrecognised values become `unknown`.
- [ ] 4.16 Green: the intent mapping.
- [ ] 4.17 Red: a cracked client that handshakes with intent `login`, sends a client brand, logs in, sends a chat message and `/op`, and then disconnects, produces the records handshake, login, client_brand, chat, command and disconnect in that order, all with one session identifier.
- [ ] 4.18 Green: the timeline wiring (session object used by every handler).

## 5. Configuration and lifecycle (red, green)

- [ ] 5.1 Red: table-driven test of the configuration from `LANIUS_BIND`, `LANIUS_MOTD`, `LANIUS_MAX_PLAYERS`, `LANIUS_IDLE_TIMEOUT`, `LANIUS_GEO_COUNTRY_DB` and `LANIUS_GEO_ASN_DB`: defaults apply, invalid values (negative cap, zero or unparseable timeout, bind address without port) stop the start with a clear message.
- [ ] 5.2 Green: the configuration record, read from an injected map, not from the process environment.
- [ ] 5.3 Red: on termination, the server stops accepting connections and the telemetry is flushed (`forceFlush` with a ten-second limit), verified with a fake exporter that records the call.
- [ ] 5.4 Green: the shutdown hook.

## 6. Container image and build pipeline

- [ ] 6.1 Gradle: a `dockerContext` task that writes `build/docker-context` with `app.jar` and the Dockerfile, modelled on the grus demo Minestom module. Verification: `heavy ./gradlew build --max-workers=2` is green.
- [ ] 6.2 Dockerfile: `eclipse-temurin:25` JRE base, user `10001`, `EXPOSE 25565`, `ENTRYPOINT` with `-XX:MaxRAMPercentage=75`, no write paths outside `/tmp`. Verification: `docker run --read-only --user 10001 --tmpfs /tmp` starts and serves a ping.
- [ ] 6.3 Dockerfile geo stage: build arguments for the DB-IP Lite country and ASN file URLs, checksum verification, files copied to `/opt/lanius/geo`, attribution text included. Verification: the image contains both files and the startup log reports geo enrichment enabled.
- [ ] 6.4 Smoke test (integration, Testcontainers run through `heavy`): start the image with a free port and an OTLP sink container, ping it with `mcstatus`, and assert that the sink receives the handshake metric and the handshake log record. Wait on the sink's blocking receive with a timeout; no fixed sleeps.
- [ ] 6.5 CI: `java.yml` runs `./gradlew build --max-workers=2` on pull requests and on `main`. A `prototype-images` workflow copied from grus publishes `onelitefeather/lanius` on manual dispatch (tag `prototype-<sha>`); a release job publishes the version tag when release-please creates a release. Verification: the workflow run pushes the image and the signature step succeeds.
- [ ] 6.6 Monthly refresh: a scheduled workflow rebuilds the image so that the DB-IP files stay current. Verification: the schedule appears in the workflow list and a manual dispatch succeeds.

## 7. Documentation

- [ ] 7.1 README: purpose and the disclaimer that the server is a honeypot, the environment variables with defaults, the telemetry contract (metric and log names, attributes), what is stored where and for how long (addresses, usernames, chat text and session records 7 days in Loki; Strix keeps events and sessions 365 days and publishes them per bot; aggregates in Mimir 365 days; no passwords ever), the DB-IP attribution, and the abuse contact.
- [ ] 7.2 Verification: a reviewer compares the README environment table with the configuration record and finds no missing variable.

## 8. Open the code pull request

- [ ] 8.1 Open the code pull request from a branch of `main` with the title `feat(honeypot): add the lanius honeypot server`. The description follows the repository's pull request template, in English, with the spike results from task 1.5 and the verification results from 3.2 and 6.4. It contains no file under `openspec/` and no session attribution line. Verification: `pr-lint` and `java` are green, and `git diff --name-only main` shows no path starting with `openspec/`.
