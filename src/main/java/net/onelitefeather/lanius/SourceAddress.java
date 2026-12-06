package net.onelitefeather.lanius;

import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.SocketAddress;
import java.util.Arrays;

/**
 * Tells whether a source address can be a client on the internet. Loopback, unspecified, private, CGNAT,
 * link-local and unique-local addresses are internal: cluster probes and operator tools come from them, and they
 * are not recorded. An IPv4-mapped IPv6 address is judged by the IPv4 address it carries.
 */
final class SourceAddress {

    /** The ten zero bytes and ffff that prefix an IPv4-mapped IPv6 address. */
    private static final byte[] MAPPED_PREFIX = {0, 0, 0, 0, 0, 0, 0, 0, 0, 0, (byte) 0xFF, (byte) 0xFF};

    private SourceAddress() {
    }

    /** False for internal sources. A socket whose address is unknown counts as public, so it stays recorded. */
    static boolean isPublic(SocketAddress remote) {
        if (!(remote instanceof InetSocketAddress inet) || inet.getAddress() == null) {
            return true;
        }
        return isPublic(inet.getAddress());
    }

    static boolean isPublic(InetAddress address) {
        byte[] bytes = unmap(address.getAddress());
        return bytes.length == 4 ? isPublicIpv4(bytes) : isPublicIpv6(bytes);
    }

    private static byte[] unmap(byte[] bytes) {
        boolean mapped = bytes.length == 16 && Arrays.equals(Arrays.copyOf(bytes, 12), MAPPED_PREFIX);
        return mapped ? Arrays.copyOfRange(bytes, 12, 16) : bytes;
    }

    private static boolean isPublicIpv4(byte[] b) {
        int first = b[0] & 0xFF;
        int second = b[1] & 0xFF;
        boolean internal = first == 0                                  // 0.0.0.0/8, includes unspecified
                || first == 10                                         // 10.0.0.0/8
                || first == 127                                        // 127.0.0.0/8, loopback
                || (first == 100 && second >= 64 && second <= 127)     // 100.64.0.0/10, CGNAT
                || (first == 169 && second == 254)                     // 169.254.0.0/16, link-local
                || (first == 172 && second >= 16 && second <= 31)      // 172.16.0.0/12
                || (first == 192 && second == 168);                    // 192.168.0.0/16
        return !internal;
    }

    private static boolean isPublicIpv6(byte[] b) {
        boolean unspecifiedOrLoopback = Arrays.equals(Arrays.copyOf(b, 15), new byte[15])
                && (b[15] == 0 || b[15] == 1);
        int first = b[0] & 0xFF;
        int second = b[1] & 0xFF;
        boolean unique = (first & 0xFE) == 0xFC;                       // fc00::/7
        boolean linkLocal = first == 0xFE && (second & 0xC0) == 0x80;  // fe80::/10
        return !(unspecifiedOrLoopback || unique || linkLocal);
    }
}
