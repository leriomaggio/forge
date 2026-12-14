package forge.screens.testdeck;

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
import forge.model.FModel;
import forge.player.GamePlayerUtil;
import forge.toolbox.FOptionPane;
import forge.util.Localizer;
import forge.util.MyRandom;

/**
 * Starts a deck test: one match against a chosen or random opponent, or a gauntlet of random opponents.
 * Opponents are drawn as {@link TestDeckFormat} says, so they match the format the deck is tested as.
 */
public final class TestDeckLauncher {
    /** Every test gauntlet is saved under this name, after the gauntlet prefix, replacing the last one. */
    private static final String SAVE_SLOT = "Test";

    private TestDeckLauncher() {
    }

    /**
     * Starts a test of {@code deck} played as {@code format}, whose end screen goes back to {@code returnTarget}.
     * Must be called on the UI thread.
     */
    public static void start(final Deck deck, final TestDeckFormat format, final TestDeckSettings settings,
            final TestDeckSession.ReturnTarget returnTarget) {
        final boolean gauntlet = settings.mode() == TestDeckSettings.Mode.GAUNTLET;
        if (gauntlet && !format.allowsGauntlet()) {
            throw new IllegalArgumentException("No gauntlet for " + format.displayName());
        }
        // the match keeps its own copy, so editing the deck while it is played changes nothing
        final Deck testDeck = new Deck(deck);

        final List<GauntletUtil.Opponent> opponents = new ArrayList<>();
        if (settings.mode() == TestDeckSettings.Mode.GOLDFISH) {
            final Deck goldfish = goldfishDeck();
            opponents.add(new GauntletUtil.Opponent(goldfish, goldfish.getName()));
        } else if (!gauntlet && settings.opponentDeck() != null) {
            opponents.add(new GauntletUtil.Opponent(settings.opponentDeck(), settings.opponentDeck().getName()));
        } else {
            final boolean mirror = gauntlet && settings.mirror();
            for (int i = gauntlet ? settings.opponents() : 1; i > (mirror ? 1 : 0); i--) {
                final GauntletUtil.Opponent opponent = randomOpponent(format, settings, deck);
                if (opponent != null) {
                    opponents.add(opponent);
                }
            }
            if (mirror) {
                // one of the gauntlet's opponents, at a random round
                opponents.add(MyRandom.getRandom().nextInt(opponents.size() + 1),
                        new GauntletUtil.Opponent(new Deck(deck), deck.getName()));
            }
        }
        if (opponents.isEmpty()) {
            final Localizer localizer = Localizer.getInstance();
            FOptionPane.showErrorDialog(localizer.getMessage("lblTestDeckNoOpponent"), localizer.getMessage("lblTestDeck"));
            return;
        }

        SwingUtilities.invokeLater(() -> {
            SOverlayUtils.startGameOverlay();
            SOverlayUtils.showOverlay();
        });
        try {
            TestDeckSession.started(testDeck, format, settings, returnTarget);
            if (gauntlet) {
                startGauntlet(testDeck, format, opponents, settings.gamesPerMatch());
            } else {
                startMatch(testDeck, opponents.get(0).deck(), format.gameType(), settings.gamesPerMatch());
            }
        } finally {
            SwingUtilities.invokeLater(SOverlayUtils::hideOverlay);
        }
    }

    /**
     * The goldfish's deck: 99 Wastes. A basic land with no colour or type to care about, so landwalk and colour
     * checks find nothing, and enough cards that the opponent never runs out. A commander format needs no
     * commander for it, as the engine only puts one in the command zone when the deck has one.
     */
    private static Deck goldfishDeck() {
        final Deck deck = new Deck(Localizer.getInstance().getMessage("lblTestGoldfishDeck"));
        deck.getMain().add(FModel.getMagicDb().getCommonCards().getCard("Wastes"), 99);
        return deck;
    }

    /** Draws an opponent for {@code deck} from a random source, trying the others when that one has no deck. */
    private static GauntletUtil.Opponent randomOpponent(final TestDeckFormat format, final TestDeckSettings settings,
            final Deck deck) {
        final List<DeckType> order = new ArrayList<>(settings.sources());
        Collections.shuffle(order, MyRandom.getRandom());
        for (final DeckType type : order) {
            final GauntletUtil.Opponent opponent = format.opponent(type, settings.myDecksFolder(), deck);
            if (opponent != null) {
                return opponent;
            }
        }
        return null;
    }

    private static void startMatch(final Deck deck, final Deck opponentDeck, final GameType gameType, final int gamesPerMatch) {
        final Set<GameType> variants = gameType == GameType.Constructed ? EnumSet.noneOf(GameType.class) : EnumSet.of(gameType);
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

    /**
     * Builds the gauntlet here rather than with GauntletUtil, so its opponents match a legality format too.
     * It is saved in one slot, Quick_Test or Commander_Test, replacing the last test.
     */
    private static void startGauntlet(final Deck deck, final TestDeckFormat format, final List<GauntletUtil.Opponent> opponents,
            final int gamesPerMatch) {
        final boolean commander = format.gameType() == GameType.Commander;
        final GauntletData gauntlet = new GauntletData(commander);
        gauntlet.setName((commander ? GauntletIO.PREFIX_COMMANDER : GauntletIO.PREFIX_QUICK) + SAVE_SLOT);
        final List<Deck> decks = new ArrayList<>();
        final List<String> eventNames = new ArrayList<>();
        for (final GauntletUtil.Opponent opponent : opponents) {
            decks.add(opponent.deck());
            eventNames.add(opponent.eventName());
        }
        gauntlet.setDecks(decks);
        gauntlet.setEventNames(eventNames);
        gauntlet.setUserDeck(deck);
        gauntlet.setGamesPerMatch(gamesPerMatch);
        FModel.setGauntletData(gauntlet);
        gauntlet.reset(); // saves it, over the last test's save
        TestDeckSession.gauntletStarted(gauntlet);

        final Deck firstOpponent = decks.get(0);
        final RegisteredPlayer human = (commander ? RegisteredPlayer.forCommander(deck) : new RegisteredPlayer(deck))
                .setPlayer(GamePlayerUtil.getGuiPlayer());
        final RegisteredPlayer ai = (commander ? RegisteredPlayer.forCommander(firstOpponent) : new RegisteredPlayer(firstOpponent))
                .setPlayer(GamePlayerUtil.createAiPlayer());
        final List<RegisteredPlayer> players = new ArrayList<>();
        players.add(human);
        players.add(ai);
        gauntlet.startRound(players, human);
    }
}
