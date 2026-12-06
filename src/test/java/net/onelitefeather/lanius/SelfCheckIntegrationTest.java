package net.onelitefeather.lanius;

import net.minestom.testing.Env;
import net.minestom.testing.EnvTest;
import net.onelitefeather.lanius.traffic.AcceptObserver;
import net.onelitefeather.lanius.traffic.CountingSelectorProvider;
import net.onelitefeather.lanius.traffic.SelfCheck;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.ServerSocket;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * The self-check over a real loopback socket, on the server socket Minestom opens. The observer is a static seam
 * (the JDK creates the provider without arguments), so it is reset after each test.
 */
@EnvTest
class SelfCheckIntegrationTest {

    @AfterEach
    void resetObserver() {
        CountingSelectorProvider.install(AcceptObserver.NONE);
    }

    @Test
    void selfCheckPassesWhenTheInstalledObserverCountsTheAcceptedSocket(Env env) throws IOException {
        HoneypotFixture fixture = new HoneypotFixture(env);
        CountingSelectorProvider.install(fixture.honeypot.accepts());
        InetSocketAddress bound = bindLoopback(env);

        SelfCheck.Verdict verdict = SelfCheck.run(bound);

        assertTrue(verdict.passed(), verdict.message());
        assertEquals(0, fixture.records().size(), "the self-check connection must write no record");
    }

    @Test
    void theSelfCheckConnectionIsNotExportedToTheCounter(Env env) throws IOException {
        HoneypotFixture fixture = new HoneypotFixture(env);
        CountingSelectorProvider.install(fixture.honeypot.accepts());
        InetSocketAddress bound = bindLoopback(env);
        SelfCheck.run(bound);

        for (int i = 0; i < 200; i++) {
            env.tick();
        }

        assertEquals(0L, fixture.counter("lanius.bytes"), "the self-check's bytes must not reach lanius.bytes");
    }

    @Test
    void withoutAnInstalledObserverTheSelfCheckFailsAndNamesTheByteCounting(Env env) throws IOException {
        InetSocketAddress bound = bindLoopback(env);

        SelfCheck.Verdict verdict = SelfCheck.run(bound);

        assertFalse(verdict.passed(), "counting that does not apply must make the check fail");
        assertTrue(verdict.message().contains("byte counting"), verdict.message());
    }

    /** Starts Minestom's socket server on a free loopback port, as MinecraftServer.start does. */
    private static InetSocketAddress bindLoopback(Env env) throws IOException {
        InetSocketAddress address = new InetSocketAddress(InetAddress.getLoopbackAddress(), freePort());
        env.process().server().init(address);
        env.process().server().start();
        return address;
    }

    private static int freePort() throws IOException {
        try (ServerSocket probe = new ServerSocket(0, 1, InetAddress.getLoopbackAddress())) {
            return probe.getLocalPort();
        }
    }
}
