package net.onelitefeather.lanius;

import io.opentelemetry.api.OpenTelemetry;
import io.opentelemetry.api.common.AttributeKey;
import io.opentelemetry.api.common.Attributes;
import io.opentelemetry.api.metrics.LongCounter;
import io.opentelemetry.api.metrics.Meter;
import io.opentelemetry.sdk.OpenTelemetrySdk;
import io.opentelemetry.sdk.common.CompletableResultCode;
import net.onelitefeather.lanius.sim.Interaction;

import java.time.Duration;
import java.util.concurrent.TimeUnit;
import java.util.function.IntSupplier;

/**
 * The counters and gauges of the telemetry contract. Attribute values are bounded; nothing identifying is ever a
 * label.
 */
final class Telemetry {

    static final String METER_NAME = "net.onelitefeather.lanius";

    private static final AttributeKey<String> INTENT = AttributeKey.stringKey("intent");
    private static final AttributeKey<String> PROTOCOL_VERSION = AttributeKey.stringKey("protocol_version");
    private static final AttributeKey<String> COUNTRY = AttributeKey.stringKey("country");
    private static final AttributeKey<String> BRAND = AttributeKey.stringKey("brand");
    private static final AttributeKey<String> COMMAND = AttributeKey.stringKey("command");
    private static final AttributeKey<String> KIND = AttributeKey.stringKey("kind");
    private static final AttributeKey<String> SOURCE = AttributeKey.stringKey("source");
    private static final AttributeKey<String> DIRECTION = AttributeKey.stringKey("direction");

    private final OpenTelemetry otel;
    private final LongCounter handshakes;
    private final LongCounter logins;
    private final LongCounter clientBrands;
    private final LongCounter commands;
    private final LongCounter chatMessages;
    private final LongCounter payloads;
    private final LongCounter bytes;
    private final LongCounter simulationInteractions;

    Telemetry(OpenTelemetry otel) {
        this.otel = otel;
        Meter meter = otel.getMeter(METER_NAME);
        this.handshakes = meter.counterBuilder("lanius.handshakes").build();
        this.logins = meter.counterBuilder("lanius.logins").build();
        this.clientBrands = meter.counterBuilder("lanius.client_brands").build();
        this.commands = meter.counterBuilder("lanius.commands").build();
        this.chatMessages = meter.counterBuilder("lanius.chat_messages").build();
        this.payloads = meter.counterBuilder("lanius.payloads").build();
        this.bytes = meter.counterBuilder("lanius.bytes").build();
        this.simulationInteractions = meter.counterBuilder("lanius.simulation_interactions").build();
    }

    /**
     * Registers the gauge {@code lanius.simulated_players}: each collection reads the number of fake players online.
     * Only the simulation calls this, so the series is absent while the simulation is off.
     */
    void simulatedPlayers(IntSupplier online) {
        otel.getMeter(METER_NAME).gaugeBuilder("lanius.simulated_players").ofLongs()
                .buildWithCallback(measurement -> measurement.record(online.getAsInt()));
    }

    /** Counts one simulation interaction; the only attribute is {@code kind}. */
    void interaction(Interaction kind) {
        simulationInteractions.add(1, Attributes.builder().put(KIND, kind.contractName()).build());
    }

    void handshake(String intent, int protocolVersion, String country) {
        handshake(intent, Integer.toString(protocolVersion), country);
    }

    /** The protocol label is a version number, or {@code legacy} for a legacy server list ping. */
    void handshake(String intent, String protocolLabel, String country) {
        handshakes.add(1, Attributes.builder()
                .put(INTENT, intent)
                .put(PROTOCOL_VERSION, protocolLabel)
                .put(COUNTRY, country)
                .build());
    }

    void login(String country) {
        logins.add(1, Attributes.builder().put(COUNTRY, country).build());
    }

    void clientBrand(String normalizedBrand) {
        clientBrands.add(1, Attributes.builder().put(BRAND, normalizedBrand).build());
    }

    void command(String normalizedCommand) {
        commands.add(1, Attributes.builder().put(COMMAND, normalizedCommand).build());
    }

    void chatMessage() {
        chatMessages.add(1);
    }

    void payload(PayloadKind kind, PayloadSource source) {
        payloads.add(1, Attributes.builder()
                .put(KIND, kind.contractName())
                .put(SOURCE, source.contractName())
                .build());
    }

    /** Adds the payload bytes of one session's delta. No unit is set, so the Mimir series is lanius_bytes_total. */
    void bytes(long inbound, long outbound) {
        if (inbound > 0) {
            bytes.add(inbound, Attributes.builder().put(DIRECTION, "in").build());
        }
        if (outbound > 0) {
            bytes.add(outbound, Attributes.builder().put(DIRECTION, "out").build());
        }
    }

    /** Pushes buffered metrics and log records; returns false if they did not leave within the timeout. */
    boolean flush(Duration timeout) {
        if (!(otel instanceof OpenTelemetrySdk sdk)) {
            return true;
        }
        CompletableResultCode metrics = sdk.getSdkMeterProvider().forceFlush();
        CompletableResultCode logs = sdk.getSdkLoggerProvider().forceFlush();
        return metrics.join(timeout.toMillis(), TimeUnit.MILLISECONDS).isSuccess()
                && logs.join(timeout.toMillis(), TimeUnit.MILLISECONDS).isSuccess();
    }
}
