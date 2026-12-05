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

THE honeypot SHALL NOT place a source address, username, session identifier, chat or command text, password, or network operator identifier in any metric label. Metric labels SHALL only use the values defined for them: intent, protocol version, country, normalized brand, normalized command, payload kind and payload source.

#### Scenario: Metric for a login

- **GIVEN** a cracked client with a known address logs in
- **WHEN** the login counter is exported
- **THEN** its labels contain only the country
- **AND** no label contains the session identifier

### Requirement: Every connection is one session

THE honeypot SHALL give each accepted TCP connection a new random session identifier before it reads the first packet, and SHALL put that identifier on every event record of the connection, including connections that only send a status ping.

#### Scenario: Status ping only

- **GIVEN** a client that only requests the server status
- **WHEN** the connection ends
- **THEN** its handshake record and its disconnect record carry the same session identifier

#### Scenario: Two connections from one address

- **GIVEN** two connections from the same source address
- **WHEN** both are recorded
- **THEN** they carry different session identifiers

### Requirement: Session records form an ordered timeline

FOR each session, THE honeypot SHALL emit its handshake, login, client brand, chat, command, payload and disconnect records in the order in which they occurred. THE honeypot SHALL give each record a timestamp that is never earlier than the timestamp of the previous record of the same session.

#### Scenario: Login session

- **GIVEN** a cracked client that handshakes with intent `login`, sends a client brand, logs in, sends a chat message and `/op`, and then disconnects
- **WHEN** its records are exported
- **THEN** they appear in the order handshake, login, client_brand, chat, command, disconnect
- **AND** all of them carry the same session identifier

#### Scenario: Clock moves backwards

- **GIVEN** the clock reads a time earlier than the timestamp of the previous record of the session
- **WHEN** the next record is emitted
- **THEN** its timestamp equals the timestamp of the previous record

### Requirement: Event records carry the session and the details

FOR each handshake, login, client brand, chat message, command, payload and disconnect, THE honeypot SHALL emit one event record carrying the session identifier. Event records MAY contain the source address, the username, the client brand, the server address and port, and chat or command text.

#### Scenario: Login event

- **GIVEN** a cracked client logs in
- **WHEN** the event is emitted
- **THEN** the record contains the source address, the username and the intent
- **AND** no password field exists

#### Scenario: Long chat message

- **GIVEN** a client sends a chat message of 1000 characters
- **WHEN** the event is emitted
- **THEN** the recorded text has 256 characters

### Requirement: Event records never contain a password

FOR `/login`, `/l`, `/register` and `/reg`, THE honeypot SHALL write only the command name as the recorded text. Event records SHALL NOT contain passwords.

#### Scenario: Login command with a password

- **GIVEN** a client sends `/login` followed by a password
- **WHEN** the command is recorded
- **THEN** the recorded text is `login`
- **AND** the password appears in no record

### Requirement: Disconnect closes every session once

WHEN a session ends for any reason (the client leaves, the idle timeout passes, the server shuts down, or a status-only client closes the connection), THE honeypot SHALL emit exactly one `disconnect` record for that session. The record SHALL carry `lanius.duration_ms`: the time from the moment the connection was accepted until the disconnect.

#### Scenario: Idle kick

- **GIVEN** a player has sent nothing for the idle time
- **WHEN** the honeypot disconnects the player
- **THEN** one disconnect record exists for the session
- **AND** its duration equals the time elapsed on the clock since the connection was accepted

#### Scenario: Second close

- **GIVEN** a session has already written its disconnect record
- **WHEN** its connection closes again
- **THEN** no second disconnect record is written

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
