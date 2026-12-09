# Tasks: measure-simulation

**Ships as:** `feat(honeypot)`. Proposal pull request `docs(openspec): propose measure-simulation`; code pull request `feat(honeypot): measure the simulated server`.

**Dependencies**

- Depends on the merged `simulate-paper-server` code (`Simulation`, `ReactionEngine`, `PaperCommands`, `Honeypot` wiring). No Minestom change.
- The proposal pull request is merged before group 1 starts (manual).
- Groups 1 to 7 follow red-green order inside each group: the failing test is written first, then the production code, then the refactor.
- Groups 1 and 2 have no dependency on each other. Group 3 needs groups 1 and 2. Group 4 needs groups 1 to 3. Group 5 needs group 4. Group 6 needs groups 3 to 5. Group 7 can run in parallel with groups 1 to 4.
- Outbound contract to Strix and launchpad: the names, the attribute `kind` and its six values of design.md, section "Telemetry contract". Nothing else leaves this change.
- The code pull request contains no file under `openspec/`. Checkboxes are ticked in a follow-up pull request.
- Before any Gradle run, check `MemAvailable` in `/proc/meminfo` (at least 4 GB) and run `heavy ./gradlew <task> --max-workers=2`.
- Every test follows F.I.R.S.T.: no sleeps, the Minestom test `Env` with `env.tick()`, an injected `MutableClock`, `InMemoryMetricReader` per test, a recording sink instead of a real collector, no network, one behaviour per test, each test with its own instance.

## 1. Interaction kinds (red, green)

Test class: `InteractionTest` in the simulation package. Pure function, no server.

- [ ] 1.1 Red: test that `plugins` and `pl` map to `plugins`, and that `bukkit:pl`, `minecraft:plugins` and a leading slash in upper case also map to `plugins`.
- [ ] 1.2 Red: test that `version`, `ver`, `about` and `icanhasbukkit` map to `version`, with and without a namespace, and that `/version Paper` maps to `version` once.
- [ ] 1.3 Red: test that every name in `PaperCommands.OPERATOR_COMMANDS` and `PaperCommands.LUCKPERMS_COMMANDS` maps to `op_command`, and that `help`, `list`, `msg`, `login` and `register` map to nothing.
- [ ] 1.4 Red: test that the set of names mapped to `op_command` equals the set of registered hidden commands, so that a new hidden command cannot go uncounted. The test sits in the `sim.paper` package to see the package-private constants.
- [ ] 1.5 Green: `Interaction` enum with the six contract names in the fixed order, `contractName()`, and `static Optional<Interaction> ofCommand(String name)`.

## 2. Telemetry instruments (red, green)

Test class: `SimulationTelemetryTest`. One `OpenTelemetrySdk` and one `InMemoryMetricReader` per test.

- [ ] 2.1 Red: test that the gauge `lanius.simulated_players` reports the supplier's value at collection, and reports the new value after the supplier changes, with no attributes.
- [ ] 2.2 Red: test that `Telemetry.interaction(Interaction.MENTION)` adds exactly one to the series of `lanius.simulation_interactions` with the single attribute `kind` set to `mention`.
- [ ] 2.3 Red: test that no attribute key other than `kind` exists on the counter, and that the six values are exactly the contract names.
- [ ] 2.4 Red: test that `Telemetry.interaction` writes no log record (an in-memory log exporter sees nothing).
- [ ] 2.5 Green: `Telemetry.simulatedPlayers(IntSupplier)` registering the observable gauge, and `Telemetry.interaction(Interaction)` on the counter. Update the class comment about the number of counters.

## 3. Simulation reports its interactions (red, green)

Test class: `SimulationInteractionsTest` in the simulation package. Minestom test `Env` per test, `MutableClock`, a recording `InteractionSink`, drive with `env.tick()`.

- [ ] 3.1 Red: test that a visitor's chat line naming an online fake player reports one `MENTION` for the visitor, and that a line without a fake name reports none.
- [ ] 3.2 Red: test that a line naming a fake player reports one `MENTION` even when the rate limit silences the reply, and that no reply is scheduled.
- [ ] 3.3 Red: test that a visitor's `/msg` to an online fake player reports one `WHISPER`, and that a `/msg` to a visitor or to an offline name reports none.
- [ ] 3.4 Red: test that a scripted reply delivered to a connected visitor reports one `REPLY`, and that a reply due for a visitor who has left reports none.
- [ ] 3.5 Red: test that the join greeting of a visitor reports no `REPLY`.
- [ ] 3.6 Green: `Simulation.InteractionSink` as a functional interface with `interaction(Interaction, Player)`, passed to `Simulation.start`; calls in `onVisitorChat`, the whisper sink and `deliver`.

## 4. Commands count at the honeypot (red, green)

Test class: `HoneypotInteractionTest`, using `HoneypotFixture` with the simulation on and a recording sink.

- [ ] 4.1 Red: test that a visitor's `/pl` reports one `PLUGINS` and that the `command` record with the name `pl` is still written, as before.
- [ ] 4.2 Red: test that a visitor's `/lp` and `/op` report one `OP_COMMAND` each, and that the visitor's answer is unchanged.
- [ ] 4.3 Red: test that with the simulation off, `/pl` reports nothing.
- [ ] 4.4 Green: `Honeypot.onCommand` calls `Interaction.ofCommand` on the normalised name, after the existing `command` record, and calls the sink only when the simulation is on.

## 5. Silent sources (red, green)

Test class: `HoneypotInteractionTest` (same class as group 4).

- [ ] 5.1 Red: test that an interaction from a silent session (the self-check or an internal address) does not reach the counter, and that a public visitor's interaction does.
- [ ] 5.2 Green: the `InteractionSink` implementation in `Honeypot` looks up the session of the player's connection and drops silent ones before calling `Telemetry.interaction`.

## 6. Telemetry guard amended (red, green)

Test class: `SimulationTelemetryGuardTest`.

- [ ] 6.1 Red: test that with 100 fake players and one visitor, the only metrics whose names start with `lanius.simulat` are `lanius.simulated_players` and `lanius.simulation_interactions`, and that no metric or attribute contains a fake player's name or UUID.
- [ ] 6.2 Red: test that fake chat and a scripted reply produce no `chat` record, and that the visitor's chat still produces one (the existing guard, kept).
- [ ] 6.3 Green: nothing new in production code is expected. If a test fails, fix the leak it finds and record the fix in the code pull request.

## 7. Labels and privacy (red, green)

Test class: `SimulationPrivacyTest`.

- [ ] 7.1 Red: test that a visitor named like a fake player, and a visitor whose chat text contains a fake name, never appears in any attribute value of the two metrics.
- [ ] 7.2 Red: test that `/login` and `/register` report no interaction and that no password text appears in any metric.
- [ ] 7.3 Green: none expected beyond groups 1 to 5. Refactor the shared test fixture of groups 2 and 3 if the tests repeat setup.

## 8. Documentation

- [ ] 8.1 README: the two instruments with their Mimir names, the closed set of `kind`, the trigger points of design.md, the aggregation rule (`max` across pods for the gauge, `increase` summed across pods for the counter), the double counting of a whisper or mention with its reply, and the 365-day retention.
- [ ] 8.2 README: a PromQL example for the current population and for the curve, and a note that the gauge is absent while the simulation is off.

## 9. Verification

- [ ] 9.1 Run the targeted tests of groups 1 to 7 with `heavy ./gradlew test --max-workers=2`, then `heavy ./gradlew check --max-workers=2`. Verification: both are green.
- [ ] 9.2 (manual) Run Lanius with the simulation on against a local OpenTelemetry collector with debug output. Join with a client, type one mention, one `/msg` to a fake player, `/pl` and `/version`, then check that `lanius_simulated_players` and `lanius_simulation_interactions_total` appear with the six kinds at the expected values. Record the output in the code pull request.

## 10. Open the code pull request

- [ ] 10.1 Open the code pull request from a branch of `main` with the title `feat(honeypot): measure the simulated server`. The description is in English, follows the repository's pull request template, and names the trigger points and the two metrics. It reports the results of task 9 and states that the counts are not unique bots. It contains no file under `openspec/` and no session attribution line. Verification: the CI checks are green, and `git diff --name-only origin/main` shows no path starting with `openspec/`.
