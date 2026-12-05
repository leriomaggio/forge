package forge.gamemodes.net;

import java.io.IOException;
import java.net.ConnectException;
import java.net.InetSocketAddress;
import java.net.NoRouteToHostException;
import java.net.Socket;
import java.net.SocketTimeoutException;
import java.net.UnknownHostException;
import java.util.Arrays;
import java.util.Locale;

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

    /** Label for a private network interface whose app Forge cannot name, such as a macOS utun. */
    public static final String GENERIC_PRIVATE_NETWORK = "Private network";

    /** A private network app's interface on this host: the app's name, or a generic label, and the address on it. */
    public record PrivateNetwork(String label, String address) {
    }

    public enum Reachability {
        /** Something accepted the connection on that port. */
        REACHED,
        /** The machine answered but nothing listens on that port: Forge is not hosting, or a different port. */
        REFUSED,
        /** No answer: a router or firewall on the way drops the connection. */
        TIMED_OUT,
        /** This device has no network path to that address. */
        NO_ROUTE,
        UNKNOWN_HOST,
        INVALID_ADDRESS
    }

    private NetworkDiagnosis() {
    }

    /** Opens and closes a TCP connection without speaking the netplay protocol. Blocks for up to the timeout. */
    public static Reachability testConnection(final String host, final int port, final int timeoutMillis) {
        if (host == null || host.isEmpty() || port < 1 || port > 65535) {
            return Reachability.INVALID_ADDRESS;
        }
        try (Socket socket = new Socket()) {
            socket.connect(new InetSocketAddress(host, port), timeoutMillis);
            return Reachability.REACHED;
        } catch (final UnknownHostException e) {
            return Reachability.UNKNOWN_HOST;
        } catch (final SocketTimeoutException e) {
            return Reachability.TIMED_OUT;
        } catch (final NoRouteToHostException e) {
            return Reachability.NO_ROUTE;
        } catch (final ConnectException e) {
            return Reachability.REFUSED;
        } catch (final IOException | IllegalArgumentException e) {
            // "Network is unreachable" and similar arrive as a plain SocketException
            return Reachability.NO_ROUTE;
        }
    }

    /**
     * The private network app behind an interface. Apps that give their interface a recognisable name are named;
     * a tunnel interface with an address in 100.64.0.0/10 gets a generic label, since on macOS every app shows as
     * utun. Returns null for an ordinary LAN, Wi-Fi or Ethernet interface, even one on a carrier's 100.64.0.0/10
     * address, as with a phone hotspot.
     */
    public static String privateNetworkApp(final String ifName, final String displayName, final String ip) {
        final String name = ifName.toLowerCase(Locale.ROOT);
        final String display = displayName == null ? "" : displayName.toLowerCase(Locale.ROOT);
        if (name.startsWith("tailscale") || display.contains("tailscale")) {
            return "Tailscale";
        }
        if (name.startsWith("zt") || display.contains("zerotier")) {
            return "ZeroTier";
        }
        if (name.startsWith("wt") || display.contains("netbird")) {
            return "NetBird";
        }
        if (name.startsWith("ham") || display.contains("hamachi")) {
            return "Hamachi";
        }
        if (display.contains("radmin")) {
            return "Radmin VPN";
        }
        if (name.startsWith("wg")) {
            return "WireGuard";
        }
        if ((name.startsWith("utun") || name.startsWith("tun")) && isSharedAddressSpace(ip)) {
            return GENERIC_PRIVATE_NETWORK;
        }
        return null;
    }

    /** True for 100.64.0.0/10, which carriers use for CGNAT and private network apps such as Tailscale use too. */
    public static boolean isSharedAddressSpace(final String address) {
        final int[] octets = parseIpv4(address);
        return octets != null && isSharedAddressSpace(octets);
    }

    private static boolean isSharedAddressSpace(final int[] octets) {
        return octets[0] == 100 && (octets[1] & 0xC0) == 64;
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
        if (isSharedAddressSpace(wan)) {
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
