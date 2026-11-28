package forge.view.arcane.motion;

import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.Rectangle;
import java.awt.event.ComponentAdapter;
import java.awt.event.ComponentEvent;
import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;

import javax.swing.JComponent;
import javax.swing.JLayeredPane;

import forge.gui.FThreads;
import forge.view.FView;

/**
 * A transparent layer over the whole window that draws cards while they move
 * between places. It never takes mouse input, and it repaints only the areas
 * its sprites cover.
 */
@SuppressWarnings("serial")
public final class MotionLayer extends JComponent {
    private static MotionLayer instance;

    private final List<Sprite> sprites = new ArrayList<>();
    private final Map<Sprite, Rectangle> paintedBounds = new IdentityHashMap<>();

    private MotionLayer() {
        setOpaque(false);
    }

    /** @return the layer, added to the main window the first time it is needed */
    static MotionLayer get() {
        FThreads.assertExecutedByEdt(true);
        if (instance == null) {
            instance = new MotionLayer();
            final JLayeredPane pane = FView.SINGLETON_INSTANCE.getFrame().getLayeredPane();
            pane.add(instance, JLayeredPane.PALETTE_LAYER);
            instance.setBounds(0, 0, pane.getWidth(), pane.getHeight());
            pane.addComponentListener(new ComponentAdapter() {
                @Override
                public void componentResized(final ComponentEvent e) {
                    instance.setBounds(0, 0, pane.getWidth(), pane.getHeight());
                }
            });
        }
        return instance;
    }

    void add(final Sprite sprite) {
        sprites.add(sprite);
        changed(sprite);
    }

    void remove(final Sprite sprite) {
        sprites.remove(sprite);
        final Rectangle last = paintedBounds.remove(sprite);
        if (last != null) {
            repaint(last);
        }
    }

    /** Repaints where the sprite was and where it is now. */
    void changed(final Sprite sprite) {
        final Rectangle now = sprite.getBounds();
        final Rectangle last = paintedBounds.put(sprite, now);
        repaint(last == null ? now : last.union(now));
    }

    @Override
    public boolean contains(final int x, final int y) {
        return false; // clicks go to whatever is underneath
    }

    @Override
    protected void paintComponent(final Graphics g) {
        for (final Sprite sprite : sprites) {
            sprite.paint((Graphics2D) g);
        }
    }
}
