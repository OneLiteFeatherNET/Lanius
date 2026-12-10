## Why

Three things still make the honeypot look less like a real Paper server than the rest of it does. A legacy server list ping (`0xFE`) gets no answer, so a scanner that uses the old protocol sees a host that does not behave like Paper. A real Paper server sends `minecraft:register` after login with the channels its plugins use, and Lanius sends nothing. And a real server restarts once a day, which Lanius only mentions in a chat line ("Server-Neustart heute um 4 Uhr.") and never does.

BLUF: this change adds three behaviours that a real Paper server has. Legacy pings get the same MOTD, count and maximum as the modern ping, in all three legacy forms. After login the server registers the one plugin channel that the simulated plugins publicly use. A daily restart at a configurable local time (default 04:00 Europe/Berlin) counts down in chat, kicks visitors with Paper's shutdown message, goes silent for 45 to 90 seconds, and then brings the fake players back over ten minutes. Every connection during the restart is still recorded, marked with a boolean attribute. Nothing new is stored, and the Kubernetes probes stay green because internal sources are answered as before. The restart depends on `align-simulation-across-pods`, because both pods must restart and recover at the same instant.

**Commit type and scope:** `feat(honeypot)`. The code pull request is titled `feat(honeypot): add legacy ping, plugin channels and daily restart`. It is implemented after `align-simulation-across-pods` is merged.

**Current state:**

- Legacy: `sim/paper/LegacyPing` builds the 1.4 to 1.6 kick packet and the beta answer, but nothing in `src/main` calls it. Minestom 2026.10.07 has a client class `LegacyServerListPingPacket` and a helper `ServerListPingType.getLegacyPingResponse`, but no code path in the jar dispatches the packet: the only reference to it is its own class file, and `StatusListener` handles only `StatusRequestPacket` and the ping request. Lanius does not answer legacy pings today.
- Channels: after login only the `minecraft:brand` message is sent. Incoming plugin messages are filtered in `Honeypot.onPluginMessage`: only `minecraft:brand` is recorded (`client_brand`). Every other channel is dropped without a record, and no payload of a plugin message is evaluated.
- Restart: one chat line in `ChatLines` ("Server-Neustart heute um 4 Uhr."). No restart happens.

## What Changes

- **Legacy server list ping:** the three legacy forms (`0xFE` alone for beta, `0xFE 0x01` for 1.4 to 1.5, and `0xFE 0x01 0xFA` with `MC|PingHost` for 1.6) get the same MOTD, online count, maximum and `Paper <version>` as the modern status. They are answered at the accepted socket, before Minestom decodes the bytes, because Minestom does not dispatch the legacy packet in the pinned version (design.md, decision 1). Each legacy ping is recorded as a handshake with intent `legacy`.
- **Plugin channel registration:** after login the server sends `minecraft:register` with the one channel that a simulated plugin publicly uses: `WECUI`, registered by WorldEdit (design.md, decision 3). Incoming plugin messages stay ignored except the brand. The channels that the client sends are not recorded beyond the brand, as today.
- **Daily restart:** `LANIUS_RESTART_AT` (local `HH:mm`, default `04:00`, empty disables) in the zone of `LANIUS_FAKE_ZONE`. Countdown lines at 15, 5 and 1 minutes and at 10 to 1 seconds, in mixed German and English. At the restart instant, real visitors are disconnected with Paper's shutdown message (`Server closed`). For 45 to 90 seconds (per date, from the seed) status pings, legacy pings and logins get no answer and the connection is closed. Afterwards fake players rejoin over ten minutes until the curve is reached.
- **Telemetry marks:** connections during the downtime are recorded exactly as now, and their `handshake` and `login` events carry the boolean attribute `lanius.downtime`. Legacy pings carry `lanius.ping_kind`. No metric gets a new label or a new name.

## Capabilities

### New Capabilities

- `honeypot-daily-restart`: the schedule of the daily restart, the countdown, the kick, the downtime and the ramp.

### Modified Capabilities

- `honeypot-protocol-fidelity` (from `simulate-paper-server`): ADDED "Legacy pings are answered at the accepted socket", which completes "Legacy server list ping answers like Paper" of `simulate-paper-server` with the three forms and the wiring. ADDED-only, because that change is not archived yet.
- `honeypot-server-identity` (from `simulate-paper-server`): ADDED "Plugin channels are registered like Paper" and "Client plugin messages are ignored".
- `honeypot-telemetry` (from `add-honeypot-server`): ADDED "Legacy pings are recorded as handshakes" and "Downtime connections are marked, not dropped".

## Impact

- **Code:** a socket-level responder in `traffic/` for the first read of an accepted channel; `LaniusConfig` gets `restartAt` (parsed, empty disables, invalid fails at startup); a `Restart` schedule class (pure); `Honeypot` gets the downtime checks in the ping, configuration and legacy paths; `Simulation.onSpawn` sends `minecraft:register`; `Fields` gets `PING_KIND` and `DOWNTIME`.
- **Configuration:** one new variable, `LANIUS_RESTART_AT`, default `04:00`. The Kubernetes-FLUX deployment needs no change; if the operator wants no restart, it sets the variable to empty.
- **Telemetry storage:** two new attributes on existing events, one new `intent` value (`legacy`) and one `protocol_version` value (`legacy`) on the existing `lanius.handshakes` counter. Series grow by the bounded values only.
- **Dependencies:** requires `align-simulation-across-pods` (pure set, ramp cap). No Minestom change.

## Privacy

Nothing new is stored. The restart config is not personal. The new attributes are a boolean and a fixed three-value enum. Passwords are never stored or logged; the restart and the legacy path never see a password, and the refusal during the downtime is decided before any login data is read.

## Out of scope

- The Server Links packet (1.21). It was decided earlier not to show domains or links.
- RCON and any command change: no new command, no change to an existing command reply.
- Closing other protocol differences (configuration packet order, registry data); these remain listed as known limitations.
- Plugin channels of the other simulated plugins: no public evidence was found for them in this proposal (design.md, decision 3).

## Open questions

- Whether real Paper 1.21 publishes `WECUI` as the bare identifier or in a namespaced form in `minecraft:register`. Verified with a packet capture against a real Paper server during apply (manual).
- Whether the probes of the Kubernetes deployment reach Lanius from internal addresses only. The repository does not hold the probe definitions; a check against Kubernetes-FLUX is needed before the restart goes live (manual).
