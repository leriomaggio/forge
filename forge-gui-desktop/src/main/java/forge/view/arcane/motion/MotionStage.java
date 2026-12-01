package forge.view.arcane.motion;

import java.awt.Color;
import java.awt.Component;
import java.awt.Container;
import java.awt.EventQueue;
import java.awt.Graphics2D;
import java.awt.Point;
import java.awt.Rectangle;
import java.awt.geom.Point2D;
import java.awt.geom.Rectangle2D;
import java.awt.image.BufferedImage;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.WeakHashMap;

import javax.swing.SwingUtilities;
import javax.swing.Timer;

import forge.ImageCache;
import forge.ImageKeys;
import forge.game.GameEntityView;
import forge.game.GameView;
import forge.game.card.CardView;
import forge.game.card.CardView.CardStateView;
import forge.game.player.PlayerView;
import forge.game.spellability.StackItemView;
import forge.game.zone.ZoneType;
import forge.gui.FThreads;
import forge.screens.match.CMatchUI;
import forge.screens.match.views.VField;
import forge.screens.match.views.VHand;
import forge.toolbox.FSkin;
import forge.view.arcane.CardPanel;
import forge.view.arcane.util.Animation;
import forge.view.arcane.util.Easing;

/**
 * Decides how cards move between places in one match and starts that motion
 * on the {@link MotionLayer}. The board's real state is always final: motion
 * only hides a card's panel while the layer draws it arriving.
 */
public final class MotionStage {
    // More arrivals than this at once (a new game, an undo, a resync) appear without motion
    private static final int MAX_ARRIVALS = 6;
    // A board wipe still animates; anything larger is a new game, an undo or a resync
    private static final int MAX_DEPARTURES = 12;
    private static final long DYING_MILLIS = 260;
    private static final long VANISH_MILLIS = 220;
    private static final long DRIFT_MILLIS = 240;
    private static final long SHAKE_MILLIS = 400;
    private static final double SHAKE_PX = 2.5;
    private final java.util.Set<Component> shaking = new java.util.HashSet<>();
    private static final double DRIFT_PX = 24;
    private static final int MAX_DRAWS = 10;
    private static final long DRAW_STAGGER_MILLIS = 40;
    private static final double DRAW_START_SCALE = 0.15;
    private static final long PULSE_MILLIS = 600;
    private static final long REFLOW_MILLIS = 220;
    // Above this many moving cards the layout just jumps, as painting the snapshots would cost too much
    private static final int MAX_REFLOW = 40;
    private static final long NUMBER_MILLIS = 1100;
    private static final long IMPACT_MILLIS = 320;
    private static final long CHIP_MILLIS = 800;
    private static final double NUMBER_RISE = 24;
    private static final ZoneType[] DESTINATIONS = {
            ZoneType.Graveyard, ZoneType.Exile, ZoneType.Hand, ZoneType.Library, ZoneType.Battlefield };
    private static final long SETTLE_MILLIS = 180;
    private static final long REVEAL_MILLIS = 220;
    private static final long TOKEN_MILLIS = 360;
    private static final double SETTLE_SCALE = 0.975;

    private final CMatchUI matchUI;
    // Ghosts captured in this update and not started yet, so a hand can claim the one coming to it
    private final Map<Integer, Ghost> pendingGhosts = new HashMap<>();
    // M17: where the last strike on a card came from, so it recoils away from it
    private final Map<Integer, Point2D> hitFrom = new HashMap<>();
    /** Cards lunging in combat, so a card that dies is put back before it leaves. */
    private final Map<CardPanel, Animation> strikes = new IdentityHashMap<>();
    // Damage, counters, power and toughness each panel last showed, so a change can be played
    private final Map<CardPanel, int[]> shownStats = new WeakHashMap<>();
    // The phase label each player's field last showed as current
    private final Map<PlayerView, Component> shownPhase = new HashMap<>();
    private static final long PHASE_SLIDE_MILLIS = 200;
    private static final long CROSSFADE_MILLIS = 140;
    private static final long WINDBACK_MILLIS = 90;
    private static final long LUNGE_MILLIS = 100;
    private static final long RETURN_MILLIS = 280;
    private static final long STRIKE_STAGGER_MILLIS = 60;
    private static final long RECOIL_OUT_MILLIS = 70;
    private static final long RECOIL_SETTLE_MILLIS = 400;
    private static final double RECOIL_PX = 6;
    private static final double RECOIL_DEGREES = 1;
    private static final double MINI_WIDTH = 24;
    private static final double MINI_HEIGHT = 34;
    private static final double WINDBACK_PX = 5;
    private static final double LUNGE_AT_CARD_PX = 18;
    private static final double LUNGE_AT_PLAYER_PX = 26;
    private static final long BEAT_MILLIS = 260;
    private static final long MAX_LAG_MILLIS = 1500;

    /** M33: what a paced batch plays, one beat each, in this order. */
    private enum Beat { ARRIVE, STACK, COMBAT, LEAVE, DRAW }
    // False while the game runs without waiting on the player, which is when batches are paced
    private boolean playerActing = true;
    private final Map<Beat, List<Runnable>> batch = new EnumMap<>(Beat.class);
    private boolean batchQueued;
    private long nextBeatNanos;
    // When the first lunge of the latest strike lands, so damage shows on the hit
    private long hitAtNanos;
    // Beats waiting for their time, started at once when the player can act
    private final Map<Timer, Runnable> waitingBeats = new LinkedHashMap<>();
    // A card that left the hand this long ago can still be met by its stack entry
    private static final long HAND_ORIGIN_NANOS = 2_000_000_000L;
    private final Map<Integer, Origin> handOrigins = new HashMap<>();
    // Stack entries captured before the stack view rebuilt, by item ID, and the entries shown now
    private final Map<Integer, Ghost> stackBefore = new HashMap<>();
    private List<StackEntry> stackNow = new ArrayList<>();

    public MotionStage(final CMatchUI matchUI) {
        this.matchUI = matchUI;
    }

    /** Motion follows the motion speed setting, and is off for screen readers. */
    public static boolean isEnabled() {
        return Animation.isEnabled();
    }

    /**
     * Reveals panels just added to a battlefield. A card that is still shown in
     * its owner's hand glides from there; a token grows in place; any other card
     * fades in. Call on the EDT after layout and before the hand is updated, so
     * the hand panel can still be found.
     */
    public void arrive(final List<CardPanel> panels) {
        if (panels.isEmpty()) {
            return;
        }
        if (!isEnabled() || !matchUI.isCurrentScreen() || panels.size() > MAX_ARRIVALS) {
            for (final CardPanel panel : panels) {
                Animation.moveCard(panel);
            }
            return;
        }
        // Where each card came from must be read now: the hand is updated right after this
        final List<Origin> origins = new ArrayList<>(panels.size());
        for (final CardPanel panel : panels) {
            final Origin fromHand = findHandOrigin(panel);
            origins.add(fromHand != null ? fromHand : findStackOrigin(panel));
        }
        // Like the plain reveal, start once the layout and scrolling of this update are done
        EventQueue.invokeLater(() -> beat(Beat.ARRIVE, () -> {
            for (int i = 0; i < panels.size(); i++) {
                startArrival(panels.get(i), origins.get(i));
            }
        }));
    }

    private Origin findHandOrigin(final CardPanel panel) {
        final CardView card = panel.getCard();
        if (card == null || card.getOwner() == null) {
            return null;
        }
        final VHand hand = matchUI.getHandFor(card.getOwner());
        if (hand == null) {
            return null;
        }
        final CardPanel from = hand.getHandArea().getCardPanel(card.getId());
        if (from == null || !from.isShowing() || !from.isDisplayEnabled()) {
            return null;
        }
        final BufferedImage image = from.getDisplayedImage();
        return image == null ? null : new Origin(cardRect(from), image);
    }

    // M7: a resolving permanent spell starts from its stack entry, which the stack view still shows
    private Origin findStackOrigin(final CardPanel panel) {
        final CardView card = panel.getCard();
        if (card == null) {
            return null;
        }
        for (final StackEntry entry : stackNow) {
            if (entry.cardId == card.getId() && entry.component.isShowing()) {
                return new Origin(thumbnailRect(entry), null);
            }
        }
        return null;
    }

    /** Remembers where cards leaving a hand were shown. Call on the EDT before the hand removes them. */
    public void leaveHand(final List<CardPanel> panels) {
        if (panels.isEmpty() || !isEnabled() || !matchUI.isCurrentScreen()) {
            return;
        }
        for (final CardPanel panel : panels) {
            final BufferedImage image = panel.getDisplayedImage();
            if (panel.getCard() != null && panel.isShowing() && panel.isDisplayEnabled()
                    && !panel.isPresentationHidden() && image != null) {
                handOrigins.put(panel.getCard().getId(), new Origin(cardRect(panel), image));
            }
        }
    }

    /** Captures the stack entries as shown, before the stack view rebuilds them. */
    public void stackChanging(final List<StackEntry> before) {
        stackBefore.clear();
        if (!isEnabled() || !matchUI.isCurrentScreen()) {
            return;
        }
        for (final StackEntry entry : before) {
            if (!entry.component.isShowing()) {
                continue;
            }
            final BufferedImage thumb = snapshot(entry.component, entry.thumbnail);
            if (thumb != null) {
                final Sprite sprite = new Sprite(thumb);
                sprite.setCardRect(thumbnailRect(entry), 1);
                stackBefore.put(entry.itemId, new Ghost(entry.cardId, sprite));
            }
        }
    }

    /**
     * Plays what changed on the stack once the rebuilt view is laid out: M6 for
     * a spell cast from a hand, M21 for a trigger, and the departure of items
     * that left. A permanent spell's arrival is played by the battlefield.
     */
    public void stackChanged(final List<StackEntry> after) {
        stackNow = after;
        if (stackBefore.isEmpty() && after.isEmpty()) {
            return;
        }
        final Map<Integer, Ghost> before = new HashMap<>(stackBefore);
        stackBefore.clear();
        if (!isEnabled() || !matchUI.isCurrentScreen()) {
            return;
        }
        EventQueue.invokeLater(() -> beat(Beat.STACK, () -> {
            final Set<Integer> afterIds = new HashSet<>();
            for (final StackEntry entry : after) {
                afterIds.add(entry.itemId);
                if (!before.containsKey(entry.itemId) && entry.component.isShowing()) {
                    stackArrival(entry);
                }
            }
            for (final Map.Entry<Integer, Ghost> left : before.entrySet()) {
                if (!afterIds.contains(left.getKey())) {
                    MotionLayer.get().add(left.getValue().sprite);
                    stackDeparture(left.getValue());
                }
            }
            final long now = System.nanoTime();
            handOrigins.values().removeIf(o -> now - o.at > HAND_ORIGIN_NANOS);
        }));
    }

    private void stackArrival(final StackEntry entry) {
        final Rectangle2D thumb = thumbnailRect(entry);
        final Origin fromHand = handOrigins.remove(entry.cardId);
        if (fromHand != null && System.nanoTime() - fromHand.at <= HAND_ORIGIN_NANOS) {
            // M6: the spell glides from the hand slot it left into its stack entry
            final Sprite sprite = new Sprite(fromHand.image);
            sprite.setCardRect(fromHand.rect, 1);
            MotionLayer.get().add(sprite);
            new Animation(travelMillis(fromHand.rect, thumb), Easing.EASE_OUT) {
                @Override
                protected void update(final float p) {
                    sprite.width = lerp(fromHand.rect.getWidth(), thumb.getWidth(), p);
                    sprite.height = lerp(fromHand.rect.getHeight(), thumb.getHeight(), p);
                    sprite.x = lerp(fromHand.rect.getCenterX(), thumb.getCenterX(), p) - sprite.width / 2;
                    sprite.y = lerp(fromHand.rect.getCenterY(), thumb.getCenterY(), p) - sprite.height / 2;
                    MotionLayer.get().changed(sprite);
                }

                @Override
                protected void onEnd() {
                    MotionLayer.get().remove(sprite);
                }
            }.run();
            return;
        }
        if (!entry.trigger && fromOpponentHandToStack(entry, thumb)) {
            return;
        }
        if (entry.trigger) {
            // M21: the card whose ability triggered rings where it is
            final CardPanel source = findBattlefieldPanel(entry.cardId);
            if (source != null) {
                ring(cardRect(source), accentColor(), PULSE_MILLIS);
            }
        }
        ring(thumb, accentColor(), PULSE_MILLIS);
    }

    /**
     * M6: an opponent cast a spell. A face-down mini card flies from their hand
     * count into the stack entry, which then rings. Abilities and the local
     * player's spells are played elsewhere. Returns false when there is
     * nothing to fly from.
     */
    private boolean fromOpponentHandToStack(final StackEntry entry, final Rectangle2D thumb) {
        final GameView game = matchUI.getGameView();
        if (game == null) {
            return false;
        }
        StackItemView item = null;
        final Iterable<StackItemView> stack = matchUI.isNetGame()
                ? game.getStack().threadSafeIterable() : game.getStack();
        for (final StackItemView candidate : stack) {
            if (candidate.getId() == entry.itemId) {
                item = candidate;
                break;
            }
        }
        if (item == null || item.isAbility() || item.getActivatingPlayer() == null
                || matchUI.isLocalPlayer(item.getActivatingPlayer())) {
            return false;
        }
        final Rectangle2D hand = zoneLabelRect(item.getActivatingPlayer(), ZoneType.Hand);
        final BufferedImage back = cardBack();
        if (hand == null || back == null) {
            return false;
        }
        final Rectangle2D from = miniRect(hand);
        miniFlight(back, from, thumb, 0, travelMillis(from, thumb), null);
        return true;
    }

    private void stackDeparture(final Ghost ghost) {
        final GameView game = matchUI.getGameView();
        if (game != null) {
            for (final PlayerView player : game.getPlayers()) {
                for (final ZoneType zone : DESTINATIONS) {
                    if (contains(player, zone, ghost.cardId)) {
                        final Rectangle2D anchor = zone == ZoneType.Graveyard ? zoneLabelRect(player, zone) : null;
                        if (anchor != null) {
                            // A resolved spell goes to its graveyard without the dying effect
                            flyInto(ghost, anchor, Easing.EASE_OUT);
                        } else {
                            leaveFor(ghost, player, zone);
                        }
                        return;
                    }
                }
            }
        }
        vanish(ghost); // an ability, which leaves nothing behind
    }

    private CardPanel findBattlefieldPanel(final int cardId) {
        for (final VField field : matchUI.getFieldViews()) {
            final CardPanel panel = field.getTabletop().getCardPanel(cardId);
            if (panel != null && panel.isShowing() && panel.isDisplayEnabled()) {
                return panel;
            }
        }
        return null;
    }

    private static Rectangle2D thumbnailRect(final StackEntry entry) {
        return SwingUtilities.convertRectangle(entry.component, entry.thumbnail, MotionLayer.get());
    }

    // Part of a component as it paints now
    private static BufferedImage snapshot(final Component component, final Rectangle part) {
        if (component.getWidth() <= 0 || component.getHeight() <= 0 || part.isEmpty()) {
            return null;
        }
        final BufferedImage image = new BufferedImage(part.width, part.height, BufferedImage.TYPE_INT_ARGB);
        final Graphics2D g = image.createGraphics();
        try {
            g.translate(-part.x, -part.y);
            component.paint(g);
        } finally {
            g.dispose();
        }
        return image;
    }

    private void startArrival(final CardPanel panel, final Origin origin) {
        reveal(panel);
        if (panel.getCard() == null || !panel.isShowing() || panel.getVisibleRect().isEmpty()) {
            return; // gone already, or scrolled out of sight
        }
        final BufferedImage image = origin != null && origin.image != null ? origin.image : panel.getDisplayedImage();
        if (image == null) {
            return;
        }
        final Sprite sprite = new Sprite(image);
        panel.setPresentationHidden(true);
        MotionLayer.get().add(sprite);
        if (origin != null) {
            glide(sprite, panel, origin.rect);
        } else if (panel.getCard().isToken()) {
            grow(sprite, panel);
        } else {
            fadeIn(sprite, panel);
        }
    }

    /**
     * M8: an opponent drew. Face-down mini cards fly from their library count
     * to their hand count, one after another. The local player's draws are
     * played by the hand itself.
     */
    public void opponentDrew(final PlayerView player, final int count) {
        if (count <= 0 || count > MAX_DRAWS || !isEnabled() || !matchUI.isCurrentScreen()) {
            return;
        }
        final Rectangle2D library = zoneLabelRect(player, ZoneType.Library);
        final Rectangle2D hand = zoneLabelRect(player, ZoneType.Hand);
        final BufferedImage back = cardBack();
        if (library == null || hand == null || back == null) {
            return;
        }
        final Rectangle2D from = miniRect(library);
        final Rectangle2D to = miniRect(hand);
        final long travel = travelMillis(from, to);
        beat(Beat.DRAW, () -> {
            for (int i = 0; i < count; i++) {
                miniFlight(back, from, to, i * DRAW_STAGGER_MILLIS, travel, null);
            }
        });
    }

    // A face-down card flying between two rectangles, growing or shrinking to fit the second
    private void miniFlight(final BufferedImage back, final Rectangle2D from, final Rectangle2D to,
            final long delay, final long travel, final Runnable after) {
        final Sprite mini = new Sprite(back);
        mini.setCardRect(from, 1);
        mini.alpha = 0;
        MotionLayer.get().add(mini);
        final long total = delay + travel;
        new Animation(total, Easing.LINEAR) {
            @Override
            protected void update(final float t) {
                final double elapsed = t * total - delay;
                if (elapsed < 0) {
                    return;
                }
                final double p = Easing.EASE_OUT.apply((float) Math.min(1, elapsed / travel));
                mini.setCardRect(new Rectangle2D.Double(
                        lerp(from.getX(), to.getX(), p), lerp(from.getY(), to.getY(), p),
                        lerp(from.getWidth(), to.getWidth(), p), lerp(from.getHeight(), to.getHeight(), p)), 1);
                mini.alpha = 1;
                MotionLayer.get().changed(mini);
            }

            @Override
            protected void onEnd() {
                MotionLayer.get().remove(mini);
                if (after != null) {
                    after.run();
                }
            }
        }.run();
    }

    // A small card centred on a zone count label
    private static Rectangle2D miniRect(final Rectangle2D label) {
        return new Rectangle2D.Double(label.getCenterX() - MINI_WIDTH / 2.0, label.getCenterY() - MINI_HEIGHT / 2.0,
                MINI_WIDTH, MINI_HEIGHT);
    }

    private static BufferedImage cardBack() {
        return ImageCache.getOriginalImage(ImageKeys.getTokenKey(ImageKeys.HIDDEN_CARD), true, null);
    }

    // M4: from the hand slot to the battlefield slot, landing a little small for the settle
    private void glide(final Sprite sprite, final CardPanel panel, final Rectangle2D from) {
        final Rectangle2D firstTarget = cardRect(panel);
        final double distance = Math.hypot(firstTarget.getCenterX() - from.getCenterX(),
                firstTarget.getCenterY() - from.getCenterY());
        final long duration = Math.round(Math.max(180, Math.min(480, 160 + 0.12 * distance)));
        new Animation(duration, Easing.EASE_OUT) {
            @Override
            protected void update(final float p) {
                // The slot is read each frame, so a reflow during the flight is followed
                final Rectangle2D to = targetRect(panel, firstTarget);
                final double w = lerp(from.getWidth(), to.getWidth() * SETTLE_SCALE, p);
                final double h = lerp(from.getHeight(), to.getHeight() * SETTLE_SCALE, p);
                sprite.width = w;
                sprite.height = h;
                sprite.x = lerp(from.getCenterX(), to.getCenterX(), p) - w / 2;
                sprite.y = lerp(from.getCenterY(), to.getCenterY(), p) - h / 2;
                sprite.angle = panel.getTappedAngle() * p;
                MotionLayer.get().changed(sprite);
            }

            @Override
            protected void onEnd() {
                settle(sprite, panel);
            }
        }.run();
    }

    // M9: the last small grow before the real card shows
    private void settle(final Sprite sprite, final CardPanel panel) {
        final Rectangle2D firstTarget = targetRect(panel,
                new Rectangle2D.Double(sprite.x, sprite.y, sprite.width, sprite.height));
        new Animation(SETTLE_MILLIS, Easing.EASE_OUT) {
            @Override
            protected void update(final float p) {
                sprite.setCardRect(targetRect(panel, firstTarget), lerp(SETTLE_SCALE, 1, p));
                sprite.angle = panel.getTappedAngle();
                MotionLayer.get().changed(sprite);
            }

            @Override
            protected void onEnd() {
                land(sprite, panel);
            }
        }.run();
    }

    // M13: a token grows from small with a slight overshoot, then settles
    private void grow(final Sprite sprite, final CardPanel panel) {
        final Rectangle2D firstTarget = cardRect(panel);
        new Animation(TOKEN_MILLIS, Easing.SPRING) {
            @Override
            protected void update(final float p) {
                sprite.setCardRect(targetRect(panel, firstTarget), lerp(0.2, SETTLE_SCALE, p));
                sprite.angle = panel.getTappedAngle();
                sprite.alpha = Math.min(1, p * 3);
                MotionLayer.get().changed(sprite);
            }

            @Override
            protected void onEnd() {
                sprite.alpha = 1;
                settle(sprite, panel);
            }
        }.run();
    }

    // M5: a card with no visible origin, such as an opponent's, fades in at its slot from slightly small
    private void fadeIn(final Sprite sprite, final CardPanel panel) {
        final Rectangle2D firstTarget = cardRect(panel);
        new Animation(REVEAL_MILLIS, Easing.EASE_OUT) {
            @Override
            protected void update(final float p) {
                sprite.setCardRect(targetRect(panel, firstTarget), lerp(0.96, 1, p));
                sprite.angle = panel.getTappedAngle();
                sprite.alpha = p;
                MotionLayer.get().changed(sprite);
            }

            @Override
            protected void onEnd() {
                land(sprite, panel);
            }
        }.run();
    }

    /**
     * Plays cards leaving a battlefield. Call on the EDT before the panels are
     * removed. Each card leaves a ghost where it was, which then plays the
     * effect of the zone its ID is found in once the update is done.
     */
    public void depart(final List<CardPanel> panels) {
        if (panels.isEmpty() || !isEnabled() || !matchUI.isCurrentScreen() || panels.size() > MAX_DEPARTURES) {
            return;
        }
        final List<Ghost> ghosts = new ArrayList<>();
        for (final CardPanel panel : panels) {
            final Animation strike = strikes.get(panel);
            if (strike != null) {
                strike.finish();
            }
            final Ghost ghost = captureGhost(panel);
            if (ghost != null) {
                ghosts.add(ghost);
                pendingGhosts.put(ghost.cardId, ghost);
                // Shown at once, so the card doesn't blink out before its effect starts
                MotionLayer.get().add(ghost.sprite);
            }
        }
        if (!ghosts.isEmpty()) {
            EventQueue.invokeLater(() -> beat(Beat.LEAVE, () -> {
                for (final Ghost ghost : ghosts) {
                    startDeparture(ghost);
                }
            }));
        }
    }

    private static Ghost captureGhost(final CardPanel panel) {
        final CardView card = panel.getCard();
        if (card == null || !panel.isShowing() || !panel.isDisplayEnabled() || panel.isPresentationHidden()
                || panel.getVisibleRect().isEmpty()) {
            return null;
        }
        final BufferedImage image = panel.getDisplayedImage();
        if (image == null) {
            return null;
        }
        final Sprite sprite = new Sprite(image);
        sprite.setCardRect(cardRect(panel), 1);
        sprite.angle = panel.getTappedAngle();
        return new Ghost(card.getId(), sprite);
    }

    private void startDeparture(final Ghost ghost) {
        pendingGhosts.remove(ghost.cardId);
        final GameView game = matchUI.getGameView();
        if (game != null) {
            for (final PlayerView player : game.getPlayers()) {
                for (final ZoneType zone : DESTINATIONS) {
                    if (contains(player, zone, ghost.cardId)) {
                        leaveFor(ghost, player, zone);
                        return;
                    }
                }
            }
        }
        vanish(ghost); // M14: gone from the game, such as a token
    }

    /**
     * Reveals panels just added to a player's hand. A card that just left a
     * battlefield is met by its ghost; any other card is drawn from the library
     * count, one after another. Call on the EDT after the hand's layout.
     */
    public void arriveInHand(final PlayerView player, final List<CardPanel> panels) {
        if (panels.isEmpty()) {
            return;
        }
        final Rectangle2D library = isEnabled() && matchUI.isCurrentScreen() && panels.size() <= MAX_DRAWS
                ? zoneLabelRect(player, ZoneType.Library) : null;
        final List<CardPanel> drawn = new ArrayList<>();
        for (final CardPanel panel : panels) {
            final Ghost ghost = panel.getCard() == null ? null : pendingGhosts.get(panel.getCard().getId());
            if (ghost != null) {
                ghost.handTarget = panel;
                reveal(panel);
                panel.setPresentationHidden(true);
            } else if (library == null) {
                Animation.moveCard(panel);
            } else {
                drawn.add(panel);
            }
        }
        if (!drawn.isEmpty()) {
            EventQueue.invokeLater(() -> beat(Beat.DRAW, () -> {
                for (int i = 0; i < drawn.size(); i++) {
                    startDraw(drawn.get(i), library, i * DRAW_STAGGER_MILLIS);
                }
            }));
        }
    }

    // M8: the card grows out of the library count into its hand slot
    private void startDraw(final CardPanel panel, final Rectangle2D library, final long delay) {
        reveal(panel);
        final BufferedImage image = panel.getDisplayedImage();
        if (panel.getCard() == null || !panel.isShowing() || image == null) {
            return;
        }
        final Sprite sprite = new Sprite(image);
        sprite.alpha = 0;
        panel.setPresentationHidden(true);
        MotionLayer.get().add(sprite);
        final Rectangle2D firstTarget = cardRect(panel);
        final long travel = travelMillis(library, firstTarget);
        // The stagger is a quiet start inside one animation, so finishing it lands the card at once
        new Animation(delay + travel, Easing.LINEAR) {
            @Override
            protected void update(final float t) {
                final double elapsed = t * (delay + travel);
                if (elapsed < delay) {
                    return;
                }
                final double p = Easing.EASE_OUT.apply((float) ((elapsed - delay) / travel));
                final Rectangle2D to = targetRect(panel, firstTarget);
                final double scale = lerp(DRAW_START_SCALE, 1, p);
                sprite.width = to.getWidth() * scale;
                sprite.height = to.getHeight() * scale;
                sprite.x = lerp(library.getCenterX(), to.getCenterX(), p) - sprite.width / 2;
                sprite.y = lerp(library.getCenterY(), to.getCenterY(), p) - sprite.height / 2;
                sprite.alpha = 1;
                MotionLayer.get().changed(sprite);
            }

            @Override
            protected void onEnd() {
                land(sprite, panel);
            }
        }.run();
    }

    /**
     * Plays what changed on a battlefield card since its panel last showed it:
     * damage dealt (M17), counters (M19) and power or toughness (M20). The first
     * update of a panel only records its values.
     */
    public void cardUpdated(final CardPanel panel) {
        final CardView card = panel.getCard();
        if (card == null) {
            return;
        }
        final CardStateView state = card.getCurrentState();
        final int[] now = { card.getDamage(), counterTotal(card), state.getPower(), state.getToughness() };
        final int[] before = shownStats.put(panel, now);
        if (before == null || !isEnabled() || !matchUI.isCurrentScreen() || !panel.isShowing()
                || !panel.isDisplayEnabled() || (panel.isPresentationHidden() && !strikes.containsKey(panel))
                || panel.getVisibleRect().isEmpty()) {
            return;
        }
        final Rectangle2D rect = cardRect(panel);
        final Rectangle2D pt = ptRect(panel, rect);
        final Point2D source = hitFrom.remove(card.getId());
        beat(Beat.COMBAT, () -> atHit(() -> {
            if (now[0] > before[0]) {
                impact(rect, now[0] - before[0]);
                recoil(panel, source);
            }
            if (now[1] != before[1]) {
                final int delta = now[1] - before[1];
                rise(signed(delta), 15f, accentColor(), rect.getCenterX(), rect.getY() + rect.getHeight() * 0.2,
                        CHIP_MILLIS);
            }
            if (now[2] != before[2] || now[3] != before[3]) {
                final boolean up = now[2] + now[3] > before[2] + before[3];
                ring(pt, up ? accentColor() : damageColor(), PULSE_MILLIS);
            }
        }));
    }

    /** M18: a player's life total changed; the number rises from it and the avatar rings. */
    public void lifeChanged(final Component lifeLabel, final Component avatar, final int delta) {
        if (delta == 0 || !isEnabled() || !matchUI.isCurrentScreen() || !lifeLabel.isShowing()) {
            return;
        }
        final Rectangle2D label = componentRect(lifeLabel);
        final Rectangle2D ringRect = avatar.isShowing() ? componentRect(avatar) : null;
        final Color color = delta < 0 ? damageColor() : accentColor();
        beat(Beat.COMBAT, () -> atHit(() -> {
            rise(signed(delta), 20f, color, label.getCenterX(), label.getCenterY(), NUMBER_MILLIS);
            if (ringRect != null) {
                ring(ringRect, color, PULSE_MILLIS);
            }
            if (delta < 0) {
                shake(lifeLabel);
            }
        }));
    }

    // M18: a lost life total shakes sideways by a couple of pixels and settles where it was
    private void shake(final Component label) {
        if (!label.isShowing() || shaking.contains(label)) {
            return;
        }
        shaking.add(label);
        final int homeX = label.getX();
        new Animation(SHAKE_MILLIS, Easing.LINEAR) {
            @Override
            protected void update(final float p) {
                final double dx = SHAKE_PX * Math.sin(p * Math.PI * 6) * (1 - p);
                label.setLocation(homeX + (int) Math.round(dx), label.getY());
            }

            @Override
            protected void onEnd() {
                label.setLocation(homeX, label.getY());
                shaking.remove(label);
            }
        }.run();
    }

    /**
     * M17: a damaged card is knocked 6 px and 1 degree away from what hit it,
     * or down when that isn't known, and settles back. A card that is moving
     * already, or has left, stays as it is.
     */
    private void recoil(final CardPanel panel, final Point2D source) {
        if (!panel.isShowing() || panel.isPresentationHidden() || panel.getParent() == null) {
            return;
        }
        final BufferedImage image = snapshot(panel);
        if (image == null) {
            return;
        }
        final Rectangle2D home = panelRect(panel);
        final Rectangle2D card = cardRect(panel);
        double dx = 0, dy = 1;
        if (source != null) {
            final double ax = card.getCenterX() - source.getX(), ay = card.getCenterY() - source.getY();
            final double length = Math.hypot(ax, ay);
            if (length >= 1) {
                dx = ax / length;
                dy = ay / length;
            }
        }
        final double ux = dx, uy = dy;
        // tilt away: clockwise when knocked to the right
        final double tilt = Math.toRadians(RECOIL_DEGREES) * (ux >= 0 ? 1 : -1);
        final Sprite sprite = new Sprite(image);
        sprite.setCardRect(home, 1);
        panel.setPresentationHidden(true);
        MotionLayer.get().add(sprite);
        final long total = RECOIL_OUT_MILLIS + RECOIL_SETTLE_MILLIS;
        final Animation recoil = new Animation(total, Easing.LINEAR) {
            @Override
            protected void update(final float t) {
                final double elapsed = t * total;
                final double amount = elapsed < RECOIL_OUT_MILLIS
                        ? Easing.EASE_OUT.apply((float) (elapsed / RECOIL_OUT_MILLIS))
                        : 1 - Easing.EASE_OUT.apply((float) ((elapsed - RECOIL_OUT_MILLIS) / RECOIL_SETTLE_MILLIS));
                sprite.x = home.getX() + ux * RECOIL_PX * amount;
                sprite.y = home.getY() + uy * RECOIL_PX * amount;
                sprite.angle = tilt * amount;
                MotionLayer.get().changed(sprite);
            }

            @Override
            protected void onEnd() {
                strikes.remove(panel);
                land(sprite, panel);
            }
        };
        strikes.put(panel, recoil); // a card that dies mid-recoil is put back before it leaves
        recoil.run();
    }

    // M17: a ring bursts from the card's centre and the damage rises off it
    private void impact(final Rectangle2D rect, final int amount) {
        final Ring ring = new Ring(rect.getCenterX(), rect.getCenterY(), damageColor());
        final double reach = rect.getWidth() / 2;
        MotionLayer.get().add(ring);
        new Animation(IMPACT_MILLIS, Easing.EASE_OUT) {
            @Override
            protected void update(final float p) {
                ring.radius = reach * lerp(0.35, 1.6, p);
                ring.alpha = 1 - p;
                MotionLayer.get().changed(ring);
            }

            @Override
            protected void onEnd() {
                MotionLayer.get().remove(ring);
            }
        }.run();
        rise("\u2212" + amount, 22f, damageColor(), rect.getCenterX(), rect.getCenterY(), NUMBER_MILLIS);
    }

    private void rise(final String text, final float size, final Color color, final double x, final double y,
            final long duration) {
        final FloatText number = new FloatText(text, size, color);
        number.centerX = x;
        number.centerY = y;
        MotionLayer.get().add(number);
        new Animation(duration, Easing.EASE_OUT) {
            @Override
            protected void update(final float p) {
                number.centerY = y - NUMBER_RISE * p;
                // Fully visible for the first half, then fades
                number.alpha = p < 0.5f ? 1 : 1 - (p - 0.5) * 2;
                MotionLayer.get().changed(number);
            }

            @Override
            protected void onEnd() {
                MotionLayer.get().remove(number);
            }
        }.run();
    }

    private void ring(final Rectangle2D rect, final Color color, final long duration) {
        final Pulse pulse = new Pulse(rect, color);
        MotionLayer.get().add(pulse);
        new Animation(duration, Easing.EASE_OUT) {
            @Override
            protected void update(final float p) {
                pulse.scale = lerp(1.25, 1, p);
                pulse.alpha = 1 - p;
                MotionLayer.get().changed(pulse);
            }

            @Override
            protected void onEnd() {
                MotionLayer.get().remove(pulse);
            }
        }.run();
    }

    // The P/T badge when it is drawn upright; a turned card rings as a whole
    private static Rectangle2D ptRect(final CardPanel panel, final Rectangle2D cardRect) {
        final Rectangle pt = panel.getTappedAngle() == 0 ? panel.getPowerToughnessBounds() : null;
        if (pt == null || pt.isEmpty()) {
            return cardRect;
        }
        final Point at = SwingUtilities.convertPoint(panel, pt.getLocation(), MotionLayer.get());
        return new Rectangle2D.Double(at.x, at.y, pt.width, pt.height);
    }

    private static int counterTotal(final CardView card) {
        return card.getCounters() == null ? 0 : card.getCounters().size();
    }

    private static String signed(final int delta) {
        return delta > 0 ? "+" + delta : "\u2212" + -delta;
    }

    // Damage and loss use the skin's combat arrow colour, gains and counters its normal arrow colour
    private static Color damageColor() {
        return opaque(FSkin.getColor(FSkin.Colors.CLR_COMBAT_TARGETING_ARROW).getColor(), new Color(220, 40, 40));
    }

    private static Color accentColor() {
        return opaque(FSkin.getColor(FSkin.Colors.CLR_NORMAL_TARGETING_ARROW).getColor(),
                FSkin.getColor(FSkin.Colors.CLR_ACTIVE).getColor());
    }

    // Skins without an arrow colour leave it transparent; the fallback stands in then
    private static Color opaque(final Color color, final Color fallback) {
        final Color c = color.getAlpha() == 0 ? fallback : color;
        return new Color(c.getRed(), c.getGreen(), c.getBlue());
    }

    private static Rectangle2D componentRect(final Component component) {
        final Point at = SwingUtilities.convertPoint(component.getParent(), component.getLocation(), MotionLayer.get());
        return new Rectangle2D.Double(at.x, at.y, component.getWidth(), component.getHeight());
    }

    /**
     * Records where a container's cards are shown before it lays them out.
     *
     * @return the bounds to pass to {@link #reflow}, or null when there is nothing to animate
     */
    public Map<CardPanel, Rectangle> beforeReflow(final Container container) {
        if (!isEnabled() || !matchUI.isCurrentScreen() || !container.isShowing()) {
            return null;
        }
        final Map<CardPanel, Rectangle> bounds = new IdentityHashMap<>();
        for (final Component child : container.getComponents()) {
            if (child instanceof CardPanel) {
                final CardPanel panel = (CardPanel) child;
                if (panel.isDisplayEnabled() && !panel.isPresentationHidden() && !panel.isTurning()
                        && panel.getWidth() > 0) {
                    bounds.put(panel, panel.getBounds());
                }
            }
        }
        return bounds;
    }

    /**
     * M16: cards a layout moved glide from where they were shown. Each moving
     * card is painted once into a snapshot, overlays and turn included, and the
     * real panel is hidden until its snapshot arrives. The panel is clickable in
     * its new place throughout. Call after the layout, unless it was a resize.
     */
    public void reflow(final Container container, final Map<CardPanel, Rectangle> shownBounds) {
        if (shownBounds == null || shownBounds.isEmpty()) {
            return;
        }
        final List<CardPanel> moved = new ArrayList<>();
        for (final Map.Entry<CardPanel, Rectangle> entry : shownBounds.entrySet()) {
            final CardPanel panel = entry.getKey();
            if (panel.getParent() == container && panel.isDisplayEnabled() && !panel.isPresentationHidden()
                    && !panel.getBounds().equals(entry.getValue())) {
                moved.add(panel);
            }
        }
        if (moved.isEmpty() || moved.size() > MAX_REFLOW) {
            return;
        }
        for (final CardPanel panel : moved) {
            glideToSlot(panel, SwingUtilities.convertRectangle(container, shownBounds.get(panel), MotionLayer.get()));
        }
    }

    private void glideToSlot(final CardPanel panel, final Rectangle2D from) {
        final BufferedImage snapshot = snapshot(panel);
        if (snapshot == null) {
            return;
        }
        final Sprite sprite = new Sprite(snapshot);
        sprite.x = from.getX();
        sprite.y = from.getY();
        sprite.width = from.getWidth();
        sprite.height = from.getHeight();
        panel.setPresentationHidden(true);
        MotionLayer.get().add(sprite);
        final Rectangle2D firstTarget = panelRect(panel);
        new Animation(REFLOW_MILLIS, Easing.EASE_OUT) {
            @Override
            protected void update(final float p) {
                final Rectangle2D to = panel.isShowing() ? panelRect(panel) : firstTarget;
                sprite.x = lerp(from.getX(), to.getX(), p);
                sprite.y = lerp(from.getY(), to.getY(), p);
                sprite.width = lerp(from.getWidth(), to.getWidth(), p);
                sprite.height = lerp(from.getHeight(), to.getHeight(), p);
                MotionLayer.get().changed(sprite);
            }

            @Override
            protected void onEnd() {
                land(sprite, panel);
            }
        }.run();
    }

    // The panel as it paints now, at its current size
    private static BufferedImage snapshot(final CardPanel panel) {
        if (panel.getWidth() <= 0 || panel.getHeight() <= 0) {
            return null;
        }
        final BufferedImage image = new BufferedImage(panel.getWidth(), panel.getHeight(), BufferedImage.TYPE_INT_ARGB);
        final Graphics2D g = image.createGraphics();
        try {
            panel.paint(g);
        } finally {
            g.dispose();
        }
        return image;
    }

    /** The whole panel's rectangle in layer coordinates, including the room it keeps for turning. */
    private static Rectangle2D panelRect(final CardPanel panel) {
        return SwingUtilities.convertRectangle(panel.getParent(), panel.getBounds(), MotionLayer.get());
    }

    /**
     * M27: a player's field shows a new current step. A highlight slides from
     * the step it showed before, or rings the step when there was none.
     */
    public void phaseChanged(final PlayerView player, final Component label) {
        final Component before = label == null ? shownPhase.remove(player) : shownPhase.put(player, label);
        if (label == null || label == before || !isEnabled() || !matchUI.isCurrentScreen() || !label.isShowing()) {
            return;
        }
        final Color color = opaque(FSkin.getColor(FSkin.Colors.CLR_PHASE_ACTIVE_ENABLED).getColor(), accentColor());
        final Rectangle2D to = componentRect(label);
        if (before == null || !before.isShowing()) {
            ring(to, color, PULSE_MILLIS);
            return;
        }
        final Rectangle2D from = componentRect(before);
        final Pulse slide = new Pulse(from, color);
        MotionLayer.get().add(slide);
        new Animation(PHASE_SLIDE_MILLIS, Easing.EASE_OUT) {
            @Override
            protected void update(final float p) {
                slide.rect = new Rectangle2D.Double(lerp(from.getX(), to.getX(), p), lerp(from.getY(), to.getY(), p),
                        lerp(from.getWidth(), to.getWidth(), p), lerp(from.getHeight(), to.getHeight(), p));
                // Visible while it travels, gone as the label's own highlight takes over
                slide.alpha = p < 0.7f ? 0.9 : 0.9 * (1 - p) / 0.3;
                MotionLayer.get().changed(slide);
            }

            @Override
            protected void onEnd() {
                MotionLayer.get().remove(slide);
            }
        }.run();
    }

    /**
     * Tells whether the player can act now. While they can't, the game runs on
     * its own and each batch is paced (M33). When they can, every waiting beat
     * starts at once, so the board they act on is shown as it is.
     */
    public void setPlayerActing(final boolean acting) {
        playerActing = acting;
        if (acting) {
            final List<Runnable> starts = new ArrayList<>(waitingBeats.values());
            for (final Timer timer : waitingBeats.keySet()) {
                timer.stop();
            }
            waitingBeats.clear();
            nextBeatNanos = 0;
            for (final Runnable start : starts) {
                start.run();
            }
        }
    }

    // Starts a change at once, or, while the game runs on its own, at its beat in this batch
    private void beat(final Beat kind, final Runnable start) {
        if (playerActing) {
            start.run();
            return;
        }
        batch.computeIfAbsent(kind, k -> new ArrayList<>()).add(start);
        if (!batchQueued) {
            batchQueued = true;
            // two hops, so the parts of this update that start after layout join the batch too
            EventQueue.invokeLater(() -> EventQueue.invokeLater(this::playBatch));
        }
    }

    private void playBatch() {
        batchQueued = false;
        final long now = System.nanoTime();
        long at = Math.max(now, nextBeatNanos);
        if (at - now > MAX_LAG_MILLIS * 1_000_000L) {
            at = now; // too far behind: catch up rather than lag the game
        }
        for (final List<Runnable> starts : batch.values()) {
            final long delay = (at - now) / 1_000_000L;
            final Runnable startAll = () -> {
                for (final Runnable start : starts) {
                    start.run();
                }
            };
            if (playerActing || delay <= 0) {
                startAll.run();
            } else {
                final Timer timer = new Timer((int) delay, null);
                timer.addActionListener(e -> {
                    waitingBeats.remove(timer);
                    startAll.run();
                });
                timer.setRepeats(false);
                waitingBeats.put(timer, startAll);
                timer.start();
            }
            at += Animation.scaled(BEAT_MILLIS) * 1_000_000L;
        }
        batch.clear();
        nextBeatNanos = at;
    }

    /**
     * Fades a snapshot of a component out over it, so a change made right
     * after this call crossfades instead of switching. Call before the change.
     */
    public void crossfade(final Component component) {
        // Prompts can be set from the game thread; motion only runs on the EDT
        if (!FThreads.isGuiThread() || !isEnabled() || !matchUI.isCurrentScreen() || !component.isShowing()
                || component.getWidth() <= 0 || component.getHeight() <= 0) {
            return;
        }
        final BufferedImage image = new BufferedImage(component.getWidth(), component.getHeight(),
                BufferedImage.TYPE_INT_ARGB);
        final Graphics2D g = image.createGraphics();
        try {
            component.paint(g);
        } finally {
            g.dispose();
        }
        final Sprite sprite = new Sprite(image);
        final Rectangle2D rect = componentRect(component);
        sprite.x = rect.getX();
        sprite.y = rect.getY();
        sprite.width = rect.getWidth();
        sprite.height = rect.getHeight();
        MotionLayer.get().add(sprite);
        new Animation(CROSSFADE_MILLIS, Easing.STANDARD) {
            @Override
            protected void update(final float p) {
                sprite.alpha = 1 - p;
                MotionLayer.get().changed(sprite);
            }

            @Override
            protected void onEnd() {
                MotionLayer.get().remove(sprite);
            }
        }.run();
    }

    /**
     * M25: combat damage was dealt. Each card that dealt it pulls back, lunges
     * toward the first card or player it hit, and returns, one after another.
     * The real panel stays where it is and clickable. Call on the EDT before
     * the zones update, so cards that die are still shown.
     */
    public void combatStrikes(final Map<CardView, GameEntityView> strikes) {
        hitFrom.clear();
        if (strikes.isEmpty() || !isEnabled() || !matchUI.isCurrentScreen()) {
            return;
        }
        int order = 0;
        for (final Map.Entry<CardView, GameEntityView> strike : strikes.entrySet()) {
            final CardPanel panel = findBattlefieldPanel(strike.getKey().getId());
            if (panel == null || !panel.isShowing() || panel.isPresentationHidden()) {
                continue;
            }
            Rectangle2D target = null;
            boolean atPlayer = false;
            final GameEntityView hit = strike.getValue();
            if (hit instanceof PlayerView) {
                final VField field = matchUI.getFieldViewFor((PlayerView) hit);
                if (field != null && field.getAvatarArea().isShowing()) {
                    target = componentRect(field.getAvatarArea());
                    atPlayer = true;
                }
            } else if (hit instanceof CardView) {
                final CardPanel hitPanel = findBattlefieldPanel(hit.getId());
                if (hitPanel != null && hitPanel.isShowing()) {
                    target = cardRect(hitPanel);
                    final Rectangle2D from = cardRect(panel);
                    hitFrom.put(hit.getId(), new Point2D.Double(from.getCenterX(), from.getCenterY()));
                }
            }
            if (target != null) {
                lunge(panel, target, atPlayer ? LUNGE_AT_PLAYER_PX : LUNGE_AT_CARD_PX, order++ * STRIKE_STAGGER_MILLIS);
            }
        }
    }

    private void lunge(final CardPanel panel, final Rectangle2D target, final double reach, final long delay) {
        final BufferedImage image = snapshot(panel);
        if (image == null) {
            return;
        }
        final Rectangle2D home = panelRect(panel);
        final Rectangle2D card = cardRect(panel);
        final double dx = target.getCenterX() - card.getCenterX();
        final double dy = target.getCenterY() - card.getCenterY();
        final double length = Math.hypot(dx, dy);
        if (length < 1) {
            return;
        }
        final double ux = dx / length, uy = dy / length;
        final Sprite sprite = new Sprite(image);
        sprite.setCardRect(home, 1);
        final long total = delay + WINDBACK_MILLIS + LUNGE_MILLIS + RETURN_MILLIS;
        panel.setPresentationHidden(true);
        MotionLayer.get().add(sprite);
        final Animation strike = new Animation(total, Easing.LINEAR) {
            @Override
            protected void update(final float t) {
                final double elapsed = t * total - delay;
                final double offset;
                if (elapsed <= 0) {
                    offset = 0;
                } else if (elapsed < WINDBACK_MILLIS) {
                    offset = -WINDBACK_PX * Easing.EASE_OUT.apply((float) (elapsed / WINDBACK_MILLIS));
                } else if (elapsed < WINDBACK_MILLIS + LUNGE_MILLIS) {
                    final float p = (float) ((elapsed - WINDBACK_MILLIS) / LUNGE_MILLIS);
                    offset = lerp(-WINDBACK_PX, reach, Easing.EASE_OUT.apply(p));
                } else {
                    final float p = (float) ((elapsed - WINDBACK_MILLIS - LUNGE_MILLIS) / RETURN_MILLIS);
                    offset = reach * (1 - Easing.EASE_OUT.apply(Math.min(1f, p)));
                }
                sprite.x = home.getX() + ux * offset;
                sprite.y = home.getY() + uy * offset;
                MotionLayer.get().changed(sprite);
            }

            @Override
            protected void onEnd() {
                strikes.remove(panel);
                land(sprite, panel);
            }
        };
        strikes.put(panel, strike);
        // a card that left before its beat was already put back
        beat(Beat.COMBAT, () -> {
            if (strikes.get(panel) == strike) {
                if (delay == 0) {
                    hitAtNanos = System.nanoTime() + Animation.scaled(WINDBACK_MILLIS + LUNGE_MILLIS) * 1_000_000L;
                }
                strike.run();
            }
        });
    }

    // Feedback started right after a lunge waits until it lands
    private void atHit(final Runnable feedback) {
        final long wait = (hitAtNanos - System.nanoTime()) / 1_000_000L;
        if (wait <= 0) {
            feedback.run();
            return;
        }
        final Timer timer = new Timer((int) wait, e -> feedback.run());
        timer.setRepeats(false);
        timer.start();
    }

    /** M29: the turn passed to a player; their avatar rings. */
    public void turnPassed(final Component avatar) {
        if (!isEnabled() || !matchUI.isCurrentScreen() || !avatar.isShowing()) {
            return;
        }
        ring(componentRect(avatar),
                opaque(FSkin.getColor(FSkin.Colors.CLR_PHASE_ACTIVE_ENABLED).getColor(), accentColor()), PULSE_MILLIS);
    }

    /** M15: rings a zone count that just changed. */
    public void pulse(final Component label) {
        if (!isEnabled() || !matchUI.isCurrentScreen() || !label.isShowing()) {
            return;
        }
        final Point at = SwingUtilities.convertPoint(label.getParent(), label.getLocation(), MotionLayer.get());
        final Pulse pulse = new Pulse(new Rectangle2D.Double(at.x, at.y, label.getWidth(), label.getHeight()),
                FSkin.getColor(FSkin.Colors.CLR_ACTIVE).getColor());
        MotionLayer.get().add(pulse);
        new Animation(PULSE_MILLIS, Easing.EASE_OUT) {
            @Override
            protected void update(final float p) {
                pulse.scale = lerp(1.25, 1, p);
                pulse.alpha = 1 - p;
                MotionLayer.get().changed(pulse);
            }

            @Override
            protected void onEnd() {
                MotionLayer.get().remove(pulse);
            }
        }.run();
    }

    private void leaveFor(final Ghost ghost, final PlayerView player, final ZoneType zone) {
        final CardPanel handTarget = ghost.handTarget;
        if (handTarget != null) {
            if (zone == ZoneType.Hand && handTarget.isShowing()) {
                flyToPanel(ghost, handTarget);
                return;
            }
            handTarget.setPresentationHidden(false);
            handTarget.repaint();
        }
        if (zone == ZoneType.Battlefield) {
            MotionLayer.get().remove(ghost.sprite); // changed control: its arrival plays instead
            return;
        }
        final Rectangle2D anchor = zoneLabelRect(player, zone);
        if (anchor == null) {
            vanish(ghost);
        } else if (zone == ZoneType.Graveyard) {
            dieInto(ghost, anchor);
        } else if (zone == ZoneType.Exile) {
            exileInto(ghost, anchor);
        } else {
            // M12: back to a hand or a library; into a library it goes face down
            if (zone == ZoneType.Library) {
                final BufferedImage back = cardBack();
                if (back != null) {
                    ghost.sprite.setImage(back);
                }
            }
            driftOut(ghost, anchor);
        }
    }

    // M12: back to a hand slot that is shown, which stays hidden until the ghost lands in it
    private void flyToPanel(final Ghost ghost, final CardPanel panel) {
        final Sprite sprite = ghost.sprite;
        final Rectangle2D from = new Rectangle2D.Double(sprite.x, sprite.y, sprite.width, sprite.height);
        final Rectangle2D firstTarget = cardRect(panel);
        final double startAngle = sprite.angle;
        new Animation(travelMillis(from, firstTarget), Easing.EASE_OUT) {
            @Override
            protected void update(final float p) {
                final Rectangle2D to = targetRect(panel, firstTarget);
                sprite.width = lerp(from.getWidth(), to.getWidth(), p);
                sprite.height = lerp(from.getHeight(), to.getHeight(), p);
                sprite.x = lerp(from.getCenterX(), to.getCenterX(), p) - sprite.width / 2;
                sprite.y = lerp(from.getCenterY(), to.getCenterY(), p) - sprite.height / 2;
                sprite.angle = startAngle * (1 - p);
                MotionLayer.get().changed(sprite);
            }

            @Override
            protected void onEnd() {
                land(sprite, panel);
            }
        }.run();
    }

    // M10: the card darkens and sinks a little in place, then fades out toward the graveyard count
    private void dieInto(final Ghost ghost, final Rectangle2D anchor) {
        final Sprite sprite = ghost.sprite;
        final double startY = sprite.y;
        new Animation(DYING_MILLIS, Easing.STANDARD) {
            @Override
            protected void update(final float p) {
                sprite.shade = 0.3 * p;
                sprite.gray = p;
                sprite.y = startY + 6 * p;
                sprite.alpha = 1 - 0.3 * p;
                MotionLayer.get().changed(sprite);
            }

            @Override
            protected void onEnd() {
                driftOut(ghost, anchor);
            }
        }.run();
    }

    // M11: the card fades out toward the exile count
    private void exileInto(final Ghost ghost, final Rectangle2D anchor) {
        driftOut(ghost, anchor);
    }

    // A card leaving the battlefield keeps its size and fades where it was, drifting a little
    // toward the zone it went to, whose count pulses as it changes
    private void driftOut(final Ghost ghost, final Rectangle2D anchor) {
        final Sprite sprite = ghost.sprite;
        final double startX = sprite.x, startY = sprite.y;
        final double dx = anchor.getCenterX() - (startX + sprite.width / 2);
        final double dy = anchor.getCenterY() - (startY + sprite.height / 2);
        final double dist = Math.hypot(dx, dy);
        final double reach = dist == 0 ? 0 : Math.min(DRIFT_PX, dist) / dist;
        final double startAlpha = sprite.alpha;
        final double startAngle = sprite.angle;
        new Animation(DRIFT_MILLIS, Easing.STANDARD) {
            @Override
            protected void update(final float p) {
                sprite.x = startX + dx * reach * p;
                sprite.y = startY + dy * reach * p;
                sprite.angle = startAngle * (1 - p);
                sprite.alpha = startAlpha * (1 - p);
                MotionLayer.get().changed(sprite);
            }

            @Override
            protected void onEnd() {
                MotionLayer.get().remove(sprite);
            }
        }.run();
    }

    // Shrinks the ghost into a zone count on the player panel, fading on the way; farther counts take longer
    private void flyInto(final Ghost ghost, final Rectangle2D anchor, final Easing easing) {
        final Sprite sprite = ghost.sprite;
        final Rectangle2D from = new Rectangle2D.Double(sprite.x, sprite.y, sprite.width, sprite.height);
        final long duration = travelMillis(from, anchor);
        final double startGlow = sprite.glow;
        final double startAngle = sprite.angle;
        final double startAlpha = sprite.alpha;
        // The ghost ends about as tall as the count label
        final double endScale = Math.min(1, anchor.getHeight() / from.getHeight());
        new Animation(duration, easing) {
            @Override
            protected void update(final float p) {
                final double w = from.getWidth() * lerp(1, endScale, p);
                final double h = from.getHeight() * lerp(1, endScale, p);
                sprite.width = w;
                sprite.height = h;
                sprite.x = lerp(from.getCenterX(), anchor.getCenterX(), p) - w / 2;
                sprite.y = lerp(from.getCenterY(), anchor.getCenterY(), p) - h / 2;
                sprite.angle = startAngle * (1 - p);
                sprite.alpha = startAlpha * (1 - p * p);
                sprite.glow = startGlow * (1 - p);
                MotionLayer.get().changed(sprite);
            }

            @Override
            protected void onEnd() {
                MotionLayer.get().remove(sprite);
            }
        }.run();
    }

    private void vanish(final Ghost ghost) {
        final Sprite sprite = ghost.sprite;
        final Rectangle2D from = new Rectangle2D.Double(sprite.x, sprite.y, sprite.width, sprite.height);
        new Animation(VANISH_MILLIS, Easing.STANDARD) {
            @Override
            protected void update(final float p) {
                sprite.setCardRect(from, lerp(1, 0.9, p));
                sprite.alpha = 1 - p;
                MotionLayer.get().changed(sprite);
            }

            @Override
            protected void onEnd() {
                MotionLayer.get().remove(sprite);
            }
        }.run();
    }

    private static boolean contains(final PlayerView player, final ZoneType zone, final int cardId) {
        // Views are written by the game thread; this copy is the same read the zone updates make
        final List<CardView> cards;
        synchronized (player) {
            final Iterable<CardView> zoneCards = player.getCards(zone);
            if (zoneCards == null) {
                return false;
            }
            cards = new ArrayList<>();
            for (final CardView c : zoneCards) {
                cards.add(c);
            }
        }
        for (final CardView c : cards) {
            if (c.getId() == cardId) {
                return true;
            }
        }
        return false;
    }

    private Rectangle2D zoneLabelRect(final PlayerView player, final ZoneType zone) {
        final VField field = matchUI.getFieldViewFor(player);
        if (field == null) {
            return null;
        }
        final Component label = field.getDetailsPanel().getZoneLabel(zone);
        if (label == null || !label.isShowing()) {
            return null;
        }
        final Point p = SwingUtilities.convertPoint(label.getParent(), label.getLocation(), MotionLayer.get());
        return new Rectangle2D.Double(p.x, p.y, label.getWidth(), label.getHeight());
    }

    private static long travelMillis(final Sprite sprite, final Rectangle2D to) {
        return travelMillis(new Rectangle2D.Double(sprite.x, sprite.y, sprite.width, sprite.height), to);
    }

    // Travel takes longer over longer distances, within the travel token's range
    private static long travelMillis(final Rectangle2D from, final Rectangle2D to) {
        final double distance = Math.hypot(to.getCenterX() - from.getCenterX(), to.getCenterY() - from.getCenterY());
        return Math.round(Math.max(180, Math.min(480, 160 + 0.12 * distance)));
    }

    private static void land(final Sprite sprite, final CardPanel panel) {
        MotionLayer.get().remove(sprite);
        panel.setPresentationHidden(false);
        panel.repaint();
    }

    // The existing reveal of a new panel, done at once
    private static void reveal(final CardPanel panel) {
        panel.setDisplayEnabled(true);
        panel.setCard(panel.getCard());
    }

    private static Rectangle2D targetRect(final CardPanel panel, final Rectangle2D fallback) {
        return panel.isShowing() ? cardRect(panel) : fallback;
    }

    /** The card's rectangle in layer coordinates, unrotated. */
    private static Rectangle2D cardRect(final CardPanel panel) {
        final Point p = SwingUtilities.convertPoint(panel.getParent(), panel.getCardLocation(), MotionLayer.get());
        return new Rectangle2D.Double(p.x, p.y, panel.getCardWidth(), panel.getCardHeight());
    }

    private static double lerp(final double from, final double to, final double p) {
        return from + (to - from) * p;
    }

    private static final class Ghost {
        final int cardId;
        final Sprite sprite;
        CardPanel handTarget;

        Ghost(final int cardId, final Sprite sprite) {
            this.cardId = cardId;
            this.sprite = sprite;
        }
    }

    private static final class Origin {
        final Rectangle2D rect;
        // Null when the arriving card's own image should be drawn
        final BufferedImage image;
        final long at = System.nanoTime();

        Origin(final Rectangle2D rect, final BufferedImage image) {
            this.rect = rect;
            this.image = image;
        }
    }
}
