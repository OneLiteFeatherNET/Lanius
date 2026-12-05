## Why

Every Minecraft Java server with a public address receives a steady stream of automated traffic: scanners that sweep address ranges for the default port, status-ping bots that collect server lists, and login bots that try cracked (offline-mode) accounts and exploit strings such as JNDI lookups in usernames or chat. The OneLiteFeather network has no measured picture of this traffic. Operators can only guess how many probes arrive, which client brands and commands they send, or whether exploit payloads are tried, and visitors hear about the threat only in general terms.

BLUF: this change adds **Lanius**, a low-interaction Minecraft honeypot. Lanius answers server-list pings with a believable entry, lets offline-mode clients log in to an empty void world, records what they type and sends, and gives fake replies to a handful of commands. It is built to observe, not to serve players. It runs on the Helsinki edge nodes and listens on TCP 25565 of a dedicated public address, so the scanners that reach it are the same ones that reach the real servers. Everything it sees is exported as counters and session events. The public website shows the aggregates and, per bot (source address), what the bot did and when it was last online, similar to the per-host view of Shodan. Operators see the same data.

**Commit type and scope:** `feat(honeypot)`. The code pull request is titled `feat(honeypot): add the lanius honeypot server`.

## What Changes

- **New repository Lanius** (Java, Minestom). A single server process that implements just enough of the Minecraft Java protocol for status pings, offline-mode login into a void world and chat and command handling.
- **Believable front door:** server-list pings get a fixed message of the day, a version name and a plausible player count that never exceeds the configured cap.
- **Observation of every connection:** the intent of each handshake (status, login, transfer or unknown), the protocol version announced (also for versions the honeypot does not implement), the address the client typed, and the real source address of the connection.
- **Session timelines:** every TCP connection gets a random session identifier, also when it only pings. The handshake, login, client brand, chat messages, commands, payloads and a closing disconnect record carry that identifier, in order and with the connection duration, so the events of one connection can be replayed.
- **Empty void session:** an admitted client stands in an empty world. Nothing the client does changes the world, and no other client can see it.
- **Fake command replies:** only `/pl`, `/plugins`, `/op`, `/login`, `/register` and `/help` get fixed replies. `/login` and `/register` confirm that the attempt happened; the password text is never stored or logged. Every other command gets the standard unknown-command reply.
- **Session limits:** idle sessions are disconnected, and concurrent players are capped.
- **Attack detection:** commands are reduced to a small allowlist of names, the client brand is recorded, and payload kinds (JNDI-style lookups, embedded URLs, oversized text) are detected in usernames, chat, commands and server addresses.
- **Telemetry:** counters and event records are exported over OpenTelemetry (OTLP) to the cluster collector. Country is attached from an optional DB-IP Lite database. Metric labels never carry addresses, names, raw text or session identifiers. If the collector is unavailable, the honeypot keeps running.

## Capabilities

### New Capabilities

- `honeypot-handshake-observation`: how pings and handshakes are answered, classified and recorded, including unsupported protocol versions and the real source address.
- `honeypot-session`: what an admitted client experiences (offline login, void world, fake command replies, idle kick, player cap) and what it cannot change.
- `honeypot-attack-detection`: command normalization against the allowlist, payload kinds, client brand.
- `honeypot-telemetry`: which counters and event records leave the honeypot, what they may and may not contain, how session records let the public per-bot view rebuild each bot's timeline, and how it behaves when the collector or the country database is missing.

### Modified Capabilities

- None. This is a new repository.

## Impact

- **Repository:** new `Lanius` repository. No existing repository changes in this change.
- **Deployment:** out of scope here. The Kubernetes-FLUX change `add-minecraft-honeypot` deploys the image, the public address and the network policy. The statistics service `Strix` (change `add-stats-api`) reads what this change exports.
- **Telemetry storage:** counters go to Mimir with 365-day retention. Event records go to Loki with 7-day retention. The downstream statistics service `Strix` (change `add-stats-api`) copies the event records into its own PostgreSQL database and keeps events and sessions for 365 days, so that the public per-bot view can show history. Source addresses therefore appear in public output, per bot, with that bot's sessions and events. Aggregates stay in Mimir.
- **Privacy:** source addresses are personal data under GDPR, also when they belong to scanners. By the maintainer's decision, the public website publishes them per bot, with that bot's sessions, timeline and last-seen time, for 365 days. Chat and command text appear there truncated to 256 characters and rendered as plain text. Passwords are never recorded. The processing rests on legitimate interest (Art. 6(1)(f) GDPR, IT security research); this basis needs the maintainer's review. The public Datenschutz notice must name this processing, its retention and a removal contact before the per-bot view goes live (dependency for `add-threat-landscape-page`, see Open questions).
- **Dependencies:** a DB-IP Lite country database is optional. Its licence (CC BY 4.0) requires attribution, which the public page carries.

## Out of scope

- Bedrock Edition, Forge or Fabric mod loading, plugins, datapacks and real worlds.
- Any authentication against Mojang or other session services. Offline mode only.
- Storing, verifying or hashing passwords.
- Active probing or scanning of other hosts. Lanius only receives connections.
- Blocking or banning clients. Rate limiting is an edge concern (fw01), not part of the honeypot.
- IPv6. The Helsinki edge has no public IPv6 address for this service.
- Any dashboard, API or public output. That is `add-stats-api` and `add-threat-landscape-page`.

## Open questions

- Should the honeypot answer unknown commands with the standard unknown-command reply (this proposal) or stay silent? Silence is simpler, but a real server does reply, and bots may notice the difference.
- The exact idle timeout and player cap default are design decisions.
- Who receives removal requests for bot addresses, and how fast an address is removed from the per-bot view. Needed before go-live.
