package net.onelitefeather.lanius;

import io.opentelemetry.api.common.AttributeKey;
import io.opentelemetry.sdk.OpenTelemetrySdk;
import io.opentelemetry.sdk.metrics.SdkMeterProvider;
import io.opentelemetry.sdk.testing.exporter.InMemoryMetricReader;

/** In-memory telemetry for one test: the byte counter as the test reads it, nothing shared with other tests. */
final class BytesProbe {

    final InMemoryMetricReader metrics = InMemoryMetricReader.create();
    final Telemetry telemetry = new Telemetry(OpenTelemetrySdk.builder()
            .setMeterProvider(SdkMeterProvider.builder().registerMetricReader(metrics).build())
            .build());

    /** The sum of {@code lanius.bytes} for one direction ("in" or "out"). */
    long exported(String direction) {
        return metrics.collectAllMetrics().stream()
                .filter(m -> m.getName().equals("lanius.bytes"))
                .flatMap(m -> m.getLongSumData().getPoints().stream())
                .filter(p -> direction.equals(p.getAttributes().get(AttributeKey.stringKey("direction"))))
                .mapToLong(p -> p.getValue())
                .sum();
    }
}
