## ADDED Requirements

### Requirement: Every accepted connection counts its bytes

WHEN an accepted connection reads or writes bytes on its socket, THE honeypot SHALL add the number of bytes read to that session's inbound total and the number of bytes written to its outbound total. THE honeypot SHALL count these bytes also for connections that end during the handshake or login and for bytes that do not parse as packets.

#### Scenario: Connection kicked during login

- **GIVEN** a client that sends a login start and is disconnected by the honeypot before it is admitted
- **WHEN** the connection ends
- **THEN** its inbound total includes the bytes of the handshake and login start
- **AND** its outbound total includes the bytes of the disconnect message

#### Scenario: Unparseable bytes

- **GIVEN** a scanner that sends 4096 bytes that are not a valid Minecraft packet
- **WHEN** the connection ends
- **THEN** its inbound total includes those 4096 bytes

### Requirement: Disconnect record carries the session byte totals and client address

FOR the single `disconnect` record of each session, THE honeypot SHALL carry `lanius.bytes_in` and `lanius.bytes_out` as long integers equal to the session's inbound and outbound totals at close, and `client.address` equal to the source address on the session's handshake record.

#### Scenario: Client leaves after a login

- **GIVEN** a client whose handshake record carries `client.address` 203.0.113.7
- **WHEN** the client leaves after the session has counted 5210 inbound and 88431 outbound bytes
- **THEN** the disconnect record carries `lanius.bytes_in` 5210, `lanius.bytes_out` 88431 and `client.address` 203.0.113.7

#### Scenario: Status ping only

- **GIVEN** a client that only requests the server status
- **WHEN** its connection closes
- **THEN** its disconnect record carries the bytes of the ping and of the status response and the same `client.address` as its handshake record

### Requirement: Byte counter carries only the direction

THE honeypot SHALL export the monotonic counter `lanius.bytes` with the single attribute `direction`, whose value is `in` or `out`. THE counter SHALL have no unit.

#### Scenario: Two directions

- **GIVEN** one session that received and sent bytes
- **WHEN** the counter is exported
- **THEN** it has one series with `direction` `in` and one with `direction` `out`
- **AND** no series has any other attribute

### Requirement: Open connections update the counter

WHILE a session is open, THE honeypot SHALL add the bytes counted since its previous update to `lanius.bytes` at least every 10 seconds. AT disconnect it SHALL add the remaining bytes before it writes the disconnect record. The counter SHALL increase over the lifetime of a session by exactly its `lanius.bytes_in` and `lanius.bytes_out`.

#### Scenario: One-hour connection

- **GIVEN** a client that stays connected for one hour and transfers bytes throughout
- **WHEN** the counter is read every 10 seconds during the hour
- **THEN** it increases in steps of at most 10 seconds of traffic
- **AND** at the end its increase equals the session totals of the disconnect record

#### Scenario: Flush at disconnect

- **GIVEN** a session that has counted bytes since its last update
- **WHEN** it disconnects
- **THEN** the counter increases by those bytes before the disconnect record is written
- **AND** a second close of the session adds nothing

### Requirement: Counting is passive

THE honeypot SHALL NOT change, delay or drop any byte because it is counted. A failure to export the counter SHALL NOT disconnect a client or stop the counting of its session.

#### Scenario: Collector unreachable

- **GIVEN** the telemetry collector does not accept connections
- **WHEN** a client logs in and sends bytes for ten minutes
- **THEN** the login and the replies succeed as before
- **AND** the session's totals still appear in its disconnect record

### Requirement: Traffic labels carry no identifying data

THE honeypot SHALL NOT place a source address, country, session identifier or network operator in any label of `lanius.bytes`. Byte totals and the client address SHALL appear only on the session's `disconnect` record, which is kept with the retention of session records.

#### Scenario: Two clients

- **GIVEN** two clients from different addresses transfer bytes at the same time
- **WHEN** the counter is exported
- **THEN** it has no more series than the two directions
