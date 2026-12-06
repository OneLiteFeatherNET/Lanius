package net.onelitefeather.lanius;

import io.opentelemetry.api.common.Attributes;
import io.opentelemetry.sdk.OpenTelemetrySdk;
import io.opentelemetry.sdk.logs.SdkLoggerProvider;
import io.opentelemetry.sdk.logs.data.LogRecordData;
import io.opentelemetry.sdk.logs.export.SimpleLogRecordProcessor;
import io.opentelemetry.sdk.testing.exporter.InMemoryLogRecordExporter;
import net.onelitefeather.lanius.traffic.ByteTally;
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
    private final BytesProbe bytes = new BytesProbe();
    private final ByteTally tally = new ByteTally();

    @Test
    void everyRecordOfASessionCarriesItsIdentifier() {
        Session session = newSession(false);

        session.record("handshake", Attributes.empty());
        session.record("chat", Attributes.empty());

        for (LogRecordData record : exporter.getFinishedLogRecordItems()) {
            assertEquals(id.toString(), record.getAttributes().get(Fields.SESSION_ID));
        }
    }

    @Test
    void timestampRepeatsThePreviousRecordWhenTheClockMovesBackwards() {
        Session session = newSession(false);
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
        Session session = newSession(false);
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
        Session session = newSession(false);
        clock.advance(Duration.ofMillis(1_500));

        session.close();

        LogRecordData disconnect = exporter.getFinishedLogRecordItems().get(0);
        assertEquals("disconnect", disconnect.getAttributes().get(Fields.EVENT));
        assertEquals(1_500L, disconnect.getAttributes().get(Fields.DURATION_MS));
    }

    @Test
    void secondCloseWritesNoSecondDisconnectRecord() {
        Session session = newSession(false);

        session.close();
        session.close();

        assertEquals(1, exporter.getFinishedLogRecordItems().size());
    }

    @Test
    void recordAfterCloseIsIgnored() {
        Session session = newSession(false);
        session.close();

        session.record("chat", Attributes.empty());

        assertEquals(1, exporter.getFinishedLogRecordItems().size());
    }

    @Test
    void closeExportsTheRemainingBytesBeforeTheDisconnectRecord() {
        Session session = newSession(false);
        tally.addInbound(10);
        session.exportBytes();
        tally.addOutbound(5);

        session.close();

        assertEquals(10L, bytes.exported("in"), "the bytes added after the last export must be exported at close");
        assertEquals(5L, bytes.exported("out"), "the bytes added after the last export must be exported at close");
    }

    @Test
    void disconnectRecordCarriesTheSessionTotalsAndTheClientAddress() {
        Session session = newSession(false);
        tally.addInbound(5_210);
        session.exportBytes();
        tally.addOutbound(88_431);

        session.close();

        Attributes record = exporter.getFinishedLogRecordItems().get(0).getAttributes();
        assertEquals(5_210L, record.get(Fields.BYTES_IN), "lanius.bytes_in must be the inbound total at close");
        assertEquals(88_431L, record.get(Fields.BYTES_OUT), "lanius.bytes_out must be the outbound total at close");
        assertEquals("203.0.113.7", record.get(Fields.CLIENT_ADDRESS), "client.address must be the socket's address");
    }

    @Test
    void exportsOfASessionAddUpToItsRecordTotals() {
        Session session = newSession(false);
        tally.addInbound(3);
        session.exportBytes();
        tally.addInbound(4);
        session.exportBytes();
        tally.addOutbound(9);

        session.close();

        Attributes record = exporter.getFinishedLogRecordItems().get(0).getAttributes();
        assertEquals(record.get(Fields.BYTES_IN), bytes.exported("in"), "the counter must rise by the record's inbound total");
        assertEquals(record.get(Fields.BYTES_OUT), bytes.exported("out"), "the counter must rise by the record's outbound total");
    }

    @Test
    void exportAddsOnlyTheBytesSincePreviousExport() {
        Session session = newSession(false);
        tally.addInbound(100);
        session.exportBytes();

        tally.addInbound(50);
        session.exportBytes();

        assertEquals(150L, bytes.exported("in"), "a second export must add only what arrived after the first");
    }

    @Test
    void closeAfterCloseExportsNothingMore() {
        Session session = newSession(false);
        tally.addInbound(8);
        session.close();

        tally.addInbound(8);
        session.close();

        assertEquals(8L, bytes.exported("in"), "a second close must not export the bytes of a finished session");
    }

    @Test
    void probeSessionWritesNoRecordAndExportsNothing() {
        Session session = newSession(true);
        tally.addInbound(40);
        tally.addOutbound(60);

        session.record("handshake", Attributes.empty());
        session.exportBytes();
        session.close();

        assertEquals(0, exporter.getFinishedLogRecordItems().size(), "the self-check connection must leave no record");
        assertEquals(0L, bytes.exported("in"), "the self-check connection must not be exported");
    }

    private Session newSession(boolean probe) {
        return new Session(id, new Object(), "203.0.113.7", tally, probe, clock, log, bytes.telemetry);
    }
}
