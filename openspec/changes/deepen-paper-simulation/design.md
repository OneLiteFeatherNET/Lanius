## Context

Lanius is a honeypot on Minestom `2026.10.07-26.2`. The simulated Paper server (`simulate-paper-server`) and its telemetry (`add-honeypot-server`) are merged. This change adds three behaviours. It depends on `align-simulation-across-pods`: the restart is a function of (seed, instant, zone), and the pods recover to the same set at the same second only if the set is pure.

Facts checked in the code and in the pinned jar:

- `Honeypot.onPluginMessage` returns early for every channel except `minecraft:brand`. Only the brand is recorded (`client_brand`). Payloads of plugin messages are not evaluated.
- `Honeypot.onPing` handles `ServerListPingEvent`. Modern status pings are recorded through the handshake with intent `status` (`Honeypot.intentName`).
- Minestom 2026.10.07: `network/packet/client/status/LegacyServerListPingPacket` exists; `ServerListPingType` has `LEGACY_VERSIONED` and `LEGACY_UNVERSIONED` and `getLegacyPingResponse`. `StatusListener` dispatches `StatusRequestPacket` and `ClientPingRequestPacket` only. The class is referenced nowhere else in the jar. Legacy pings are not answered by Minestom.

## Telemetry contract

**New attributes on existing names:**

- `lanius.downtime` (boolean, event attribute only): on the events `handshake`, `login` and the legacy `handshake`, when the connection arrived during a downtime. Absent otherwise.
- `lanius.ping_kind` (string, event attribute only): on a legacy `handshake`, one of `beta`, `legacy_1_4` (the form `0xFE 0x01`, 1.4 to 1.5) or `legacy_1_6` (`0xFE 0x01 0xFA`, with `MC|PingHost`). Absent on every other event.

**New values on existing metric attributes (no new metric, no new label):**

- `lanius.handshakes` with `intent="legacy"` and `protocol_version="legacy"` for a legacy ping, with the existing `country` attribute. The counter's names and labels stay as they are.

**Unchanged:** the event names; the counters `lanius.logins`, `lanius.commands`, `lanius.chat_messages`, `lanius.client_brands`, `lanius.payloads`, `lanius.bytes`; the gauge `lanius.simulated_players`; the counter `lanius.simulation_interactions`. Downtime does not add a metric label, so the downtime is not a series.

**Not added:** no log event, no metric, no per-player value, no password, no account name.

## Decisions

### 1. Legacy ping: answered at the accepted socket

**Options**

- **A. Minestom registry override, like `LoginStartOverride`.** Replace the packet parser of the handshake state with one that reads `0xFE` as a legacy frame. Rejected: Minestom's frame decoder reads a VarInt length, and `0xFE 0x01` is the start of a 254-byte frame, so the decoder waits for more bytes. A legacy ping could then not be answered in time.
- **B. Use Minestom's legacy packet.** Rejected for the pinned version: `LegacyServerListPingPacket` exists, but nothing dispatches it. Using it would need the same parser override as A, plus a dispatch that Lanius writes itself.
- **C. Responder in the `traffic` layer on the accepted channel.** Chosen. `CountingSocketChannel` already wraps every accepted channel before Minestom reads it (`measure-connection-traffic`). On the first read of a connection, if the bytes are a legacy request, the responder writes the answer through the delegate channel and returns end of stream to Minestom, which then closes the connection.

**Recognition rule** (applies to the first read only):

- exactly `0xFE`: beta form;
- `0xFE 0x01` and nothing else: 1.4 to 1.5 form;
- `0xFE 0x01 0xFA` followed by the `MC|PingHost` data: 1.6 form.

Any other first byte goes to Minestom unchanged.

**Consequences and risk**

- A modern handshake whose length is 254 (a server address of about 250 characters) starts with `0xFE 0x01 0x00`, so it is not a legacy request by the rule above. A modern client whose first TCP read carries only `0xFE` would be misread as beta; the server address is capped at 255 characters by Lanius today. The apply step checks this with a real client and records the result.
- The answer is built from the same values as the modern status: the MOTD (`LANIUS_MOTD`), the online count (fake players plus admitted players on this pod), the maximum (`LANIUS_DISPLAY_MAX_PLAYERS`) and `Paper <version>`. `LegacyPing` builds the bytes; the values come from `Simulation.status` or from the configuration when the simulation is off. During a downtime the responder writes nothing.
- Session: the responder has no `PlayerConnection`. The legacy connection gets a session from the sessions registry keyed by the accepted channel, as `AcceptObserver` already supplies it. The apply step extends the registry key if needed; if that is too invasive, the record is written without a session, and this is written up as a deviation in the code pull request.
- Byte counting: the wrapper is the counter of the connection, so the `disconnect` record of a legacy ping carries its bytes as for any connection.

### 2. Plugin message handling

**Decision:** `onPluginMessage` keeps ignoring every channel except `minecraft:brand`. No plugin message is recorded or evaluated beyond the brand record that exists today.

**Reasons:** Paper does not interpret the channels of plugins that a visitor sends either; a scanner that sends on `worldedit:cui` gets no special answer.

**Consequence:** the channels a client sends are not recorded, as today. This is stated, not changed.

### 3. Channel registration: one channel with public evidence

**Decision:** after login (in `Simulation.onSpawn`, after the brand), the server sends `minecraft:register` with the null-separated channel list `worldedit:cui`.

| Channel | Plugin | Source | Status |
|---|---|---|---|
| `worldedit:cui` | WorldEdit (simulated as 7.3.9) | WorldEdit source, `WorldEditPlugin.CUI_PLUGIN_CHANNEL = "worldedit:cui"` (worldedit-bukkit); the bare `WECUI` name is the pre-1.13 form | registered |
| `luckperms:update` | LuckPerms | only a Redis messenger constant in the LuckPerms source; no evidence for the plugin messaging service | not registered |
| all other simulated plugins | — | not checked in this proposal | not registered |

**Reasons:** the requirement allows only channels with public evidence from the simulated plugins. Only WorldEdit and LuckPerms were checked; the other 23 simulated plugins register nothing in this design, and their evidence is a follow-up, not a guess.

**Identifier form:** modern WorldEdit registers the namespaced `worldedit:cui`; the bare `WECUI` is the pre-1.13 name and would itself be a fingerprint. A capture against a real Paper server during apply confirms the form (manual); the list changes only if the capture disagrees.

### 4. Daily restart schedule

**Decision:** a pure class `Restart` computes, from (seed, instant, zone, configured time):

- the restart instant `T(d)` for the date `d`: `d` at `LANIUS_RESTART_AT` in the zone (a local time in a DST gap moves forward, as `ZonedDateTime` does);
- the downtime `D(d)` in seconds: `45 + floor(unit(h(seed, epochDay(d))) * 46)`, so `D` is in [45, 90];
- the state at instant t: `DOWN` when `T ≤ t < T + D`; `RAMP` when `T + D ≤ t < T + D + 600 s`; otherwise `UP`. The most recent restart `≤ t` is searched for the current date and the previous date, so a restart at 23:59 is handled across midnight.
- the online cap `N(t)` used by `align-simulation-across-pods`: `0` in `DOWN`; in `RAMP` `min(target(t), ceil(target(t) * (t - (T + D)) / 600 s))`; in `UP` the target. The set is the top `N(t)` by rank, as before.

**Countdown:** broadcast lines at `T − 15 min`, `T − 5 min`, `T − 1 min`, and `T − 10 s` to `T − 1 s`. Each line is keyed by (date, threshold) and sent at most once per process. A process that starts inside a countdown does not replay the lines it missed; both pods announce at the same instants when both are running.

**Kick:** at `T` every real visitor is disconnected with Paper's shutdown message `Server closed`. The kick is keyed by the session, so each visitor is kicked once; the `disconnect` record is written as it is for any disconnect.

**Downtime refusals** (public sources only, see decision 5):

- status ping: the `ServerListPingEvent` is cancelled, so Minestom sends no response and closes the connection (verified in the test of task group 4);
- legacy ping: the responder writes nothing and returns end of stream;
- login: the `AsyncPlayerConfigurationEvent` is refused and the connection is closed. The login record is written before the refusal, as today, with `lanius.downtime=true`.

**Consequences:** the counters are unchanged by the downtime; the records are complete; the downtime is visible in the events and not as a gap in the data.

### 5. Probes stay green

**Decision:** the downtime refusals apply only to public sources, the same predicate `SourceAddress::isPublic` that already decides silence. Connections from internal addresses are answered as before.

**Reasons:** the Kubernetes probes must not fail during the restart, and the pod itself does not restart. The repository does not contain the probe definitions; the apply step confirms that the probes come from internal addresses (manual, Kubernetes-FLUX).

**Consequence:** an external uptime monitor would see the 45 to 90 seconds of downtime each day. This is documented in the README.

### 6. Configuration

- `LANIUS_RESTART_AT`: local `HH:mm`, default `04:00`; empty disables the restart completely (no countdown, no kick, no downtime, no ramp). Any other value is rejected at startup with a message naming the variable.
- The zone is `LANIUS_FAKE_ZONE` (default `Europe/Berlin`); no separate zone key.

## Behaviour

- Legacy pings answer the same MOTD, count and maximum as the modern ping at the same second.
- During `DOWN` no status, legacy ping or login is answered; their connections are still recorded.
- After `DOWN`, the count rises from 0 to the curve over ten minutes; both pods show the same count at the same second.
- With the restart disabled, the behaviour of the merged change is unchanged, including the chat line about the 4 o'clock restart, which is kept as flavour text.

## Known limitations

- A legacy ping of 1.6 is answered from its first read; the `MC|PingHost` data that follows is not read.
- The restart changes the visible population only; the fake chat and reactions stop with the population, which matches a real restart.
- A fingerprinter can still distinguish the answers by protocol details (configuration packet order, registry data, timing). This is the known limitation of `simulate-paper-server`, not closed here.

## Risks

- Misreading of a long modern handshake as a legacy ping (decision 1). Mitigation: the rule of the first read, a test with a 254-byte handshake, and a manual check with a real client.
- Sessions keyed by channel (decision 1). Mitigation: the apply step decides between the key extension and a session-less record, and the decision is recorded in the code pull request.
- DST days: the restart is a local time. The Europe/Berlin spring gap (02:00 to 03:00) does not contain 04:00, so the default is unaffected; a configured time inside a gap moves forward as `ZonedDateTime` does, and task 3.5 pins that.
