## MODIFIED Requirements

### Requirement: Fake players produce no telemetry

THE honeypot SHALL NOT create a session, a `handshake`, `login`, `chat`, `command`, `payload`, `client_brand` or `disconnect` record, a `query` record, a per-player metric or any byte count for a fake player. Fake players SHALL NOT count against `LANIUS_MAX_PLAYERS`. The only metrics that the simulation produces are the two aggregates of `honeypot-telemetry`, `lanius.simulated_players` and `lanius.simulation_interactions`. Neither carries a fake player's name, UUID, rank or any other per-player value.

#### Scenario: Population running without visitors

- **GIVEN** the honeypot runs with 100 fake players and no visitor connected
- **WHEN** the population has stepped and chatted for several minutes
- **THEN** no session, record or per-player metric is created for any fake player

#### Scenario: Admission cap unchanged

- **GIVEN** `LANIUS_MAX_PLAYERS` is 2 and 60 fake players are online
- **WHEN** a third real visitor logs in
- **THEN** the visitor is admitted as before, since fake players take no slot

#### Scenario: Aggregates only

- **GIVEN** the simulation is on with 60 fake players online
- **WHEN** all metrics of the honeypot are collected
- **THEN** the only metric that describes the simulation is `lanius.simulated_players`, with the value 60, and the counter `lanius.simulation_interactions`
- **AND** no metric or attribute contains a fake player's name or UUID
