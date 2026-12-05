package net.onelitefeather.lanius;

import io.opentelemetry.api.common.AttributeKey;
import io.opentelemetry.api.common.Attributes;
import io.opentelemetry.sdk.OpenTelemetrySdk;
import io.opentelemetry.sdk.logs.SdkLoggerProvider;
import io.opentelemetry.sdk.logs.data.LogRecordData;
import io.opentelemetry.sdk.logs.export.SimpleLogRecordProcessor;
import io.opentelemetry.sdk.testing.exporter.InMemoryLogRecordExporter;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;

class EventLogTest {

    private final InMemoryLogRecordExporter exporter = InMemoryLogRecordExporter.create();
    private final EventLog log = new EventLog(OpenTelemetrySdk.builder()
            .setLoggerProvider(SdkLoggerProvider.builder()
                    .addLogRecordProcessor(SimpleLogRecordProcessor.create(exporter))
                    .build())
            .build()
            .getSdkLoggerProvider()
            .get("net.onelitefeather.lanius"));

    @Test
    void recordBodyIsTheEventName() {
        log.write(Instant.parse("2026-12-05T10:00:00Z"), Fields.event("handshake")
                .put(Fields.SESSION_ID, "s-1")
                .build());

        LogRecordData record = onlyRecord();
        assertEquals("handshake", record.getBodyValue().asString());
    }

    @Test
    void recordCarriesTheEventAndSessionAttributes() {
        log.write(Instant.parse("2026-12-05T10:00:00Z"), Fields.event("login")
                .put(Fields.SESSION_ID, "session-42")
                .put(Fields.USERNAME, "steve")
                .build());

        Attributes attributes = onlyRecord().getAttributes();
        assertEquals("login", attributes.get(Fields.EVENT));
        assertEquals("session-42", attributes.get(Fields.SESSION_ID));
        assertEquals("steve", attributes.get(Fields.USERNAME));
    }

    @Test
    void recordKeepsTheGivenTimestamp() {
        Instant at = Instant.parse("2026-12-05T10:00:00.250Z");
        log.write(at, Fields.event("chat").put(Fields.SESSION_ID, "s").build());

        assertEquals(at.toEpochMilli() * 1_000_000L, onlyRecord().getTimestampEpochNanos());
    }

    private LogRecordData onlyRecord() {
        List<LogRecordData> records = exporter.getFinishedLogRecordItems();
        assertEquals(1, records.size());
        return records.get(0);
    }
}
