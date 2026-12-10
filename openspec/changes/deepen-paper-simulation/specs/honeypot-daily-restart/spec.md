## ADDED Requirements

### Requirement: The daily restart is configured and can be disabled

THE honeypot SHALL read `LANIUS_RESTART_AT` as a local `HH:mm` time in the zone of `LANIUS_FAKE_ZONE`, with the default `04:00`. WHEN the value is empty, THE honeypot SHALL NOT run any restart step. WHEN the value is not a valid time, THE honeypot SHALL refuse to start and name the variable.

#### Scenario: Default

- **GIVEN** `LANIUS_RESTART_AT` is not set and the zone is `Europe/Berlin`
- **WHEN** the schedule is computed for 2026-12-10
- **THEN** the restart instant is 2026-12-10 04:00 in `Europe/Berlin`

#### Scenario: Disabled

- **GIVEN** `LANIUS_RESTART_AT` is empty
- **WHEN** a day passes
- **THEN** no countdown line, no kick, no downtime and no ramp occurs

#### Scenario: Invalid value

- **GIVEN** `LANIUS_RESTART_AT` is `4 am`
- **WHEN** the honeypot starts
- **THEN** it fails with a message that names `LANIUS_RESTART_AT`

### Requirement: The countdown is broadcast once per threshold

WHILE a restart is scheduled, THE honeypot SHALL broadcast a countdown line in chat at 15, 5 and 1 minutes before the restart, and at 10, 9, ..., 1 seconds before it. Each line SHALL be mixed German and English, and SHALL be sent at most once per process for each date and threshold.

#### Scenario: Thresholds

- **GIVEN** a restart at 04:00
- **WHEN** the clock passes 03:45, 03:55, 03:59 and 03:59:50
- **THEN** the lines for 15, 5, 1 minutes and 10 seconds are broadcast, once each

#### Scenario: No replay after a start

- **GIVEN** a process that starts at 03:58
- **WHEN** the clock reaches 04:00
- **THEN** only the lines of thresholds not yet passed since the start are sent, and no line is sent twice

### Requirement: Visitors are kicked with Paper's shutdown message

AT the restart instant, THE honeypot SHALL disconnect every connected real visitor with the message `Server closed`, once per visitor. The disconnect SHALL be recorded as any other disconnect.

#### Scenario: Visitor kicked

- **GIVEN** one visitor connected at 03:59:59
- **WHEN** the restart instant is reached
- **THEN** the visitor is disconnected with `Server closed` and one `disconnect` record exists

### Requirement: Downtime refuses answers but records every connection

WHILE the honeypot is in the downtime of the restart, THE honeypot SHALL NOT answer a status ping, a legacy ping or a login from a public source, and SHALL close the connection. THE downtime SHALL last 45 to 90 seconds, chosen from the seed and the date. THE honeypot SHALL record every such connection exactly as it records a normal one, and SHALL set `lanius.downtime` to `true` on its `handshake` or `login` event. No metric or label is added for the downtime.

#### Scenario: Ping during downtime

- **GIVEN** a public status ping at a second inside the downtime
- **WHEN** the ping is handled
- **THEN** no status is sent, the connection is closed, and the `handshake` event carries `lanius.downtime` `true`

#### Scenario: Connection still recorded

- **GIVEN** a public login attempt during the downtime
- **WHEN** the attempt is refused
- **THEN** the `login` event exists with `lanius.downtime` `true` and the counter `lanius.logins` is not incremented

#### Scenario: Downtime length

- **GIVEN** any date
- **WHEN** the downtime is computed from the seed
- **THEN** its length is between 45 and 90 seconds and equal on every pod with the same seed

### Requirement: Fake players return over ten minutes

AFTER the downtime, THE honeypot SHALL raise the online cap linearly from 0 to the curve over 600 seconds, so that the count at each second is at most `ceil(target * elapsed / 600 s)`. THE honeypot SHALL use the same rank rule as the population, so the set of fake players is equal on every pod at the same second.

#### Scenario: Ramp

- **GIVEN** a target of 40 and a downtime that ends at 04:01:00
- **WHEN** the count is read at 04:06:00
- **THEN** the count is 20

#### Scenario: Ramp complete

- **GIVEN** a target of 40 and a downtime that ends at 04:01:00
- **WHEN** the count is read at 04:11:00
- **THEN** the count equals the curve

### Requirement: Probes from internal sources are unaffected

WHILE the honeypot is in the downtime, THE honeypot SHALL answer status pings, legacy pings and logins from internal sources as before, so that the Kubernetes probes stay green.

#### Scenario: Internal probe during downtime

- **GIVEN** a status request from an internal address during the downtime
- **WHEN** the request is answered
- **THEN** the status is sent as in normal operation
