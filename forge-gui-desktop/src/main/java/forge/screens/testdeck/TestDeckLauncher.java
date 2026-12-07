package forge.screens.testdeck;

import java.io.File;
import java.util.ArrayList;
import java.util.Collections;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;

import javax.swing.SwingUtilities;

import forge.deck.Deck;
import forge.deck.DeckType;
import forge.game.GameRules;
import forge.game.GameType;
import forge.game.player.RegisteredPlayer;
import forge.gamemodes.gauntlet.GauntletData;
import forge.gamemodes.gauntlet.GauntletIO;
import forge.gamemodes.gauntlet.GauntletUtil;
import forge.gamemodes.match.HostedMatch;
import forge.gui.GuiBase;
import forge.gui.SOverlayUtils;
import forge.player.GamePlayerUtil;
import forge.toolbox.FOptionPane;
import forge.util.Localizer;
import forge.util.MyRandom;

/**
 * Starts a deck test: one match against a chosen or random opponent, or a quick gauntlet.
 * Constructed decks use the quick gauntlet and its deck sources, Commander decks the commander ones.
 */
public final class TestDeckLauncher {
    /** Every test gauntlet is saved under this name, after the gauntlet prefix, replacing the last one. */
    private static final String SAVE_SLOT = "Test";

    private TestDeckLauncher() {
    }

    /** Starts a test of {@code deck} played as {@code format}. Must be called on the UI thread. */
    public static void start(final Deck deck, final GameType format, final TestDeckSettings settings) {
        if (settings.mode() == TestDeckSettings.Mode.GAUNTLET
                && format != GameType.Constructed && format != GameType.Commander) {
            throw new IllegalArgumentException("No gauntlet for " + format);
        }
        // the match keeps its own copy, so editing the deck while it is played changes nothing
        final Deck testDeck = new Deck(deck);

        Deck opponentDeck = null;
        if (settings.mode() == TestDeckSettings.Mode.ONE_OPPONENT) {
            opponentDeck = settings.opponentDeck() != null ? settings.opponentDeck() : randomOpponent(format, settings.sources());
            if (opponentDeck == null) {
                showNoOpponent();
                return;
            }
        }

        SwingUtilities.invokeLater(() -> {
            SOverlayUtils.startGameOverlay();
            SOverlayUtils.showOverlay();
        });
        try {
            TestDeckSession.started();
            if (opponentDeck != null) {
                startMatch(testDeck, opponentDeck, format, settings.gamesPerMatch());
            } else {
                startGauntlet(testDeck, format, settings);
            }
        } finally {
            SwingUtilities.invokeLater(SOverlayUtils::hideOverlay);
        }
    }

    private static Deck randomOpponent(final GameType format, final List<DeckType> sources) {
        final List<DeckType> order = new ArrayList<>(sources);
        Collections.shuffle(order, MyRandom.getRandom());
        for (final DeckType type : order) {
            final GauntletUtil.Opponent opponent = format == GameType.Constructed
                    ? GauntletUtil.createQuickOpponent(type, null)
                    : GauntletUtil.createCommanderOpponent(type);
            if (opponent != null) {
                return opponent.deck();
            }
        }
        return null;
    }

    private static void startMatch(final Deck deck, final Deck opponentDeck, final GameType format, final int gamesPerMatch) {
        final Set<GameType> variants = format == GameType.Constructed ? EnumSet.noneOf(GameType.class) : EnumSet.of(format);
        final RegisteredPlayer human = RegisteredPlayer.forVariants(2, variants, deck, null, false, null, null)
                .setPlayer(GamePlayerUtil.getGuiPlayer());
        final RegisteredPlayer ai = RegisteredPlayer.forVariants(2, variants, opponentDeck, null, false, null, null)
                .setPlayer(GamePlayerUtil.createAiPlayer());
        final List<RegisteredPlayer> players = new ArrayList<>();
        players.add(human);
        players.add(ai);

        final GameRules rules = HostedMatch.getDefaultRules(GameType.Constructed);
        rules.setGamesPerMatch(gamesPerMatch);
        final HostedMatch match = GuiBase.getInterface().hostMatch();
        match.setStartGameHook(() -> TestDeckSession.gameStarted(match.getGame().getView()));
        match.startMatch(rules, variants, players, human, GuiBase.getInterface().getNewGuiGame());
    }

    private static void startGauntlet(final Deck deck, final GameType format, final TestDeckSettings settings) {
        final boolean commander = format == GameType.Commander;
        final GauntletData gauntlet = commander
                ? GauntletUtil.createCommanderGauntlet(deck, settings.opponents(), settings.sources(), null)
                : GauntletUtil.createQuickGauntlet(deck, settings.opponents(), settings.sources(), null);
        if (gauntlet.getDecks().isEmpty()) {
            GauntletIO.getGauntletFile(gauntlet).delete();
            showNoOpponent();
            return;
        }
        useSaveSlot(gauntlet, commander ? GauntletIO.PREFIX_COMMANDER : GauntletIO.PREFIX_QUICK);
        TestDeckSession.gauntletStarted(gauntlet);

        final Deck firstOpponent = gauntlet.getDecks().get(gauntlet.getCompleted());
        final RegisteredPlayer human = (commander ? RegisteredPlayer.forCommander(deck) : new RegisteredPlayer(deck))
                .setPlayer(GamePlayerUtil.getGuiPlayer());
        final RegisteredPlayer ai = (commander ? RegisteredPlayer.forCommander(firstOpponent) : new RegisteredPlayer(firstOpponent))
                .setPlayer(GamePlayerUtil.createAiPlayer());
        final List<RegisteredPlayer> players = new ArrayList<>();
        players.add(human);
        players.add(ai);
        gauntlet.startRound(players, human);
    }

    /** Moves the gauntlet's save onto the test slot, so tests do not pile up numbered saves. */
    private static void useSaveSlot(final GauntletData gauntlet, final String prefix) {
        final String slot = prefix + SAVE_SLOT;
        final File previous = GauntletIO.getGauntletFile(slot);
        // renaming onto an existing file fails on Windows, so the old test goes first
        if (previous.exists() && !previous.delete()) {
            return;
        }
        gauntlet.rename(slot);
    }

    private static void showNoOpponent() {
        final Localizer localizer = Localizer.getInstance();
        FOptionPane.showErrorDialog(localizer.getMessage("lblTestDeckNoOpponent"), localizer.getMessage("lblTestDeck"));
    }
}
