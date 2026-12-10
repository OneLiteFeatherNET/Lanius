# Lanius

Lanius is a low-interaction Minecraft Java Edition honeypot. It answers server-list pings with a generic entry,
lets offline-mode clients join an empty void world, records what they send and replies to a handful of commands.

**This is a honeypot, not a game server.** Nothing a client does changes the world, nothing is relayed to other
players, and no account is authenticated. It runs on a public address so that the scanners and bots that reach
Minecraft servers reach it too. It only receives connections; it never scans or connects to other hosts.

Abuse reports and removal requests for recorded addresses: the operator contact is named in the OneLiteFeather
privacy notice. _Contact to be filled in by the maintainers before the public deployment._

## Configuration

Configuration comes from environment variables. Empty values count as unset.

| Variable | Default | Meaning |
|---|---|---|
| `LANIUS_BIND` | `0.0.0.0:25565` | Address and port to listen on. |
| `LANIUS_MOTD` | `Welcome to our server` | Message of the day in server-list pings. |
| `LANIUS_MAX_PLAYERS` | `20` | Admitted clients at the same time; also the maximum in pings. |
| `LANIUS_IDLE_TIMEOUT` | `60` | Seconds without input before a connection is disconnected. |
| `LANIUS_GEO_COUNTRY_DB` | unset (the image sets it) | Path to a DB-IP Lite country `.mmdb` file. Optional. |
| `LANIUS_GEO_ASN_DB` | unset (the image sets it) | Path to a DB-IP Lite ASN `.mmdb` file. Optional. |

A geo file that is missing or unreadable is reported in the log and Lanius starts without it.
Telemetry uses the standard OpenTelemetry variables, for example `OTEL_SERVICE_NAME=lanius`,
`OTEL_EXPORTER_OTLP_PROTOCOL=http/protobuf` and `OTEL_EXPORTER_OTLP_ENDPOINT`.

## Telemetry contract

Metrics (OpenTelemetry counters, exported over OTLP):

| Name | Attributes |
|---|---|
| `lanius.handshakes` | `intent` (status, login, transfer, unknown), `protocol_version`, `country` |
| `lanius.logins` | `country` (admitted logins only) |
| `lanius.client_brands` | `brand` (normalised) |
| `lanius.commands` | `command` (allowlisted name or `other`) |
| `lanius.chat_messages` | none |
| `lanius.payloads` | `kind` (jndi, url, oversized), `source` (username, chat, command, server_address) |
| `lanius.bytes` | `direction` (in, out); no unit, so Mimir has `lanius_bytes_total` |
| `lanius.simulated_players` | none; gauge with the fake players online in this process, present only while `LANIUS_SIMULATION` is on |
| `lanius.simulation_interactions` | `kind` (mention, whisper, reply, plugins, version, op_command) |

Metric attributes never carry an address, a username, a session identifier, raw text or an operator identifier.

### Simulation metrics

The two simulation metrics are the only metrics of the simulated server. A fake player has no series of its own.

- `lanius.simulated_players` is read at each collection. It counts the fake players online in one process, staff
  included and visitors excluded. Zero is reported as 0. With the simulation off, there is no series.
- `lanius.simulation_interactions` counts one event per trigger, with `kind` from a closed set of six values:
  - `mention`: a visitor's chat line names an online fake player (counted before the rate limit).
  - `whisper`: a visitor's `/msg`, `/tell`, `/w`, `/whisper` or `/m` targets an online fake player.
  - `reply`: a scripted reply reaches a visitor who is still online. The join greeting is not a reply.
  - `plugins`: `/pl` or `/plugins`.
  - `version`: `/version`, `/ver`, `/about` or `/icanhasbukkit`.
  - `op_command`: an operator command of the simulation, or `/lp` and `/luckperms`.

A mention or a whisper that gets an answer counts once as itself and once as `reply`. The six values are events, not
unique bots, so they are not added up as bots. Interactions from the startup self-check or an internal address are not
counted. `/login` and `/register` are not counted. No name, address, text or session identifier is recorded, and an
interaction writes no log record.

Across replicas, the population is aggregated with `max`, never `sum`, because a visitor reaches one pod. The
interaction counter is aggregated with `increase` per pod and then summed, because each event happens on one pod.

Replicas with the same `LANIUS_FAKE_SEED`, `LANIUS_FAKE_MIN`, `LANIUS_FAKE_MAX` and `LANIUS_FAKE_ZONE` agree on the
simulated players. Which fake players are online, the player sample of a server list ping and the lobby time are
computed from the seed and the clock, so replicas need no shared state and show the same values at the same second.
Replicas started at different times agree without a warm-up. The ping total still adds the real visitors admitted by
the replica that answers, so a visitor on one replica changes only that replica's total. Keep the four values equal on
all replicas; a difference shows up as a different population.

```
max(lanius_simulated_players{job="lanius"})                                       # fake players online now
max_over_time(max(lanius_simulated_players{job="lanius"})[1d:5m])                 # the population over a day
sum by (kind) (increase(lanius_simulation_interactions_total{job="lanius"}[1h]))  # interactions per kind per hour
```

Log records (one per event, body is the event name): `handshake`, `login`, `client_brand`, `chat`, `command`,
`payload` and `disconnect`. Every record carries `lanius.session_id`, one random identifier per accepted
connection, so that the records of one connection can be replayed in order. `disconnect` carries
`lanius.duration_ms`. Records carry `client.address`, `lanius.username`, `lanius.client_brand`,
`lanius.server_address` and `lanius.text` (chat or command text, truncated to 256 characters) where they apply, plus
`geo.country`, `geo.asn` and `geo.as_org` when a geo file knows the address.

Every accepted TCP connection writes exactly one `disconnect` record, including connections that never handshake.
Connections from internal source addresses (loopback, unspecified, private, CGNAT, link-local and unique-local, including their IPv4-mapped forms) are served normally but write no records, count no bytes and take no player slot.
It carries `lanius.duration_ms`, `lanius.bytes_in`, `lanius.bytes_out` (long) and `client.address`, the source address
of the socket. The address equals the one of the connection's `handshake` record.

## Traffic

Lanius counts the payload bytes that each accepted socket reads and writes, from accept on, including connections that
end during the handshake or login. The count is taken at the socket by a JDK `SelectorProvider`
(`CountingSelectorProvider`), which wraps the server socket that Minestom opens; Minestom is not changed. At startup a
self-check runs a status exchange over loopback and refuses to start if the counting does not apply.

`lanius.bytes` is updated about every 10 seconds while a session is open, and the rest at close. The uplink share of
the honeypot on a 1 Gbit/s link, per direction, is:

```
sum(rate(lanius_bytes_total{direction="out"}[5m])) * 8 / 1e9    # uplink share
sum(rate(lanius_bytes_total{direction="in"}[5m])) * 8 / 1e9     # downlink share
```

The sum of both directions, `sum(rate(lanius_bytes_total[5m])) * 8 / 1e9`, is the total load, not the utilisation of
one direction. The numbers are estimates with these limits:

- They are payload bytes of the Minecraft stream, as the socket delivers them. TCP and IP headers (about 40 to 60
  bytes per segment) are not included, so small packets are underestimated against wire usage.
- TCP retransmissions, SYN, FIN and ACK segments without payload are not included.
- Traffic dropped before `accept`, for example by the rate limit at the edge or by the kernel under a SYN flood, is
  not included. The figure is a lower bound for the traffic that reached the honeypot.
- Each replica counts its own sockets; `sum` covers all replicas that run. A restart resets a replica's counter.

Traffic per client is a log attribute (`disconnect.client.address` with `lanius.bytes_in` and `lanius.bytes_out`), not a
metric label.

The JVM needs `--add-exports=java.base/sun.nio.ch=ALL-UNNAMED`. The image and the Gradle test and run tasks set it.

Every login attempt gets one `login` record, written when its LoginStart packet arrives and before the client is
refused or admitted, whatever its protocol version. `lanius.username` is the name as the client sent it, truncated to
64 characters; an empty name is recorded as the empty string. For clients that send a UUID, `lanius.client_uuid` holds
it in lower-case canonical form and `lanius.client_uuid_kind` is `offline` when it equals the offline-mode UUID of the
name (the usual case for cracked clients) or `other` otherwise, which can include the UUID of a premium account. The
UUID is read for protocol 761 (1.19.3) and later; for 1.8 to 1.19.2 only the name is recorded. Malformed LoginStart
packets are recorded with whatever could be read completely. Passwords are never recorded: LoginStart carries none,
and for `/login`, `/l`, `/register` and `/reg` only the command name is written.

Usernames and client UUIDs are never metric attributes. They are kept only in `login` log records, for 7 days in Loki
like usernames; UUIDs can identify a real account, so they are not published anywhere else.

## What is stored, where, for how long

- Counters and the simulation gauge go to Mimir and are kept for 365 days.
- Log records (with source addresses, usernames, chat and command text, truncated) go to Loki and are kept for 7 days.
- The statistics service keeps event records and sessions for 365 days and publishes them per source address.
- Passwords are never stored or logged.

The legal basis (legitimate interest, IT security research) and the privacy notice are the operator's
responsibility.

## Attribution

IP geolocation data is DB-IP Lite (https://db-ip.com), licensed under [CC BY 4.0](https://creativecommons.org/licenses/by/4.0/).
The image includes the country and ASN files of the build month, and `ATTRIBUTION.txt` next to them.

## Build and run

```sh
./gradlew build --max-workers=2     # tests, jar and the Docker build context
docker build -t lanius build/docker-context
docker run --rm -p 25565:25565 --read-only --user 10001 --tmpfs /tmp lanius
```

The image runs as user 10001 with a read-only root filesystem. It writes nothing except temporary files under `/tmp`.

## License

Apache-2.0, see [LICENSE](LICENSE).
