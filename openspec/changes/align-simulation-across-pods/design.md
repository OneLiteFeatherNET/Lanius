## Context

Lanius runs one or more pods behind one LoadBalancer VIP with the same configuration. Each pod runs its own simulation from `LANIUS_FAKE_SEED`, `LANIUS_FAKE_MIN`, `LANIUS_FAKE_MAX` and `LANIUS_FAKE_ZONE`. The target count is pure already. The online set is not: `Population` keeps state (an online map, a cooldown, a `Random` consumed in call order, a boot-relative tick counter), so two pods that started at different times hold different sets. The ping sample uses a per-request `Random`. The lobby time is set at boot.

Constraints: no shared state between pods (no store, no leader, no network call between pods). Telemetry names stay unchanged. Tests follow F.I.R.S.T.: injected `java.time.Clock`, no sleeps, each test builds its own instances.

## Telemetry contract

This change adds no metric, log event, attribute or label. Existing contract names are unchanged: `lanius.simulated_players` (gauge, no attributes), `lanius.simulation_interactions` (`kind`), and the records `handshake`, `login`, `chat`, `command`, `payload`, `client_brand`, `disconnect`. The only observable effect is that `lanius.simulated_players` is equal across pods at the same second, as long as the pods share their configuration.

## Decisions

### 1. Which identities are online: options

**Decision drivers**

- The set must be a pure function of (seed, instant, zone).
- The count must equal `PopulationCurve` at every second, so the curve is the target, not a cap.
- Joins and leaves must be staggered, and most sessions must last well over 10 minutes.
- Changes must stay bounded (no mass join at a boundary).
- A pod that starts mid-day must show the same set immediately, without a prefill.

**Options**

- **A. Per-identity session schedule with the curve as a cap.** For each identity and each day, a hashed schedule of sessions (start, length 10 to 180 minutes). The online set at t is the identities whose session covers t, cut down to the curve by priority. Problem: when fewer sessions cover t than the curve asks for, the count falls short of the curve, so a fill rule is needed, and every fill rule is a second scheme. Count-following is weak.
- **B. Rank by hashed priority that rotates at staggered per-identity windows.** Each identity i has a window length P_i (10 to 170 minutes, from the hash of seed and identity) and a phase so that its windows start at different instants. In window k, identity i has priority h(seed, i, k). The online set at t is the N(t) identities with the highest priority at t, where N(t) = `PopulationCurve.target(t)`. A session is the time an identity stays inside the top N, and it ends when its window rotates out of the top N or when N falls.
- **C. Shared state through a store.** Rejected. It adds a dependency and a network path between pods, and a store outage would change what a scanner sees. The request of the task explicitly excludes it.

- **D. Seats with private names and per-seat blocks.** There are `LANIUS_FAKE_MAX` seats. Seat j is filled while j < N(t). The regular pool is split into disjoint groups, one per seat, by a hash of (seed, identity). Each seat has its own block length L_j (40 to 160 minutes) and phase φ_j from the hash of (seed, j). In block k the seat is held by one name of its group, chosen by h(seed, j, k), so the same name can hold several blocks in a row. The online set at t is the holders of the filled seats.

**Decision:** D (revised during apply; B was implemented first).

**Reasons:** B was measured in apply: 45 % of sessions were shorter than ten minutes (seeds 42, 7, 1234), also with minimum windows of 30 and 60 minutes. Names near the rank cut are evicted whenever a neighbour's window rotates above them, and newcomers start near the cut. D keeps every advantage of B: it is pure, the count is exactly N(t), and changes are staggered because seats rotate on their own blocks. A session is cut short only when its seat is emptied by a falling curve, or when a rising curve fills a seat in the middle of a block. Because groups are disjoint, no name can be online twice. A handover inside a seat is one leave and one join in the same second; across 100 seats with different phases this does not stand out.

**Consequences**

- The regular pool grows from 180 to `max(180, 6 × LANIUS_FAKE_MAX)` (600 at the default 100), so each seat has about six names and the daily unique names fit a server of that size. The names change once with this deploy; they stay deterministic per seed.
- Cost: one hash per filled seat per evaluation, no sort over the pool.
- A fingerprinter watching for days could in principle infer the blocks. They are not public, they are per seed, and they are staggered.
- Rejected refinement of B: smooth priorities (value noise between window anchors). It reduces jumps but not crossings at the cut, and its session lengths cannot be bounded by construction.
- Staff take a fixed prefix of the count instead of a seat: a MOD or ADMIN is eligible from 10:00 local time, one of them at a time is drawn from the hash of the day, and the OWNER uses the existing evening share keyed by the date (the same pure rule as today, expressed without the `Random`).

### 2. Curve noise is interpolated between slots

**Decision:** the seeded noise of `PopulationCurve` is interpolated linearly between the values of adjacent 15-minute slots, evaluated at the exact instant.

**Reasons:** with per-slot steps, N(t) jumps by up to six at each slot boundary, which means a burst of joins or leaves inside one second. Interpolation keeps N(t) continuous, so changes stay within the bound of the spec "Population changes gradually".

**Consequences:** the same instant, zone and seed still give the same target, and the target still stays in [min, max]. The test that pins the day shape keeps its points. The noise amplitude is unchanged.

### 3. Join and leave events are a diff of the set

**Decision:** on each tick the set is computed for the current instant. The joins are the identities in the new set but not in the previous one, the leaves the reverse. The previous set is held in memory only for this diff. A new pod has no previous set and announces nothing for the initial set; a visitor who connects sees the set as it is.

**Reasons:** the events follow from the pure set, so they cannot diverge between pods. No event queue exists to replay after a restart.

**Consequences:** a restart produces no join messages for the initial population. Several changes can occur in the same second (for example, a rotation and a curve change); they are announced in the order leaves before joins.

### 4. Ping sample is a pure function of a five-second bucket

**Decision:** `Simulation.status` takes the online set computed from the clock at the moment of the ping, not the snapshot of the last tick. The sample is the first 12 names of the set sorted by `h(seed, identity uuid, bucket)` where `bucket = epochSecond / 5`.

**Reasons:** Paper changes the sample every few seconds; a fixed sample is a tell. Using the clock instead of the tick snapshot removes a one-second phase difference between pods, which would otherwise show up on a ping.

**Consequences:** the status reads the clock and the set on the network thread, so the computation must be free of shared mutable state. That is true for the pure set; the tests cover it.

### 5. Lobby time follows the wall clock

**Decision:** `LobbyWorld` writes the time of day on each tick as `floor(epochMillis / 50 * 0.25) mod 24000`: the Unix epoch counted in game ticks at today's rate of 0.25, so one lobby day still lasts 80 minutes as now. The vanilla clock rate is set to zero.

**Reasons:** the time must be the same on both pods at the same instant and must not depend on the boot time. Mapping one real day onto one game day was rejected: the lobby would stay bright or dark for hours, which no Paper server with a daylight cycle does.

**Consequences:** the client interpolates the time between writes; with one write per tick there is no visible step.

### 6. Known limits

The ping total includes the real players admitted on the answering pod. This is documented in the README and not closed here (see proposal, Known limits).

## Behaviour

- Given the same seed, zone and config, at any instant t the online set, the sample of a bucket and the lobby time are the same on every pod.
- The count equals `PopulationCurve.target(t)` at every second, from the first second of a process: there is no warm-up.
- Joins and leaves per second are bounded by the rotation rate and the curve slope, not by a cooldown.

## Performance budget

- One hash per filled seat per tick, plus staff. The cost is recorded in the code pull request from one local run with the real pool; no test asserts a timing (F.I.R.S.T.: no wall-clock assertions).

## Tests

- Two `Population` (or the new pure set type) instances with the same seed and zone, injected clocks at different instants (boot at 03:00 and at 15:00 of the previous day), must produce equal sets when both are evaluated at the same instant. No `step()` loop is needed for the equality.
- Changing the number of steps before evaluation does not change the set.
- The set size equals `PopulationCurve.target(t)` for 2 880 instants across two days.
- The sample of a ping equals across two `Simulation.status` calls at the same clock instant and differs between two buckets.
- The lobby time at two instants 0 s and 1 s apart differ by 5 game ticks (rate 0.25), and is equal on two pods at the same instant.
- Joins and leaves from the diff are the difference of two sets and nothing else (property check over a seeded range of instants).

## Risks

- Hidden coupling: any code path that still reads `Random` for the set breaks the equality. Covered by a test that runs with two different `RandomGenerator` instances and expects equal output.
- Session length regression: a falling curve empties the highest seats first, which ends the sessions on them. The test measures the share of sessions shorter than 10 minutes over one simulated day and asserts it stays below a stated bound (to be set in apply from a run, recorded in the code pull request).
