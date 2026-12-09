package net.onelitefeather.lanius.sim;

import net.onelitefeather.lanius.sim.paper.PaperCommands;

import java.util.Locale;
import java.util.Optional;
import java.util.Set;

/**
 * The kinds of a bot's interaction with the simulation that are counted. The contract names are a closed set: the
 * telemetry emits no other value.
 */
public enum Interaction {
    MENTION("mention"),
    WHISPER("whisper"),
    REPLY("reply"),
    PLUGINS("plugins"),
    VERSION("version"),
    OP_COMMAND("op_command");

    private static final Set<String> PLUGINS_NAMES = Set.of("pl", "plugins");
    private static final Set<String> VERSION_NAMES = Set.of("ver", "version", "about", "icanhasbukkit");

    private final String contractName;

    Interaction(String contractName) {
        this.contractName = contractName;
    }

    /** The value of the {@code kind} attribute. */
    public String contractName() {
        return contractName;
    }

    /**
     * The kind of a command line, or empty when the command is not counted. The line may start with a slash, may be in
     * any case, may carry arguments and a namespace prefix; only the command name decides.
     */
    public static Optional<Interaction> ofCommand(String line) {
        String name = commandName(line);
        if (PLUGINS_NAMES.contains(name)) {
            return Optional.of(PLUGINS);
        }
        if (VERSION_NAMES.contains(name)) {
            return Optional.of(VERSION);
        }
        if (PaperCommands.OPERATOR_COMMANDS.contains(name) || PaperCommands.LUCKPERMS_COMMANDS.contains(name)) {
            return Optional.of(OP_COMMAND);
        }
        return Optional.empty();
    }

    /** The first token without a slash, in lower case, without a namespace prefix. */
    private static String commandName(String line) {
        String stripped = line == null ? "" : line.strip();
        if (stripped.startsWith("/")) {
            stripped = stripped.substring(1);
        }
        int space = stripped.indexOf(' ');
        String token = (space < 0 ? stripped : stripped.substring(0, space)).toLowerCase(Locale.ROOT);
        return token.substring(token.lastIndexOf(':') + 1);
    }
}
