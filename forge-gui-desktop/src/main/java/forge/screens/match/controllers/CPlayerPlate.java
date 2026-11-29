package forge.screens.match.controllers;

import forge.gui.framework.ICDoc;
import forge.screens.match.views.VPlayerPlate;

/**
 * Controls a player plate. The plate reads everything from the player's view,
 * so updating it is a refresh.
 */
public class CPlayerPlate implements ICDoc {
    private final VPlayerPlate view;

    public CPlayerPlate(final VPlayerPlate view) {
        this.view = view;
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
