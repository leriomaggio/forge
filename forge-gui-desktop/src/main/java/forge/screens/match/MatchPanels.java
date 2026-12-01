package forge.screens.match;

import java.util.LinkedHashSet;
import java.util.Set;

import forge.gui.framework.DragCell;
import forge.gui.framework.EDocID;
import forge.gui.framework.ICDoc;
import forge.gui.framework.IVDoc;
import forge.gui.framework.SLayoutIO;
import forge.gui.framework.SRearrangingUtil;
import forge.localinstance.properties.ForgePreferences;
import forge.localinstance.properties.ForgePreferences.FPref;
import forge.model.FModel;
import forge.view.FView;

/**
 * The match panels a player can show or hide from Layout > Panels. A hidden panel leaves the
 * layout and stays hidden in later matches; shown again, it comes back as a tab beside the stack.
 */
public final class MatchPanels {
    public static final EDocID[] OPTIONAL = {
            EDocID.REPORT_PHASES, EDocID.REPORT_COMBAT, EDocID.REPORT_LOG,
            EDocID.REPORT_DEPENDENCIES, EDocID.BUTTON_DOCK };

    private MatchPanels() { }

    public static boolean isShown(final EDocID doc) {
        if (doc == EDocID.BUTTON_DOCK) {
            return FModel.getPreferences().getPrefBoolean(FPref.UI_SHOW_DOCK);
        }
        return !hidden().contains(doc.name());
    }

    /** Shows or hides the panel now, and remembers the choice for later matches. */
    public static void setShown(final EDocID doc, final boolean shown) {
        final ForgePreferences prefs = FModel.getPreferences();
        if (doc == EDocID.BUTTON_DOCK) {
            prefs.setPref(FPref.UI_SHOW_DOCK, shown);
        } else {
            final Set<String> hidden = hidden();
            if (shown) {
                hidden.remove(doc.name());
            } else {
                hidden.add(doc.name());
            }
            prefs.setPref(FPref.UI_HIDDEN_MATCH_PANELS, String.join(",", hidden));
        }
        prefs.save();
        if (apply(doc)) {
            SLayoutIO.saveLayout(null);
        }
    }

    /** Puts every optional panel where its setting says. Called when a match is laid out. */
    public static void applyAll() {
        for (final EDocID doc : OPTIONAL) {
            apply(doc);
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

    // Whether the layout changed
    private static boolean apply(final EDocID doc) {
        final IVDoc<? extends ICDoc> view = doc.getDoc();
        if (view == null) {
            return false;
        }
        final DragCell parent = view.getParentCell();
        if (!isShown(doc) && parent != null) {
            parent.removeDoc(view);
            view.setParentCell(null);
            if (parent.getDocs().isEmpty()) {
                SRearrangingUtil.fillGap(parent);
                FView.SINGLETON_INSTANCE.removeDragCell(parent);
            } else {
                parent.setSelected(parent.getDocs().get(0));
            }
            return true;
        }
        if (isShown(doc) && parent == null) {
            final DragCell home = doc == EDocID.BUTTON_DOCK ? cellOf(EDocID.REPORT_MESSAGE) : homeCell();
            if (home != null) {
                // added beside what the cell shows, without taking its place
                final IVDoc<? extends ICDoc> showing = home.getSelected();
                home.addDoc(view);
                if (showing != null) {
                    home.setSelected(showing);
                }
                return true;
            }
        }
        return false;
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
