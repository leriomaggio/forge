package forge.toolbox;

import java.io.File;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Finds skin folders. Skins bundled in res/skins come first, then skins the user added to the cache.
 */
final class SkinFolders {
    static final String DEFAULT_SKIN = "default";

    private SkinFolders() {
    }

    /** Folder names of every skin except Default. A bundled skin hides a cache skin of the same name. */
    static List<String> list(final String bundledDir, final String cacheDir) {
        final Map<String, String> names = new LinkedHashMap<>();
        addFolders(names, bundledDir);
        addFolders(names, cacheDir);
        return new ArrayList<>(names.values());
    }

    /** Folder of a skin given its folder name, with a trailing separator. */
    static String resolve(final String folderName, final String bundledDir, final String cacheDir) {
        if (!DEFAULT_SKIN.equalsIgnoreCase(folderName) && new File(bundledDir, folderName).isDirectory()) {
            return bundledDir + folderName + "/";
        }
        return cacheDir + folderName + "/";
    }

    /** Path of a file in the skin folder when the skin has it, otherwise of Default's copy. */
    static String fileOrDefault(final String skinDir, final String defaultDir, final String fileName) {
        return (new File(skinDir + fileName).isFile() ? skinDir : defaultDir) + fileName;
    }

    private static void addFolders(final Map<String, String> names, final String dir) {
        final File[] children = new File(dir).listFiles(File::isDirectory);
        if (children == null) {
            return;
        }
        for (final File child : children) {
            final String name = child.getName();
            if (name.startsWith(".") || DEFAULT_SKIN.equalsIgnoreCase(name)) {
                continue;
            }
            names.putIfAbsent(name.toLowerCase(Locale.ROOT), name);
        }
    }
}
