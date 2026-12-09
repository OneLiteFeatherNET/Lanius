## ADDED Requirements

### Requirement: The simulated player count is a gauge

WHILE the simulation is on, THE honeypot SHALL export the observable gauge `lanius.simulated_players` with no attributes and no unit. Each collection SHALL report the number of fake players online in this process, staff included and visitors excluded. WHILE the simulation is off, THE honeypot SHALL NOT register the gauge, so that no series exists.

#### Scenario: Population online

- **GIVEN** the simulation is on and 47 fake players are online
- **WHEN** the gauge is collected
- **THEN** its value is 47 and it carries no attributes

#### Scenario: Visitors are not counted

- **GIVEN** the simulation is on, 47 fake players are online and two visitors are connected
- **WHEN** the gauge is collected
- **THEN** its value is 47

#### Scenario: Zero is reported

- **GIVEN** the simulation is on and no fake player is online
- **WHEN** the gauge is collected
- **THEN** its value is 0, not an absent series

#### Scenario: Simulation off

- **GIVEN** `LANIUS_SIMULATION` is off
- **WHEN** the metrics are collected
- **THEN** no metric named `lanius.simulated_players` is present

### Requirement: The interaction counter has six closed kinds

WHILE the simulation is on, THE honeypot SHALL export the monotonic counter `lanius.simulation_interactions` with exactly one attribute, `kind`. THE attribute SHALL take only the values `mention`, `whisper`, `reply`, `plugins`, `version` and `op_command`, and the counter SHALL increase by one per event of that kind.

#### Scenario: Six values only

- **GIVEN** the simulation has handled interactions of every kind
- **WHEN** the counter is collected
- **THEN** every data point carries `kind` with one of the six values, and no other value

### Requirement: Mentions are counted once per line

WHILE the simulation is on, THE honeypot SHALL count `mention` once for each visitor chat line that contains the name of an online fake player. THE count SHALL be made before any rate limit applies, so a line whose reply is silenced is still counted.

#### Scenario: Mention counted once per line

- **GIVEN** a visitor writes one chat line that names the online fake player `Example_12` once and names `Example_40` as well
- **WHEN** the line is handled
- **THEN** the `mention` count increases by one

#### Scenario: Mention counted when the reply is silenced

- **GIVEN** the visitor has used up the reply limit of the rate limiter
- **WHEN** the visitor writes a line that names an online fake player
- **THEN** the `mention` count increases by one and no reply is scheduled

### Requirement: Whispers to fake players are counted when handled

WHILE the simulation is on, THE honeypot SHALL count `whisper` once for each visitor command `/msg`, `/tell`, `/w`, `/whisper` or `/m` whose target is an online fake player, with or without a namespace. THE count SHALL be made when the command is handled, and SHALL NOT be made for a visitor or an offline name as target.

#### Scenario: Whisper to a fake player

- **GIVEN** the fake player `Example_12` is online
- **WHEN** a visitor sends `/msg Example_12 hi`
- **THEN** the `whisper` count increases by one

#### Scenario: Whisper to anyone else

- **GIVEN** no fake player named `Ghost_99` is online
- **WHEN** a visitor sends `/msg Ghost_99 hi`
- **THEN** the `whisper` count does not change


### Requirement: Scripted replies are counted when delivered

WHILE the simulation is on, THE honeypot SHALL count `reply` once for each scripted reply from a fake player that is delivered to a visitor who is still online. THE join greeting SHALL NOT be counted as a reply, and a reply due for a visitor who has left SHALL NOT be counted.

#### Scenario: Reply delivered

- **GIVEN** a scripted reply is due for a visitor who is still online
- **WHEN** the reply is delivered
- **THEN** the `reply` count increases by one

#### Scenario: Reply to a visitor who left

- **GIVEN** a scripted reply is due for a visitor who has disconnected
- **WHEN** the reply's time comes
- **THEN** the `reply` count does not change

#### Scenario: Join greeting

- **GIVEN** a visitor joins the lobby
- **WHEN** the greetings are scheduled and delivered
- **THEN** the `reply` count does not change


### Requirement: Command interactions are counted at their trigger

WHILE the simulation is on, THE honeypot SHALL count `plugins` once for each visitor command `/plugins` or `/pl`, and `version` once for each visitor command `/version`, `/ver`, `/about` or `/icanhasbukkit`, both with or without a namespace. THE honeypot SHALL count `op_command` once for each visitor command in the hidden operator set or the LuckPerms set of the simulation. Each count SHALL be made when the command is handled, and the visitor SHALL receive the same answer as before.

#### Scenario: Plugin and version commands

- **GIVEN** a visitor runs `/pl` and then `bukkit:version Paper`
- **WHEN** both commands are handled
- **THEN** the `plugins` count increases by one and the `version` count increases by one

#### Scenario: Operator command

- **GIVEN** a visitor, who is never an operator, runs `/lp user Example_12 info`
- **WHEN** the command is handled
- **THEN** the `op_command` count increases by one and the visitor receives the same answer as before this change

#### Scenario: Unlisted command

- **GIVEN** a visitor runs `/help` or `/list`
- **WHEN** the command is handled
- **THEN** no `lanius.simulation_interactions` count changes

#### Scenario: Login and register are not counted

- **GIVEN** a visitor runs `/login` or `/register`
- **WHEN** the command is handled
- **THEN** no `lanius.simulation_interactions` count changes


### Requirement: Interactions from silent sources are not counted

THE honeypot SHALL NOT increase `lanius.simulation_interactions` for an event whose visitor's session is silent, that is, the startup self-check or a connection from an internal address. Such an event SHALL NOT produce any other record or metric.

#### Scenario: Self-check traffic

- **GIVEN** the startup self-check sends a `/pl` command through a silent session
- **WHEN** the command is handled
- **THEN** no `plugins` count is added

#### Scenario: Public visitor

- **GIVEN** a visitor from a public address runs `/pl`
- **WHEN** the command is handled
- **THEN** the `plugins` count increases by one

### Requirement: Simulation metrics carry no identifying data

THE honeypot SHALL NOT place a fake player's name or UUID, a visitor's name, address, country or session identifier, chat or command text, or a password in any attribute of `lanius.simulated_players` or `lanius.simulation_interactions`. The attribute `kind` SHALL be the only attribute of the counter. THE honeypot SHALL NOT write a log record for an interaction, and SHALL NOT write any record that names a fake player because of an interaction.

#### Scenario: Attribute keys

- **GIVEN** the simulation has produced interactions of all six kinds
- **WHEN** the counter is collected
- **THEN** the only attribute key of every data point is `kind`
- **AND** its six values are exactly `mention`, `whisper`, `reply`, `plugins`, `version` and `op_command`

#### Scenario: No log record

- **GIVEN** a visitor runs `/pl`
- **WHEN** the command is handled
- **THEN** the log records contain the `command` record of the visitor and no record for the interaction

### Requirement: Simulation metrics are stored with the metrics retention

THE honeypot SHALL store `lanius.simulated_players` and `lanius.simulation_interactions` in Mimir with the retention of the other counters, 365 days, and SHALL NOT store them in Loki.

#### Scenario: Retention

- **GIVEN** a deployment with the simulation on for 30 days
- **WHEN** the series of the two metrics are queried after 30 days
- **THEN** the series exist for the whole period and no `lanius` log stream carries their values

## MODIFIED Requirements

### Requirement: Metric labels carry no personal data

THE honeypot SHALL NOT place a source address, username, session identifier, chat or command text, password, or network operator identifier in any metric label. Metric labels SHALL only use the values defined for them: intent, protocol version, country, normalized brand, normalized command, payload kind, payload source and simulation interaction kind.

#### Scenario: Metric for a login

- **GIVEN** a cracked client with a known address logs in
- **WHEN** the login counter is exported
- **THEN** its labels contain only the country
- **AND** no label contains the session identifier

#### Scenario: Metric for an interaction

- **GIVEN** a visitor runs `/pl` on a simulated server
- **WHEN** the interaction counter is exported
- **THEN** its only label is `kind` with the value `plugins`
- **AND** no label contains the visitor's name or address
