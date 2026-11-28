package forge.toolbox;

import java.awt.Font;
import java.awt.FontFormatException;
import java.io.File;
import java.io.IOException;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.Properties;

import forge.localinstance.properties.ForgePreferences.FPref;
import forge.model.FModel;
import forge.util.Lang;

/**
 * Style settings a skin can declare in an optional skin.properties file.
 * Skins without the file keep Forge's classic look on the Metal look and feel.
 */
public final class FSkinStyle {
    static final String FILE = "skin.properties";
    private static final int DEFAULT_RADIUS = 8;

    private static boolean modern;
    private static boolean dark = true;
    private static int radius = DEFAULT_RADIUS;
    private static String boldFont;

    private FSkinStyle() { }

    /** Reads the style of the skin in the given folder. */
    static void load(final String skinDir) {
        final Properties props = read(new File(skinDir + FILE));
        modern = "modern".equalsIgnoreCase(props.getProperty("style", "").trim());
        dark = !"light".equalsIgnoreCase(props.getProperty("base", "dark").trim());
        radius = parseRadius(props.getProperty("radius"));
        boldFont = props.getProperty("boldFont");
    }

    /** Whether the skin asks for the modern look: FlatLaf, rounded corners and soft shadows. */
    public static boolean isModern() {
        return modern;
    }

    /** Whether a modern skin is built on a dark base rather than a light one. */
    public static boolean isDark() {
        return dark;
    }

    /** The corner radius of a modern skin, or the given value for a classic skin. */
    public static int getRadius(final int classicRadius) {
        return modern ? radius : classicRadius;
    }

    /**
     * The skin's own bold face, when skin.properties names one that exists and can show
     * the UI language. Otherwise null, and bold text stays synthetic.
     */
    static Font loadBoldFont(final String skinDir) {
        if (boldFont == null || boldFont.trim().isEmpty()) {
            return null;
        }
        final File file = new File(skinDir + boldFont.trim());
        if (!file.isFile()) {
            return null;
        }
        try {
            final Font font = Font.createFont(Font.TRUETYPE_FONT, file);
            final Lang lang = Lang.initInstance(FModel.getPreferences().getPref(FPref.UI_LANGUAGE));
            return font.canDisplay(lang.canDisplayCheck()) ? font : null;
        } catch (final FontFormatException | IOException e) {
            e.printStackTrace();
            return null;
        }
    }

    static Properties read(final File file) {
        final Properties props = new Properties();
        if (file.isFile()) {
            try (Reader reader = Files.newBufferedReader(file.toPath(), StandardCharsets.UTF_8)) {
                props.load(reader);
            } catch (final IOException e) {
                e.printStackTrace();
            }
        }
        return props;
    }

    static int parseRadius(final String value) {
        if (value == null) {
            return DEFAULT_RADIUS;
        }
        try {
            return Math.max(0, Integer.parseInt(value.trim()));
        } catch (final NumberFormatException e) {
            return DEFAULT_RADIUS;
        }
    }
}
