package forge.gamemodes.gauntlet;

import java.io.File;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import forge.deck.Deck;
import forge.deck.DeckType;
import forge.deck.DeckgenUtil;
import forge.deck.NetDeckCategory;
import forge.game.GameType;
import forge.model.FModel;
import forge.util.Aggregates;
import forge.util.MyRandom;

public class GauntletUtil {
    public static GauntletData createQuickGauntlet(final Deck userDeck, final int numOpponents, final List<DeckType> allowedDeckTypes, NetDeckCategory netDecks) {
        GauntletData gauntlet = new GauntletData();
        setDefaultGauntletName(gauntlet, GauntletIO.PREFIX_QUICK);
        FModel.setGauntletData(gauntlet);

        // Generate gauntlet decks
        final List<String> eventNames = new ArrayList<>();
        final List<Deck> decks = new ArrayList<>();

        for (int i = 0; i < numOpponents; i++) {
            int randType = (int)Math.floor(MyRandom.getRandom().nextDouble() * allowedDeckTypes.size());
            final Opponent opponent = createQuickOpponent(allowedDeckTypes.get(randType), netDecks);
            if (opponent == null) {
                continue;
            }
            eventNames.add(opponent.eventName());
            decks.add(opponent.deck());
        }

        gauntlet.setDecks(decks);
        gauntlet.setEventNames(eventNames);
        gauntlet.setUserDeck(userDeck);

        // Reset all variable fields to 0, stamps and saves automatically.
        gauntlet.reset();
        return gauntlet;
    }
    public static GauntletData createCommanderGauntlet(final Deck userDeck, final int numOpponents, final List<DeckType> allowedDeckTypes, NetDeckCategory netDecks) {
        GauntletData gauntlet = new GauntletData(true);
        setDefaultGauntletName(gauntlet, GauntletIO.PREFIX_COMMANDER);
        FModel.setGauntletData(gauntlet);

        // Generate gauntlet decks
        final List<String> eventNames = new ArrayList<>();
        final List<Deck> decks = new ArrayList<>();

        for (int i = 0; i < numOpponents; i++) {
            int randType = (int)Math.floor(MyRandom.getRandom().nextDouble() * allowedDeckTypes.size());
            final Opponent opponent = createCommanderOpponent(allowedDeckTypes.get(randType));
            if (opponent == null) {
                continue;
            }
            eventNames.add(opponent.eventName());
            decks.add(opponent.deck());
        }

        gauntlet.setDecks(decks);
        gauntlet.setEventNames(eventNames);
        gauntlet.setUserDeck(userDeck);

        // Reset all variable fields to 0, stamps and saves automatically.
        gauntlet.reset();
        return gauntlet;
    }

    /** An opponent deck for a gauntlet, with the name its event is listed under. */
    public record Opponent(Deck deck, String eventName) { }

    /**
     * Generates one opponent deck of the given type, as a quick gauntlet does.
     * Returns null for a type a quick gauntlet does not support.
     */
    public static Opponent createQuickOpponent(final DeckType type, final NetDeckCategory netDecks) {
        Deck deck;
        String eventName;
        switch (type) {
        case COLOR_DECK:
            deck = DeckgenUtil.getRandomColorDeck(true);
            eventName = "Random colors deck";
            break;
        case STANDARD_COLOR_DECK:
            deck = DeckgenUtil.getRandomColorDeck(FModel.getFormats().getStandard().getFilterPrinted(),true);
            eventName = "Random Standard colors deck";
            break;
        case STANDARD_CARDGEN_DECK:
            deck = DeckgenUtil.buildLDACArchetypeDeck(FModel.getFormats().getStandard(),true);
            eventName = deck.getName();
            break;
        case PIONEER_CARDGEN_DECK:
            deck = DeckgenUtil.buildLDACArchetypeDeck(FModel.getFormats().getPioneer(),true);
            eventName = deck.getName();
            break;
        case HISTORIC_CARDGEN_DECK:
            deck = DeckgenUtil.buildLDACArchetypeDeck(FModel.getFormats().getHistoric(),true);
            eventName = deck.getName();
            break;
        case MODERN_CARDGEN_DECK:
            deck = DeckgenUtil.buildLDACArchetypeDeck(FModel.getFormats().getModern(),true);
            eventName = deck.getName();
            break;
        case LEGACY_CARDGEN_DECK:
            deck = DeckgenUtil.buildLDACArchetypeDeck(FModel.getFormats().get("Legacy"),true);
            eventName = deck.getName();
            break;
        case VINTAGE_CARDGEN_DECK:
            deck = DeckgenUtil.buildLDACArchetypeDeck(FModel.getFormats().get("Vintage"),true);
            eventName = deck.getName();
            break;
        case PAUPER_CARDGEN_DECK:
            deck = DeckgenUtil.buildLDACArchetypeDeck(FModel.getFormats().getPauper(),true);
            eventName = deck.getName();
            break;
        case MODERN_COLOR_DECK:
            deck = DeckgenUtil.getRandomColorDeck(FModel.getFormats().getModern().getFilterPrinted(),true);
            eventName = "Random Modern colors deck";
            break;
        case PAUPER_COLOR_DECK:
            deck = DeckgenUtil.getRandomColorDeck(FModel.getFormats().getPauper().getFilterPrinted(), true);
            eventName = "Random Pauper colors deck";
            break;
        case CUSTOM_DECK:
            deck = DeckgenUtil.getRandomCustomDeck();
            if (deck != null) { // fall back to precon if none available
                eventName = deck.getName();
                break;
            }
        case PRECONSTRUCTED_DECK:
            deck = DeckgenUtil.getRandomPreconDeck();
            eventName = deck.getName();
            break;
        case QUEST_OPPONENT_DECK:
            deck = DeckgenUtil.getRandomQuestDeck();
            eventName = deck.getName();
            break;
        case THEME_DECK:
            deck = DeckgenUtil.getRandomThemeDeck();
            eventName = deck.getName();
            break;
        case NET_DECK:
            deck = Aggregates.random(netDecks);
            eventName = deck.getName();
            break;
        default:
            return null;
        }
        return new Opponent(deck, eventName);
    }

    /**
     * Generates one opponent deck of the given type, as a commander gauntlet does.
     * Returns null for an unsupported type, or when there is no deck of that type.
     */
    public static Opponent createCommanderOpponent(final DeckType type) {
        Deck deck;
        String eventName = null;
        switch (type) {
            case RANDOM_COMMANDER_DECK:
                deck = DeckgenUtil.generateCommanderDeck(true, GameType.Commander);
                eventName = deck.getName();
                break;
            case PRECON_COMMANDER_DECK:
                deck = DeckgenUtil.getRandomCommanderPreconDeck();
                eventName = deck.getName();
                break;
            case COMMANDER_DECK:
                deck = DeckgenUtil.getCommanderDeck();
                if (deck != null) {
                    eventName = deck.getName();
                }
                break;
            default:
                return null;
        }
        return deck == null ? null : new Opponent(deck, eventName);
    }

    public static void setDefaultGauntletName(GauntletData gauntlet, String prefix) {
        final File[] arrFiles = GauntletIO.getGauntletFilesUnlocked(prefix);
        final Set<String> setNames = new HashSet<>();
        for (File f : arrFiles) {
            setNames.add(f.getName());
        }

        int num = 1;
        while (setNames.contains(prefix + num + GauntletIO.SUFFIX_DATA)) {
            num++;
        }
        gauntlet.setName(prefix + num);
    }
}
