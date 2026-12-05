package forge.gamemodes.net;

import java.util.Arrays;

/**
 * Works out from the host's addresses whether players outside its network can reach it directly.
 */
public final class NetworkDiagnosis {

    public enum Kind {
        /** The router holds a public address, so a mapped or forwarded port is reachable. */
        PUBLIC,
        /** The internet provider shares one public address between customers; no port mapping can help. */
        CGNAT,
        /** A second router sits between the host's router and the internet. */
        DOUBLE_NAT,
        /** The router did not report a usable address. */
        UNKNOWN
    }

    private NetworkDiagnosis() {
    }

    /**
     * @param routerWanAddress the IPv4 address the router reports on its internet side, or null
     * @param publicAddress the IPv4 address the internet sees for this host, or null if the lookup failed
     */
    public static Kind classify(final String routerWanAddress, final String publicAddress) {
        final int[] wan = parseIpv4(routerWanAddress);
        if (wan == null || wan[0] == 0 || wan[0] == 127 || wan[0] >= 224 || (wan[0] == 169 && wan[1] == 254)) {
            // Routers report 0.0.0.0 or a link-local address while their internet side is down
            return Kind.UNKNOWN;
        }
        if (wan[0] == 100 && (wan[1] & 0xC0) == 64) {
            return Kind.CGNAT;
        }
        if (wan[0] == 10 || (wan[0] == 172 && (wan[1] & 0xF0) == 16) || (wan[0] == 192 && wan[1] == 168)) {
            return Kind.DOUBLE_NAT;
        }
        final int[] seen = parseIpv4(publicAddress);
        if (seen != null && !Arrays.equals(wan, seen)) {
            // A public router address that the internet does not see is translated again further up
            return Kind.CGNAT;
        }
        return Kind.PUBLIC;
    }

    /** Parses dotted decimal IPv4 without touching DNS; null for anything else. */
    static int[] parseIpv4(final String address) {
        if (address == null) {
            return null;
        }
        final String[] parts = address.trim().split("\\.", -1);
        if (parts.length != 4) {
            return null;
        }
        final int[] octets = new int[4];
        for (int i = 0; i < 4; i++) {
            if (parts[i].isEmpty() || parts[i].length() > 3 || !parts[i].chars().allMatch(Character::isDigit)) {
                return null;
            }
            octets[i] = Integer.parseInt(parts[i]);
            if (octets[i] > 255) {
                return null;
            }
        }
        return octets;
    }
}
