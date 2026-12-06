package net.onelitefeather.lanius;

import io.opentelemetry.api.common.AttributeType;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class FieldsTest {

    @Test
    void bytesInIsALongKeyNamedAsTheContractSays() {
        assertEquals("lanius.bytes_in", Fields.BYTES_IN.getKey(), "the key name is part of the contract");
        assertEquals(AttributeType.LONG, Fields.BYTES_IN.getType(), "the value is a long integer");
    }

    @Test
    void bytesOutIsALongKeyNamedAsTheContractSays() {
        assertEquals("lanius.bytes_out", Fields.BYTES_OUT.getKey(), "the key name is part of the contract");
        assertEquals(AttributeType.LONG, Fields.BYTES_OUT.getType(), "the value is a long integer");
    }
}
