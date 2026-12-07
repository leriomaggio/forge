package forge.player;

import forge.game.event.GameEventPlayerControl;
import forge.game.player.Player;
import forge.gui.GuiBase;
import forge.gui.control.FControlGameEventHandler;
import forge.gui.interfaces.IGuiBase;
import forge.gui.interfaces.IGuiGame;
import org.mockito.Mockito;
import org.testng.annotations.AfterMethod;
import org.testng.annotations.BeforeMethod;
import org.testng.annotations.Test;

import static org.mockito.Mockito.verify;

/**
 * A screen plays for a controlled player only while one of its own players controls them. In a network game the
 * opponent is human-controlled too, so the opponent's own controller coming back must not make the host's screen
 * play for them, which would show the host their hand.
 */
public class PlayerControlChangeShould {

    private IGuiBase previousGuiBase;

    @BeforeMethod
    public void mockGuiBase() {
        previousGuiBase = GuiBase.getInterface();
        GuiBase.setInterface(Mockito.mock(IGuiBase.class));
    }

    @AfterMethod
    public void restoreGuiBase() {
        GuiBase.setInterface(previousGuiBase);
    }

    @Test
    public void handAHumanOpponentBackWhenTheControlEffectEnds() {
        final HumanControlledGame g = new HumanControlledGame();
        g.gui.playingFor(g.human.getView());
        final IGuiGame gui = g.gui.asGui();
        final FControlGameEventHandler handler = new FControlGameEventHandler(g.controller);
        final Player opponent = g.opponent;

        opponent.addController(1L, g.human, g.controller, false);
        handler.visit(new GameEventPlayerControl(opponent.getView(), opponent.getLobbyPlayer().getName(), true));
        verify(gui).setGameController(opponent.getView(), g.controller);

        opponent.removeController(1L, false);
        handler.visit(new GameEventPlayerControl(opponent.getView(), opponent.getLobbyPlayer().getName(), true));
        verify(gui).setGameController(opponent.getView(), null);
    }
}
