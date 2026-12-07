package forge.screens.testdeck;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Predicate;

import forge.deck.Deck;
import forge.deck.DeckProxy;
import forge.deck.DeckType;
import forge.deck.DeckgenUtil;
import forge.deck.FormatChoices;
import forge.game.GameFormat;
import forge.game.GameType;
import forge.gamemodes.gauntlet.GauntletUtil;
import forge.gamemodes.quest.QuestController;
import forge.model.FModel;
import forge.util.Aggregates;
import forge.util.Localizer;

/**
 * What a deck is tested as: an entry of the Format dropdown, that is a game type, plus for Constructed an optional
 * legality format such as Modern. It decides where opponents come from and draws them.
 *
 * @param gameType Constructed or one of the commander game types
 * @param legality the legality format for Constructed, or null for none
 */
public record TestDeckFormat(GameType gameType, GameFormat legality) {
    private static final List<DeckType> CONSTRUCTED_SOURCES = List.of(
            DeckType.CUSTOM_DECK, DeckType.PRECONSTRUCTED_DECK, DeckType.THEME_DECK, DeckType.QUEST_OPPONENT_DECK,
            DeckType.COLOR_DECK, DeckType.STANDARD_COLOR_DECK, DeckType.MODERN_COLOR_DECK, DeckType.PAUPER_COLOR_DECK);
    private static final List<DeckType> CARDGEN_SOURCES = List.of(
            DeckType.STANDARD_CARDGEN_DECK, DeckType.PIONEER_CARDGEN_DECK, DeckType.HISTORIC_CARDGEN_DECK,
            DeckType.MODERN_CARDGEN_DECK, DeckType.LEGACY_CARDGEN_DECK, DeckType.VINTAGE_CARDGEN_DECK,
            DeckType.PAUPER_CARDGEN_DECK);

    public TestDeckFormat {
        if (gameType != GameType.Constructed) {
            legality = null;
        }
    }

    /** Whether decks of this game type can be tested: the game types of the Format dropdown. */
    public static boolean isTestable(final GameType gameType) {
        return gameType == GameType.Constructed || FormatChoices.COMMANDER_GAME_TYPES.contains(gameType);
    }

    /** The legality format's name, or the game type's. */
    public String displayName() {
        return legality != null ? legality.getName() : gameType.toString();
    }

    public boolean isConstructed() {
        return gameType == GameType.Constructed;
    }

    /** A gauntlet plays Constructed or, through GauntletData, Commander rules only. */
    public boolean allowsGauntlet() {
        return gameType == GameType.Constructed || gameType == GameType.Commander;
    }

    /** The deck type of the user's own decks of this format. */
    public DeckType myDecksType() {
        return switch (gameType) {
            case Oathbreaker -> DeckType.OATHBREAKER_DECK;
            case Brawl -> DeckType.BRAWL_DECK;
            case TinyLeaders -> DeckType.TINY_LEADERS_DECK;
            case Constructed -> DeckType.CUSTOM_DECK;
            default -> DeckType.COMMANDER_DECK;
        };
    }

    /** The deck types opponents can be drawn from. */
    public List<DeckType> sources() {
        final List<DeckType> sources = new ArrayList<>();
        switch (gameType) {
            case Constructed -> {
                if (legality == null) {
                    sources.addAll(CONSTRUCTED_SOURCES);
                    if (FModel.isdeckGenMatrixLoaded()) {
                        sources.addAll(CARDGEN_SOURCES);
                    }
                } else {
                    sources.add(DeckType.CUSTOM_DECK);
                    sources.add(DeckType.PRECONSTRUCTED_DECK);
                    sources.add(DeckType.COLOR_DECK);
                    final DeckType archetypes = archetypesOf(legality);
                    if (archetypes != null && FModel.isdeckGenMatrixLoaded()) {
                        sources.add(archetypes);
                    }
                }
            }
            case Commander -> sources.addAll(List.of(
                    DeckType.COMMANDER_DECK, DeckType.PRECON_COMMANDER_DECK, DeckType.RANDOM_COMMANDER_DECK));
            default -> sources.addAll(List.of(myDecksType(), DeckType.RANDOM_COMMANDER_DECK));
        }
        return sources;
    }

    /** How a source is named in the dialog; random colours carry the legality format's name. */
    public String sourceLabel(final DeckType type) {
        if (type == DeckType.COLOR_DECK && legality != null) {
            return Localizer.getInstance().getMessage("lblTestRandomFormatColors", legality.getName());
        }
        if (type == DeckType.RANDOM_COMMANDER_DECK && gameType != GameType.Commander) {
            return Localizer.getInstance().getMessage("lblTestRandomFormatDecks", gameType.toString());
        }
        return type.toString();
    }

    /** Why the deck does not conform to this format, or null if it does. */
    public String legalityProblem(final Deck deck) {
        final String problem = gameType.getDeckFormat().getDeckConformanceProblem(deck);
        if (problem != null || legality == null) {
            return problem;
        }
        return legality.getDeckConformanceProblem(deck);
    }

    /** Draws one opponent deck of the given type, or returns null when there is none. */
    public GauntletUtil.Opponent opponent(final DeckType type) {
        if (gameType == GameType.Commander) {
            return GauntletUtil.createCommanderOpponent(type);
        }
        if (gameType != GameType.Constructed) {
            if (type == DeckType.RANDOM_COMMANDER_DECK) {
                return named(DeckgenUtil.generateCommanderDeck(true, gameType));
            }
            return named(randomDeck(myCommanderDecks()));
        }
        if (legality == null) {
            return GauntletUtil.createQuickOpponent(type, null);
        }
        final Predicate<Deck> legal = deck -> legality.getDeckConformanceProblem(deck) == null;
        return switch (type) {
            case CUSTOM_DECK -> named(randomDeck(DeckProxy.getAllConstructedDecks(legal)));
            case PRECONSTRUCTED_DECK -> named(randomDeck(DeckProxy.getAllPreconstructedDecks(QuestController.getPrecons()),
                    legal));
            case COLOR_DECK -> {
                final Deck deck = DeckgenUtil.getRandomColorDeck(legality.getFilterPrinted(), true);
                yield deck == null ? null : new GauntletUtil.Opponent(deck, "Random " + legality.getName() + " colors deck");
            }
            default -> GauntletUtil.createQuickOpponent(type, null);
        };
    }

    private Iterable<DeckProxy> myCommanderDecks() {
        return switch (gameType) {
            case Oathbreaker -> DeckProxy.getAllOathbreakerDecks();
            case Brawl -> DeckProxy.getAllBrawlDecks();
            case TinyLeaders -> DeckProxy.getAllTinyLeadersDecks();
            case DuelCommander -> DeckProxy.getAllDuelCommanderDecks();
            default -> DeckProxy.getAllCommanderDecks();
        };
    }

    private static DeckType archetypesOf(final GameFormat format) {
        return switch (format.getName()) {
            case "Standard" -> DeckType.STANDARD_CARDGEN_DECK;
            case "Pioneer" -> DeckType.PIONEER_CARDGEN_DECK;
            case "Historic" -> DeckType.HISTORIC_CARDGEN_DECK;
            case "Modern" -> DeckType.MODERN_CARDGEN_DECK;
            case "Legacy" -> DeckType.LEGACY_CARDGEN_DECK;
            case "Vintage" -> DeckType.VINTAGE_CARDGEN_DECK;
            case "Pauper" -> DeckType.PAUPER_CARDGEN_DECK;
            default -> null;
        };
    }

    private static Deck randomDeck(final Iterable<DeckProxy> decks) {
        return randomDeck(decks, deck -> true);
    }

    private static Deck randomDeck(final Iterable<DeckProxy> decks, final Predicate<Deck> filter) {
        final List<Deck> candidates = new ArrayList<>();
        for (final DeckProxy proxy : decks) {
            final Deck deck = proxy.getDeck();
            if (deck != null && filter.test(deck)) {
                candidates.add(deck);
            }
        }
        return candidates.isEmpty() ? null : Aggregates.random(candidates);
    }

    private static GauntletUtil.Opponent named(final Deck deck) {
        return deck == null ? null : new GauntletUtil.Opponent(deck, deck.getName());
    }
}
