package forge.screens.match;

import java.awt.Color;

import forge.game.GameView;
import forge.game.player.PlayerView;
import forge.toolbox.FSkin;

/**
 * One colour for your turn and one for the opponents', taken from the skin's colours for your
 * own phase stops and theirs, so the Phases panel, the plates and the decision panel all say
 * whose turn it is the same way.
 */
public final class TurnColours {
    private TurnColours() { }

    public static Color yours() {
        return opaque(FSkin.getColor(FSkin.Colors.CLR_PHASE_ACTIVE_ENABLED).getColor());
    }

    public static Color theirs() {
        return opaque(FSkin.getColor(FSkin.Colors.CLR_PHASE_INACTIVE_ENABLED).getColor());
    }

    public static Color of(final CMatchUI matchUI, final PlayerView player) {
        return player != null && matchUI.isLocalPlayer(player) ? yours() : theirs();
    }

    /** The colour of the turn being played, yours or an opponent's. */
    public static Color now(final CMatchUI matchUI) {
        return isYourTurn(matchUI) ? yours() : theirs();
    }

    public static boolean isYourTurn(final CMatchUI matchUI) {
        final GameView game = matchUI.getGameView();
        return game != null && game.getPlayerTurn() != null && matchUI.isLocalPlayer(game.getPlayerTurn());
    }

    private static Color opaque(final Color c) {
        return new Color(c.getRed(), c.getGreen(), c.getBlue());
    }
}
