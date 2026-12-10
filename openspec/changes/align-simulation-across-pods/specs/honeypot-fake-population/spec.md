## ADDED Requirements

### Requirement: Online set is a pure function of seed, instant and zone

THE honeypot SHALL decide which fake players are online at an instant only from the seed, the zone, the injected clock instant and the configured bounds. Two honeypot processes with the same configuration SHALL hold the same online set at the same instant, whatever their start time, uptime or number of steps taken.

#### Scenario: Two pods started at different times

- **GIVEN** two processes with the same seed, zone and bounds, one started at 03:00 and one at 15:00 of the same day
- **WHEN** both evaluate the online set at 16:20:05
- **THEN** the two sets are equal, in members and in order

#### Scenario: Mid-day start

- **GIVEN** a process that starts at 16:20 and a process that has run since 00:00
- **WHEN** both are asked for the online set at 16:20:05
- **THEN** the sets are equal and no prefill step is needed

#### Scenario: Count follows the curve

- **GIVEN** the bounds 20 and 100 and any instant
- **WHEN** the online set is evaluated
- **THEN** its size equals `PopulationCurve.target` at that instant

### Requirement: Sessions are staggered and mostly long

THE honeypot SHALL hold each online fake player on a seat for at least one block of 40 to 160 minutes, with block boundaries staggered between seats, unless the falling target empties the seat or a rising target fills it in the middle of a block. THE honeypot SHALL have at most 15 % of sessions shorter than ten minutes over one simulated day. THE honeypot SHALL never show one fake player twice.

#### Scenario: Staggered changes

- **GIVEN** a population of 100 online fake players over one hour
- **WHEN** the joins and leaves of that hour are counted
- **THEN** no more than one change of the set falls on the same second in the common case, and the changes are spread over the hour

#### Scenario: Most sessions are long

- **GIVEN** one simulated day with the default curve
- **WHEN** the sessions are measured from join to leave
- **THEN** the share of sessions shorter than ten minutes is below 15 %

### Requirement: Population steps follow the pure set

WHILE the honeypot simulates the population, THE honeypot SHALL derive the joins and leaves of each tick from the difference between the online set at the previous and the current instant, and SHALL NOT use a cooldown counter, a boot-relative step counter or a stateful random generator to decide a change. THE honeypot SHALL announce the leaves before the joins of a tick.

#### Scenario: Growing towards the target

- **GIVEN** the target rises from 20 to 40 over 60 minutes
- **WHEN** the online count is sampled every second
- **THEN** the count follows the curve and changes by the difference of the set between two ticks

#### Scenario: Restart of the process changes no set

- **GIVEN** a process that starts at 15:00 with a population of 60
- **WHEN** its first tick runs
- **THEN** it announces no join or leave for the initial set

### Requirement: Lobby time follows the wall clock

THE honeypot SHALL set the lobby's time of day from the injected clock alone on each tick, at the current rate of 0.25 relative to vanilla, and SHALL keep the vanilla clock rate at zero.

#### Scenario: Lobby time from the wall clock

- **GIVEN** two processes that started at different instants
- **WHEN** both write the lobby time at the same instant
- **THEN** the written time is equal and does not depend on when either process started
