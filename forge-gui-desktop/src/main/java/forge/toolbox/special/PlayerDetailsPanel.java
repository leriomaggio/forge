package forge.toolbox.special;

import java.awt.Component;
import java.awt.Dimension;
import java.awt.Font;
import java.awt.Graphics;
import java.awt.Insets;
import java.awt.event.MouseEvent;
import java.util.*;
import java.util.function.BiConsumer;
import java.util.function.Consumer;
import java.util.function.IntConsumer;
import java.util.function.Function;

import javax.swing.*;
import javax.swing.border.Border;

import forge.game.zone.ZoneType;
import forge.gui.FThreads;
import org.apache.commons.lang3.StringUtils;

import forge.card.mana.ManaAtom;
import forge.game.player.PlayerView;
import forge.localinstance.skin.FSkinProp;
import forge.toolbox.FLabel;
import forge.toolbox.FMouseAdapter;
import forge.toolbox.FSkin;
import forge.toolbox.FSkin.SkinFont;
import forge.toolbox.FSkin.SkinnedPanel;
import forge.trackable.TrackableProperty;
import forge.util.Localizer;
import net.miginfocom.swing.MigLayout;
import org.apache.commons.text.WordUtils;

public class PlayerDetailsPanel extends JPanel {
    private static final long serialVersionUID = -6531759554646891983L;

    private final PlayerView player;

    // Info labels
    private final Map<ZoneType, DetailLabelZone> zoneLabels = new EnumMap<>(ZoneType.class);
    private final List<DetailLabelMana> manaLabels = new ArrayList<>();
    private final DetailLabelExtra extraLabel;
    private Consumer<Component> zoneCountListener;
    private boolean compact;
    private static final String NORMAL_BORDER = "forge.normalBorder";
    // the four zones a player clicks most, shown as big tiles in the compact layout
    private static final EnumSet<ZoneType> MAIN_ZONES = EnumSet.of(ZoneType.Library, ZoneType.Hand, ZoneType.Graveyard, ZoneType.Exile);
    private static final int TILE_H = 40;
    private static final int SMALL_H = 22;
    private static final int SMALL_W = 44;
    // the gap between labels in a compact row
    private static final int ROW_GAP = 6;
    private final JPanel secondaryRow = new JPanel(new MigLayout("insets 0, gap 6px, hidemode 3"));
    private final JPanel manaRow = new JPanel(new MigLayout("insets 0, gap 6px, hidemode 3"));
    private IntConsumer drawListener;

    public PlayerDetailsPanel(final PlayerView player, final EnumSet<ZoneType> supportedZones) {
        this.player = player;

        zoneLabels.put(ZoneType.Hand, new DetailLabelZone(ZoneType.Hand, "lblHandNOfMax", PlayerView::getMaxHandString));
        zoneLabels.put(ZoneType.Graveyard, new DetailLabelZone(ZoneType.Graveyard, "lblGraveyardNCardsNTypes", p -> p.getZoneTypes(TrackableProperty.Graveyard)));
        zoneLabels.put(ZoneType.Library, new DetailLabelZone(ZoneType.Library, "lblLibraryNCards"));
        zoneLabels.put(ZoneType.Exile, new DetailLabelZone(ZoneType.Exile, "lblExileNCards"));
        zoneLabels.put(ZoneType.Flashback, new DetailLabelZone(ZoneType.Flashback, "lblFlashbackNCards"));
        zoneLabels.put(ZoneType.Command, new DetailLabelZone(ZoneType.Command, "lblCommandZoneNCards"));
        //zoneLabels.put(ZoneType.Ante, new DetailLabelZone(ZoneType.Ante, "lblAnteZoneNCards"));
        zoneLabels.put(ZoneType.Sideboard, new DetailLabelZone(ZoneType.Sideboard, "lblSideboardNCards"));

        manaLabels.add(new DetailLabelMana("W", "lblWhiteManaOfN"));
        manaLabels.add(new DetailLabelMana("U", "lblBlueManaOfN"));
        manaLabels.add(new DetailLabelMana("B", "lblBlackManaOfN"));
        manaLabels.add(new DetailLabelMana("R", "lblRedManaOfN"));
        manaLabels.add(new DetailLabelMana("G", "lblGreenManaOfN"));
        manaLabels.add(new DetailLabelMana("C", "lblColorlessManaOfN"));

        EnumSet<ZoneType> extraZoneTypes = EnumSet.copyOf(supportedZones);
        extraZoneTypes.removeAll(zoneLabels.keySet());
        extraLabel = new DetailLabelExtra(extraZoneTypes);

        setOpaque(false);
        setLayout(new MigLayout("insets 0, gap 0, wrap"));
        populateDetails();

        updateZones();
        updateManaPool();
    }

    public static FSkinProp iconFromZone(ZoneType zoneType) {
        return FSkinProp.iconFromZone(zoneType, false);
    }

    /** Adds various labels to pool area JPanel container. */
    private void populateDetails() {
        final SkinnedPanel row1 = new SkinnedPanel(new MigLayout("insets 0, gap 0"));
        final SkinnedPanel row2 = new SkinnedPanel(new MigLayout("insets 0, gap 0"));
        final SkinnedPanel row3 = new SkinnedPanel(new MigLayout("insets 0, gap 0"));
        final SkinnedPanel row4 = new SkinnedPanel(new MigLayout("insets 0, gap 0"));
        final SkinnedPanel row5 = new SkinnedPanel(new MigLayout("insets 0, gap 0"));
        final SkinnedPanel row6 = new SkinnedPanel(new MigLayout("insets 0, gap 0"));
        final SkinnedPanel row7 = new SkinnedPanel(new MigLayout("insets 0, gap 0"));

        row1.setBackground(FSkin.getColor(FSkin.Colors.CLR_ZEBRA));
        row2.setOpaque(false);
        row3.setBackground(FSkin.getColor(FSkin.Colors.CLR_ZEBRA));
        row4.setOpaque(false);
        row5.setBackground(FSkin.getColor(FSkin.Colors.CLR_ZEBRA));
        row6.setOpaque(false);
        row7.setBackground(FSkin.getColor(FSkin.Colors.CLR_ZEBRA));

        // Hand, library, graveyard, exile, flashback, command
        final String constraintsCell = "w 50%-4px!, h 100%!, gapleft 2px, gapright 2px";

        row1.add(zoneLabels.get(ZoneType.Hand), constraintsCell);
        row1.add(zoneLabels.get(ZoneType.Library), constraintsCell);

        row2.add(zoneLabels.get(ZoneType.Graveyard), constraintsCell);
        row2.add(zoneLabels.get(ZoneType.Exile), constraintsCell);

        row3.add(zoneLabels.get(ZoneType.Flashback), constraintsCell);
        row3.add(zoneLabels.get(ZoneType.Command), constraintsCell);

        row4.add(extraLabel, constraintsCell);
        row4.add(zoneLabels.get(ZoneType.Sideboard), constraintsCell);

        row5.add(manaLabels.get(0), constraintsCell);
        row5.add(manaLabels.get(1), constraintsCell);

        row6.add(manaLabels.get(2), constraintsCell);
        row6.add(manaLabels.get(3), constraintsCell);

        row7.add(manaLabels.get(4), constraintsCell);
        row7.add(manaLabels.get(5), constraintsCell);

        final String constraintsRow = "w 100%!, h 14%!";
        add(row1, constraintsRow + ", gap 0 0 2% 0");
        add(row2, constraintsRow);
        add(row3, constraintsRow);
        add(row4, constraintsRow);
        add(row5, constraintsRow);
        add(row6, constraintsRow);
        add(row7, constraintsRow);
    }

    /**
     * Switches between the tall two-column layout beside a field and the compact
     * one on a player plate: the four main zones, then the others, then the mana pool.
     */
    public void setCompact(final boolean compact0) {
        if (compact == compact0) {
            return;
        }
        compact = compact0;
        for (final DetailLabel label : allLabels()) {
            styleLabel(label);
        }
        removeAll();
        if (compact) {
            setLayout(new MigLayout("insets 0, gap 0 4px, wrap 1, fillx, hidemode 3"));
            populateCompact();
            refreshCompactVisibility();
        } else {
            for (final DetailLabel label : allLabels()) {
                label.setVisible(true);
            }
            setLayout(new MigLayout("insets 0, gap 0, wrap"));
            populateDetails();
        }
        revalidate();
        repaint();
    }

    private List<DetailLabel> allLabels() {
        final List<DetailLabel> labels = new ArrayList<>(zoneLabels.values());
        labels.addAll(manaLabels);
        labels.add(extraLabel);
        return labels;
    }

    // In the compact layout each count sits right after its own icon, larger on the main tiles;
    // beside a field it keeps to the right edge
    private void styleLabel(final DetailLabel label) {
        final boolean tile = label instanceof DetailLabelZone && MAIN_ZONES.contains(((DetailLabelZone) label).zone);
        if (compact) {
            label.putClientProperty(NORMAL_BORDER, label.getBorder());
            label.setHorizontalAlignment(SwingConstants.LEFT);
            // the background icon is about as wide as the label is tall
            label.setBorder(BorderFactory.createEmptyBorder(0, (tile ? TILE_H : SMALL_H) + 2, 0, 0));
            label.maxFontSize = tile ? 20 : 13;
            label.growToFit = true;
        } else {
            label.setHorizontalAlignment(SwingConstants.RIGHT);
            label.setBorder((Border) label.getClientProperty(NORMAL_BORDER));
            label.maxFontSize = 14;
            label.growToFit = false;
        }
    }

    // The other zones show only while they hold cards, and the mana pool only the colours it has
    private void refreshCompactVisibility() {
        for (final Map.Entry<ZoneType, DetailLabelZone> entry : zoneLabels.entrySet()) {
            if (!MAIN_ZONES.contains(entry.getKey())) {
                entry.getValue().setVisible(entry.getValue().shownCount > 0);
            }
        }
        boolean anyMana = false;
        for (final DetailLabelMana label : manaLabels) {
            final boolean show = label.shownCount > 0;
            label.setVisible(show);
            anyMana |= show;
        }
        // the row of other zones stays, so the extra zones menu is always reachable
        manaRow.setVisible(anyMana);
        revalidate();
    }

    private void populateCompact() {
        final JPanel tiles = new JPanel(new MigLayout("insets 0, gap 4px, fillx"));
        tiles.setOpaque(false);
        final String tile = "growx, sizegroupx zone, h " + TILE_H + "px!";
        tiles.add(zoneLabels.get(ZoneType.Library), tile);
        tiles.add(zoneLabels.get(ZoneType.Hand), tile);
        tiles.add(zoneLabels.get(ZoneType.Graveyard), tile);
        tiles.add(zoneLabels.get(ZoneType.Exile), tile);
        add(tiles, "growx");

        secondaryRow.removeAll();
        secondaryRow.setOpaque(false);
        // at least the small width, wider when the count needs it, as a pool of a hundred mana does
        final String small = "w " + SMALL_W + "px:pref, h " + SMALL_H + "px!";
        secondaryRow.add(zoneLabels.get(ZoneType.Command), small);
        secondaryRow.add(zoneLabels.get(ZoneType.Flashback), small);
        secondaryRow.add(zoneLabels.get(ZoneType.Sideboard), small);
        secondaryRow.add(extraLabel, small);
        add(secondaryRow, "growx");

        manaRow.removeAll();
        manaRow.setOpaque(false);
        for (final DetailLabelMana label : manaLabels) {
            manaRow.add(label, small);
        }
        add(manaRow, "growx");
    }

    /**
     * The width the compact layout needs when it is full: the four tiles and the mana row with
     * every colour, all with two-digit counts. A longer count widens its label while there is room,
     * and shrinks its font when there is not.
     */
    public int getCompactFullWidth() {
        final JComponent library = zoneLabels.get(ZoneType.Library);
        final int count = library.getFontMetrics(library.getFont().deriveFont(Font.BOLD, 20f)).stringWidth("88");
        final int tiles = 4 * (TILE_H + 2 + count + 4) + 3 * 4;
        final JComponent pool = manaLabels.get(0);
        final int manaCount = pool.getFontMetrics(pool.getFont().deriveFont(Font.BOLD, 13f)).stringWidth("88");
        final int manaW = Math.max(SMALL_W, SMALL_H + 2 + manaCount + 4);
        final int mana = manaLabels.size() * manaW + (manaLabels.size() - 1) * ROW_GAP;
        return Math.max(tiles, mana);
    }

    /** The height of the compact layout with all three rows showing. */
    public int getCompactFullHeight() {
        return TILE_H + 4 + SMALL_H + 4 + SMALL_H;
    }

    public Component getLblLibrary() {
        return zoneLabels.get(ZoneType.Library);
    }

    /** @return the count label of a zone, or null if the panel has none for it */
    public JComponent getZoneLabel(final ZoneType zone) {
        return zoneLabels.get(zone);
    }

    /**
     * Handles observer update of player Zones - hand, graveyard, etc.
     */
    public void updateZones() {
        final DetailLabelZone hand = zoneLabels.get(ZoneType.Hand);
        final DetailLabelZone library = zoneLabels.get(ZoneType.Library);
        final int handBefore = hand == null ? -1 : hand.shownCount;
        final int libraryBefore = library == null ? -1 : library.shownCount;
        for (DetailLabelZone zone : this.zoneLabels.values()) {
            final int before = zone.shownCount;
            zone.onContentUpdate();
            if (zoneCountListener != null && before >= 0 && zone.shownCount != before) {
                zoneCountListener.accept(zone);
            }
        }
        extraLabel.onContentUpdate();
        if (compact) {
            refreshCompactVisibility();
        }
        // a draw: the library shrank and the hand grew by as much or more
        if (drawListener != null && handBefore >= 0 && libraryBefore >= 0) {
            final int drawn = Math.min(hand.shownCount - handBefore, libraryBefore - library.shownCount);
            if (drawn > 0) {
                drawListener.accept(drawn);
            }
        }
    }

    /** Sets what to call with the number of cards drawn when a zone update shows a draw. */
    public void setDrawListener(final IntConsumer listener) {
        drawListener = listener;
    }

    /** Sets what to call with a zone's count label when its count changes after the first update. */
    public void setZoneCountListener(final Consumer<Component> listener) {
        zoneCountListener = listener;
    }

    /**
     * Handles observer update of the mana pool.
     */
    public void updateManaPool() {
        for (final DetailLabel label : manaLabels) {
            label.onContentUpdate();
        }
        if (compact) {
            refreshCompactVisibility();
        }
    }

    public boolean isCompact() {
        return compact;
    }

    public void setupMouseActions(Function<ZoneType, Runnable> zoneActionFactory,
                                   BiConsumer<ZoneType, MouseEvent> zoneRightClick,
                                   Function<Byte, Boolean> manaAction) {

        // Detail label listeners
        for(Map.Entry<ZoneType, DetailLabelZone> zoneEntry : zoneLabels.entrySet()) {
            final ZoneType zone = zoneEntry.getKey();
            Runnable action = zoneActionFactory.apply(zone);
            zoneEntry.getValue().addMouseListener(new FMouseAdapter() {
                @Override
                public void onLeftClick(MouseEvent e) {
                    action.run();
                }
                @Override
                public void onRightClick(MouseEvent e) {
                    if (zoneRightClick != null) {
                        zoneRightClick.accept(zone, e);
                    }
                }
            });
        }

        for (final DetailLabelMana label : manaLabels) {
            label.addMouseListener(new FMouseAdapter() {
                @Override
                public void onLeftClick(final MouseEvent e) {
                    //if shift key down, keep using mana until it runs out or no longer can be put towards the cost
                    final Byte mana = ManaAtom.fromName(label.color);
                    do {manaAction.apply(mana);}
                    while (e.isShiftDown());
                }
            });
        }

        this.extraLabel.setupMouseActions(zoneActionFactory);
    }

    private static abstract class DetailLabel extends FLabel {
        public DetailLabel(final FSkinProp icon) {
            super(new FLabel.Builder().icon(FSkin.getImage(icon))
                    .opaque(false).fontSize(14).hoverable()
                    .fontStyle(Font.BOLD).iconInBackground()
                    .fontAlign(SwingConstants.RIGHT));
        }

        public abstract void onContentUpdate();

        // the largest size the count is drawn at, before it shrinks to fit
        int maxFontSize = 14;
        // in the compact layout a label asks for the width its count needs at the largest size
        boolean growToFit;

        @Override
        public Dimension getPreferredSize() {
            final Dimension size = super.getPreferredSize();
            if (growToFit && !StringUtils.isEmpty(getText())) {
                final Insets insets = getInsets();
                size.width = insets.left + insets.right + 4
                        + getFontMetrics(FSkin.getBoldFont(maxFontSize).getBaseFont()).stringWidth(getText());
            }
            return size;
        }

        // the count is fitted again whenever the width changes, so a widened label gets its full size back
        @Override
        public void setBounds(final int x, final int y, final int width, final int height) {
            final boolean resized = width != getWidth();
            super.setBounds(x, y, width, height);
            if (resized) {
                autoSizeFont();
            }
        }

        @Override
        public void setText(final String text) {
            super.setText(text);
            autoSizeFont();
        }

        @Override
        protected void resetIcon() {
            super.resetIcon();
            autoSizeFont();
        }

        private void autoSizeFont() {
            final String text = getText();
            if (StringUtils.isEmpty(text)) { return; }

            final Graphics g = getGraphics();
            if (g == null) { return; }

            final int max = getMaxTextWidth();

            SkinFont font = null;
            for (int fontSize = maxFontSize; fontSize > 5; fontSize--) {
                font = FSkin.getBoldFont(fontSize);
                if (font.measureTextWidth(g, text) <= max) {
                    break;
                }
            }
            setFont(font);
        }
    }

    private class DetailLabelNumeric extends DetailLabel {
        private final String tooltipFormat;
        private final Function<PlayerView, Object> tooltipExtraArg;
        private final Function<PlayerView, Integer> countFunction;
        int shownCount = -1;
        public DetailLabelNumeric(final FSkinProp icon, final String tooltipLabel,
                           Function<PlayerView, Integer> countFunction) {
            this(icon, tooltipLabel, countFunction, null);
        }

        public DetailLabelNumeric(final FSkinProp icon, final String tooltipLabel,
                            Function<PlayerView, Integer> countFunction, Function<PlayerView, Object> toolTipExtraArg) {
            super(icon);

            this.countFunction = countFunction;
            //Format in one or two format args depending on if we have a second parameter.
            Object[] placeholders = toolTipExtraArg != null ? new Object[]{"%d", "%s"} : new Object[]{"%d"};
            this.tooltipFormat = Localizer.getInstance().getMessage(tooltipLabel, placeholders);
            this.tooltipExtraArg = toolTipExtraArg;
            setFocusable(false);
        }

        public void onContentUpdate() {
            int count = countFunction.apply(player);
            shownCount = count;
            this.setText(String.valueOf(count));

            if(this.tooltipExtraArg == null)
                setToolTipText(String.format(tooltipFormat, count));
            else
                setToolTipText(String.format(tooltipFormat, count, tooltipExtraArg.apply(player)));
        }
    }

    private class DetailLabelZone extends DetailLabelNumeric {
        public final ZoneType zone;

        public DetailLabelZone(ZoneType zone, String toolTipLabel) {
            this(zone, toolTipLabel, null);
        }
        private DetailLabelZone(ZoneType zone, String toolTipLabel, Function<PlayerView, Object> toolTipExtraArg) {
            super(iconFromZone(zone), toolTipLabel, (PlayerView p) -> p.getZoneSize(zone), toolTipExtraArg);
            this.zone = zone;
        }
    }

    private class DetailLabelMana extends DetailLabelNumeric {
        public final String color;

        public DetailLabelMana(String color, String toolTipLabel) {
            super(FSkinProp.MANA_IMG.get(color), toolTipLabel, (PlayerView p) -> p.getMana(ManaAtom.fromName(color)));
            this.color = color;
        }
    }

    private class DetailLabelExtra extends DetailLabel {
        final EnumSet<ZoneType> supportedZones;
        final EnumMap<ZoneType, JMenuItem> featuredZones;
        Function<ZoneType, Runnable> zoneActionFactory;

        private final JPopupMenu popupMenu;

        public DetailLabelExtra(EnumSet<ZoneType> supportedZones) {
            super(FSkinProp.IMG_STAR_OUTLINE);

            this.supportedZones = supportedZones;
            this.featuredZones = new EnumMap<>(ZoneType.class);

            String lblExtraZones = Localizer.getInstance().getMessage("lblExtraZones");
            this.popupMenu = new JPopupMenu(lblExtraZones);
            this.setToolTipText(lblExtraZones);
        }

        public void setupMouseActions(Function<ZoneType, Runnable> zoneActionFactory) {
            this.zoneActionFactory = zoneActionFactory;
            this.addMouseListener(new FMouseAdapter() {
                @Override
                public void onLeftClick(MouseEvent e) {
                    popupMenu.show(e.getComponent(), e.getX(), e.getY());
                }
            });
        }

        @Override
        public void onContentUpdate() {
            FThreads.assertExecutedByEdt(true);
            if (zoneActionFactory != null) {
                for (ZoneType zone : supportedZones) {
                    int count = player.getZoneSize(zone);
                    if (!featuredZones.containsKey(zone)) {
                        if (count == 0)
                            continue;
                        this.addZone(zone);
                    }
                    featuredZones.get(zone).setText(getZoneLabelText(zone));
                }
            }
            if(supportedZones.isEmpty()) {
                setEnabled(false);
                setText("-");
            }
            else {
                setEnabled(true);
                setText("+");
            }
        }

        private String getZoneLabelText(ZoneType zone) {
            int count = player.getZoneSize(zone);
            String zoneName = WordUtils.capitalize(zone.getTranslatedName());
            return String.format("%s (%d)", zoneName, count);
        }

        private void addZone(ZoneType zone) {
            if(featuredZones.containsKey(zone))
                return;
            FSkin.SkinnedMenuItem menuItem = new FSkin.SkinnedMenuItem(getZoneLabelText(zone));
            menuItem.setIcon(FSkin.getImage(iconFromZone(zone)).resize(18, 18));
            Runnable zoneAction = zoneActionFactory.apply(zone);
            menuItem.addActionListener(event -> zoneAction.run());
            popupMenu.add(menuItem);
            featuredZones.put(zone, menuItem);

            //Add Junkyard if game wants it.
            if(zone == ZoneType.ContraptionDeck || zone == ZoneType.AttractionDeck)
                addZone(ZoneType.Junkyard);
        }
    }
}
