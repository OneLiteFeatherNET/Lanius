package net.onelitefeather.lanius;

import io.opentelemetry.api.common.Attributes;
import io.opentelemetry.api.logs.Logger;
import io.opentelemetry.api.logs.Severity;

import java.time.Instant;

/** Writes one OTLP log record per event. The body is the event name. */
final class EventLog {

    private final Logger logger;

    EventLog(Logger logger) {
        this.logger = logger;
    }

    void write(Instant timestamp, Attributes attributes) {
        logger.logRecordBuilder()
                .setTimestamp(timestamp)
                .setSeverity(Severity.INFO)
                .setBody(attributes.get(Fields.EVENT))
                .setAllAttributes(attributes)
                .emit();
    }
}
