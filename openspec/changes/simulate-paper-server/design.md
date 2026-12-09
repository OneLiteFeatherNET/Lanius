## Context

Lanius is a Minecraft Java Edition honeypot on upstream Minestom `2026.10.07-26.2` (`gradle/libs.versions.toml`). Today it presents a Minestom-style status with a low player count, puts every visitor into an empty void instance, answers commands with short generic text, and records what visitors send. The `openspec/config.yaml` context describes it as low-interaction and empty-world. The maintainer wants bots to stay longer and show more behaviour, so the honeypot should look like a busy Paper network.

The change builds on `add-honeypot-server` (sessions, handshake, login, chat, command and payload records, the admission cap and the privacy rules of those records). It does not change those records. Fake players are presentation only: they are rendered to visitors through packets and entities, never through `PlayerConnection`s, sessions or the event handlers that record visitor activity.

## Goals / Non-Goals

**Goals**

- The status ping, the brand, the commands and the lobby look like a Paper and EssentialsX network with a population that follows a believable day.
- Visitors see the same fake players in the tab list, the ping sample, `/list` and the join and leave messages.
- Visitors can reach a lobby with life in it: walking players, chat, a sidebar, a server selector.
- Fake players produce no telemetry. The existing records of visitors stay unchanged.
- Protocol answers that a real Paper server gives (legacy ping, optional query) are covered, with their telemetry contract named.

**Non-Goals**

- Closing every protocol difference from Paper (see Known limitations).
- LLM chat, external services, real skins, real identities.
- Working gameplay, inventories, world editing, or any server connection beyond a message.

## Telemetry contract

This change adds no metric. It adds one log event, and only when the GameSpy4 query is enabled.

**Unchanged (existing names and attributes):** the events `handshake`, `login`, `chat`, `command`, `payload`, `client_brand`, `disconnect`; the metrics and counters defined by `add-honeypot-server` and `measure-connection-traffic`. The `/login` and `/register` commands keep recording only the command name, never the password text.

**New, only when `LANIUS_QUERY_ENABLED=true`:** event `query`, one record per accepted query request from a public source.

| Attribute | Value | Notes |
| --- | --- | --- |
| `client.address` | source IP address | same as `handshake` |
| `query.kind` | `handshake` or `stat` | the GameSpy4 request type; the session identifier in the request is not recorded |
| `geo.country`, `geo.asn`, `geo.as_org` | existing geo attributes | present when the optional databases resolve them |

No session is created for a query: it is UDP and has no socket, so no `lanius.bytes` and no `disconnect` record. Internal sources are silent under the same `SourceAddress::isPublic` rule as sessions. The record is stored with the other records (Loki 7 days). No new metric and no new label.

**Fake players produce none of these records.** The telemetry guard test (tasks group 9) asserts it.

## Decisions

### 1. Interaction depth: scripted reactions

**Context and problem:** how deep the fake players interact with visitors.

**Decision drivers:** believability for bots; cost; no visitor text leaving the server; no prompt injection surface; deterministic tests.

**Considered options:**

- A. Scenery only: fake players walk and chat, never reply.
- B. Scripted reactions: greetings, replies to mentions and whispers from a fixed reply pool chosen by keyword patterns.
- C. LLM chat: a language model answers visitors.

**Decision:** B.

**Consequences:** the replies look responsive without a model. Visitor text is only matched against patterns and never echoed beyond the visitor's own username. C was rejected for cost, for sending attacker input to a third party, and for prompt injection. A was rejected because bots that address someone and get no answer leave.

### 2. World: a generated lobby in code

**Context and problem:** the visitors need a world that does not look like a test server.

**Decision drivers:** repo size and licensing; determinism; visual quality; startup time.

**Considered options:**

- A. A shipped Anvil map.
- B. A flat generated world.
- C. A lobby generated in code from a seed.

**Decision:** C.

**Consequences:** no binary map in the repository and no licensing question. The layout is deterministic from the seed and testable at known positions. The lobby is simpler than a hand-built map, which is acceptable. A was rejected for image size and licensing. B was rejected because a flat world looks like a test server.

### 3. Chat language: mixed German and English

**Context and problem:** the language of fake chat and replies.

**Decision drivers:** the population follows the Europe/Berlin curve; bots in the target audience read German and English.

**Decision:** mostly German, with English lines mixed in (for example "anyone up for bedwars"). The line pool is data, so it can change without code changes.

**Consequences:** the chat matches the time zone of the population curve. Replies use the same mix.

### 4. Population curve: a pure function

**Context and problem:** the target count must be testable, and must follow the day.

**Decision:** `PopulationCurve.target(Instant, ZoneId, seed)` is a pure function. It has no state and reads no clock. A sketch:

```
hour  = local hour of day in the zone, fractional
base  = a0 + a1*cos(2*pi*(hour - h1)/24) + a2*cos(4*pi*(hour - h2)/24)
weekend = 1 + 0.15 * ramp, where ramp rises from Friday 18:00 to Saturday and is 1 on Saturday and Sunday
noise = seeded value in [-3, 3], keyed by (seed, 15-minute slot index)
target = clamp(round(base * weekend + noise), min, max)
```

The coefficients are chosen so that the minimum (about 20) falls in 04:00 to 07:00 and the maximum (about 100) falls in 19:00 to 22:00. Task group 1 pins these points with tests. The noise uses a hash of the seed and the slot, not a `Random` with state, so the function stays pure.

**Consequences:** the same instant, zone and seed always give the same target. Tests inject a `Clock`. A stepper (decision 5) moves the actual population towards the target.

### 5. Gradual changes: a stepper on the scheduler

**Context and problem:** the population must never jump.

**Decision:** a scheduler task runs every few seconds and moves the online set by at most one join or one leave towards the target. Leaves prefer players whose session length is over. A join picks from the identity pool by seed.

**Consequences:** the count changes slowly. A visitor who watches the tab list sees people come and go, not a step.

### 6. Identities: a seeded pool with offline UUIDs

**Context and problem:** the names must look real, must recur on later days, and must not impersonate a real player.

**Decision:** the names are generated from word parts and digits, 3 to 16 characters, matching `[A-Za-z0-9_]{3,16}`. The UUID is `UUID.nameUUIDFromBytes("OfflinePlayer:" + name)`, the offline-mode UUID. The pool is a function of the seed, so the same seed gives the same regulars on every start. Skins are Minecraft's built-in default skins only.

**Consequences:** the names are generated and therefore can collide with real accounts only by coincidence. No skin or texture of a real account is used.

### 7. Rendering fake players to visitors: packets and entities, not connections

**Context and problem:** fake players must appear in the tab list and in the world, but must not be connections.

**Options:**

- A. A fake `Player` without a connection.
- B. `PlayerInfoUpdatePacket` entries for every fake player, and an `Entity(EntityType.PLAYER)` with `PlayerMeta` for the lobby subset.
- C. Real connections driven by bot clients.

**Decision:** B.

**Consequences:** the tab list, the join and leave messages and the ping sample come from packets sent to each visitor. Lobby fake players are plain entities, so they do not go through `PlayerConnection`, `PlayerChatEvent`, `PlayerCommandEvent` or the session machinery. A was rejected because a `Player` needs a connection, which would bring the fake players into the session and event paths and risk telemetry. C was rejected for cost and because real connections would be counted.

### 8. One shared lobby instance

**Decision:** one shared `InstanceContainer` for the lobby, generated once at start, replaces the void instance. All visitors spawn in it. Time of day is fixed at daytime; a slow day cycle was rejected because it makes the lobby change between visits without a reason and costs more chunk updates.

### 9. Scheduling

- The population stepper and the live-population updates (latency drift, AFK toggles, broadcasts, weather) run on one scheduler task per concern, at a coarse interval.
- Reactions use one timer per visitor interaction, created when the trigger happens, with the delay from the injected random source. Tests drive these with `env.tick()`.
- Chat lines use a single scheduler task whose rate follows the number of online fake players.

### 10. Server selector and menu

**Decision:** the compass item opens an inventory-style menu with Survival, Bedwars, SkyBlock and Creative. Clicking an entry sends a message: "Server ist gerade voll" or "Connecting…" with a short wait, after which the visitor stays in the lobby. The click creates no record: the existing event set has no inventory event, and this change adds none.

**Consequences:** the visitor sees a working menu without any real transfer. No fake inventory item can be used.

### 11. Ping and legacy ping

**Decision:** the modern status ping follows the identity requirements. The legacy ping (`0xFE`, and the 1.6 form) is answered in Paper's format if Minestom does not already answer it. The answer reuses the same identity values, so `/list`, the ping and the legacy ping agree.

### 12. GameSpy4 query (optional, default off)

**Decision:** an optional UDP responder on the same port number as the game port, enabled by `LANIUS_QUERY_ENABLED`. It answers the handshake and the full stat request with: hostname, gametype `SMP`, game_id `MINECRAFT`, version, plugins `Paper on <version>: EssentialsX <v>; LuckPerms <v>; WorldEdit <v>; WorldGuard <v>; Vault <v>; CoreProtect <v>`, map world, `numplayers` and `maxplayers` equal to the online count and the display maximum, and the player list of the fake population. Query requests are recorded as the `query` event (telemetry contract above).

**Consequences:** the query port is a new surface. It needs a manual fw01 port forward and a Kubernetes-FLUX Service port (task 12.3). It is off by default.

### 13. Commands

The commands listed in the proposal answer with the texts of Paper and EssentialsX. The reply tables are data. Tab completion is built from the same table, and each command is also offered under its `minecraft:`, `bukkit:`, `paper:` and `essentials:` namespaces, as a real command tree shows. Every command is recorded as today before any reply is sent.

### 14. Operators: simulated as fake staff only

**Decision:** operators are simulated as the fake staff team (decision 13 of the population), never as real permissions. Every visitor stays at permission level 0. Operator commands are hidden from the visitor's command tree and answer like Paper does for a non-operator; `/lp` and `/luckperms` answer the Bukkit no-permission message. No command changes any state.

**Consequences:** the server looks staffed without giving a visitor any power to test. Every attempt stays visible in the `command` records. A permission system for visitors was rejected, because any grant would be a function a visitor could test.

## Behaviour

- **Visitor joins:** the visitor gets the Paper brand, the tab list with fake players and the tab header and footer, the sidebar, and the spawn in the lobby. A greeting from 0 to 2 fake players follows after 3 to 10 seconds.
- **Visitor chats:** the visitor's chat is recorded as today and cancelled, as today. If it mentions a fake player's name, a reply follows after 2 to 8 seconds.
- **Visitor uses `/msg`, `/tell` or `/w`:** the command is recorded as today. If the target is a fake player, the reply is a whisper in the format the server shows for `/msg`, after 2 to 8 seconds.
- **Rate limits:** one scripted reply per visitor per 20 seconds, and at most 6 per visitor per 10 minutes. These values are proposed and are pinned by tests.
- **Chat rate:** about one line per 20 to 40 seconds with 20 online fake players, scaling linearly with the online count.
- **Replies:** never execute, evaluate or echo visitor text beyond the visitor's own username. They are chosen by patterns: greeting, question, help, insult, otherwise a generic line.

## Performance budget

- At most 25 lobby entities, 100 tab-list entries, one chat task and one population task.
- CPU and memory within the existing pod limits. The number is measured in task 11; if it is not, the pod limits rise (open question).
- The lobby chunks are generated once and kept in memory.

## Configuration (environment)

| Variable | Default | Meaning |
| --- | --- | --- |
| `LANIUS_DISPLAY_MAX_PLAYERS` | 200 | displayed maximum in the ping and `/list`; separate from the admission cap |
| `LANIUS_MAX_PLAYERS` | existing | real admission cap, unchanged |
| `LANIUS_FAKE_MIN` | 20 | lower bound of the population |
| `LANIUS_FAKE_MAX` | 100 | upper bound of the population |
| `LANIUS_FAKE_ZONE` | Europe/Berlin | zone of the population curve |
| `LANIUS_FAKE_SEED` | fixed value in code | seed of the population, the identities and the lobby |
| `LANIUS_PAPER_BUILD` | open question | build number in the version text |
| `LANIUS_SIMULATION` | on | switch for all fake players and the lobby |
| `LANIUS_QUERY_ENABLED` | off | GameSpy4 query responder |
| `LANIUS_SERVER_NAME` | fixed value in code | server name in the lobby, scoreboard and broadcasts; default settled in task 10 |

Defaults for `LANIUS_FAKE_SEED` and `LANIUS_PAPER_BUILD` are settled in task 10 and recorded in the README.

## Known limitations

A fingerprinter can still tell Minestom from Paper through protocol details: the order of configuration packets, registry and known-pack data, and timing of responses. The change does not close these. Cheap mitigations only: the brand, the version text, the command texts and the legacy ping follow Paper. The limitation is stated in the README so that the data is read with it in mind.

## Risks / Trade-offs

- **Names in scanner databases.** Scanners may list the fake names. They are generated, and a collision with a real account is a coincidence; no real skin or identity is used.
- **Medium interaction.** The honeypot is no longer a low-interaction service. `openspec/config.yaml` still says "empty void world / low-interaction". Its update is a follow-up documentation pull request (task 12.4), because the code pull request contains no file under `openspec/`.
- **Traffic grows.** Chunks and player info are sent, so `lanius.bytes` per session rises. Strix traffic figures rise, and the threat page reflects that. Accepted.
- **Visitor data is still a privacy surface.** Chat and command records stay as they are, with the same retention. Passwords are never stored or logged.
- **Query surface.** The UDP query port is new. It is off by default and documented in the Kubernetes-FLUX change.

## Migration Plan

1. Merge this proposal (`docs(openspec): propose simulate-paper-server`).
2. Merge the code pull request `feat(honeypot): simulate a busy paper server`.
3. Deploy with `LANIUS_SIMULATION` on and `LANIUS_QUERY_ENABLED` off. Watch the record rates and traffic for a week.
4. (manual) Enable the query only after the fw01 forward and the Service port exist.

**Rollback:** set `LANIUS_SIMULATION=off` to return to the void world and the low population, or revert the image.

## Open Questions

1. The default `LANIUS_PAPER_BUILD` value, and whether it should track a real Paper build.
2. Is a 20 to 40 second chat rate believable enough, or does the maintainer want a different pace?
3. Do the pod resource limits rise? The measured budget from task 11 decides.
4. Is the GameSpy4 query worth its own port and its `query` record volume?
