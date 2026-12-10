## ADDED Requirements

### Requirement: Legacy pings are answered at the accepted socket

WHEN a client sends a legacy server list ping in one of the three forms `0xFE` (beta), `0xFE 0x01` (1.4 to 1.5) or `0xFE 0x01 0xFA` with `MC|PingHost` (1.6), THE honeypot SHALL answer in Paper's legacy format with the same MOTD, online count, maximum and `Paper <version>` as the modern status at that instant.

#### Scenario: Legacy answer#### Scenario: Legacy answer

- **GIVEN** a client that sends the 1.6 form of the legacy ping
- **WHEN** the honeypot answers
- **THEN** the answer carries the MOTD, the online count, the maximum and a `Paper` version string

#### Scenario: Counts agree

- **GIVEN** the modern status and the legacy ping at one instant on the same pod
- **WHEN** both are compared
- **THEN** the online count and the maximum are equal

### Requirement: Legacy answers are written before Minestom decodes

THE honeypot SHALL inspect the first read of an accepted connection and, when it is a legacy request, SHALL write the answer at the socket and return end of stream to Minestom. WHILE a downtime of the daily restart is active, THE honeypot SHALL write nothing for a legacy request from a public source. THE honeypot SHALL pass every other first read to Minestom unchanged.

#### Scenario: Legacy request answered at the socket

- **GIVEN** a connection whose first read is the 1.4 form of the legacy ping
- **WHEN** the first read is inspected
- **THEN** the answer is written at the socket and Minestom sees end of stream

#### Scenario: Recognition of a modern handshake

- **GIVEN** a modern handshake whose first byte is `0xFE` and whose second byte is `0x01` followed by `0x00`
- **WHEN** the first read is inspected
- **THEN** the bytes are passed to Minestom unchanged and no legacy answer is written

#### Scenario: Legacy ping recorded

- **WHEN** a legacy ping of the 1.4 form is answered
- **THEN** one `handshake` event exists with intent `legacy`, `lanius.ping_kind` `legacy_1_4`, and the source address
