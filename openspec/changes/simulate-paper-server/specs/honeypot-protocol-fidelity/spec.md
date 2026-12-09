## ADDED Requirements

### Requirement: Legacy server list ping answers like Paper

WHEN a client sends a legacy server list ping (`0xFE`, including the 1.6 form), THE honeypot SHALL answer in Paper's legacy format with the same MOTD, online count, maximum and version as the modern status. IF Minestom already answers the legacy ping, THE honeypot SHALL use Minestom's answer and SHALL only change its values.

#### Scenario: Legacy answer

- **GIVEN** a client that sends the legacy ping
- **WHEN** the honeypot answers
- **THEN** the answer carries the MOTD, the online count, the maximum and a `Paper` version string

#### Scenario: Counts agree

- **GIVEN** the modern status and the legacy ping at one moment
- **WHEN** both are compared
- **THEN** the online count and the maximum are equal

### Requirement: GameSpy4 query is optional and off by default

THE honeypot SHALL answer the GameSpy4 UDP query protocol only when `LANIUS_QUERY_ENABLED` is `true`. WHEN it is not enabled, THE honeypot SHALL NOT open a UDP port for the query and SHALL NOT answer any UDP request.

#### Scenario: Default off

- **GIVEN** `LANIUS_QUERY_ENABLED` is not set
- **WHEN** the honeypot starts
- **THEN** no UDP query port is open

#### Scenario: Enabled

- **GIVEN** `LANIUS_QUERY_ENABLED` is `true`
- **WHEN** a valid handshake request arrives on the query port
- **THEN** the honeypot answers with the challenge token

### Requirement: Full stat answer matches the rest of the server

WHEN a full stat request arrives on the enabled query port, THE honeypot SHALL answer with the hostname, gametype `SMP`, game_id `MINECRAFT`, the version, a plugin list in the form `Paper on <version>: EssentialsX <v>; LuckPerms <v>; WorldEdit <v>; WorldGuard <v>; Vault <v>; CoreProtect <v>`, the map world, `numplayers` equal to the online count, `maxplayers` equal to `LANIUS_DISPLAY_MAX_PLAYERS`, and the player list of the online fake population.

#### Scenario: Counts equal the status

- **GIVEN** the query is enabled, with 40 online fake players and 1 admitted real player
- **WHEN** a full stat request arrives
- **THEN** `numplayers` is 41 and `maxplayers` is `LANIUS_DISPLAY_MAX_PLAYERS`

#### Scenario: Player list

- **WHEN** a full stat request arrives
- **THEN** the player list contains the names of the online fake population, and it matches the ping sample

### Requirement: Query requests are recorded as a query event

WHEN a query request arrives from a public source while the query is enabled, THE honeypot SHALL write one `query` event with the attributes `client.address`, `query.kind` (`handshake` or `stat`) and, when resolved, the geo attributes `geo.country`, `geo.asn` and `geo.as_org`. THE honeypot SHALL NOT record the session identifier of the request, SHALL NOT create a session or byte count for it, and SHALL NOT record a request from an internal source.

#### Scenario: Stat request recorded

- **GIVEN** the query is enabled and a public source sends a full stat request
- **WHEN** the request is answered
- **THEN** one `query` event exists with `query.kind` `stat` and the source address as `client.address`

#### Scenario: Internal source silent

- **GIVEN** the query is enabled and a request arrives from a private address
- **WHEN** the request is answered
- **THEN** no `query` event is written

#### Scenario: No session identifier recorded

- **WHEN** a `query` event is written
- **THEN** it has no session identifier attribute

### Requirement: Query events follow the privacy rules of handshakes

THE honeypot SHALL store `query` events with the same retention and the same handling as `handshake` records of `add-honeypot-server`, and SHALL NOT add any metric or label for them.

#### Scenario: No metric for queries

- **GIVEN** the query is enabled and 100 requests are answered
- **WHEN** the metrics are exported
- **THEN** no metric has a query-specific name or label

### Requirement: Known limitations are documented

THE honeypot documentation SHALL state that a fingerprinter can still distinguish Minestom from Paper through protocol details such as the order of configuration packets, registry and known-pack data and timing. THE change SHALL NOT attempt to close these differences beyond the cheap measures of the other requirements.

#### Scenario: README states the limit

- **WHEN** the README is read
- **THEN** it contains the known-limitations statement with these examples
