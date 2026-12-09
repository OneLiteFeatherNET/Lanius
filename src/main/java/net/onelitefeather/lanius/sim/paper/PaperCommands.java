package net.onelitefeather.lanius.sim.paper;

import net.kyori.adventure.text.Component;
import net.minestom.server.command.CommandManager;
import net.minestom.server.command.CommandSender;
import net.minestom.server.command.builder.Command;
import net.minestom.server.command.builder.arguments.number.ArgumentInteger;
import net.minestom.server.command.builder.arguments.ArgumentStringArray;
import net.minestom.server.command.builder.arguments.ArgumentWord;
import net.minestom.server.entity.Player;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.function.Consumer;
import java.util.function.Supplier;
import java.util.random.RandomGenerator;

/**
 * Registers the commands of a simulated Paper network on a Minestom {@link CommandManager}.
 *
 * <p>Visitors are never operators. The operator commands are registered with a condition that is false for them, so
 * the command tree sent to the client does not list them, and typing them gives the unknown-command reply, as Paper
 * does. {@code /lp} and {@code /luckperms} are the exception: they are listed and answer no permission, as LuckPerms
 * does for a player without its permissions.
 */
public final class PaperCommands {

    /** Where private messages go; the integrator decides whether a fake player answers. */
    public interface WhisperSink {
        void whisper(Player from, String target, String text);

        void reply(Player from, String text);
    }

    /** The permission level from which a player may run operator commands. Visitors have level 0. */
    static final int OPERATOR_LEVEL = 2;

    public static final List<String> OPERATOR_COMMANDS = List.of(
            "op", "deop", "gamemode", "gm", "gmc", "gms", "give", "stop", "reload", "rl", "ban", "kick", "kill", "tp",
            "whitelist", "fly", "god", "vanish", "v", "sudo", "plugman");

    public static final List<String> LUCKPERMS_COMMANDS = List.of("lp", "luckperms");

    private final ServerFacts facts;
    private final Supplier<RosterView> roster;
    private final Consumer<Player> teleportToSpawn;
    private final WhisperSink whisper;
    private final RandomGenerator random;

    public PaperCommands(ServerFacts facts, Supplier<RosterView> roster, Consumer<Player> teleportToSpawn,
                         WhisperSink whisper, RandomGenerator random) {
        this.facts = facts;
        this.roster = roster;
        this.teleportToSpawn = teleportToSpawn;
        this.whisper = whisper;
        this.random = random;
    }

    /** Registers every command and the unknown-command callback on the given manager. */
    public void register(CommandManager manager) {
        manager.setUnknownCommandCallback((sender, input) -> sender.sendMessage(PaperTexts.unknownCommand(input)));
        manager.register(visitorCommands());
        manager.register(pluginCommands());
        manager.register(luckPermsCommands());
        manager.register(operatorCommands());
    }

    /**
     * The condition of the hidden commands. The client's command tree is built with a null input, so these commands
     * are listed only for operators. A typed command has its input, so the executor runs and answers as the plugin
     * does, and a visitor never reaches anything else.
     */
    static boolean reachable(CommandSender sender, String input) {
        return input != null || isOperator(sender);
    }

    /** Whether the sender may run operator commands. Visitors never may. */
    static boolean isOperator(CommandSender sender) {
        return sender instanceof Player player && player.getPermissionLevel() >= OPERATOR_LEVEL;
    }

    private Command version() {
        Command command = new Command("version", "ver", "about", "icanhasbukkit", "bukkit:version", "bukkit:ver",
                "bukkit:about", "paper:version", "paper:ver");
        ArgumentWord plugin = new ArgumentWord("plugin");
        command.setDefaultExecutor((sender, context) -> sender.sendMessage(PaperTexts.version(facts)));
        command.addSyntax((sender, context) -> {
            String name = context.get(plugin);
            sender.sendMessage(PaperTexts.pluginVersion(name).orElseGet(() -> PaperTexts.noSuchPlugin(name)));
        }, plugin);
        return command;
    }

    private Command plugins() {
        Command command = new Command("plugins", "pl", "bukkit:plugins", "bukkit:pl");
        command.setDefaultExecutor((sender, context) -> sender.sendMessage(PaperTexts.plugins()));
        return command;
    }

    private Command help() {
        Command command = new Command("help", "?", "bukkit:help", "minecraft:help");
        ArgumentInteger page = new ArgumentInteger("page");
        command.setDefaultExecutor((sender, context) -> sender.sendMessage(PaperTexts.help(1)));
        command.addSyntax((sender, context) -> sender.sendMessage(PaperTexts.help(context.get(page))), page);
        return command;
    }

    private Command tps() {
        Command command = new Command("tps", "paper:tps");
        command.setDefaultExecutor((sender, context) -> sender.sendMessage(PaperTexts.tps(random)));
        return command;
    }

    private Command list() {
        Command command = new Command("list", "who", "online", "minecraft:list");
        command.setDefaultExecutor((sender, context) -> sender.sendMessage(PaperTexts.list(roster.get())));
        return command;
    }

    private Command ping() {
        Command command = new Command("ping");
        command.setDefaultExecutor((sender, context) -> {
            if (sender instanceof Player player) {
                sender.sendMessage(PaperTexts.ping(player.getLatency()));
            }
        });
        return command;
    }

    private Command spawn() {
        Command command = new Command("spawn", "hub", "lobby", "essentials:spawn", "essentials:espawn");
        command.setDefaultExecutor((sender, context) -> {
            if (sender instanceof Player player) {
                teleportToSpawn.accept(player);
                sender.sendMessage(PaperTexts.teleporting());
            }
        });
        return command;
    }

    private Command[] visitorCommands() {
        return new Command[] {
                version(), plugins(), help(), tps(), list(), ping(), spawn(), tpa(), tpaccept(), tpdeny(), home(),
                homes(), sethome(), warp(), msg(), reply(), me(), vote(), rules()
        };
    }

    private Command[] pluginCommands() {
        return SimulatedPlugin.all().stream()
                .flatMap(plugin -> plugin.commands().stream().map(spec -> pluginCommand(plugin, spec)))
                .toArray(Command[]::new);
    }

    private Command pluginCommand(SimulatedPlugin plugin, SimulatedPlugin.PluginCommand spec) {
        String namespace = plugin.name().toLowerCase(Locale.ROOT) + ":";
        List<String> names = new ArrayList<>();
        names.add(spec.name());
        names.addAll(spec.aliases());
        for (String name : List.copyOf(names)) {
            names.add(namespace + name);
        }
        Command command = new Command(spec.name(), names.stream().skip(1).toArray(String[]::new));
        switch (spec.access()) {
            case PLAYER -> {
                command.setDefaultExecutor((sender, context) -> sender.sendMessage(
                        Component.text(spec.reply().apply(facts))));
                ArgumentStringArray args = new ArgumentStringArray("args");
                command.addSyntax((sender, context) -> sender.sendMessage(
                        Component.text(spec.reply().apply(facts))), args);
            }
            case HIDDEN -> {
                command.setCondition(PaperCommands::reachable);
                command.setDefaultExecutor((sender, context) -> sender.sendMessage(
                        spec.denial() != null ? Component.text(spec.denial())
                                : PaperTexts.unknownCommand(context.getInput())));
            }
            case AUTH -> {
                // Login handling stays in the honeypot: no executor, so no argument is read or logged here.
            }
        }
        return command;
    }

    private Command[] luckPermsCommands() {
        return LUCKPERMS_COMMANDS.stream().map(name -> {
            Command command = new Command(name);
            command.setDefaultExecutor((sender, context) -> sender.sendMessage(PaperTexts.noPermission()));
            return command;
        }).toArray(Command[]::new);
    }

    private Command tpa() {
        Command command = new Command("tpa", "essentials:tpa", "essentials:etpa");
        ArgumentWord target = new ArgumentWord("player");
        command.addSyntax((sender, context) -> {
            String name = context.get(target);
            sender.sendMessage(PaperTexts.tpa(name, isOnline(name)));
        }, target);
        command.setDefaultExecutor((sender, context) -> sender.sendMessage(PaperTexts.noPendingTeleport()));
        return command;
    }

    private Command tpaccept() {
        Command command = new Command("tpaccept", "essentials:tpaccept", "essentials:etpaccept");
        command.setDefaultExecutor((sender, context) -> sender.sendMessage(PaperTexts.noPendingTeleport()));
        return command;
    }

    private Command tpdeny() {
        Command command = new Command("tpdeny", "essentials:tpdeny", "essentials:etpdeny");
        command.setDefaultExecutor((sender, context) -> sender.sendMessage(PaperTexts.noPendingTeleport()));
        return command;
    }

    private Command home() {
        Command command = new Command("home", "essentials:home", "essentials:ehome");
        command.setDefaultExecutor((sender, context) -> sender.sendMessage(PaperTexts.homeNotSet()));
        return command;
    }

    private Command homes() {
        Command command = new Command("homes", "essentials:homes", "essentials:ehomes");
        command.setDefaultExecutor((sender, context) -> sender.sendMessage(PaperTexts.noHomes()));
        return command;
    }

    private Command sethome() {
        Command command = new Command("sethome", "essentials:sethome", "essentials:esethome");
        ArgumentWord name = new ArgumentWord("name");
        command.addSyntax((sender, context) -> sender.sendMessage(PaperTexts.sethome(context.get(name))), name);
        command.setDefaultExecutor((sender, context) -> sender.sendMessage(PaperTexts.sethome("home")));
        return command;
    }

    private Command warp() {
        Command command = new Command("warp", "warps", "essentials:warp", "essentials:ewarp", "essentials:warps");
        ArgumentWord name = new ArgumentWord("name");
        command.setDefaultExecutor((sender, context) -> sender.sendMessage(PaperTexts.warps()));
        command.addSyntax((sender, context) -> {
            String warp = context.get(name);
            if (PaperTexts.WARPS.contains(warp.toLowerCase(Locale.ROOT))) {
                if (sender instanceof Player player) {
                    teleportToSpawn.accept(player);
                }
                sender.sendMessage(PaperTexts.teleporting());
            } else {
                sender.sendMessage(PaperTexts.warpMissing(warp));
            }
        }, name);
        return command;
    }

    private Command msg() {
        Command command = new Command("msg", "tell", "w", "whisper", "m", "minecraft:msg", "minecraft:tell",
                "minecraft:w", "essentials:msg", "essentials:emsg");
        ArgumentWord target = new ArgumentWord("player");
        ArgumentStringArray text = new ArgumentStringArray("message");
        command.addSyntax((sender, context) -> {
            if (sender instanceof Player player) {
                whisper.whisper(player, context.get(target), join(context.get(text)));
            }
        }, target, text);
        return command;
    }

    private Command reply() {
        Command command = new Command("r", "reply", "essentials:r", "essentials:er");
        ArgumentStringArray text = new ArgumentStringArray("message");
        command.addSyntax((sender, context) -> {
            if (sender instanceof Player player) {
                whisper.reply(player, join(context.get(text)));
            }
        }, text);
        return command;
    }

    private Command me() {
        Command command = new Command("me", "minecraft:me");
        ArgumentStringArray text = new ArgumentStringArray("action");
        command.addSyntax((sender, context) -> {
            if (sender instanceof Player player) {
                sender.sendMessage(PaperTexts.action(player.getUsername(), join(context.get(text))));
            }
        }, text);
        return command;
    }

    private Command vote() {
        Command command = new Command("vote");
        command.setDefaultExecutor((sender, context) -> sender.sendMessage(PaperTexts.vote()));
        return command;
    }

    private Command rules() {
        Command command = new Command("rules");
        command.setDefaultExecutor((sender, context) -> sender.sendMessage(PaperTexts.rules()));
        return command;
    }

    private Command[] operatorCommands() {
        return OPERATOR_COMMANDS.stream().map(name -> {
            Command command = new Command(name);
            command.setCondition(PaperCommands::reachable);
            command.setDefaultExecutor((sender, context) ->
                    sender.sendMessage(PaperTexts.unknownCommand(context.getInput())));
            return command;
        }).toArray(Command[]::new);
    }

    private boolean isOnline(String name) {
        return roster.get().entries().stream().anyMatch(entry -> entry.name().equalsIgnoreCase(name));
    }

    private static String join(String[] words) {
        return String.join(" ", words);
    }
}
