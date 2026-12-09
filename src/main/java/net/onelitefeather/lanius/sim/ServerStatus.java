package net.onelitefeather.lanius.sim;

import net.kyori.adventure.text.Component;
import net.minestom.server.ping.Status;
import net.minestom.server.utils.identity.NamedAndIdentified;
import net.onelitefeather.lanius.sim.paper.ServerFacts;
import net.onelitefeather.lanius.sim.population.FakeIdentity;

import java.util.List;

/** Builds the server list status of the simulated Paper server from the identity values. */
final class ServerStatus {

    private ServerStatus() {
    }

    /**
     * @param online the fake players plus the admitted real players
     * @param max    the displayed maximum, not the admission cap
     * @param sample the names shown in the player sample, already chosen
     */
    static Status build(ServerFacts facts, Component motd, byte[] favicon, int online, int max, List<String> sample) {
        List<NamedAndIdentified> entries = sample.stream()
                .map(name -> NamedAndIdentified.of(name, FakeIdentity.offlineUuid(name)))
                .toList();
        return Status.builder()
                .versionInfo(new Status.VersionInfo("Paper " + facts.mcVersion(), facts.protocol()))
                .description(motd)
                .favicon(favicon)
                .playerInfo(new Status.PlayerInfo(online, max, entries))
                .build();
    }
}
