## Context

Lanius is a low-interaction honeypot for Minecraft Java Edition. It answers the first packets that scanners and bots send to a Minecraft server on the internet, records what they do, and exports the result as telemetry. The goal is to measure the scanning landscape for the OneLiteFeather website; the aggregates reach the public through the Strix stats API (change `add-stats-api`). The per-bot view (what each source address did and when it was last online) reaches the public through the same service and the Launchpad threat landscape page.

The repository `Lanius` currently holds only the Apache-2.0 `LICENSE`. This change creates the application.

Runtime placement, decided in Kubernetes-FLUX (`add-minecraft-honeypot`): one Deployment of two replicas on the Helsinki edge nodes (`topology.kubernetes.io/zone: hel01`), a LoadBalancer Service on a VIP from Cilium pool `lb-fr01` with `externalTrafficPolicy: Local`, and a port forward of a spare public IPv4 address on fw01. The pod therefore receives the real client address on TCP 25565 and no PROXY protocol header.

Constraints that shape the design:

- Usernames, chat and command text are attacker-controlled. Lanius never evaluates them, never logs passwords, and keeps raw addresses out of metrics.
- The pod has no service account token, no secrets and no egress except the OTLP receiver, so a compromised process reaches nothing else.
- The image runs as a non-root user with a read-only root filesystem.

## Goals / Non-Goals

**Goals**

- Answer status pings with a believable server list entry and accept offline logins into an empty void world, so that scanners continue to the next step.
- Record handshakes, logins, client brands, chat messages, commands and payload patterns with the fixed names and normalised values of the telemetry contract below, grouped by session so that the events of one connection can be replayed in order.
- Export OTLP/HTTP through the OpenTelemetry Java SDK with autoconfigure, configured by standard environment variables only.
- Ship a container image that passes a restricted Kubernetes pod security profile.

**Non-Goals**

- A playable server: no world persistence, no gameplay, no plugins, no skins.
- Mojang authentication, PROXY protocol support, or any coordination between replicas.
- Storage of any kind inside Lanius (no database, no files other than temporary data).
- Dashboards, alerting and the public API (Strix and Launchpad).

## Telemetry contract

This is the contract Strix queries and Kubernetes-FLUX routes. Names are fixed; changing one is a breaking change for Strix.

**Metrics** (OpenTelemetry counters, monotonic, no unit set):

| OTel name | Attributes |
|---|---|
| `lanius.handshakes` | `intent` in {status, login, transfer, unknown}; `protocol_version` (decimal string); `country` (ISO 3166-1 alpha-2 upper case, or `unknown`) |
| `lanius.logins` | `country` |
| `lanius.client_brands` | `brand` (normalised, see below) |
| `lanius.commands` | `command` (normalised, see below) |
| `lanius.chat_messages` | none |
| `lanius.payloads` | `kind` in {jndi, url, oversized}; `source` in {username, chat, command, server_address} |

Never put an IP address, a username, a session identifier, raw text or an ASN into a metric attribute.

Normalisation (pure functions, unit tested):

- **brand:** lower case, trimmed; empty or missing becomes `none`; anything outside `[a-z0-9._-]` or longer than 32 characters becomes `other`; any other value that passes the check is kept (for example `vanilla`, `fabric`, `lunarclient`).
- **command:** first token, lower case, leading `/` removed, `namespace:` prefix removed; kept only if it is in the allowlist `op, deop, pl, plugins, ver, version, about, help, login, l, register, reg, gamemode, gm, give, kill, ban, kick, stop, reload, rl, lp, luckperms, pex, sudo, execute, fill, setblock, tp, whitelist, say, me, msg`; otherwise `other`.
- **payload kind:** `jndi` if the text contains `${` (case-insensitive); `url` if it contains `http://` or `https://`; `oversized` if it is longer than 256 characters. Each kind counts once per text.

**Logs** (one OTLP log record per event, severity INFO, body is the event name). Attributes, absent when not applicable:

- `lanius.event` in {handshake, login, client_brand, chat, command, payload, disconnect}
- `lanius.session_id`: random UUID, one per accepted TCP connection, on every record of that connection (also for ping-only connections). Never a metric attribute.
- `lanius.duration_ms` on `disconnect` only: milliseconds from the moment the connection was accepted until the disconnect, measured with the injected clock.
- `client.address` (source IP as a string), `lanius.intent`, `lanius.protocol_version`, `lanius.server_address` (hostname the client typed, truncated to 255), `lanius.server_port`
- `lanius.username`, `lanius.client_brand` (raw, truncated to 64), `lanius.command` (normalised)
- `lanius.text` (raw chat or command text, truncated to 256). For `login`, `l`, `register` and `reg` only the command name is written. Passwords are never logged or stored.
- `lanius.payload_kind`, `lanius.payload_source`
- `geo.country`, `geo.asn`, `geo.as_org` (only when a geo database is loaded)

Resource and identity: `OTEL_SERVICE_NAME=lanius`, no `service.namespace`. Alloy maps `service.name` to the Mimir `job` label, so the series carry `job="lanius"`.

## Decisions

### 1. Client address: externalTrafficPolicy Local on the Helsinki edge

**Context and problem:** scanners must reach the server through a public address, and the honeypot must see the real client address for logs and for geo lookups.

**Decision drivers:**

- The real source address reaches the pod, with no extra component outside GitOps.
- The path is short and symmetric, as in the Helsinki ingress design (Kubernetes-FLUX `add-helsinki-anycast-ingress`).
- Nothing is added between the internet and the pod that could rewrite or truncate the stream.

**Considered options:**

- **A. Pods on the Helsinki edge nodes, Service with `externalTrafficPolicy: Local`.** The source address is kept. Cilium announces the VIP only from nodes with a ready pod.
- **B. PROXY protocol.** Minestom supports it (`ServerFlag.PROXY_PROTOCOL`). It needs a proxy that adds the header: HAProxy on fw01, which is not managed by GitOps, or an extra in-cluster relay that adds a second hop.
- **C. Pods on fr01 with `externalTrafficPolicy: Cluster`.** The source address is replaced by a node address, and the traffic crosses the inter-site link twice.

**Decision:** A.

**Consequences:**

- Pods are pinned to hel01. If none of the three edge nodes runs a ready Lanius pod, the VIP is withdrawn and the honeypot is offline. There is no fallback to fr01, because fr01 pods would require source NAT.
- Replies leave through the edge nodes' default gateway fw01, which keeps the path symmetric.
- Option B stays available if the topology changes; it would then need the PROXY protocol flag in Lanius configuration.

### 2. Telemetry: OpenTelemetry SDK in the application, not the Java agent

**Context and problem:** the honeypot emits a fixed set of metrics and events. Its server logs contain player names and addresses, and the telemetry must not carry them outside the contract.

**Decision drivers:**

- No automatic export of application log lines, which would leak usernames, addresses and chat through the logs pipeline.
- Exact metric names and attribute sets, with no extra resource or instrumentation attributes.
- A smaller image and no instrumentation of Minestom internals that the honeypot does not need.

**Considered options:**

- **A. OpenTelemetry Java SDK with autoconfigure, explicit counters and an explicit logs API.** Chosen.
- **B. Java agent.** Its OTLP log exporter is enabled by default since agent v2 (verified with Context7 in the OpenTelemetry Java instrumentation changelog). It would export every log line the server writes, and it adds resource attributes and automatic instrumentation that the contract does not allow.
- **C. Logging bridge only (Log4j or SLF4J to OTLP).** The same leak as B, without the metric naming control.

**Decision:** A. Set `OTEL_EXPORTER_OTLP_PROTOCOL=http/protobuf` and `OTEL_EXPORTER_OTLP_ENDPOINT` explicitly in the deployment; do not rely on defaults.

**Consequences:** Lanius owns the normalisation code, which is tested, and nothing is exported except the events and counters the code emits.

### 3. Geo enrichment from DB-IP Lite, read locally

**Context and problem:** the contract needs a country code for metrics and optionally an ASN and organisation for logs. The lookup must not send attacker addresses to a third party, and the data must be licensed for an image.

**Decision drivers:**

- No per-address network call from the pod, which has no egress except the OTLP receiver.
- A license that allows redistribution inside an image, with attribution.
- Startup must not depend on the database; a missing or broken file only removes the enrichment.

**Considered options:**

- **A. DB-IP Lite country and ASN files (CC BY 4.0), read with the MaxMind GeoIP2 reader, fetched at image build time.** Chosen.
- **B. MaxMind GeoLite2.** Requires an account key for updates and carries a redistribution license that would need review inside an image.
- **C. Online lookup API per address.** Needs egress, is rate limited, and gives a third party every attacker address.

**Decision:** A. The files are optional at runtime. Without them, `country` is `unknown` and no `geo.*` log attributes are written. The attribution is printed in the README and shown on the Launchpad page (change `add-threat-landscape-page`).

**Consequences:** the image is rebuilt when the database is refreshed (monthly schedule, see tasks). The DB-IP MMDB format is read through the MaxMind reader; compatibility is verified in task 3.2 with a real file.

### 4. Aggregates as metrics, events as logs

**Context and problem:** the public statistics need trends over 30 days (Mimir retains 365 days), while unique sources and per-event review need the raw addresses, which may be kept only for 7 days (Loki retains 7 days).

**Decision drivers:** bounded cardinality in Mimir; raw addresses only where the retention is short; one telemetry pipeline (Alloy).

**Considered options:**

- **A. Counters with bounded attributes in Mimir, one log record per event in Loki.** Chosen; it is the contract.
- **B. Metrics only.** No unique sources and no event review.
- **C. Logs only.** Every aggregate would be a LogQL query over the full range.

**Decision:** A.

**Consequences:** the number of series is the product of the bounded attribute values. Countries are about 250 codes, protocol versions are a few dozen, and the other attributes are small enumerations. Mimir's series limit must be checked during rollout (see tasks).

### 5. Sessions: one identifier per connection, ordered records

**Context and problem:** Strix must show what a bot did, in order, and when it was last online. The records of one connection must be grouped, and records of different connections must never be mixed up.

**Decision drivers:**

- A new identifier per connection, with no state kept by Lanius and no coordination between replicas.
- Records of one connection can be ordered without relying on arrival order at Loki.
- Testable without randomness or wall-clock reads in the test.

**Considered options:**

- **A. Random UUID per accepted TCP connection.** Chosen. Generated on accept with `UUID.randomUUID()` (backed by SecureRandom) and held by a session object together with the accept instant from the injected `Clock`. Tests inject a `Supplier<UUID>`.
- **B. Derived from source address and start time.** Rejected. Several connections from one NAT address, or from one bot within the same second, would share an identifier.
- **C. Minestom connection or player identifier.** Rejected. It is not defined for connections that never log in, and it is not guaranteed to be unique across restarts.

**Decision:** A.

**Ordering within a session:**

- Each record takes its timestamp from the injected clock, but never less than the timestamp of the previous record of that session. If the clock reads earlier, the timestamp repeats the previous one, so timestamps within a session are non-decreasing.
- Records of one session are emitted under a lock on that session, so they reach the SDK in the order they were decided.
- Records with equal timestamps keep their emission order. Strix sorts by timestamp and uses the session identifier as the grouping key.
- No order is guaranteed across sessions.

**Consequences:**

- Loki must accept out-of-order entries within its stream window (unordered writes, the default in current Loki), because records of concurrent sessions interleave in one stream. Kubernetes-FLUX `add-minecraft-honeypot` checks this setting at deployment.
- A record lost in transit leaves a gap in the timeline. A lost disconnect record leaves `ended_at` empty in Strix, so the gap is visible rather than guessed.

## Behaviour

- **Server list ping.** A fixed, generic MOTD and a player maximum (default 20). The MOTD must not use the OneLiteFeather name or logo, and it must not name a real server. The handshake intent and protocol version are recorded.
- **Login.** Any valid offline username is accepted. The player spawns in an empty void world (air chunks, no persistence). An idle player is disconnected after `LANIUS_IDLE_TIMEOUT` (default 60 s), measured with an injected `java.time.Clock`.
- **Chat.** Recorded (text truncated to 256 characters). Nothing is broadcast to other players.
- **Commands.** `/pl`, `/plugins`, `/op`, `/help` answer with fixed texts. `/login` and `/register` answer with a fixed success text and never echo or store the argument. Any other command answers with the vanilla-style unknown-command text and has no effect.
- **Payloads.** Checked in username, chat, command text and the server address of the handshake.
- **Configuration** (environment variables): `LANIUS_BIND` (default `0.0.0.0:25565`), `LANIUS_MOTD`, `LANIUS_MAX_PLAYERS`, `LANIUS_IDLE_TIMEOUT`, `LANIUS_GEO_COUNTRY_DB`, `LANIUS_GEO_ASN_DB`, plus the standard `OTEL_*` variables.
- **Sessions.** Every accepted connection opens a session, including ping-only connections. The session closes with exactly one `disconnect` record, however the connection ends.
- **Stateless replicas.** Each replica has its own player cap and its own counters. Strix sums the series across replicas.

## Risks / Trade-offs

- **Telemetry loss.** When the path to Alloy is down, the SDK buffers in memory and drops on overflow. Counts are therefore lower bounds during outages. Mitigation: bounded queues with the SDK defaults; the gap is visible as a flat line in Mimir.
- **Scan volume.** Internet scanners can open many connections. Mitigation: the player cap, the idle timeout, and the source limits on fw01 (Kubernetes-FLUX). The limits reduce what is recorded per scanner, so they must be reported with the statistics.
- **Minestom API gaps.** The handshake intent, the client brand and the chat and command events may not all be public API in the chosen Minestom version. Mitigation: spike in tasks group 1 before any production code; if a value is not reachable, the change returns to the proposal with the affected metric removed rather than guessed.
- **Privacy.** Raw addresses, usernames, chat and command text are kept for 7 days in Loki and 365 days in Strix's database, and the per-bot view publishes them. This is personal data under GDPR. Mitigation: passwords are never recorded; text is truncated to 256 characters and rendered as plain text; bot detail pages are `noindex`; retention is 365 days with a daily deletion job; the privacy notice on Launchpad names a removal contact. The legal basis and the notice wording need the maintainer's review.
- **Timeline gaps.** Records lost during a collector outage leave holes in a session timeline, and a lost disconnect record leaves a session open downstream. Mitigation: the bounded buffer described above; the gap stays visible in Strix.
- **Abuse reports.** A public honeypot receives abuse complaints from hosting providers. The README names the contact and the purpose.

## Migration Plan

1. Merge the proposal (`docs(openspec): propose add-honeypot-server`).
2. Merge the code pull request `feat(honeypot)`.
3. Release 0.1.0 with release-please and publish the image (Kubernetes-FLUX `add-minecraft-honeypot`, group 2).
4. Deploy in Kubernetes-FLUX without public exposure, then verify and expose.

**Rollback:** the image tag is pinned in Git; revert the Flux change or pin the previous tag. Removing the Deployment withdraws the VIP.

## Open Questions

1. Which Minestom 2026.10.07-26.2 API exposes the handshake intent, the client brand and the chat and command events? Answered by the spike (tasks group 1).
2. Should unknown commands answer with the vanilla text or stay silent? The default is the vanilla text, to avoid an obvious difference from a real server.
3. Replica count: two replicas on two of three edge nodes. Revisit after measuring the resource use under a scan.
4. Where the DB-IP attribution must appear, beyond the README and the Launchpad page.
5. Whether the image is also published to GHCR; the Kubernetes-FLUX reference uses Harbor.
6. Who handles removal requests for bot addresses, and how fast they take effect in the per-bot view. Needed before go-live.
