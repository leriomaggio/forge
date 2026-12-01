package forge.view.arcane;

import java.awt.Color;
import java.awt.Container;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.Point;
import java.awt.Rectangle;
import java.awt.RenderingHints;
import java.awt.geom.RoundRectangle2D;
import java.awt.image.BufferedImage;

import javax.swing.JComponent;
import javax.swing.JLayeredPane;
import javax.swing.SwingUtilities;
import javax.swing.Timer;

import forge.Singletons;
import forge.game.card.CardView;
import forge.localinstance.properties.ForgePreferences.FPref;
import forge.model.FModel;
import forge.screens.match.CMatchUI;
import forge.toolbox.imaging.FImageUtil;

/**
 * An enlarged card shown beside the card under the mouse after a short pause, as on MTGO, so a
 * card can be read without the card preview panel. The pause keeps it from flashing while the
 * mouse sweeps across the battlefield. It never takes the mouse: clicks reach the card below.
 */
public final class HoverZoom extends JComponent {
    private static final long serialVersionUID = 1L;

    private static final int DELAY_MILLIS = 450;
    private static final int HEIGHT = 420;
    private static final int GAP = 12;

    private static final HoverZoom INSTANCE = new HoverZoom();

    private final Timer timer = new Timer(DELAY_MILLIS, e -> reveal());
    private CMatchUI matchUI;
    private CardPanel pending;
    private BufferedImage image;

    private HoverZoom() {
        setOpaque(false);
        timer.setRepeats(false);
    }

    public static boolean isOn() {
        return FModel.getPreferences().getPrefBoolean(FPref.UI_HOVER_ZOOM);
    }

    /** The mouse came onto a card: zoom it after the pause, unless it leaves first. */
    public static void over(final CMatchUI matchUI, final CardPanel panel) {
        if (!isOn() || panel == null) {
            dismiss();
            return;
        }
        INSTANCE.hideNow();
        INSTANCE.matchUI = matchUI;
        INSTANCE.pending = panel;
        INSTANCE.timer.restart();
    }

    /** The mouse left the card, pressed it or started a drag. */
    public static void dismiss() {
        INSTANCE.hideNow();
    }

    @Override
    public boolean contains(final int x, final int y) {
        return false;
    }

    private void hideNow() {
        timer.stop();
        pending = null;
        image = null;
        if (getParent() != null) {
            final Rectangle was = getBounds();
            final Container parent = getParent();
            parent.remove(this);
            parent.repaint(was.x, was.y, was.width, was.height);
        }
    }

    private void reveal() {
        final CardPanel panel = pending;
        if (panel == null || !panel.isShowing() || matchUI == null) {
            return;
        }
        final CardView card = panel.getCard();
        if (card == null || !matchUI.mayView(card)) {
            return;
        }
        final BufferedImage img = FImageUtil.getImage(card.getCurrentState());
        if (img == null) {
            return;
        }
        final JLayeredPane lpn = Singletons.getView().getLpnDocument();
        final int h = Math.min(HEIGHT, lpn.getHeight() - 2 * GAP);
        final int w = Math.round(h * img.getWidth() / (float) img.getHeight());
        final Point at = SwingUtilities.convertPoint(panel, panel.getCardX(), panel.getCardY(), lpn);
        final int cardW = panel.getCardWidth(), cardH = panel.getCardHeight();
        // beside the card, on the side with more room, level with its middle
        int x = at.x + cardW + GAP;
        if (x + w > lpn.getWidth() && at.x - GAP - w >= 0) {
            x = at.x - GAP - w;
        }
        x = Math.max(0, Math.min(x, lpn.getWidth() - w));
        final int y = Math.max(GAP, Math.min(at.y + cardH / 2 - h / 2, lpn.getHeight() - h - GAP));
        image = img;
        if (getParent() != lpn) {
            lpn.add(this, JLayeredPane.POPUP_LAYER);
        }
        setBounds(x, y, w, h);
        repaint();
    }

    @Override
    protected void paintComponent(final Graphics g) {
        if (image == null) {
            return;
        }
        final Graphics2D g2 = (Graphics2D) g.create();
        g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g2.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BICUBIC);
        g2.setRenderingHint(RenderingHints.KEY_RENDERING, RenderingHints.VALUE_RENDER_QUALITY);
        final int w = getWidth(), h = getHeight();
        final float arc = w * 0.09f;
        final RoundRectangle2D shape = new RoundRectangle2D.Float(0, 0, w, h, arc, arc);
        g2.clip(shape);
        g2.drawImage(image, 0, 0, w, h, null);
        g2.setClip(null);
        g2.setColor(new Color(0, 0, 0, 160));
        g2.draw(new RoundRectangle2D.Float(0.5f, 0.5f, w - 1f, h - 1f, arc, arc));
        g2.dispose();
    }
}
