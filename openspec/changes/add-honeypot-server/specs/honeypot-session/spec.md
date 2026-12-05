## ADDED Requirements

### Requirement: Any offline-mode client can enter without authentication

WHEN a client presents a username in offline mode, THE honeypot SHALL admit the client without contacting any authentication service, provided the username passes the length and character checks and the player cap has room.

#### Scenario: Cracked client joins

- **GIVEN** a cracked client with a valid username and free places
- **WHEN** the client logs in
- **THEN** the client is admitted to the void world
- **AND** the login is counted with the client's country

#### Scenario: Username outside the allowed format

- **GIVEN** a client sends a username longer than 16 characters
- **WHEN** the client logs in
- **THEN** the client is disconnected with the invalid-username message
- **AND** the attempt is recorded with its username so that payload detection still applies

### Requirement: The void world never keeps a change

THE honeypot SHALL place every admitted client in an empty void world. No block, entity or other world change made by any client SHALL persist, and no client SHALL see another client's changes.

#### Scenario: Client breaks a block

- **GIVEN** a client is in the void world
- **WHEN** the client attempts to break or place a block
- **THEN** the world does not change for that client or for any other client

#### Scenario: Honeypot restarts

- **GIVEN** clients have sent changes before a restart
- **WHEN** the honeypot starts again
- **THEN** the world is empty

### Requirement: Only six commands get a fake reply

WHEN a client sends `/pl`, `/plugins`, `/op`, `/login`, `/register` or `/help`, THE honeypot SHALL answer with a fixed text. WHEN a client sends any other command, THE honeypot SHALL answer with the standard unknown-command message.

#### Scenario: Plugin list request

- **GIVEN** a client is in the void world
- **WHEN** the client sends `/plugins`
- **THEN** the client receives the fixed plugin list reply

#### Scenario: Unlisted command

- **GIVEN** a client is in the void world
- **WHEN** the client sends `/gamemode creative`
- **THEN** the client receives the standard unknown-command message
- **AND** the command is recorded

### Requirement: Login and register attempts store no password

WHEN a client sends `/login` or `/register`, THE honeypot SHALL reply with the fixed success text for that command, SHALL record that the command was used, and SHALL NOT store, compare, hash or log any part of the password text.

#### Scenario: Login with a password

- **GIVEN** a client is in the void world
- **WHEN** the client sends `/login` followed by a password
- **THEN** the client receives the fixed reply for `/login`
- **AND** no record, metric or log line contains the password text

### Requirement: Chat is recorded and not relayed

THE honeypot SHALL record every chat message and SHALL NOT deliver a client's chat message to any other client.

#### Scenario: Two bots chat

- **GIVEN** two clients are in the void world
- **WHEN** the first client sends a chat message
- **THEN** the message is recorded
- **AND** the second client does not receive it

### Requirement: Idle sessions end

WHILE a client sends no input for the configured idle time, THE honeypot SHALL keep the session open. WHEN the idle time has passed, THE honeypot SHALL disconnect the client and record a disconnect event.

#### Scenario: Silent login bot

- **GIVEN** a client logs in and then sends nothing
- **WHEN** the configured idle time has passed
- **THEN** the client is disconnected
- **AND** a disconnect event is recorded

### Requirement: The player cap protects the host

WHILE the number of active sessions equals the configured player cap, THE honeypot SHALL refuse further logins with a server-full message and SHALL still answer status requests.

#### Scenario: Login when full

- **GIVEN** the number of active sessions equals the player cap
- **WHEN** another client tries to log in
- **THEN** the client is refused with the server-full message
- **AND** a status request from another client still receives a response
