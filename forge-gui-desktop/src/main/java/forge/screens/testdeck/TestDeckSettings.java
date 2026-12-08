package forge.screens.testdeck;

import java.util.List;

import forge.deck.Deck;
import forge.deck.DeckType;

/**
 * How a deck test is played: one match or a gauntlet, and where the opponents come from.
 *
 * @param mode one match against a single opponent, a gauntlet of several, or one match against an opponent that
 *        only plays lands
 * @param opponentDeck the opponent for a single match, or null to draw one at random from the sources
 * @param sources the deck types opponents are drawn from
 * @param opponents how many opponents a gauntlet has
 * @param gamesPerMatch the match length for a single match; a gauntlet uses the Games in match setting
 */
public record TestDeckSettings(Mode mode, Deck opponentDeck, List<DeckType> sources, int opponents, int gamesPerMatch) {
    public enum Mode { ONE_OPPONENT, GAUNTLET, GOLDFISH }

    public TestDeckSettings {
        sources = List.copyOf(sources);
    }
}
