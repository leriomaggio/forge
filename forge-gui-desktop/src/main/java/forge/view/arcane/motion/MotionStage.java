package forge.view.arcane.motion;

import java.awt.EventQueue;
import java.awt.Point;
import java.awt.geom.Rectangle2D;
import java.awt.image.BufferedImage;
import java.util.ArrayList;
import java.util.List;

import javax.swing.SwingUtilities;

import forge.game.card.CardView;
import forge.localinstance.properties.ForgePreferences.FPref;
import forge.model.FModel;
import forge.screens.match.CMatchUI;
import forge.screens.match.views.VHand;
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
    private static final long SETTLE_MILLIS = 180;
    private static final long REVEAL_MILLIS = 300;
    private static final long TOKEN_MILLIS = 360;
    private static final double SETTLE_SCALE = 0.975;
    private static final double SETTLE_GLOW = 0.15;

    private final CMatchUI matchUI;

    public MotionStage(final CMatchUI matchUI) {
        this.matchUI = matchUI;
    }

    /** Motion follows the card animation setting until it has a setting of its own. */
    public static boolean isEnabled() {
        return Animation.isEnabled() && FModel.getPreferences().getPrefBoolean(FPref.UI_ANIMATED_CARD_TAPUNTAP);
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
            origins.add(findHandOrigin(panel));
        }
        // Like the plain reveal, start once the layout and scrolling of this update are done
        EventQueue.invokeLater(() -> {
            for (int i = 0; i < panels.size(); i++) {
                startArrival(panels.get(i), origins.get(i));
            }
        });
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

    private void startArrival(final CardPanel panel, final Origin origin) {
        reveal(panel);
        if (panel.getCard() == null || !panel.isShowing() || panel.getVisibleRect().isEmpty()) {
            return; // gone already, or scrolled out of sight
        }
        final BufferedImage image = origin != null ? origin.image : panel.getDisplayedImage();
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
                sprite.glow = SETTLE_GLOW * p;
                MotionLayer.get().changed(sprite);
            }

            @Override
            protected void onEnd() {
                settle(sprite, panel);
            }
        }.run();
    }

    // M9: the last small grow and brightness fade before the real card shows
    private void settle(final Sprite sprite, final CardPanel panel) {
        final Rectangle2D firstTarget = targetRect(panel,
                new Rectangle2D.Double(sprite.x, sprite.y, sprite.width, sprite.height));
        new Animation(SETTLE_MILLIS, Easing.EASE_OUT) {
            @Override
            protected void update(final float p) {
                sprite.setCardRect(targetRect(panel, firstTarget), lerp(SETTLE_SCALE, 1, p));
                sprite.angle = panel.getTappedAngle();
                sprite.glow = SETTLE_GLOW * (1 - p);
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
                sprite.glow = SETTLE_GLOW * Math.min(1, p);
                MotionLayer.get().changed(sprite);
            }

            @Override
            protected void onEnd() {
                sprite.alpha = 1;
                settle(sprite, panel);
            }
        }.run();
    }

    // M5: a card with no visible origin, such as an opponent's, fades in bright and slightly small
    private void fadeIn(final Sprite sprite, final CardPanel panel) {
        final Rectangle2D firstTarget = cardRect(panel);
        new Animation(REVEAL_MILLIS, Easing.EASE_OUT) {
            @Override
            protected void update(final float p) {
                sprite.setCardRect(targetRect(panel, firstTarget), lerp(0.92, 1, p));
                sprite.angle = panel.getTappedAngle();
                sprite.alpha = p;
                sprite.glow = 0.5 * (1 - p);
                MotionLayer.get().changed(sprite);
            }

            @Override
            protected void onEnd() {
                land(sprite, panel);
            }
        }.run();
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

    private static final class Origin {
        final Rectangle2D rect;
        final BufferedImage image;

        Origin(final Rectangle2D rect, final BufferedImage image) {
            this.rect = rect;
            this.image = image;
        }
    }
}
