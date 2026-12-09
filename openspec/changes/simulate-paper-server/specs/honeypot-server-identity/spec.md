## ADDED Requirements

### Requirement: Status ping presents a Paper server

WHEN a client requests the server status, THE honeypot SHALL answer with the version name `Paper <MC version>` taken from `MinecraftServer.VERSION_NAME`, with the protocol version `MinecraftServer.PROTOCOL_VERSION`, the MOTD from configuration, and a 64x64 PNG favicon shipped as a resource.

#### Scenario: Version name

- **GIVEN** the honeypot runs Minestom 2026.10.07-26.2
- **WHEN** a client requests the status
- **THEN** the version name starts with `Paper ` and ends with `MinecraftServer.VERSION_NAME`
- **AND** the protocol version equals `MinecraftServer.PROTOCOL_VERSION`

#### Scenario: Favicon

- **GIVEN** the favicon resource
- **WHEN** it is decoded
- **THEN** it is a PNG of 64 by 64 pixels

#### Scenario: MOTD

- **GIVEN** `LANIUS_MOTD` is set
- **WHEN** a client requests the status
- **THEN** the description equals the configured MOTD

### Requirement: Status counts combine fake and admitted players

THE honeypot SHALL report as the online count the sum of the online fake players and the admitted real players. THE honeypot SHALL report as the maximum the configured `LANIUS_DISPLAY_MAX_PLAYERS` (default 200), independent of `LANIUS_MAX_PLAYERS`. THE honeypot SHALL include in the player sample up to 12 names drawn from the online fake population.

#### Scenario: Counts

- **GIVEN** 37 online fake players and 2 admitted real players
- **WHEN** a client requests the status
- **THEN** the online count is 39
- **AND** the maximum is `LANIUS_DISPLAY_MAX_PLAYERS`

#### Scenario: Sample size

- **GIVEN** 80 online fake players
- **WHEN** a client requests the status
- **THEN** the player sample has 12 entries, all names of online fake players

#### Scenario: Sample with few players

- **GIVEN** 5 online fake players
- **WHEN** a client requests the status
- **THEN** the player sample has 5 entries

### Requirement: Joining sends the Paper brand

WHEN a visitor joins, THE honeypot SHALL send the `minecraft:brand` plugin message with the value `Paper`.

#### Scenario: Brand on join

- **GIVEN** a visitor who is admitted
- **WHEN** the visitor reaches play
- **THEN** a `minecraft:brand` message with the value `Paper` has been sent to the visitor

### Requirement: Version and plugin commands answer like Paper

WHEN a visitor sends `/version`, `/ver`, `/about`, `/plugins`, `/pl`, `/help` or `/?`, THE honeypot SHALL answer in Paper's style. The version text SHALL read "This server is running Paper version <mc>-<build>-<hash> (Implementing API version <mc>-R0.1-SNAPSHOT)" with the configured `LANIUS_PAPER_BUILD`. The plugin list SHALL be a fixed list of common plugins such as EssentialsX, LuckPerms, WorldEdit, WorldGuard, Vault and CoreProtect.

#### Scenario: Version text

- **GIVEN** `LANIUS_PAPER_BUILD` is 1234
- **WHEN** a visitor sends `/version`
- **THEN** the reply reads "This server is running Paper version <mc>-1234-<hash> (Implementing API version <mc>-R0.1-SNAPSHOT)"

#### Scenario: Plugin list

- **WHEN** a visitor sends `/plugins`
- **THEN** the reply lists a fixed set of plugins that includes EssentialsX, LuckPerms, WorldEdit, WorldGuard, Vault and CoreProtect
- **AND** the list is the same on every answer

#### Scenario: Aliases

- **WHEN** a visitor sends `/ver`, `/about`, `/pl` or `/?`
- **THEN** the reply equals the reply to the full command name

### Requirement: List, TPS, ping and teleport commands are consistent

WHEN a visitor sends `/list`, THE honeypot SHALL show the same online count and the same names as the tab list and the status ping. WHEN a visitor sends `/tps`, THE honeypot SHALL show a TPS between 19.9 and 20.0 in Paper's format. WHEN a visitor sends `/ping`, THE honeypot SHALL show the visitor's own latency. WHEN a visitor sends `/spawn`, `/hub` or `/lobby`, THE honeypot SHALL teleport the visitor to the lobby spawn.

#### Scenario: List matches tab list

- **GIVEN** the population and the tab list at one moment
- **WHEN** a visitor sends `/list`
- **THEN** the count and the names equal those of the tab list and the status ping

#### Scenario: TPS

- **WHEN** a visitor sends `/tps`
- **THEN** the three TPS values are between 19.9 and 20.0

#### Scenario: Own ping

- **GIVEN** a visitor with a measured latency
- **WHEN** the visitor sends `/ping`
- **THEN** the reply shows that latency

#### Scenario: Spawn alias

- **GIVEN** a visitor standing away from spawn
- **WHEN** the visitor sends `/hub`
- **THEN** the visitor is teleported to the lobby spawn

### Requirement: Essentials-style commands answer like EssentialsX

WHEN a visitor sends `/tpa`, `/home`, `/sethome`, `/warp`, `/msg`, `/r` or `/me`, THE honeypot SHALL answer in EssentialsX style. `/msg` and `/r` SHALL answer according to the reaction rules of the lobby capability.

#### Scenario: Home

- **WHEN** a visitor sends `/home`
- **THEN** the reply is in EssentialsX style and states that no home is set, or teleports the visitor to spawn

#### Scenario: Unknown target

- **WHEN** a visitor sends `/tpa` to a name that is not online
- **THEN** the reply states that the player is not online

### Requirement: Tab completion exposes commands and namespaces

THE honeypot SHALL offer every command it answers in tab completion, and SHALL offer each of them under the namespaces `minecraft:`, `bukkit:`, `paper:` and `essentials:` where a real Paper server does.

#### Scenario: Namespaced completion

- **WHEN** a visitor types `/bukkit:` and asks for completion
- **THEN** the completion includes `bukkit:plugins` and `bukkit:version`

#### Scenario: Plain completion

- **WHEN** a visitor types `/wa` and asks for completion
- **THEN** the completion includes `warp`

### Requirement: Commands are recorded before any reply

THE honeypot SHALL record every command as today before it sends any reply, including the commands added by this change. THE honeypot SHALL keep the replies of `/login` and `/register` unchanged.

#### Scenario: Recording order

- **GIVEN** a visitor who sends `/list`
- **WHEN** the command is handled
- **THEN** the `command` record is written before the reply is sent

#### Scenario: Login reply unchanged

- **WHEN** a visitor sends `/login` with any text
- **THEN** the reply is "Logged in successfully."

### Requirement: Unknown commands get Paper's reply

WHEN a visitor sends a command that the honeypot does not answer, THE honeypot SHALL reply "Unknown or incomplete command, see below for error" in Paper's style.

#### Scenario: Unknown command

- **WHEN** a visitor sends `/nosuchcommand`
- **THEN** the reply is "Unknown or incomplete command, see below for error"

### Requirement: Operator commands behave like on Paper for a non-operator

THE honeypot SHALL keep every visitor at permission level 0 and SHALL hide the operator commands from the visitor's command tree. WHEN a visitor sends an operator command, THE honeypot SHALL answer "Unknown or incomplete command, see below for error". WHEN a visitor sends `/lp` or `/luckperms`, THE honeypot SHALL answer with the Bukkit no-permission message. THE honeypot SHALL record each such attempt as a `command` event before any reply.

#### Scenario: Visitor is not an operator

- **GIVEN** a visitor who has joined
- **WHEN** the visitor's permission level is read, after joining and after any command
- **THEN** the level is 0

#### Scenario: Hidden operator command

- **WHEN** a visitor sends `/gamemode creative`
- **THEN** the reply is "Unknown or incomplete command, see below for error"
- **AND** `gamemode` is not offered in tab completion for `/gam`

#### Scenario: Operator command list

- **WHEN** a visitor sends any of `op`, `deop`, `gamemode`, `give`, `stop`, `reload`, `ban`, `kick`, `kill`, `tp`, `whitelist`, `fly`, `god`, `vanish`, `sudo` or `plugman`
- **THEN** the reply is "Unknown or incomplete command, see below for error"
- **AND** the command is not offered in tab completion

#### Scenario: LuckPerms denied

- **WHEN** a visitor sends `/lp user visitor permission set *`
- **THEN** the reply is the Bukkit no-permission message
- **AND** no permission changes

#### Scenario: Attempt recorded

- **GIVEN** a visitor who sends `/op visitor`
- **WHEN** the command is handled
- **THEN** one `command` record with the name `op` is written before the reply is sent

### Requirement: The 25 best-known plugins are simulated

THE honeypot SHALL simulate exactly the 25 plugins of one fixed data table, each with a fixed version. THE honeypot SHALL show them in `/plugins` in Paper's format, in `/version <plugin>` and in the query plugins field. THE honeypot SHALL show each plugin's player commands and their namespaced forms, and SHALL answer its admin commands as for a non-permitted player. THE honeypot SHALL keep AuthMe's `/login` and `/register` replies and SHALL NOT store any password.

#### Scenario: Plugin set

- **GIVEN** the plugin data table
- **WHEN** its entries are counted
- **THEN** there are exactly 25: EssentialsX, EssentialsXChat, EssentialsXSpawn, LuckPerms, Vault, WorldEdit, WorldGuard, CoreProtect, Multiverse-Core, ProtocolLib, PlaceholderAPI, TAB, DiscordSRV, Citizens, ViaVersion, ViaBackwards, Geyser-Spigot, floodgate, AuthMe, SkinsRestorer, GriefPrevention, mcMMO, DecentHolograms, Chunky and spark

#### Scenario: Plugins list format

- **WHEN** a visitor sends `/plugins`
- **THEN** the reply uses Paper's sections, "Paper Plugins" and "Bukkit Plugins", with a total of 25 entries and each entry's version
- **AND** the reply is the same on every answer

#### Scenario: Version of one plugin

- **WHEN** a visitor sends `/version EssentialsX`
- **THEN** the reply shows EssentialsX with its fixed version from the data table

#### Scenario: Player commands and namespaces

- **WHEN** a visitor asks for tab completion of `/ess`
- **THEN** the completion includes the player commands of the EssentialsX plugins under the `essentials:` namespace

#### Scenario: Admin command denied

- **WHEN** a visitor sends `/mv create` (a Multiverse-Core admin command)
- **THEN** the reply is the Bukkit no-permission message

#### Scenario: Believable fixed data

- **WHEN** a visitor sends `/mcmmo` twice
- **THEN** both replies are the same believable fixed data, and the same holds for the player commands of GriefPrevention, SkinsRestorer, DiscordSRV and EssentialsX

#### Scenario: AuthMe replies unchanged

- **WHEN** a visitor sends `/login hunter2`
- **THEN** the reply is "Logged in successfully."
- **AND** the record contains only the command name `login`
