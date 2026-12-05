package net.onelitefeather.lanius;

import io.opentelemetry.sdk.OpenTelemetrySdk;
import io.opentelemetry.sdk.common.CompletableResultCode;
import io.opentelemetry.sdk.metrics.InstrumentType;
import io.opentelemetry.sdk.metrics.SdkMeterProvider;
import io.opentelemetry.sdk.metrics.data.AggregationTemporality;
import io.opentelemetry.sdk.metrics.export.CollectionRegistration;
import io.opentelemetry.sdk.metrics.export.MetricReader;
import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;

class LifecycleTest {

    @Test
    void serverStopsBeforeTelemetryIsFlushed() {
        List<String> steps = new ArrayList<>();
        MetricReader recordingReader = new MetricReader() {
            @Override
            public void register(CollectionRegistration registration) {
            }

            @Override
            public CompletableResultCode forceFlush() {
                steps.add("flush");
                return CompletableResultCode.ofSuccess();
            }

            @Override
            public AggregationTemporality getAggregationTemporality(InstrumentType instrumentType) {
                return AggregationTemporality.CUMULATIVE;
            }

            @Override
            public CompletableResultCode shutdown() {
                return CompletableResultCode.ofSuccess();
            }
        };
        Telemetry telemetry = new Telemetry(OpenTelemetrySdk.builder()
                .setMeterProvider(SdkMeterProvider.builder().registerMetricReader(recordingReader).build())
                .build());

        Lifecycle.shutdown(() -> steps.add("stop"), telemetry);

        assertEquals(List.of("stop", "flush"), steps);
    }

    @Test
    void telemetryFlushHasTenSecondsToFinish() {
        assertEquals(Duration.ofSeconds(10), Lifecycle.FLUSH_TIMEOUT);
    }
}
