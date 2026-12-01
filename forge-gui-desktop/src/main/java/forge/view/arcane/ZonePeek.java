package forge.view.arcane;

import java.awt.AWTEvent;
import java.awt.Color;
import java.awt.Component;
import java.awt.Dimension;
import java.awt.Graphics;
import java.awt.KeyboardFocusManager;
import java.awt.KeyEventDispatcher;
import java.awt.Point;
import java.awt.Rectangle;
import java.awt.Toolkit;
import java.awt.event.AWTEventListener;
import java.awt.event.KeyEvent;
import java.awt.event.MouseEvent;
import java.util.ArrayList;
import java.util.List;

import javax.swing.BorderFactory;
import javax.swing.JComponent;
import javax.swing.JPanel;
import javax.swing.JPopupMenu;
import javax.swing.ScrollPaneConstants;
import javax.swing.SwingUtilities;

import forge.Singletons;
import forge.game.card.CardView;
import forge.game.player.PlayerView;
import forge.game.zone.ZoneType;
import forge.gui.framework.DragCell;
import forge.screens.match.CMatchUI;
import forge.toolbox.FButton;
import forge.toolbox.FLabel;
import forge.toolbox.FScrollPane;
import forge.toolbox.FSkin;
import forge.toolbox.FSkinStyle;
import forge.toolbox.ModernPaint;
import forge.toolbox.MouseTriggerEvent;
import forge.toolbox.special.PlayerDetailsPanel;
import forge.util.Localizer;
import forge.util.collect.FCollectionView;
import forge.view.FView;
import net.miginfocom.swing.MigLayout;

/**
 * A quick look at one player's zone, shown inside the match window beside the tile that
 * opened it. Its cards can be clicked like anywhere else. It closes on Esc, on the close
 * button, on a second click of the tile or on a click outside it, and it can hand the zone
 * over to a window of its own or to a tab beside the hand.
 */
public final class ZonePeek extends JPanel {
    private static final long serialVersionUID = 1L;

    private static final int SHADOW = 4;
    private static final int GAP = 8;
    private static final int MAX_W = 560;
    private static final int MAX_H = 460;

    private static ZonePeek open;
    // opened for a choice: it stays until the choice ends, the player closes it or hands it on
    private boolean pinned;

    private final CMatchUI matchUI;
    private final PlayerView player;
    private final ZoneType zone;
    private final JComponent anchor;
    private final FScrollPane scroller = new FScrollPane(false,
            ScrollPaneConstants.VERTICAL_SCROLLBAR_AS_NEEDED, ScrollPaneConstants.HORIZONTAL_SCROLLBAR_NEVER);
    private final PeekArea area;
    private final FLabel title;
    private final JPanel header;

    private final AWTEventListener outsideClick = event -> {
        if (event.getID() != MouseEvent.MOUSE_PRESSED || !(event.getSource() instanceof Component)) {
            return;
        }
        final Component source = (Component) event.getSource();
        if (SwingUtilities.isDescendingFrom(source, this) || SwingUtilities.isDescendingFrom(source, getAnchor())
                || SwingUtilities.getAncestorOfClass(JPopupMenu.class, source) != null) {
            return;
        }
        if (!pinned) {
            close();
        }
    };

    private static final KeyEventDispatcher ESCAPE = e -> {
        if (open != null && !open.pinned && e.getID() == KeyEvent.KEY_PRESSED && e.getKeyCode() == KeyEvent.VK_ESCAPE) {
            close();
            return true;
        }
        return false;
    };

    /** Whether a peek is showing this player's zone. */
    public static boolean isShowing(final PlayerView player, final ZoneType zone) {
        return open != null && open.zone == zone && open.player.equals(player);
    }

    /** Opens a peek at the zone beside the anchor, or closes it if that zone is already showing. */
    public static void toggle(final CMatchUI matchUI, final PlayerView player, final ZoneType zone, final JComponent anchor) {
        if (isShowing(player, zone)) {
            close();
            return;
        }
        close();
        open = new ZonePeek(matchUI, player, zone, anchor);
        open.attach();
    }

    /**
     * Opens a peek at the zone for a choice from its cards. It stays open through clicks
     * elsewhere and Esc until {@link #unpin} ends the choice.
     */
    public static void pin(final CMatchUI matchUI, final PlayerView player, final ZoneType zone, final JComponent anchor) {
        if (!isShowing(player, zone)) {
            close();
            open = new ZonePeek(matchUI, player, zone, anchor);
            open.attach();
        }
        open.pinned = true;
    }

    /** Closes the peek a choice opened, unless the player has closed or handed it on already. */
    public static void unpin() {
        if (open != null && open.pinned) {
            close();
        }
    }

    /** Closes the peek, if one is showing. */
    public static void close() {
        final ZonePeek peek = open;
        if (peek == null) {
            return;
        }
        open = null;
        peek.detach();
    }

    static void refresh(final PlayerView player, final ZoneType zone) {
        if (isShowing(player, zone)) {
            open.refreshCards();
        }
    }

    static void refreshAll() {
        if (open != null) {
            open.refreshCards();
        }
    }

    private ZonePeek(final CMatchUI matchUI0, final PlayerView player0, final ZoneType zone0, final JComponent anchor0) {
        matchUI = matchUI0;
        player = player0;
        zone = zone0;
        anchor = anchor0;
        setOpaque(false);
        setLayout(new MigLayout("insets " + (SHADOW + 8) + ", gap 6, wrap 1"));

        final Localizer localizer = Localizer.getInstance();
        title = new FLabel.Builder().icon(FSkin.getImage(PlayerDetailsPanel.iconFromZone(zone)))
                .iconScaleFactor(0.8).fontSize(13).build();
        final FButton popOut = headerButton(localizer.getMessage("lblPeekPopOut"), localizer.getMessage("lblPeekPopOutTip"));
        popOut.addActionListener(e -> {
            close();
            FloatingZone.show(matchUI, player, zone);
        });
        final FButton dock = headerButton(localizer.getMessage("lblPeekDock"), localizer.getMessage("lblPeekDockTip"));
        dock.addActionListener(e -> {
            close();
            FloatingZone.dock(matchUI, player, zone);
        });
        final FLabel closer = new FLabel.Builder().text("\u00d7").fontSize(18).hoverable()
                .tooltip(localizer.getMessage("lblPeekCloseTip")).cmdClick(ZonePeek::close).build();

        header = new JPanel(new MigLayout("insets 0, gap 6", "[grow][][][]"));
        header.setOpaque(false);
        header.add(title, "growx, wmin 0");
        header.add(popOut, "h 26px!, wmin pref");
        header.add(dock, "h 26px!, wmin pref");
        header.add(closer, "w 26px!, h 26px!");
        add(header, "growx");

        area = new PeekArea(matchUI, scroller);
        area.setVertical(true);
        area.setOpaque(false);
        scroller.setViewportView(area);
        scroller.setOpaque(false);
        scroller.getViewport().setOpaque(false);
        add(scroller, "grow, push");
    }

    private JComponent getAnchor() {
        return anchor;
    }

    private void attach() {
        final JComponent lpn = Singletons.getView().getLpnDocument();
        lpn.add(this, FView.OVERLAY_LAYER, 0);
        place(lpn);
        refreshCards();
        Toolkit.getDefaultToolkit().addAWTEventListener(outsideClick, AWTEvent.MOUSE_EVENT_MASK);
        KeyboardFocusManager.getCurrentKeyboardFocusManager().addKeyEventDispatcher(ESCAPE);
        revalidate();
        repaint();
    }

    private void detach() {
        Toolkit.getDefaultToolkit().removeAWTEventListener(outsideClick);
        KeyboardFocusManager.getCurrentKeyboardFocusManager().removeKeyEventDispatcher(ESCAPE);
        final JComponent lpn = Singletons.getView().getLpnDocument();
        final Rectangle was = getBounds();
        lpn.remove(this);
        lpn.repaint(was);
    }

    // FButton drops its margin with its border, so the text would run over the rounded ends
    private static FButton headerButton(final String text, final String tip) {
        final FButton button = new FButton(text);
        button.setFont(FSkin.getBoldFont(12));
        button.setBorder(BorderFactory.createEmptyBorder(0, 14, 0, 14));
        button.setToolTipText(tip);
        return button;
    }

    // Beside the cell the tile sits in, on the side with more room. Level with the top of a
    // tile in the upper half of the window, and with the bottom of one in the lower half.
    private void place(final JComponent lpn) {
        final int fits = header.getMinimumSize().width + 2 * (SHADOW + 8);
        final int w = Math.min(lpn.getWidth(), Math.max(fits, Math.min(MAX_W, lpn.getWidth() * 2 / 5)));
        final int h = Math.min(MAX_H, lpn.getHeight() * 3 / 5);
        final Component cell = SwingUtilities.getAncestorOfClass(DragCell.class, anchor);
        final Component side = cell != null ? cell : anchor;
        final Point at = SwingUtilities.convertPoint(side.getParent(), side.getLocation(), lpn);
        final Point tile = SwingUtilities.convertPoint(anchor.getParent(), anchor.getLocation(), lpn);
        final int roomLeft = at.x;
        final int roomRight = lpn.getWidth() - (at.x + side.getWidth());
        int x = roomLeft >= roomRight ? at.x - w - GAP + SHADOW : at.x + side.getWidth() + GAP - SHADOW;
        x = Math.max(0, Math.min(x, lpn.getWidth() - w));
        final boolean lower = tile.y + anchor.getHeight() / 2 > lpn.getHeight() / 2;
        final int wanted = lower ? tile.y + anchor.getHeight() + SHADOW + 8 - h : tile.y - SHADOW - 8;
        final int y = Math.max(0, Math.min(wanted, lpn.getHeight() - h));
        setBounds(x, y, w, h);
        validate();
    }

    private void refreshCards() {
        final List<CardPanel> panels = new ArrayList<>();
        final FCollectionView<CardView> cards = player.getCards(zone);
        if (!cards.isEmpty()) {
            final List<CardView> list = new ArrayList<>();
            for (final CardView card : matchUI.isNetGame() ? cards.threadSafeIterable() : cards) {
                list.add(card);
            }
            if (zone == ZoneType.Flashback) {
                list.sort(FloatingZone.ZONE_ORDER_COMPARATOR);
            }
            for (final CardView card : list) {
                CardPanel panel = area.getCardPanel(card.getId());
                if (panel == null) {
                    panel = new CardPanel(matchUI, card);
                    panel.setDisplayEnabled(true);
                } else {
                    panel.setCard(card);
                }
                if (zone == ZoneType.Flashback && card.getZone() != null) {
                    panel.setZoneBanner(card.getZone().getTranslatedName().toUpperCase(), card.getZone());
                }
                panels.add(panel);
            }
        }
        area.setCardPanels(panels);
        final String name = zone.getTranslatedName();
        final String heading = name.isEmpty() ? name : Character.toUpperCase(name.charAt(0)) + name.substring(1);
        title.setText(heading + " \u00b7 " + player.getName() + " \u00b7 " + panels.size());
        revalidate();
        repaint();
    }

    @Override
    public Dimension getPreferredSize() {
        return getSize();
    }

    @Override
    protected void paintComponent(final Graphics g) {
        final int x = SHADOW, y = SHADOW, w = getWidth() - SHADOW * 2, h = getHeight() - SHADOW * 2;
        final Color fill = FSkin.getColor(FSkin.Colors.CLR_THEME2).getColor();
        final Color border = FSkin.getColor(FSkin.Colors.CLR_BORDERS).getColor();
        if (FSkinStyle.isModern()) {
            ModernPaint.shadow(g, x, y, w, h);
            ModernPaint.fill(g, new Color(fill.getRed(), fill.getGreen(), fill.getBlue()), x, y, w, h);
            final Graphics inner = g.create(x, y, w, h);
            ModernPaint.outline(inner, border, w, h);
            inner.dispose();
        } else {
            g.setColor(new Color(0, 0, 0, 60));
            g.fillRect(x + 2, y + 3, w, h);
            g.setColor(new Color(fill.getRed(), fill.getGreen(), fill.getBlue()));
            g.fillRect(x, y, w, h);
            g.setColor(border);
            g.drawRect(x, y, w - 1, h - 1);
        }
    }

    /** Routes clicks and hovers to the match, as the zone windows and tabs do. */
    private static final class PeekArea extends CardArea {
        PeekArea(final CMatchUI matchUI, final FScrollPane scrollPane) {
            super(matchUI, scrollPane);
        }

        @Override
        public void mouseOver(final CardPanel panel, final MouseEvent evt) {
            getMatchUI().setCard(panel.getCard(), evt.isShiftDown());
            super.mouseOver(panel, evt);
        }

        @Override
        public void mouseLeftClicked(final CardPanel panel, final MouseEvent evt) {
            getMatchUI().getGameController().selectCard(panel.getCard(), null, new MouseTriggerEvent(evt));
            super.mouseLeftClicked(panel, evt);
        }

        @Override
        public void mouseRightClicked(final CardPanel panel, final MouseEvent evt) {
            getMatchUI().getGameController().selectCard(panel.getCard(), null, new MouseTriggerEvent(evt));
            super.mouseRightClicked(panel, evt);
        }
    }
}
