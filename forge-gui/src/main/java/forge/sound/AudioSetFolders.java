package forge.sound;

import java.io.File;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * Finds sound and music sets. A set is a folder in a user directory, or a folder bundled in res/audio
 * that has the requested sub folder, for example res/audio/grimoire/sound/.
 */
final class AudioSetFolders {
    static final String DEFAULT_SET = "Default";

    private AudioSetFolders() {
    }

    /** Names of every set for subPath, sorted, with Default first. */
    static List<String> list(final String subPath, final String bundledDir, final String... userDirs) {
        final Set<String> found = new HashSet<>();
        for (final String dir : userDirs) {
            final File[] files = new File(dir + subPath).listFiles(File::isDirectory);
            if (files != null) {
                for (final File f : files) {
                    found.add(f.getName());
                }
            }
        }
        final File[] bundled = new File(bundledDir).listFiles(d -> new File(d, subPath).isDirectory());
        if (bundled != null) {
            for (final File f : bundled) {
                found.add(f.getName());
            }
        }
        found.remove(DEFAULT_SET);
        final List<String> sets = new ArrayList<>(found);
        Collections.sort(sets);
        sets.add(0, DEFAULT_SET);
        return sets;
    }
}
