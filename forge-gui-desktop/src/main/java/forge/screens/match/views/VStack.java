/*
 * Forge: Play Magic: the Gathering.
 * Copyright (C) 2011  Nate
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU General Public License as published by
 * the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with this program.  If not, see <http://www.gnu.org/licenses/>.
 */
package forge.screens.match.views;

import java.awt.Color;
import java.awt.Component;
import java.awt.Dimension;
import java.awt.Font;
import java.awt.FontMetrics;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.Point;
import java.awt.Rectangle;
import java.awt.RenderingHints;
import java.awt.geom.RoundRectangle2D;
import java.awt.BasicStroke;
import java.awt.Stroke;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.awt.image.BufferedImage;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

import javax.swing.JCheckBoxMenuItem;
import javax.swing.JMenuItem;
import javax.swing.JPanel;
import javax.swing.JPopupMenu;
import javax.swing.ScrollPaneConstants;
import javax.swing.SwingUtilities;
import javax.swing.border.EmptyBorder;

import forge.CachedCardImage;
import forge.Singletons;
import forge.game.GameView;
import forge.game.card.CardView;
import forge.game.card.CardView.CardStateView;
import forge.game.player.PlayerView;
import forge.game.spellability.StackItemView;
import forge.gamemodes.match.YieldUpdate;
import forge.gui.UiCommand;
import forge.gui.card.CardDetailUtil;
import forge.gui.card.CardDetailUtil.DetailColors;
import forge.gui.framework.DragCell;
import forge.gui.framework.DragTab;
import forge.gui.framework.EDocID;
import forge.gui.framework.IVDoc;
import forge.interfaces.IGameController;
import forge.player.AutoYieldStore.TriggerDecision;
import forge.screens.match.controllers.CDock.ArcState;
import forge.screens.match.controllers.CStack;
import forge.toolbox.FLabel;
import forge.toolbox.FMouseAdapter;
import forge.toolbox.FScrollPanel;
import forge.toolbox.FSkin;
import forge.toolbox.FSkin.SkinnedTextArea;
import forge.toolbox.FSkinStyle;
import forge.toolbox.ModernPaint;
import forge.util.Localizer;
import forge.util.collect.FCollectionView;
import forge.view.FDialog;
import forge.view.FFrame;
import forge.view.arcane.motion.MotionStage;
import forge.view.arcane.motion.StackEntry;
import net.miginfocom.swing.MigLayout;

/**
 * Assembles Swing components of stack report.
 *
 * <br><br><i>(V at beginning of class name denotes a view class.)</i>
 */
public class VStack implements IVDoc<CStack> {

    // Fields used with interface IVDoc
    private DragCell parentCell;
    private final DragTab tab = new DragTab(Localizer.getInstance().getMessage("lblStack"));

    // Top-level containers
    private final FScrollPanel scroller = new FScrollPanel(new MigLayout("insets 0, gap 0, wrap"), true,
            ScrollPaneConstants.VERTICAL_SCROLLBAR_AS_NEEDED, ScrollPaneConstants.HORIZONTAL_SCROLLBAR_NEVER);

    // Other fields
    private final AbilityMenu abilityMenu = new AbilityMenu();

    // dashed outline of a stack entry that can be picked as a target; a picked entry gets a solid red one
    private static final Color SELECTABLE_COLOR = new Color(255, 215, 0);

    private StackInstanceTextArea hoveredItem;

    // The stack can live in a window of its own; its cell then offers to dock it back
    private FDialog popOut;
    private final FLabel btnPopOut = new FLabel.Builder().text("\u2197").fontSize(13).hoverable()
            .tooltip(Localizer.getInstance().getMessage("lblStackPopOut"))
            .cmdClick((UiCommand) this::togglePopOut).build();
    private final FLabel lblPoppedOut = new FLabel.Builder().fontSize(12).hoverable()
            .text("<html><center>" + Localizer.getInstance().getMessage("lblStackPoppedOut") + "</center></html>")
            .cmdClick((UiCommand) this::dock).build();

    public StackInstanceTextArea getHoveredItem() {
        return hoveredItem;
    }

    private final CStack controller;
    public VStack(final CStack controller) {
        this.controller = controller;
    }

    @Override
    public void populate() {
        final JPanel body = parentCell.getBody();
        body.setLayout(new MigLayout("insets 3px, gap 0, wrap"));
        body.add(btnPopOut, "align right, w 22px!, h 18px!");
        if (popOut == null) {
            body.add(scroller, "grow, push");
        } else {
            body.add(lblPoppedOut, "grow, push");
        }
    }

    private void togglePopOut() {
        if (popOut == null) {
            popOutStack();
        } else {
            dock();
        }
    }

    /**
     * Moves the stack into a window of its own, which keeps its place while the
     * match lasts. It opens at the right of the match window, away from the
     * centre where prompts and dialogs open, and shares their owner so a modal
     * dialog can always come in front of it.
     */
    private void popOutStack() {
        final FFrame frame = Singletons.getView().getFrame();
        popOut = new FDialog(false, true, "0") {
            @Override
            public void setLocationRelativeTo(final Component c) {
                // placed once, below; showing it again keeps where it was moved to
            }

            @Override
            public void setVisible(final boolean visible) {
                super.setVisible(visible);
                if (!visible && popOut == this) {
                    dock(); // closed from its title bar
                }
            }
        };
        popOut.setTitle(Localizer.getInstance().getMessage("lblStack"));
        popOut.setFocusableWindowState(false);
        popOut.add(scroller, "w 100%!, h 100%!");
        final int width = Math.max(260, frame.getWidth() / 5);
        popOut.setSize(width, Math.max(320, frame.getHeight() / 2));
        popOut.setLocation(frame.getX() + frame.getWidth() - width - 24, frame.getY() + 80);
        repopulate();
        popOut.setVisible(true);
        updateStack();
    }

    /** Puts a popped-out stack back in its cell and closes its window. */
    public void dock() {
        if (popOut == null) {
            return;
        }
        final FDialog window = popOut;
        popOut = null;
        window.remove(scroller);
        window.setVisible(false);
        window.dispose();
        repopulate();
        updateStack();
    }

    private void repopulate() {
        if (parentCell == null) {
            return;
        }
        parentCell.getBody().removeAll();
        populate();
        parentCell.getBody().revalidate();
        parentCell.getBody().repaint();
    }

    @Override
    public void setParentCell(final DragCell cell0) {
        parentCell = cell0;
    }

    @Override
    public DragCell getParentCell() {
        return parentCell;
    }

    @Override
    public EDocID getDocumentID() {
        return EDocID.REPORT_STACK;
    }

    @Override
    public DragTab getTabLabel() {
        return tab;
    }

    @Override
    public CStack getLayoutControl() {
        return controller;
    }

    public void updateStack() {
        final GameView model = controller.getMatchUI().getGameView();

        if (model == null) {
            return;
        }

        final FCollectionView<StackItemView> items = model.getStack();
        tab.setText(Localizer.getInstance().getMessage("lblStack") + " : " + items.size());

        // No need to update the rest unless it's showing, in its cell or its own window
        if (popOut == null && (parentCell == null || !parentCell.getSelected().equals(this))) { return; }

        hoveredItem = null;
        // The motion stage needs the entries as shown before the rebuild, then as rebuilt.
        // A popped-out stack is in another window, where the motion layer can't draw.
        final MotionStage stage = controller.getMatchUI().getMotionStage();
        stage.stackChanging(popOut == null ? currentEntries() : new ArrayList<>());
        scroller.removeAll();

        final Iterable<StackItemView> safeItems = controller.getMatchUI().isNetGame()
                ? items.threadSafeIterable() : items;
        boolean isFirst = true;
        for (final StackItemView item : safeItems) {
            final StackInstanceTextArea tar = new StackInstanceTextArea(item);

            scroller.add(tar, "pushx, growx" + (isFirst ? "" : ", gaptop 2px"));

            //update the Card Picture/Detail when the spell is added to the stack
            if (isFirst) {
                isFirst = false;
                controller.getMatchUI().setCard(item.getSourceCard());
            }
        }

        scroller.revalidate();
        scroller.repaint();

        SwingUtilities.invokeLater(scroller::scrollToTop);
        stage.stackChanged(popOut == null ? currentEntries() : new ArrayList<>());
    }

    private List<StackEntry> currentEntries() {
        final List<StackEntry> entries = new ArrayList<>();
        for (final Component c : scroller.getComponents()) {
            if (c instanceof StackInstanceTextArea) {
                final StackItemView item = ((StackInstanceTextArea) c).getItem();
                if (item != null && item.getSourceCard() != null) {
                    entries.add(new StackEntry(item.getId(), item.getSourceCard().getId(), item.isTrigger(), c,
                            new Rectangle(StackInstanceTextArea.PADDING, StackInstanceTextArea.PADDING,
                                    StackInstanceTextArea.CARD_WIDTH, StackInstanceTextArea.CARD_HEIGHT)));
                }
            }
        }
        return entries;
    }

    /** Repaints the entries, for when a stack target was marked, picked or unmarked (the outline is painted per entry). */
    public void repaintSelection() {
        scroller.repaint();
    }

    @SuppressWarnings("serial")
    public class StackInstanceTextArea extends SkinnedTextArea {
        public static final int PADDING = 5;
        public static final int CARD_WIDTH = 72;
        public static final int CARD_HEIGHT = 100;//Math.round((float)CARD_WIDTH * CardPanel.ASPECT_RATIO);
        // the space between the card and the text
        private static final int TEXT_GAP = 4;

        private final StackItemView item;
        private final CachedCardImage cachedImage;
        // What the entry is and whose it is, painted above its text
        private final String kind;
        private final boolean mine;
        // what the entry targets, painted below its text, or null when it targets nothing
        private final String targets;
        private final boolean targetsYou;
        private final Font kindFont = FSkin.getRelativeFont(10).getBaseFont();
        private final Font targetFont = FSkin.getRelativeFont(10).getBaseFont().deriveFont(Font.BOLD);

        public StackItemView getItem() {
            return item;
        }

        @Override
        public Point getLocationOnScreen() {
            try {
                return super.getLocationOnScreen();
            } catch (final Exception e) {
                //suppress exception that can occur if stack hidden while over an item
                if (hoveredItem == this) {
                    hoveredItem = null; //reset this if this happens
                }
                return null;
            }
        }

        public StackInstanceTextArea(final StackItemView item0) {
            item = item0;

            final String txt = (item.isOptionalTrigger() && controller.getMatchUI().isLocalPlayer(item.getActivatingPlayer())
                    ? "(OPTIONAL) " : "") + item.getText();

            setText(txt);
            mine = controller.getMatchUI().isLocalPlayer(item.getActivatingPlayer());
            kind = kindOf(item, mine);
            targets = targetsOf(item);
            targetsYou = !mine && targetsLocalPlayer(item);
            // modern skins paint their own rounded background
            setOpaque(!FSkinStyle.isModern());
            final int kindHeight = getFontMetrics(kindFont).getHeight();
            final int targetHeight = targets == null ? 0 : getFontMetrics(targetFont).getHeight() + 2;
            setBorder(new EmptyBorder(PADDING + kindHeight, CARD_WIDTH + 2 * PADDING + TEXT_GAP, PADDING + targetHeight, PADDING));
            setFocusable(false);
            setEditable(false);
            setLineWrap(true);
            setFont(FSkin.getFont());
            setWrapStyleWord(true);
            setMinimumSize(new Dimension(CARD_WIDTH + 2 * PADDING, CARD_HEIGHT + 2 * PADDING));
            
            // if the top of the stack is not assigned yet...
            if (hoveredItem == null)
            {
            	// set things up to draw an arc from it...
                hoveredItem = StackInstanceTextArea.this;
                controller.getMatchUI().setCard(item.getSourceCard());
            }

            addMouseListener(new MouseAdapter() {
                @Override
                public void mouseEntered(final MouseEvent e) {
                    if (controller.getMatchUI().getCDock().getArcState() == ArcState.MOUSEOVER)	{
                        hoveredItem = StackInstanceTextArea.this;
                    }
                    controller.getMatchUI().setCard(item.getSourceCard());

                }

                @Override
                public void mouseExited(final MouseEvent e) {
                    if (controller.getMatchUI().getCDock().getArcState() == ArcState.MOUSEOVER)	{
                        if (hoveredItem == StackInstanceTextArea.this) {
                            hoveredItem = null;
                        }
                    }
                }
                
                @Override
                public void mouseClicked(final MouseEvent e) {
                    if (controller.getMatchUI().getCDock().getArcState() == ArcState.ON) {
                        if (hoveredItem == StackInstanceTextArea.this) {
                            hoveredItem = null;
                        }
                        else
                        {
                            hoveredItem = StackInstanceTextArea.this;
                            controller.getMatchUI().setCard(item.getSourceCard());
                        }
                    }
                }
            });

            addMouseListener(new FMouseAdapter() {
                @Override
                public void onLeftClick(final MouseEvent e) {
                    if (controller.getMatchUI().isSelectable(item)) { // a stack target is being chosen: a click picks (or unpicks) it
                        controller.getMatchUI().pickStackItem(item);
                        return;
                    }
                    onClick(e);
                }
                @Override
                public void onRightClick(final MouseEvent e) {
                    onClick(e);
                }
                private void onClick(final MouseEvent e) {
                    abilityMenu.setStackInstance(item);
                    boolean hasVisibleItem = false;
                    for (Component c : abilityMenu.getComponents()) {
                        if (c.isVisible()) {
                            hasVisibleItem = true;
                            break;
                        }
                    }
                    if (!hasVisibleItem) {
                        return;
                    }
                    abilityMenu.show(e.getComponent(), e.getX(), e.getY());
                }
            });

            // TODO: A hacky workaround is currently used to make the game not leak the color information for Morph cards.
            final CardStateView curState = item.getSourceCard().getCurrentState();
            final boolean isFaceDown = item.getSourceCard().isFaceDown();
            final DetailColors color = isFaceDown ? CardDetailUtil.DetailColors.FACE_DOWN : CardDetailUtil.getBorderColor(curState, true); // otherwise doesn't work correctly for face down Morphs
            if (FSkinStyle.isModern()) {
                setBackground(FSkin.getColor(mine ? FSkin.Colors.CLR_THEME2 : FSkin.Colors.CLR_INACTIVE).getColor());
                setForeground(FSkin.getColor(FSkin.Colors.CLR_TEXT).getColor());
            } else {
                setBackground(new Color(color.r, color.g, color.b));
                setForeground(FSkin.getHighContrastColor(getBackground()));
            }
            
            this.cachedImage = new CachedCardImage(item.getSourceCard(), controller.getMatchUI().getLocalPlayers(), CARD_WIDTH, CARD_HEIGHT) {
                @Override
                public void onImageFetched() {
                    repaint();
                }
            };
        }

        @Override
        public void paintComponent(final Graphics g) {
            if (FSkinStyle.isModern()) {
                // a rounded card: your entries tinted and outlined in the accent colour
                ModernPaint.fill(g, getBackground(), 0, 0, getWidth(), getHeight());
                if (mine) {
                    final Color accent = ModernPaint.accent();
                    ModernPaint.fill(g, new Color(accent.getRed(), accent.getGreen(), accent.getBlue(), 26),
                            0, 0, getWidth(), getHeight());
                }
                ModernPaint.outline(g, mine ? ModernPaint.accent() : FSkin.getColor(FSkin.Colors.CLR_BORDERS).getColor(),
                        getWidth(), getHeight());
            }
            super.paintComponent(g);

            final Graphics2D g2d = (Graphics2D) g;

            //draw image for source card
            final BufferedImage img = cachedImage.getImage();
            if (img != null) {
                if (FSkinStyle.isModern()) {
                    final Graphics2D clip = (Graphics2D) g2d.create();
                    clip.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                    clip.clip(new RoundRectangle2D.Float(PADDING, PADDING, CARD_WIDTH, CARD_HEIGHT, 6, 6));
                    clip.drawImage(img, null, PADDING, PADDING);
                    clip.dispose();
                } else {
                    g2d.drawImage(img, null, PADDING, PADDING);
                }
            }

            //what the entry is and whose it is, above the text
            final Graphics2D label = (Graphics2D) g2d.create();
            label.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
            label.setFont(kindFont);
            final Color fg = getForeground();
            label.setColor(new Color(fg.getRed(), fg.getGreen(), fg.getBlue(), 170));
            final FontMetrics fm = label.getFontMetrics();
            final int x = CARD_WIDTH + 2 * PADDING + TEXT_GAP;
            label.drawString(clipText(kind, fm, getWidth() - x - PADDING), x, PADDING + fm.getAscent());
            //what it targets, at the foot of the entry, in red when that is you or yours
            if (targets != null) {
                label.setFont(targetFont);
                label.setColor(targetsYou ? TARGETS_YOU_COLOR : new Color(fg.getRed(), fg.getGreen(), fg.getBlue(), 210));
                final FontMetrics tm = label.getFontMetrics();
                label.drawString(clipText(targets, tm, getWidth() - x - PADDING), x, getHeight() - PADDING - tm.getDescent());
            }
            label.dispose();

            //outline the entry while it can be picked as a target, and once it is picked
            final boolean picked = controller.getMatchUI().isHighlighted(item);
            if (picked || controller.getMatchUI().isSelectable(item)) {
                final Stroke oldStroke = g2d.getStroke();
                g2d.setColor(picked ? Color.RED : SELECTABLE_COLOR);
                g2d.setStroke(picked ? new BasicStroke(3f)
                        : new BasicStroke(3f, BasicStroke.CAP_BUTT, BasicStroke.JOIN_MITER, 10f, new float[] {8f, 6f}, 0f));
                g2d.drawRect(1, 1, getWidth() - 3, getHeight() - 3);
                g2d.setStroke(oldStroke);
            }
        }
    }

    // "Instant · You", "Trigger · Fenrir": the spell's type line, or the kind of ability, and its controller
    private static String kindOf(final StackItemView item, final boolean mine) {
        final Localizer localizer = Localizer.getInstance();
        final String what;
        if (item.isTrigger()) {
            what = localizer.getMessage("lblStackTrigger");
        } else if (item.isAbility()) {
            what = localizer.getMessage("lblStackAbility");
        } else {
            final CardStateView state = item.getSourceCard().getCurrentState();
            what = item.getSourceCard().isFaceDown() ? "" : CardDetailUtil.formatCardType(state, true);
        }
        final String who = mine ? localizer.getMessage("lblStackYou")
                : item.getActivatingPlayer() == null ? "" : item.getActivatingPlayer().getName();
        if (what.isEmpty()) {
            return who;
        }
        return who.isEmpty() ? what : what + " \u00b7 " + who;
    }

    private static final Color TARGETS_YOU_COLOR = new Color(229, 72, 77);

    // "→ Grizzly Bears, You": everything the entry and its sub-abilities target, or null for nothing
    private String targetsOf(final StackItemView item) {
        final Localizer localizer = Localizer.getInstance();
        final Set<String> names = new LinkedHashSet<>();
        for (StackItemView instance = item; instance != null; instance = instance.getSubInstance()) {
            for (final CardView card : orEmpty(instance.getTargetCards())) {
                if (card.getName() != null && !card.getName().isEmpty()) {
                    names.add(card.getName());
                }
            }
            for (final PlayerView player : orEmpty(instance.getTargetPlayers())) {
                names.add(controller.getMatchUI().isLocalPlayer(player) ? localizer.getMessage("lblStackYou") : player.getName());
            }
            for (final StackItemView target : orEmpty(instance.getTargetStackItems())) {
                if (target.getSourceCard() != null && target.getSourceCard().getName() != null) {
                    names.add(target.getSourceCard().getName());
                }
            }
        }
        return names.isEmpty() ? null : "\u2192 " + String.join(", ", names);
    }

    // True if the entry targets a local player or something a local player controls
    private boolean targetsLocalPlayer(final StackItemView item) {
        for (StackItemView instance = item; instance != null; instance = instance.getSubInstance()) {
            for (final PlayerView player : orEmpty(instance.getTargetPlayers())) {
                if (controller.getMatchUI().isLocalPlayer(player)) {
                    return true;
                }
            }
            for (final CardView card : orEmpty(instance.getTargetCards())) {
                if (card.getController() != null && controller.getMatchUI().isLocalPlayer(card.getController())) {
                    return true;
                }
            }
        }
        return false;
    }

    // A stack item's target lists are null when it has none of that kind
    private static <T> Iterable<T> orEmpty(final Iterable<T> items) {
        return items == null ? Collections.emptyList() : items;
    }

    private static String clipText(final String text, final FontMetrics fm, final int width) {
        if (fm.stringWidth(text) <= width) {
            return text;
        }
        String clipped = text;
        while (!clipped.isEmpty() && fm.stringWidth(clipped + "\u2026") > width) {
            clipped = clipped.substring(0, clipped.length() - 1);
        }
        return clipped + "\u2026";
    }

    //========= Custom class handling

    private final class AbilityMenu extends JPopupMenu {
        private static final long serialVersionUID = 1548494191627807962L;
        private final JCheckBoxMenuItem jmiAutoYield;
        private final JCheckBoxMenuItem jmiAlwaysYes;
        private final JCheckBoxMenuItem jmiAlwaysNo;
        private final JMenuItem jmiYieldToStack;
        private final JMenuItem jmiYieldToEntireStack;
        private String yieldKey = "";
        private boolean abilityScope;

        public AbilityMenu(){
            jmiAutoYield = new JCheckBoxMenuItem(Localizer.getInstance().getMessage("cbpAutoYieldMode"));
            jmiAutoYield.addActionListener(arg0 -> {
                final boolean autoYield = controller.getMatchUI().getGameController().shouldAutoYield(yieldKey);
                controller.getMatchUI().getGameController().setShouldAutoYield(yieldKey, !autoYield, abilityScope);
            });
            add(jmiAutoYield);

            jmiAlwaysYes = new JCheckBoxMenuItem(Localizer.getInstance().getMessage("lblAlwaysYes"));
            jmiAlwaysYes.addActionListener(arg0 -> {
                if (yieldKey.isEmpty()) return;
                IGameController gc = controller.getMatchUI().getGameController();
                TriggerDecision next = gc.getTriggerDecision(yieldKey) == TriggerDecision.ACCEPT ? TriggerDecision.ASK : TriggerDecision.ACCEPT;
                gc.setTriggerDecision(yieldKey, next, abilityScope);
            });
            add(jmiAlwaysYes);

            jmiAlwaysNo = new JCheckBoxMenuItem(Localizer.getInstance().getMessage("lblAlwaysNo"));
            jmiAlwaysNo.addActionListener(arg0 -> {
                if (yieldKey.isEmpty()) return;
                IGameController gc = controller.getMatchUI().getGameController();
                TriggerDecision next = gc.getTriggerDecision(yieldKey) == TriggerDecision.DECLINE ? TriggerDecision.ASK : TriggerDecision.DECLINE;
                gc.setTriggerDecision(yieldKey, next, abilityScope);
            });
            add(jmiAlwaysNo);

            jmiYieldToStack = new JMenuItem(Localizer.getInstance().getMessage("lblYieldToStack"));
            jmiYieldToStack.addActionListener(arg0 -> {
                final PlayerView local = controller.getMatchUI().getCurrentPlayer();
                if (local == null) return;
                controller.getMatchUI().getGameController().sendYieldUpdate(new YieldUpdate.StackYield(local, true, true));
            });
            add(jmiYieldToStack);

            jmiYieldToEntireStack = new JMenuItem(Localizer.getInstance().getMessage("lblYieldToEntireStack"));
            jmiYieldToEntireStack.addActionListener(arg0 -> {
                final PlayerView local = controller.getMatchUI().getCurrentPlayer();
                if (local == null) return;
                controller.getMatchUI().getGameController().sendYieldUpdate(new YieldUpdate.StackYield(local, true, false));
            });
            add(jmiYieldToEntireStack);
        }

        public void setStackInstance(final StackItemView item0) {
            yieldKey = item0.getKey();
            abilityScope = controller.getMatchUI().getGameController().getYieldController().isAbilityScope();

            jmiAutoYield.setVisible(item0.isAbility());
            jmiAutoYield.setSelected(item0.isAbility()
                    && controller.getMatchUI().getGameController().shouldAutoYield(yieldKey));

            if (item0.isOptionalTrigger() && controller.getMatchUI().isLocalPlayer(item0.getActivatingPlayer()) && !yieldKey.isEmpty()) {
                TriggerDecision decision = controller.getMatchUI().getGameController().getTriggerDecision(yieldKey);
                jmiAlwaysYes.setSelected(decision == TriggerDecision.ACCEPT);
                jmiAlwaysNo.setSelected(decision == TriggerDecision.DECLINE);
                jmiAlwaysYes.setVisible(true);
                jmiAlwaysNo.setVisible(true);
            } else {
                jmiAlwaysYes.setVisible(false);
                jmiAlwaysNo.setVisible(false);
            }
        }
    }
}
