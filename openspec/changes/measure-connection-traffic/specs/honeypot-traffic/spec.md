## ADDED Requirements

### Requirement: Every accepted socket counts its bytes from accept on

WHEN a socket accepted by the honeypot reads or writes bytes, THE honeypot SHALL add the number of bytes read to that connection's inbound total and the number of bytes written to its outbound total, from the moment the socket is accepted. THE honeypot SHALL count these bytes also for connections that end before the handshake, during the handshake or login, and for bytes that do not parse as packets.

#### Scenario: Connection that sends nothing parseable

- **GIVEN** a scanner that sends 4096 bytes that are not a valid Minecraft packet and then closes the socket
- **WHEN** the connection ends
- **THEN** its inbound total includes those 4096 bytes
- **AND** a `disconnect` record exists for its session

#### Scenario: Connection kicked during login

- **GIVEN** a client that sends a login start and is disconnected by the honeypot before it is admitted
- **WHEN** the connection ends
- **THEN** its inbound total includes the bytes of the handshake and the login start
- **AND** its outbound total includes the bytes of the disconnect message

### Requirement: Disconnect record carries the byte totals and the client address

FOR the single `disconnect` record of each session, THE honeypot SHALL carry `lanius.bytes_in` and `lanius.bytes_out` as long integers equal to the session's inbound and outbound totals at close, and `client.address` equal to the source address of the connection. The `client.address` SHALL equal the one on the session's handshake record when there is one.

#### Scenario: Client leaves after a login

- **GIVEN** a client whose handshake record carries `client.address` 203.0.113.7
- **WHEN** the client leaves after the session has counted 5210 inbound and 88431 outbound bytes
- **THEN** the disconnect record carries `lanius.bytes_in` 5210, `lanius.bytes_out` 88431 and `client.address` 203.0.113.7

#### Scenario: Status ping only

- **GIVEN** a client that only requests the server status
- **WHEN** its connection closes
- **THEN** its disconnect record carries the bytes of the ping and of the status response
- **AND** its `client.address` equals the one on its handshake record

### Requirement: Byte counter carries only the direction

THE honeypot SHALL export the monotonic counter `lanius.bytes` with the single attribute `direction`, whose value is `in` or `out`. THE counter SHALL have no unit.

#### Scenario: Two directions

- **GIVEN** one session that received and sent bytes
- **WHEN** the counter is exported
- **THEN** it has one series with `direction` `in` and one with `direction` `out`
- **AND** no series has any other attribute

### Requirement: Open connections update the counter

WHILE a session is open, THE honeypot SHALL add the bytes counted since its previous update to `lanius.bytes` at least every 10 seconds. AT close it SHALL add the remaining bytes before it writes the disconnect record. Over the lifetime of a session the counter SHALL increase by exactly its `lanius.bytes_in` and `lanius.bytes_out`.

#### Scenario: One-hour connection

- **GIVEN** a client that stays connected for one hour and transfers bytes throughout
- **WHEN** the counter is read every 10 seconds during the hour
- **THEN** it increases in steps of at most 10 seconds of traffic
- **AND** at the end its increase equals the session totals of the disconnect record

#### Scenario: Flush at close

- **GIVEN** a session that has counted bytes since its last update
- **WHEN** its connection closes
- **THEN** the counter increases by those bytes before the disconnect record is written
- **AND** no second disconnect record is written for the session

### Requirement: Startup refuses to run without counting

AT startup, AFTER the port is bound and before the honeypot admits clients, THE honeypot SHALL run a self-check: it SHALL open a loopback connection, send a status request and count the bytes that the injected socket layer reports for that connection. IF the self-check counts no inbound or no outbound bytes, THEN THE honeypot SHALL log an error naming the byte counting and SHALL exit with a non-zero status.

#### Scenario: Minestom no longer uses the injected socket layer

- **GIVEN** a Minestom version whose accept path does not open its server socket through the injected provider
- **WHEN** the honeypot starts
- **THEN** the self-check counts zero bytes
- **AND** the honeypot exits with a non-zero status and an error that names the byte counting

#### Scenario: Normal start

- **GIVEN** the injected provider is active
- **WHEN** the honeypot starts
- **THEN** the self-check counts bytes in both directions
- **AND** the self-check connection is excluded from the counter and from all records

### Requirement: Counting is passive

THE honeypot SHALL NOT change, delay or drop any byte because it is counted. A failure to export the counter SHALL NOT disconnect a client or stop the counting of its session.

#### Scenario: Collector unreachable

- **GIVEN** the telemetry collector does not accept connections
- **WHEN** a client logs in and sends bytes for ten minutes
- **THEN** the login and the replies succeed as before
- **AND** the session's totals still appear in its disconnect record

### Requirement: Traffic labels carry no identifying data

THE honeypot SHALL NOT place a source address, country, session identifier or network operator in any label of `lanius.bytes`. The byte totals and the client address SHALL appear only on the session's `disconnect` record, which is kept with the retention of session records.

#### Scenario: Two clients

- **GIVEN** two clients from different addresses transfer bytes at the same time
- **WHEN** the counter is exported
- **THEN** it has no more series than the two directions
