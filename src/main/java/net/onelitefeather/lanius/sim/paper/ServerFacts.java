package net.onelitefeather.lanius.sim.paper;

import net.minestom.server.MinecraftServer;

/**
 * The identity of the simulated Paper server: the values that the version text, the status and the query repeat.
 *
 * @param mcVersion  the Minecraft version name, for example {@code 1.21.11}
 * @param protocol   the protocol version of {@code mcVersion}
 * @param paperBuild the Paper build number shown by {@code /version}
 * @param commitHash the seven character commit hash shown by {@code /version}
 * @param serverName the name shown in the sidebar and the tab header
 */
public record ServerFacts(String mcVersion, int protocol, int paperBuild, String commitHash, String serverName) {

    public static ServerFacts defaults() {
        return new ServerFacts(MinecraftServer.VERSION_NAME, MinecraftServer.PROTOCOL_VERSION, 112, "3f9c2a1", "Lanius");
    }
}
