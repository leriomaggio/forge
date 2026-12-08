package forge.screens.testdeck;

import java.lang.ref.WeakReference;

import forge.deck.Deck;
import forge.game.GameType;
import forge.game.GameView;
import forge.gamemodes.gauntlet.GauntletData;
import forge.gui.framework.FScreen;
import forge.model.FModel;
import forge.screens.match.CMatchUI;
import forge.util.Localizer;

/**
 * Remembers the last deck test, so that its games can be told apart from any other game, the test can be run
 * again, and its end screen can go back where the test was started. A single match is recognised by its game,
 * as the tutorial does; a gauntlet by its data.
 */
public final class TestDeckSession {
    /**
     * Where a test goes back to when its match ends.
     *
     * @param labelKey the label of the end screen's button that goes back
     * @param action what going back does
     */
    public record ReturnTarget(String labelKey, Runnable action) { }

    private static volatile Deck deck;
    private static volatile TestDeckFormat format;
    private static volatile TestDeckSettings settings;
    private static volatile ReturnTarget returnTarget;
    private static volatile boolean devMode = true;
    private static volatile WeakReference<GameView> currentGame = new WeakReference<>(null);
    private static volatile GauntletData gauntlet;

    private TestDeckSession() {
    }

    static void started(final Deck deck0, final TestDeckFormat format0, final TestDeckSettings settings0,
            final ReturnTarget returnTarget0) {
        deck = deck0;
        format = format0;
        settings = settings0;
        returnTarget = returnTarget0;
        // a lobby may have turned Developer Mode off for this test, and Test Again keeps that
        devMode = CMatchUI.isDevModeForNextMatch();
        currentGame = new WeakReference<>(null);
        gauntlet = null;
    }

    static void gameStarted(final GameView view) {
        currentGame = new WeakReference<>(view);
    }

    static void gauntletStarted(final GauntletData data) {
        gauntlet = data;
    }

    /** True if {@code view} is a game of the last deck test, a single match or a gauntlet. */
    public static boolean isTestGame(final GameView view) {
        if (isTestMatch(view)) {
            return true;
        }
        final GauntletData data = gauntlet;
        return view != null && data != null && data == FModel.getGauntletData()
                && (view.getGameType() == GameType.Gauntlet || view.getGameType() == GameType.CommanderGauntlet);
    }

    /** True if {@code screen} is the match screen of a game of the last deck test. */
    public static boolean isTestScreen(final FScreen screen) {
        return screen != null && screen.isMatchScreen() && screen.getController() instanceof CMatchUI matchUI
                && isTestGame(matchUI.getGameView());
    }

    /** True if {@code view} is a game of the last deck test's single match. */
    public static boolean isTestMatch(final GameView view) {
        return view != null && currentGame.get() == view;
    }

    /** The label of the end screen's button that goes back where the test was started. */
    public static String returnLabel() {
        return Localizer.getInstance().getMessage(returnTarget.labelKey());
    }

    /** Goes back where the last test was started. */
    public static void returnFromTest() {
        returnTarget.action().run();
    }

    /** Runs the last test again with the same choices; a random opponent is drawn again. */
    public static void testAgain() {
        CMatchUI.setDevModeForNextMatch(devMode);
        try {
            TestDeckLauncher.start(deck, format, settings, returnTarget);
        } finally {
            CMatchUI.setDevModeForNextMatch(true);
        }
    }
}
