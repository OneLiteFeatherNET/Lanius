## Context

The `login` event is the only record of who tried to log in, and it is the record the maintainer needs for review. Today it is written in two places: `onLoginStart` writes it only when the username fails the format check, and `onConfiguration` writes it for every connection that reaches the configuration phase. Clients with a protocol version other than `MinecraftServer.PROTOCOL_VERSION` never reach either place. `onHandshake` kicks them with OUTDATED_CLIENT for every login-intent handshake, before LoginStart is sent.

Minestom decodes only its own protocol layout. The handshake layout is the same for every protocol version Lanius meets (VarInt protocol version, string server address, unsigned short port, VarInt next state), so Minestom decodes the handshake of any version. The LoginStart layout changes between versions, so Minestom cannot be relied on to decode LoginStart from a foreign client.

Constraints that shape the design:

- Usernames and UUIDs are attacker-controlled. They are only stored as log attributes, never evaluated, and never used as metric labels.
- The pod has no egress except the OTLP receiver, so the UUID cannot be checked against a Mojang service.
- A malformed packet from any client must not stop the server or other connections.

## Telemetry contract changes

Only the `login` log record changes. Metrics are unchanged.

**Logs**, event `login` (attributes added or clarified; all other attributes stay as in `add-honeypot-server`):

- `lanius.username`: the name as sent, truncated to 64 characters. Always present on `login`, empty string when the client sent an empty name.
- `lanius.client_uuid`: canonical lower-case UUID string as sent. Absent when the protocol does not carry a UUID that Lanius reads, or when parsing failed.
- `lanius.client_uuid_kind` in {`offline`, `other`}: absent when `lanius.client_uuid` is absent.

Never put `lanius.username`, `lanius.client_uuid` or `lanius.client_uuid_kind` into a metric attribute.

## Decisions

### 1. Read the LoginStart of foreign protocol versions from the raw frame

**Context and problem:** a client with an unsupported protocol version is refused during the handshake, so its LoginStart, which carries the username, is never read.

**Decision drivers:**

- The username of every login attempt is recorded, including attempts from foreign versions.
- Lanius does not decode or evaluate attacker data beyond what the contract needs.
- Minestom internals are touched as little as possible.

**Considered options:**

- **A. Defer the refusal and read the raw frame.** For a login-intent handshake with an unsupported version, `onHandshake` does not kick. An inbound handler placed before Minestom's packet decoder reads the next frame (VarInt length, VarInt packet id, payload). Packet id `0x00` is parsed by `LoginStartParser`, the login event is recorded, and then the client is kicked with OUTDATED_CLIENT. Minestom never decodes that frame.
- **B. Keep the handshake refusal.** Simple, and it is the status quo. Rejected: it is the gap the maintainer reported.
- **C. Teach Minestom the LoginStart layout of every version.** Requires a codec per protocol version that Minestom does not ship. Rejected: a large maintenance surface that grows with every Minecraft release, for a packet whose name is the only field needed.

**Decision:** A.

**Consequences:**

- The client stays connected after the handshake until its first packet arrives or the idle timeout closes the connection. A connection that sends nothing produces no login event, because no LoginStart was read; its session still ends with a disconnect record.
- A connection whose first packet is not LoginStart (packet id other than `0x00`) produces no login event and is kicked with OUTDATED_CLIENT, as before.
- Status requests are unchanged. Only login-intent and transfer-intent handshakes take this path, because the transfer intent also enters the login state.
- The exact Minestom hook for the raw frame is an open point for the spike (tasks group 1).

### 2. LoginStart layout by protocol version

**Context and problem:** the name and UUID positions differ by protocol version, and a wrong layout would record the wrong bytes as a username.

**Decision drivers:**

- The name is always the first field.
- UUID is read only where the layout is certain.
- Parsing stays small enough to unit test exhaustively.

**Layouts:**

| Protocol version (announced) | Fields read | Client UUID |
|---|---|---|
| below 759 (1.8 to 1.18.2) | name | absent |
| 759 and 760 (1.19 to 1.19.2) | name | absent: the UUID is optional and sits behind signature data, which is not parsed |
| 761 and above (1.19.3 onward) | name, then UUID | 16 bytes, always present, big-endian |

The name is a Minecraft string: VarInt byte length, then UTF-8. A declared byte length above 256 (64 characters at 4 bytes each) is malformed. The name is decoded as UTF-8 with replacement for invalid sequences, and the first 64 code points are kept for the attribute. The protocol allows 16 characters; the honeypot accepts up to 64 defensively.

**Considered options:**

- **A. Name for every version, UUID only from 761.** Chosen.
- **B. Parse the 759/760 signature data to reach the optional UUID.** Rejected: it adds a public-key and signature parsing path on attacker input for a UUID that may be absent anyway.
- **C. Skip the UUID for every foreign version.** Rejected: 1.19.3 and later always send it and it is the main reason for the field.

**Consequences:** some 1.19 to 1.19.2 clients have a UUID that is not recorded. Recorded attributes for those clients are the name only.

### 3. Malformed input

**Context and problem:** the frame comes from the internet. Truncated lengths, overlong names, bad VarInts and short UUIDs must not throw, and must not stop other connections.

**Decision drivers:**

- The attempt is still recorded, with whatever was parsed.
- Nothing on the connection is trusted beyond the bounds that are checked.

**Rules:**

- `LoginStartParser` never throws. It returns the name when it was read completely (otherwise the empty string), the UUID when all 16 bytes were read (otherwise absent), and a flag that the frame was malformed.
- A VarInt longer than 5 bytes, a name longer than 256 bytes, or a frame larger than 1024 bytes is malformed and is not read further.
- The honeypot records the login event with the parsed fields, then disconnects the client without the OUTDATED_CLIENT message. Malformed frames are not Minecraft clients, so the outdated message would be false.
- Payload detection still runs on the parsed name, as it does for every username.

**Consequences:** a malformed attempt is visible in Loki with an empty name, and the disconnect record carries the same session identifier.

### 4. Client UUID and its kind

**Context and problem:** the maintainer needs to tell cracked clients (the offline-mode UUID of their name) apart from clients that send a different UUID, which is usually a premium account.

**Decision drivers:**

- The check is local and deterministic.
- The kind does not require the UUID to be stored for filtering in Loki.

**Considered options:**

- **A. Compare with the offline UUID of the name.** `UUID.nameUUIDFromBytes("OfflinePlayer:" + name, UTF-8)`, with `name` being the full parsed name, not the 64-character attribute value. Chosen.
- **B. Store the UUID without a kind.** Rejected: every query would have to repeat the derivation.
- **C. Check the UUID with a Mojang service.** Needs egress, which the pod does not have, and sends attacker data to a third party. Rejected.

**Decision:** A. `offline` means the client sent the offline derivation of its name, which is what cracked clients do. `other` means any other UUID, including premium accounts. An empty name is derived the same way.

**Consequences:** `offline` is not evidence of anything beyond the derivation. Storage is the same as for usernames: log records only, 7 days in Loki.

### 5. One login event per attempt, at LoginStart

**Context and problem:** the event is currently written in two places with different content. A single place is needed so that the username and UUID of every attempt are present once.

**Decision drivers:**

- One record per attempt, with the same content for every path.
- The admission counter keeps its meaning.

**Considered options:**

- **A. Write the login event when LoginStart arrives, for supported and foreign versions alike; keep the admission check and `lanius.logins` in the configuration phase.** Chosen.
- **B. Keep both places and add the UUID to each.** Rejected: two records for one attempt on the supported path, or a second record that the session replays twice.

**Decision:** A. The first LoginStart of a connection is the attempt. Later LoginStart packets on the same connection are not recorded.

**Consequences:** a refused attempt (player cap, invalid name) still has a login event, as before. `lanius.logins` still increases only on admission.

## Behaviour

- **Supported protocol version.** Minestom reads LoginStart as before. The `login` event is written with the name, the UUID from the decoded packet and the kind. The invalid-name and admission rules are unchanged.
- **Foreign protocol version.** The handshake is recorded, the connection is kept, the raw LoginStart is parsed and recorded, and the client is kicked with OUTDATED_CLIENT.
- **Empty name.** Recorded as the empty string with its kind (derived from the empty name), then kicked with INVALID_USERNAME on the supported path. On the foreign path the outdated kick applies.
- **Privacy.** Usernames and UUIDs are kept only in the `login` log records. Lanius stores nothing. Passwords are never present in LoginStart and nothing reads them.

## Risks / Trade-offs

- **Minestom hook.** The raw read needs a hook before Minestom's decoder. If the public API cannot provide it, the change returns to the proposal with the foreign-version part removed, rather than guessing a workaround.
- **Held connections.** Foreign clients stay connected until LoginStart or the idle timeout. Mitigation: the frame limit, the idle timeout and the shared connection limits of the honeypot.
- **Premium identities in logs.** `other` UUIDs can identify real accounts. Mitigation: log-only storage, 7-day retention, no public exposure in this change.

## Migration Plan

The change is additive. Records written before the change have no `lanius.client_uuid` and may have an empty `lanius.username`. Queries that do not use the new attributes keep working. Rollback is a revert of the code pull request; the attributes then disappear from new records.

## Open Questions

1. Which Minestom API exposes the raw frame before the decoder, and does the decoded `ClientLoginStartPacket` expose its UUID for the supported protocol? Answered by the spike (tasks group 1).
2. Should the pre-LoginStart read have its own timeout? Default: the existing idle timeout. See the proposal.
