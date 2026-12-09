# Tasks: simulate-paper-server

**Ships as:** `feat(honeypot)`. Proposal pull request `docs(openspec): propose simulate-paper-server`; code pull request `feat(honeypot): simulate a busy paper server`.

**Dependencies**

- No upstream dependency. Minestom 2026.10.07-26.2 is used unchanged.
- Groups 1 to 10 follow red-green order inside each group: the failing test is written first, then the production code, then the refactor.
- Groups 1 and 2 have no dependencies on each other. Group 3 needs group 1 and group 2. Groups 4 to 8 need group 3. Group 9 needs groups 3 to 8. Group 10 can run in parallel with groups 1 to 3.
- Outbound contracts: the ping and query values (`honeypot-server-identity`, `honeypot-protocol-fidelity`), the `query` event, and the environment variables of design.md are the contract for the Kubernetes-FLUX deployment.
- The code pull request contains no file under `openspec/`. Checkboxes are ticked in a follow-up pull request.
- Before any Gradle run, check `MemAvailable` in `/proc/meminfo` (at least 4 GB) and run `heavy ./gradlew <task> --max-workers=2`.
- Every test follows F.I.R.S.T.: no sleeps, injected `Clock`, seeded pools, no network, one behaviour per test, each test with its own `Env` instance.

## 1. Population curve (red, green)

Test class: `PopulationCurveTest`. Pure function, injected `Clock` and `ZoneId`, no state.

- [ ] 1.1 Red: test that the target at 05:30 local time is within a few players of the minimum, for a fixed seed.
- [ ] 1.2 Red: test that the target at 20:30 local time is within a few players of the maximum, for a fixed seed.
- [ ] 1.3 Red: test that every target over one week, in 15-minute slots, lies between the configured minimum and maximum.
- [ ] 1.4 Red: test that a Saturday target is at most 15 % above the Wednesday target at the same local time, and never above the maximum.
- [ ] 1.5 Red: test that the same instant, zone and seed give the same target when computed twice in either order.
- [ ] 1.6 Red: test that the target is computed in `Europe/Berlin` across the daylight-saving change, with the local hour, not the UTC hour.
- [ ] 1.7 Green: `PopulationCurve.target(Instant, ZoneId, long seed, int min, int max)` with the cosine sum, weekend ramp and seeded slot noise.

## 2. Identity pool (red, green)

Test class: `FakeIdentityPoolTest`. Seeded pool, no network, no sockets.

- [ ] 2.1 Red: test that 1000 generated names from one seed all match `[A-Za-z0-9_]{3,16}`.
- [ ] 2.2 Red: test that the same seed gives the same first 100 names on two runs, and a different seed gives a different list.
- [ ] 2.3 Red: test that the UUID of a name equals `UUID.nameUUIDFromBytes("OfflinePlayer:" + name)`.
- [ ] 2.4 Red: test that names of one seed recur on a later day: the regulars of the evening of day 1 are partly online on day 2.
- [ ] 2.5 Red: test that session lengths vary across the pool and that every skin resolves to Minecraft's default skin, with no profile lookup.
- [ ] 2.6 Green: `FakeIdentityPool` and `FakeIdentity` records.
- [ ] 2.7 Red: test that the staff team of one seed has 1 Owner, 2 Admins, 4 Mods and 3 Supporters with LuckPerms-style prefixes, and that the same seed gives the same staff names on every start.
- [ ] 2.8 Green: `StaffTeam` as a fixed roster with prefixes, derived from the seed.

## 3. Population stepper (red, green)

Test class: `FakePopulationStepperTest`. Injected `Clock` and a scheduler driven by `env.tick()`.

- [ ] 3.1 Red: test that one step changes the online count by at most one.
- [ ] 3.2 Red: test that from 20 online with a target of 40, 60 seconds of steps grow the count by at most 12 and never jump.
- [ ] 3.3 Red: test that a leave chooses a player whose simulated session length has ended.
- [ ] 3.4 Red: test that no step runs more often than every few seconds of injected time.
- [ ] 3.5 Green: `FakePopulationStepper` on one scheduler task.
- [ ] 3.6 Red: test that at every 15-minute slot from 10:00 to 24:00 local time at least one Mod or Admin is online, and that the Owner is online only on some evenings, never before 18:00 local time.
- [ ] 3.7 Green: `StaffPresence` rule, applied by `FakePopulationStepper`.

## 4. Ping identity, legacy ping and query (red, green)

Test classes: `PingIdentityTest`, `LegacyPingTest`, `QueryResponderTest`. Env tests for the ping; the query responder tested with injected socket-free fake datagrams.

- [ ] 4.1 Red: test the version name starts with `Paper ` and ends with `MinecraftServer.VERSION_NAME`, and the protocol equals `MinecraftServer.PROTOCOL_VERSION`.
- [ ] 4.2 Red: test the online count is fake plus admitted, the maximum is `LANIUS_DISPLAY_MAX_PLAYERS`, and the admission cap is unchanged.
- [ ] 4.3 Red: test the sample has 12 entries when 80 fake players are online, and 5 when 5 are online.
- [ ] 4.4 Red: test the favicon resource decodes as a PNG of 64 by 64 pixels.
- [ ] 4.5 Green: the status builder with the identity values, and the favicon resource in `src/main/resources`.
- [ ] 4.6 Red: test that the legacy `0xFE` answer carries the same MOTD, count, maximum and a `Paper` version string as the status.
- [ ] 4.7 Green: the legacy answer, or Minestom's answer with the values replaced, as found in task 4.6.
- [ ] 4.8 Red: test that with `LANIUS_QUERY_ENABLED` unset no query port is opened, and that a full stat answer carries the fields of `honeypot-protocol-fidelity` with `numplayers` and `maxplayers` consistent with the status.
- [ ] 4.9 Red: test that a query from a public source writes one `query` event with `query.kind` and `client.address`, that a private source writes none, and that no session identifier attribute is written.
- [ ] 4.10 Green: `QueryResponder` (handshake and full stat), enabled by the configuration of group 10.

## 5. Brand and Paper and Essentials commands (red, green)

Test classes: `PaperBrandTest`, `PaperCommandsTest`, `CommandCompletionTest`. Minestom `Env` per test.

- [ ] 5.1 Red: test that a joining visitor receives the `minecraft:brand` message with the value `Paper`.
- [ ] 5.2 Red: test `/version` with `LANIUS_PAPER_BUILD` 1234 gives the exact Paper version text, and that `/ver`, `/about` and `/?` give the same text.
- [ ] 5.3 Red: test that `/plugins` and `/pl` list the same fixed set including EssentialsX, LuckPerms, WorldEdit, WorldGuard, Vault and CoreProtect, and that the list is stable across calls.
- [ ] 5.4 Red: test that `/list` gives the same count and names as the tab list and the status ping, and `/tps` gives three values between 19.9 and 20.0.
- [ ] 5.5 Red: test that `/ping` gives the visitor's own latency and that `/spawn`, `/hub` and `/lobby` teleport to the lobby spawn.
- [ ] 5.6 Red: test that `/home` and `/tpa` to an offline name give EssentialsX-style replies, and that `/sethome` and `/warp` are answered.
- [ ] 5.7 Red: test that the `command` record is written before the reply for every new command, using the recorder of `add-honeypot-server`.
- [ ] 5.8 Red: test that `/login` and `/register` keep their replies and that their record keeps only the command name.
- [ ] 5.9 Red: test that unknown commands get "Unknown or incomplete command, see below for error".
- [ ] 5.10 Red: test that completion of `/wa` includes `warp`, and completion of `/bukkit:` includes `bukkit:plugins` and `bukkit:version`.
- [ ] 5.11 Green: the reply tables as data, the command registration with the namespaces, and the brand message on join.
- [ ] 5.12 Red: test that a visitor is at permission level 0 after joining and after any command.
- [ ] 5.13 Red: test that op, deop, gamemode, give, stop, reload, ban, kick, kill, tp, whitelist, fly, god, vanish, sudo and plugman are absent from the visitor's command tree and tab completion, and that each answers "Unknown or incomplete command, see below for error".
- [ ] 5.14 Red: test that `/lp` and `/luckperms` answer the Bukkit no-permission message and change no permission.
- [ ] 5.15 Red: test that every denied operator command writes one `command` record with its name before the reply, using the recorder of `add-honeypot-server`.
- [ ] 5.16 Green: the hidden operator command set, the denial reply and the no-permission message for LuckPerms.
- [ ] 5.17 Red: test that `/plugins` lists exactly the 25 plugins of the data table in Paper's sections, with a total of 25 and their fixed versions, and that `/version <plugin>` and the query plugins field use the same set.
- [ ] 5.18 Red: test that the player commands of the plugins appear in tab completion under their namespaces, and that an admin command such as `/mv create` answers the Bukkit no-permission message.
- [ ] 5.19 Red: test that `/mcmmo`, and the player commands of GriefPrevention, SkinsRestorer, DiscordSRV and EssentialsX, give the same believable fixed data on every answer, and that `/login` and `/register` keep their replies without storing a password.
- [ ] 5.20 Green: the plugin data table, the plugin command registration with namespaces, and the fixed replies of the player commands.

## 6. Lobby generation (red, green)

Test class: `LobbyGeneratorTest`. Generation into an in-memory instance, no world files.

- [ ] 6.1 Red: test the blocks at the spawn position and at each sign position for a fixed seed.
- [ ] 6.2 Red: test that two generations with the same seed are equal block by block, and that a different seed changes the buildings.
- [ ] 6.3 Red: test that the platform is about 64 by 64 blocks of stone and grass.
- [ ] 6.4 Red: test that the repository contains no world file for the lobby.
- [ ] 6.5 Green: `LobbyGenerator` with the platform, buildings, paths, signs and fixed daytime.

## 7. Lobby fake players and living details (red, green)

Test classes: `LobbyPlayersTest`, `LivingPopulationTest`. Entities are driven by `env.tick()`.

- [ ] 7.1 Red: test that with 90 online fake players at most 25 are entities in the lobby and the rest are only in the tab list.
- [ ] 7.2 Red: test that a lobby fake player within 8 blocks of a visitor faces that visitor after the look-at step.
- [ ] 7.3 Red: test that each lobby fake player walks between waypoints and that its name equals its tab-list name.
- [ ] 7.4 Red: test that latency values drift within a believable range over several update steps.
- [ ] 7.5 Red: test that some fake players are AFK for part of their session, and that the sleeping and weather state follows the day cycle.
- [ ] 7.6 Red: test that no fake player offers an inventory, trade or item interaction.
- [ ] 7.7 Green: `LobbyPlayers` entities with `PlayerMeta`, the look-at and walk steps, `LivingPopulation`.

## 8. Network feel, chat and reactions (red, green)

Test classes: `NetworkFeelTest`, `FakeChatTest`, `ScriptedReactionsTest`, `ReplyRateLimitTest`. Injected `Clock`, scheduler driven by `env.tick()`, seeded random source, no sleeps.

- [ ] 8.1 Red: test that the sidebar has the server name, the online count, a rank line, a coins line and a website line.
- [ ] 8.2 Red: test that the tab header and footer contain the server name and the online count of the tab list.
- [ ] 8.3 Red: test that default fake chat is formatted `[Spieler] name » msg` and that ranked players get `[VIP]`, `[MVP]` or `[Mod]`.
- [ ] 8.4 Red: test that 80 online fake players chat about four times as often as 20 over one minute of injected time.
- [ ] 8.5 Red: test that every chat line is one of the pool lines, and that the pool is mostly German.
- [ ] 8.6 Red: test that the compass opens a menu with Survival, Bedwars, SkyBlock and Creative, and that a click shows the full or connecting message while the visitor stays in the lobby.
- [ ] 8.7 Red: test that a selector click writes no record.
- [ ] 8.8 Red: test that a visitor mentioning an online fake player's name gets one reply between 2 and 8 seconds later, and no reply before 2 seconds.
- [ ] 8.9 Red: test that `/msg`, `/tell` and `/w` to a fake player get a whisper in the `/msg` format after 2 to 8 seconds.
- [ ] 8.10 Red: test that a question gets a reply from the question pool, a greeting from the greeting pool, and text without a pattern from the generic pool.
- [ ] 8.11 Red: test that a reply never contains visitor text except the visitor's username, including for text with formatting codes or command-like strings.
- [ ] 8.12 Red: test that a visitor gets greetings from 0 to 2 fake players 3 to 10 seconds after joining.
- [ ] 8.13 Red: test the rate limit: 50 mentions within 10 seconds give at most one reply, and 10 minutes of mentions give at most 6 replies.
- [ ] 8.14 Red: test that fake chat and scripted replies write no `chat` record.
- [ ] 8.15 Green: `NetworkFeel`, `FakeChat`, `ScriptedReactions` and `ReplyRateLimit`, with the pools as data.
- [ ] 8.16 Red: test that staff entries come first in `/list` and in the tab list, in the order Owner, Admins, Mods, Supporters, before all other players.
- [ ] 8.17 Red: test that staff post moderation notices and announcements from the line pool, and that a mute or kick message targets only a fake player, never the visitor.
- [ ] 8.18 Red: test that a visitor's spam line or OP request gets a scripted warning or refusal from a staff name.
- [ ] 8.19 Red: test that staff reactions share the rate limit of 8.13, so 50 spam lines within 10 seconds give at most one staff reply.
- [ ] 8.20 Green: `StaffChat` and `StaffReactions`, using the existing `ReplyRateLimit`.

## 9. Telemetry guard (red, green)

Test class: `FakePlayerTelemetryGuardTest`. In-memory OpenTelemetry exporters and the in-memory log appender; no network.

- [ ] 9.1 Red: test that a population running for several minutes with no visitor creates no session, no `handshake`, `login`, `chat`, `command`, `payload`, `client_brand`, `disconnect` or `query` record, and no metric.
- [ ] 9.2 Red: test that 100 fake players do not take an admission slot: with `LANIUS_MAX_PLAYERS` 2, a third real visitor is still admitted.
- [ ] 9.3 Red: test that a fake player's chat and a scripted reply produce no `chat` record, and that a visitor's chat still produces one.
- [ ] 9.4 Red: test that `/login` with a password records the command name only and that the password text appears in no record and no log line, captured through the appender.
- [ ] 9.5 Red: test that with the query enabled a public stat request writes one `query` event and no metric, and a private request writes none.
- [ ] 9.6 Green: the population, chat and reaction code paths take no `Telemetry` or `EventLog` dependency; the guard is verified by the tests above.

## 10. Configuration (red, green)

Test class: `LaniusConfigSimulationTest`, using the map-based parser so no test touches the process environment.

- [ ] 10.1 Red: test the defaults: display maximum 200, fake minimum 20, fake maximum 100, zone Europe/Berlin, simulation on, query off.
- [ ] 10.2 Red: test that `LANIUS_FAKE_MIN` above `LANIUS_FAKE_MAX`, a non-integer value, or a zone that is not known to `ZoneId` is rejected with a message naming the variable.
- [ ] 10.3 Red: test that `LANIUS_SIMULATION=off` disables fake players and the lobby, and that `LANIUS_QUERY_ENABLED=true` enables the query.
- [ ] 10.4 Red: test that `LANIUS_FAKE_SEED` and `LANIUS_PAPER_BUILD` parse, and that unset values use the defaults recorded in the README.
- [ ] 10.5 Green: the new fields of `LaniusConfig` and their parsing.
- [ ] 10.6 Red: test that `LANIUS_SERVER_NAME` defaults to the value recorded in the README, is used in the lobby, scoreboard and broadcasts, and that an empty value is rejected with a message naming the variable.
- [ ] 10.7 Green: the `LANIUS_SERVER_NAME` field of `LaniusConfig` and its use in the lobby, scoreboard and broadcasts.

## 11. Verification

- [ ] 11.1 Run the targeted tests of groups 1 to 10 with `heavy ./gradlew test --max-workers=2`, then `heavy ./gradlew check --max-workers=2`. Verification: both are green.
- [ ] 11.2 (manual) With a real client, check the status ping in the server list: "Paper" version, the online count with fake players, the player sample, and the favicon.
- [ ] 11.3 (manual) With a real client, join and check: brand `Paper` in F3, the tab list with fake players, the tab header and footer, the sidebar, the lobby, a fake chat line with a prefix, the compass menu, a reply to `/msg` after a few seconds, `/list`, `/tps` and `/plugins`.
- [ ] 11.4 (manual) Measure the lobby budget with a session of 25 entities and 100 tab entries: CPU and memory within the pod limits. Record the numbers in the README.
- [ ] 11.5 (manual) With the query enabled on a test port, send a full stat request and check the fields against the status.

## 12. Deployment and documentation (manual)

- [ ] 12.1 (manual) Kubernetes-FLUX: update the deployment environment for the new defaults (`LANIUS_DISPLAY_MAX_PLAYERS`, `LANIUS_FAKE_*`, `LANIUS_SIMULATION`, `LANIUS_PAPER_BUILD`) if the defaults in the repository change.
- [ ] 12.2 (manual) Decide whether the pod resource limits rise, from the measurement of task 11.4. Open question in the proposal.
- [ ] 12.3 (manual) Only if `LANIUS_QUERY_ENABLED` is to be on: add the fw01 port forward for `25565/udp` and the Kubernetes-FLUX Service port for UDP.
- [ ] 12.4 (manual) After the code pull request is merged, open the follow-up pull request `docs(openspec): describe the medium-interaction honeypot` that updates the context of `openspec/config.yaml` (it still says "empty void world / low-interaction").
- [ ] 12.5 README: the Paper identity, the environment variables, the known-limitations statement of `honeypot-protocol-fidelity`, and the default values of task 10.4.

## 13. Open the code pull request

- [ ] 13.1 Open the code pull request from a branch of `main` with the title `feat(honeypot): simulate a busy paper server`. The description is in English, follows the repository's pull request template, and names the injection points. It reports the results of task 11 and states the known limitations. It contains no file under `openspec/` and no session attribution line. Verification: the CI checks are green, and `git diff --name-only main` shows no path starting with `openspec/`.
