package forge.screens.online;

import com.badlogic.gdx.utils.Align;
import com.google.common.collect.ImmutableList;

import forge.Forge;
import forge.assets.FSkinColor;
import forge.assets.FSkinFont;
import forge.assets.FSkinImage;
import forge.gamemodes.net.NetConnectUtil;
import forge.gui.FThreads;
import forge.gui.GuiBase;
import forge.gui.error.BugReporter;
import forge.localinstance.properties.ForgeConstants;
import forge.toolbox.FButton;
import forge.toolbox.FLabel;
import forge.toolbox.FOptionPane;
import forge.toolbox.FScrollPane;
import forge.toolbox.FTextArea;
import forge.util.Localizer;
import forge.util.Utils;

import java.util.List;

/**
 * Mobile equivalent of the desktop "Server URL" dialog. Lists every reachable address
 * (External + each local interface) with its own Copy button. Auto-copies and stars
 * the previously remembered URL so repeat hosts on the same network don't need to
 * pick the same row each time.
 */
public final class ServerAddressesDialog {
    private ServerAddressesDialog() { }

    private static final float SIDE_PADDING = Utils.scale(10);
    private static final float ROW_GAP = Utils.scale(8);
    private static final float ROW_PADDING = Utils.scale(10);
    private static final float COPY_BTN_WIDTH = Utils.AVG_FINGER_WIDTH * 1.1f;
    private static final float COPY_BTN_HEIGHT = Utils.AVG_FINGER_HEIGHT * 0.9f;

    public static void show() {
        if (FThreads.isGuiThread()) {
            // Collecting the addresses queries the external IP over the network, so it can't run on the render thread.
            FThreads.invokeInBackgroundThread(ServerAddressesDialog::show);
            return;
        }
        final NetConnectUtil.ServerAddressList addresses = NetConnectUtil.collectHostedServerAddresses();
        FThreads.invokeInEdtLater(() -> display(addresses));
    }

    private static void display(final NetConnectUtil.ServerAddressList addresses) {
        final Localizer localizer = Localizer.getInstance();
        if (addresses.starIndex >= 0) {
            GuiBase.getInterface().copyToClipboard(addresses.urls.get(addresses.starIndex));
        }

        // One line on whether remote players can reach this host; Details explains it
        final String prompt = NetConnectUtil.describeVerdict(addresses.advice)
                + "\n\n" + localizer.getMessage("lblChooseAddressToCopy");
        final FOptionPane[] holder = new FOptionPane[1];
        final AddressList list = new AddressList(addresses, holder, localizer);
        holder[0] = new FOptionPane(
                prompt,
                FSkinFont.get(14),
                localizer.getMessage("lblServerURL"),
                verdictIcon(NetConnectUtil.verdict(addresses.advice)),
                list,
                ImmutableList.of(localizer.getMessage("lblOK"), localizer.getMessage("lblNetDetails")),
                0,
                result -> {
                    if (result != null && result == 1) {
                        showConnectionCheck(addresses);
                    }
                });
        holder[0].show();
    }

    private static void showConnectionCheck(final NetConnectUtil.ServerAddressList addresses) {
        final Localizer localizer = Localizer.getInstance();
        final List<String> options = NetConnectUtil.describeOptions(addresses);
        final StringBuilder text = new StringBuilder()
                .append(localizer.getMessage("lblYourNetwork")).append('\n')
                .append(NetConnectUtil.describeNetwork(addresses)).append("\n\n")
                .append(NetConnectUtil.describeOptionsHeading(options.size()));
        for (int i = 0; i < options.size(); i++) {
            text.append('\n').append(NetConnectUtil.numberOption(i, options.size())).append(options.get(i));
        }
        // The setup steps sit in the same dialog, so the host never juggles a third one
        final boolean offerGuide = NetConnectUtil.shouldOfferPrivateNetworkGuide(addresses.advice);
        if (offerGuide) {
            text.append("\n\n").append(localizer.getMessage("lblPrivateNetworkGuide"));
            final List<String> steps = NetConnectUtil.privateNetworkSteps();
            for (int i = 0; i < steps.size(); i++) {
                text.append('\n').append(i + 1).append(". ").append(steps.get(i));
            }
        }
        final List<String> buttons = offerGuide
                ? ImmutableList.of(localizer.getMessage("lblOpenFullGuide"), localizer.getMessage("lblClose"))
                : ImmutableList.of(localizer.getMessage("lblClose"));
        FOptionPane.showOptionDialog(text.toString(), FSkinFont.get(14), localizer.getMessage("lblConnectionCheck"),
                verdictIcon(NetConnectUtil.verdict(addresses.advice)), buttons, buttons.size() - 1, result -> {
                    if (offerGuide && result != null && result == 0) {
                        browse(ForgeConstants.PRIVATE_NETWORKS_WIKI_URL);
                    }
                });
    }

    private static FSkinImage verdictIcon(final NetConnectUtil.Verdict verdict) {
        return switch (verdict) {
            case READY, PRIVATE_NETWORK_READY -> FOptionPane.INFORMATION_ICON;
            case IN_DOUBT -> FOptionPane.WARNING_ICON;
            case BLOCKED -> FOptionPane.ERROR_ICON;
        };
    }

    private static void browse(final String url) {
        try {
            GuiBase.getInterface().browseToUrl(url);
        } catch (final Exception e) {
            BugReporter.reportException(e);
        }
    }

    private static final class AddressList extends FScrollPane {
        private final FLabel[] labels;
        private final FLabel[] urls;
        private final FButton[] copyButtons;
        private final FTextArea footer;
        private final FSkinFont labelFont = FSkinFont.get(12);
        private final FSkinFont urlFont = FSkinFont.get(14);

        AddressList(final NetConnectUtil.ServerAddressList addresses, final FOptionPane[] holder, final Localizer localizer) {
            final int n = addresses.urls.size();
            labels = new FLabel[n];
            urls = new FLabel[n];
            copyButtons = new FButton[n];

            for (int i = 0; i < n; i++) {
                final String url = addresses.urls.get(i);
                final FLabel.Builder labelBuilder = new FLabel.Builder()
                        .text(addresses.labels.get(i))
                        .font(labelFont)
                        .align(Align.left)
                        .textColor(FSkinColor.get(FSkinColor.Colors.CLR_TEXT));
                if (i == addresses.starIndex) {
                    labelBuilder.icon(FSkinImage.STAR_FILLED).iconScaleFactor(1f);
                }
                labels[i] = add(labelBuilder.build());
                urls[i] = add(new FLabel.Builder()
                        .text(url)
                        .font(urlFont)
                        .align(Align.left)
                        .textColor(FSkinColor.get(FSkinColor.Colors.CLR_TEXT))
                        .build());
                final FButton btnCopy = new FButton(localizer.getMessage("lblCopy"));
                btnCopy.setCommand(e -> {
                    GuiBase.getInterface().copyToClipboard(url);
                    NetConnectUtil.rememberCopiedServerUrl(url);
                    if (holder[0] != null) {
                        holder[0].hide();
                    }
                });
                copyButtons[i] = add(btnCopy);
            }

            if (addresses.starIndex >= 0) {
                footer = new FTextArea(false,
                        localizer.getMessage("lblServerUrlCopiedToClipboard", addresses.urls.get(addresses.starIndex)));
                footer.setFont(FSkinFont.get(11));
                add(footer);
            } else {
                footer = null;
            }

            final float contentWidth = Forge.getScreenWidth() - 2 * FOptionPane.PADDING - 2 * SIDE_PADDING;
            // Reserve some headroom for the icon + prompt + buttons that sit above and below the scroll viewport.
            final float maxVisibleHeight = FOptionPane.getMaxDisplayObjHeight() * 0.85f;
            setHeight(Math.min(computeFullHeight(contentWidth), maxVisibleHeight));
        }

        private float computeFullHeight(final float contentWidth) {
            final float rowTextHeight = labelFont.getLineHeight() + urlFont.getLineHeight();
            final float rowHeight = Math.max(rowTextHeight, COPY_BTN_HEIGHT) + 2 * ROW_PADDING;
            float h = rowHeight * labels.length;
            if (footer != null) {
                h += ROW_GAP + footer.getPreferredHeight(contentWidth) + SIDE_PADDING;
            }
            return h;
        }

        @Override
        protected ScrollBounds layoutAndGetScrollBounds(final float visibleWidth, final float visibleHeight) {
            final float contentX = SIDE_PADDING;
            final float contentWidth = visibleWidth - 2 * SIDE_PADDING;
            float y = 0;

            final float rowTextHeight = labelFont.getLineHeight() + urlFont.getLineHeight();
            final float rowHeight = Math.max(rowTextHeight, COPY_BTN_HEIGHT) + 2 * ROW_PADDING;
            final float btnWidth = Math.min(COPY_BTN_WIDTH, contentWidth * 0.25f);
            final float textX = contentX + btnWidth + 2 * ROW_PADDING;
            final float textWidth = contentWidth - btnWidth - 2 * ROW_PADDING;

            for (int i = 0; i < labels.length; i++) {
                final float rowTop = y + ROW_PADDING;
                final float labelHeight = labelFont.getLineHeight();
                final float urlHeight = urlFont.getLineHeight();
                copyButtons[i].setBounds(contentX, y + (rowHeight - COPY_BTN_HEIGHT) / 2, btnWidth, COPY_BTN_HEIGHT);
                labels[i].setBounds(textX, rowTop, textWidth, labelHeight);
                urls[i].setBounds(textX, rowTop + labelHeight, textWidth, urlHeight);
                y += rowHeight;
            }

            if (footer != null) {
                y += ROW_GAP;
                footer.setBounds(contentX, y, contentWidth, footer.getPreferredHeight(contentWidth));
                y += footer.getHeight() + SIDE_PADDING;
            }

            return new ScrollBounds(visibleWidth, y);
        }
    }
}
