package forge.net;

import forge.gamemodes.match.GameLobby.GameLobbyData;
import forge.gamemodes.net.ChatMessage;
import forge.gamemodes.net.CompatibleObjectEncoder;
import forge.gamemodes.net.client.ClientGameLobby;
import forge.gamemodes.net.client.FGameClient;
import forge.gamemodes.net.event.MessageEvent;
import forge.gamemodes.net.server.FServerManager;
import forge.gamemodes.net.server.HostingServer;
import forge.gamemodes.net.server.ServerGameLobby;
import forge.interfaces.ILobbyListener;
import io.netty.bootstrap.Bootstrap;
import io.netty.channel.Channel;
import io.netty.channel.ChannelInitializer;
import io.netty.channel.EventLoopGroup;
import io.netty.channel.nio.NioEventLoopGroup;
import io.netty.channel.socket.SocketChannel;
import io.netty.channel.socket.nio.NioSocketChannel;
import org.testng.Assert;
import org.testng.annotations.AfterMethod;
import org.testng.annotations.BeforeMethod;
import org.testng.annotations.Test;

import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

/** A peer that has not logged in holds no seat, so nothing it sends may reach the players. */
public class PreLoginTrafficTest {
    private static final String FORGED = "Host forced AI takeover for Bob.";

    private FServerManager server;
    private int port;
    private final List<String> hostChat = new CopyOnWriteArrayList<>();
    private EventLoopGroup peerGroup;
    private FGameClient client;

    @BeforeMethod
    public void startServer() {
        TestUtils.ensureFModelInitialized();
        hostChat.clear();
        port = PortAllocator.allocatePort();
        server = FServerManager.getInstance();
        server.startServer(port);
        server.setLobby(new ServerGameLobby());
        server.setLobbyListener(new ILobbyListener() {
            @Override public void update(final GameLobbyData state, final int slot) { }
            @Override public void message(final String source, final String message, final ChatMessage.MessageType type) {
                hostChat.add(message);
            }
            @Override public void close() { }
            @Override public ClientGameLobby getLobby() {
                return null;
            }
        });
    }

    @AfterMethod(alwaysRun = true)
    public void stopServer() {
        if (client != null) {
            client.close();
        }
        if (peerGroup != null) {
            peerGroup.shutdownGracefully();
        }
        if (HostingServer.isHosting()) {
            server.stopServer();
        }
    }

    // Fails if a peer that never logged in can post to the lobby chat, where a message with no sender shows as a system notice
    @Test(timeOut = 30_000)
    public void chatBeforeLoginIsDropped() throws Exception {
        peerGroup = new NioEventLoopGroup(1);
        final Channel peer = new Bootstrap()
                .group(peerGroup)
                .channel(NioSocketChannel.class)
                .handler(new ChannelInitializer<SocketChannel>() {
                    @Override
                    protected void initChannel(final SocketChannel ch) {
                        ch.pipeline().addLast(new CompatibleObjectEncoder(null));
                    }
                })
                .connect("localhost", port).sync().channel();
        peer.writeAndFlush(new MessageEvent(FORGED)).sync();

        // A seated player's chat must still arrive; by then the server has long read the peer's message
        final CountDownLatch seated = new CountDownLatch(1);
        client = new FGameClient("Alice", new HeadlessNetworkGuiGame(), "localhost", port);
        client.addLobbyListener(new ILobbyListener() {
            @Override public void update(final GameLobbyData state, final int slot) {
                if (slot >= 0) {
                    seated.countDown();
                }
            }
            @Override public void message(final String source, final String message, final ChatMessage.MessageType type) { }
            @Override public void close() { }
            @Override public ClientGameLobby getLobby() {
                return null;
            }
        });
        client.connect();
        Assert.assertTrue(seated.await(10, TimeUnit.SECONDS), "the client was never seated");
        client.send(new MessageEvent("hello"));
        for (int i = 0; i < 500 && !hostChat.contains("hello"); i++) {
            Thread.sleep(10);
        }

        Assert.assertTrue(hostChat.contains("hello"), "a seated player's chat did not arrive");
        Assert.assertFalse(hostChat.contains(FORGED), "chat from a peer without a seat reached the lobby");
    }
}
