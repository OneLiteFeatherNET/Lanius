package net.onelitefeather.lanius;

import java.net.InetAddress;

/** Looks up geo facts for a client address. */
@FunctionalInterface
interface GeoLookup {

    /** No database loaded: never knows anything, adds no geo attributes. */
    GeoLookup NONE = address -> Geo.NONE;

    Geo lookup(InetAddress address);
}
