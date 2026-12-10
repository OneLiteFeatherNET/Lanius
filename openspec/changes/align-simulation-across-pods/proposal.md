## Why

A scanner that pings a Lanius address twice can reach two different pods behind the same LoadBalancer VIP. Today those pods disagree: the online count, the names in the ping sample and the lobby time differ, so the website and Grafana show one deployment with 89 players in one place and 93 in another. A real Paper server never does that at the same second, so the divergence is a fingerprint that marks Lanius as a honeypot.

BLUF: the set of fake players that are online becomes a pure function of (seed, wall-clock instant, zone). Two pods with the same configuration agree at the same second, whatever their start time or uptime. The ping sample becomes a pure function of (seed, five-second bucket), and the lobby clock follows the wall clock. Nothing is stored and nothing is shared between pods. The count still follows `PopulationCurve`, joins and leaves still happen at staggered times, and sessions still last most of the time well over 10 minutes.

**Commit type and scope:** `fix(honeypot)`. The code pull request is titled `fix(honeypot): align simulated players across pods`.

**Current state:** `simulate-paper-server` is merged. `PopulationCurve.target` is already pure. `Population` is not: joins, leaves and session lengths draw from a `Random` in call order (`new Random(seed ^ 0x9E37L)`), the first step arms `nextChangeAt`, the prefill runs at boot, and the change cadence counts ticks since boot (`Simulation` around lines 209 to 234). The ping sample is reshuffled on every request with `pingRandom` (`Simulation` around lines 168 to 175). `LobbyWorld` sets the time of day at boot and advances it at rate 0.25 (`LobbyWorld` around lines 96 to 99).

## What Changes

- **Pure online set:** which fake players are online, and therefore the count, the tab list, the lobby NPC set and the staff online, is computed from (seed, instant, zone). No step, no boot time and no stored state decides it. The server has one seat per possible player; the first N(t) seats are filled, where N(t) is the curve. Each seat has its own group of names and hands over between them in blocks of 40 to 160 minutes, staggered per seat. The regular name pool grows to six names per seat. Details and the rejected alternatives are in design.md.
- **Joins and leaves:** derived by diffing the online set between two ticks. A visitor sees the same joins and leaves as the other pod would show at that second.
- **Ping sample:** up to 12 names chosen from the online set by a hash of (seed, identity, five-second bucket). The sample changes every five seconds, as on Paper, and is the same on every pod.
- **Lobby time:** the lobby time of day is written from the wall clock on each tick, in the Minecraft day cycle, and the vanilla advance is switched off.
- **Privacy:** nothing new is stored, logged or sent. Offline v3 UUIDs stay as they are. No password handling changes.

## Capabilities

### New Capabilities

- None.

### Modified Capabilities

- `honeypot-fake-population` (from `simulate-paper-server`): ADDED "Online set is a pure function of seed, instant and zone", "Sessions are staggered and mostly long", "Population steps follow the pure set" and "Lobby time follows the wall clock". The last two supersede the cadence wording of "Population changes gradually" and the day-cycle wording of "Living population details" of `simulate-paper-server`; the delta is ADDED-only because that change is not archived yet.
- `honeypot-server-identity` (from `simulate-paper-server`): ADDED "Ping sample is stable for five seconds".

## Impact

- **Code:** `population/Population` loses its `Random` and its cooldown state and computes the set from the clock. `PopulationCurve` gets a noise term that is interpolated between 15-minute slots (see design.md, decision 2). `Simulation.status` computes the sample from the clock instead of the tick snapshot. `LobbyWorld` writes the time from the clock.
- **Configuration:** none. No environment variable is added.
- **Telemetry:** no metric, log record or attribute is added or renamed. `lanius.simulated_players` becomes equal across pods at the same second, which is the intended effect. The fake part of the ping count agrees across pods. The real admitted count per pod does not (see Known limits).
- **Operations:** pods need the same `LANIUS_FAKE_SEED`, `LANIUS_FAKE_MIN`, `LANIUS_FAKE_MAX` and `LANIUS_FAKE_ZONE`. The Kubernetes-FLUX deployment must keep these equal across replicas; this is a check, not a change.

## Out of scope

- Fake chat lines, reactions and the join greetings. They are visible only to a connection on one pod, so they cannot reveal a divergence between pods.
- Telemetry names and attributes. They are unchanged.
- Strix and launchpad. They need no change.
- Sharing state between pods, a store or a leader. This was rejected (design.md, option C).
- The real admitted player count. It is per pod by nature.

## Known limits

- The total in the ping is the fake count plus the real players admitted on this pod. A visitor connected to one pod changes that pod's total only. The fake part is identical on both pods.
- A fingerprinter can still see a deterministic schedule if it watches for days. The seat blocks are long and staggered, which makes the schedule hard to read from outside, but it is not random.

## Open questions

- Should a rotation that is about to end be visible in the tab list as a leave and a join within the same second? This proposal allows it and does not smooth it out.
