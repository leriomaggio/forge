package forge.screens.match.controllers;

import java.util.Collections;

import forge.game.GameView;
import forge.game.phase.PhaseType;
import forge.game.player.PlayerView;
import forge.gui.framework.ICDoc;
import forge.screens.match.CMatchUI;
import forge.screens.match.views.VField;
import forge.screens.match.views.VPhases;
import forge.toolbox.special.PhaseLabel;

/**
 * Controls the Phases ladder. Its stops are the phase labels on the players'
 * fields, so both always show the same state.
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

    /** The current step, or null outside a game. */
    public PhaseType getCurrentPhase() {
        final GameView game = matchUI.getGameView();
        return game == null ? null : game.getPhase();
    }

    /**
     * Whether play stops at a step, on your turns or on opponents' turns.
     * Opponents count as stopping when the first of them does.
     */
    public boolean isStop(final PhaseType phase, final boolean yours) {
        for (final PlayerView player : players()) {
            if (matchUI.isLocalPlayer(player) == yours) {
                final PhaseLabel label = labelFor(player, phase);
                return label != null && label.getEnabled();
            }
        }
        return false;
    }

    /** Toggles a stop for you, or for every opponent at once. */
    public void toggleStop(final PhaseType phase, final boolean yours) {
        final boolean target = !isStop(phase, yours);
        for (final PlayerView player : players()) {
            if (matchUI.isLocalPlayer(player) == yours) {
                final PhaseLabel label = labelFor(player, phase);
                if (label != null && label.getEnabled() != target) {
                    label.toggle();
                }
            }
        }
        view.refresh();
    }

    /** Whether a yield marker is on this step, on your turns or on an opponent's. */
    public boolean isYieldMarked(final PhaseType phase, final boolean yours) {
        for (final PlayerView player : players()) {
            if (matchUI.isLocalPlayer(player) == yours) {
                final PhaseLabel label = labelFor(player, phase);
                if (label != null && label.isYieldMarked()) {
                    return true;
                }
            }
        }
        return false;
    }

    /**
     * Sets or clears a yield marker as a right-click on the field's phase strip
     * does: on your turn, or on the first opponent's.
     */
    public void toggleYieldMarker(final PhaseType phase, final boolean yours) {
        for (final PlayerView player : players()) {
            if (matchUI.isLocalPlayer(player) == yours) {
                final PhaseLabel label = labelFor(player, phase);
                if (label != null) {
                    label.rightClick();
                }
                break;
            }
        }
        view.refresh();
    }

    private Iterable<PlayerView> players() {
        final GameView game = matchUI.getGameView();
        return game == null ? Collections.emptyList() : game.getPlayers();
    }

    private PhaseLabel labelFor(final PlayerView player, final PhaseType phase) {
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
