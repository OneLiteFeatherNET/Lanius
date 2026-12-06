## Why

In production (Loki, 2026-12-06) every `login` event has `lanius.username` set to the empty string. Two gaps cause this. Only about three login attempts in two days reached the point where Lanius reads the LoginStart packet, and they came from a scanner that sends an empty name. Clients whose protocol version differs from the one Lanius speaks are refused during the handshake with OUTDATED_CLIENT, before they send LoginStart, so their usernames are never seen at all. The maintainer wants to see which username each login attempt uses.

BLUF: this change makes Lanius read the LoginStart packet of every login attempt, including attempts with a protocol version Lanius does not speak. Each attempt is recorded with the username the client sent and the UUID it sent, and only then is the client refused. The refusal itself does not change.

**Commit type and scope:** `feat(honeypot)`. The code pull request is titled `feat(honeypot): record usernames and client uuids of every login attempt`.

## What Changes

- **Every login attempt is recorded.** A connection with intent `login` or `transfer` that sends a LoginStart packet produces exactly one `login` event, before the client is kicked or disconnected. This includes clients with a protocol version that Lanius does not implement.
- **Foreign protocol versions are read, not refused at the handshake.** For a login-intent handshake with an unsupported protocol version, Lanius stops refusing during the handshake. It reads the next packet from its raw bytes. If that packet is LoginStart, the name and, where the protocol carries it, the UUID are parsed and recorded, and only then is the client kicked with OUTDATED_CLIENT.
- **Username as sent.** `lanius.username` holds the name exactly as the client sent it, truncated to 64 characters. An empty name is recorded as the empty string. The honeypot still kicks it with INVALID_USERNAME.
- **New attribute `lanius.client_uuid`**: the UUID from LoginStart, in canonical lower-case form. Absent when the protocol does not carry one for the honeypot to read, or when parsing failed.
- **New attribute `lanius.client_uuid_kind`**: `offline` when the sent UUID equals the offline-mode UUID of the recorded name, otherwise `other`. Absent when there is no UUID.
- **Malformed input is tolerated.** A truncated or oversized LoginStart is recorded with whatever could be parsed completely, and the client is disconnected. The server keeps running.
- **Login event moves to LoginStart.** The `login` event is written once per attempt when LoginStart arrives, not when the configuration phase runs. The `lanius.logins` counter still increases only on admission.

Metrics do not change. No username, UUID or UUID kind becomes a metric attribute. Password handling does not change: LoginStart carries no password, and nothing new is stored.

## Capabilities

### New Capabilities

- None.

### Modified Capabilities

- `honeypot-telemetry`: the requirements of the `login` event record gain the username of every attempt, the client UUID and its kind. The base requirements come from the `add-honeypot-server` change, whose specs are not archived yet; this delta is written against that text.

## Impact

- **Repository:** Lanius only. The code pull request touches the handshake and login handling in `Honeypot.java`, `Fields.java` for the two new attribute keys, and adds a pure LoginStart parser and a pure UUID classifier with their tests.
- **Telemetry:** two new string attributes on `login` log records. No metric changes. Loki keeps them for 7 days, like the existing username attribute.
- **Statistics:** the statistics service Strix (change `add-stats-api`) reads the event records. This change does not require Strix to use the new attributes.
- **Privacy:** a UUID that is not the offline derivation of the name can be the UUID of a real premium account, so `lanius.client_uuid` can identify a person. It is kept only in log records under the same retention as usernames and is never exported as a metric. This change does not publish it anywhere.

## Out of scope

- Player-facing behaviour: no new replies, no authentication, no changes to kick messages beyond the order in which they follow the record.
- Parsing the signature data of 1.19 and 1.19.1/1.19.2 LoginStart packets. The UUID is not read for protocol versions 759 and 760.
- Recording connections that never send LoginStart. Their disconnect record already exists.
- Any change to the public per-bot view or to what Strix publishes. Whether client UUIDs appear there is decided in `add-stats-api`.
- New metric labels, new counters or changes to the password rules.

## Open questions

1. Should Strix store `lanius.client_uuid` and show it in the per-bot view? Recommendation: no for the public view, because it can identify premium accounts. Decide in `add-stats-api`.
2. Is the 7-day Loki retention acceptable for client UUIDs, given that they can identify accounts? Recommendation: yes, the same as usernames, and documented in the README.
3. Should the pre-LoginStart read on foreign protocol versions use the existing idle timeout (`LANIUS_IDLE_TIMEOUT`, default 60 s) or a shorter limit of its own? Recommendation: the existing timeout first; revisit if scanners hold too many sockets.
