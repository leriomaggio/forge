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
package forge.view.arcane.util;

import java.awt.Container;
import java.awt.EventQueue;
import java.awt.Rectangle;
import java.util.ArrayList;
import java.util.List;

import javax.swing.JLayeredPane;
import javax.swing.Timer;

import forge.gui.FThreads;
import forge.localinstance.properties.ForgePreferences.FPref;
import forge.model.FModel;
import forge.view.arcane.CardPanel;

/**
 * <p>
 * Animation class. Provides useful static methods for animating movement of
 * cards.
 * </p>
 * All animations run on the EDT from one shared Swing timer, which only runs
 * while an animation does. Progress follows the wall clock, so a busy EDT
 * shortens an animation instead of stretching it.
 *
 * @author Forge
 * @version $Id: Animation.java 24769 2014-02-09 13:56:04Z Hellfish $
 */
public abstract class Animation {
    private static final int FRAME_MILLIS = 16;
    // A frame this late means paint or other EDT work is falling behind
    private static final long SLOW_FRAME_MILLIS = 50;
    private static final int MAX_SLOW_FRAMES = 3;
    private static final long TAP_MILLIS = 100;

    private static final List<Animation> running = new ArrayList<>();
    private static final Timer timer = new Timer(FRAME_MILLIS, e -> tick());
    private static long lastTickNanos;
    private static int slowFrames;

    private final long baseDuration;
    private long duration;
    private final Easing easing;
    private long startNanos;
    private boolean finished;

    /**
     * Constructor for Animation, eased with {@link Easing#EASE_OUT}.
     *
     * @param duration
     *            the duration, in milliseconds, for which the animation will
     *            run.
     */
    protected Animation(final long duration) {
        this(duration, Easing.EASE_OUT);
    }

    protected Animation(final long duration, final Easing easing) {
        this.baseDuration = Math.max(1, duration);
        this.duration = baseDuration;
        this.easing = easing;
    }

    /**
     * The motion speed setting, as a multiplier on every duration: 0.7 for
     * fast, 1 for normal, 1.3 for relaxed, and 0 when motion is off.
     */
    public static double speed() {
        switch (FModel.getPreferences().getPref(FPref.UI_MOTION_SPEED)) {
            case "off": return 0;
            case "fast": return 0.7;
            case "relaxed": return 1.3;
            default: return 1;
        }
    }

    /** Scales a duration in milliseconds by the motion speed setting. */
    public static long scaled(final long millis) {
        return Math.round(millis * speed());
    }

    /**
     * Motion is off for screen readers or when its speed is set to off, and
     * every animation then ends as soon as it starts.
     */
    public static boolean isEnabled() {
        return !FModel.getPreferences().getPrefBoolean(FPref.UI_SCREENREADER_OPTIMIZE) && speed() > 0;
    }

    /**
     * Starts the animation. Must be called on the EDT.
     */
    public final void run() {
        FThreads.assertExecutedByEdt(true);
        onStart();
        if (!isEnabled()) {
            finish();
            return;
        }
        duration = Math.max(1, scaled(baseDuration));
        startNanos = System.nanoTime();
        running.add(this);
        if (!timer.isRunning()) {
            lastTickNanos = startNanos;
            slowFrames = 0;
            timer.start();
        }
    }

    private static void tick() {
        final long now = System.nanoTime();
        final long frameMillis = (now - lastTickNanos) / 1_000_000;
        lastTickNanos = now;

        // Paint budget: when frames keep arriving late, end all motion rather than add to the EDT's load
        slowFrames = frameMillis > SLOW_FRAME_MILLIS ? slowFrames + 1 : 0;
        if (slowFrames >= MAX_SLOW_FRAMES) {
            finishAll();
            return;
        }

        for (final Animation animation : new ArrayList<>(running)) {
            animation.advance(now);
        }
    }

    private void advance(final long now) {
        if (finished) {
            return;
        }
        final float progress = (now - startNanos) / 1_000_000f / duration;
        if (progress >= 1f) {
            finish();
            return;
        }
        update(easing.apply(progress));
    }

    /**
     * Called on every frame while the animation is running, and once with 1
     * when it ends.
     *
     * @param percentage
     *            eased progress, from 0 to 1.
     */
    protected abstract void update(float percentage);

    /**
     * Jumps the animation to its end state. Does nothing if it has already
     * ended.
     */
    public final void finish() {
        if (finished) {
            return;
        }
        finished = true;
        running.remove(this);
        if (running.isEmpty()) {
            timer.stop();
        }
        update(1f);
        onEnd();
    }

    /**
     * Stops the animation where it is, without its end state. Used when a new
     * animation takes over from the current values.
     */
    public final void stop() {
        if (finished) {
            return;
        }
        finished = true;
        running.remove(this);
        if (running.isEmpty()) {
            timer.stop();
        }
    }

    /**
     * Jumps every running animation to its end state, including any that an
     * ending animation starts.
     */
    public static void finishAll() {
        while (!running.isEmpty()) {
            for (final Animation animation : new ArrayList<>(running)) {
                animation.finish();
            }
        }
        timer.stop();
    }

    /**
     * Executed when the animation starts.
     */
    protected void onStart() {
    }

    /**
     * Executed once when the animation ends, after the final
     * {@link #update(float)}.
     */
    protected void onEnd() {
    }

    /**
     * <p>
     * invokeLater.
     * </p>
     * 
     * @param runnable
     *            a {@link java.lang.Runnable} object.
     */
    private static void invokeLater(final Runnable runnable) {
        EventQueue.invokeLater(runnable);
    }

    /**
     * Eases the painted tap angle of a card. The panel's tapped angle is
     * already final, so layout and clicks never wait for the turn.
     *
     * @return the running animation, so a change of target can stop it
     */
    public static Animation tapCard(final CardPanel panel, final double fromAngle, final double toAngle) {
        // A turn reversed part way only has part of the way to go
        final long duration = Math.round(TAP_MILLIS * Math.abs(toAngle - fromAngle) / CardPanel.TAPPED_ANGLE);
        final Animation animation = new Animation(duration, Easing.STANDARD) {
            @Override
            protected void update(final float percentage) {
                panel.setPresentedTappedAngle(fromAngle + (toAngle - fromAngle) * percentage);
                panel.repaint();
            }
        };
        animation.run();
        return animation;
    }

    /**
     * Animate a {@link CardPanel} moving.
     * 
     * @param startX
     *            a int.
     * @param startY
     *            a int.
     * @param startWidth
     *            a int.
     * @param endX
     *            a int.
     * @param endY
     *            a int.
     * @param endWidth
     *            a int.
     * @param animationPanel
     *            a {@link forge.view.arcane.CardPanel} object.
     * @param placeholder
     *            a {@link forge.view.arcane.CardPanel} object.
     * @param layeredPane
     *            a {@link javax.swing.JLayeredPane} object.
     * @param speed
     *            a int.
     */
    public static void moveCard(final int startX, final int startY, final int startWidth, final int endX,
            final int endY, final int endWidth, final CardPanel animationPanel, final CardPanel placeholder,
            final JLayeredPane layeredPane, final int speed) {
        Animation.invokeLater(() -> {
            final int startHeight = Math.round(startWidth * CardPanel.ASPECT_RATIO);
            final int endHeight = Math.round(endWidth * CardPanel.ASPECT_RATIO);

            animationPanel.setCardBounds(startX, startY, startWidth, startHeight);
            animationPanel.setAnimationPanel(true);
            Container parent = animationPanel.getParent();
            if (parent != layeredPane) {
                layeredPane.add(animationPanel);
                layeredPane.setLayer(animationPanel, JLayeredPane.MODAL_LAYER);
            }

            new Animation(speed) {
                @Override
                protected void update(final float percentage) {
                    int currentX = startX + Math.round((endX - startX) * percentage);
                    int currentY = startY + Math.round((endY - startY) * percentage);
                    int currentWidth = startWidth + Math.round((endWidth - startWidth) * percentage);
                    int currentHeight = startHeight + Math.round((endHeight - startHeight) * percentage);
                    animationPanel.setCardBounds(currentX, currentY, currentWidth, currentHeight);
                }

                @Override
                protected void onEnd() {
                    if (placeholder != null) {
                        placeholder.setDisplayEnabled(true);
                        placeholder.setCard(placeholder.getCard());
                    }
                    final Rectangle lastBounds = animationPanel.getBounds();
                    animationPanel.setVisible(false);
                    layeredPane.remove(animationPanel);
                    layeredPane.repaint(lastBounds);
                    if (animationPanel != CardPanel.getDragAnimationPanel()) {
                        animationPanel.dispose();
                    }
                }
            }.run();
        });
    }

    /**
     * Animate a {@link CardPanel} moving.
     * 
     * @param placeholder
     *            a {@link forge.view.arcane.CardPanel} object.
     */
    public static void moveCard(final CardPanel placeholder) {
        Animation.invokeLater(() -> {
            if (placeholder != null) {
                placeholder.setDisplayEnabled(true);
                // placeholder.setImage(imagePanel);
                placeholder.setCard(placeholder.getCard());
            }
        });
    }

}
