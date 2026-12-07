package forge.gamemodes.net;

import forge.gamemodes.match.AbstractGuiGame;
import forge.gamemodes.match.GameLobby.GameLobbyData;
import forge.gamemodes.match.LobbySlotType;
import forge.gamemodes.net.client.ClientGameLobby;
import forge.gamemodes.net.client.FGameClient;
import forge.gamemodes.net.event.IdentifiableNetEvent;
import forge.gamemodes.net.event.MessageEvent;
import forge.gamemodes.net.event.NetEvent;
import forge.gamemodes.net.server.FServerManager;
import forge.gamemodes.net.server.ServerGameLobby;
import forge.localinstance.properties.ForgeNetPreferences;
import forge.gui.GuiBase;
import forge.gui.interfaces.IGuiGame;
import forge.gui.interfaces.ILobbyView;
import forge.gui.util.SOptionPane;
import forge.interfaces.ILobbyListener;
import forge.interfaces.IUpdateable;
import forge.localinstance.properties.ForgeConstants;
import forge.localinstance.properties.ForgePreferences.FPref;
import forge.model.FModel;
import forge.player.GamePlayerUtil;
import forge.util.Localizer;
import forge.util.URLValidator;
import org.apache.commons.lang3.StringUtils;

import java.util.ArrayList;
import java.util.List;

public class NetConnectUtil {
    private NetConnectUtil() { }

    /**
     * Prompt for the server address to join. Returns null if cancelled, or the address string.
     */
    public static String getJoinServerUrl() {
        final String url = SOptionPane.showInputDialog(
                Localizer.getInstance().getMessage("lblEnterServerAddress"),
                Localizer.getInstance().getMessage("lblJoinGame"));
        if (url == null || url.isEmpty()) { return null; }

        ensurePlayerName();
        return url;
    }

    /**
     * Ensure the player name is set before connecting.
     */
    public static void ensurePlayerName() {
        if (StringUtils.isBlank(FModel.getPreferences().getPref(FPref.PLAYER_NAME))) {
            GamePlayerUtil.setPlayerName();
        }
    }

    public static ChatMessage host(final IOnlineLobby onlineLobby, final IOnlineChatInterface chatInterface) {
        final int port = FModel.getNetPreferences().getPrefInt(ForgeNetPreferences.FNetPref.NET_PORT);
        final FServerManager server = FServerManager.getInstance();
        final ServerGameLobby lobby = new ServerGameLobby();
        lobby.restoreSetup();
        final ILobbyView view = onlineLobby.setLobby(lobby);

        NetworkLogConfig.activateNetworkLogging();
        server.startServer(port);
        server.setLobby(lobby);

        lobby.setListener(new IUpdateable() {
            @Override
            public void update(final boolean fullUpdate) {
                view.update(fullUpdate);
                server.updateLobbyState();
            }
            @Override
            public void update(final int slot, final LobbySlotType type) {}
        });
        // updateSlot already routes through the IUpdateable listener above, which calls
        // updateLobbyState; calling it again here would broadcast a duplicate LobbyUpdateEvent.
        view.setPlayerChangeListener(server::updateSlot);

        server.setLobbyListener(new ILobbyListener() {
            @Override
            public void update(final GameLobbyData state, final int slot) {
                // NO-OP, lobby connected directly
            }
            @Override
            public void message(final String source, final String message, final ChatMessage.MessageType type) {
                chatInterface.addMessage(new ChatMessage(source, message, type));
            }
            @Override
            public void close() {
                // NO-OP, server can't receive close message
            }
            @Override
            public ClientGameLobby getLobby() {
                return null;
            }
        });
        server.setDraftHandler(view.getDraftHandler());
        chatInterface.setGameClient(new IRemote() {
            @Override
            public void send(final NetEvent event) {
                if (event instanceof MessageEvent message) {
                    if (server.handleCommand(message.getMessage())) {
                        return;
                    }
                    server.broadcast(event);
                }
            }
            @Override
            public Object sendAndWait(final IdentifiableNetEvent event) {
                send(event);
                return null;
            }
        });

        view.update(true);

        server.broadcast(new MessageEvent(server.formatAfkTimeoutMessage()));

        return new ChatMessage(null, Localizer.getInstance().getMessage("lblHostingPortOnN", String.valueOf(port)));
    }

    /**
     * Snapshot of the hosted server's reachable addresses, used by the desktop and mobile
     * server-URL dialogs. {@code starIndex} is the row to mark as suggested: the previously
     * remembered URL if it is still listed, else the private network address when the advice prefers it,
     * else the first row.
     */
    public static final class ServerAddressList {
        public final List<String> labels;
        public final List<String> urls;
        public final int starIndex;
        public final NetworkDiagnosis.Advice advice;
        /** The address the host's router reported on its internet side, or null; the target of an outer router forward. */
        public final String routerWanAddress;
        /** The External (WAN) row, or -1 when the public address lookup failed. */
        private final int externalIndex;

        ServerAddressList(final List<String> labels, final List<String> urls, final int starIndex,
                final NetworkDiagnosis.Advice advice, final String routerWanAddress, final int externalIndex) {
            this.labels = labels;
            this.urls = urls;
            this.starIndex = starIndex;
            this.advice = advice;
            this.routerWanAddress = routerWanAddress;
            this.externalIndex = externalIndex;
        }

        /** True for the external address when the provider or a mobile network blocks incoming connections. */
        public boolean isUnreachable(final int index) {
            return index == externalIndex && externalIndex >= 0
                    && advice.route() == NetworkDiagnosis.Route.PRIVATE_NETWORK;
        }
    }

    public static ServerAddressList collectHostedServerAddresses() {
        final ForgeNetPreferences netPrefs = FModel.getNetPreferences();
        final int port = netPrefs.getPrefInt(ForgeNetPreferences.FNetPref.NET_PORT);
        final String externalAddress = FServerManager.getExternalAddress();

        // With suggestions off, Forge does not look for a private network app at all
        final NetworkDiagnosis.Advice advice = NetworkDiagnosis.advise(
                FServerManager.getInstance().diagnoseNetwork(externalAddress),
                suggestsPrivateNetworks() ? FServerManager.detectPrivateNetwork() : null);
        final List<String> labels = new ArrayList<>();
        final List<String> urls = new ArrayList<>();
        if (externalAddress != null) {
            labels.add("External (WAN)");
            urls.add(externalAddress + ":" + port);
        }
        final boolean onMobileNetwork = advice.network() == NetworkDiagnosis.Kind.MOBILE;
        for (final java.util.Map.Entry<String, String> entry : FServerManager.getAllLocalAddresses(onMobileNetwork).entrySet()) {
            labels.add(entry.getKey());
            urls.add(entry.getValue() + ":" + port);
        }

        // Brackets keep the port apart from the address, and URLValidator and InetAddress accept that form
        for (final String ipv6 : FServerManager.getGlobalIpv6Addresses()) {
            labels.add("IPv6");
            urls.add("[" + ipv6 + "]:" + port);
        }

        final int externalIndex = externalAddress != null ? 0 : -1;
        final boolean externalUnreachable = externalIndex >= 0 && advice.route() == NetworkDiagnosis.Route.PRIVATE_NETWORK;
        final String rememberedUrl = netPrefs.getPref(ForgeNetPreferences.FNetPref.NET_LAST_COPIED_URL);
        int starIndex = urls.indexOf(rememberedUrl);
        if (starIndex < 0 || (externalUnreachable && starIndex == externalIndex)) {
            // Suggest the address the advice points to: the private network when the direct route is in doubt and one is up
            final int privateIndex = advice.privateNetwork() == null
                    ? -1 : urls.indexOf(advice.privateNetwork().address() + ":" + port);
            if (advice.preferPrivateNetworkAddress() && privateIndex >= 0) {
                starIndex = privateIndex;
            } else {
                // Otherwise the first address players can use, which skips an unreachable external one
                final int first = externalUnreachable ? 1 : 0;
                starIndex = urls.size() > first ? first : -1;
            }
        }
        return new ServerAddressList(labels, urls, starIndex, advice,
                FServerManager.getInstance().getRouterWanAddress(), externalIndex);
    }

    public static void rememberCopiedServerUrl(final String url) {
        final ForgeNetPreferences netPrefs = FModel.getNetPreferences();
        netPrefs.setPref(ForgeNetPreferences.FNetPref.NET_LAST_COPIED_URL, url);
        netPrefs.save();
    }

    private static final int TEST_CONNECTION_TIMEOUT_MILLIS = 5_000;

    /** How the network check rates the host's reach, for the one-line status in the address dialog. */
    public enum Verdict { READY, PRIVATE_NETWORK_READY, IN_DOUBT, BLOCKED }

    public static Verdict verdict(final NetworkDiagnosis.Advice advice) {
        // A connected private network app reaches players on it whatever the router does
        if (advice.preferPrivateNetworkAddress()) {
            return Verdict.PRIVATE_NETWORK_READY;
        }
        return switch (advice.route()) {
            case DIRECT -> Verdict.READY;
            case PRIVATE_NETWORK -> Verdict.BLOCKED;
            case FORWARD_OUTER_ROUTER, FORWARD_MANUALLY -> Verdict.IN_DOUBT;
        };
    }

    public static String describeVerdict(final NetworkDiagnosis.Advice advice) {
        return Localizer.getInstance().getMessage(switch (verdict(advice)) {
            case READY -> "lblNetVerdictReady";
            case PRIVATE_NETWORK_READY -> "lblNetVerdictPrivateNetworkReady";
            case IN_DOUBT -> "lblNetVerdictInDoubt";
            case BLOCKED -> "lblNetVerdictBlocked";
        });
    }

    /** What the check found about the host's network, for the Connection check dialog. */
    public static String describeNetwork(final ServerAddressList addresses) {
        final Localizer localizer = Localizer.getInstance();
        return switch (addresses.advice.route()) {
            case DIRECT -> localizer.getMessage("lblNetworkDirect", hostedPort());
            case FORWARD_OUTER_ROUTER -> localizer.getMessage("lblNetworkDoubleNat", addresses.routerWanAddress);
            case PRIVATE_NETWORK -> localizer.getMessage(addresses.advice.network() == NetworkDiagnosis.Kind.MOBILE
                    ? "lblNetworkMobile" : "lblNetworkCgnat");
            case FORWARD_MANUALLY -> localizer.getMessage("lblNetworkUnknown");
        };
    }

    /** What the host can do about it, best option first, for the Connection check dialog. */
    public static List<String> describeOptions(final ServerAddressList addresses) {
        final Localizer localizer = Localizer.getInstance();
        final List<String> options = new ArrayList<>();
        switch (addresses.advice.route()) {
            case DIRECT -> options.add(localizer.getMessage("lblOptionShareExternal"));
            case FORWARD_OUTER_ROUTER -> options.add(
                    localizer.getMessage("lblOptionForwardOuter", hostedPort(), addresses.routerWanAddress));
            case FORWARD_MANUALLY -> options.add(
                    localizer.getMessage("lblOptionForwardManually", hostedPort(), FServerManager.getLocalAddress()));
            case PRIVATE_NETWORK -> { }
        }
        if (!suggestsPrivateNetworks()) {
            if (addresses.advice.route() == NetworkDiagnosis.Route.PRIVATE_NETWORK) {
                options.add(localizer.getMessage("lblOptionSamePrivateNetwork"));
            }
        } else if (addresses.advice.route() != NetworkDiagnosis.Route.DIRECT) {
            final NetworkDiagnosis.PrivateNetwork privateNetwork = addresses.advice.privateNetwork();
            if (privateNetwork == null) {
                options.add(localizer.getMessage("lblOptionPrivateNetwork"));
            } else {
                final String app = NetworkDiagnosis.GENERIC_PRIVATE_NETWORK.equals(privateNetwork.label())
                        ? localizer.getMessage("lblYourPrivateNetwork") : privateNetwork.label();
                options.add(localizer.getMessage("lblOptionPrivateNetworkUp", app, privateNetwork.address()));
            }
        }
        return options;
    }

    /** The heading above the options: with more than one, it says the host only needs one of them. */
    public static String describeOptionsHeading(final int optionCount) {
        return Localizer.getInstance().getMessage(optionCount > 1 ? "lblPickOneOption" : "lblWhatYouCanDo");
    }

    /** "Option 1: " and so on when there are alternatives, nothing for a single option. */
    public static String numberOption(final int index, final int optionCount) {
        return optionCount > 1 ? Localizer.getInstance().getMessage("lblOptionNumber", String.valueOf(index + 1)) + " " : "";
    }

    /** Whether to offer the private network guide: the direct route cannot work, or may not. */
    public static boolean shouldOfferPrivateNetworkGuide(final NetworkDiagnosis.Advice advice) {
        return suggestsPrivateNetworks() && advice.route() != NetworkDiagnosis.Route.DIRECT;
    }

    /** Whether the host wants private network apps offered as a way to play; see the network settings. */
    public static boolean suggestsPrivateNetworks() {
        return FModel.getNetPreferences().getPrefBoolean(ForgeNetPreferences.FNetPref.NET_SUGGEST_PRIVATE_NETWORKS);
    }

    /** The short version of the private network guide; the wiki page has the full one. */
    public static List<String> privateNetworkSteps() {
        final Localizer localizer = Localizer.getInstance();
        return List.of(localizer.getMessage("lblPrivateNetworkStep1"), localizer.getMessage("lblPrivateNetworkStep2"),
                localizer.getMessage("lblPrivateNetworkStep3"), localizer.getMessage("lblPrivateNetworkStep4"));
    }

    private static String hostedPort() {
        return String.valueOf(FModel.getNetPreferences().getPrefInt(ForgeNetPreferences.FNetPref.NET_PORT));
    }


    /** Tries to reach a "host[:port]" address the way joining would, without logging in. Call it off the UI thread. */
    public static NetworkDiagnosis.Reachability testConnection(final String url) {
        final URLValidator.HostPort hostPort = URLValidator.parseURL(url);
        if (hostPort == null) {
            return NetworkDiagnosis.Reachability.INVALID_ADDRESS;
        }
        final int port = hostPort.port() == -1
                ? Integer.parseInt(ForgeNetPreferences.FNetPref.NET_PORT.getDefault()) : hostPort.port();
        return NetworkDiagnosis.testConnection(hostPort.host(), port, TEST_CONNECTION_TIMEOUT_MILLIS);
    }

    public static ChatMessage join(final String url, final IOnlineLobby onlineLobby, final IOnlineChatInterface chatInterface) {
        final IGuiGame gui = GuiBase.getInterface().getNewGuiGame();
        String hostname;
        int port;

        URLValidator.HostPort hostPort = URLValidator.parseURL(url);
        if (hostPort == null) {
            return new ChatMessage(null, ForgeConstants.INVALID_HOST_COMMAND);
        }

        hostname = hostPort.host();
        port = hostPort.port();
        if (port == -1) port = Integer.valueOf(ForgeNetPreferences.FNetPref.NET_PORT.getDefault());

        final FGameClient client = new FGameClient(FModel.getPreferences().getPref(FPref.PLAYER_NAME), gui, hostname, port);
        onlineLobby.setClient(client);
        chatInterface.setGameClient(client);
        final ClientGameLobby lobby = new ClientGameLobby();
        final ILobbyView view =  onlineLobby.setLobby(lobby);
        lobby.setListener(view);
        if (gui instanceof AbstractGuiGame agg) {
            agg.setClientLobby(lobby);
        }
        client.addLobbyListener(new ILobbyListener() {
            @Override
            public void message(final String source, final String message, final ChatMessage.MessageType type) {
                chatInterface.addMessage(new ChatMessage(source, message, type));
            }
            @Override
            public void update(final GameLobbyData state, final int slot) {
                lobby.setLocalPlayer(slot);
                lobby.setData(state);
            }
            @Override
            public void close() {
                onlineLobby.closeConn(Localizer.getInstance().getMessage("lblYourConnectionToHostWasInterrupted", url));
            }
            @Override
            public ClientGameLobby getLobby() {
                return lobby;
            }
        });
        client.setDraftHandler(view.getDraftHandler());
        view.setPlayerChangeListener((index, event) -> client.send(event));

        NetworkLogConfig.activateNetworkLogging();
        try {
            client.connect();
        }
        catch (Exception ex) {
            // Return error with details for GUI display
            String errorDetail = getConnectionErrorMessage(ex, hostname, port);
            return new ChatMessage(null, ForgeConstants.CONN_ERROR_PREFIX + errorDetail);
        }

        return new ChatMessage(null, Localizer.getInstance().getMessage("lblConnectedIPPort", hostname, String.valueOf(port)));
    }

    /**
     * Generate a user-friendly error message for connection failures.
     */
    // A timeout or missing route usually means the host's network does not let players in, or the private network is not up
    private static void appendUnreachableHint(final StringBuilder sb, final String hostname) {
        sb.append("\n\n");
        final String hint;
        if (NetworkDiagnosis.isSharedAddressSpace(hostname)) {
            hint = "lblUnreachablePrivateNetworkHint";
        } else {
            hint = suggestsPrivateNetworks() ? "lblUnreachableHostHint" : "lblUnreachableHostHintNoSuggestion";
        }
        sb.append(Localizer.getInstance().getMessage(hint));
    }

    private static String getConnectionErrorMessage(Exception ex, String hostname, int port) {
        Localizer localizer = Localizer.getInstance();
        StringBuilder sb = new StringBuilder();

        // Get the root cause for better error messages
        Throwable cause = ex.getCause() != null ? ex.getCause() : ex;
        String causeName = cause.getClass().getSimpleName();

        sb.append(localizer.getMessage("lblConnectionFailedTo", hostname, port));
        sb.append("\n\n");

        // Provide specific messages for common error types
        if (causeName.contains("ConnectException") || causeName.contains("ConnectionRefused")) {
            sb.append(localizer.getMessage("lblConnectionRefused"));
        } else if (causeName.contains("UnknownHost")) {
            sb.append(localizer.getMessage("lblUnknownHost"));
        } else if (causeName.contains("Timeout") || causeName.contains("TimedOut")) {
            sb.append(localizer.getMessage("lblConnectionTimeout"));
            appendUnreachableHint(sb, hostname);
        } else if (causeName.contains("NoRouteToHost")) {
            sb.append(localizer.getMessage("lblNoRouteToHost"));
            appendUnreachableHint(sb, hostname);
        } else {
            // Generic error with the exception message
            String msg = cause.getMessage();
            if (msg != null && !msg.isEmpty()) {
                sb.append(msg);
            } else {
                sb.append(causeName);
            }
        }

        return sb.toString();
    }
}
