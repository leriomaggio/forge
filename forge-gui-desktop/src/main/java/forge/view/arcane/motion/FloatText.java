package forge.view.arcane.motion;

import java.awt.AlphaComposite;
import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Font;
import java.awt.Graphics2D;
import java.awt.Rectangle;
import java.awt.RenderingHints;
import java.awt.Shape;
import java.awt.font.FontRenderContext;
import java.awt.font.TextLayout;
import java.awt.geom.AffineTransform;

/** An outlined number, such as damage or a change of life, drawn centred on a point. */
final class FloatText implements Drawn {
    private static final FontRenderContext FRC = new FontRenderContext(null, true, true);

    private final Shape outline;
    private final Color color;

    double centerX, centerY;
    double alpha = 1;

    FloatText(final String text, final float size, final Color color) {
        final TextLayout layout = new TextLayout(text, new Font(Font.SANS_SERIF, Font.BOLD, Math.round(size)), FRC);
        final Rectangle textBounds = layout.getOutline(null).getBounds();
        // The shape is centred on the origin, so moving it is a translation
        outline = layout.getOutline(AffineTransform.getTranslateInstance(
                -textBounds.getCenterX(), -textBounds.getCenterY()));
        this.color = color;
    }

    @Override
    public Rectangle getBounds() {
        final Rectangle bounds = placed().getBounds();
        bounds.grow(4, 4);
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
            g2d.setComposite(AlphaComposite.SrcOver.derive((float) alpha));
            final Shape shape = placed();
            g2d.setColor(Color.BLACK);
            g2d.setStroke(new BasicStroke(3f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
            g2d.draw(shape);
            g2d.setColor(color);
            g2d.fill(shape);
        } finally {
            g2d.dispose();
        }
    }

    private Shape placed() {
        return AffineTransform.getTranslateInstance(centerX, centerY).createTransformedShape(outline);
    }
}
