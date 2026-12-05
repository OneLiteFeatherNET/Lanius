## ADDED Requirements

### Requirement: Commands are reduced to a small allowlist

THE honeypot SHALL reduce each command to its name: the first word, in lower case, without the leading slash and without a namespace prefix. IF the name is on the command allowlist, THE honeypot SHALL count it under that name. OTHERWISE it SHALL count it as `other`.

#### Scenario: Namespaced command

- **GIVEN** a client sends `/Minecraft:OP steve`
- **WHEN** the command is counted
- **THEN** it is counted as `op`

#### Scenario: Unknown command name

- **GIVEN** a client sends `/xploit-kit run`
- **WHEN** the command is counted
- **THEN** it is counted as `other`

#### Scenario: Allowlisted alias

- **GIVEN** a client sends `/rl`
- **WHEN** the command is counted
- **THEN** it is counted as `rl`

### Requirement: Payload kinds are detected in every input the client controls

THE honeypot SHALL check usernames, chat messages, commands and server addresses for three payload kinds: `jndi` when the text contains `${` in any letter case, `url` when it contains `http://` or `https://`, and `oversized` when it is longer than 256 characters. Each kind SHALL be counted at most once per text.

#### Scenario: Lookup string in a username

- **GIVEN** a client tries to log in with a username containing `${jndi:ldap://`
- **WHEN** the username is checked, even though the login is refused for its format
- **THEN** one `jndi` payload is counted with source `username`

#### Scenario: One chat message with two kinds

- **GIVEN** a client sends a chat message longer than 256 characters that contains a URL
- **WHEN** the message is checked
- **THEN** one `url` payload and one `oversized` payload are counted with source `chat`

#### Scenario: Repeated pattern in one text

- **GIVEN** a chat message contains `${` three times
- **WHEN** the message is checked
- **THEN** exactly one `jndi` payload is counted for that message

### Requirement: The client brand is recorded in a public-safe form

WHEN a client announces its brand, THE honeypot SHALL record the raw value truncated to 64 characters in the event, and SHALL count it under a normalized brand: lower case, trimmed, limited to letters, digits, dots, underscores and hyphens, at most 32 characters. An empty or missing brand SHALL count as `none`, and any other value SHALL count as `other`.

#### Scenario: Known launcher brand

- **GIVEN** a client announces the brand `Fabric`
- **WHEN** the brand is counted
- **THEN** the normalized brand is `fabric`

#### Scenario: Brand with unusual characters

- **GIVEN** a client announces the brand `<script>alert(1)</script>`
- **WHEN** the brand is counted
- **THEN** the normalized brand is `other`
- **AND** the raw value remains only in the event record

#### Scenario: No brand announced

- **GIVEN** a client does not announce a brand
- **WHEN** the brand is counted
- **THEN** the normalized brand is `none`
