# Tasks: align-simulation-across-pods

**Ships as:** `fix(honeypot)`. Proposal pull request `docs(openspec): propose align-simulation-across-pods and deepen-paper-simulation`; code pull request `fix(honeypot): align simulated players across pods`.

**Dependencies**

- Depends on the merged `simulate-paper-server` code (`Population`, `PopulationCurve`, `Simulation`, `LobbyWorld`). No Minestom change.
- The proposal pull request is merged before group 1 starts (manual).
- Red-green order inside each group: the failing test is written first, then the production code, then the refactor.
- Group 1 is the base for groups 2 to 4. Groups 2 and 3 can run in parallel after group 1. Group 4 needs group 2.
- Change 2 (`deepen-paper-simulation`) depends on this change: its restart and downtime rules use the pure set and the cap defined here.
- The code pull request contains no file under `openspec/`. Checkboxes are ticked in a follow-up pull request.
- Before any Gradle run, check `MemAvailable` in `/proc/meminfo` (at least 4 GB) and run `heavy ./gradlew <task> --max-workers=2`.
- Every test follows F.I.R.S.T.: injected `java.time.Clock`, no sleeps, no `Random` in the set, one behaviour per test, each test builds its own instances.

## 1. Pure seats and curve (red, green)

Test class: `OnlineRankTest` in the population package. No server, no clock except an injected one.

- [ ] 1.1 Red: two seat functions with the same seed and zone, evaluated at the same instant, return equal sets regardless of the instant at which each was created.
- [ ] 1.2 Red: the set size equals `PopulationCurve.target` at 2 880 instants across two days, for the default bounds.
- [ ] 1.3 Red: `PopulationCurve.target` with interpolated noise is equal at two instants of the same slot boundary from both sides (continuity within 1 step) and stays in [min, max].
- [ ] 1.4 Red: the holder of a seat changes only at a block boundary of that seat; block lengths are 40 to 160 minutes; two seats with the same block length have different phases; the name groups of the seats are disjoint and cover the regular pool of `max(180, 6 × max)` names.
- [ ] 1.5 Green: a `OnlineSet` type (pure, no fields that change over time) with `at(Instant)` returning the ordered members, using the seats of 1.1 to 1.4.

## 2. Population from the pure set (red, green)

Test class: `PopulationDiffTest`.

- [ ] 2.1 Red: the joins and leaves of a tick are exactly the difference of the sets at the previous and the current instant, leaves listed before joins.
- [ ] 2.2 Red: a population created at 03:00 and one created at 15:00 announce the same changes after the same instant (no initial join messages on a new pod).
- [ ] 2.3 Red: changing the number of `step()` calls before evaluation does not change the set.
- [ ] 2.4 Red: two `Population` instances built with two different `RandomGenerator` implementations give equal sets (the generator is no longer used for the set).
- [ ] 2.5 Red: the staff rule (MOD and ADMIN from 10:00 local, OWNER on evenings by the date hash) yields the same staff set on two pods at one instant.
- [ ] 2.6 Green: `Population` delegates the set to `OnlineSet`, drops `nextChangeAt`, the cooldown and the boot-relative counter; `prefill()` is removed.
- [ ] 2.7 Refactor: remove the `RandomGenerator` parameter of `Population` and update its callers.

## 3. Ping sample (red, green)

Test class: `PingSampleTest`.

- [ ] 3.1 Red: two status requests in the same five-second bucket produce equal samples.
- [ ] 3.2 Red: two requests in different buckets with the same set produce different samples (for a set of at least 13 members).
- [ ] 3.3 Red: the sample has at most 12 names, all drawn from the online set, and the count equals the set size plus the admitted count.
- [ ] 3.4 Green: `Simulation.status` computes the set from the clock and the sample from the bucket; `pingRandom` is removed.

## 4. Lobby time (red, green)

Test class: `LobbyTimeTest`.

- [ ] 4.1 Red: the time written for an instant equals `floor(epochMillis / 50 * 0.25) mod 24000` for a set of instants, including two instants one day apart and an instant across a DST change (the zone does not matter).
- [ ] 4.2 Red: two lobby instances in the same zone write equal times at the same instant.
- [ ] 4.3 Green: `LobbyWorld` writes the time from the clock on each tick and sets the vanilla clock rate to zero.

## 5. Invariants and privacy (red, green)

Test class: `PodAgreementTest` (integration with the Minestom test `Env`, `env.tick()`, no sleeps).

- [ ] 5.1 Red: two `Simulation` instances built in two `Env`s with the same seed, started at different clock instants, report equal `lanius.simulated_players` values at the same instant.
- [ ] 5.2 Red: no metric, attribute or log record differs from the contract of `simulate-paper-server`: the set of metric names and attribute keys is unchanged (snapshot test).
- [ ] 5.3 Red: the session share shorter than ten minutes over one simulated day is below 15 % for three seeds; the measured values are recorded in the code pull request.
- [ ] 5.4 Green: if 5.3 fails, adjust the block range within 30 to 180 minutes and record the chosen range in the pull request.

## 6. Documentation

- [ ] 6.1 README: a paragraph on pod agreement, the ping total limit (real admitted players per pod) and the required identical `LANIUS_FAKE_*` values across replicas.

## 7. Verification

- [ ] 7.1 Run the targeted tests of groups 1 to 5 with `heavy ./gradlew test --max-workers=2`, then `heavy ./gradlew check --max-workers=2`. Verification: both are green.
- [ ] 7.2 (manual) Run two Lanius processes with the same configuration, one started five minutes after the other, and ping both at the same second. Verification: the online counts and the sample names match at the same second. Record the output in the code pull request.

## 8. Open the code pull request

- [ ] 8.1 Open the code pull request from a branch of `main` with the title `fix(honeypot): align simulated players across pods`. The description is in English, follows the repository's pull request template, and states the pod agreement and the known limit of the real admitted count. It contains no file under `openspec/` and no session attribution line. Verification: the CI checks are green, and `git diff --name-only origin/main` shows no path starting with `openspec/`.
