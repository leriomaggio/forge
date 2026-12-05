package forge.gamemodes.net.server;

import org.testng.Assert;
import org.testng.annotations.Test;

import java.net.DatagramPacket;
import java.net.DatagramSocket;
import java.net.InetAddress;
import java.nio.ByteBuffer;
import java.util.function.Function;

public class NatPmpClientShould {

    /** Answers one request on a local port the way a gateway would, using the given response builder. */
    private static DatagramSocket fakeGateway(final Function<byte[], byte[]> respond) throws Exception {
        final DatagramSocket socket = new DatagramSocket(0, InetAddress.getLoopbackAddress());
        final Thread thread = new Thread(() -> {
            try {
                final byte[] buffer = new byte[16];
                final DatagramPacket request = new DatagramPacket(buffer, buffer.length);
                socket.receive(request);
                final byte[] reply = respond.apply(buffer);
                socket.send(new DatagramPacket(reply, reply.length, request.getSocketAddress()));
            } catch (final Exception ignored) {
                // The test fails on the client side if no answer arrives
            }
        });
        thread.setDaemon(true);
        thread.start();
        return socket;
    }

    private static byte[] mapResponse(final byte[] request, final int resultCode, final int externalPort, final int lifetime) {
        final ByteBuffer reply = ByteBuffer.allocate(16);
        reply.put((byte) 0).put((byte) 130).putShort((short) resultCode).putInt(1)
                .putShort(ByteBuffer.wrap(request).getShort(4)).putShort((short) externalPort).putInt(lifetime);
        return reply.array();
    }

    @Test(timeOut = 10_000)
    public void returnTheLifetimeTheGatewayGranted() throws Exception {
        try (DatagramSocket gateway = fakeGateway(request -> mapResponse(request, 0, 36743, 3600))) {
            final NatPmpClient client = new NatPmpClient(InetAddress.getLoopbackAddress(), gateway.getLocalPort());
            Assert.assertEquals(client.mapTcp(36743, 3600), 3600);
        }
    }

    @Test(timeOut = 10_000)
    public void failWhenTheGatewayRefusesOrPicksAnotherPort() throws Exception {
        try (DatagramSocket gateway = fakeGateway(request -> mapResponse(request, 2, 36743, 0))) {
            Assert.assertEquals(new NatPmpClient(InetAddress.getLoopbackAddress(), gateway.getLocalPort()).mapTcp(36743, 3600), -1);
        }
        try (DatagramSocket gateway = fakeGateway(request -> mapResponse(request, 0, 40000, 3600))) {
            Assert.assertEquals(new NatPmpClient(InetAddress.getLoopbackAddress(), gateway.getLocalPort()).mapTcp(36743, 3600), -1);
        }
    }

    @Test(timeOut = 10_000)
    public void readTheExternalAddress() throws Exception {
        final byte[] reply = ByteBuffer.allocate(12).put((byte) 0).put((byte) 128).putShort((short) 0).putInt(1)
                .put(new byte[] {(byte) 203, 0, 113, 7}).array();
        try (DatagramSocket gateway = fakeGateway(request -> reply)) {
            Assert.assertEquals(new NatPmpClient(InetAddress.getLoopbackAddress(), gateway.getLocalPort()).externalAddress(), "203.0.113.7");
        }
    }

    @Test(timeOut = 10_000)
    public void giveUpWhenNoGatewayAnswers() throws Exception {
        final int silentPort;
        try (DatagramSocket socket = new DatagramSocket(0, InetAddress.getLoopbackAddress())) {
            silentPort = socket.getLocalPort();
        }
        Assert.assertEquals(new NatPmpClient(InetAddress.getLoopbackAddress(), silentPort).mapTcp(36743, 3600), -1);
    }
}
