package forge.toolbox;

import java.awt.Color;
import java.awt.Font;
import java.awt.Insets;
import java.util.HashMap;
import java.util.Map;

import javax.swing.UIManager;

import com.formdev.flatlaf.FlatDarkLaf;
import com.formdev.flatlaf.FlatLaf;
import com.formdev.flatlaf.FlatLightLaf;

import forge.gui.FThreads;

/**
 * FlatLaf for skins whose skin.properties asks for the modern style. The look and
 * feel is chosen once at startup, like Forge's Metal setup; a later Theme switch
 * re-applies colours, and a switch between classic and modern skins takes effect
 * on the next start.
 */
final class ModernLookAndFeel {
    private static boolean installed;

    private ModernLookAndFeel() { }

    /** Installs FlatLaf's dark or light base before the splash is built, so its progress bar is FlatLaf's. */
    static void installBase() {
        installed = FlatLaf.setup(newLaf());
        if (installed) {
            putShapes();
        }
    }

    static boolean isInstalled() {
        return installed;
    }

    /**
     * Installs FlatLaf again with the loaded skin's colours and font. At startup it also refreshes
     * every window; a later Theme switch does not, as on Metal, because refreshing resets the opaque
     * state Forge's own components keep. Runs on the event thread: the skin loads on a background
     * thread while the splash still paints.
     */
    static void applySkin(final Color text, final Color background, final Color selection, final Color accent, final Font font,
            final boolean refreshWindows) {
        final Map<String, String> colours = new HashMap<>();
        colours.put("@foreground", hex(text));
        colours.put("@background", hex(background));
        colours.put("@selectionBackground", hex(selection));
        colours.put("@selectionForeground", hex(text));
        colours.put("@accentColor", hex(accent));
        FThreads.invokeInEdtAndWait(() -> {
            FlatLaf.setGlobalExtraDefaults(colours);
            FlatLaf.setup(newLaf());
            putShapes();
            UIManager.put("defaultFont", font);
            if (refreshWindows) {
                FlatLaf.updateUI();
            }
        });
    }

    private static FlatLaf newLaf() {
        return FSkinStyle.isDark() ? new FlatDarkLaf() : new FlatLightLaf();
    }

    private static void putShapes() {
        final int radius = FSkinStyle.getRadius(0);
        UIManager.put("Button.arc", radius + 2);
        UIManager.put("Component.arc", radius);
        UIManager.put("TextComponent.arc", radius);
        UIManager.put("ProgressBar.arc", radius);
        UIManager.put("CheckBox.arc", 4);
        UIManager.put("Component.focusWidth", 1);
        UIManager.put("ScrollBar.width", 10);
        UIManager.put("ScrollBar.thumbArc", 999);
        UIManager.put("ScrollBar.thumbInsets", new Insets(2, 2, 2, 2));
        UIManager.put("PopupMenu.borderCornerRadius", radius);
        UIManager.put("MenuItem.selectionArc", Math.max(0, radius - 2));
        UIManager.put("Popup.dropShadowPainted", true);
    }

    private static String hex(final Color c) {
        return String.format("#%02x%02x%02x", c.getRed(), c.getGreen(), c.getBlue());
    }
}
