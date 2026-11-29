/*
 * Forge: Play Magic: the Gathering.
 * Copyright (C) 2011  Forge Team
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
package forge.screens.match;

import java.awt.AlphaComposite;
import java.awt.Color;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.Point;
import java.awt.Rectangle;
import java.awt.RenderingHints;
import java.awt.Shape;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.awt.geom.AffineTransform;
import java.awt.geom.Area;
import java.awt.geom.GeneralPath;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

import javax.swing.JComponent;
import javax.swing.JPanel;

import forge.Singletons;
import forge.game.GameEntityView;
import forge.game.GameView;
import forge.game.card.CardView;
import forge.game.combat.CombatView;
import forge.game.player.PlayerView;
import forge.game.spellability.StackItemView;
import forge.localinstance.properties.ForgePreferences.FPref;
import forge.model.FModel;
import forge.screens.match.controllers.CDock.ArcState;
import forge.screens.match.views.VField;
import forge.screens.match.views.VStack.StackInstanceTextArea;
import forge.toolbox.FSkin;
import forge.toolbox.FSkin.SkinnedPanel;
import forge.view.arcane.CardPanel;
import forge.view.arcane.CardPanelContainer;
import forge.view.arcane.motion.MotionStage;
import forge.view.arcane.util.Animation;
import forge.view.arcane.util.CardPanelMouseListener;
import forge.view.arcane.util.Easing;

/**
 * Semi-transparent overlay panel. Should be used with layered panes.
 * 
 */
@SuppressWarnings("serial")
public class TargetingOverlay {
    private final CMatchUI matchUI;
    private final OverlayPanel pnl = new OverlayPanel();
    private final List<CardPanel> cardPanels = new ArrayList<>();
    private final List<Arc> arcsFoeAtk = new ArrayList<>();
    private final List<Arc> arcsFoeDef = new ArrayList<>();
    private final List<Arc> arcsFriend = new ArrayList<>();
    private final ArcAssembler assembler = new ArcAssembler();
    private final Set<Integer> stackItemIDs = new HashSet<>();
    // What the last paint drew, so a change repaints only the area its arrows cover
    private final List<Arc> paintedFoeAtk = new ArrayList<>();
    private final List<Arc> paintedFoeDef = new ArrayList<>();
    private final List<Arc> paintedFriend = new ArrayList<>();
    private Rectangle paintedBounds = null;

    private static class Arc {
        private final int x1, y1, x2, y2;

        private Arc(final Point end, final Point start) {
            x1 = start.x;
            y1 = start.y;
            x2 = end.x;
            y2 = end.y;
        }
        
        @Override
        public boolean equals(Object obj)
        {
        	Arc arc = (Arc)obj;
        	return ((arc.x1 == x1) && (arc.x2 == x2) && (arc.y1 == y1) && (arc.y2 == y2));
        }

        @Override
        public int hashCode() {
            return Objects.hash(x1, y1, x2, y2);
        }
    }

    // M22: when each arrow on screen first appeared, while it still grows toward its target
    private static final long GROW_MILLIS = 200;
    private final Map<Arc, Long> growing = new HashMap<>();
    private Animation growTicker;
    // M22: arrows that just went away, fading out in the colour of the list they were in
    private static final long FADE_MILLIS = 140;
    private enum ArcKind { FRIEND, FOE_ATK, FOE_DEF }
    private final Map<Arc, ArcKind> fadingKinds = new HashMap<>();
    private final Map<Arc, Long> fadingSince = new HashMap<>();

    private final Set<CardView> cardsVisualized = new HashSet<>();
    private CardPanel activePanel = null;

    //private long lastUpdated = System.currentTimeMillis(); // TODO: determine if timer is needed (see below)
    private int allowedUpdates = 0;
    private final int MAX_CONSECUTIVE_UPDATES = 1;

    private enum ArcConnection {
        Friends,
        FoesAttacking,
        FoesBlocking,
        FriendsStackTargeting,
        FoesStackTargeting
    }

    /**
     * Semi-transparent overlay panel. Should be used with layered panes.
     */
    public TargetingOverlay(final CMatchUI matchUI) {
        this.matchUI = matchUI;
        pnl.setOpaque(false);
        pnl.setVisible(true);
        pnl.setFocusTraversalKeysEnabled(false);
        pnl.setBackground(FSkin.getColor(FSkin.Colors.CLR_ZEBRA));
    }

    /** @return {@link javax.swing.JPanel} */
    public JPanel getPanel() {
        return this.pnl;
    }

    // The original version of assembleArcs, without code to throttle it.
    // Re-added as the new version was causing issues for at least one user.
    private void assembleArcs(final CombatView combat) {
        //List<VField> fields = VMatchUI.SINGLETON_INSTANCE.getFieldViews();
        arcsFoeAtk.clear();
        arcsFoeDef.clear();
        arcsFriend.clear();
        cardPanels.clear();
        cardsVisualized.clear();

        final StackInstanceTextArea activeStackItem = matchUI.getCStack().getView().getHoveredItem();

        switch (matchUI.getCDock().getArcState()) {
            case OFF:
                return;
            case MOUSEOVER:
                // Draw only hovered card
                activePanel = null;
                for (final VField f : matchUI.getFieldViews()) {
                    cardPanels.addAll(f.getTabletop().getCardPanels());
                    final List<CardPanel> cPanels = f.getTabletop().getCardPanels();
                    for (final CardPanel c : cPanels) {
                        if (c.isSelected()) {
                            activePanel = c;
                            break;
                        }
                    }
                }
                if (activePanel == null && activeStackItem == null) { return; }
                break;
            case ON:
                // Draw all
                for (final VField f : matchUI.getFieldViews()) {
                    cardPanels.addAll(f.getTabletop().getCardPanels());
                }
        }

        //final Point docOffsets = FView.SINGLETON_INSTANCE.getLpnDocument().getLocationOnScreen();
        // Locations of arc endpoint, per card, with ID as primary key.
        final Map<Integer, Point> endpoints = new HashMap<>();

        Point cardLocOnScreen;
        Point locOnScreen = this.getPanel().getLocationOnScreen();

        for (CardPanel c : cardPanels) {
            if (c.isShowing()) {
	            cardLocOnScreen = c.getCardLocationOnScreen();
            endpoints.put(c.getCard().getId(), new Point(
                (int) (cardLocOnScreen.getX() - locOnScreen.getX() + (float)c.getWidth() * CardPanel.TARGET_ORIGIN_FACTOR_X),
	                (int) (cardLocOnScreen.getY() - locOnScreen.getY() + (float)c.getHeight() * CardPanel.TARGET_ORIGIN_FACTOR_Y)
            ));
           }
       }

        if (matchUI.getCDock().getArcState() == ArcState.MOUSEOVER) {
            // Only work with the active panel
            if (activePanel != null) {
                addArcsForCard(activePanel.getCard(), endpoints, combat);
            }
        }
        else {
            // Work with all card panels currently visible
            for (final CardPanel c : cardPanels) {
                if (!c.isShowing()) {
                    continue;
                }
                addArcsForCard(c.getCard(), endpoints, combat);
            }
        }

        //draw arrow connecting active item on stack
        if (activeStackItem != null) {
            Point itemLocOnScreen = activeStackItem.getLocationOnScreen();
            if (itemLocOnScreen != null) {
                itemLocOnScreen.x += StackInstanceTextArea.CARD_WIDTH * CardPanel.TARGET_ORIGIN_FACTOR_X + StackInstanceTextArea.PADDING - locOnScreen.getX();
                itemLocOnScreen.y += StackInstanceTextArea.CARD_HEIGHT * CardPanel.TARGET_ORIGIN_FACTOR_Y + StackInstanceTextArea.PADDING - locOnScreen.getY();
    
                StackItemView instance = activeStackItem.getItem();
                PlayerView activator = instance.getActivatingPlayer();
                while (instance != null) {
                    for (CardView c : instance.getTargetCards()) {
                        addArc(endpoints.get(c.getId()), itemLocOnScreen, activator.isOpponentOf(c.getController()) ?
                                ArcConnection.FoesStackTargeting : ArcConnection.FriendsStackTargeting);
                    }
                    for (PlayerView p : instance.getTargetPlayers()) {
                        Point point = getPlayerTargetingArrowPoint(p, locOnScreen);
                        if(point != null) {
                            addArc(point, itemLocOnScreen, activator.isOpponentOf(p) ?
                                    ArcConnection.FoesStackTargeting : ArcConnection.FriendsStackTargeting);
                        }
                    }
                    instance = instance.getSubInstance();
                }
            }
        }
    }

    // A throttled version of assembleArcs. Though it is still called on every
    // repaint, we take means to avoid it fully running every time (to reduce CPU usage).
    private boolean assembleArcs(final CombatView combat, boolean forceAssemble) {
        if (!this.getPanel().isShowing()) {
            return false;
        }

        if (!forceAssemble) {
            /* -- Minimum update frequency timer, currently disabled --
            long now = System.currentTimeMillis();
            if (now - lastUpdated <= 10) {
                // TODO: Minimum timer needed? How bad are CPU spikes without this on fast machines?
                return false;
            }
            */
            if (allowedUpdates >= MAX_CONSECUTIVE_UPDATES) {
                // Reduce update spam by blocking every Nth attempt (zero-based).
                // N should be adjusted to as low as possible to keep CPU usage low,
                // while being high enough to avoid visual artifacts.
                allowedUpdates = 0;
                return false;
            } else {
                allowedUpdates++;
                //lastUpdated = now; // Uncomment if enabling timer above
            }
        }

        if (!assembler.isListening() && matchUI != null && matchUI.getFieldViews() != null) {
            assembler.setListening(true);
            for (final VField f : matchUI.getFieldViews()) {
                f.getTabletop().addLayoutListener(assembler);
                f.getTabletop().addCardPanelMouseListener(assembler);
            }
        }
        //List<VField> fields = VMatchUI.SINGLETON_INSTANCE.getFieldViews();
        arcsFoeAtk.clear();
        arcsFoeDef.clear();
        arcsFriend.clear();
        cardPanels.clear();
        cardsVisualized.clear();

        try {
            switch (matchUI.getCDock().getArcState()) {
                case OFF:
                    return true;
                case MOUSEOVER:
                    // Draw only hovered card
                    activePanel = null;
                    for (final VField f : matchUI.getFieldViews()) {
                        cardPanels.addAll(f.getTabletop().getCardPanels());
                        final List<CardPanel> cPanels = f.getTabletop().getCardPanels();
                        for (final CardPanel c : cPanels) {
                            if (c.isSelected()) {
                                activePanel = c;
                                break;
                            }
                        }
                    }
                    if (activePanel == null) { return true; }
                    break;
                case ON:
                    // Draw all
                    for (final VField f : matchUI.getFieldViews()) {
                        cardPanels.addAll(f.getTabletop().getCardPanels());
                    }
            }

            //final Point docOffsets = FView.SINGLETON_INSTANCE.getLpnDocument().getLocationOnScreen();
            // Locations of arc endpoint, per card, with ID as primary key.
            final Map<Integer, Point> endpoints = getCardEndpoints();

            if (matchUI.getCDock().getArcState() == ArcState.MOUSEOVER) {
                // Only work with the active panel
                if (activePanel != null) {
                    addArcsForCard(activePanel.getCard(), endpoints, combat);
                }
            }
            else {
                // Work with all card panels currently visible
                for (final CardPanel c : cardPanels) {
                    if (!c.isShowing()) {
                        continue;
                    }
                    addArcsForCard(c.getCard(), endpoints, combat);
                }
            }
        } catch (Exception e) {
            e.printStackTrace();
        }

        return true;
    }

    private Map<Integer, Point> getCardEndpoints() {
        final Map<Integer, Point> endpoints = new HashMap<>();

        Point cardLocOnScreen;
        Point locOnScreen = this.getPanel().getLocationOnScreen();

        for (CardPanel c : cardPanels) {
            if (c.isShowing()) {
	            cardLocOnScreen = c.getCardLocationOnScreen();
	            endpoints.put(c.getCard().getId(), new Point(
	                (int) (cardLocOnScreen.getX() - locOnScreen.getX() + (float)c.getWidth() * CardPanel.TARGET_ORIGIN_FACTOR_X),
	                (int) (cardLocOnScreen.getY() - locOnScreen.getY() + (float)c.getHeight() * CardPanel.TARGET_ORIGIN_FACTOR_Y)
	            ));
            }
        }
        return endpoints;
    }

    // This section is a refactored portion of the new-style assembleArcs.
    private void assembleStackArrows() {
        if (!this.getPanel().isShowing()) {
            return;
        }

        final StackInstanceTextArea activeStackItem = matchUI.getCStack().getView().getHoveredItem();

        if (activeStackItem != null) {
            // Add event listeners to the stack item to repaint on mouse
            // entry/exit, to clear up visual artifacts of our arrows
            if (stackItemIDs.add(activeStackItem.hashCode())) {
                activeStackItem.addMouseListener(new MouseAdapter() {
                    @Override
                    public void mouseEntered(final MouseEvent e) {
                    	if (matchUI.getCDock().getArcState() == ArcState.MOUSEOVER)	{
                    		assembleStackArrows();
                    		repaintArcs();
                    	}
                    }
                    @Override
                    public void mouseExited(final MouseEvent e) {
                    	if (matchUI.getCDock().getArcState() == ArcState.MOUSEOVER)	{
                    		assembleStackArrows();
                    		repaintArcs();
                    	}
                    }
                    @Override
                    public void mouseClicked(final MouseEvent e) {
                    	if (matchUI.getCDock().getArcState() == ArcState.ON) {
                    		assembleStackArrows();
                    		repaintArcs();
                    	}
                    }
                });
            }
            final Map<Integer, Point> endpoints = getCardEndpoints();
            Point locOnScreen = this.getPanel().getLocationOnScreen();
            Point itemLocOnScreen = activeStackItem.getLocationOnScreen();
            if (itemLocOnScreen != null) {
                itemLocOnScreen.x += StackInstanceTextArea.CARD_WIDTH * CardPanel.TARGET_ORIGIN_FACTOR_X + StackInstanceTextArea.PADDING - locOnScreen.getX();
                itemLocOnScreen.y += StackInstanceTextArea.CARD_HEIGHT * CardPanel.TARGET_ORIGIN_FACTOR_Y + StackInstanceTextArea.PADDING - locOnScreen.getY();
    
                StackItemView instance = activeStackItem.getItem();
                PlayerView activator = instance.getActivatingPlayer();
                while (instance != null) {
                    for (CardView c : instance.getTargetCards()) {
                        addArc(endpoints.get(c.getId()), itemLocOnScreen, activator.isOpponentOf(c.getController()) ?
                                ArcConnection.FoesStackTargeting : ArcConnection.FriendsStackTargeting);
                    }
                    for (PlayerView p : instance.getTargetPlayers()) {
                        Point point = getPlayerTargetingArrowPoint(p, locOnScreen);
                        if (point != null) {
                            addArc(point, itemLocOnScreen, activator.isOpponentOf(p) ?
                                    ArcConnection.FoesStackTargeting : ArcConnection.FriendsStackTargeting);
                        }
                    }
                    instance = instance.getSubInstance();
                }
            }
        }
    }

    private Point getPlayerTargetingArrowPoint(final PlayerView p, final Point locOnScreen) {
        final JComponent avatarArea = matchUI.getFieldViewFor(p).getAvatarArea();
        if(!avatarArea.isShowing()) {
            return null;
        }

        final Point point = avatarArea.getLocationOnScreen();
        point.x += avatarArea.getWidth() / 2 - locOnScreen.x;
        point.y += avatarArea.getHeight() / 2 - locOnScreen.y;
        return point;
    }

    private void addArc(Point end, Point start, ArcConnection connects) {
        if (start == null || end == null) {
            return;
        }
        
        Arc newArc = new Arc(end,start);
        
        switch (connects) {
            case Friends:
            case FriendsStackTargeting:
            	if (!arcsFriend.contains(newArc)) {
            		arcsFriend.add(newArc);
            	}
                break;
            case FoesAttacking:
                if (!arcsFoeAtk.contains(newArc)) {
                	arcsFoeAtk.add(newArc);
                }
                break;
            case FoesBlocking:
            case FoesStackTargeting:
            	if (!arcsFoeDef.contains(newArc)) {
            		arcsFoeDef.add(newArc);
            	}
            	break;
        }
    }

    private void addArcsForCard(final CardView c, final Map<Integer, Point> endpoints, final CombatView combat) {
        if (!cardsVisualized.add(c)) {
            return; //don't add arcs for cards if card already visualized
        }

        final CardView attachedTo = c.getAttachedTo();
        final CardView paired = c.getPairedWith();

        if (null != attachedTo) {
            if (attachedTo.getController() != null && !attachedTo.getController().equals(c.getController())) {
                addArc(endpoints.get(attachedTo.getId()), endpoints.get(c.getId()), ArcConnection.Friends);
                cardsVisualized.add(attachedTo);
            }
        }

        for (final CardView enc : c.getAttachedCards()) {
            if (enc.getController() != null && !enc.getController().equals(c.getController())) {
                addArc(endpoints.get(c.getId()), endpoints.get(enc.getId()), ArcConnection.Friends);
                cardsVisualized.add(enc);
            }
        }

        if (null != paired) {
            addArc(endpoints.get(paired.getId()), endpoints.get(c.getId()), ArcConnection.Friends);
            cardsVisualized.add(paired);
        }
        if (null != combat) {
            final GameEntityView defender = combat.getDefender(c);
            // if c is attacking a planeswalker
            if (defender instanceof CardView) {
                addArc(endpoints.get(defender.getId()), endpoints.get(c.getId()), ArcConnection.FoesAttacking);
            }
            // if c is attacking a player
            if (defender instanceof PlayerView) {
                final JComponent avatarArea = matchUI.getFieldViewFor((PlayerView)defender).getAvatarArea();
                if(avatarArea.isShowing()) {
                    Point locOnScreen = this.getPanel().getLocationOnScreen();
                    Point point = getPlayerTargetingArrowPoint((PlayerView)defender, locOnScreen);
                    addArc(point, endpoints.get(c.getId()), ArcConnection.FoesAttacking);
                }
            }
            // if c is a planeswalker that's being attacked
            for (final CardView pwAttacker : combat.getAttackersOf(c)) {
                addArc(endpoints.get(c.getId()), endpoints.get(pwAttacker.getId()), ArcConnection.FoesAttacking);
            }
            for (final CardView attackingCard : combat.getAttackers()) {
                final Iterable<CardView> cards = combat.getPlannedBlockers(attackingCard);
                if (cards == null) continue;
                for (final CardView blockingCard : cards) {
                    if (!attackingCard.equals(c) && !blockingCard.equals(c)) { continue; }
                    addArc(endpoints.get(attackingCard.getId()), endpoints.get(blockingCard.getId()), ArcConnection.FoesBlocking);
                    cardsVisualized.add(blockingCard);
                    cardsVisualized.add(attackingCard);
                }
            }
        }
    }

    // Repaints where the arrows were last painted and where the assembled ones are,
    // instead of the whole frame
    private void repaintArcs() {
        final Rectangle dirty = union(paintedBounds, getArcBounds());
        if (dirty != null) {
            pnl.repaint(dirty);
        }
    }

    private boolean arcsChangedSincePaint() {
        return !arcsFoeAtk.equals(paintedFoeAtk) || !arcsFoeDef.equals(paintedFoeDef) || !arcsFriend.equals(paintedFriend);
    }

    private void rememberPaintedArcs() {
        paintedFoeAtk.clear();
        paintedFoeAtk.addAll(arcsFoeAtk);
        paintedFoeDef.clear();
        paintedFoeDef.addAll(arcsFoeDef);
        paintedFriend.clear();
        paintedFriend.addAll(arcsFriend);
        paintedBounds = getArcBounds();
    }

    private Rectangle getArcBounds() {
        Rectangle bounds = null;
        for (final List<Arc> arcs : List.of(arcsFriend, arcsFoeAtk, arcsFoeDef)) {
            for (final Arc arc : arcs) {
                bounds = union(bounds, pnl.getArrowBounds(arc));
            }
        }
        return bounds;
    }

    private static Rectangle union(final Rectangle a, final Rectangle b) {
        if (a == null) {
            return b;
        }
        if (b == null) {
            return a;
        }
        return a.union(b);
    }

    // Arrows that weren't on screen at the last paint start growing from their source
    private void noteNewArcs() {
        final Set<Arc> now = new HashSet<>();
        now.addAll(arcsFriend);
        now.addAll(arcsFoeAtk);
        now.addAll(arcsFoeDef);
        growing.keySet().retainAll(now);
        if (!MotionStage.isEnabled()) {
            return;
        }
        final Set<Arc> before = new HashSet<>();
        before.addAll(paintedFriend);
        before.addAll(paintedFoeAtk);
        before.addAll(paintedFoeDef);
        final long start = System.nanoTime();
        boolean added = false;
        for (final Arc arc : now) {
            fadingKinds.remove(arc);
            fadingSince.remove(arc);
            if (!before.contains(arc) && !growing.containsKey(arc)) {
                growing.put(arc, start);
                added = true;
            }
        }
        added |= noteGone(paintedFriend, now, ArcKind.FRIEND, start);
        added |= noteGone(paintedFoeAtk, now, ArcKind.FOE_ATK, start);
        added |= noteGone(paintedFoeDef, now, ArcKind.FOE_DEF, start);
        if (added && growTicker == null) {
            growTicker = new Animation(GROW_MILLIS, Easing.LINEAR) {
                @Override
                protected void update(final float p) {
                    Rectangle dirty = null;
                    for (final Arc arc : growing.keySet()) {
                        dirty = union(dirty, pnl.getArrowBounds(arc));
                    }
                    for (final Arc arc : fadingKinds.keySet()) {
                        dirty = union(dirty, pnl.getArrowBounds(arc));
                    }
                    if (dirty != null) {
                        pnl.repaint(dirty);
                    }
                }

                @Override
                protected void onEnd() {
                    growTicker = null;
                    Rectangle dirty = null;
                    for (final Arc arc : fadingKinds.keySet()) {
                        dirty = union(dirty, pnl.getArrowBounds(arc));
                    }
                    growing.clear();
                    fadingKinds.clear();
                    fadingSince.clear();
                    if (dirty != null) {
                        pnl.repaint(dirty);
                    }
                    repaintArcs();
                }
            };
            growTicker.run();
        }
    }

    // Arrows painted last time and gone now start fading out where they were
    private boolean noteGone(final List<Arc> painted, final Set<Arc> now, final ArcKind kind, final long start) {
        boolean added = false;
        for (final Arc arc : painted) {
            if (!now.contains(arc) && !fadingKinds.containsKey(arc)) {
                fadingKinds.put(arc, kind);
                fadingSince.put(arc, start);
                added = true;
            }
        }
        return added;
    }

    // How much of a fading arrow is left, from 1 down to 0
    private float fadeLeft(final Arc arc) {
        final Long start = fadingSince.get(arc);
        if (start == null) {
            return 0f;
        }
        final float t = (System.nanoTime() - start) / 1_000_000f / Math.max(1, Animation.scaled(FADE_MILLIS));
        return Math.max(0f, 1f - t);
    }

    // How far an arrow has grown toward its target, eased, from 0 to 1
    private float growth(final Arc arc) {
        final Long start = growing.get(arc);
        if (start == null) {
            return 1f;
        }
        final float t = (System.nanoTime() - start) / 1_000_000f / Math.max(1, Animation.scaled(GROW_MILLIS));
        return t >= 1f ? 1f : Easing.EASE_OUT.apply(Math.max(0.05f, t));
    }

    private class OverlayPanel extends SkinnedPanel {
        private final boolean useThrottling = FModel.getPreferences().getPrefBoolean(FPref.UI_TIMED_TARGETING_OVERLAY_UPDATES);

        // Arrow drawing code by the XMage team, used with permission.
        private Area getArrow(float length, float bendPercent) {
            float p1x = 0, p1y = 0;
            float p2x = length, p2y = 0;
            float cx = length / 2, cy = length / 8f * bendPercent;

            int bodyWidth = 15;
            float headSize = 20;

            float adjSize, ex, ey, abs_e;
            adjSize = (float) (bodyWidth / 2 / Math.sqrt(2));
            ex = p2x - cx;
            ey = p2y - cy;
            abs_e = (float) Math.sqrt(ex * ex + ey * ey);
            ex /= abs_e;
            ey /= abs_e;
            GeneralPath bodyPath = new GeneralPath();
            bodyPath.moveTo(p2x + (ey - ex) * adjSize, p2y - (ex + ey) * adjSize);
            bodyPath.quadTo(cx, cy, p1x, p1y - bodyWidth / 2);
            bodyPath.lineTo(p1x, p1y + bodyWidth / 2);
            bodyPath.quadTo(cx, cy, p2x - (ey + ex) * adjSize, p2y + (ex - ey) * adjSize);
            bodyPath.closePath();

            adjSize = (float) (headSize / Math.sqrt(2));
            ex = p2x - cx;
            ey = p2y - cy;
            abs_e = (float) Math.sqrt(ex * ex + ey * ey);
            ex /= abs_e;
            ey /= abs_e;
            GeneralPath headPath = new GeneralPath();
            headPath.moveTo(p2x - (ey + ex) * adjSize, p2y + (ex - ey) * adjSize);
            headPath.lineTo(p2x + headSize / 2, p2y);
            headPath.lineTo(p2x + (ey - ex) * adjSize, p2y - (ex + ey) * adjSize);
            headPath.closePath();

            Area area = new Area(headPath);
            area.add(new Area(bodyPath));
            return area;
        }

        // The arrow in overlay coordinates, or null when it has no length
        private Shape getArrowShape(int startX, int startY, int endX, int endY) {
            float ex = endX - startX;
            float ey = endY - startY;
            if (ex == 0 && ey == 0) { return null; }

            float length = (float) Math.sqrt(ex * ex + ey * ey);
            float bendPercent = (float) Math.asin(ey / length);

            if (endX > startX) {
                bendPercent = -bendPercent;
            }

            AffineTransform af = AffineTransform.getTranslateInstance(startX, startY);
            af.rotate(Math.atan2(ey, ex));
            return af.createTransformedShape(getArrow(length, bendPercent));
        }

        private Rectangle getArrowBounds(Arc arc) {
            Shape arrow = getArrowShape(arc.x1, arc.y1, arc.x2, arc.y2);
            if (arrow == null) { return null; }
            Rectangle bounds = arrow.getBounds();
            // Room for the outline and antialiasing
            bounds.grow(2, 2);
            return bounds;
        }

        private void drawArrow(Graphics2D g2d, int startX, int startY, int endX, int endY, Color color) {
            Shape arrow = getArrowShape(startX, startY, endX, endY);
            if (arrow == null) { return; }

            g2d.setColor(color);
            g2d.fill(arrow);
            g2d.setColor(Color.BLACK);
            g2d.draw(arrow);
        }

        private void drawArcs(Graphics2D g2d, Color color, List<Arc> arcs) {
            for (Arc arc : arcs) {
                final float p = growth(arc);
                drawArrow(g2d, arc.x1, arc.y1, Math.round(arc.x1 + (arc.x2 - arc.x1) * p),
                        Math.round(arc.y1 + (arc.y2 - arc.y1) * p), color);
            }
        }

        /**
         * For some reason, the alpha channel background doesn't work properly on
         * Windows 7, so the paintComponent override is required for a
         * semi-transparent overlay.
         * 
         * @param g
         *            &emsp; Graphics object
         */
        @Override
        public void paintComponent(final Graphics g) {
            // No need for this except in match view
            if (Singletons.getControl().getCurrentScreen() != matchUI.getScreen()) {
                return;
            }

            super.paintComponent(g);

            final ArcState overlaystate = matchUI.getCDock().getArcState();

            // Arcs are off
            if (overlaystate == ArcState.OFF) {
                // Clear the arrows so any still on screen get repainted away
                arcsFoeAtk.clear();
                arcsFoeDef.clear();
                arcsFriend.clear();
                repaintChangedArcs(g);
                return;
            }

            // Arc drawing
            final GameView gameView = matchUI.getGameView();
            if (gameView != null) {
                if (useThrottling) {
                    assembleArcs(gameView.getCombat(), false);
                    assembleStackArrows();
                } else {
                    assembleArcs(gameView.getCombat());
                }
            }

            repaintChangedArcs(g);

            if (arcsFoeAtk.isEmpty() && arcsFoeDef.isEmpty() && arcsFriend.isEmpty() && fadingKinds.isEmpty()) {
                return;
            }

            Graphics2D g2d = (Graphics2D) g;
            g2d.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);

            // Get arrow colors from the theme or use default colors if the theme does not have them defined
            Color colorOther = FSkin.getColor(FSkin.Colors.CLR_NORMAL_TARGETING_ARROW).getColor();
            if (colorOther.getAlpha() == 0) {
                colorOther = FSkin.getColor(FSkin.Colors.CLR_ACTIVE).alphaColor(153).getColor();
            }
            Color colorCombat = FSkin.getColor(FSkin.Colors.CLR_COMBAT_TARGETING_ARROW).getColor();
            if (colorCombat.getAlpha() == 0) {
                colorCombat = new Color(255, 0, 0, 153); 
            }
            Color colorCombatAtk = FSkin.getColor(FSkin.Colors.CLR_PWATTK_TARGETING_ARROW).getColor();
            if (colorCombatAtk.getAlpha() == 0) {
                colorCombatAtk = new Color(255,138,1,153);
            }

            drawArcs(g2d, colorOther, arcsFriend);
            drawArcs(g2d, colorCombatAtk, arcsFoeAtk);
            drawArcs(g2d, colorCombat, arcsFoeDef);

            for (final Map.Entry<Arc, ArcKind> gone : fadingKinds.entrySet()) {
                final float left = fadeLeft(gone.getKey());
                if (left <= 0f) {
                    continue;
                }
                final Color base = gone.getValue() == ArcKind.FRIEND ? colorOther
                        : gone.getValue() == ArcKind.FOE_ATK ? colorCombatAtk : colorCombat;
                final Graphics2D faded = (Graphics2D) g2d.create();
                faded.setComposite(AlphaComposite.SrcOver.derive(left));
                final Arc arc = gone.getKey();
                drawArrow(faded, arc.x1, arc.y1, arc.x2, arc.y2, base);
                faded.dispose();
            }
        }

        // Arrows are assembled while painting, so arrows that moved or went away outside
        // this paint's clip need one more repaint of their area. That paint assembles the
        // same arrows and stops there, where repainting the whole frame started another round.
        private void repaintChangedArcs(final Graphics g) {
            if (!arcsChangedSincePaint()) {
                return;
            }
            noteNewArcs();
            final Rectangle oldBounds = paintedBounds;
            rememberPaintedArcs();
            final Rectangle dirty = union(oldBounds, paintedBounds);
            final Rectangle clip = g.getClipBounds();
            if (dirty != null && (clip == null || !clip.contains(dirty))) {
                repaint(dirty);
            }
        }
    }

    // A class for listening to CardPanelContainer events, so that we can redraw arcs in response
    class ArcAssembler implements CardPanelContainer.LayoutEventListener, CardPanelMouseListener {
        // An "initialized"-type variable is needed since we can't initialize on construction
        // (because CardPanelContainers aren't ready at that point)
	    private boolean isListening = false;
        private boolean isDragged = false;
	    public boolean isListening() { return isListening; }
	    public void setListening(boolean listening) { isListening = listening; }

        private void assembleAndRepaint() {
            if (isDragged) { return; }

            final GameView gameView = matchUI.getGameView();
            if (gameView != null) {
                assembleArcs(gameView.getCombat(), true); // Force update despite timer
                repaintArcs();
            }
        }
        @Override
        public void doingLayout() {
            assembleAndRepaint();
        }
        @Override
        public void mouseOver(CardPanel panel, MouseEvent evt) {
            assembleAndRepaint();
        }
        @Override
        public void mouseOut(CardPanel panel, MouseEvent evt) {
            assembleAndRepaint();
        }

        // Do not aggressively assemble/repaint when dragging around card panels
        @Override
        public void mouseDragStart(CardPanel dragPanel, MouseEvent evt) { isDragged = true; }
        @Override
        public void mouseDragEnd(CardPanel dragPanel, MouseEvent evt) { isDragged = false; }

        // We don't need the other mouse events the interface provides; stub them out
        @Override
        public void mouseLeftClicked(CardPanel panel, MouseEvent evt) {}
        @Override
        public void mouseRightClicked(CardPanel panel, MouseEvent evt) {}
        @Override
        public void mouseDragged(CardPanel dragPanel, int dragOffsetX, int dragOffsetY, MouseEvent evt) {}
    }
}
