package forge.screens.match.views;

import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Component;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.Shape;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.awt.event.MouseListener;
import java.awt.geom.Arc2D;
import java.awt.geom.Ellipse2D;
import java.awt.geom.Path2D;
import java.awt.geom.RoundRectangle2D;
import java.util.ArrayList;
import java.util.List;

import javax.swing.Icon;
import javax.swing.JComponent;
import javax.swing.JMenuItem;
import javax.swing.JPanel;
import javax.swing.JPopupMenu;
import javax.swing.ScrollPaneConstants;
import javax.swing.SwingConstants;
import javax.swing.SwingUtilities;

import forge.game.GameView;
import forge.game.card.CounterEnumType;
import forge.game.player.PlayerView;
import forge.game.zone.ZoneType;
import forge.gui.framework.DragCell;
import forge.gui.framework.DragTab;
import forge.gui.framework.EDocID;
import forge.gui.framework.IOptionsDoc;
import forge.gui.framework.IVDoc;
import forge.localinstance.skin.FSkinProp;
import forge.screens.match.CMatchUI;
import forge.screens.match.TurnColours;
import forge.screens.match.controllers.CPlayerPlate;
import forge.screens.match.views.VDock.DockButtonId;
import forge.toolbox.FScrollPane;
import forge.toolbox.FSkin;
import forge.toolbox.FSkin.SkinImage;
import forge.toolbox.FSkin.SkinnedLabel;
import forge.toolbox.FSkinStyle;
import forge.toolbox.ModernPaint;
import forge.toolbox.special.PlayerDetailsPanel;
import forge.util.Localizer;
import net.miginfocom.swing.MigLayout;

/**
 * A dockable plate for one player: avatar, name, seat, a large life total,
 * counters with the turns taken and the storm count, and the zone and mana
 * counts. When it is docked, the player's field gives up its own avatar column
 * and shows only the battlefield.
 * The header stands in for the field's avatar area, so targeting, arrows and
 * motion all use it.
 */
public class VPlayerPlate implements IVDoc<CPlayerPlate>, IOptionsDoc {
    private static final int LIFE_CRITICAL = 5;
    private static final int POISON_CRITICAL = 8;
    private static final int AVATAR = 40;
    // the room a narrowed plate keeps for the name beside the avatar
    private static final int NAME_MIN = 60;
    // the height of the counters row, with its 16 px icons
    private static final int COUNTERS_H = 20;

    private final CMatchUI matchUI;
    private final VField field;
    private final PlayerView player;
    private final EDocID docID;
    private final CPlayerPlate control;
    private DragCell parentCell;
    private final DragTab tab;

    private final Plate plate = new Plate();
    private final JPanel header = new JPanel(new MigLayout("insets 0, gap 0, fill"));
    private final Avatar avatar = new Avatar();
    private final SkinnedLabel lblName = new SkinnedLabel();
    private final SkinnedLabel lblLife = new SkinnedLabel();
    private final SkinnedLabel lblLifeCaption = new SkinnedLabel();
    private final JPanel counters = new JPanel(new FlowLayout(FlowLayout.LEFT, 8, 0));
    private final SkinnedLabel lblCollapse = new SkinnedLabel("\u25b4");
    private boolean hovered;

    // With more opponents than docked plates, an opponent's docked plate shows the others too:
    // one compact row each, and the one the player opened in full
    private final Row row = new Row();
    // the docked plate whose cell shows this one, while it is grouped
    private VPlayerPlate host;
    // on a host: the grouped plate shown in full, or none
    private VPlayerPlate expanded;

    public VPlayerPlate(final CMatchUI matchUI, final EDocID id0, final VField field) {
        this.matchUI = matchUI;
        this.docID = id0;
        this.field = field;
        this.player = field.getPlayer();
        this.control = new CPlayerPlate(this);
        this.tab = new DragTab(player.getName());

        lblName.setText(player.getName());
        lblName.setFont(FSkin.getBoldFont(13));
        lblName.setForeground(FSkin.getColor(FSkin.Colors.CLR_TEXT));
        lblLife.setFont(FSkin.getBoldFont(28));
        lblLife.setHorizontalAlignment(SwingConstants.RIGHT);
        lblLifeCaption.setText(Localizer.getInstance().getMessage("lblPlateLife"));
        lblLifeCaption.setFont(FSkin.getFont(9));
        lblLifeCaption.setForeground(FSkin.getColor(FSkin.Colors.CLR_TEXT).alphaColor(150));
        lblLifeCaption.setHorizontalAlignment(SwingConstants.RIGHT);

        final JPanel names = new JPanel(new MigLayout("insets 0, gap 0, wrap 1"));
        names.setOpaque(false);
        names.add(lblName, "growx, wmin 0");
        final JPanel life = new JPanel(new MigLayout("insets 0, gap 0, wrap 1, ax right"));
        life.setOpaque(false);
        life.add(lblLife, "ax right");
        life.add(lblLifeCaption, "ax right");

        header.setOpaque(false);
        // when the plate is too narrow the name gives way first, then the avatar; the life total never does
        header.add(avatar, "w 0:" + AVATAR + "px:" + AVATAR + "px, shrinkprio 50, h " + AVATAR + "px!, ay center");
        header.add(names, "gapleft 10px, growx, pushx, wmin 0, ay center");
        header.add(life, "wmin pref, ay center");
        lblCollapse.setFont(FSkin.getFont(12));
        lblCollapse.setForeground(FSkin.getColor(FSkin.Colors.CLR_TEXT).alphaColor(150));
        lblCollapse.setVisible(false);
        header.add(lblCollapse, "gapleft 6px, ay top, hidemode 3");
        counters.setOpaque(false);

        // the header is what the player is picked by, as the field's avatar was; a right-click opens the plate's options
        final MouseListener pick = field.getLayoutControl().getAvatarListener();
        header.addMouseListener(new MouseAdapter() {
            @Override
            public void mousePressed(final MouseEvent e) {
                if (SwingUtilities.isRightMouseButton(e)) {
                    showOptions(header, e);
                } else if (host != null && !matchUI.isSelectable(player)) {
                    // a grouped plate shown in full folds back to its row
                    host.toggle(VPlayerPlate.this);
                } else {
                    pick.mousePressed(e);
                }
            }
        });
        header.addMouseListener(new MouseAdapter() {
            @Override
            public void mouseEntered(final MouseEvent e) {
                hovered = true;
                plate.repaint();
            }

            @Override
            public void mouseExited(final MouseEvent e) {
                hovered = false;
                plate.repaint();
            }
        });

        plate.setLayout(new MigLayout("insets 8px 10px 10px 10px, gap 0, wrap, fillx, hidemode 3"));
        plate.add(header, "growx, h " + (AVATAR + 4) + "px!");
        plate.add(counters, "growx, gaptop 4px");
        refresh();
    }

    @Override
    public void populate() {
        final JPanel body = parentCell.getBody();
        body.removeAll();
        body.setLayout(new MigLayout("insets 0, gap 0, fill"));
        final List<VPlayerPlate> group = group();
        if (group.size() <= 1) {
            ungroup();
            attachDetails();
            body.add(plate, "grow, push");
            body.revalidate();
            body.repaint();
            return;
        }
        // several opponents: a row each, and the one the player opened in full
        final JPanel list = new JPanel(new MigLayout("insets 0, gap 0 4px, wrap 1, fillx"));
        list.setOpaque(false);
        for (final VPlayerPlate member : group) {
            final boolean joined = member.host != this;
            member.host = this;
            member.attachDetails();
            member.refresh();
            list.add(member == expanded ? member.plate : member.row, member == expanded ? "growx" : "growx, h " + Row.HEIGHT + "px!");
            if (joined && member != this) {
                // the field gives its avatar and counts to the group
                SwingUtilities.invokeLater(member.field::repopulate);
            }
        }
        final FScrollPane scroller = new FScrollPane(list, false,
                ScrollPaneConstants.VERTICAL_SCROLLBAR_AS_NEEDED, ScrollPaneConstants.HORIZONTAL_SCROLLBAR_NEVER);
        scroller.setOpaque(false);
        scroller.getViewport().setOpaque(false);
        body.add(scroller, "grow, push");
        body.revalidate();
        body.repaint();
    }

    // This plate and every other opponent's plate that has no cell of its own, in seat order.
    // Only an opponent's docked plate gathers the others.
    private List<VPlayerPlate> group() {
        final List<VPlayerPlate> group = new ArrayList<>();
        if (parentCell == null || matchUI.isLocalPlayer(player)) {
            group.add(this);
            return group;
        }
        for (final VField other : matchUI.getFieldViews()) {
            final VPlayerPlate plate0 = other.getPlate();
            if (plate0 != null && !matchUI.isLocalPlayer(other.getPlayer()) && (plate0 == this || plate0.parentCell == null)) {
                group.add(plate0);
            }
        }
        return group;
    }

    // Lets go of the plates this one showed, so their fields take their avatars back
    private void ungroup() {
        expanded = null;
        for (final VField other : matchUI.getFieldViews()) {
            final VPlayerPlate plate0 = other.getPlate();
            if (plate0 != null && plate0.host == this) {
                plate0.host = null;
                plate0.refresh();
                if (plate0 != this) {
                    SwingUtilities.invokeLater(plate0.field::repopulate);
                }
            }
        }
    }

    // Opens a grouped plate in full, or folds it back to its row, closing any other one
    private void toggle(final VPlayerPlate member) {
        expanded = expanded == member ? null : member;
        if (parentCell != null) {
            populate();
        }
    }

    // The field's zone and mana counts move into the plate, laid out compact
    private void attachDetails() {
        final JComponent details = field.getDetailsPanel();
        field.getDetailsPanel().setCompact(true);
        if (details.getParent() != plate) {
            plate.add(details, "growx, gaptop 8px");
        }
    }

    /** Whether the plate is on screen: docked in a cell, or shown in another opponent's group. */
    public boolean isShown() {
        return parentCell != null || host != null;
    }

    // A grouped plate shown as its row, not in full
    private boolean isFolded() {
        return host != null && host.expanded != this;
    }

    // The plate's own options; a grouped plate has no cell, so it shows them itself
    private void showOptions(final JComponent invoker, final MouseEvent e) {
        if (parentCell != null) {
            parentCell.showOptions(invoker, e.getX(), e.getY());
            return;
        }
        final JPopupMenu menu = getOptionsMenu();
        if (menu != null && menu.getComponentCount() > 0) {
            menu.show(invoker, e.getX(), e.getY());
        }
    }

    // Wide enough for a full plate: the avatar, some of the name and a three-digit life total, or
    // the zone rows with every mana colour if they need more
    @Override
    public int getMinimumWidth() {
        final int life = Math.max(lblLife.getFontMetrics(lblLife.getFont()).stringWidth("888"),
                lblLifeCaption.getPreferredSize().width);
        final int header = AVATAR + 10 + NAME_MIN + life;
        final int zones = field.getDetailsPanel().getCompactFullWidth();
        // the plate's own side insets, and the cell's border
        return Math.max(header, zones) + 20 + 8;
    }

    // Tall enough for a full plate: the header, the counters row and all three zone rows. A plate
    // showing a group needs room for its rows; the one opened in full scrolls.
    @Override
    public int getMinimumHeight() {
        final int members = parentCell == null ? 1 : group().size();
        if (members > 1) {
            return members * Row.HEIGHT + (members - 1) * 4;
        }
        // the plate's insets, the header, the counters row with its gap, and the gap before the zones
        return 8 + 10 + (AVATAR + 4) + (4 + COUNTERS_H) + 8 + field.getDetailsPanel().getCompactFullHeight();
    }

    /** Shows the current life, counters, turn and selection state. */
    public void refresh() {
        final int life = player.getLife();
        lblLife.setText(String.valueOf(life));
        if (life > LIFE_CRITICAL) {
            lblLife.setForeground(FSkin.getColor(FSkin.Colors.CLR_TEXT));
        } else {
            lblLife.setForeground(Color.RED);
        }
        lblName.setText(nameLine());
        header.setToolTipText(field.getDetailsTooltip());
        lblCollapse.setVisible(host != null);
        refreshCounters();
        row.refresh();
        plate.repaint();
    }

    // The name, and after it whether the player went first, once that is known
    private String nameLine() {
        final Boolean play = matchUI.getTurnTracker().onThePlay(player);
        if (play == null) {
            return player.getName();
        }
        final Color muted = FSkin.getColor(FSkin.Colors.CLR_TEXT).alphaColor(150).getColor();
        final String hex = String.format("#%02x%02x%02x", muted.getRed(), muted.getGreen(), muted.getBlue());
        final String seat = Localizer.getInstance().getMessage(play ? "lblOnThePlay" : "lblOnTheDraw");
        return "<html>" + escape(player.getName()) + "<span style='font-weight:normal; color:" + hex + "'> \u00b7 "
                + escape(seat) + "</span></html>";
    }

    private static String escape(final String text) {
        return text.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;");
    }

    private boolean isActive() {
        final GameView game = matchUI.getGameView();
        return game != null && player.equals(game.getPlayerTurn());
    }

    private void refreshCounters() {
        counters.removeAll();
        addCounter(CounterEnumType.POISON, FSkinProp.IMG_POISON);
        addCounter(CounterEnumType.ENERGY, FSkinProp.IMG_ENERGY);
        addCounter(CounterEnumType.EXPERIENCE, FSkinProp.IMG_EXPERIENCE);
        addCounter(CounterEnumType.RAD, FSkinProp.IMG_RAD);
        addCounter(CounterEnumType.TICKET, FSkinProp.IMG_TICKET);
        addTurns();
        addStorm();
        counters.setVisible(counters.getComponentCount() > 0);
        counters.revalidate();
    }

    // The turns this player has taken, once the screen has seen them all
    private void addTurns() {
        final int own = matchUI.getTurnTracker().ownTurn(player);
        if (own <= 0) {
            return;
        }
        final SkinnedLabel label = new SkinnedLabel(String.valueOf(own));
        label.setIcon(new TurnIcon(16, FSkin.getColor(FSkin.Colors.CLR_TEXT).alphaColor(170).getColor()));
        label.setFont(FSkin.getBoldFont(12));
        label.setForeground(FSkin.getColor(FSkin.Colors.CLR_TEXT));
        label.setToolTipText(Localizer.getInstance().getMessage("lblPlateTurnsTip", String.valueOf(own)));
        counters.add(label);
    }

    /** A circular arrow, for the turns a player has taken. */
    private static final class TurnIcon implements Icon {
        private final int size;
        private final Color colour;

        TurnIcon(final int size0, final Color colour0) {
            size = size0;
            colour = colour0;
        }

        @Override
        public void paintIcon(final Component c, final Graphics g, final int x, final int y) {
            final Graphics2D g2 = (Graphics2D) g.create();
            g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g2.translate(x, y);
            g2.scale(size / 16.0, size / 16.0);
            g2.setColor(colour);
            g2.setStroke(new BasicStroke(2f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
            g2.draw(new Arc2D.Float(2.5f, 2.5f, 11f, 11f, 100, 290, Arc2D.OPEN));
            final Path2D head = new Path2D.Float();
            head.moveTo(8.2, 0);
            head.lineTo(12.2, 2.6);
            head.lineTo(8.2, 5.4);
            head.closePath();
            g2.fill(head);
            g2.dispose();
        }

        @Override
        public int getIconWidth() {
            return size;
        }

        @Override
        public int getIconHeight() {
            return size;
        }
    }

    // Spells cast this turn by any player, on the plate of the player whose turn it is
    private void addStorm() {
        final GameView game = matchUI.getGameView();
        final int storm = game == null || !isActive() ? 0 : game.getStormCount();
        if (storm <= 0) {
            return;
        }
        final SkinnedLabel label = new SkinnedLabel(String.valueOf(storm));
        label.setIcon(new StormIcon(16));
        label.setFont(FSkin.getBoldFont(12));
        label.setForeground(FSkin.getColor(FSkin.Colors.CLR_TEXT));
        label.setToolTipText(Localizer.getInstance().getMessage("lblStormTip", String.valueOf(storm)));
        counters.add(label);
    }

    /** A gold lightning bolt, as no skin has a storm icon. */
    private static final class StormIcon implements Icon {
        private static final Color GOLD = new Color(232, 182, 48);
        private final int size;

        StormIcon(final int size0) {
            size = size0;
        }

        @Override
        public void paintIcon(final Component c, final Graphics g, final int x, final int y) {
            final Graphics2D g2 = (Graphics2D) g.create();
            g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g2.translate(x, y);
            g2.scale(size / 16.0, size / 16.0);
            final Path2D bolt = new Path2D.Float();
            bolt.moveTo(10, 0);
            bolt.lineTo(3, 9);
            bolt.lineTo(7.5, 9);
            bolt.lineTo(5.5, 16);
            bolt.lineTo(13, 6.5);
            bolt.lineTo(8.5, 6.5);
            bolt.lineTo(11.5, 0);
            bolt.closePath();
            g2.setColor(GOLD);
            g2.fill(bolt);
            g2.setColor(GOLD.darker());
            g2.draw(bolt);
            g2.dispose();
        }

        @Override
        public int getIconWidth() {
            return size;
        }

        @Override
        public int getIconHeight() {
            return size;
        }
    }

    private void addCounter(final CounterEnumType type, final FSkinProp icon) {
        final int n = player.getCounters(type);
        if (n <= 0) {
            return;
        }
        final SkinnedLabel label = new SkinnedLabel(String.valueOf(n));
        label.setIcon(FSkin.getImage(icon, 16, 16));
        label.setFont(FSkin.getBoldFont(12));
        if (type == CounterEnumType.POISON && n >= POISON_CRITICAL) {
            label.setForeground(Color.RED);
        } else {
            label.setForeground(FSkin.getColor(FSkin.Colors.CLR_TEXT));
        }
        label.setToolTipText(type.getName());
        counters.add(label);
    }

    /**
     * A plate's options are about its player: your deck list, and every human player's full control
     * settings. The game tools, yields, macros and arrows, are on the battlefield's right-click menu.
     */
    @Override
    public JPopupMenu getOptionsMenu() {
        final Localizer localizer = Localizer.getInstance();
        final JPopupMenu menu = new JPopupMenu();
        if (matchUI.isLocalPlayer(player)) {
            menu.add(menuItem(localizer.getMessage("lblViewDeckList"), true,
                    () -> matchUI.getCDock().run(DockButtonId.VIEW_DECK_LIST)));
        }
        if (!player.isAI()) {
            if (menu.getComponentCount() > 0) {
                menu.addSeparator();
            }
            matchUI.addFullControlItems(menu, player);
        }
        return menu;
    }

    private static JMenuItem menuItem(final String text, final boolean enabled, final Runnable action) {
        final JMenuItem item = new JMenuItem(text);
        item.setEnabled(enabled);
        item.addActionListener(e -> action.run());
        return item;
    }

    /** The zone's tile, or on a folded row its count, or the row itself for a zone the row leaves out. */
    public JComponent getZoneAnchor(final ZoneType zone) {
        if (isFolded()) {
            final JComponent count = row.count(zone);
            return count != null ? count : row;
        }
        return field.getDetailsPanel().getZoneLabel(zone);
    }

    /** The part of the plate that stands for the player: picked, targeted and ringed. A folded plate's row. */
    public JComponent getHeader() {
        return isFolded() ? row : header;
    }

    public JComponent getLifeLabel() {
        return isFolded() ? row.life : lblLife;
    }

    @Override
    public EDocID getDocumentID() {
        return docID;
    }

    @Override
    public DragTab getTabLabel() {
        return tab;
    }

    @Override
    public CPlayerPlate getLayoutControl() {
        return control;
    }

    @Override
    public void setParentCell(final DragCell cell0) {
        final boolean changed = (parentCell == null) != (cell0 == null);
        if (cell0 == null && parentCell != null) {
            ungroup();
        }
        parentCell = cell0;
        if (changed) {
            // the field gives its avatar and counts to the plate, or takes them back
            SwingUtilities.invokeLater(field::repopulate);
        }
    }

    @Override
    public DragCell getParentCell() {
        return parentCell;
    }

    /** The rounded card the plate's content sits on, with its turn and target rings. */
    private class Plate extends JPanel {
        Plate() {
            setOpaque(false);
        }

        @Override
        protected void paintComponent(final Graphics g) {
            final int w = getWidth(), h = getHeight();
            final Color base = FSkin.getColor(FSkin.Colors.CLR_THEME2).getColor();
            final Color fill = hovered ? FSkin.getColor(FSkin.Colors.CLR_HOVER).getColor() : base;
            if (FSkinStyle.isModern()) {
                ModernPaint.fill(g, fill, 0, 0, w, h);
                ModernPaint.outline(g, FSkin.getColor(FSkin.Colors.CLR_BORDERS).getColor(), w, h);
            } else {
                g.setColor(fill);
                g.fillRect(0, 0, w, h);
                g.setColor(FSkin.getColor(FSkin.Colors.CLR_BORDERS).getColor());
                g.drawRect(0, 0, w - 1, h - 1);
            }
        }

        @Override
        protected void paintChildren(final Graphics g) {
            super.paintChildren(g);
            final Graphics2D g2 = (Graphics2D) g.create();
            g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            final int arc = FSkinStyle.isModern() ? ModernPaint.arc() : 0;
            final Shape ring = new RoundRectangle2D.Float(1, 1, getWidth() - 3, getHeight() - 3, arc, arc);
            if (matchUI.isHighlighted(player)) {
                g2.setColor(Color.RED);
                g2.setStroke(new BasicStroke(2f));
                g2.draw(ring);
            } else if (matchUI.isSelectable(player)) {
                g2.setColor(new Color(255, 215, 0));
                g2.setStroke(new BasicStroke(2f, BasicStroke.CAP_BUTT, BasicStroke.JOIN_ROUND, 10f, new float[] {5f, 3f}, 0f));
                g2.draw(ring);
            } else if (isActive()) {
                g2.setColor(TurnColours.of(matchUI, player));
                g2.setStroke(new BasicStroke(2f));
                g2.draw(ring);
            }
            g2.dispose();
        }
    }

    /**
     * A grouped opponent in one line: avatar, name, life, and the library, hand, graveyard and
     * exile counts. It has the plate's rings, and a click opens the full plate, unless the player
     * can be picked, when it picks them.
     */
    private final class Row extends Plate {
        static final int HEIGHT = 40;
        private static final int ROW_AVATAR = 28;
        private final ZoneType[] zones = {ZoneType.Library, ZoneType.Hand, ZoneType.Graveyard, ZoneType.Exile};
        private final SkinnedLabel name = new SkinnedLabel();
        final SkinnedLabel life = new SkinnedLabel();
        private final SkinnedLabel[] counts = new SkinnedLabel[zones.length];

        Row() {
            setLayout(new MigLayout("insets 4px 8px 4px 8px, gap 0, fill"));
            name.setFont(FSkin.getBoldFont(12));
            name.setForeground(FSkin.getColor(FSkin.Colors.CLR_TEXT));
            life.setFont(FSkin.getBoldFont(18));
            add(new Avatar(), "w " + ROW_AVATAR + "px!, h " + ROW_AVATAR + "px!, ay center");
            add(name, "gapleft 8px, growx, pushx, wmin 0, ay center");
            add(life, "wmin pref, gapleft 6px, ay center");
            for (int i = 0; i < zones.length; i++) {
                counts[i] = new SkinnedLabel();
                counts[i].setIcon(FSkin.getImage(PlayerDetailsPanel.iconFromZone(zones[i]), 14, 14));
                counts[i].setFont(FSkin.getBoldFont(11));
                counts[i].setForeground(FSkin.getColor(FSkin.Colors.CLR_TEXT).alphaColor(200));
                counts[i].setIconTextGap(2);
                add(counts[i], "wmin pref, gapleft 8px, ay center");
            }
            // a count opens its zone as on the full plate; while the player can be picked, it picks them
            for (int i = 0; i < zones.length; i++) {
                final ZoneType zone = zones[i];
                counts[i].addMouseListener(new MouseAdapter() {
                    @Override
                    public void mouseReleased(final MouseEvent e) {
                        if (!SwingUtilities.isRightMouseButton(e) && matchUI.isSelectable(player)) {
                            return;
                        }
                        if (e.getComponent().contains(e.getPoint())) {
                            field.zoneClicked(zone, e);
                        }
                    }

                    @Override
                    public void mousePressed(final MouseEvent e) {
                        if (!SwingUtilities.isRightMouseButton(e) && matchUI.isSelectable(player)) {
                            field.getLayoutControl().getAvatarListener().mousePressed(e);
                        }
                    }
                });
            }
            final SkinnedLabel open = new SkinnedLabel("\u25be");
            open.setFont(FSkin.getFont(12));
            open.setForeground(FSkin.getColor(FSkin.Colors.CLR_TEXT).alphaColor(150));
            add(open, "gapleft 8px, ay center");

            final MouseListener pick = field.getLayoutControl().getAvatarListener();
            addMouseListener(new MouseAdapter() {
                @Override
                public void mousePressed(final MouseEvent e) {
                    if (SwingUtilities.isRightMouseButton(e)) {
                        showOptions(Row.this, e);
                    } else if (matchUI.isSelectable(player) || host == null) {
                        pick.mousePressed(e);
                    } else {
                        host.toggle(VPlayerPlate.this);
                    }
                }

                @Override
                public void mouseEntered(final MouseEvent e) {
                    hovered = true;
                    repaint();
                }

                @Override
                public void mouseExited(final MouseEvent e) {
                    hovered = false;
                    repaint();
                }
            });
        }

        JComponent count(final ZoneType zone) {
            for (int i = 0; i < zones.length; i++) {
                if (zones[i] == zone) {
                    return counts[i];
                }
            }
            return null;
        }

        void refresh() {
            name.setText(player.getName());
            final int lifeTotal = player.getLife();
            life.setText(String.valueOf(lifeTotal));
            if (lifeTotal > LIFE_CRITICAL) {
                life.setForeground(FSkin.getColor(FSkin.Colors.CLR_TEXT));
            } else {
                life.setForeground(Color.RED);
            }
            for (int i = 0; i < zones.length; i++) {
                counts[i].setText(String.valueOf(player.getZoneSize(zones[i])));
                counts[i].setToolTipText(zones[i].getTranslatedName());
            }
            setToolTipText(field.getDetailsTooltip());
            repaint();
        }
    }

    /** The player's avatar in a circle, with the AI's thinking time drained around its lower edge. */
    private class Avatar extends JComponent {
        Avatar() {
            setPreferredSize(new Dimension(AVATAR, AVATAR));
        }

        @Override
        protected void paintComponent(final Graphics g) {
            final Graphics2D g2 = (Graphics2D) g.create();
            g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g2.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
            final int d = Math.min(getWidth(), getHeight());
            final Ellipse2D circle = new Ellipse2D.Float(0, 0, d - 1, d - 1);
            final SkinImage image = field.getAvatarImage();
            g2.setColor(FSkin.getColor(FSkin.Colors.CLR_INACTIVE).getColor());
            g2.fill(circle);
            if (image != null) {
                final Shape clip = g2.getClip();
                g2.clip(circle);
                FSkin.drawImage(g2, image, 0, 0, d, d);
                g2.setClip(clip);
            }
            g2.setColor(isActive() ? TurnColours.of(matchUI, player) : FSkin.getColor(FSkin.Colors.CLR_BORDERS).getColor());
            g2.setStroke(new BasicStroke(isActive() ? 2f : 1f));
            g2.draw(circle);
            final float left = field.getAITimeoutFraction();
            if (left >= 0f) {
                g2.setStroke(new BasicStroke(3f));
                g2.setColor(left > 0.5f ? Color.GREEN : left > 0.25f ? new Color(255, 165, 0) : Color.RED);
                g2.draw(new Arc2D.Float(1.5f, 1.5f, d - 4, d - 4, 90, -360f * left, Arc2D.OPEN));
            }
            g2.dispose();
        }
    }
}
