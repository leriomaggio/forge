package forge.sound;

import static org.testng.Assert.assertEquals;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.util.Arrays;
import java.util.Comparator;

import org.testng.annotations.AfterMethod;
import org.testng.annotations.BeforeMethod;
import org.testng.annotations.Test;

public class AudioSetFoldersTest {
    private File root;

    @BeforeMethod
    public void setUp() throws IOException {
        root = Files.createTempDirectory("audiosets").toFile();
    }

    @AfterMethod
    public void tearDown() throws IOException {
        try (var paths = Files.walk(root.toPath())) {
            paths.sorted(Comparator.reverseOrder()).map(java.nio.file.Path::toFile).forEach(File::delete);
        }
    }

    private String dir(final String path) {
        final File f = new File(root, path);
        f.mkdirs();
        return f.getPath() + File.separator;
    }

    @Test
    public void bundledSetIsListedOnlyForTheKindItShips() {
        final String bundled = dir("res/audio");
        dir("res/audio/grimoire/sound");
        final String custom = dir("custom");
        dir("custom/music/Mine/match");

        assertEquals(AudioSetFolders.list("sound/", bundled, custom), Arrays.asList("Default", "grimoire"));
        assertEquals(AudioSetFolders.list("music/", bundled, custom), Arrays.asList("Default", "Mine"));
    }

    @Test
    public void userSetWithTheSameNameIsListedOnce() {
        final String bundled = dir("res/audio");
        dir("res/audio/grimoire/sound");
        final String custom = dir("custom");
        dir("custom/sound/grimoire");
        dir("custom/sound/Default");

        assertEquals(AudioSetFolders.list("sound/", bundled, custom), Arrays.asList("Default", "grimoire"));
    }
}
