package net.onelitefeather.lanius;

import io.opentelemetry.api.common.AttributeKey;
import io.opentelemetry.sdk.OpenTelemetrySdk;
import io.opentelemetry.sdk.logs.SdkLoggerProvider;
import io.opentelemetry.sdk.logs.data.LogRecordData;
import io.opentelemetry.sdk.logs.export.SimpleLogRecordProcessor;
import io.opentelemetry.sdk.metrics.SdkMeterProvider;
import io.opentelemetry.sdk.testing.exporter.InMemoryLogRecordExporter;
import io.opentelemetry.sdk.testing.exporter.InMemoryMetricReader;
import net.minestom.testing.Env;

import java.net.SocketAddress;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Predicate;
import java.util.concurrent.atomic.AtomicLong;
import java.util.stream.Collectors;

/** One honeypot on a fresh Minestom test process, with in-memory telemetry and a clock the test moves by hand. */
final class HoneypotFixture {

    static final Instant START = Instant.parse("2026-12-05T10:00:00Z");

    final MutableClock clock = new MutableClock(START);
    final InMemoryLogRecordExporter logs = InMemoryLogRecordExporter.create();
    final InMemoryMetricReader metrics = InMemoryMetricReader.create();
    final Honeypot honeypot;
    private final AtomicLong ids = new AtomicLong();

    HoneypotFixture(Env env) {
        this(env, LaniusConfig.from(Map.of("LANIUS_SIMULATION", "false")), GeoLookup.NONE);
    }

    /**
     * In-process players connect from localhost, which is an internal source. They are treated as public here, so
     * that these tests exercise the recording; the source filter itself is covered by its own tests.
     */
    HoneypotFixture(Env env, LaniusConfig config, GeoLookup geo) {
        this(env, config, geo, remote -> true);
    }

    HoneypotFixture(Env env, LaniusConfig config, GeoLookup geo, Predicate<SocketAddress> publicSource) {
        OpenTelemetrySdk otel = OpenTelemetrySdk.builder()
                .setLoggerProvider(SdkLoggerProvider.builder()
                        .addLogRecordProcessor(SimpleLogRecordProcessor.create(logs))
                        .build())
                .setMeterProvider(SdkMeterProvider.builder().registerMetricReader(metrics).build())
                .build();
        Telemetry telemetry = new Telemetry(otel);
        EventLog log = new EventLog(otel.getLogsBridge().get(Telemetry.METER_NAME));
        this.honeypot = new Honeypot(env.process(), config, clock,
                () -> new UUID(0L, ids.incrementAndGet()), telemetry, log, geo, publicSource);
        honeypot.start();
    }

    List<LogRecordData> records() {
        return logs.getFinishedLogRecordItems();
    }

    List<LogRecordData> records(String event) {
        return records().stream()
                .filter(r -> event.equals(r.getAttributes().get(Fields.EVENT)))
                .collect(Collectors.toList());
    }

    long counter(String metric) {
        return metrics.collectAllMetrics().stream()
                .filter(m -> m.getName().equals(metric))
                .flatMap(m -> m.getLongSumData().getPoints().stream())
                .mapToLong(p -> p.getValue())
                .sum();
    }

    long counter(String metric, String attributeKey, String attributeValue) {
        return metrics.collectAllMetrics().stream()
                .filter(m -> m.getName().equals(metric))
                .flatMap(m -> m.getLongSumData().getPoints().stream())
                .filter(p -> attributeValue.equals(p.getAttributes().get(AttributeKey.stringKey(attributeKey))))
                .mapToLong(p -> p.getValue())
                .sum();
    }
}
