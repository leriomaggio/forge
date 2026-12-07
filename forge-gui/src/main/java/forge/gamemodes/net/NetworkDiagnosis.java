package forge.gamemodes.net;

import java.io.IOException;
import java.net.ConnectException;
import java.net.InetSocketAddress;
import java.net.NoRouteToHostException;
import java.net.Socket;
import java.net.SocketTimeoutException;
import java.net.UnknownHostException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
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
        UNKNOWN,
        /** The host is on mobile data or a phone hotspot; mobile networks do not accept incoming connections. */
        MOBILE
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

    /** How remote players should reach this host, best first. Players on the same network always use the local address. */
    public enum Route {
        /** The router has a public address and Forge mapped the port: players join on the external address. */
        DIRECT,
        /** A second router sits in front: forward the port on it as well, or use a private network app. */
        FORWARD_OUTER_ROUTER,
        /** The provider shares the public address between customers: only a private network app works. */
        PRIVATE_NETWORK,
        /** Forge could not read the router: forward the port by hand, or use a private network app. */
        FORWARD_MANUALLY
    }

    /** What the check found, the route to suggest, and the private network app the host is already on, or null. */
    public record Advice(Kind network, Route route, PrivateNetwork privateNetwork) {
        /** Whether to offer the private network address first: the direct route cannot work, or may not, and one is up. */
        public boolean preferPrivateNetworkAddress() {
            return route != Route.DIRECT && privateNetwork != null;
        }
    }

    private NetworkDiagnosis() {
    }

    public static Advice advise(final Kind network, final PrivateNetwork privateNetwork) {
        final Route route = switch (network) {
            case PUBLIC -> Route.DIRECT;
            case DOUBLE_NAT -> Route.FORWARD_OUTER_ROUTER;
            case CGNAT, MOBILE -> Route.PRIVATE_NETWORK;
            case UNKNOWN -> Route.FORWARD_MANUALLY;
        };
        return new Advice(network, route, privateNetwork);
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

    /** True for the interface a phone or tablet uses for mobile data: rmnet and ccmni on Android, pdp_ip on iOS. */
    public static boolean isCellularInterface(final String ifName) {
        final String name = ifName.toLowerCase(Locale.ROOT);
        return name.startsWith("rmnet") || name.startsWith("ccmni") || name.startsWith("pdp_ip");
    }

    /**
     * True for the fixed ranges phone hotspots hand out: 172.20.10.0/28 on iOS, and 192.168.42.x, 43.x and 44.x for
     * USB, Wi-Fi and Bluetooth tethering on older Android. Android 11 and later pick a random range, so a match is
     * only a hint and a home router may use these ranges too.
     */
    public static boolean isPhoneHotspotRange(final String ip) {
        final int[] octets = parseIpv4(ip);
        if (octets == null) {
            return false;
        }
        if (octets[0] == 172 && octets[1] == 20 && octets[2] == 10 && octets[3] < 16) {
            return true;
        }
        return octets[0] == 192 && octets[1] == 168 && octets[2] >= 42 && octets[2] <= 44;
    }

    /**
     * Corrects a router-based kind with what the interface carrying internet traffic shows. A cellular interface
     * always means mobile data. A hotspot range counts only when no router answered, since a router that answers
     * UPnP or NAT-PMP is not a phone.
     */
    public static Kind withMobileHints(final Kind network, final String ifName, final String ip) {
        if (ifName != null && isCellularInterface(ifName)) {
            return Kind.MOBILE;
        }
        if (network == Kind.UNKNOWN && isPhoneHotspotRange(ip)) {
            return Kind.MOBILE;
        }
        return network;
    }

    /**
     * The IPv6 addresses of one interface worth sharing. With privacy extensions an interface has a stable address
     * and a temporary one that changes about daily, and the system sends from the temporary one; so when an
     * interface has several, the outgoing address is dropped. A single address is always kept.
     */
    public static List<String> stableIpv6Addresses(final List<String> onInterface, final String outgoing) {
        if (onInterface.size() < 2 || outgoing == null || !onInterface.contains(outgoing)) {
            return onInterface;
        }
        final List<String> stable = new ArrayList<>(onInterface);
        stable.remove(outgoing);
        return stable;
    }

    /** An IPv6 address without its %scope suffix. */
    public static String withoutScope(final String ip) {
        final int scope = ip.indexOf('%');
        return scope < 0 ? ip : ip.substring(0, scope);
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
