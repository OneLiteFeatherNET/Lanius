package net.onelitefeather.lanius;

import io.opentelemetry.api.OpenTelemetry;
import io.opentelemetry.sdk.OpenTelemetrySdk;
import io.opentelemetry.sdk.metrics.SdkMeterProvider;
import io.opentelemetry.sdk.metrics.data.MetricData;
import io.opentelemetry.sdk.testing.exporter.InMemoryMetricReader;
import org.junit.jupiter.api.Test;

import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class TelemetryTest {

    private final InMemoryMetricReader reader = InMemoryMetricReader.create();
    private final Telemetry telemetry = new Telemetry(OpenTelemetrySdk.builder()
            .setMeterProvider(SdkMeterProvider.builder().registerMetricReader(reader).build())
            .build());

    @Test
    void exportsExactlySevenCountersWithContractNames() {
        recordOneOfEverything();

        assertEquals(Set.of("lanius.handshakes", "lanius.logins", "lanius.client_brands",
                "lanius.commands", "lanius.chat_messages", "lanius.payloads", "lanius.bytes"), metricNames());
    }

    @Test
    void bytesCounterHasNoUnitAndOnlyTheDirectionAttribute() {
        telemetry.bytes(3, 5);

        assertEquals(Set.of("direction"), attributeKeys("lanius.bytes"), "lanius.bytes must carry only direction");
        assertEquals(Set.of(""), units("lanius.bytes"), "lanius.bytes must have an empty unit");
    }

    @Test
    void bytesCounterSplitsTheTwoDirections() {
        telemetry.bytes(3, 5);

        assertEquals(3L, sum("lanius.bytes", "direction", "in"), "inbound bytes must be series direction=in");
        assertEquals(5L, sum("lanius.bytes", "direction", "out"), "outbound bytes must be series direction=out");
    }

    @Test
    void handshakeCounterCarriesIntentProtocolVersionAndCountry() {
        telemetry.handshake("status", 775, "DE");

        assertEquals(Set.of("intent", "protocol_version", "country"), attributeKeys("lanius.handshakes"));
        assertEquals(1L, sum("lanius.handshakes"));
    }

    @Test
    void chatCounterCarriesNoAttributes() {
        telemetry.chatMessage();

        assertEquals(Set.of(), attributeKeys("lanius.chat_messages"));
    }

    @Test
    void payloadCounterCarriesKindAndSource() {
        telemetry.payload(PayloadKind.JNDI, PayloadSource.USERNAME);

        assertEquals(Set.of("kind", "source"), attributeKeys("lanius.payloads"));
    }

    @Test
    void noCounterCarriesAnAddressUsernameSessionOrAsnAttribute() {
        recordOneOfEverything();

        Set<String> forbidden = Set.of("ip", "address", "client.address", "username", "session_id",
                "lanius.session_id", "asn", "geo.asn", "text");
        for (String name : metricNames()) {
            Set<String> keys = attributeKeys(name);
            assertTrue(keys.stream().noneMatch(forbidden::contains), name + " carries " + keys);
        }
    }

    @Test
    void eachCallIncrementsTheCounterOnce() {
        telemetry.command("op");
        telemetry.command("op");

        assertEquals(2L, sum("lanius.commands"));
    }

    private void recordOneOfEverything() {
        telemetry.handshake("login", 775, "unknown");
        telemetry.login("DE");
        telemetry.clientBrand("vanilla");
        telemetry.command("pl");
        telemetry.chatMessage();
        telemetry.payload(PayloadKind.URL, PayloadSource.CHAT);
        telemetry.bytes(1, 1);
    }

    private Set<String> units(String metric) {
        return reader.collectAllMetrics().stream()
                .filter(m -> m.getName().equals(metric))
                .map(MetricData::getUnit)
                .collect(Collectors.toSet());
    }

    private long sum(String metric, String key, String value) {
        return reader.collectAllMetrics().stream()
                .filter(m -> m.getName().equals(metric))
                .flatMap(m -> m.getLongSumData().getPoints().stream())
                .filter(p -> value.equals(p.getAttributes().get(io.opentelemetry.api.common.AttributeKey.stringKey(key))))
                .mapToLong(p -> p.getValue())
                .sum();
    }

    private Set<String> metricNames() {
        return reader.collectAllMetrics().stream().map(MetricData::getName).collect(Collectors.toSet());
    }

    private Set<String> attributeKeys(String metric) {
        return reader.collectAllMetrics().stream()
                .filter(m -> m.getName().equals(metric))
                .flatMap(m -> m.getLongSumData().getPoints().stream())
                .flatMap(p -> p.getAttributes().asMap().keySet().stream())
                .map(io.opentelemetry.api.common.AttributeKey::getKey)
                .collect(Collectors.toSet());
    }

    private long sum(String metric) {
        return reader.collectAllMetrics().stream()
                .filter(m -> m.getName().equals(metric))
                .flatMap(m -> m.getLongSumData().getPoints().stream())
                .mapToLong(p -> p.getValue())
                .sum();
    }
}
