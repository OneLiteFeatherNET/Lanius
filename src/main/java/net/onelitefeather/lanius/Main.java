package net.onelitefeather.lanius;

import io.opentelemetry.sdk.autoconfigure.AutoConfiguredOpenTelemetrySdk;
import net.minestom.server.MinecraftServer;
import net.onelitefeather.lanius.traffic.CountingSelectorProvider;
import net.onelitefeather.lanius.traffic.SelfCheck;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.UnknownHostException;
import java.time.Clock;
import java.util.UUID;

/** Entry point: reads the environment, starts the telemetry, the geo lookup and the Minestom server. */
public final class Main {

    private static final Logger LOG = LoggerFactory.getLogger(Main.class);

    private Main() {
    }

    public static void main(String[] args) {
        LaniusConfig config;
        try {
            config = LaniusConfig.from(System.getenv());
        } catch (IllegalArgumentException e) {
            System.err.println("lanius: " + e.getMessage());
            System.exit(2);
            return;
        }

        var otel = AutoConfiguredOpenTelemetrySdk.initialize().getOpenTelemetrySdk();
        Telemetry telemetry = new Telemetry(otel);
        EventLog log = new EventLog(otel.getLogsBridge().get(Telemetry.METER_NAME));
        GeoLookup geo = MaxMindGeoLookup.open(config.geoCountryDb(), config.geoAsnDb(), LOG::warn);

        MinecraftServer server = MinecraftServer.init();
        Honeypot honeypot = new Honeypot(server.process(), config, Clock.systemUTC(), UUID::randomUUID, telemetry, log, geo);
        honeypot.start();
        // Installed before the socket is opened, so that the first accepted connection is already counted.
        CountingSelectorProvider.install(honeypot.accepts());
        Runtime.getRuntime().addShutdownHook(new Thread(() -> Lifecycle.shutdown(honeypot::stop, telemetry), "lanius-shutdown"));

        server.start(config.bindHost(), config.bindPort());

        SelfCheck.Verdict verdict = SelfCheck.run(new InetSocketAddress(probeAddress(config.bindHost()), config.bindPort()));
        if (!verdict.passed()) {
            LOG.error("Refusing to start: {}", verdict.message());
            System.exit(3);
            return;
        }
        LOG.info("Lanius listening on {}:{} (geo enrichment: {})", config.bindHost(), config.bindPort(),
                geo == GeoLookup.NONE ? "off" : "on");
    }

    /** The self-check connects to the bound address; a wildcard bind is reached through loopback. */
    private static InetAddress probeAddress(String bindHost) {
        try {
            if (bindHost.isEmpty() || bindHost.equals("0.0.0.0") || bindHost.equals("::") || bindHost.equals("[::]")) {
                return InetAddress.getLoopbackAddress();
            }
            return InetAddress.getByName(bindHost);
        } catch (UnknownHostException e) {
            return InetAddress.getLoopbackAddress();
        }
    }
}
