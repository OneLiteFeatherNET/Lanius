## ADDED Requirements

### Requirement: Counters cover the public picture

THE honeypot SHALL export monotonic counters for handshakes by intent, protocol version and country; logins by country; client brands; commands; chat messages; and payloads by kind and source. Each counter SHALL increase once per event it describes.

#### Scenario: One status ping

- **GIVEN** the collector is reachable
- **WHEN** one status ping is answered
- **THEN** the handshake counter for intent `status` increases by one with that protocol version and country

#### Scenario: One command

- **GIVEN** the collector is reachable
- **WHEN** a client sends one command
- **THEN** the command counter increases by one under its normalized name

### Requirement: Metric labels carry no personal data

THE honeypot SHALL NOT place a source address, username, chat or command text, password, or network operator identifier in any metric label. Metric labels SHALL only use the values defined for them: intent, protocol version, country, normalized brand, normalized command, payload kind and payload source.

#### Scenario: Metric for a login

- **GIVEN** a cracked client with a known address logs in
- **WHEN** the login counter is exported
- **THEN** its labels contain only the country

### Requirement: Event records carry the details and never a password

FOR each handshake, login, client brand, chat message, command, payload and disconnect, THE honeypot SHALL emit one event record. Event records MAY contain the source address, the username, the normalized and raw client brand, and command or chat text truncated to 256 characters. Event records SHALL NOT contain passwords.

#### Scenario: Login event

- **GIVEN** a cracked client logs in
- **WHEN** the event is emitted
- **THEN** the record contains the source address, the username and the intent
- **AND** no password field exists

#### Scenario: Long chat message

- **GIVEN** a client sends a chat message of 1000 characters
- **WHEN** the event is emitted
- **THEN** the recorded text has 256 characters

### Requirement: Country is attached only when a database is configured

WHERE a DB-IP Lite country database is configured and contains the source address, THE honeypot SHALL attach the two-letter country code to handshake and login counters and event records. OTHERWISE it SHALL use `unknown` as the country. The honeypot SHALL attach network operator details to event records only and never to metric labels.

#### Scenario: No database configured

- **GIVEN** no country database is configured
- **WHEN** a login is counted
- **THEN** the country label is `unknown`

#### Scenario: Address not in the database

- **GIVEN** a country database is configured
- **WHEN** a login from an address without an entry is counted
- **THEN** the country label is `unknown`

### Requirement: Telemetry failure never stops the honeypot

IF the telemetry collector is unreachable or slow, THEN THE honeypot SHALL keep answering pings and admitting clients, SHALL drop or hold telemetry within a fixed memory limit, and SHALL NOT restart.

#### Scenario: Collector is down

- **GIVEN** the collector does not accept connections
- **WHEN** clients keep pinging and logging in for one hour
- **THEN** pings and logins still succeed
- **AND** the honeypot's memory use stays within its limit

#### Scenario: Collector comes back

- **GIVEN** the collector was unreachable for ten minutes
- **WHEN** it becomes reachable again
- **THEN** new telemetry is exported without a restart
