## Why

The maintainers need an estimate of how much traffic each client causes against the honeypot, and how much of the 1 Gbit/s uplink of the Helsinki edge the honeypot uses. Today Lanius counts connections, logins and commands, but not bytes. Scanners that send large amounts of junk, or clients that stay connected for hours, are invisible in the current numbers.

BLUF: this change makes Lanius count the bytes it receives and sends on every connection, including connections that are kicked during the handshake or login. Each `disconnect` record carries the totals of its session. A new counter `lanius.bytes` with the attribute `direction` (`in` or `out`) is updated while a connection is open, so that rates are smooth. From these counters the uplink share follows as one PromQL expression. The numbers are payload bytes of the Minecraft stream, not wire bytes, so they are an estimate. The hook that delivers the byte counts is not reachable through public Minestom API in the pinned version; design.md records the investigation, the chosen hook and the alternatives, and task group 0 gates the code pull request on that hook.

**Commit type and scope:** `feat(honeypot)`. The code pull request is titled `feat(honeypot): measure traffic per connection`.

## What Changes

- **Bytes per connection:** every accepted connection keeps an inbound and an outbound byte total of the bytes that cross its socket. Connections that end during the handshake or login count too, and so do bytes the honeypot cannot parse.
- **Disconnect record:** the `disconnect` event gains `lanius.bytes_in` and `lanius.bytes_out` (long). They are the session totals at close. It also carries `client.address`, the same source address as on the handshake record, so per-client traffic can be summed in Loki without a join.
- **Counter:** `lanius.bytes` with the attribute `direction` in {in, out}. In Mimir the series is `lanius_bytes_total{direction}`. No unit is set on the counter, so the name does not gain a `_bytes` infix. No address, country or session identifier is a label.
- **Long connections:** the counter is updated about every 10 seconds while a session is open, and the remainder at disconnect. The counter increases by exactly the session totals over its lifetime.
- **Uplink estimate:** the README documents the PromQL expression for the uplink share, the limits of the estimate and the direction split.

## Capabilities

### New Capabilities

- `honeypot-traffic`: which bytes are counted, where the totals appear (the disconnect record and the `lanius.bytes` counter), how often the counter is updated, and what the numbers do and do not include.

### Modified Capabilities

- None in this change. The `disconnect` record gains two attributes; the requirements of `honeypot-telemetry` in `add-honeypot-server` remain valid. Strix copies these attributes once it reads them (see Impact).

## Impact

- **Code:** `Session`, `Sessions`, `Telemetry`, `Fields` and the connection wiring in `Honeypot` change. No change to the protocol behaviour.
- **Minestom:** the byte counts need a hook that Minestom 2026.10.07-26.2 does not expose publicly. See design.md, decision 1. The code pull request waits for that hook (task group 0).
- **Telemetry storage:** the new counter goes to Mimir with the 365-day retention of the other counters. The byte totals travel with the `disconnect` records to Loki (7 days) and to Strix (365 days, as session history).
- **Log volume:** every accepted TCP connection produces a session and therefore a `disconnect` record, including connections that send nothing. Scanners that connect and leave will increase the record count. Design.md quantifies this as a risk to be measured.
- **Privacy:** the byte totals are attributes of the session records. They add no new identifier. Per-bot public views in `add-stats-api` show them with that bot's sessions. The legal basis stated in `add-honeypot-server` covers them without change.
- **Dependent changes:** `add-stats-api` (Strix) must map the two attributes of the `disconnect` record. `add-minecraft-honeypot` (Kubernetes-FLUX) does not change.

## Out of scope

- TCP/IP header overhead, TCP retransmissions, SYN packets, and traffic dropped before `accept` (for example by the fw01 rate limit). Byte totals exclude them. Design.md states how the estimate is affected.
- Per-address or per-country traffic metrics. Traffic per client is a log attribute only, to keep cardinality bounded.
- Dashboards, recording rules and alerts on the uplink share. They belong to the statistics and Grafana work, not to Lanius.
- Bandwidth limiting or banning. Rate limiting stays an edge concern (fw01).
- Measurement at the operating-system level (nftables or conntrack counters on the edge). It is an alternative for cross-checking the estimate, see design.md, option F. It is not part of this change.
- IPv6, player-facing behaviour beyond the fake replies, and any change to the existing telemetry names.

## Open questions

- Which hook do the maintainers accept: a public Minestom hook (chosen in design.md, decision 1), or one of the fallbacks listed there? The code pull request cannot start before this is decided.
- Is a 10-second update interval enough for the rate graphs, or should it be shorter? Shorter intervals add counter writes but not series.
- Should the maintainers also run an edge-level byte counter as the reference for the uplink share (design.md, option F)?
