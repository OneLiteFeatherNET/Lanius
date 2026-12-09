## Why

The public threat-landscape page should show what the honeypot is doing: how many fake players it simulates right now, how that number moves over the day, and how often bots interact with the simulation. Today Lanius records visitors, but nothing describes the simulation itself. The numbers would also help the maintainers judge whether the simulation is believable: a bot that addresses a fake player and gets a reply is a result worth counting, and so is a bot that runs `/plugins` and then leaves.

BLUF: this change adds two aggregate metrics and nothing per player. `lanius.simulated_players` is a gauge with the number of fake players online in one Lanius process, read while the simulation is on. `lanius.simulation_interactions` is a counter with one attribute, `kind`, from a closed set of six values: `mention`, `whisper`, `reply`, `plugins`, `version` and `op_command`. The metrics go to Mimir with the 365-day retention of the other counters. No name, address, text or session identifier is recorded, and no log record is written for an interaction. The metrics are the contract for Strix (`GET /v1/stats`) and the launchpad tile, which are separate changes. The change amends the rule of `simulate-paper-server` that fake players never produce telemetry: fake players still produce no records and no per-player metrics, but the simulation may report these two aggregates.

**Commit type and scope:** `feat(honeypot)`. The code pull request is titled `feat(honeypot): measure the simulated server`.

**Current state:** `simulate-paper-server` is merged. The simulation runs when `LANIUS_SIMULATION` is on. Its fake players are rendered through packets and entities and never create sessions or records (`Simulation`, `ReactionEngine`, `PaperCommands`). The telemetry has seven counters and no simulation metric. A visitor's `/plugins` answer, a whisper or a mention is visible only in the `command` and `chat` records, and only as text.

## What Changes

- **Simulated players gauge:** `lanius.simulated_players`, an observable gauge with no attributes and no unit. Its value is the number of fake players online in this process, staff included, visitors excluded. It is read at each collection. It is registered only while the simulation is on, so with the simulation off the series is absent. In Mimir: `lanius_simulated_players{job="lanius"}`. Each pod reports its own value.
- **Interactions counter:** `lanius.simulation_interactions`, a monotonic counter with exactly one attribute `kind`. It increases once per event at the trigger points listed in the spec:
  - `mention`: a visitor's chat line names an online fake player;
  - `whisper`: a visitor's `/msg`, `/tell`, `/w` (or another private-message alias Lanius handles) targets an online fake player;
  - `reply`: a scripted reply from a fake player is delivered to a visitor who is still online;
  - `plugins`: a visitor runs `/plugins` or `/pl`;
  - `version`: a visitor runs `/version`, `/ver`, `/about` or `/icanhasbukkit`;
  - `op_command`: a visitor runs one of the hidden operator commands (`/op`, `/gamemode`, `/lp` and the others the simulation registers).
  In Mimir: `lanius_simulation_interactions_total{job="lanius",kind=...}`.
- **Amended rule:** `simulate-paper-server` says that fake players produce no metric. That rule is amended to "no per-player record or metric". The two aggregates above are the only metrics the simulation produces.
- **Privacy:** no name, UUID, address, country, text or session identifier is an attribute. Passwords are never stored or logged. `/login` and `/register` are not interaction kinds and are not counted.
- **Silent sources:** an interaction from a silent session (the startup self-check or an internal address, as for every other record) is not counted.

## Capabilities

### New Capabilities

- None. The metrics are added to the existing telemetry capability.

### Modified Capabilities

- `honeypot-telemetry` (from `add-honeypot-server`): ADDED requirements for the two instruments, their trigger points, the silent-source rule and the privacy of the aggregates; MODIFIED requirement "Metric labels carry no personal data", which gains the value set of `kind`.
- `honeypot-fake-population` (from `simulate-paper-server`): MODIFIED requirement "Fake players produce no telemetry", amended as described above.

## Impact

- **Code:** `Telemetry` gets the gauge and the counter. `Simulation` takes an interaction sink in its constructor and reports from the scripted-reply, whisper and mention paths. `Honeypot` registers the gauge after `Simulation.start`, counts the command-based kinds in `onCommand` and implements the sink, which checks the silent flag. A small enum with the six contract names is added to the simulation package. The Minestom library is not changed.
- **Configuration:** none. No environment variable is added, so the Kubernetes-FLUX deployment does not change.
- **Telemetry storage:** two series families in Mimir with the 365-day retention of the other counters. The `kind` attribute has six values, so the series count grows by six. No log record is added. Loki and the session records are unchanged.
- **Dependent changes (not part of this change):** `expose-simulation-stats` in Strix reads both metrics (`max` over pods for the gauge, `increase` summed over pods for the counter). `show-simulated-server` in launchpad shows the result. Launchpad must be deployed before Strix sends the new field.
- **Operations contract:** `openspec/config.yaml` still describes an empty void world. It is updated in the follow-up documentation pull request named in `simulate-paper-server`, not here.

## Out of scope

- The Strix endpoint, the launchpad tile and the FAQ. They are separate changes that consume the contract in design.md.
- Per-name or per-bot statistics. The metrics carry no name, so no per-bot view comes from them.
- Log records for interactions, and any new Loki field.
- Changes to the scripted replies, the population curve, the commands or the fake identities.
- Counting interactions that come from a Minestom client's own behaviour, such as keep-alives or movement.

## Open questions

- Should `reply` also count the join greetings? This proposal says no: a greeting answers nothing the visitor did, and the greeting is not a reply. Decision 4 of design.md records it.
- A whisper that gets an answer produces one `whisper` and one `reply`, and so does a mention. The website must not add the six numbers up as if they were unique bots. The tasks and the spec say so explicitly.
