package forge.view.arcane.motion;

import java.awt.AlphaComposite;
import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.Rectangle;
import java.awt.RenderingHints;
import java.awt.geom.Ellipse2D;

/** An expanding circle, such as the impact of damage on a card. */
final class Ring implements Drawn {
    private final double centerX, centerY;
    private final Color color;

    double radius;
    double alpha = 1;

    Ring(final double centerX, final double centerY, final Color color) {
        this.centerX = centerX;
        this.centerY = centerY;
        this.color = color;
    }

    @Override
    public Rectangle getBounds() {
        final int r = (int) Math.ceil(radius) + 4;
        return new Rectangle((int) Math.floor(centerX) - r, (int) Math.floor(centerY) - r, 2 * r + 1, 2 * r + 1);
    }

    @Override
    public void paint(final Graphics2D g) {
        if (alpha <= 0 || radius <= 0) {
            return;
        }
        final Graphics2D g2d = (Graphics2D) g.create();
        try {
            g2d.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g2d.setComposite(AlphaComposite.SrcOver.derive((float) alpha));
            g2d.setColor(color);
            g2d.setStroke(new BasicStroke(3f));
            g2d.draw(new Ellipse2D.Double(centerX - radius, centerY - radius, 2 * radius, 2 * radius));
        } finally {
            g2d.dispose();
        }
    }
}
