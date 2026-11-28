package forge.view.arcane.motion;

import java.awt.AlphaComposite;
import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.Rectangle;
import java.awt.RenderingHints;
import java.awt.geom.Rectangle2D;
import java.awt.geom.RoundRectangle2D;

/** A ring drawn around a component, such as a zone count that just changed. */
final class Pulse implements Drawn {
    private final Rectangle2D rect;
    private final Color color;

    double scale = 1;
    double alpha = 1;

    Pulse(final Rectangle2D rect, final Color color) {
        this.rect = rect;
        this.color = color;
    }

    @Override
    public Rectangle getBounds() {
        final Rectangle bounds = shape().getBounds();
        bounds.grow(3, 3);
        return bounds;
    }

    @Override
    public void paint(final Graphics2D g) {
        if (alpha <= 0) {
            return;
        }
        final Graphics2D g2d = (Graphics2D) g.create();
        try {
            g2d.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            final RoundRectangle2D shape = shape();
            g2d.setColor(color);
            g2d.setComposite(AlphaComposite.SrcOver.derive((float) (0.25 * alpha)));
            g2d.fill(shape);
            g2d.setComposite(AlphaComposite.SrcOver.derive((float) alpha));
            g2d.setStroke(new BasicStroke(2f));
            g2d.draw(shape);
        } finally {
            g2d.dispose();
        }
    }

    private RoundRectangle2D shape() {
        final double w = rect.getWidth() * scale;
        final double h = rect.getHeight() * scale;
        final double arc = Math.min(w, h) / 2;
        return new RoundRectangle2D.Double(rect.getCenterX() - w / 2, rect.getCenterY() - h / 2, w, h, arc, arc);
    }
}
