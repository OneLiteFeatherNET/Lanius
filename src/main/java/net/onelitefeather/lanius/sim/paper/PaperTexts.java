package net.onelitefeather.lanius.sim.paper;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.TextComponent;
import net.kyori.adventure.text.event.HoverEvent;
import net.kyori.adventure.text.format.NamedTextColor;
import net.onelitefeather.lanius.sim.paper.RosterView.RosterEntry;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.random.RandomGenerator;

/**
 * The replies of the simulated Paper and EssentialsX commands. Every function is pure: the same inputs give the same
 * text, and nothing here reads the clock or the server.
 */
public final class PaperTexts {

    /** The build date printed by {@code /version}; fixed so that the text does not change between calls. */
    static final String BUILD_DATE = "2026-10-07T12:00:00Z";

    static final List<String> WARPS = List.of("lobby", "city", "shop", "pvp", "farm", "minigames");

    private static final int LIST_LINE_LIMIT = 240;
    private static final int HELP_PAGE_SIZE = 8;
    private static final List<String> HELP_LINES = List.of(
            "/version - Show the server version",
            "/plugins - List the server plugins",
            "/list - Show the online players",
            "/tps - Show the server tick rate",
            "/ping - Show your latency",
            "/spawn - Teleport to the spawn",
            "/tpa <player> - Ask a player to teleport to you",
            "/home - Teleport to your home",
            "/sethome [name] - Set your home",
            "/warp [name] - Show or use a warp",
            "/msg <player> <message> - Send a private message",
            "/r <message> - Reply to the last private message",
            "/me <action> - Describe an action",
            "/vote - Vote for the server",
            "/discord - Join the Discord",
            "/rules - Show the server rules");

    private PaperTexts() {
    }

    /** {@code /version}, {@code /ver}, {@code /about}, {@code /icanhasbukkit}. */
    public static Component version(ServerFacts facts) {
        return Component.text("This server is running Paper version " + facts.mcVersion() + "-"
                + facts.paperBuild() + "-main@" + facts.commitHash() + " (" + BUILD_DATE + ") "
                + "(Implementing API version " + facts.mcVersion() + "-R0.1-SNAPSHOT)");
    }

    /**
     * {@code /plugins}, {@code /pl}: the Paper plugins first, then the Bukkit plugins, both as green comma-separated
     * names. Hovering a name shows its version.
     */
    public static Component plugins() {
        List<SimulatedPlugin> all = SimulatedPlugin.all();
        return Component.text()
                .append(Component.text("Server Plugins (" + all.size() + "):"))
                .append(Component.newline())
                .append(Component.text("Paper Plugins:"))
                .append(Component.newline())
                .append(pluginNames(all.stream().filter(SimulatedPlugin::paperPlugin).toList()))
                .append(Component.newline())
                .append(Component.text("Bukkit Plugins:"))
                .append(Component.newline())
                .append(pluginNames(all.stream().filter(plugin -> !plugin.paperPlugin()).toList()))
                .build();
    }

    private static Component pluginNames(List<SimulatedPlugin> plugins) {
        TextComponent.Builder builder = Component.text();
        for (int i = 0; i < plugins.size(); i++) {
            SimulatedPlugin plugin = plugins.get(i);
            if (i > 0) {
                builder.append(Component.text(", ", NamedTextColor.GREEN));
            }
            builder.append(Component.text(plugin.name(), NamedTextColor.GREEN)
                    .hoverEvent(HoverEvent.showText(Component.text(plugin.name() + " " + plugin.version()))));
        }
        return builder.build();
    }

    /**
     * {@code /version <plugin>}: the Bukkit form, or empty when no plugin has that name.
     */
    public static Optional<Component> pluginVersion(String name) {
        return SimulatedPlugin.find(name).map(plugin -> Component.text()
                .append(Component.text(plugin.name() + " version " + plugin.version()))
                .append(Component.newline())
                .append(Component.text("Description: " + plugin.description()))
                .append(Component.newline())
                .append(Component.text("Website: " + plugin.website()))
                .append(Component.newline())
                .append(Component.text("Author(s): " + String.join(", ", plugin.authors())))
                .build());
    }

    /** {@code /version <name>} for a name that is no plugin. */
    public static Component noSuchPlugin(String name) {
        return Component.text("This server has no plugin named \"" + name + "\"", NamedTextColor.RED);
    }

    /** {@code /tps}: three values between 19.85 and 20.0, rounded to two decimals. */
    public static Component tps(RandomGenerator random) {
        String one = tpsValue(random);
        String five = tpsValue(random);
        String fifteen = tpsValue(random);
        return Component.text("TPS from last 1m, 5m, 15m: " + one + ", " + five + ", " + fifteen,
                NamedTextColor.GREEN);
    }

    static String tpsValue(RandomGenerator random) {
        double raw = 19.85 + random.nextDouble() * 0.15;
        double rounded = Math.min(20.0, Math.round(raw * 100) / 100.0);
        return Double.toString(rounded);
    }

    /**
     * {@code /list}: the count line, then one line per group with staff groups first. The count is
     * {@link RosterView#online()}; a long group line is cut and says how many names it leaves out.
     */
    public static Component list(RosterView roster) {
        TextComponent.Builder builder = Component.text()
                .append(Component.text("There are " + roster.online() + " out of maximum " + roster.max()
                        + " players online."));
        Map<String, List<RosterEntry>> groups = new LinkedHashMap<>();
        roster.entries().stream()
                .sorted((a, b) -> Boolean.compare(b.staff(), a.staff()))
                .forEach(entry -> groups.computeIfAbsent(entry.rankPrefix(), key -> new ArrayList<>()).add(entry));
        for (List<RosterEntry> group : groups.values()) {
            RosterEntry first = group.get(0);
            builder.append(Component.newline()).append(groupLine(first.rankPrefix(), first.rankColor(), group));
        }
        return builder.build();
    }

    private static Component groupLine(String rank, NamedTextColor color, List<RosterEntry> group) {
        StringBuilder names = new StringBuilder();
        int shown = 0;
        for (RosterEntry entry : group) {
            String name = entry.afk() ? entry.name() + " [AFK]" : entry.name();
            String separator = shown == 0 ? "" : ", ";
            if (names.length() + separator.length() + name.length() > LIST_LINE_LIMIT) {
                break;
            }
            names.append(separator).append(name);
            shown++;
        }
        if (shown < group.size()) {
            names.append(", and ").append(group.size() - shown).append(" more");
        }
        return Component.text()
                .append(Component.text(rank + ": ", color))
                .append(Component.text(names.toString()))
                .build();
    }

    /** {@code /ping}: the visitor's own latency. */
    public static Component ping(int ms) {
        return Component.text("Pong! Your ping is " + ms + " ms.");
    }

    /** {@code /help [page]} and {@code /?}: the page is clamped to the pages that exist. */
    public static Component help(int page) {
        int pages = (HELP_LINES.size() + HELP_PAGE_SIZE - 1) / HELP_PAGE_SIZE;
        int current = Math.max(1, Math.min(page, pages));
        TextComponent.Builder builder = Component.text()
                .append(Component.text("--- Showing help page " + current + " of " + pages + " (/help <page>) ---",
                        NamedTextColor.GOLD));
        int from = (current - 1) * HELP_PAGE_SIZE;
        int to = Math.min(HELP_LINES.size(), from + HELP_PAGE_SIZE);
        for (String line : HELP_LINES.subList(from, to)) {
            builder.append(Component.newline()).append(Component.text(line));
        }
        return builder.build();
    }

    /**
     * The Brigadier reply to an unknown command. The label is the input as typed, without the slash; it is shown as
     * plain text, so formatting codes in it stay visible as text.
     */
    public static Component unknownCommand(String label) {
        String shown = label.length() > 256 ? label.substring(0, 256) : label;
        return Component.text()
                .append(Component.text("Unknown or incomplete command, see below for error", NamedTextColor.RED))
                .append(Component.newline())
                .append(Component.text("/" + shown + "<--[HERE]", NamedTextColor.RED))
                .build();
    }

    /** The reply of Paper to a command the visitor may not run, and of LuckPerms to {@code /lp}. */
    public static Component noPermission() {
        return Component.text("I'm sorry, but you do not have permission to perform this command. "
                + "Please contact the server administrators if you believe that this is in error.",
                NamedTextColor.RED);
    }

    /** {@code /spawn}, {@code /hub}, {@code /lobby}, {@code /l}. */
    public static Component teleporting() {
        return Component.text("Teleporting...");
    }

    /** {@code /tpa <name>}: the request is sent when the target is online, otherwise EssentialsX reports it. */
    public static Component tpa(String target, boolean online) {
        return online ? Component.text("Request sent to " + target + ".")
                : Component.text("Error: Player not found.", NamedTextColor.RED);
    }

    /** {@code /tpaccept} and {@code /tpdeny} without a pending request. */
    public static Component noPendingTeleport() {
        return Component.text("You do not have any pending teleport requests.", NamedTextColor.RED);
    }

    /** {@code /home} for a visitor who has no home. */
    public static Component homeNotSet() {
        return Component.text("You do not have a home set.", NamedTextColor.RED);
    }

    /** {@code /homes}: a visitor has no homes. */
    public static Component noHomes() {
        return Component.text("You do not have any homes set.");
    }

    /** {@code /sethome [name]}, answered in German like the rest of the network. */
    public static Component sethome(String name) {
        return Component.text("Zuhause \"" + name + "\" wurde gesetzt.");
    }

    /** {@code /warp} without a name: the list of warps. */
    public static Component warps() {
        return Component.text("Warps: " + String.join(", ", WARPS));
    }

    /** {@code /warp <name>} for a name that is not listed. */
    public static Component warpMissing(String name) {
        return Component.text("Warp \"" + name.toLowerCase(Locale.ROOT) + "\" does not exist.", NamedTextColor.RED);
    }

    /** {@code /me <text>}: the action as the other players would read it. */
    public static Component action(String name, String text) {
        return Component.text("* " + name + " " + text);
    }

    /** {@code /vote}: fake vote links on reserved domains. */
    public static Component vote() {
        return Component.text()
                .append(Component.text("Vote for the server:", NamedTextColor.GOLD))
                .append(Component.newline())
                .append(Component.text("1. https://vote1.feathercraft.example"))
                .append(Component.newline())
                .append(Component.text("2. https://vote2.feathercraft.example"))
                .append(Component.newline())
                .append(Component.text("3. https://vote3.feathercraft.example"))
                .build();
    }

    /** {@code /rules}: the rules of the network in German. */
    public static Component rules() {
        return Component.text()
                .append(Component.text("Regeln", NamedTextColor.GOLD))
                .append(Component.newline())
                .append(Component.text("1. Sei respektvoll gegenüber allen Spielern."))
                .append(Component.newline())
                .append(Component.text("2. Keine Beleidigungen, Werbung oder Spam im Chat."))
                .append(Component.newline())
                .append(Component.text("3. Keine Cheat-Clients oder Exploits."))
                .append(Component.newline())
                .append(Component.text("4. Den Anweisungen des Teams ist Folge zu leisten."))
                .build();
    }
}
