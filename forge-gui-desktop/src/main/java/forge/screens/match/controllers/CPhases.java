package forge.screens.match.controllers;

import java.util.ArrayList;
import java.util.List;

import forge.game.GameView;
import forge.game.phase.PhaseType;
import forge.game.player.PlayerView;
import forge.gui.framework.ICDoc;
import forge.screens.match.CMatchUI;
import forge.screens.match.TurnColours;
import forge.screens.match.views.VField;
import forge.screens.match.views.VPhases;
import forge.toolbox.special.PhaseLabel;

/**
 * Controls the Phases ladder. Its stops and yield markers are the phase labels
 * on the players' fields, so both always show the same state.
 */
public class CPhases implements ICDoc {
    private final CMatchUI matchUI;
    private final VPhases view;

    public CPhases(final CMatchUI matchUI) {
        this.matchUI = matchUI;
        this.view = new VPhases(this);
    }

    public VPhases getView() {
        return view;
    }

    /** Lays the fields out again, after the Phases panel got or lost a cell of its own. */
    public void relayoutFields() {
        if (matchUI.getFieldViews() == null) {
            return;
        }
        for (final VField field : matchUI.getFieldViews()) {
            field.repopulate();
        }
    }

    /** The current step, or null outside a game. */
    /** The colour of the turn being played: yours, or the opponents'. */
    public java.awt.Color turnColour() {
        return TurnColours.now(matchUI);
    }

    public PhaseType getCurrentPhase() {
        final GameView game = matchUI.getGameView();
        return game == null ? null : game.getPhase();
    }

    /** The other players, in turn order, each with a column of stops. */
    public List<PlayerView> getOpponents() {
        final List<PlayerView> opponents = new ArrayList<>();
        final GameView game = matchUI.getGameView();
        if (game != null) {
            for (final PlayerView player : game.getPlayers()) {
                if (!matchUI.isLocalPlayer(player)) {
                    opponents.add(player);
                }
            }
        }
        return opponents;
    }

    /** The player whose turns the right-hand column covers. */
    public int turnNumber() {
        final GameView game = matchUI.getGameView();
        return game == null ? 0 : game.getTurn();
    }

    public PlayerView activePlayer() {
        final GameView game = matchUI.getGameView();
        return game == null ? null : game.getPlayerTurn();
    }

    public boolean isLocal(final PlayerView player) {
        return player != null && matchUI.isLocalPlayer(player);
    }

    /** The player's own turn count, or 0 when unknown. */
    public int ownTurn(final PlayerView player) {
        return matchUI.getTurnTracker().ownTurn(player);
    }

    /** True on the play, false on the draw, null when unknown. */
    public Boolean onThePlay(final PlayerView player) {
        return matchUI.getTurnTracker().onThePlay(player);
    }

    /** Spells cast this turn, by any player. */
    public int stormCount() {
        final GameView game = matchUI.getGameView();
        return game == null ? 0 : game.getStormCount();
    }

    public PlayerView getYou() {
        final GameView game = matchUI.getGameView();
        if (game != null) {
            for (final PlayerView player : game.getPlayers()) {
                if (matchUI.isLocalPlayer(player)) {
                    return player;
                }
            }
        }
        return null;
    }

    /** Whether play stops at a step on this player's turns. */
    public boolean isStop(final PhaseType phase, final PlayerView player) {
        final PhaseLabel label = labelFor(player, phase);
        return label != null && label.getEnabled();
    }

    /** Whether a yield marker is on this step of this player's turn. */
    public boolean isYieldMarked(final PhaseType phase, final PlayerView player) {
        final PhaseLabel label = labelFor(player, phase);
        return label != null && label.isYieldMarked();
    }

    /** Toggles a stop, as a click on the player's phase strip does. */
    public void toggleStop(final PhaseType phase, final PlayerView player) {
        final PhaseLabel label = labelFor(player, phase);
        if (label != null) {
            label.toggle();
        }
        view.refresh();
    }

    /** Sets or clears a yield marker, as a right-click on the player's phase strip does. */
    public void toggleYieldMarker(final PhaseType phase, final PlayerView player) {
        final PhaseLabel label = labelFor(player, phase);
        if (label != null) {
            label.rightClick();
        }
        view.refresh();
    }

    private PhaseLabel labelFor(final PlayerView player, final PhaseType phase) {
        if (player == null) {
            return null;
        }
        final VField field = matchUI.getFieldViewFor(player);
        return field == null ? null : field.getPhaseIndicator().getLabelFor(phase);
    }

    @Override
    public void register() {
    }

    @Override
    public void initialize() {
    }

    @Override
    public void update() {
        view.refresh();
    }
}
