package forge.view.arcane.motion;

import java.awt.AlphaComposite;
import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.Rectangle;
import java.awt.RenderingHints;
import java.awt.geom.AffineTransform;
import java.awt.geom.Rectangle2D;
import java.awt.geom.RoundRectangle2D;
import java.awt.image.BufferedImage;

import forge.view.arcane.CardPanel;

/**
 * A card image drawn by the {@link MotionLayer}, in layer coordinates. Its
 * values are set by an animation and read only by paint.
 */
final class Sprite implements Drawn {
    private BufferedImage image;

    double x, y, width, height;
    /** Rotation about the same pivot a tapped card uses. */
    double angle;
    double alpha = 1;
    /** Strength of a white wash over the card, from 0 to 1, for brightness. */
    double glow;
    /** Strength of a black wash over the card, from 0 to 1, for darkness. */
    double shade;
    /** How far the card is drained of colour, from 0 to 1. */
    double gray;
    private BufferedImage grayImage;

    Sprite(final BufferedImage image) {
        this.image = image;
    }

    /** Shows another image in the same place, such as a card turning face down. */
    void setImage(final BufferedImage image0) {
        image = image0;
        grayImage = null;
    }

    void setCardRect(final Rectangle2D rect, final double scale) {
        width = rect.getWidth() * scale;
        height = rect.getHeight() * scale;
        x = rect.getCenterX() - width / 2;
        y = rect.getCenterY() - height / 2;
    }

    @Override
    public Rectangle getBounds() {
        final Rectangle bounds = transform().createTransformedShape(
                new Rectangle2D.Double(x, y, width, height)).getBounds();
        bounds.grow(2, 2);
        return bounds;
    }

    @Override
    public void paint(final Graphics2D g) {
        if (alpha <= 0 || width < 1 || height < 1) {
            return;
        }
        final Graphics2D g2d = (Graphics2D) g.create();
        try {
            g2d.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g2d.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
            g2d.transform(transform());
            if (alpha < 1) {
                g2d.setComposite(AlphaComposite.SrcOver.derive((float) alpha));
            }
            g2d.drawImage(image, (int) Math.round(x), (int) Math.round(y),
                    (int) Math.round(width), (int) Math.round(height), null);
            if (gray > 0) {
                g2d.setComposite(AlphaComposite.SrcOver.derive((float) (alpha * Math.min(1, gray))));
                g2d.drawImage(grayImage(), (int) Math.round(x), (int) Math.round(y),
                        (int) Math.round(width), (int) Math.round(height), null);
            }
            wash(g2d, Color.WHITE, glow);
            wash(g2d, Color.BLACK, shade);
        } finally {
            g2d.dispose();
        }
    }

    // The image in shades of grey, keeping its transparency, made once when first needed
    private BufferedImage grayImage() {
        if (grayImage == null) {
            final int w = image.getWidth(), h = image.getHeight();
            grayImage = new BufferedImage(w, h, BufferedImage.TYPE_INT_ARGB);
            final int[] row = new int[w];
            for (int py = 0; py < h; py++) {
                image.getRGB(0, py, w, 1, row, 0, w);
                for (int px = 0; px < w; px++) {
                    final int argb = row[px];
                    final int luma = (int) (0.299 * ((argb >> 16) & 0xff) + 0.587 * ((argb >> 8) & 0xff)
                            + 0.114 * (argb & 0xff));
                    row[px] = (argb & 0xff000000) | (luma << 16) | (luma << 8) | luma;
                }
                grayImage.setRGB(0, py, w, 1, row, 0, w);
            }
        }
        return grayImage;
    }

    private void wash(final Graphics2D g2d, final Color color, final double strength) {
        if (strength <= 0) {
            return;
        }
        final double arc = width * CardPanel.ROUNDED_CORNER_SIZE;
        g2d.setComposite(AlphaComposite.SrcOver.derive((float) (alpha * Math.min(1, strength))));
        g2d.setColor(color);
        g2d.fill(new RoundRectangle2D.Double(x, y, width, height, arc, arc));
    }

    private AffineTransform transform() {
        if (angle == 0) {
            return new AffineTransform();
        }
        return AffineTransform.getRotateInstance(angle, x + width / 2, y + height - width / 2);
    }
}
