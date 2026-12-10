package net.onelitefeather.lanius;

import net.minestom.server.coordinate.Pos;
import net.minestom.server.network.packet.client.common.ClientPluginMessagePacket;
import net.minestom.server.network.packet.server.common.PluginMessagePacket;
import net.minestom.server.network.player.GameProfile;
import net.minestom.testing.Collector;
import net.minestom.testing.Env;
import net.minestom.testing.EnvTest;
import net.minestom.testing.TestConnection;
import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** The plugin channels of the simulated Paper server: what it registers after login, and what it ignores. */
@EnvTest
class ChannelRegistrationTest {

    private static final Pos SPAWN = new Pos(0, 64, 0);
    private static final String BRAND = "minecraft:brand";
    private static final String REGISTER = "minecraft:register";

    @Test
    void registerMessageFollowsTheBrandAndListsOnlyWorldEditCui(Env env) {
        HoneypotFixture fixture = new HoneypotFixture(env, simulated(), GeoLookup.NONE);
        TestConnection connection = env.createConnection(profile("Channel_01"));
        Collector<PluginMessagePacket> sent = connection.trackIncoming(PluginMessagePacket.class);

        connection.connect(fixture.honeypot.simulation().lobbyInstance(), SPAWN);

        List<PluginMessagePacket> messages = sent.collect();
        int brand = indexOf(messages, BRAND);
        int register = indexOf(messages, REGISTER);
        assertTrue(brand >= 0, "the brand is sent after login: " + channels(messages));
        assertTrue(register > brand, "the register message follows the brand: " + channels(messages));
        assertArrayEquals("worldedit:cui".getBytes(StandardCharsets.UTF_8), messages.get(register).data(),
                "the register payload is the WorldEdit channel alone");
    }

    @Test
    void aPluginMessageOnAnotherChannelIsNotRecordedAndNotAnswered(Env env) {
        HoneypotFixture fixture = new HoneypotFixture(env, simulated(), GeoLookup.NONE);
        TestConnection connection = env.createConnection(profile("Channel_02"));
        Collector<PluginMessagePacket> sent = connection.trackIncoming(PluginMessagePacket.class);
        var visitor = connection.connect(fixture.honeypot.simulation().lobbyInstance(), SPAWN);
        int before = sent.collect().size();

        env.process().packetListener().processClientPacket(
                new ClientPluginMessagePacket("worldedit:cui", new byte[] {0x01, 0x02}), visitor.getPlayerConnection());

        assertTrue(fixture.records("client_brand").isEmpty(), "a non-brand channel writes no client_brand record");
        assertTrue(fixture.records("payload").isEmpty(), "its payload is not evaluated");
        assertEquals(before, sent.collect().size(), "the server does not answer a plugin message");
    }

    @Test
    void theBrandChannelStillWritesOneClientBrandRecord(Env env) {
        HoneypotFixture fixture = new HoneypotFixture(env, simulated(), GeoLookup.NONE);
        TestConnection connection = env.createConnection(profile("Channel_03"));
        var visitor = connection.connect(fixture.honeypot.simulation().lobbyInstance(), SPAWN);

        env.process().packetListener().processClientPacket(
                new ClientPluginMessagePacket(BRAND, withLengthPrefix("vanilla")), visitor.getPlayerConnection());

        assertEquals(1, fixture.records("client_brand").size(), "the brand is recorded once, as before");
    }

    private static byte[] withLengthPrefix(String text) {
        byte[] body = text.getBytes(StandardCharsets.UTF_8);
        byte[] payload = new byte[body.length + 1];
        payload[0] = (byte) body.length;
        System.arraycopy(body, 0, payload, 1, body.length);
        return payload;
    }

    private static int indexOf(List<PluginMessagePacket> messages, String channel) {
        for (int i = 0; i < messages.size(); i++) {
            if (messages.get(i).channel().equals(channel)) {
                return i;
            }
        }
        return -1;
    }

    private static List<String> channels(List<PluginMessagePacket> messages) {
        return messages.stream().map(PluginMessagePacket::channel).toList();
    }

    private static GameProfile profile(String name) {
        return new GameProfile(UUID.nameUUIDFromBytes(name.getBytes(StandardCharsets.UTF_8)), name);
    }

    private static LaniusConfig simulated() {
        return LaniusConfig.from(Map.of("LANIUS_FAKE_SEED", "7"));
    }
}
