package forge.gui.framework;

import javax.swing.JPopupMenu;

/**
 * A document with an options menu. Its cell shows a "⋯" button in the tab
 * header that opens the menu, and a right-click on the panel opens the same
 * menu, so right-click is a shortcut for something the player can also see.
 */
public interface IOptionsDoc {
    /** @return the options for the document as it stands, or null when it has none right now */
    JPopupMenu getOptionsMenu();
}
