package forge.screens.testdeck;

import java.lang.ref.WeakReference;

import forge.game.GameType;
import forge.game.GameView;
import forge.gamemodes.gauntlet.GauntletData;
import forge.model.FModel;

/**
 * Remembers the last deck test, so that its games can be told apart from any other game.
 * A single match is recognised by its game, as the tutorial does; a gauntlet by its data.
 */
public final class TestDeckSession {
    private static volatile WeakReference<GameView> currentGame = new WeakReference<>(null);
    private static volatile GauntletData gauntlet;

    private TestDeckSession() {
    }

    static void started() {
        currentGame = new WeakReference<>(null);
        gauntlet = null;
    }

    static void gameStarted(final GameView view) {
        currentGame = new WeakReference<>(view);
    }

    static void gauntletStarted(final GauntletData data) {
        gauntlet = data;
    }

    /** True if {@code view} is a game of the last deck test. */
    public static boolean isTestGame(final GameView view) {
        if (view == null) {
            return false;
        }
        if (currentGame.get() == view) {
            return true;
        }
        final GauntletData data = gauntlet;
        return data != null && data == FModel.getGauntletData()
                && (view.getGameType() == GameType.Gauntlet || view.getGameType() == GameType.CommanderGauntlet);
    }
}
