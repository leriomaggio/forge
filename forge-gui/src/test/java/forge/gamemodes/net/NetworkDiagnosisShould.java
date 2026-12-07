package forge.gamemodes.net;

import forge.gamemodes.net.NetworkDiagnosis.Kind;
import forge.gamemodes.net.NetworkDiagnosis.Reachability;
import forge.gamemodes.net.NetworkDiagnosis.Route;
import org.testng.Assert;
import org.testng.annotations.Test;

import java.io.IOException;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.util.List;

public class NetworkDiagnosisShould {

    @Test
    public void callAPublicRouterAddressThatTheInternetSeesPublic() {
        Assert.assertEquals(NetworkDiagnosis.classify("203.0.113.7", "203.0.113.7"), Kind.PUBLIC);
        Assert.assertEquals(NetworkDiagnosis.classify(" 203.0.113.7 ", null), Kind.PUBLIC);
    }

    @Test
    public void callTheSharedAddressSpaceCgnat() {
        Assert.assertEquals(NetworkDiagnosis.classify("100.64.0.1", "203.0.113.7"), Kind.CGNAT);
        Assert.assertEquals(NetworkDiagnosis.classify("100.127.255.254", null), Kind.CGNAT);
        Assert.assertEquals(NetworkDiagnosis.classify("100.128.0.1", null), Kind.PUBLIC);
    }

    @Test
    public void callAPublicRouterAddressTheInternetDoesNotSeeCgnat() {
        Assert.assertEquals(NetworkDiagnosis.classify("198.51.100.20", "203.0.113.7"), Kind.CGNAT);
    }

    @Test
    public void callAPrivateRouterAddressDoubleNat() {
        Assert.assertEquals(NetworkDiagnosis.classify("192.168.1.2", "203.0.113.7"), Kind.DOUBLE_NAT);
        Assert.assertEquals(NetworkDiagnosis.classify("10.0.0.2", null), Kind.DOUBLE_NAT);
        Assert.assertEquals(NetworkDiagnosis.classify("172.31.0.2", null), Kind.DOUBLE_NAT);
        Assert.assertEquals(NetworkDiagnosis.classify("172.32.0.2", null), Kind.PUBLIC);
    }

    @Test
    public void callAMissingOrUnusableRouterAddressUnknown() {
        Assert.assertEquals(NetworkDiagnosis.classify(null, "203.0.113.7"), Kind.UNKNOWN);
        Assert.assertEquals(NetworkDiagnosis.classify("0.0.0.0", "203.0.113.7"), Kind.UNKNOWN);
        Assert.assertEquals(NetworkDiagnosis.classify("169.254.10.1", null), Kind.UNKNOWN);
        Assert.assertEquals(NetworkDiagnosis.classify("router.local", null), Kind.UNKNOWN);
        Assert.assertEquals(NetworkDiagnosis.classify("256.1.1.1", null), Kind.UNKNOWN);
        Assert.assertEquals(NetworkDiagnosis.classify("1.2.3", null), Kind.UNKNOWN);
    }

    @Test
    public void nameTheAppFromItsInterfaceName() {
        Assert.assertEquals(NetworkDiagnosis.privateNetworkApp("tailscale0", "tailscale0", "100.101.102.103"), "Tailscale");
        Assert.assertEquals(NetworkDiagnosis.privateNetworkApp("eth3", "Tailscale Tunnel", "100.101.102.103"), "Tailscale");
        Assert.assertEquals(NetworkDiagnosis.privateNetworkApp("ztabcdef12", "ztabcdef12", "10.147.17.5"), "ZeroTier");
        Assert.assertEquals(NetworkDiagnosis.privateNetworkApp("wt0", "wt0", "100.90.1.2"), "NetBird");
    }

    @Test
    public void labelAMacTunnelOnTheSharedRangeGenerically() {
        Assert.assertEquals(NetworkDiagnosis.privateNetworkApp("utun4", "utun4", "100.101.102.103"),
                NetworkDiagnosis.GENERIC_PRIVATE_NETWORK);
        Assert.assertNull(NetworkDiagnosis.privateNetworkApp("utun4", "utun4", "10.8.0.2"));
    }

    @Test
    public void treatACarrierAddressOnWiFiAsAnOrdinaryNetwork() {
        Assert.assertNull(NetworkDiagnosis.privateNetworkApp("en0", "en0", "100.72.10.5"));
        Assert.assertNull(NetworkDiagnosis.privateNetworkApp("en0", "en0", "192.168.0.175"));
    }

    @Test
    public void callACellularInterfaceMobileWhateverTheRouterSaid() {
        Assert.assertEquals(NetworkDiagnosis.withMobileHints(Kind.UNKNOWN, "rmnet_data0", "10.45.3.2"), Kind.MOBILE);
        Assert.assertEquals(NetworkDiagnosis.withMobileHints(Kind.CGNAT, "ccmni1", "100.70.1.2"), Kind.MOBILE);
        Assert.assertEquals(NetworkDiagnosis.withMobileHints(Kind.UNKNOWN, "pdp_ip0", "10.45.3.2"), Kind.MOBILE);
    }

    @Test
    public void callAHotspotRangeMobileOnlyWhenNoRouterAnswered() {
        Assert.assertEquals(NetworkDiagnosis.withMobileHints(Kind.UNKNOWN, "en0", "172.20.10.3"), Kind.MOBILE);
        Assert.assertEquals(NetworkDiagnosis.withMobileHints(Kind.UNKNOWN, "wlan0", "192.168.43.120"), Kind.MOBILE);
        Assert.assertEquals(NetworkDiagnosis.withMobileHints(Kind.UNKNOWN, "eth1", "192.168.42.77"), Kind.MOBILE);
        Assert.assertEquals(NetworkDiagnosis.withMobileHints(Kind.PUBLIC, "en0", "192.168.43.120"), Kind.PUBLIC);
        Assert.assertEquals(NetworkDiagnosis.withMobileHints(Kind.DOUBLE_NAT, "en0", "172.20.10.3"), Kind.DOUBLE_NAT);
    }

    @Test
    public void leaveOtherNetworksAsTheRouterSaid() {
        Assert.assertEquals(NetworkDiagnosis.withMobileHints(Kind.UNKNOWN, "en0", "192.168.0.175"), Kind.UNKNOWN);
        Assert.assertEquals(NetworkDiagnosis.withMobileHints(Kind.UNKNOWN, "en0", "172.20.10.20"), Kind.UNKNOWN);
        Assert.assertEquals(NetworkDiagnosis.withMobileHints(Kind.UNKNOWN, null, null), Kind.UNKNOWN);
    }

    @Test
    public void dropTheTemporaryIpv6AddressWhenAnInterfaceHasSeveral() {
        final List<String> both = List.of("2a00:23c4::f04d", "2a00:23c4::18a2");
        Assert.assertEquals(NetworkDiagnosis.stableIpv6Addresses(both, "2a00:23c4::18a2"), List.of("2a00:23c4::f04d"));
        Assert.assertEquals(NetworkDiagnosis.stableIpv6Addresses(both, null), both);
        Assert.assertEquals(NetworkDiagnosis.stableIpv6Addresses(both, "2001:db8::1"), both);
        Assert.assertEquals(NetworkDiagnosis.stableIpv6Addresses(List.of("2a00:23c4::18a2"), "2a00:23c4::18a2"),
                List.of("2a00:23c4::18a2"));
    }

    @Test(timeOut = 10_000)
    public void reachAPortThatSomethingListensOn() throws IOException {
        try (ServerSocket server = new ServerSocket(0, 1, InetAddress.getLoopbackAddress())) {
            Assert.assertEquals(NetworkDiagnosis.testConnection("127.0.0.1", server.getLocalPort(), 2_000), Reachability.REACHED);
        }
    }

    @Test(timeOut = 10_000)
    public void reportARefusalWhenNothingListens() throws IOException {
        final int port;
        try (ServerSocket server = new ServerSocket(0, 1, InetAddress.getLoopbackAddress())) {
            port = server.getLocalPort();
        }
        Assert.assertEquals(NetworkDiagnosis.testConnection("127.0.0.1", port, 2_000), Reachability.REFUSED);
    }

    @Test(timeOut = 10_000)
    public void reportAnUnknownHostOrABadAddress() {
        Assert.assertEquals(NetworkDiagnosis.testConnection("no-such-host.invalid", 36743, 2_000), Reachability.UNKNOWN_HOST);
        Assert.assertEquals(NetworkDiagnosis.testConnection("", 36743, 2_000), Reachability.INVALID_ADDRESS);
        Assert.assertEquals(NetworkDiagnosis.testConnection("127.0.0.1", 0, 2_000), Reachability.INVALID_ADDRESS);
    }

    @Test
    public void routeEachNetworkKindToItsAdvice() {
        Assert.assertEquals(NetworkDiagnosis.advise(Kind.PUBLIC, null).route(), Route.DIRECT);
        Assert.assertEquals(NetworkDiagnosis.advise(Kind.DOUBLE_NAT, null).route(), Route.FORWARD_OUTER_ROUTER);
        Assert.assertEquals(NetworkDiagnosis.advise(Kind.CGNAT, null).route(), Route.PRIVATE_NETWORK);
        Assert.assertEquals(NetworkDiagnosis.advise(Kind.MOBILE, null).route(), Route.PRIVATE_NETWORK);
        Assert.assertEquals(NetworkDiagnosis.advise(Kind.UNKNOWN, null).route(), Route.FORWARD_MANUALLY);
    }

    @Test
    public void preferThePrivateNetworkAddressOnlyWhenTheDirectRouteIsInDoubtAndOneIsUp() {
        final NetworkDiagnosis.PrivateNetwork zeroTier = new NetworkDiagnosis.PrivateNetwork("ZeroTier", "10.147.17.5");
        Assert.assertFalse(NetworkDiagnosis.advise(Kind.PUBLIC, zeroTier).preferPrivateNetworkAddress());
        Assert.assertTrue(NetworkDiagnosis.advise(Kind.CGNAT, zeroTier).preferPrivateNetworkAddress());
        Assert.assertTrue(NetworkDiagnosis.advise(Kind.UNKNOWN, zeroTier).preferPrivateNetworkAddress());
        Assert.assertFalse(NetworkDiagnosis.advise(Kind.CGNAT, null).preferPrivateNetworkAddress());
    }
}
