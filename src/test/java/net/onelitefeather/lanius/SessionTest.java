package net.onelitefeather.lanius;

import io.opentelemetry.api.common.Attributes;
import io.opentelemetry.sdk.OpenTelemetrySdk;
import io.opentelemetry.sdk.logs.SdkLoggerProvider;
import io.opentelemetry.sdk.logs.data.LogRecordData;
import io.opentelemetry.sdk.logs.export.SimpleLogRecordProcessor;
import io.opentelemetry.sdk.testing.exporter.InMemoryLogRecordExporter;
import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;

class SessionTest {

    private static final Instant START = Instant.parse("2026-12-05T10:00:00Z");

    private final InMemoryLogRecordExporter exporter = InMemoryLogRecordExporter.create();
    private final EventLog log = new EventLog(OpenTelemetrySdk.builder()
            .setLoggerProvider(SdkLoggerProvider.builder()
                    .addLogRecordProcessor(SimpleLogRecordProcessor.create(exporter))
                    .build())
            .build()
            .getSdkLoggerProvider()
            .get("net.onelitefeather.lanius"));
    private final MutableClock clock = new MutableClock(START);
    private final UUID id = UUID.fromString("00000000-0000-4000-8000-000000000001");

    @Test
    void everyRecordOfASessionCarriesItsIdentifier() {
        Session session = newSession();

        session.record("handshake", Attributes.empty());
        session.record("chat", Attributes.empty());

        for (LogRecordData record : exporter.getFinishedLogRecordItems()) {
            assertEquals(id.toString(), record.getAttributes().get(Fields.SESSION_ID));
        }
    }

    @Test
    void timestampRepeatsThePreviousRecordWhenTheClockMovesBackwards() {
        Session session = newSession();
        session.record("handshake", Attributes.empty());
        clock.advance(Duration.ofMillis(500));
        session.record("chat", Attributes.empty());
        clock.setTo(START.plusMillis(100));
        session.record("command", Attributes.empty());

        List<LogRecordData> records = exporter.getFinishedLogRecordItems();
        assertEquals(START.plusMillis(500).toEpochMilli(), records.get(2).getTimestampEpochNanos() / 1_000_000L);
    }

    @Test
    void recordsReachTheExporterInTheOrderTheyWereEmitted() {
        Session session = newSession();
        session.record("handshake", Attributes.empty());
        session.record("login", Attributes.empty());
        session.record("client_brand", Attributes.empty());

        List<String> names = exporter.getFinishedLogRecordItems().stream()
                .map(r -> r.getAttributes().get(Fields.EVENT))
                .toList();
        assertEquals(List.of("handshake", "login", "client_brand"), names);
    }

    @Test
    void disconnectRecordCarriesTheElapsedClockTime() {
        Session session = newSession();
        clock.advance(Duration.ofMillis(1_500));

        session.close();

        LogRecordData disconnect = exporter.getFinishedLogRecordItems().get(0);
        assertEquals("disconnect", disconnect.getAttributes().get(Fields.EVENT));
        assertEquals(1_500L, disconnect.getAttributes().get(Fields.DURATION_MS));
    }

    @Test
    void secondCloseWritesNoSecondDisconnectRecord() {
        Session session = newSession();

        session.close();
        session.close();

        assertEquals(1, exporter.getFinishedLogRecordItems().size());
    }

    @Test
    void recordAfterCloseIsIgnored() {
        Session session = newSession();
        session.close();

        session.record("chat", Attributes.empty());

        assertEquals(1, exporter.getFinishedLogRecordItems().size());
    }

    private Session newSession() {
        return new Session(id, new FakeConnection("203.0.113.7"), clock, log);
    }
}
