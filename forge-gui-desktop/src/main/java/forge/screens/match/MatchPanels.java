package forge.screens.match;

import java.util.LinkedHashSet;
import java.util.Set;

import forge.Singletons;
import forge.gui.framework.DragCell;
import forge.gui.framework.EDocID;
import forge.gui.framework.FScreen;
import forge.gui.framework.ICDoc;
import forge.gui.framework.IVDoc;
import forge.gui.framework.SLayoutIO;
import forge.gui.framework.SRearrangingUtil;
import forge.localinstance.properties.ForgePreferences;
import forge.localinstance.properties.ForgePreferences.FPref;
import forge.model.FModel;
import forge.util.Localizer;
import forge.view.FView;

/**
 * The match panels a player can show or hide, from Layout > Panels in a match or from the Game
 * Layout preferences. A hidden panel leaves the layout and stays hidden in later matches; shown
 * again, it comes back as a tab beside the stack, the prompt or the log.
 */
public final class MatchPanels {
    public enum Panel {
        PHASES("lblPanelPhases", EDocID.REPORT_PHASES),
        CARD_PREVIEW("lblPanelCardPreview", EDocID.CARD_PICTURE, EDocID.CARD_DETAIL),
        LOG("lblPanelLog", EDocID.REPORT_LOG),
        COMBAT("lblPanelCombat", EDocID.REPORT_COMBAT),
        DEPENDENCIES("lblPanelDependencies", EDocID.REPORT_DEPENDENCIES),
        DOCK("lblPanelDock", EDocID.BUTTON_DOCK);

        private final String label;
        private final EDocID[] docs;

        Panel(final String label0, final EDocID... docs0) {
            label = label0;
            docs = docs0;
        }

        public String getLabel() {
            return Localizer.getInstance().getMessage(label);
        }

        /** What the panel holds, for tooltips. */
        public String getTip() {
            return Localizer.getInstance().getMessage(label + "Tip");
        }
    }

    private MatchPanels() { }

    public static boolean isShown(final Panel panel) {
        if (panel == Panel.DOCK) {
            return FModel.getPreferences().getPrefBoolean(FPref.UI_SHOW_DOCK);
        }
        return !hidden().contains(panel.name());
    }

    /** Remembers the choice for later matches, and applies it now when a match is on screen. */
    public static void setShown(final Panel panel, final boolean shown) {
        final ForgePreferences prefs = FModel.getPreferences();
        if (panel == Panel.DOCK) {
            prefs.setPref(FPref.UI_SHOW_DOCK, shown);
        } else {
            final Set<String> hidden = hidden();
            if (shown) {
                hidden.remove(panel.name());
            } else {
                hidden.add(panel.name());
            }
            prefs.setPref(FPref.UI_HIDDEN_MATCH_PANELS, String.join(",", hidden));
        }
        prefs.save();
        // Other screens share these documents' ids, so only a match on screen is changed now
        final FScreen screen = Singletons.getControl().getCurrentScreen();
        if (screen != null && screen.isMatchScreen() && apply(panel, true)) {
            SLayoutIO.saveLayout(null);
        }
    }

    /** Puts every optional panel where its setting says. Called when a match is laid out. */
    public static void applyAll() {
        for (final Panel panel : Panel.values()) {
            apply(panel, false);
        }
    }

    /** The cell new tabs go to: the stack's, or the prompt's when the stack has none. */
    public static DragCell homeCell() {
        final DragCell stack = cellOf(EDocID.REPORT_STACK);
        return stack != null ? stack : cellOf(EDocID.REPORT_MESSAGE);
    }

    private static DragCell cellOf(final EDocID doc) {
        final IVDoc<? extends ICDoc> view = doc.getDoc();
        return view == null ? null : view.getParentCell();
    }

    // Where a panel shown again goes: the dock beside the prompt, the card preview beside the log
    private static DragCell homeFor(final Panel panel) {
        if (panel == Panel.DOCK) {
            return cellOf(EDocID.REPORT_MESSAGE);
        }
        if (panel == Panel.CARD_PREVIEW && cellOf(EDocID.REPORT_LOG) != null) {
            return cellOf(EDocID.REPORT_LOG);
        }
        return homeCell();
    }

    // Whether the layout changed. A panel shown again is selected only when the player asked for it.
    private static boolean apply(final Panel panel, final boolean select) {
        boolean changed = false;
        final boolean shown = isShown(panel);
        for (final EDocID doc : panel.docs) {
            final IVDoc<? extends ICDoc> view = doc.getDoc();
            if (view == null) {
                continue;
            }
            final DragCell parent = view.getParentCell();
            if (!shown && parent != null) {
                parent.removeDoc(view);
                view.setParentCell(null);
                if (parent.getDocs().isEmpty()) {
                    SRearrangingUtil.fillGap(parent);
                    FView.SINGLETON_INSTANCE.removeDragCell(parent);
                } else {
                    parent.setSelected(parent.getDocs().get(0));
                }
                changed = true;
            } else if (shown && parent == null) {
                final DragCell home = homeFor(panel);
                if (home != null) {
                    final IVDoc<? extends ICDoc> showing = home.getSelected();
                    home.addDoc(view);
                    if (showing != null && !select) {
                        home.setSelected(showing);
                    }
                    changed = true;
                }
            }
        }
        return changed;
    }

    private static Set<String> hidden() {
        final Set<String> names = new LinkedHashSet<>();
        for (final String name : FModel.getPreferences().getPref(FPref.UI_HIDDEN_MATCH_PANELS).split(",")) {
            if (!name.trim().isEmpty()) {
                names.add(name.trim());
            }
        }
        return names;
    }
}
