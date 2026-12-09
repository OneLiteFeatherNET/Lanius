## ADDED Requirements

### Requirement: Target population is a pure function of time, zone and seed

THE honeypot SHALL compute the target number of fake players as a pure function of an instant, a time zone and a seed. THE time zone SHALL be configured by `LANIUS_FAKE_ZONE`, default Europe/Berlin. THE target SHALL lie between `LANIUS_FAKE_MIN` (default 20) and `LANIUS_FAKE_MAX` (default 100).

#### Scenario: Night minimum

- **GIVEN** the zone Europe/Berlin and a fixed seed
- **WHEN** the target is computed for 05:30 local time on a Tuesday
- **THEN** the target is 20 or within a few players of it

#### Scenario: Evening maximum

- **GIVEN** the zone Europe/Berlin and a fixed seed
- **WHEN** the target is computed for 20:30 local time on a Wednesday
- **THEN** the target is 100 or within a few players of it

#### Scenario: Weekend uplift

- **GIVEN** the same seed and the same local time of day
- **WHEN** the targets for a Wednesday and for the following Saturday are compared
- **THEN** the Saturday target is at most 15 % above the Wednesday target and never above the maximum

#### Scenario: Same inputs, same target

- **GIVEN** an instant, a zone and a seed
- **WHEN** the target is computed twice, in any order
- **THEN** both results are equal

### Requirement: Population follows the day and the weekend

THE target SHALL be lowest, at about the minimum, between 04:00 and 07:00 local time, and highest, at about the maximum, between 19:00 and 22:00 local time. ON Friday evening through Sunday THE target SHALL be up to 15 % higher than on weekdays at the same local time.

#### Scenario: Day curve

- **GIVEN** the zone Europe/Berlin and a fixed seed
- **WHEN** the target at 05:30 and at 20:30 local time is computed on a Tuesday
- **THEN** the 05:30 target is at the minimum, within a few players
- **AND** the 20:30 target is at the maximum, within a few players

#### Scenario: Weekend uplift

- **GIVEN** the same seed and the same local time of day
- **WHEN** the targets for a Wednesday and for the following Saturday are compared
- **THEN** the Saturday target is at most 15 % above the Wednesday target and never above the maximum

### Requirement: Noise is seeded and bounded

THE honeypot SHALL add noise to the target that is derived from the seed and the 15-minute slot of the instant, and SHALL clamp the result to the configured minimum and maximum. THE honeypot SHALL NOT use a random generator with hidden state for the target.

#### Scenario: Bounds hold

- **GIVEN** any seed and any instant over one week
- **WHEN** every target is computed
- **THEN** every target lies between `LANIUS_FAKE_MIN` and `LANIUS_FAKE_MAX`

### Requirement: Population changes gradually

WHILE the honeypot simulates the population, THE honeypot SHALL change the online fake players by at most one join or one leave per step, and SHALL run a step at most every few seconds. THE honeypot SHALL NOT change the online count by more than one in a single step.

#### Scenario: Growing towards the target

- **GIVEN** 20 online fake players and a target of 40
- **WHEN** 60 seconds of steps have run
- **THEN** the online count has grown by at most 12 and never jumped by more than one per step

#### Scenario: Leaves prefer ended sessions

- **GIVEN** a population above its target and fake players whose simulated session lengths have ended
- **WHEN** a leave is chosen
- **THEN** one of the players whose session length has ended leaves

### Requirement: Identities come from a seeded pool

THE honeypot SHALL generate fake usernames from word parts and digits, each 3 to 16 characters long and matching `[A-Za-z0-9_]{3,16}`. THE honeypot SHALL give each fake player the offline-mode UUID `UUID.nameUUIDFromBytes("OfflinePlayer:" + name)`. THE pool SHALL be a function of the seed, so the same seed yields the same names on every start. THE same names SHALL recur on later days, and session lengths SHALL vary.

#### Scenario: Valid names

- **GIVEN** a seed
- **WHEN** the first 1000 names of the pool are generated
- **THEN** every name matches `[A-Za-z0-9_]{3,16}`

#### Scenario: Regulars on a later day

- **GIVEN** the same seed on two different days
- **WHEN** the names online at 21:00 are compared
- **THEN** at least one name appears on both days

#### Scenario: Offline UUID

- **GIVEN** a fake player named `Example_12`
- **WHEN** its UUID is computed
- **THEN** it equals `UUID.nameUUIDFromBytes("OfflinePlayer:Example_12")`

### Requirement: Skins are Minecraft's default skins only

THE honeypot SHALL show every fake player with Minecraft's built-in default skin. THE honeypot SHALL NOT use any texture, skin or profile of a real account, and SHALL NOT query any external profile service for a fake player.

#### Scenario: No external profile lookup

- **GIVEN** the population is running
- **WHEN** fake players are shown to a visitor
- **THEN** no request leaves the server for a profile or texture

### Requirement: Fake players look the same to every visitor

THE honeypot SHALL show the same online fake players to every visitor: in the tab list, in the join and leave messages, in the ping sample and in `/list`. THE honeypot SHALL show the same names and count everywhere.

#### Scenario: Join message

- **GIVEN** a fake player joins the population while a visitor is online
- **WHEN** the step runs
- **THEN** the visitor sees the chat message `<name> joined the game`, and the name appears in the tab list

#### Scenario: Leave message

- **GIVEN** a fake player leaves while a visitor is online
- **WHEN** the step runs
- **THEN** the visitor sees the chat message `<name> left the game`, and the name leaves the tab list

### Requirement: Living population details

THE honeypot SHALL vary each fake player's tab-list latency over time, SHALL mark some fake players as AFK for part of their session, SHALL colour the name of some fake players by rank, SHALL follow a day cycle for the lobby's sleeping state and weather, and MAY send occasional server broadcasts such as vote reminders and restart notices.

#### Scenario: Latency drifts

- **GIVEN** a fake player with a tab latency value
- **WHEN** several update steps have run
- **THEN** the latency has changed and stays within a believable range for that player

#### Scenario: No inventory interaction

- **GIVEN** any fake player
- **WHEN** a visitor interacts with it
- **THEN** no inventory, trade or item is offered

### Requirement: Fake players produce no telemetry

THE honeypot SHALL NOT create a session, a `handshake`, `login`, `chat`, `command`, `payload`, `client_brand` or `disconnect` record, a `query` record, a metric or any byte count for a fake player. Fake players SHALL NOT count against `LANIUS_MAX_PLAYERS`.

#### Scenario: Population running without visitors

- **GIVEN** the honeypot runs with 100 fake players and no visitor connected
- **WHEN** the population has stepped and chatted for several minutes
- **THEN** no session, record or metric is created for any fake player

#### Scenario: Admission cap unchanged

- **GIVEN** `LANIUS_MAX_PLAYERS` is 2 and 60 fake players are online
- **WHEN** a third real visitor logs in
- **THEN** the visitor is admitted as before, since fake players take no slot

### Requirement: Visitor data handling is unchanged

THE honeypot SHALL keep recording visitor chat and commands as the `chat` and `command` records of `add-honeypot-server` do, and SHALL NOT record fake player chat lines or scripted replies as visitor events. THE honeypot SHALL NOT store or log any password: the text of `/login` and `/register` SHALL be recorded as the command name only.

#### Scenario: Visitor chat recorded

- **GIVEN** a visitor who sends "hallo zusammen" in the lobby
- **WHEN** the chat is processed
- **THEN** one `chat` record with that text is written, as before

#### Scenario: Fake chat not recorded

- **GIVEN** a fake player who sends "gg" in the lobby
- **WHEN** the line is shown to visitors
- **THEN** no `chat` record is written for it

#### Scenario: Password never stored

- **GIVEN** a visitor who types `/login hunter2`
- **WHEN** the command is recorded
- **THEN** the record contains the command name `login` and no text that includes `hunter2`

### Requirement: Visitor text is never executed or sent out

THE honeypot SHALL NOT execute, evaluate, interpret or send any visitor text to an external service. Scripted replies SHALL be selected by fixed patterns, and SHALL include no visitor text except the visitor's own username. No language model or third-party API SHALL be used for replies.

#### Scenario: Visitor text is not echoed

- **GIVEN** a visitor who sends a chat message containing a formatting code and a command-like string
- **WHEN** a fake player replies to a mention of its name
- **THEN** the reply contains none of the visitor's text except the visitor's username

#### Scenario: No outbound request

- **GIVEN** any visitor text
- **WHEN** a reply is produced
- **THEN** no network request is made by the honeypot for it

### Requirement: A simulated staff team is part of the population

THE honeypot SHALL seed a fixed staff team of 1 Owner, 2 Admins, 4 Mods and 3 Supporters with LuckPerms-style prefixes, listed first in `/list` and the tab list. WHILE the population runs between 10:00 and 24:00 local time, THE honeypot SHALL keep a Mod or Admin online. THE honeypot SHALL have staff post notices and moderation actions about fake players, and SHALL answer spam or OP requests with scripted replies under the reply rate limit.

#### Scenario: Fixed team composition

- **GIVEN** a seed
- **WHEN** the staff team is generated on two starts
- **THEN** both teams have 1 Owner, 2 Admins, 4 Mods and 3 Supporters, with the same names and prefixes

#### Scenario: Staff present in the evening

- **GIVEN** the zone Europe/Berlin and a fixed seed
- **WHEN** the presence is computed for every 15-minute slot from 10:00 to 24:00 on a Tuesday
- **THEN** at least one Mod or Admin is online in every slot

#### Scenario: Owner sometimes online

- **GIVEN** the same seed
- **WHEN** the Owner's presence is computed for every evening of one week
- **THEN** the Owner is online on some evenings, not on every evening, and never before 18:00 local time

#### Scenario: Staff first in lists

- **GIVEN** a visitor, and online fake players that include staff
- **WHEN** the visitor sends `/list` or opens the tab list
- **THEN** the staff entries come first

#### Scenario: Moderation action on a fake player

- **GIVEN** an online Mod and an online fake player
- **WHEN** a moderation action is due
- **THEN** the visitor sees a mute or kick message about that fake player
- **AND** no moderation action targets the visitor

#### Scenario: Warning for spam

- **GIVEN** a visitor who sends a spam line
- **WHEN** a staff member reacts
- **THEN** the visitor gets a scripted warning from a staff name, subject to the reply rate limit

#### Scenario: Refusal of an OP request

- **GIVEN** a visitor who writes "give me op"
- **WHEN** a staff member reacts
- **THEN** the visitor gets a scripted refusal
- **AND** the visitor's permissions do not change
