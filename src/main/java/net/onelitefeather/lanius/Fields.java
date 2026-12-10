package net.onelitefeather.lanius;

import io.opentelemetry.api.common.AttributeKey;
import io.opentelemetry.api.common.Attributes;
import io.opentelemetry.api.common.AttributesBuilder;

/** Attribute keys of the log records in the telemetry contract. Names are fixed; Strix queries them. */
final class Fields {

    static final AttributeKey<String> EVENT = AttributeKey.stringKey("lanius.event");
    static final AttributeKey<String> SESSION_ID = AttributeKey.stringKey("lanius.session_id");
    static final AttributeKey<Long> DURATION_MS = AttributeKey.longKey("lanius.duration_ms");
    static final AttributeKey<Long> BYTES_IN = AttributeKey.longKey("lanius.bytes_in");
    static final AttributeKey<Long> BYTES_OUT = AttributeKey.longKey("lanius.bytes_out");
    static final AttributeKey<String> CLIENT_ADDRESS = AttributeKey.stringKey("client.address");
    static final AttributeKey<String> INTENT = AttributeKey.stringKey("lanius.intent");
    static final AttributeKey<Long> PROTOCOL_VERSION = AttributeKey.longKey("lanius.protocol_version");
    static final AttributeKey<String> SERVER_ADDRESS = AttributeKey.stringKey("lanius.server_address");
    static final AttributeKey<Long> SERVER_PORT = AttributeKey.longKey("lanius.server_port");
    static final AttributeKey<String> USERNAME = AttributeKey.stringKey("lanius.username");
    static final AttributeKey<String> CLIENT_UUID = AttributeKey.stringKey("lanius.client_uuid");
    static final AttributeKey<String> CLIENT_UUID_KIND = AttributeKey.stringKey("lanius.client_uuid_kind");
    static final AttributeKey<String> CLIENT_BRAND = AttributeKey.stringKey("lanius.client_brand");
    static final AttributeKey<String> PING_KIND = AttributeKey.stringKey("lanius.ping_kind");
    static final AttributeKey<Boolean> DOWNTIME = AttributeKey.booleanKey("lanius.downtime");
    static final AttributeKey<String> COMMAND = AttributeKey.stringKey("lanius.command");
    static final AttributeKey<String> TEXT = AttributeKey.stringKey("lanius.text");
    static final AttributeKey<String> PAYLOAD_KIND = AttributeKey.stringKey("lanius.payload_kind");
    static final AttributeKey<String> PAYLOAD_SOURCE = AttributeKey.stringKey("lanius.payload_source");
    static final AttributeKey<String> GEO_COUNTRY = AttributeKey.stringKey("geo.country");
    static final AttributeKey<Long> GEO_ASN = AttributeKey.longKey("geo.asn");
    static final AttributeKey<String> GEO_AS_ORG = AttributeKey.stringKey("geo.as_org");
    static final AttributeKey<String> QUERY_KIND = AttributeKey.stringKey("query.kind");

    /** Starts a record of the given event; the event name is also the log body. */
    static AttributesBuilder event(String name) {
        return Attributes.builder().put(EVENT, name);
    }

    private Fields() {
    }
}
