package forge.screens.home.online;

import java.awt.Font;
import java.awt.Toolkit;
import java.awt.datatransfer.StringSelection;
import java.net.BindException;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

import javax.swing.JMenu;
import javax.swing.JPanel;
import javax.swing.SwingConstants;
import javax.swing.SwingUtilities;

import com.google.common.collect.ImmutableList;
import net.miginfocom.swing.MigLayout;

import forge.gamemodes.net.ChatMessage;
import forge.gamemodes.net.NetConnectUtil;
import forge.gui.FNetOverlay;
import forge.gui.FThreads;
import forge.gui.GuiBase;
import forge.gui.SOverlayUtils;
import forge.gui.error.BugReporter;
import forge.gui.framework.EDocID;
import forge.gui.framework.ICDoc;
import forge.gui.util.SOptionPane;
import forge.localinstance.properties.ForgeConstants;
import forge.menus.IMenuProvider;
import forge.menus.MenuUtil;
import forge.screens.home.CHomeUI;
import forge.screens.home.CLobby;
import forge.screens.home.VLobby;
import forge.screens.home.sanctioned.ConstructedGameMenu;
import forge.toolbox.FButton;
import forge.toolbox.FLabel;
import forge.toolbox.FOptionPane;
import forge.toolbox.FSkin;
import forge.util.Localizer;

public enum CSubmenuOnlineLobby implements ICDoc, IMenuProvider {
    SINGLETON_INSTANCE;

    private CLobby lobby;

    void setLobby(final VLobby lobbyView) {
        lobby = lobbyView.getController();
        initialize();
    }

    void hostGame() {
        NetConnectUtil.ensurePlayerName();
        FThreads.invokeInBackgroundThread(() -> {
            try {
                host();
            } catch (Exception ex) {
                // IntelliJ swears that BindException isn't thrown in this try block, but it is!
                if (ex.getClass() == BindException.class) {
                    SOptionPane.showErrorDialog(Localizer.getInstance().getMessage("lblUnableStartServerPortAlreadyUse"));
                    SOverlayUtils.hideOverlay();
                } else {
                    BugReporter.reportException(ex);
                }
            }
        });
    }

    void joinGame() {
        final String url = NetConnectUtil.getJoinServerUrl();
        if (url == null) { return; }

        FThreads.invokeInBackgroundThread(() -> join(url));
    }

    private void host() {
        SwingUtilities.invokeLater(() -> {
            SOverlayUtils.startGameOverlay(Localizer.getInstance().getMessage("lblStartingServer"));
            SOverlayUtils.showOverlay();
        });

        final ChatMessage result = NetConnectUtil.host(VSubmenuOnlineLobby.SINGLETON_INSTANCE, FNetOverlay.SINGLETON_INSTANCE);

        SwingUtilities.invokeLater(() -> {
            SOverlayUtils.hideOverlay();
            FNetOverlay.SINGLETON_INSTANCE.show(result);
            if (CHomeUI.SINGLETON_INSTANCE.getCurrentDocID() == EDocID.HOME_NETWORK) {
                VSubmenuOnlineLobby.SINGLETON_INSTANCE.populate();
            }
        });

        showServerAddressesDialog();
    }

    static void showServerAddressesDialog() {
        if (FThreads.isGuiThread()) {
            // Collecting the addresses queries the external IP over the network, so it can't run on the EDT.
            FThreads.invokeInBackgroundThread(CSubmenuOnlineLobby::showServerAddressesDialog);
            return;
        }
        final NetConnectUtil.ServerAddressList addresses = NetConnectUtil.collectHostedServerAddresses();
        SwingUtilities.invokeLater(() -> showServerAddressesDialog(addresses));
    }

    private static void showServerAddressesDialog(final NetConnectUtil.ServerAddressList addresses) {
        final Localizer localizer = Localizer.getInstance();

        final JPanel panel = new JPanel(new MigLayout("insets 0, gap 4 6, wrap 3", "[pref]30[pref]30[pref]"));
        panel.setOpaque(false);

        // One line on whether remote players can reach this host; the explanation is one click away
        final JPanel status = new JPanel(new MigLayout("insets 0, gap 10", "[grow][pref]"));
        status.setOpaque(false);
        status.add(new FLabel.Builder()
                .text(NetConnectUtil.describeVerdict(addresses.advice))
                .fontSize(14).fontStyle(Font.BOLD).fontAlign(SwingConstants.LEFT).build(), "growx");
        final FButton btnDetails = new FButton(localizer.getMessage("lblNetDetails"));
        btnDetails.setFont(FSkin.getFont(12));
        btnDetails.addActionListener(e -> showConnectionCheck(addresses));
        status.add(btnDetails, "w 90!, h 26!");
        panel.add(status, "span 3, growx");

        panel.add(new FLabel.Builder()
                .text(localizer.getMessage("lblChooseAddressToCopy"))
                .fontSize(12).fontAlign(SwingConstants.LEFT).build(),
                "span 3, growx, gaptop 10, gapbottom 10");

        panel.add(new FLabel.Builder().text(localizer.getMessage("lblInterface")).fontStyle(Font.BOLD).fontSize(12).fontAlign(SwingConstants.LEFT).build(), "growx");
        panel.add(new FLabel.Builder().text(localizer.getMessage("lblAddress")).fontStyle(Font.BOLD).fontSize(12).fontAlign(SwingConstants.LEFT).build(), "growx");
        panel.add(new FLabel.Builder().text("").build());

        final FOptionPane[] holder = new FOptionPane[1];
        for (int i = 0; i < addresses.urls.size(); i++) {
            final String url = addresses.urls.get(i);
            final String label = (i == addresses.starIndex) ? addresses.labels.get(i) + " \u2605" : addresses.labels.get(i);
            final FLabel lblName = new FLabel.Builder().text(label).fontSize(12).fontAlign(SwingConstants.LEFT).build();
            final FLabel lblUrl = new FLabel.Builder().text(url).fontSize(12).fontAlign(SwingConstants.LEFT).build();
            panel.add(lblName, "growx");
            panel.add(lblUrl, "growx");
            final FButton btnCopy = new FButton(localizer.getMessage("lblCopy"));
            // Greyed out, not hidden, so the host sees the address exists but players cannot use it
            if (addresses.isUnreachable(i)) {
                final FSkin.SkinColor dimmed = FSkin.getColor(FSkin.Colors.CLR_TEXT).alphaColor(100);
                lblName.setForeground(dimmed);
                lblUrl.setForeground(dimmed);
                btnCopy.setEnabled(false);
            }
            btnCopy.setFont(FSkin.getFont(11));
            btnCopy.addActionListener(e -> {
                copyToClipboard(url);
                NetConnectUtil.rememberCopiedServerUrl(url);
                holder[0].setVisible(false);
            });
            panel.add(btnCopy, "w 70!, h 24!");
        }

        // Pass null as the prompt message so dialog width is driven by the panel's
        // actual content width rather than the much-wider localised instruction line.
        holder[0] = new FOptionPane(
                null,
                localizer.getMessage("lblServerURL"),
                verdictIcon(NetConnectUtil.verdict(addresses.advice)),
                panel,
                ImmutableList.of(localizer.getMessage("lblOK")),
                0);
        holder[0].setVisible(true);
        holder[0].dispose();
    }

    private static FSkin.SkinImage verdictIcon(final NetConnectUtil.Verdict verdict) {
        return switch (verdict) {
            case READY, PRIVATE_NETWORK_READY -> FOptionPane.INFORMATION_ICON;
            case IN_DOUBT -> FOptionPane.WARNING_ICON;
            case BLOCKED -> FOptionPane.ERROR_ICON;
        };
    }

    private static FLabel paragraph(final String text, final int fontSize, final int fontStyle) {
        return new FLabel.Builder()
                .text("<html><div style='width:460px'>" + text + "</div></html>")
                .fontSize(fontSize).fontStyle(fontStyle).fontAlign(SwingConstants.LEFT).build();
    }

    private static void showConnectionCheck(final NetConnectUtil.ServerAddressList addresses) {
        final Localizer localizer = Localizer.getInstance();
        final JPanel panel = new JPanel(new MigLayout("insets 0, gap 0 6, wrap 1", "[grow]"));
        panel.setOpaque(false);
        panel.add(paragraph(localizer.getMessage("lblYourNetwork"), 14, Font.BOLD), "growx");
        panel.add(paragraph(NetConnectUtil.describeNetwork(addresses), 14, Font.PLAIN), "growx, gapbottom 12");
        final List<String> options = NetConnectUtil.describeOptions(addresses);
        panel.add(paragraph(NetConnectUtil.describeOptionsHeading(options.size()), 14, Font.BOLD), "growx");
        for (int i = 0; i < options.size(); i++) {
            panel.add(paragraph(NetConnectUtil.numberOption(i, options.size()) + options.get(i), 14, Font.PLAIN), "growx");
        }
        // The setup steps sit in the same window, so the host never juggles a third dialog
        if (NetConnectUtil.shouldOfferPrivateNetworkGuide(addresses.advice)) {
            panel.add(paragraph(localizer.getMessage("lblPrivateNetworkGuide"), 14, Font.BOLD), "growx, gaptop 12");
            final List<String> steps = NetConnectUtil.privateNetworkSteps();
            for (int i = 0; i < steps.size(); i++) {
                panel.add(paragraph((i + 1) + ". " + steps.get(i), 14, Font.PLAIN), "growx");
            }
            panel.add(linkButton(localizer.getMessage("lblOpenFullGuide"), ForgeConstants.PRIVATE_NETWORKS_WIKI_URL),
                    "h 30!, wmin 250, gaptop 8");
        }
        // No button row: the close box in the title bar dismisses it
        final FOptionPane pane = new FOptionPane(null, localizer.getMessage("lblConnectionCheck"),
                verdictIcon(NetConnectUtil.verdict(addresses.advice)), panel, ImmutableList.of(), 0);
        pane.setVisible(true);
        pane.dispose();
    }

    private static FButton linkButton(final String text, final String url) {
        final FButton button = new FButton(text);
        button.setFont(FSkin.getFont(12));
        button.addActionListener(e -> {
            try {
                GuiBase.getInterface().browseToUrl(url);
            } catch (final Exception ex) {
                BugReporter.reportException(ex);
            }
        });
        return button;
    }

    private static void copyToClipboard(final String text) {
        Toolkit.getDefaultToolkit().getSystemClipboard().setContents(new StringSelection(text), null);
    }

    private void join(final String url) {
        SwingUtilities.invokeLater(() -> {
            SOverlayUtils.startGameOverlay(Localizer.getInstance().getMessage("lblConnectingToServer"));
            SOverlayUtils.showOverlay();
        });

        final ChatMessage result = NetConnectUtil.join(url, VSubmenuOnlineLobby.SINGLETON_INSTANCE, FNetOverlay.SINGLETON_INSTANCE);
        String message = result.getMessage();
        if(Objects.equals(message, ForgeConstants.CLOSE_CONN_COMMAND)) {
            FOptionPane.showErrorDialog(Localizer.getInstance().getMessage("UnableConnectToServer", url));
            SOverlayUtils.hideOverlay();
        } else if (message != null && message.startsWith(ForgeConstants.CONN_ERROR_PREFIX)) {
            // Show detailed connection error
            String errorDetail = message.substring(ForgeConstants.CONN_ERROR_PREFIX.length());
            FOptionPane.showErrorDialog(errorDetail, Localizer.getInstance().getMessage("lblConnectionError"));
            SOverlayUtils.hideOverlay();
        } else if (Objects.equals(message, ForgeConstants.INVALID_HOST_COMMAND)) {
            FOptionPane.showErrorDialog(Localizer.getInstance().getMessage("lblDetectedInvalidHostAddress", url));
            SOverlayUtils.hideOverlay();
        } else {
            SwingUtilities.invokeLater(() -> {
                SOverlayUtils.hideOverlay();
                if (result instanceof ChatMessage) {
                    FNetOverlay.SINGLETON_INSTANCE.show(result);
                    if (CHomeUI.SINGLETON_INSTANCE.getCurrentDocID() == EDocID.HOME_NETWORK) {
                        VSubmenuOnlineLobby.SINGLETON_INSTANCE.populate();
                    }
                }
            });
        }
    }

    @Override
    public void register() {
    }

    /* (non-Javadoc)
     * @see forge.gui.home.ICSubmenu#update()
     */
    @Override
    public void update() {
        MenuUtil.setMenuProvider(this);
        if (lobby != null) {
            lobby.update();
        }
    }

    /* (non-Javadoc)
     * @see forge.gui.home.ICSubmenu#initialize()
     */
    @Override
    public void initialize() {
        if (lobby != null) {
            lobby.initialize();
        }
    }

    /* (non-Javadoc)
     * @see forge.gui.menubar.IMenuProvider#getMenus()
     */
    @Override
    public List<JMenu> getMenus() {
        final List<JMenu> menus = new ArrayList<>();
        menus.add(ConstructedGameMenu.getMenu());
        return menus;
    }
}
