package forge.view.arcane.motion;

import java.awt.Component;
import java.awt.Rectangle;

/** One item on the stack as the stack view shows it, for the {@link MotionStage}. */
public final class StackEntry {
    final int itemId;
    final int cardId;
    final boolean trigger;
    final Component component;
    /** Where the card's thumbnail is drawn, in the component's coordinates. */
    final Rectangle thumbnail;

    public StackEntry(final int itemId, final int cardId, final boolean trigger, final Component component,
            final Rectangle thumbnail) {
        this.itemId = itemId;
        this.cardId = cardId;
        this.trigger = trigger;
        this.component = component;
        this.thumbnail = thumbnail;
    }
}
