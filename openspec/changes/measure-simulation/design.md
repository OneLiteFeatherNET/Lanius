## Context

Lanius runs the simulated Paper network of `simulate-paper-server` in `sim/`: fake players (`Population`, `FakeIdentityPool`), the scripted replies (`ReactionEngine`), the commands (`PaperCommands`) and the lobby (`Simulation`). Fake players are rendered through packets and entities, so they never reach the session code. `Honeypot` owns the listeners that record visitors (`onCommand`, `onChat`), and `Telemetry` owns the OpenTelemetry instruments. `Telemetry` is package-private in `net.onelitefeather.lanius`, and `sim` is a sub-package, so the simulation cannot call it directly.

The website needs three numbers from Mimir: the current number of fake players, their curve over a range, and how often bots interact with them. Strix reads these through PromQL (see Consumers below).

## Telemetry contract

This change adds two instruments and no log record. Every other name, attribute and record of `add-honeypot-server`, `record-login-identity` and `measure-connection-traffic` stays unchanged.

| OpenTelemetry name | Instrument | Unit | Attributes | Mimir series | Reported |
| --- | --- | --- | --- | --- | --- |
| `lanius.simulated_players` | observable gauge, long | none | none | `lanius_simulated_players{job="lanius"}` | every collection, only while the simulation is on |
| `lanius.simulation_interactions` | monotonic counter, long | none | `kind` | `lanius_simulation_interactions_total{job="lanius",kind=...}` | once per event at its trigger point |

`kind` is a closed set of six values, in this fixed order: `mention`, `whisper`, `reply`, `plugins`, `version`, `op_command`. No other value is ever emitted. The meter name is the existing `net.onelitefeather.lanius`.

Storage: both series go to Mimir with its 365-day retention, like the other counters. Nothing goes to Loki for an interaction. A name, address, country, text, UUID or session identifier is never an attribute.

## Decisions

### 1. Population: a gauge, not a counter

**Context and problem:** the website shows the number of fake players now and their curve. Which instrument carries it?

**Decision drivers:** the value goes up and down; a value of 0 must be visible; the gauge must stop when the simulation is off; the reads must not cost anything on the tick.

**Considered options:**

- A. A gauge, `lanius.simulated_players`, read by an observable callback at each collection.
- B. A counter of joins and leaves, from which the number is derived. Derivation needs a start value and drifts after a restart.
- C. A gauge written on every population step.

**Decision:** A. The callback reads `Simulation.fakeCount()`, a volatile snapshot that the tick already maintains, so the value costs nothing at collection and nothing on the tick. The instrument is created in `Honeypot.start` only when the simulation is on. With the simulation off there is no series, so Strix reports `simulation: null`.

**Consequences:** a restart has no drift. The curve is sampled at the export interval, not at every change, which is enough for a 20-to-100 population that moves by one player every few seconds. B was rejected because it needs state that a restart loses. C was rejected because it writes on every step and duplicates what the callback reads.

### 2. Across pods: the population takes the maximum, the interactions add up

**Context and problem:** each pod runs its own population and a visitor reaches one pod. Summing the gauges would report a population that no visitor can see.

**Decision drivers:** the number on the website must match what a visitor sees; interactions are events that happen on exactly one pod.

**Decision:** the gauge is aggregated with `max` across pods in Strix (`max by (...)`, never `sum`). The counter is aggregated with `increase` per pod and then summed, because each event is counted once, on the pod where it happened.

**Consequences:** the gauge counts only pods that report a sample; a pod that restarts shows its population from zero until its first collection. The aggregation rule is written here, in the change that defines the metrics, so that Strix and launchpad have one reference. The rule is repeated in the project README by the code pull request (task 8.1).

### 3. Amending "fake players never produce telemetry"

**Context and problem:** `simulate-paper-server` says that fake players produce no telemetry, and forbids any metric for a fake player. The website needs two metrics that describe the simulation.

**Decision drivers:** the amendment must be narrow; the privacy guarantee of visitors must not change; a test must be able to prove that no per-player data leaks.

**Considered options:**

- A. Keep the rule and expose the numbers through a side channel such as an HTTP endpoint of Lanius.
- B. Keep the rule, and let the simulation report through a separate meter with its own name.
- C. Amend the rule to "no per-player record or metric" and allow exactly the two aggregates.

**Decision:** C. The fake-population requirement is MODIFIED in `specs/honeypot-fake-population/spec.md`. It still forbids sessions, records, per-player metrics and byte counts for fake players. The two aggregates are named in the amended requirement, so a reader of the spec finds the exception where the rule is stated.

**Consequences:** a fake player's name, UUID and rank never appear in any attribute. The telemetry guard test (tasks group 6) asserts that the only simulation metrics are these two names. A visitor's chat and commands are still recorded exactly as before. A side channel (A) would have opened a second data path that is not covered by the retention rules of the metrics. B was rejected because it leaves two meters for one subject.

### 4. Interactions: trigger points and counting rules

**Context and problem:** the six kinds need one trigger each, at a point where the event is certain, and must not be counted twice or from the wrong source.

**Decision drivers:** each trigger is a real event that the simulation handles; a fake player's own message is never counted; the count matches what the visitor could see.

**Trigger points in the code:**

- `mention`: `Simulation.onVisitorChat`, when `ReactionEngine`'s whole-word check finds an online fake name in the visitor's line. It is counted once per line before the rate limit is applied, so a silenced reply still counts the mention.
- `whisper`: `Simulation`'s whisper sink, called by `PaperCommands` for `msg`, `tell`, `w`, `whisper` and `m` and their namespaced forms. It counts only when the target is an online fake player. A visitor or an offline name is not counted.
- `reply`: `Simulation.deliver`, when a scripted reply reaches a visitor who is still online. A reply to a visitor who has left is not counted. The join greeting (`onVisitorJoin`) is not a reply and is not counted.
- `plugins` and `version`: `Honeypot.onCommand`, where the normalised name is already known and where `PlayerCommandEvent` fires before any dispatch. The names are `pl`, `plugins` and `ver`, `version`, `about`, `icanhasbukkit`, with namespaces stripped (`CommandNormalizer.name`).
- `op_command`: `Honeypot.onCommand`, for the names in `PaperCommands.OPERATOR_COMMANDS` and `LUCKPERMS_COMMANDS`. The set is read from those constants, so a new hidden command is counted without a second list. A test fails if the two lists drift.

The mapping from a command name to a kind is a pure function in the simulation package (`Interaction.ofCommand`), so it is tested without a server.

**Decision:** the six triggers above. A mention and a whisper that get an answer produce one `mention` or `whisper` and one `reply`. The counter counts events, not visitors or bots, so the six numbers are not additive as unique interactions. This is written in the spec; the launchpad change must state it on the page.

**Consequences:** the counts are lower bounds for a visitor whose connection ends before a reply is delivered. The count for `reply` depends on delivery to a connected player, so it is the number that a bot actually saw.

### 5. Silent sources are not counted

**Context and problem:** the startup self-check and the internal addresses produce sessions marked `silent`. These produce no records and no counters today.

**Decision:** an interaction is counted only when the visitor's session is not silent. The check is made in `Honeypot`'s sink, which looks up the session of the visitor's player connection. The simulation reports the event with the `Player`, and does not know about sessions.

**Consequences:** the self-check of Lanius does not inflate the interaction counts. Interactions from a silent source are dropped, not recorded elsewhere.

### 6. Injection: the simulation reports through a sink

**Context and problem:** `Telemetry` is package-private in the root package, and `sim` must not depend on it.

**Decision:** `sim` defines a functional interface `Simulation.InteractionSink` with `void interaction(Interaction kind, Player visitor)`. `Simulation.start` takes the sink as an extra parameter. `Honeypot` implements it: the silent check of decision 5, then `telemetry.interaction(kind)`. The enum `Interaction` lives in `sim` with `contractName()`, in the same style as `PayloadKind` and `PayloadSource`.

**Consequences:** the simulation tests need no OpenTelemetry. They pass a recording sink, and the metric tests use `InMemoryMetricReader` on `Telemetry`, so each layer is tested once.

### 7. Telemetry failure does not stop the simulation

**Decision:** the sink and the gauge callback catch nothing themselves. They are simple calls into the OpenTelemetry SDK, which already drops data on overflow. The existing requirement "Telemetry failure never stops the honeypot" applies to them without change.

## Consumers (context, not in this change)

- Strix `expose-simulation-stats`: `GET /v1/stats` gains `simulation`, `null` when `lanius_simulated_players` has no series in the range. The population values use `max` across pods, the interaction totals use `sum` of `increase` across pods. Strix decides the step and the cache, as for the other series.
- launchpad `show-simulated-server`: the tile and the FAQ. Launchpad must be deployed before Strix sends the field.

## Privacy

- Stored: two aggregate series in Mimir. Six series of `kind` plus one gauge series, multiplied by the pods.
- Not stored: names, UUIDs, addresses, text, session identifiers and passwords. `/login` and `/register` are not interaction kinds.
- Retention: 365 days in Mimir, like the other counters. No Loki record is added.
- The metrics add no personal data to the existing records, so the legal basis stated in `add-honeypot-server` covers them without change.

## Risks / Trade-offs

- **Double counting in the reading.** A whisper answered counts twice (`whisper` and `reply`). Mitigation: the spec says so, and launchpad must say so on the page; the six numbers are not presented as unique bots.
- **Series count.** Six series for `kind`. This is far below the limit of the Mimir series of the other counters (the country label alone has about 250 values).
- **Drift of the command lists.** `op_command` reads the constants of `PaperCommands`. A test guards against a new hidden command that is not counted.
- **Gauge sampling.** A short population change between two exports is not visible. Accepted: the curve is for a 20-to-100 population that moves slowly.

## Open Questions

- None blocking. The join-greeting rule and the double counting are decided here (decisions 4 and the open question in the proposal). The maintainer may ask for a separate `greeting` kind later; that would be a new change, because the closed set is part of the contract.
