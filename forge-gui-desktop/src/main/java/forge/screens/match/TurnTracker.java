package forge.screens.match;

import java.util.HashMap;
import java.util.Locale;
import java.util.Map;

import forge.game.GameView;
import forge.game.player.PlayerView;
import forge.localinstance.properties.ForgePreferences.FPref;
import forge.model.FModel;

/**
 * Counts each player's own turns and remembers who took the first turn, from the turn changes
 * the match screen sees. The game only reports the global turn number, which runs across all
 * players. A screen that joined a game after its first turn knows neither, and shows neither.
 */
public final class TurnTracker {
    private int lastTurn;
    private boolean fromStart;
    private int starting = -1;
    private final Map<Integer, Integer> taken = new HashMap<>();

    /** Called on every phase update. */
    public void observe(final GameView game) {
        if (game == null || game.getPlayerTurn() == null) {
            return;
        }
        final int turn = game.getTurn();
        if (turn < lastTurn || lastTurn == 0) {
            // a new game, or the first look at this one
            taken.clear();
            starting = -1;
            fromStart = turn <= 1;
            lastTurn = 0;
        }
        if (turn != lastTurn) {
            final PlayerView player = game.getPlayerTurn();
            if (turn == 1) {
                starting = player.getId();
            }
            taken.merge(player.getId(), 1, Integer::sum);
            lastTurn = turn;
        }
    }

    /** How many turns the player has started, this one included, or 0 when unknown. */
    public int ownTurn(final PlayerView player) {
        return fromStart && player != null ? taken.getOrDefault(player.getId(), 0) : 0;
    }

    /** True on the play, false on the draw, null when unknown. */
    public Boolean onThePlay(final PlayerView player) {
        if (player == null || starting < 0) {
            return null;
        }
        return player.getId() == starting;
    }

    /** 4th, 4º: the ordinal for the interface language. */
    public static String ordinal(final int n) {
        final String language = FModel.getPreferences().getPref(FPref.UI_LANGUAGE).toLowerCase(Locale.ROOT);
        if (language.startsWith("it")) {
            return n + "º";
        }
        final int lastTwo = n % 100;
        if (lastTwo >= 11 && lastTwo <= 13) {
            return n + "th";
        }
        switch (n % 10) {
            case 1: return n + "st";
            case 2: return n + "nd";
            case 3: return n + "rd";
            default: return n + "th";
        }
    }
}
