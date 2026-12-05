package net.onelitefeather.lanius;

import io.opentelemetry.api.common.AttributeKey;
import io.opentelemetry.sdk.OpenTelemetrySdk;
import io.opentelemetry.sdk.autoconfigure.AutoConfiguredOpenTelemetrySdk;
import io.opentelemetry.sdk.resources.Resource;
import org.junit.jupiter.api.Test;

import java.util.Map;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.assertEquals;

class OpenTelemetryWiringTest {

    @Test
    void serviceNameAndOtlpEndpointComeFromTheConfigurationProperties() {
        AtomicReference<Resource> resource = new AtomicReference<>();
        AtomicReference<String> endpoint = new AtomicReference<>();
        AutoConfiguredOpenTelemetrySdk autoConfigured = AutoConfiguredOpenTelemetrySdk.builder()
                .addPropertiesSupplier(() -> Map.of(
                        "otel.service.name", "lanius",
                        "otel.exporter.otlp.endpoint", "http://collector.invalid:4318",
                        "otel.exporter.otlp.protocol", "http/protobuf",
                        "otel.traces.exporter", "none",
                        "otel.metrics.exporter", "none",
                        "otel.logs.exporter", "none"))
                .addResourceCustomizer((current, config) -> {
                    resource.set(current);
                    endpoint.set(config.getString("otel.exporter.otlp.endpoint"));
                    return current;
                })
                .build();
        try (OpenTelemetrySdk sdk = autoConfigured.getOpenTelemetrySdk()) {
            assertEquals("lanius", resource.get().getAttribute(AttributeKey.stringKey("service.name")));
            assertEquals("http://collector.invalid:4318", endpoint.get());
        }
    }
}
