## Why

The maintainers need an estimate of how much traffic each client causes against the honeypot, and how much of the 1 Gbit/s uplink of the Helsinki edge the honeypot uses. Today Lanius counts connections, logins and commands, but not bytes. Scanners that send large amounts of junk, or clients that stay connected for hours, are invisible in the current numbers.

BLUF: this change makes Lanius count the bytes each accepted connection receives and sends, including connections kicked during the handshake or login. Each `disconnect` record carries the totals of its session and the client address. A new counter `lanius.bytes` with the attribute `direction` (`in` or `out`) is updated while a connection is open, so that rates are smooth. The uplink share follows from one PromQL expression. The numbers are payload bytes of the Minecraft stream, not wire bytes, so they are an estimate. Lanius counts at the socket: it installs a JDK `SelectorProvider` that wraps every accepted socket before Minestom sees it. No Minestom internals are changed, and a startup self-check refuses to start if the counting stops applying after a Minestom upgrade.

**Commit type and scope:** `feat(honeypot)`. The code pull request is titled `feat(honeypot): measure traffic per connection`.

## What Changes

- **Bytes per connection:** every accepted socket keeps an inbound and an outbound byte total from accept on. Connections that end during the handshake or login count too, and so do bytes that do not parse as packets.
- **Disconnect record:** the `disconnect` event gains `lanius.bytes_in` and `lanius.bytes_out` (long), the session totals at close, and `client.address`, the source address of the connection. The address equals the handshake record's `client.address`, so per-client traffic can be summed in Loki without a join.
- **Counter:** `lanius.bytes` with the attribute `direction` in {in, out}. In Mimir the series is `lanius_bytes_total{direction}`. No unit is set, so the name gains no `_bytes` infix. No address, country or session identifier is a label.
- **Long connections:** the counter is updated about every 10 seconds while a session is open, and the remainder at close. The counter increases by exactly the session totals over its lifetime.
- **Startup self-check:** Lanius refuses to start if its counting does not apply to the connections Minestom accepts.
- **Uplink estimate:** the README documents the PromQL expression, the direction split and the limits of the estimate.

## Capabilities

### New Capabilities

- `honeypot-traffic`: which bytes are counted, where the totals appear (the disconnect record and the `lanius.bytes` counter), how often the counter is updated, what the numbers do and do not include, and the startup self-check.

### Modified Capabilities

- None in this change. The `disconnect` record gains attributes; the requirements of `honeypot-telemetry` in `add-honeypot-server` remain valid. Strix copies these attributes once it reads them (see Impact).

## Impact

- **Code:** a new `CountingSelectorProvider` with its service registration, the counting socket classes, `Session`, `Sessions`, `Telemetry`, `Fields` and `Main` change. Minestom is not changed, forked or patched.
- **Runtime flag:** the process needs `--add-exports java.base/sun.nio.ch=ALL-UNNAMED`, set in the Dockerfile entrypoint and in the Gradle test task. It is needed because the provider delegates to the JDK's default socket provider.
- **Behaviour change:** every accepted TCP connection now writes exactly one `disconnect` record, including connections that send nothing. Previously the session started at the handshake (see design.md, decision 2).
- **Telemetry storage:** the new counter goes to Mimir with the 365-day retention of the other counters. The byte totals and the client address travel with the `disconnect` records to Loki (7 days) and to Strix (365 days, as session history).
- **Log volume:** scanners that connect and leave will increase the number of `disconnect` records. Design.md lists this as a risk to be measured after rollout.
- **Privacy:** the byte totals and the client address are attributes of the session records. They add no identifier that is not already in the session records. Per-bot public views in `add-stats-api` show them with that bot's sessions. The legal basis stated in `add-honeypot-server` covers them without change.
- **Dependent changes:** `add-stats-api` (Strix) must map the new attributes of the `disconnect` record. `record-login-identity` can reuse the same provider layer for raw bytes before Minestom decodes them; this change does not depend on it and does not change it.

## Out of scope

- TCP/IP header overhead, TCP retransmissions, SYN packets, and traffic dropped before `accept` (for example by the fw01 rate limit). Byte totals exclude them. Design.md states how the estimate is affected.
- Per-address or per-country traffic metrics. Traffic per client is a log attribute only, to keep cardinality bounded.
- Dashboards, recording rules and alerts on the uplink share. They belong to the statistics and Grafana work.
- Bandwidth limiting or banning. Rate limiting stays an edge concern (fw01).
- Edge-level byte counters (nftables or conntrack on the Helsinki nodes). They are an alternative reference for the uplink share (open question 3), not part of this change.
- Changes to Minestom, forks of Minestom, and any upstream request.
- IPv6, player-facing behaviour beyond the fake replies, and any change to the existing telemetry names.

## Open questions

- Should connections that never handshake write a `disconnect` record (this proposal, as `add-honeypot-server` requires), or only count bytes? The maintainers should confirm the record volume.
- Is a 10-second update interval enough for the rate graphs?
- Should an edge-level counter be the reference for the uplink share, with this change as the per-client breakdown?
