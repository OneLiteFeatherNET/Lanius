## ADDED Requirements

### Requirement: Ping sample is stable for five seconds

WHEN a client requests the server status, THE honeypot SHALL answer with a player sample of up to 12 names chosen from the online set at that instant, ordered by a hash of the seed, the fake player's UUID and the five-second bucket of the instant. THE sample SHALL be the same on every pod for the same instant, and SHALL change at most once per five-second bucket. THE honeypot SHALL NOT draw the sample from a stateful random generator.

#### Scenario: Two pings in one bucket

- **GIVEN** two status requests in the same five-second bucket, to the same or to different pods
- **WHEN** both answers are compared
- **THEN** the samples are equal

#### Scenario: Sample changes between buckets

- **GIVEN** two status requests whose instants fall into two different buckets, with the same online set
- **WHEN** the samples are compared
- **THEN** the samples differ in order, or in members when the set has changed

#### Scenario: Online count matches the set

- **GIVEN** 47 fake players online and 2 admitted real players on this pod
- **WHEN** a status request is answered
- **THEN** the online count is 49 and the sample has 12 names drawn from the 47 fake players
