package net.onelitefeather.lanius.sim.paper;

import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.function.Function;

/**
 * One plugin of the simulated network. The table is the single source of the {@code /plugins} list, the
 * {@code /version <plugin>} answers, the registered commands and the query's plugin field.
 *
 * @param name        the plugin name as Paper shows it
 * @param version     a recent release version string
 * @param authors     the authors shown by {@code /version <plugin>}
 * @param paperPlugin whether the plugin is listed under "Paper Plugins"
 * @param description the description shown by {@code /version <plugin>}
 * @param website     the website shown by {@code /version <plugin>}
 * @param commands    the commands the plugin registers, with their aliases
 */
public record SimulatedPlugin(String name, String version, List<String> authors, boolean paperPlugin,
                              String description, String website, List<PluginCommand> commands) {

    /** How a visitor may use a command. */
    public enum Access {
        /** Answers to every visitor with a fixed text. */
        PLAYER,
        /** Hidden from the tree; typed, it answers the plugin's denial text, or the Paper unknown-command reply. */
        HIDDEN,
        /** Listed in the tree with no executor; the Honeypot's own login handling answers it. */
        AUTH
    }

    /**
     * One command of a plugin.
     *
     * @param name    the main name
     * @param aliases the aliases, without the plugin namespace
     * @param access  who may see and use it
     * @param reply   the answer for {@link Access#PLAYER} commands, computed from the server facts
     * @param denial  the denial text of a {@link Access#HIDDEN} command, or null for the Paper unknown-command reply
     */
    public record PluginCommand(String name, List<String> aliases, Access access,
                                Function<ServerFacts, String> reply, String denial) {

        static PluginCommand player(String name, Function<ServerFacts, String> reply, String... aliases) {
            return new PluginCommand(name, List.of(aliases), Access.PLAYER, reply, null);
        }

        static PluginCommand hidden(String name, String... aliases) {
            return new PluginCommand(name, List.of(aliases), Access.HIDDEN, facts -> null, null);
        }

        static PluginCommand hiddenDenied(String name, String denial, String... aliases) {
            return new PluginCommand(name, List.of(aliases), Access.HIDDEN, facts -> null, denial);
        }

        static PluginCommand auth(String name, String... aliases) {
            return new PluginCommand(name, List.of(aliases), Access.AUTH, facts -> null, null);
        }
    }

    static final String WORLDEDIT_DENIAL = "You don't have permission to do that.";
    static final String WORLDGUARD_DENIAL = "You don't have permission.";
    static final String COREPROTECT_DENIAL = "CoreProtect - You do not have permission to do that.";

    private static final List<SimulatedPlugin> PLUGINS = List.of(
            new SimulatedPlugin("EssentialsX", "2.21.0", List.of("EssentialsX Team"), true,
                    "The essential plugin for Minecraft servers", "https://essentialsx.net", List.of()),
            new SimulatedPlugin("EssentialsXChat", "2.21.0", List.of("EssentialsX Team"), true,
                    "Chat formatting and channels for EssentialsX", "https://essentialsx.net", List.of()),
            new SimulatedPlugin("EssentialsXSpawn", "2.21.0", List.of("EssentialsX Team"), true,
                    "Spawn and join handling for EssentialsX", "https://essentialsx.net", List.of()),
            new SimulatedPlugin("LuckPerms", "5.4.150", List.of("Luck"), true,
                    "A permissions plugin for Minecraft servers", "https://luckperms.net", List.of()),
            new SimulatedPlugin("Vault", "1.7.3", List.of("cereal"), false,
                    "Economy, permission and chat API", "https://github.com/MilkBowl/Vault", List.of()),
            new SimulatedPlugin("WorldEdit", "7.3.9", List.of("sk89q", "wizjany", "Lymia", "dordsor21"), false,
                    "In-game map editor", "https://enginehub.org/worldedit", List.of(
                    PluginCommand.hiddenDenied("wand", WORLDEDIT_DENIAL, "we", "worldedit"),
                    PluginCommand.hiddenDenied("set", WORLDEDIT_DENIAL),
                    PluginCommand.hiddenDenied("pos1", WORLDEDIT_DENIAL))),
            new SimulatedPlugin("WorldGuard", "7.0.12", List.of("sk89q", "wizjany"), false,
                    "Region protection", "https://enginehub.org/worldguard", List.of(
                    PluginCommand.hiddenDenied("rg", WORLDGUARD_DENIAL, "region"))),
            new SimulatedPlugin("CoreProtect", "22.4", List.of("Intelli"), false,
                    "Block logging and rollback", "https://www.coreprotect.net", List.of(
                    PluginCommand.hiddenDenied("co", COREPROTECT_DENIAL, "coreprotect", "core"))),
            new SimulatedPlugin("Multiverse-Core", "4.3.12", List.of("fernferret", "dumptruckman"), false,
                    "World management", "https://github.com/Multiverse/Multiverse-Core", List.of(
                    PluginCommand.hidden("mv"))),
            new SimulatedPlugin("ProtocolLib", "5.3.0", List.of("dmulloy2", "aadnk"), false,
                    "Packet manipulation library", "https://github.com/dmulloy2/ProtocolLib", List.of(
                    PluginCommand.hidden("protocol"))),
            new SimulatedPlugin("PlaceholderAPI", "2.11.6", List.of("Extended Clip", "Rayzr522"), false,
                    "Placeholder API for plugins", "https://github.com/PlaceholderAPI/PlaceholderAPI", List.of(
                    PluginCommand.hidden("papi"))),
            new SimulatedPlugin("TAB", "5.2.0", List.of("NEZNAMY"), true,
                    "Tab list, scoreboard and nametags", "https://github.com/NEZNAMY/TAB", List.of(
                    PluginCommand.hidden("tab"))),
            new SimulatedPlugin("DiscordSRV", "1.27.0", List.of("Scarsz"), false,
                    "Discord and Minecraft chat bridge", "https://discordsrv.com", List.of(
                    PluginCommand.player("discord",
                            facts -> "Join our Discord: https://discord.example/" + slug(facts.serverName())),
                    PluginCommand.hidden("discordsrv", "dsrv"))),
            new SimulatedPlugin("Citizens", "2.0.36", List.of("fullwall"), false,
                    "NPC plugin", "https://wiki.citizensnpcs.co", List.of(
                    PluginCommand.hidden("npc"))),
            new SimulatedPlugin("ViaVersion", "5.3.2", List.of("_MylesC"), true,
                    "Allows newer clients to join", "https://viaversion.com", List.of(
                    PluginCommand.hidden("viaver", "viaversion"))),
            new SimulatedPlugin("ViaBackwards", "5.3.2", List.of("ViaVersion Team"), true,
                    "Allows older clients to join", "https://viaversion.com", List.of()),
            new SimulatedPlugin("Geyser-Spigot", "2.6.1", List.of("GeyserMC"), false,
                    "Bedrock Edition bridge", "https://geysermc.org", List.of(
                    PluginCommand.hidden("geyser"))),
            new SimulatedPlugin("floodgate", "2.2.4", List.of("GeyserMC"), false,
                    "Bedrock logins without a Java account", "https://geysermc.org", List.of(
                    PluginCommand.hidden("floodgate"))),
            new SimulatedPlugin("AuthMe", "5.6.0", List.of("HaHaWTH"), false,
                    "Login and registration", "https://github.com/AuthMe/AuthMeReloaded", List.of(
                    PluginCommand.auth("login", "l"),
                    PluginCommand.auth("register", "reg"),
                    PluginCommand.auth("changepassword", "changepw"),
                    PluginCommand.auth("logout"))),
            new SimulatedPlugin("SkinsRestorer", "15.7.0", List.of("Blackfire62"), false,
                    "Skin changes for offline servers", "https://skinsrestorer.net", List.of(
                    PluginCommand.player("skin",
                            facts -> "Skins können nur im Überlebensmodus geändert werden.", "skins"),
                    PluginCommand.hidden("skinsrestorer", "sr"))),
            new SimulatedPlugin("GriefPrevention", "16.18.4", List.of("ryanhamshire"), false,
                    "Land claims", "https://github.com/GriefPrevention/GriefPrevention", List.of(
                    PluginCommand.player("claimslist", facts -> "You don't have any claims.", "claims"),
                    PluginCommand.player("trust", facts -> "You're not standing in a claim.", "accesstrust"),
                    PluginCommand.player("abandonclaim", facts -> "You don't have any claims."),
                    PluginCommand.hidden("adjustblocks"))),
            new SimulatedPlugin("mcMMO", "2.2.040", List.of("nossr50"), false,
                    "RPG skills", "https://www.mcmmo.org", List.of(
                    PluginCommand.player("mcstats", facts -> "Power Level: 412"),
                    PluginCommand.player("skills", facts -> "Power Level: 412 | Mining 45, Woodcutting 30, Herbalism 12"),
                    PluginCommand.player("mctop", facts -> "Top Power Levels: 1. Kaelin 1042, 2. Nyra 987, 3. Brisk 811"),
                    PluginCommand.player("inspect", facts -> "Player not found."),
                    PluginCommand.player("party", facts -> "You are not in a party."),
                    PluginCommand.hidden("mcmmo"))),
            new SimulatedPlugin("DecentHolograms", "2.9.1", List.of("d0by"), true,
                    "Holograms", "https://github.com/DecentSoftware-eu/DecentHolograms", List.of(
                    PluginCommand.hidden("dh", "decentholograms"))),
            new SimulatedPlugin("Chunky", "1.4.20", List.of("pop4959"), true,
                    "Chunk pre-generation", "https://github.com/pop4959/Chunky", List.of(
                    PluginCommand.hidden("chunky"))),
            new SimulatedPlugin("spark", "1.10.115", List.of("lucko"), true,
                    "Profiler and monitoring", "https://spark.lucko.me", List.of(
                    PluginCommand.hidden("spark"))));

    /** The plugins in table order; there are exactly 25. */
    public static List<SimulatedPlugin> all() {
        return PLUGINS;
    }

    /** The plugin with this name, compared without case. */
    public static Optional<SimulatedPlugin> find(String name) {
        return PLUGINS.stream().filter(plugin -> plugin.name().equalsIgnoreCase(name)).findFirst();
    }

    /** The plugin field of the query: {@code EssentialsX 2.21.0; LuckPerms 5.4.150; ...} in table order. */
    public static String queryList() {
        return PLUGINS.stream().map(plugin -> plugin.name() + " " + plugin.version())
                .reduce((a, b) -> a + "; " + b).orElse("");
    }

    /** A lower-case slug of the server name, used in placeholder links. */
    static String slug(String name) {
        return name.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9]+", "");
    }
}
