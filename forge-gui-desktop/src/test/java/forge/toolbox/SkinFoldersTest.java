package forge.toolbox;

import static org.testng.Assert.assertEquals;
import static org.testng.Assert.assertTrue;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Comparator;
import java.util.List;
import java.util.stream.Stream;

import org.testng.annotations.AfterMethod;
import org.testng.annotations.BeforeMethod;
import org.testng.annotations.Test;

public class SkinFoldersTest {
    private String bundled;
    private String cache;

    private Path root;

    @BeforeMethod
    public void createFolders() throws IOException {
        root = Files.createTempDirectory("skins");
        bundled = mkdir(root.resolve("res")) + File.separator;
        cache = mkdir(root.resolve("cache")) + File.separator;
    }

    @AfterMethod(alwaysRun = true)
    public void deleteFolders() throws IOException {
        try (Stream<Path> paths = Files.walk(root)) {
            paths.sorted(Comparator.reverseOrder()).map(Path::toFile).forEach(File::delete);
        }
    }

    @Test
    public void bundledSkinIsListedAndResolvedFromRes() throws IOException {
        mkdir(Path.of(bundled, "ink"));

        assertEquals(SkinFolders.list(bundled, cache), List.of("ink"));
        assertEquals(SkinFolders.resolve("ink", bundled, cache), bundled + "ink/");
    }

    @Test
    public void cacheSkinIsStillListedAndResolvedFromCache() throws IOException {
        mkdir(Path.of(cache, "darkforge"));

        assertEquals(SkinFolders.list(bundled, cache), List.of("darkforge"));
        assertEquals(SkinFolders.resolve("darkforge", bundled, cache), cache + "darkforge/");
    }

    @Test
    public void bundledSkinHidesCacheSkinOfTheSameName() throws IOException {
        mkdir(Path.of(bundled, "ink"));
        mkdir(Path.of(cache, "Ink"));

        assertEquals(SkinFolders.list(bundled, cache), List.of("ink"));
        assertEquals(SkinFolders.resolve("ink", bundled, cache), bundled + "ink/");
    }

    @Test
    public void filesHiddenFoldersAndDefaultAreNotSkins() throws IOException {
        mkdir(Path.of(bundled, "default"));
        mkdir(Path.of(cache, ".DS_Store"));
        Files.createFile(Path.of(cache, "themes.zip"));

        assertTrue(SkinFolders.list(bundled, cache).isEmpty());
    }

    @Test
    public void skinFileIsUsedWhenPresentAndDefaultOtherwise() throws IOException {
        final String ink = mkdir(Path.of(bundled, "ink")) + File.separator;
        final String def = mkdir(Path.of(bundled, "default")) + File.separator;
        Files.createFile(Path.of(ink, "bg_day.jpg"));

        assertEquals(SkinFolders.fileOrDefault(ink, def, "bg_day.jpg"), ink + "bg_day.jpg");
        assertEquals(SkinFolders.fileOrDefault(ink, def, "bg_night.jpg"), def + "bg_night.jpg");
    }

    private static String mkdir(final Path dir) throws IOException {
        Files.createDirectories(dir);
        return dir.toString();
    }
}
