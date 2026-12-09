## ADDED Requirements

### Requirement: Lobby is generated in code from a seed

AT startup, THE honeypot SHALL build one shared spawn lobby in code, without any map file in the repository. THE lobby SHALL contain a stone and grass spawn platform of about 64 by 64 blocks, a few simple buildings and paths, signs with the server name and rules, and a fixed daytime. THE layout SHALL be deterministic for a given seed.

#### Scenario: Known block positions

- **GIVEN** a fixed seed
- **WHEN** the lobby is generated
- **THEN** the blocks at the spawn position and at the sign positions are the expected blocks

#### Scenario: Deterministic

- **GIVEN** the same seed generated twice
- **WHEN** the two lobbies are compared block by block
- **THEN** they are equal

#### Scenario: No map file

- **WHEN** the repository is inspected
- **THEN** it contains no Anvil or other world file for the lobby

### Requirement: Visitors spawn in the lobby in adventure mode

THE honeypot SHALL place every admitted visitor in the lobby at the spawn position in adventure mode. THE honeypot SHALL keep cancelling block break and block place for visitors.

#### Scenario: Spawn

- **GIVEN** a visitor who is admitted
- **WHEN** the visitor enters play
- **THEN** the visitor is in the lobby at the spawn position and in adventure mode

#### Scenario: Blocks stay unchanged

- **GIVEN** a visitor in the lobby
- **WHEN** the visitor breaks or places a block
- **THEN** the block change is cancelled

### Requirement: A subset of fake players is rendered in the lobby

THE honeypot SHALL render at most 25 of the online fake players as entities in the lobby. THE other online fake players SHALL appear only in the tab list, as players of another world.

#### Scenario: Subset limit

- **GIVEN** 90 online fake players
- **WHEN** the lobby is shown to a visitor
- **THEN** at most 25 fake players are entities in the lobby
- **AND** the remaining fake players are in the tab list only

### Requirement: Lobby fake players move and look around

THE honeypot SHALL make each lobby fake player walk between waypoints, stand idle, look at a nearby visitor, and sometimes jump or sneak. THE name of each lobby fake player SHALL match its tab-list entry.

#### Scenario: Look at a visitor

- **GIVEN** a lobby fake player within 8 blocks of a visitor
- **WHEN** the look-at step runs
- **THEN** the fake player's head faces that visitor

#### Scenario: Name matches tab list

- **GIVEN** a lobby fake player
- **WHEN** its name is compared with the tab-list entry of the same player
- **THEN** the names are equal

### Requirement: Sidebar, tab header and footer show the network

THE honeypot SHALL show every visitor a sidebar with the server name, the online count, a rank line, a coins line and a website line. THE honeypot SHALL show a tab-list header and footer with the server name, the online count and the maximum, and a believable ping or TPS line.

#### Scenario: Sidebar

- **GIVEN** a visitor in the lobby
- **WHEN** the sidebar is shown
- **THEN** it has the server name, the online count, a rank line, a coins line and a website line

#### Scenario: Tab header and footer

- **GIVEN** a visitor in the lobby
- **WHEN** the tab list is shown
- **THEN** the header and footer contain the server name and the online count of the tab list

### Requirement: Chat uses LuckPerms-style ranks

THE honeypot SHALL format fake player chat as `[Spieler] name » msg` for most players, and SHALL give some fake players the prefixes `[VIP]`, `[MVP]` or `[Mod]`. THE prefixes SHALL follow the format of the LuckPerms prefixes of a real network.

#### Scenario: Default rank

- **GIVEN** a fake player without a rank
- **WHEN** it chats
- **THEN** the line starts with `[Spieler] ` followed by its name and ` » `

#### Scenario: Ranked player

- **GIVEN** a fake player with rank `[VIP]`
- **WHEN** it chats
- **THEN** the line starts with `[VIP] `

### Requirement: Fake players chat at a believable rate

THE honeypot SHALL send fake player chat lines from a line pool that is mostly German with some English, such as "hat wer diamanten?", "lag?", "gg", "wer kommt mit farmen" and "anyone up for bedwars". THE rate SHALL be about one line per 20 to 40 seconds with 20 online fake players, and SHALL scale with the number of online fake players.

#### Scenario: Rate scales

- **GIVEN** 80 online fake players
- **WHEN** a minute of chat is counted
- **THEN** the number of lines is about four times the number at 20 online players

#### Scenario: Line pool

- **WHEN** a chat line is chosen
- **THEN** it is one of the lines of the pool

### Requirement: Server selector opens a fake menu

WHEN a visitor uses the compass item, THE honeypot SHALL open a menu with Survival, Bedwars, SkyBlock and Creative. WHEN the visitor clicks an entry, THE honeypot SHALL show the message "Server ist gerade voll" or "connecting…", and the visitor SHALL stay in the lobby. THE click SHALL create no record, because the existing event set has no inventory event.

#### Scenario: Click shows a message

- **GIVEN** a visitor who opens the selector
- **WHEN** the visitor clicks Bedwars
- **THEN** the visitor sees "Server ist gerade voll" or "connecting…"
- **AND** the visitor is still in the lobby

#### Scenario: No record for the click

- **WHEN** a selector click happens
- **THEN** no record is written for it

### Requirement: Mentions and whispers get a scripted reply

WHEN a visitor's chat contains the name of an online fake player, OR a visitor sends `/msg`, `/tell` or `/w` to an online fake player, THE honeypot SHALL send a reply from that fake player after a delay of 2 to 8 seconds. A whisper reply SHALL use the format the server shows for `/msg`.

#### Scenario: Mention

- **GIVEN** a visitor who writes "hey Example_12 wo ist spawn" in the lobby
- **WHEN** 2 to 8 seconds have passed
- **THEN** the fake player Example_12 has sent one reply in the lobby chat

#### Scenario: Whisper

- **GIVEN** a visitor who sends `/msg Example_12 hi`
- **WHEN** 2 to 8 seconds have passed
- **THEN** the visitor receives a whisper from Example_12 in the `/msg` format

#### Scenario: Delay is human-like

- **GIVEN** a trigger at time T
- **WHEN** the reply is scheduled
- **THEN** the reply is sent no earlier than T + 2 s and no later than T + 8 s

### Requirement: Reply pool is chosen by keyword patterns

THE honeypot SHALL choose a reply from a pool by simple patterns on the visitor's text: greeting, question, help, insult, or a generic reply otherwise. THE pool SHALL be fixed data.

#### Scenario: Question pattern

- **GIVEN** a visitor who writes a message with a question mark
- **WHEN** the reply is chosen
- **THEN** it comes from the question pool

#### Scenario: Generic

- **GIVEN** a visitor who writes text that matches no pattern
- **WHEN** the reply is chosen
- **THEN** it comes from the generic pool

### Requirement: Greetings after a visitor joins

WHEN a visitor joins the lobby, THE honeypot SHALL send a greeting from 0 to 2 online fake players, 3 to 10 seconds after the join, such as "hi <name>" or "wb".

#### Scenario: Greeting

- **GIVEN** a visitor who joins
- **WHEN** 3 to 10 seconds have passed
- **THEN** at most 2 fake players have greeted the visitor

### Requirement: Rate limits stop flooding

THE honeypot SHALL send at most one scripted reply per visitor per 20 seconds, and at most 6 per visitor per 10 minutes. Triggers beyond the limit SHALL get no reply. A visitor who spams SHALL NOT cause more replies than the limit.

#### Scenario: Spam

- **GIVEN** a visitor who writes 50 mentions of fake player names within 10 seconds
- **WHEN** the replies have been sent
- **THEN** the visitor has received at most one reply in those 10 seconds

#### Scenario: Ten-minute cap

- **GIVEN** a visitor who keeps mentioning fake players for 10 minutes
- **WHEN** the replies are counted
- **THEN** at most 6 replies were sent in that window

### Requirement: Scheduling uses injected time

THE honeypot SHALL schedule greetings, replies, chat lines and population steps through the server scheduler, and SHALL read time only from the injected clock.

#### Scenario: Ticks drive replies

- **GIVEN** a test with an injected clock and a scheduler driven by ticks
- **WHEN** the clock advances by 8 seconds and the ticks run
- **THEN** the scheduled reply has been sent
