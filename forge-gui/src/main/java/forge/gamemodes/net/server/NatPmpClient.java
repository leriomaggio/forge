package forge.gamemodes.net.server;

import java.io.IOException;
import java.net.DatagramPacket;
import java.net.DatagramSocket;
import java.net.InetAddress;
import java.net.SocketTimeoutException;
import java.nio.ByteBuffer;
import java.util.Arrays;

/**
 * Minimal NAT-PMP client (RFC 6886) for routers without UPnP: maps one TCP port on the gateway and reads the
 * gateway's external address. Routers that speak PCP (RFC 6887) also answer these version 0 requests.
 */
final class NatPmpClient {
    static final int DEFAULT_PORT = 5351;
    private static final int OP_EXTERNAL_ADDRESS = 0;
    private static final int OP_MAP_TCP = 2;
    private static final int RESPONSE_FLAG = 128;
    // RFC 6886 starts at 250 ms and doubles; three tries keep the whole attempt under 2 s
    private static final int[] RETRY_TIMEOUTS_MILLIS = {250, 500, 1000};

    private final InetAddress gateway;
    private final int gatewayPort;

    NatPmpClient(final InetAddress gateway, final int gatewayPort) {
        this.gateway = gateway;
        this.gatewayPort = gatewayPort;
    }

    InetAddress getGateway() {
        return gateway;
    }

    /** @return the gateway's external IPv4 address, or null if it does not answer */
    String externalAddress() {
        final ByteBuffer response = exchange(new byte[] {0, OP_EXTERNAL_ADDRESS}, OP_EXTERNAL_ADDRESS, 12);
        if (response == null) {
            return null;
        }
        return (response.get(8) & 0xFF) + "." + (response.get(9) & 0xFF) + "."
                + (response.get(10) & 0xFF) + "." + (response.get(11) & 0xFF);
    }

    /**
     * Maps the same TCP port on both sides, or removes the mapping with a lifetime of 0.
     * @return the lifetime the gateway granted in seconds, or -1 if it refused, did not answer, or chose another port
     */
    int mapTcp(final int port, final int lifetimeSeconds) {
        final ByteBuffer request = ByteBuffer.allocate(12);
        request.put((byte) 0).put((byte) OP_MAP_TCP).putShort((short) 0)
                .putShort((short) port).putShort((short) port).putInt(lifetimeSeconds);
        final ByteBuffer response = exchange(request.array(), OP_MAP_TCP, 16);
        if (response == null) {
            return -1;
        }
        final int externalPort = response.getShort(10) & 0xFFFF;
        if (lifetimeSeconds > 0 && externalPort != port) {
            // Players would need a port Forge does not show; give it back rather than leave a mapping nobody uses
            mapTcp(port, 0);
            return -1;
        }
        return (int) Math.min(Integer.MAX_VALUE, response.getInt(12) & 0xFFFFFFFFL);
    }

    /** Sends a request and returns a successful response of at least the expected length, or null. */
    private ByteBuffer exchange(final byte[] request, final int opcode, final int expectedLength) {
        try (DatagramSocket socket = new DatagramSocket()) {
            socket.connect(gateway, gatewayPort);
            for (final int timeout : RETRY_TIMEOUTS_MILLIS) {
                socket.send(new DatagramPacket(request, request.length));
                socket.setSoTimeout(timeout);
                final byte[] buffer = new byte[16];
                final DatagramPacket packet = new DatagramPacket(buffer, buffer.length);
                try {
                    socket.receive(packet);
                } catch (final SocketTimeoutException e) {
                    continue;
                }
                if (packet.getLength() < expectedLength) {
                    continue;
                }
                final ByteBuffer response = ByteBuffer.wrap(Arrays.copyOf(buffer, packet.getLength()));
                final boolean answersRequest = response.get(0) == 0 && (response.get(1) & 0xFF) == RESPONSE_FLAG + opcode;
                return answersRequest && response.getShort(2) == 0 ? response : null;
            }
        } catch (final IOException e) {
            // No route to the gateway, or the network is down: same as no answer
        }
        return null;
    }
}
