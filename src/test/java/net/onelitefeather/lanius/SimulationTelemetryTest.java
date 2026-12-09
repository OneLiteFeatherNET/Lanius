package net.onelitefeather.lanius;

import io.opentelemetry.api.common.AttributeKey;
import io.opentelemetry.api.common.Attributes;
import io.opentelemetry.sdk.OpenTelemetrySdk;
import io.opentelemetry.sdk.logs.SdkLoggerProvider;
import io.opentelemetry.sdk.logs.export.SimpleLogRecordProcessor;
import io.opentelemetry.sdk.metrics.SdkMeterProvider;
import io.opentelemetry.sdk.metrics.data.MetricData;
import io.opentelemetry.sdk.metrics.data.MetricDataType;
import io.opentelemetry.sdk.testing.exporter.InMemoryLogRecordExporter;
import io.opentelemetry.sdk.testing.exporter.InMemoryMetricReader;
import net.onelitefeather.lanius.sim.Interaction;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** One SDK and one in-memory reader per test: nothing is shared between tests. */
class SimulationTelemetryTest {

    private static final String GAUGE = "lanius.simulated_players";
    private static final String COUNTER = "lanius.simulation_interactions";

    private final InMemoryMetricReader metrics = InMemoryMetricReader.create();
    private final InMemoryLogRecordExporter logs = InMemoryLogRecordExporter.create();
    private final Telemetry telemetry = new Telemetry(OpenTelemetrySdk.builder()
            .setLoggerProvider(SdkLoggerProvider.builder()
                    .addLogRecordProcessor(SimpleLogRecordProcessor.create(logs))
                    .build())
            .setMeterProvider(SdkMeterProvider.builder().registerMetricReader(metrics).build())
            .build());

    @Test
    void gaugeReportsTheSupplierValueAtCollection() {
        int[] online = {12};
        telemetry.simulatedPlayers(() -> online[0]);

        assertEquals(12L, gaugeValue(), "the gauge reads the supplier when it is collected");
    }

    @Test
    void gaugeReportsTheNewValueAfterTheSupplierChanges() {
        int[] online = {12};
        telemetry.simulatedPlayers(() -> online[0]);
        online[0] = 47;

        assertEquals(47L, gaugeValue(), "the next collection sees the changed population");
    }

    @Test
    void gaugeCarriesNoAttributes() {
        telemetry.simulatedPlayers(() -> 3);

        assertEquals(Set.of(), attributeKeys(GAUGE), "the gauge has no attributes");
    }

    @Test
    void interactionAddsOneToItsKindSeries() {
        telemetry.interaction(Interaction.MENTION);

        assertEquals(1L, sum(COUNTER, "mention"), "one mention is one point of the series kind=mention");
    }

    @Test
    void interactionCarriesOnlyTheKindAttribute() {
        telemetry.interaction(Interaction.PLUGINS);

        assertEquals(Set.of("kind"), attributeKeys(COUNTER), "the counter carries only the kind attribute");
    }

    @Test
    void interactionKindsAreTheSixContractNames() {
        for (Interaction kind : Interaction.values()) {
            telemetry.interaction(kind);
        }

        assertEquals(Set.of("mention", "whisper", "reply", "plugins", "version", "op_command"),
                kindValues(), "every point carries one of the six contract names");
    }

    @Test
    void interactionWritesNoLogRecord() {
        telemetry.interaction(Interaction.WHISPER);

        assertTrue(logs.getFinishedLogRecordItems().isEmpty(), "an interaction is a metric only, never a log record");
    }

    private long gaugeValue() {
        return metrics.collectAllMetrics().stream()
                .filter(metric -> metric.getName().equals(GAUGE))
                .flatMap(metric -> metric.getLongGaugeData().getPoints().stream())
                .mapToLong(point -> point.getValue())
                .sum();
    }

    private long sum(String name, String kind) {
        return metrics.collectAllMetrics().stream()
                .filter(metric -> metric.getName().equals(name))
                .flatMap(metric -> metric.getLongSumData().getPoints().stream())
                .filter(point -> kind.equals(point.getAttributes().get(AttributeKey.stringKey("kind"))))
                .mapToLong(point -> point.getValue())
                .sum();
    }

    private Set<String> attributeKeys(String name) {
        return metrics.collectAllMetrics().stream()
                .filter(metric -> metric.getName().equals(name))
                .flatMap(metric -> points(metric).stream())
                .flatMap(attributes -> attributes.asMap().keySet().stream())
                .map(AttributeKey::getKey)
                .collect(Collectors.toSet());
    }

    private Set<String> kindValues() {
        return metrics.collectAllMetrics().stream()
                .filter(metric -> metric.getName().equals(COUNTER))
                .flatMap(metric -> metric.getLongSumData().getPoints().stream())
                .map(point -> point.getAttributes().get(AttributeKey.stringKey("kind")))
                .collect(Collectors.toSet());
    }

    private static List<Attributes> points(MetricData metric) {
        if (metric.getType() == MetricDataType.LONG_GAUGE) {
            return metric.getLongGaugeData().getPoints().stream().map(point -> point.getAttributes()).toList();
        }
        return metric.getLongSumData().getPoints().stream().map(point -> point.getAttributes()).toList();
    }
}
