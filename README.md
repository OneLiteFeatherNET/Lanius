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

Metric attributes never carry an address, a username, a session identifier, raw text or an operator identifier.

Log records (one per event, body is the event name): `handshake`, `login`, `client_brand`, `chat`, `command`,
`payload` and `disconnect`. Every record carries `lanius.session_id`, one random identifier per accepted
connection, so that the records of one connection can be replayed in order. `disconnect` carries
`lanius.duration_ms`. Records carry `client.address`, `lanius.username`, `lanius.client_brand`,
`lanius.server_address` and `lanius.text` (chat or command text, truncated to 256 characters) where they apply, plus
`geo.country`, `geo.asn` and `geo.as_org` when a geo file knows the address.

A login attempt that reaches the username check gets a `login` record, admitted or not. Passwords are never
recorded: for `/login`, `/l`, `/register` and `/reg` only the command name is written.

## What is stored, where, for how long

- Counters go to Mimir and are kept for 365 days.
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
