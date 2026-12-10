## ADDED Requirements

### Requirement: Plugin channels are registered like Paper

AFTER a visitor's login, THE honeypot SHALL send the plugin message `minecraft:register` listing exactly the plugin channels that a simulated plugin publicly uses, and no other channel. The list SHALL contain `worldedit:cui` for WorldEdit and nothing for a simulated plugin without public evidence. Each channel SHALL be listed in design.md with its plugin and source.

#### Scenario: Registration after login

- **GIVEN** a visitor who has logged in to the lobby
- **WHEN** the visitor is spawned
- **THEN** a `minecraft:register` message is sent after the `minecraft:brand` message and lists `worldedit:cui`

#### Scenario: No invented channel

- **GIVEN** the list of registered channels
- **WHEN** it is compared with design.md
- **THEN** every listed channel has a row with a plugin and a source

### Requirement: Client plugin messages are ignored

WHEN a client sends a plugin message on a channel other than `minecraft:brand`, THE honeypot SHALL NOT record it, SHALL NOT evaluate its payload and SHALL NOT answer it. The brand record stays as it is.

#### Scenario: Unknown channel

- **GIVEN** a client that sends a plugin message on `worldedit:cui`
- **WHEN** the message arrives
- **THEN** no record, no metric and no reply is produced for it

#### Scenario: Brand still recorded

- **GIVEN** a client that sends `minecraft:brand`
- **WHEN** the message arrives
- **THEN** the `client_brand` record is written as before
