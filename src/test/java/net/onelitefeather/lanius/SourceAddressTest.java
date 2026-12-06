package net.onelitefeather.lanius;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.net.InetAddress;
import java.net.UnknownHostException;

import static org.junit.jupiter.api.Assertions.assertEquals;

/** Address literals only: no name is resolved and no socket is opened. */
class SourceAddressTest {

    @ParameterizedTest(name = "{0} is public: {1}")
    @CsvSource({
            "203.0.113.7, true",
            "198.51.100.1, true",
            "8.8.8.8, true",
            "100.63.255.255, true",
            "100.128.0.1, true",
            "172.15.255.255, true",
            "172.32.0.1, true",
            "192.167.0.1, true",
            "2001:db8::1, true",
            "2a01:4f8::1, true",
            "fbff::1, true",
            "fe00::1, true",
            "::ffff:203.0.113.7, true",
            "0:0:0:0:0:ffff:cb00:7107, true",
            "127.0.0.1, false",
            "127.255.255.254, false",
            "0.0.0.0, false",
            "10.0.0.5, false",
            "10.255.255.255, false",
            "172.16.0.1, false",
            "172.31.255.255, false",
            "192.168.1.10, false",
            "100.64.0.1, false",
            "100.127.255.255, false",
            "169.254.10.20, false",
            "::1, false",
            "::, false",
            "fe80::1, false",
            "febf::1, false",
            "fc00::1, false",
            "fd12:3456::1, false",
            "::ffff:10.0.0.5, false",
            "::ffff:127.0.0.1, false",
            "::ffff:192.168.0.1, false",
            "::ffff:0.0.0.0, false",
    })
    void classifiesSourceAddress(String ip, boolean isPublic) throws UnknownHostException {
        assertEquals(isPublic, SourceAddress.isPublic(InetAddress.getByName(ip)),
                ip + " must be " + (isPublic ? "recorded as public" : "ignored as internal"));
    }
}
