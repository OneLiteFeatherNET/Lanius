## ADDED Requirements

### Requirement: Every login attempt is recorded before it is refused

WHEN a connection with intent `login` or `transfer` sends a LoginStart packet, THE honeypot SHALL record exactly one `login` event for that connection before it kicks or disconnects the client, whatever the username and the protocol version are. The first LoginStart of a connection is the attempt; later LoginStart packets on the same connection SHALL NOT produce further `login` events.

#### Scenario: Client with an unsupported protocol version

- **GIVEN** a client announces a login-intent handshake with a protocol version the honeypot does not implement
- **WHEN** the client sends a LoginStart packet
- **THEN** one `login` event is recorded with the username and, where the protocol carries one, the UUID
- **AND** only after that record the client is kicked with the outdated-client message

#### Scenario: Client with an empty username

- **GIVEN** a client sends a LoginStart packet with an empty name on the supported protocol version
- **WHEN** the packet is handled
- **THEN** one `login` event is recorded with `lanius.username` set to the empty string
- **AND** the client is kicked with the invalid-username message

#### Scenario: Admitted login

- **GIVEN** a client with a valid username and a free place logs in on the supported protocol version
- **WHEN** the client is admitted
- **THEN** one `login` event exists for the connection, written when LoginStart arrived
- **AND** the login counter increases once

### Requirement: The username is recorded as the client sent it

THE honeypot SHALL record `lanius.username` on every `login` event as the name the client sent, without normalisation, truncated to 64 characters. An empty name SHALL be recorded as the empty string, not omitted.

#### Scenario: Name within the limit

- **GIVEN** a client sends the name `Steve`
- **WHEN** the `login` event is recorded
- **THEN** `lanius.username` is `Steve`

#### Scenario: Name longer than the limit

- **GIVEN** a client sends a name of 100 characters
- **WHEN** the `login` event is recorded
- **THEN** `lanius.username` has 64 characters

### Requirement: Login attempts of unsupported protocol versions are read from their LoginStart packet

WHEN a login-intent or transfer-intent handshake announces a protocol version that the honeypot does not implement, THE honeypot SHALL NOT disconnect the client during the handshake. It SHALL read the next packet of the connection from its raw bytes. IF that packet is a LoginStart packet, THE honeypot SHALL parse the name and any UUID according to the layout of the announced protocol version and record them before the client is kicked.

#### Scenario: Name only, older protocol

- **GIVEN** a client announces protocol version 47 and sends a LoginStart packet with the name `Steve` and no UUID
- **WHEN** the packet is read
- **THEN** the `login` event carries `lanius.username` `Steve`
- **AND** the event has no `lanius.client_uuid` attribute

#### Scenario: Name and UUID, protocol 1.19.3 or later

- **GIVEN** a client announces a protocol version of 761 or later that the honeypot does not implement, and sends a LoginStart packet with a name and a 16-byte UUID
- **WHEN** the packet is read
- **THEN** the `login` event carries the name and the UUID as a canonical lower-case string

#### Scenario: Protocol 1.19 to 1.19.2

- **GIVEN** a client announces protocol version 759 or 760 and sends a LoginStart packet with a name followed by signature data
- **WHEN** the packet is read
- **THEN** the `login` event carries the name
- **AND** the event has no `lanius.client_uuid` attribute

#### Scenario: First packet is not LoginStart

- **GIVEN** a client announces an unsupported protocol version and sends a packet that is not LoginStart as its first packet
- **WHEN** the packet is read
- **THEN** no `login` event is recorded for the connection
- **AND** the client is kicked with the outdated-client message

#### Scenario: Client sends nothing after the handshake

- **GIVEN** a client announces a login-intent handshake and sends no further packet
- **WHEN** the idle timeout passes
- **THEN** no `login` event is recorded for the connection
- **AND** the session ends with one `disconnect` record

### Requirement: The client UUID is recorded when the protocol carries one

WHERE a LoginStart packet carries a UUID that the honeypot reads, THE honeypot SHALL record it as `lanius.client_uuid` in lower-case canonical form. WHERE no UUID is read, or parsing failed, THE honeypot SHALL omit the attribute.

#### Scenario: UUID present

- **GIVEN** a LoginStart packet carries the 16-byte UUID `0123456789abcdef0123456789abcdef`
- **WHEN** the `login` event is recorded
- **THEN** `lanius.client_uuid` is `01234567-89ab-cdef-0123-456789abcdef`

#### Scenario: UUID truncated

- **GIVEN** a LoginStart packet for protocol 761 or later ends after 10 bytes of the UUID
- **WHEN** the `login` event is recorded
- **THEN** the event has no `lanius.client_uuid` attribute
- **AND** the client is disconnected

### Requirement: The UUID kind distinguishes the offline derivation of the name

WHERE `lanius.client_uuid` is recorded, THE honeypot SHALL set `lanius.client_uuid_kind` to `offline` when the UUID equals the offline-mode UUID derived from the full name, namely `UUID.nameUUIDFromBytes("OfflinePlayer:" + name)` with UTF-8 encoding, and to `other` otherwise. WHERE no UUID is recorded, THE honeypot SHALL omit `lanius.client_uuid_kind`.

#### Scenario: Cracked client

- **GIVEN** a client sends the name `Steve` and the offline-mode UUID derived from `Steve`
- **WHEN** the `login` event is recorded
- **THEN** `lanius.client_uuid_kind` is `offline`

#### Scenario: Client with a different UUID

- **GIVEN** a client sends the name `Steve` and a UUID that is not the offline-mode UUID of `Steve`
- **WHEN** the `login` event is recorded
- **THEN** `lanius.client_uuid_kind` is `other`

#### Scenario: No UUID

- **GIVEN** a client sends a LoginStart packet without a UUID
- **WHEN** the `login` event is recorded
- **THEN** the event has no `lanius.client_uuid_kind` attribute

### Requirement: Malformed LoginStart packets never stop the honeypot

IF a LoginStart packet of an unsupported protocol version is truncated, has a VarInt longer than five bytes, declares a name longer than 256 bytes, is longer than 1024 bytes, or contains invalid UTF-8 in the name, THE honeypot SHALL record the `login` event with the fields it could parse completely, with an empty name when the name was not complete, and SHALL disconnect the client without the outdated-client message. THE honeypot SHALL keep serving every other connection.

#### Scenario: Name length beyond the limit

- **GIVEN** a client announces an unsupported protocol version and declares a name of 2000 bytes
- **WHEN** the packet is read
- **THEN** the `login` event is recorded with an empty `lanius.username`
- **AND** the client is disconnected
- **AND** a status request from another client still receives a response

#### Scenario: Invalid UTF-8 in the name

- **GIVEN** a client sends a name containing bytes that are not valid UTF-8
- **WHEN** the `login` event is recorded
- **THEN** `lanius.username` contains replacement characters for the invalid bytes and the event is recorded

### Requirement: Login identities are not metric labels and are stored only in log records

THE honeypot SHALL NOT place `lanius.username`, `lanius.client_uuid` or `lanius.client_uuid_kind` in any metric attribute. THE honeypot SHALL keep these values only in `login` log records exported to the OTLP receiver. THE honeypot SHALL NOT store them in any file, database or cache, and SHALL NOT store, log or export any password text, which LoginStart does not carry.

#### Scenario: Refused attempts do not change the login counter

- **GIVEN** a client is refused with the outdated-client message after its LoginStart was recorded
- **WHEN** the metrics are exported
- **THEN** the login counter has not increased for that attempt
- **AND** no metric point has a `lanius.username`, `lanius.client_uuid` or `lanius.client_uuid_kind` attribute
