package net.onelitefeather.lanius.sim;

import net.onelitefeather.lanius.sim.paper.PaperCommands;
import org.junit.jupiter.api.Test;

import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** A pure mapping from a command line to its interaction kind: no server and no clock. */
class InteractionTest {

    @Test
    void plAndPluginsMapToPlugins() {
        assertEquals(Optional.of(Interaction.PLUGINS), Interaction.ofCommand("pl"), "/pl is the plugins kind");
        assertEquals(Optional.of(Interaction.PLUGINS), Interaction.ofCommand("plugins"), "/plugins is the plugins kind");
    }

    @Test
    void namespacedPluginsCommandsMapToPlugins() {
        assertEquals(Optional.of(Interaction.PLUGINS), Interaction.ofCommand("bukkit:pl"), "bukkit:pl is the plugins kind");
        assertEquals(Optional.of(Interaction.PLUGINS), Interaction.ofCommand("minecraft:plugins"),
                "minecraft:plugins is the plugins kind");
    }

    @Test
    void leadingSlashAndUpperCaseAreIgnoredForPlugins() {
        assertEquals(Optional.of(Interaction.PLUGINS), Interaction.ofCommand("/PL"), "/PL is the plugins kind");
    }

    @Test
    void versionNamesMapToVersion() {
        for (String name : new String[] {"version", "ver", "about", "icanhasbukkit"}) {
            assertEquals(Optional.of(Interaction.VERSION), Interaction.ofCommand(name), name + " is the version kind");
        }
    }

    @Test
    void namespacedVersionCommandsMapToVersion() {
        assertEquals(Optional.of(Interaction.VERSION), Interaction.ofCommand("bukkit:version"),
                "bukkit:version is the version kind");
        assertEquals(Optional.of(Interaction.VERSION), Interaction.ofCommand("paper:ver"), "paper:ver is the version kind");
    }

    @Test
    void versionWithAPluginArgumentIsOneVersionInteraction() {
        assertEquals(Optional.of(Interaction.VERSION), Interaction.ofCommand("version Paper"),
                "the argument does not change the kind");
    }

    @Test
    void everyOperatorCommandMapsToOpCommand() {
        for (String name : PaperCommands.OPERATOR_COMMANDS) {
            assertEquals(Optional.of(Interaction.OP_COMMAND), Interaction.ofCommand(name),
                    name + " is an operator command kind");
        }
    }

    @Test
    void everyLuckPermsCommandMapsToOpCommand() {
        for (String name : PaperCommands.LUCKPERMS_COMMANDS) {
            assertEquals(Optional.of(Interaction.OP_COMMAND), Interaction.ofCommand(name),
                    name + " is a LuckPerms command kind");
        }
    }

    @Test
    void unlistedCommandsMapToNothing() {
        for (String name : new String[] {"help", "list", "msg", "login", "register", "spawn"}) {
            assertFalse(Interaction.ofCommand(name).isPresent(), name + " is not an interaction kind");
        }
    }

    @Test
    void loginAndRegisterAreNeverCounted() {
        assertTrue(Interaction.ofCommand("login hunter2").isEmpty(), "/login is not counted");
        assertTrue(Interaction.ofCommand("register hunter2 hunter2").isEmpty(), "/register is not counted");
    }

    @Test
    void contractNamesAreTheSixValuesInTheFixedOrder() {
        Interaction[] kinds = Interaction.values();
        assertEquals(6, kinds.length, "the closed set has six kinds");
        assertEquals("mention", kinds[0].contractName(), "first kind");
        assertEquals("whisper", kinds[1].contractName(), "second kind");
        assertEquals("reply", kinds[2].contractName(), "third kind");
        assertEquals("plugins", kinds[3].contractName(), "fourth kind");
        assertEquals("version", kinds[4].contractName(), "fifth kind");
        assertEquals("op_command", kinds[5].contractName(), "sixth kind");
    }
}
