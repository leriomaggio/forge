/*
 * Forge: Play Magic: the Gathering.
 * Copyright (C) 2011  Forge Team
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU General Public License as published by
 * the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with this program.  If not, see <http://www.gnu.org/licenses/>.
 */
package forge.screens.match.controllers;

import java.awt.event.MouseEvent;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

import com.google.common.collect.ImmutableList;
import com.google.common.collect.Lists;

import forge.game.card.CardView;
import forge.game.player.PlayerView;
import forge.gui.FThreads;
import forge.gui.framework.ICDoc;
import forge.localinstance.properties.ForgePreferences.FPref;
import forge.model.FModel;
import forge.screens.match.CMatchUI;
import forge.screens.match.views.VHand;
import forge.view.arcane.CardPanel;
import forge.view.arcane.HandArea;
import forge.view.arcane.util.CardPanelMouseAdapter;

/**
 * Controls Swing components of a player's hand instance.
 */
public class CHand implements ICDoc {
    private final CMatchUI matchUI;
    private final PlayerView player;
    private final VHand view;
    private final List<CardView> ordering = Lists.newArrayList();

    /**
     * Controls Swing components of a player's hand instance.
     */
    public CHand(final CMatchUI matchUI, final PlayerView p0, final VHand v0) {
        this.matchUI = matchUI;
        this.player = p0;
        this.view = v0;
        v0.getHandArea().addCardPanelMouseListener(new CardPanelMouseAdapter() {
            @Override
            public void mouseDragEnd(final CardPanel dragPanel, final MouseEvent evt) {
                final int index = CHand.this.view.getHandArea().getCardPanels().indexOf(dragPanel);
                synchronized (ordering) {
                    ordering.remove(dragPanel.getCard());
                    ordering.add(index, dragPanel.getCard());
                    matchUI.getGameController(p0).reorderHand(dragPanel.getCard(), index);
                }
            }
        });
    }

    @Override
    public void register() {
    }

    @Override
    public void initialize() {
    }

    public void updateHand() {
        FThreads.assertExecutedByEdt(true);

        final HandArea p = view.getHandArea();

        //update card panels in hand area
        final List<CardView> cards;
        if (player.getHand().isEmpty()) {
            cards = ImmutableList.of();
        } else {
            synchronized (player) {
                cards = ImmutableList.copyOf(player.getHand());
            }
        }

        synchronized (ordering) {
            ordering.clear();
            ordering.addAll(cards);

            // Sort hand by CMC/color at the UI layer. This duplicates the game-layer sort in
            // PlayerZone.onChanged(), but is necessary because network clients only have CardViews
            // (no access to the game model), and because toggling the preference mid-game needs
            // to take effect immediately without waiting for a zone change event.
            if (FModel.getPreferences().getPrefBoolean(FPref.UI_ORDER_HAND)) {
                ordering.sort(Comparator.comparingInt((CardView cv) -> cv.getCurrentState().getManaCost().getCMC())
                        .thenComparing(cv -> cv.getCurrentState().getColors().getOrderWeight())
                        .thenComparing(cv -> cv.getCurrentState().getName()));
            }
        }

        final List<CardPanel> placeholders = new ArrayList<>();
        final List<CardPanel> cardPanels = new ArrayList<>();

        for (final CardView card : ordering) {
            CardPanel cardPanel = p.getCardPanel(card.getId());
            if (cardPanel == null) {
                cardPanel = new CardPanel(matchUI, card);
                cardPanel.setDisplayEnabled(false);
                placeholders.add(cardPanel);
            } else {
                cardPanel.setCard(card); //ensure card view is updated
            }
            cardPanels.add(cardPanel);
        }

        // Cards leaving the hand are remembered, so one cast can glide from here to the stack
        final List<CardPanel> leaving = new ArrayList<>(p.getCardPanels());
        leaving.removeAll(cardPanels);
        matchUI.getMotionStage().leaveHand(leaving);

        p.setCardPanels(cardPanels);
        view.updateTabLabel(ordering.size());

        // Drawn cards grow out of the library count; a card bounced back is met by its ghost
        matchUI.getMotionStage().arriveInHand(player, placeholders);
    }

    @Override
    public void update() {
        updateHand();
    }
}
