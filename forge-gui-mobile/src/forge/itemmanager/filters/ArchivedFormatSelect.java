package forge.itemmanager.filters;

import java.util.EnumMap;
import java.util.Map;
import java.util.function.Consumer;

import com.badlogic.gdx.utils.Align;

import forge.Forge;
import forge.Graphics;
import forge.assets.FSkinColor;
import forge.assets.FSkinFont;
import forge.deck.FormatChoices;
import forge.deck.FormatGroup;
import forge.game.GameFormat;
import forge.gui.util.ListHeading;
import forge.model.FModel;
import forge.screens.FScreen;
import forge.screens.settings.SettingsScreen;
import forge.toolbox.FGroupList;
import forge.toolbox.FList;
import forge.util.Utils;

/**
 * Created by maustin on 16/04/2018.
 */
public class ArchivedFormatSelect extends FScreen {

    private GameFormat selectedFormat;
    private final FGroupList<GameFormat> lstFormats = add(new FGroupList<>());

    private Runnable onCloseCallBack;

    public ArchivedFormatSelect() {
        super(Forge.getLocalizer().getMessage("lblChooseFormat"));
        // A list per format group that has formats, then the user's own formats; empty lists stay hidden
        final Map<FormatGroup, Integer> groupIndex = new EnumMap<>(FormatGroup.class);
        for (FormatGroup group : FormatGroup.values()) {
            if (!group.isArchived()) {
                groupIndex.put(group, groupIndex.size());
                lstFormats.addGroup(Forge.getLocalizer().getMessage(group.getLabelKey()));
            }
        }
        final int customIndex = groupIndex.size();
        lstFormats.addGroup(Forge.getLocalizer().getMessage("lblFormatGroupCustom"));
        for (GameFormat format : FormatGroup.offered(FModel.getFormats().getOrderedList())) {
            final FormatGroup group = FormatGroup.of(format);
            if (group == null) {
                lstFormats.addItem(format, customIndex);
            } else if (!group.isArchived()) {
                lstFormats.addItem(format, groupIndex.get(group));
            }
        }
        // Archived formats under their folders, as in the Format dropdown
        int index = customIndex;
        for (Object choice : FormatChoices.getArchivedChoices()) {
            if (choice instanceof ListHeading) {
                lstFormats.addGroup(((ListHeading) choice).label());
                index++;
            } else {
                lstFormats.addItem((GameFormat) choice, index);
            }
        }
        lstFormats.setListItemRenderer(new FormatRenderer());
    }

    public GameFormat getSelectedFormat() {
        return selectedFormat;
    }

    public void setOnCloseCallBack(Runnable onCloseCallBack) {
        this.onCloseCallBack = onCloseCallBack;
    }

    @Override
    public void onClose(Consumer<Boolean> canCloseCallback) {
        if (selectedFormat != null) {
            if (onCloseCallBack != null) {
                onCloseCallBack.run();
            }
        }
        super.onClose(canCloseCallback);
    }

    @Override
    protected void doLayout(float startY, float width, float height) {
        lstFormats.setBounds(0, startY, width, height - startY);
    }

    private class FormatRenderer extends FList.ListItemRenderer<GameFormat>{
        @Override
        public float getItemHeight() {
            return Utils.AVG_FINGER_HEIGHT;
        }

        @Override
        public boolean tap(Integer index, GameFormat value, float x, float y, int count) {
            selectedFormat=value;
            Forge.back();
            return true;
        }

        @Override
        public void drawValue(Graphics g, Integer index, GameFormat value, FSkinFont font, FSkinColor foreColor, FSkinColor backColor, boolean pressed, float x, float y, float w, float h) {
            float offset = SettingsScreen.getInsets(w) - FList.PADDING; //increase padding for settings items
            x += offset;
            y += offset;
            w -= 2 * offset;
            h -= 2 * offset;

            float textHeight = h;
            h *= 0.66f;

            g.drawText(value.toString(), font, foreColor, x, y, w - h - FList.PADDING, textHeight, false, Align.left, true);

            x += w - h;
            y += (textHeight - h) / 2;
        }
    }
}
