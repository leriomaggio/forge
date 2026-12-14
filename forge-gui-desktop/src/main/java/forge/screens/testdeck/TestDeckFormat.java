package forge.screens.testdeck;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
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

    /**
     * A folder of the user's decks, with the folders inside it, and how many of its decks there are.
     *
     * @param path the folder, such as "Modern/Burn", or empty for all of the user's decks
     * @param legal how many can be drawn as opponents: those legal in the legality format, all of them without one
     * @param total how many there are
     */
    public record MyDecksFolder(String path, int legal, int total) { }

    /**
     * The user's decks of this format: first all of them, under an empty path, then each folder holding a deck that
     * can be drawn, in alphabetical order. The tested deck is left out, as it is never drawn.
     */
    public List<MyDecksFolder> myDecksFolders(final Deck tested) {
        final Map<String, int[]> counts = new TreeMap<>(String.CASE_INSENSITIVE_ORDER);
        counts.put("", new int[2]);
        for (final DeckProxy proxy : myDecks()) {
            final Deck deck = proxy.getDeck();
            if (deck == null || deck.equals(tested)) {
                continue;
            }
            final boolean legal = isLegal(deck);
            // the deck counts in its folder and every folder above it
            String folder = folderOf(proxy);
            while (true) {
                final int[] count = counts.computeIfAbsent(folder, f -> new int[2]);
                count[1]++;
                if (legal) {
                    count[0]++;
                }
                if (folder.isEmpty()) {
                    break;
                }
                final int slash = folder.lastIndexOf('/');
                folder = slash < 0 ? "" : folder.substring(0, slash);
            }
        }
        final List<MyDecksFolder> folders = new ArrayList<>();
        for (final Map.Entry<String, int[]> entry : counts.entrySet()) {
            if (entry.getKey().isEmpty() || entry.getValue()[0] > 0) {
                folders.add(new MyDecksFolder(entry.getKey(), entry.getValue()[0], entry.getValue()[1]));
            }
        }
        return folders;
    }

    /**
     * Draws one opponent deck of the given type, or returns null when there is none. The user's own decks are drawn
     * from {@code folder} and the folders inside it, from all of them when it is empty, and never include
     * {@code tested}, the deck being tested.
     */
    public GauntletUtil.Opponent opponent(final DeckType type, final String folder, final Deck tested) {
        if (type == myDecksType()) {
            final List<DeckProxy> inFolder = new ArrayList<>();
            for (final DeckProxy proxy : myDecks()) {
                final String path = folderOf(proxy);
                if (folder.isEmpty() || path.equals(folder) || path.startsWith(folder + "/")) {
                    inFolder.add(proxy);
                }
            }
            return named(randomDeck(inFolder, deck -> !deck.equals(tested) && isLegal(deck)));
        }
        if (gameType == GameType.Commander) {
            return GauntletUtil.createCommanderOpponent(type);
        }
        if (gameType != GameType.Constructed) {
            // the other source of these formats is their generated decks
            return type == DeckType.RANDOM_COMMANDER_DECK ? named(DeckgenUtil.generateCommanderDeck(true, gameType)) : null;
        }
        if (legality == null) {
            return GauntletUtil.createQuickOpponent(type, null);
        }
        final Predicate<Deck> legal = this::isLegal;
        return switch (type) {
            case PRECONSTRUCTED_DECK -> named(randomDeck(DeckProxy.getAllPreconstructedDecks(QuestController.getPrecons()),
                    legal));
            case COLOR_DECK -> {
                final Deck deck = DeckgenUtil.getRandomColorDeck(legality.getFilterPrinted(), true);
                yield deck == null ? null : new GauntletUtil.Opponent(deck, "Random " + legality.getName() + " colors deck");
            }
            default -> GauntletUtil.createQuickOpponent(type, null);
        };
    }

    private boolean isLegal(final Deck deck) {
        return legality == null || legality.getDeckConformanceProblem(deck) == null;
    }

    /** The user's own decks of this format, from every folder. */
    private Iterable<DeckProxy> myDecks() {
        return switch (gameType) {
            case Constructed -> DeckProxy.getAllConstructedDecks();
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

    /** The folder a deck is in, without the leading slash, or empty for the top of the deck folder. */
    private static String folderOf(final DeckProxy proxy) {
        final String path = proxy.getPath();
        if (path == null) {
            return "";
        }
        return path.startsWith("/") ? path.substring(1) : path;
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
