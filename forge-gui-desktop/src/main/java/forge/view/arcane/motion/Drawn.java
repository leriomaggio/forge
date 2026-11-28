package forge.view.arcane.motion;

import java.awt.Graphics2D;
import java.awt.Rectangle;

/** Something the {@link MotionLayer} draws, in layer coordinates. */
interface Drawn {
    Rectangle getBounds();

    void paint(Graphics2D g);
}
