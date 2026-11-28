package forge.toolbox;

import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.GradientPaint;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.geom.RoundRectangle2D;

/**
 * Shapes the modern skin style paints in place of Forge's classic bevels and gradients:
 * rounded fills, a soft sheen, thin outlines, soft shadows and accent marks.
 */
public final class ModernPaint {
    private ModernPaint() { }

    /** Arc diameter for rounded shapes, from the skin's radius. */
    public static int arc() {
        return FSkinStyle.getRadius(0) * 2;
    }

    /** The skin's accent: the targeting arrow colour at full alpha, or the active colour when a skin leaves it transparent. */
    public static Color accent() {
        final Color arrow = FSkin.getColor(FSkin.Colors.CLR_NORMAL_TARGETING_ARROW).getColor();
        if (arrow.getAlpha() > 0) {
            return new Color(arrow.getRed(), arrow.getGreen(), arrow.getBlue());
        }
        return FSkin.getColor(FSkin.Colors.CLR_ACTIVE).getColor();
    }

    /** A plain rounded fill. */
    public static void fill(final Graphics g, final Color colour, final int x, final int y, final int w, final int h) {
        final Graphics2D g2 = smooth(g);
        g2.setColor(colour);
        g2.fill(new RoundRectangle2D.Float(x, y, w, h, arc(), arc()));
        g2.dispose();
    }

    /** A raised control: rounded, with a soft vertical sheen, a light top edge and a thin outline. Pressed inverts the sheen. */
    public static void raised(final Graphics g, final Color base, final int w, final int h, final boolean pressed) {
        final boolean bright = FSkin.isColorBright(base);
        final Color light = mix(base, Color.WHITE, bright ? 0.45f : 0.10f, base.getAlpha());
        final Color dark = mix(base, Color.BLACK, bright ? 0.04f : 0.12f, base.getAlpha());
        final Graphics2D g2 = smooth(g);
        final RoundRectangle2D shape = new RoundRectangle2D.Float(0.5f, 0.5f, w - 1.5f, h - 1.5f, arc(), arc());
        g2.setPaint(new GradientPaint(0, 0, pressed ? dark : light, 0, h, pressed ? light : dark));
        g2.fill(shape);
        if (!pressed) {
            g2.setColor(new Color(255, 255, 255, bright ? 170 : 28));
            g2.draw(new RoundRectangle2D.Float(1.5f, 1.5f, w - 3.5f, h - 3.5f, arc() - 2, arc() - 2));
        }
        g2.setColor(mix(base, Color.BLACK, bright ? 0.16f : 0.35f, 255));
        g2.draw(shape);
        g2.dispose();
    }

    /** A thin rounded outline. */
    public static void outline(final Graphics g, final Color colour, final int w, final int h) {
        final Graphics2D g2 = smooth(g);
        g2.setColor(colour);
        g2.draw(new RoundRectangle2D.Float(0.5f, 0.5f, w - 1.5f, h - 1.5f, arc(), arc()));
        g2.dispose();
    }

    /** A soft shadow below a rounded shape, from stacked translucent layers offset downwards. */
    public static void shadow(final Graphics g, final int x, final int y, final int w, final int h) {
        final Graphics2D g2 = smooth(g);
        final int[] alphas = {10, 16, 24};
        for (int i = 0; i < alphas.length; i++) {
            final int spread = alphas.length - i;
            g2.setColor(new Color(0, 0, 0, alphas[i]));
            g2.fill(new RoundRectangle2D.Float(x - spread + 1, y - spread + 3, w + 2 * spread - 2, h + 2 * spread - 2,
                    arc() + 2 * spread, arc() + 2 * spread));
        }
        g2.dispose();
    }

    /** A two-pixel accent ring, for keyboard focus. */
    public static void focusRing(final Graphics g, final int w, final int h) {
        final Graphics2D g2 = smooth(g);
        g2.setColor(accent());
        g2.setStroke(new BasicStroke(2f));
        g2.draw(new RoundRectangle2D.Float(1, 1, w - 2.5f, h - 2.5f, arc(), arc()));
        g2.dispose();
    }

    /** A solid accent bar with rounded ends, under the active tab or beside a header. */
    public static void accentBar(final Graphics g, final int x, final int y, final int w, final int h) {
        final Graphics2D g2 = smooth(g);
        final int ends = Math.min(w, h);
        g2.setColor(accent());
        g2.fill(new RoundRectangle2D.Float(x, y, w, h, ends, ends));
        g2.dispose();
    }

    private static Graphics2D smooth(final Graphics g) {
        final Graphics2D g2 = (Graphics2D) g.create();
        g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g2.setRenderingHint(RenderingHints.KEY_STROKE_CONTROL, RenderingHints.VALUE_STROKE_PURE);
        return g2;
    }

    private static Color mix(final Color from, final Color to, final float amount, final int alpha) {
        return new Color(
                Math.round(from.getRed() + (to.getRed() - from.getRed()) * amount),
                Math.round(from.getGreen() + (to.getGreen() - from.getGreen()) * amount),
                Math.round(from.getBlue() + (to.getBlue() - from.getBlue()) * amount),
                alpha);
    }
}
