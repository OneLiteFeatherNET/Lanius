## ADDED Requirements

### Requirement: Legacy pings are recorded as handshakes

WHEN a legacy ping is answered, THE honeypot SHALL record one `handshake` event with the intent `legacy` and the attribute `lanius.ping_kind` set to `beta`, `legacy_1_4` or `legacy_1_6`, and SHALL increment `lanius.handshakes` with the attributes `intent` `legacy`, `protocol_version` `legacy` and the country. The event SHALL carry the source address and no protocol version.

#### Scenario: Counter

- **GIVEN** one legacy ping of the beta form from a public source with a known country
- **WHEN** the counter is read
- **THEN** `lanius.handshakes` has one more point with `intent` `legacy`, `protocol_version` `legacy` and that country

#### Scenario: Only the bounded values

- **WHEN** the handshake metric is collected
- **THEN** every `intent` value is one of `status`, `login`, `transfer`, `unknown` or `legacy`

### Requirement: Downtime connections are marked, not dropped

WHEN a connection arrives during the daily restart downtime, THE honeypot SHALL keep every record that the connection would produce without the downtime, and SHALL add the boolean attribute `lanius.downtime` with the value `true` to its `handshake`, `login` or legacy `handshake` event. THE honeypot SHALL NOT add a metric, a label or a log event for the downtime.

#### Scenario: Records complete

- **GIVEN** a public ping during the downtime
- **WHEN** the session is written
- **THEN** the same records exist as for a ping outside the downtime, and only the `lanius.downtime` attribute differs

#### Scenario: No new series

- **GIVEN** 100 connections during the downtime
- **WHEN** the metrics are collected
- **THEN** no metric name or label exists that was not present without the downtime
