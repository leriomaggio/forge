package forge.itemmanager.filters;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import javax.swing.JPanel;

import forge.gui.GuiBase;
import forge.gui.UiCommand;
import forge.item.InventoryItem;
import forge.item.ItemPredicate;
import forge.item.PaperCard;
import forge.itemmanager.ItemManager;
import forge.itemmanager.SFilterUtil;
import forge.itemmanager.SItemManagerUtil.StatTypes;
import forge.toolbox.FLabel;
import forge.toolbox.FSkin;
import forge.util.ItemPool;
import forge.util.Localizer;

public abstract class StatTypeFilter<T extends InventoryItem> extends ToggleButtonsFilter<T> {
    protected final Map<StatTypes, FLabel> buttonMap;

    public StatTypeFilter(ItemManager<? super T> itemManager0) {
        super(itemManager0);
        buttonMap = new HashMap<>();
    }

    @SuppressWarnings("serial")
    protected void addToggleButton(JPanel widget, final StatTypes st) {
        final Localizer localizer = Localizer.getInstance();
        StringBuilder tooltip = new StringBuilder();
        tooltip.append(st.label);
        tooltip.append(" (").append(localizer.getMessage("lblclicktotoogle")).append(" ");
        if (st.label.length() > 1 && !Character.isUpperCase(st.label.charAt(1))) {
            tooltip.append(st.label.substring(0, 1).toLowerCase());
            tooltip.append(st.label.substring(1));
        }
        else {
            tooltip.append(st.label);
        }
        tooltip.append(")");

        int imageSize = Math.round(18 * GuiBase.getInterface().getScreenScale());
        final FLabel button = addToggleButton(widget, FSkin.getImage(st.skinProp, imageSize, imageSize), tooltip.toString());
        buttonMap.put(st, button);

        //hook so right-clicking a button toggles itself on and toggles off all other buttons
        button.setRightClickCommand((UiCommand) () -> {
            lockFiltering = true;
            SFilterUtil.showOnlyStat(st, button, buttonMap);
            lockFiltering = false;
            applyChange();
        });
    }

    @Override
    protected <U extends InventoryItem> boolean showUnsupportedItem(U item) {
        FLabel btnPackOrDeck = buttonMap.get(StatTypes.PACK_OR_DECK); //support special pack/deck case
        if (btnPackOrDeck != null && btnPackOrDeck.isSelected()) {
            return ItemPredicate.IS_PACK_OR_DECK.test(item);
        }
        return false;
    }

    @Override
    public void afterFiltersApplied() {
        final ItemPool<? super T> items = itemManager.getFilteredItems();
        final FLabel btnPackOrDeck = buttonMap.get(StatTypes.PACK_OR_DECK);

        // One walk of the pool counts every button: a walk per button is slow on a full catalog
        final List<StatTypes> counted = new ArrayList<>();
        for (StatTypes statTypes : buttonMap.keySet()) {
            if (statTypes.predicate != null) {
                counted.add(statTypes);
            }
        }
        final int[] counts = new int[counted.size()];
        int packOrDeckCount = 0;
        for (Map.Entry<? extends InventoryItem, Integer> entry : items) {
            final InventoryItem item = entry.getKey();
            if (btnPackOrDeck != null && ItemPredicate.IS_PACK_OR_DECK.test(item)) {
                packOrDeckCount += entry.getValue();
            }
            if (item instanceof PaperCard card) {
                for (int i = 0; i < counts.length; i++) {
                    if (counted.get(i).predicate.test(card.getRules())) {
                        counts[i] += entry.getValue();
                    }
                }
            }
        }

        if (btnPackOrDeck != null) { //support special pack/deck case
            btnPackOrDeck.setText(String.valueOf(packOrDeckCount));
        }
        for (int i = 0; i < counts.length; i++) {
            buttonMap.get(counted.get(i)).setText(String.valueOf(counts[i]));
        }

        getWidget().revalidate();
    }
}
