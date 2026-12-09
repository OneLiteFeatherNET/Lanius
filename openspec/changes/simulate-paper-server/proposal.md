## Why

Scanners and bots leave a honeypot quickly when it looks empty. Lanius today answers the ping with zero or few players, puts every visitor into an empty void world, and answers commands with generic text. A real Paper server looks different: it has a population that rises and falls with the day, a lobby with people walking around, chat, a tab list, a sidebar and a command set that fits Paper. Bots that see this stay longer and show more behaviour, which is the data Lanius exists to collect.

BLUF: this change makes Lanius look like a busy Paper server. It presents itself as Paper, shows a believable time-of-day population of 20 to 100 fake players, and puts visitors into a generated spawn lobby where fake players walk around, chat, share a tab list and sidebar, and answer visitors with scripted replies. The lobby also gets the network details of a real Paper network: ranks in chat, a server selector, Essentials-style commands, a consistent `/list`, `/tps` and `/ping`, and a legacy ping and an optional GameSpy4 query answer. Fake players are not connections. They create no sessions, no telemetry, no log events and no metrics, and they are never counted against `maxPlayers`. Visitor data handling does not change. The only new telemetry is the optional `query` event, and only when the query protocol is enabled.

**Commit type and scope:** `feat(honeypot)`. The code pull request is titled `feat(honeypot): simulate a busy paper server`.

## What Changes

- **Paper identity:** the status ping reports the version name `Paper <MC version>` with the Minestom protocol version, a displayed maximum of 200 (configurable, separate from the admission cap), a player sample of up to 12 fake names, a 64x64 favicon and the configured MOTD. Joining sends the `minecraft:brand` plugin message `Paper`, so F3 shows Paper.
- **Fake population:** a target count from a daily curve in Europe/Berlin, between 20 and 100, with a weekend factor and seeded noise. The count moves gradually, with at most one join or leave every few seconds. Identities come from a seeded pool of generated usernames with offline-mode UUIDs and only Minecraft's default skins.
- **Consistent visibility:** every visitor sees the same fake players in the tab list, in join and leave messages and in the ping sample.
- **Generated lobby:** a spawn lobby built in code from a seed: a stone and grass platform of about 64x64, a few buildings and paths, signs with the server name and rules, and a fixed daytime. Visitors spawn there in adventure mode. Block break and place stay cancelled.
- **Lobby fake players:** up to 25 of the online fake players are rendered as entities. They walk between waypoints, stand idle, look at a nearby visitor, jump or sneak, and some are AFK. Their names match the tab list.
- **Network feel:** a sidebar scoreboard, a tab-list header and footer, LuckPerms-style chat prefixes (`[Spieler]`, `[VIP]`, `[MVP]`, `[Mod]`), and a compass item that opens a fake server selector. Clicking a server shows that it is full or that a connection is being made, and the visitor stays in the lobby.
- **Chat and reactions:** fake players chat at a rate that scales with the population, mostly in German, with mixed English. A visitor who mentions a fake player's name, or uses `/msg`, `/tell` or `/w`, gets a reply after 2 to 8 seconds from a keyword-selected reply pool. Rate limits apply.
- **Staff and operators:** the population includes a fixed staff team (1 Owner, 2 Admins, 4 Mods, 3 Supporters) with LuckPerms-style prefixes, present in the evening, posting moderation notices and answering spam or OP requests with scripted replies. Operators are simulated as fake staff only: visitors are never operators, and operator commands answer like Paper does for a non-operator. Attempts are still recorded as `command` events.
- **Plugin set:** `/plugins`, `/version <plugin>` and the query plugins field show the same 25 well-known plugins with fixed versions. Player commands of those plugins are offered in tab completion, admin commands answer with the no-permission message, and the server name shown in the lobby, scoreboard and broadcasts comes from `LANIUS_SERVER_NAME`.
- **Commands:** `/version`, `/ver`, `/about`, `/plugins`, `/pl`, `/help` and `/?` answer with Paper-style text. `/list`, `/tps`, `/ping`, `/spawn`, `/hub`, `/lobby`, `/tpa`, `/home`, `/sethome`, `/warp`, `/msg`, `/r` and `/me` answer with the same count, names and style as a real Paper and EssentialsX server. Tab completion exposes these commands with the `minecraft:`, `bukkit:`, `paper:` and `essentials:` namespaces. Commands are recorded exactly as today, before any reply. `/login` and `/register` keep their current replies.
- **Living population:** per-player tab latency that drifts, AFK states, occasional rank-coloured names, a night and weather cycle that follows the lobby's time, and occasional server broadcasts such as vote reminders and restart notices. No fake player offers an inventory that a visitor could use.
- **Protocol fidelity:** the legacy server list ping (pre-1.7 `0xFE` and the 1.6 form) is answered like Paper does, where Minestom does not already. An optional GameSpy4 UDP query answers full stat requests, behind `LANIUS_QUERY_ENABLED`, which defaults to off. When enabled, each query is recorded as a `query` event with the privacy rules of `handshake`.
- **Known limitations:** a fingerprinter can still tell Minestom from Paper through protocol details such as configuration packet order, registry and known-pack data and timing. Closing these gaps is out of scope; cheap mitigations only.

## Capabilities

### New Capabilities

- `honeypot-server-identity`: the status ping, the brand message, the Paper-style commands, the `/list`, `/tps`, `/ping` and teleport commands, tab completion, and the legacy ping.
- `honeypot-fake-population`: the daily curve, the gradual stepper, the identity pool, the consistent visibility of fake players, the living-population details, the telemetry guard, and the rule that visitor text is never executed or sent out.
- `honeypot-lobby`: the generated lobby, the lobby fake players, the network feel (sidebar, tab header and footer, chat prefixes, server selector), chat by fake players, and scripted reactions.
- `honeypot-protocol-fidelity`: the legacy ping, the optional GameSpy4 query, its telemetry contract, and the known limitations.

### Modified Capabilities

- None. The existing telemetry names, the `handshake`, `login`, `chat`, `command` and `payload` events and the admission cap keep their behaviour. The `query` event exists only when the query protocol is enabled.

## Impact

- **Code:** new classes for the population, identities, identity ping, lobby generation, lobby entities, chat and reactions, the sidebar and tab header, the server selector, the command set and the query responder. `Honeypot`, `LaniusConfig` and `Sessions` change. Minestom is not changed, forked or patched.
- **Assets:** one 64x64 PNG favicon as a resource. No map file.
- **Configuration:** new environment variables, listed in design.md.
- **Deployment:** if `LANIUS_QUERY_ENABLED` is on, the fw01 port forward for `25565/udp` and the Kubernetes-FLUX Service port must be added. Both are manual steps. The pod resource limits may need to rise (open question).
- **Telemetry storage:** no new metric. One new event name, `query`, only when the query is enabled. Traffic figures (`lanius.bytes`, if `measure-connection-traffic` is merged) grow, because chunks and player info are sent.
- **Operations contract:** `openspec/config.yaml` still describes an empty void world and low interaction. It is updated in a follow-up documentation pull request after the code pull request, because the code pull request contains no file under `openspec/`.

## Out of scope

- Large-scale fingerprint evasion. Known limitations are documented, not closed.
- Any LLM, external chat service or third-party API for replies. Visitor text never leaves the server.
- Real player skins, textures of real accounts, or any impersonation of a real player.
- Working inventories, block changes, mini-games, economy or any function a visitor could test.
- Actual connections to other servers. The server selector only shows a message.
- Changes to the existing telemetry names, the admission cap, or the handling of visitor passwords.

## Open questions

- What value should the default build number (`LANIUS_PAPER_BUILD`) have, and should it track a real Paper build?
- Should the pod resources rise? The lobby and up to 25 entities need a measured budget (design.md, performance budget).
- Is the GameSpy4 query worth its extra port and its `query` record volume? It stays off by default until the maintainers decide.
