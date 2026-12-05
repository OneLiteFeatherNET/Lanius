## ADDED Requirements

### Requirement: Every handshake is classified and counted once

WHEN a client opens a connection to the honeypot, THE honeypot SHALL classify its handshake intent as `status`, `login`, `transfer` or `unknown`, and SHALL count the handshake exactly once for that connection.

#### Scenario: Server-list ping

- **GIVEN** the honeypot is running
- **WHEN** a client sends a handshake requesting the server status
- **THEN** the handshake is counted with intent `status`
- **AND** the client receives the status response

#### Scenario: Malformed handshake

- **GIVEN** the honeypot is running
- **WHEN** a client sends bytes that are not a valid handshake
- **THEN** the handshake is counted with intent `unknown`
- **AND** the connection is closed without the honeypot failing

### Requirement: The real source address is recorded

THE honeypot SHALL record the source address of each TCP connection as the client address of its events, as seen on the public interface. THE honeypot SHALL NOT rely on any proxy header to determine it.

#### Scenario: Scanner from the internet

- **GIVEN** a scanner on a public address connects to the honeypot address
- **WHEN** the handshake is recorded
- **THEN** the event carries the scanner's address as the client address

### Requirement: The address the client typed is recorded

WHEN a handshake arrives, THE honeypot SHALL record the host name and port the client typed in the handshake, truncated to 255 characters, as the server address of the event.

#### Scenario: Scanner connects by IP address

- **GIVEN** a scanner connects to the honeypot using the public IP address as host name
- **WHEN** the handshake is recorded
- **THEN** the event carries that IP address string as the server address and the port the client used

#### Scenario: Very long host name

- **GIVEN** a client sends a host name of 400 characters
- **WHEN** the handshake is recorded
- **THEN** the recorded server address has 255 characters

### Requirement: Unsupported protocol versions are recorded and still answered

WHEN a handshake announces a protocol version that the honeypot does not implement, THE honeypot SHALL count and record the handshake with that version as a decimal number, and SHALL still answer a status request or disconnect a login with the generic message that the client is outdated.

#### Scenario: Ping from a very new client version

- **GIVEN** a client announces a protocol version the honeypot does not implement
- **WHEN** the client requests the server status
- **THEN** the status response is sent
- **AND** the handshake is counted with that protocol version

#### Scenario: Login from an unsupported version

- **GIVEN** a client announces an unsupported protocol version
- **WHEN** the client tries to log in
- **THEN** the client is disconnected with the outdated-client message
- **AND** the attempt is recorded with intent `login` and that protocol version

### Requirement: Status responses look like a small public server

THE honeypot SHALL answer every status request with a fixed message of the day, a version name, a player count that never exceeds the configured player cap, and no information that reveals the honeypot.

#### Scenario: Ping while the honeypot is empty

- **GIVEN** no session is active
- **WHEN** a client requests the server status
- **THEN** the response shows a player count of zero or more and at most the configured cap
- **AND** the response contains no field that names the honeypot or its repository

### Requirement: Status requests and login attempts are counted separately

THE honeypot SHALL NOT count a status request as a login attempt, and SHALL NOT count a login attempt as a status request.

#### Scenario: Same client pings and then logs in

- **GIVEN** one client sends a status request on one connection and logs in on another
- **WHEN** both connections are counted
- **THEN** one handshake has intent `status` and one has intent `login`
