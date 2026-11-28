package forge.toolbox;

import java.io.File;
import java.io.IOException;
import java.lang.ref.WeakReference;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Random;

import forge.localinstance.properties.ForgeConstants;
import forge.localinstance.properties.ForgePreferences.FPref;
import forge.model.FModel;

/**
 * Match backgrounds a skin can ship in a backgrounds folder. The folder's index
 * file lists each artwork as {@code id=label}, in menu order. Each artwork is
 * {@code id.jpg}, with optional {@code id_day.jpg} and {@code id_night.jpg}.
 * Skins without the folder keep their single match background.
 */
public final class MatchBackgrounds {
    public static final String RANDOM = "random";
    static final String FOLDER = "backgrounds/";
    static final String INDEX = "backgrounds.properties";

    /** One artwork: its match, day and night images share the id. */
    public static final class Artwork {
        private final String id;
        private final String label;

        Artwork(final String id, final String label) {
            this.id = id;
            this.label = label;
        }

        public String getId() { return id; }
        public String getLabel() { return label; }
    }

    private static final Random random = new Random();
    private static String skinDir;
    private static String defaultDir;
    private static List<Artwork> artworks = Collections.emptyList();
    private static Artwork current;
    private static WeakReference<Object> pickedFor = new WeakReference<>(null);

    private MatchBackgrounds() { }

    /** Reads the artworks of a skin that just loaded and picks one. */
    static void load(final String skinDir0, final String defaultDir0) {
        skinDir = skinDir0;
        defaultDir = defaultDir0;
        artworks = list(skinDir0);
        current = null;
        pick();
    }

    public static List<Artwork> getArtworks() {
        return artworks;
    }

    /** Picks a background for a match screen. Showing the same screen again keeps its background. */
    public static void pickFor(final Object matchScreen) {
        if (pickedFor.get() == matchScreen) {
            return;
        }
        pickedFor = new WeakReference<>(matchScreen);
        pick();
    }

    /** Picks a background by the user's preference and puts it in the match, day and night slots. */
    public static void pick() {
        final Artwork artwork = choose(artworks, FModel.getPreferences().getPref(FPref.UI_MATCH_BACKGROUND), current, random);
        if (artwork == null) {
            return;
        }
        current = artwork;
        FSkin.setMatchBackgrounds(
                imageFile(skinDir, defaultDir, artwork.getId(), "", ForgeConstants.MATCH_BG_FILE),
                imageFile(skinDir, defaultDir, artwork.getId(), "_day", ForgeConstants.MATCH_BG_DAY_FILE),
                imageFile(skinDir, defaultDir, artwork.getId(), "_night", ForgeConstants.MATCH_BG_NIGHT_FILE));
    }

    /** Artworks listed in the skin's index whose match image exists, in index order. */
    static List<Artwork> list(final String skinDir) {
        final File index = new File(skinDir + FOLDER + INDEX);
        if (!index.isFile()) {
            return Collections.emptyList();
        }
        final List<String> lines;
        try {
            lines = Files.readAllLines(index.toPath(), StandardCharsets.UTF_8);
        } catch (final IOException e) {
            e.printStackTrace();
            return Collections.emptyList();
        }
        final List<Artwork> result = new ArrayList<>();
        for (final String line : lines) {
            final int eq = line.indexOf('=');
            if (line.startsWith("#") || eq <= 0) {
                continue;
            }
            final String id = line.substring(0, eq).trim();
            if (new File(skinDir + FOLDER + id + ".jpg").isFile()) {
                result.add(new Artwork(id, line.substring(eq + 1).trim()));
            }
        }
        return result;
    }

    /**
     * The artwork the preference names. For "random" or an id this skin doesn't have,
     * a random artwork, other than the previous one when there is a choice.
     */
    static Artwork choose(final List<Artwork> all, final String preferred, final Artwork previous, final Random rng) {
        if (all.isEmpty()) {
            return null;
        }
        for (final Artwork artwork : all) {
            if (artwork.getId().equals(preferred)) {
                return artwork;
            }
        }
        final List<Artwork> pool = new ArrayList<>(all);
        if (pool.size() > 1) {
            pool.remove(previous);
        }
        return pool.get(rng.nextInt(pool.size()));
    }

    /** An artwork's image, or the skin's own background of that kind when the artwork has none. */
    static String imageFile(final String skinDir, final String defaultDir, final String id, final String suffix, final String fallback) {
        final String file = skinDir + FOLDER + id + suffix + ".jpg";
        return new File(file).isFile() ? file : SkinFolders.fileOrDefault(skinDir, defaultDir, fallback);
    }
}
