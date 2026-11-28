package forge.toolbox;

import static org.testng.Assert.assertEquals;
import static org.testng.Assert.assertNotEquals;
import static org.testng.Assert.assertNull;
import static org.testng.Assert.assertTrue;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Comparator;
import java.util.List;
import java.util.Random;
import java.util.stream.Stream;

import org.testng.annotations.AfterMethod;
import org.testng.annotations.BeforeMethod;
import org.testng.annotations.Test;

public class MatchBackgroundsTest {
    private Path root;
    private String skin;
    private String defaults;

    @BeforeMethod
    public void createFolders() throws IOException {
        root = Files.createTempDirectory("backgrounds");
        skin = Files.createDirectories(root.resolve("ink")) + File.separator;
        defaults = Files.createDirectories(root.resolve("default")) + File.separator;
        Files.createDirectories(Path.of(skin, MatchBackgrounds.FOLDER));
    }

    @AfterMethod(alwaysRun = true)
    public void deleteFolders() throws IOException {
        try (Stream<Path> paths = Files.walk(root)) {
            paths.sorted(Comparator.reverseOrder()).map(Path::toFile).forEach(File::delete);
        }
    }

    @Test
    public void artworksAreListedInIndexOrderWhenTheirImageExists() throws IOException {
        index("# comment", "bard=John Martin, The Bard", "missing=No image", "abbey=Friedrich, The Abbey");
        touch(MatchBackgrounds.FOLDER + "bard.jpg");
        touch(MatchBackgrounds.FOLDER + "abbey.jpg");

        final List<MatchBackgrounds.Artwork> list = MatchBackgrounds.list(skin);

        assertEquals(list.size(), 2);
        assertEquals(list.get(0).getId(), "bard");
        assertEquals(list.get(0).getLabel(), "John Martin, The Bard");
        assertEquals(list.get(1).getId(), "abbey");
    }

    @Test
    public void skinWithoutIndexHasNoArtworks() {
        assertTrue(MatchBackgrounds.list(skin).isEmpty());
        assertNull(MatchBackgrounds.choose(MatchBackgrounds.list(skin), MatchBackgrounds.RANDOM, null, new Random(1)));
    }

    @Test
    public void preferredArtworkIsChosenAndUnknownIdFallsBackToRandom() throws IOException {
        index("a=A", "b=B", "c=C");
        for (final String id : new String[] {"a", "b", "c"}) {
            touch(MatchBackgrounds.FOLDER + id + ".jpg");
        }
        final List<MatchBackgrounds.Artwork> list = MatchBackgrounds.list(skin);

        assertEquals(MatchBackgrounds.choose(list, "b", list.get(1), new Random(1)).getId(), "b");
        assertTrue(list.contains(MatchBackgrounds.choose(list, "gone", null, new Random(1))));
    }

    @Test
    public void randomPickAvoidsThePreviousArtwork() throws IOException {
        index("a=A", "b=B");
        touch(MatchBackgrounds.FOLDER + "a.jpg");
        touch(MatchBackgrounds.FOLDER + "b.jpg");
        final List<MatchBackgrounds.Artwork> list = MatchBackgrounds.list(skin);

        final Random rng = new Random(7);
        MatchBackgrounds.Artwork previous = list.get(0);
        for (int i = 0; i < 20; i++) {
            final MatchBackgrounds.Artwork next = MatchBackgrounds.choose(list, MatchBackgrounds.RANDOM, previous, rng);
            assertNotEquals(next, previous);
            previous = next;
        }
    }

    @Test
    public void dayAndNightFallBackToTheSkinAndThenToDefault() throws IOException {
        touch(MatchBackgrounds.FOLDER + "a_day.jpg");
        Files.createFile(Path.of(defaults, "bg_night.jpg"));

        assertEquals(MatchBackgrounds.imageFile(skin, defaults, "a", "_day", "bg_day.jpg"), skin + MatchBackgrounds.FOLDER + "a_day.jpg");
        assertEquals(MatchBackgrounds.imageFile(skin, defaults, "a", "_night", "bg_night.jpg"), defaults + "bg_night.jpg");
    }

    private void index(final String... lines) throws IOException {
        Files.write(Path.of(skin, MatchBackgrounds.FOLDER, MatchBackgrounds.INDEX), List.of(lines), StandardCharsets.UTF_8);
    }

    private void touch(final String relative) throws IOException {
        Files.createFile(Path.of(skin, relative));
    }
}
