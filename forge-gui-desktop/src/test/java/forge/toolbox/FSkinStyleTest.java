package forge.toolbox;

import static org.testng.Assert.assertEquals;
import static org.testng.Assert.assertFalse;
import static org.testng.Assert.assertNull;
import static org.testng.Assert.assertTrue;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Comparator;
import java.util.List;
import java.util.stream.Stream;

import org.testng.annotations.AfterMethod;
import org.testng.annotations.BeforeMethod;
import org.testng.annotations.Test;

public class FSkinStyleTest {
    private Path root;
    private String skin;

    @BeforeMethod
    public void createFolder() throws IOException {
        root = Files.createTempDirectory("style");
        skin = root + File.separator;
    }

    @AfterMethod(alwaysRun = true)
    public void deleteFolder() throws IOException {
        try (Stream<Path> paths = Files.walk(root)) {
            paths.sorted(Comparator.reverseOrder()).map(Path::toFile).forEach(File::delete);
        }
    }

    @Test
    public void skinWithoutPropertiesIsClassic() {
        FSkinStyle.load(skin);

        assertFalse(FSkinStyle.isModern());
        assertEquals(FSkinStyle.getRadius(20), 20);
    }

    @Test
    public void modernLightSkinReadsItsRadius() throws IOException {
        write("style=modern", "base=light", "radius=10");
        FSkinStyle.load(skin);

        assertTrue(FSkinStyle.isModern());
        assertFalse(FSkinStyle.isDark());
        assertEquals(FSkinStyle.getRadius(20), 10);
    }

    @Test
    public void modernSkinDefaultsToDarkBaseAndRadiusEight() throws IOException {
        write("style=modern", "radius=wide");
        FSkinStyle.load(skin);

        assertTrue(FSkinStyle.isDark());
        assertEquals(FSkinStyle.getRadius(20), 8);
    }

    @Test
    public void boldFontIsSyntheticWhenNotNamedOrMissing() throws IOException {
        FSkinStyle.load(skin);
        assertNull(FSkinStyle.loadBoldFont(skin));

        write("style=modern", "boldFont=font1-bold.ttf");
        FSkinStyle.load(skin);
        assertNull(FSkinStyle.loadBoldFont(skin));
    }

    private void write(final String... lines) throws IOException {
        Files.write(Path.of(skin, FSkinStyle.FILE), List.of(lines), StandardCharsets.UTF_8);
    }
}
