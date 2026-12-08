package forge.screens.home.quest;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import javax.swing.JPanel;
import javax.swing.SwingUtilities;

import forge.deck.FormatGroup;
import forge.game.GameFormat;
import forge.gui.SOverlayUtils;
import forge.localinstance.skin.FSkinProp;
import forge.model.FModel;
import forge.toolbox.FButton;
import forge.toolbox.FCheckBox;
import forge.toolbox.FCheckBoxList;
import forge.toolbox.FLabel;
import forge.toolbox.FOverlay;
import forge.toolbox.FPanel;
import forge.toolbox.FScrollPane;
import forge.toolbox.FSkin;
import forge.util.Localizer;
import net.miginfocom.swing.MigLayout;

public class DialogChooseFormats {

	private List<GameFormat> selectedFormats = new ArrayList<>() ;
	private boolean wantReprints = true;
	private Runnable okCallback;

	private final List<FCheckBox> choices = new ArrayList<>();
	final Localizer localizer = Localizer.getInstance();
	private final FCheckBox cbWantReprints = new FCheckBox(localizer.getMessage("cbWantReprints"));

	public DialogChooseFormats(){
		this(null);
	}

	public DialogChooseFormats(Set<GameFormat> preselectedFormats) {

		// A column per format group that has formats, then the user's own formats, then the archived ones
		final String custom = localizer.getMessage("lblFormatGroupCustom");
		final String archived = localizer.getMessage("lblArchived");
		final Map<String, List<FCheckBox>> columns = new LinkedHashMap<>();
		for (FormatGroup group : FormatGroup.values()) {
			if (!group.isArchived()) {
				columns.put(localizer.getMessage(group.getLabelKey()), new ArrayList<>());
			}
		}
		columns.put(custom, new ArrayList<>());
		columns.put(archived, new ArrayList<>());

		for (GameFormat format : FormatGroup.offered(FModel.getFormats().getOrderedList())){
			FCheckBox box = new FCheckBox(format.getName());
			box.setName(format.getName());
			final FormatGroup group = FormatGroup.of(format);
			final String column = group == null ? custom : group.isArchived() ? archived : localizer.getMessage(group.getLabelKey());
			columns.get(column).add(box);
			box.setSelected(null != preselectedFormats && preselectedFormats.contains(format));
		}
		columns.values().removeIf(List::isEmpty);

		FPanel panel = new FPanel(new MigLayout("insets 0, gap 0, center, wrap " + Math.max(1, columns.size())));
		panel.setOpaque(false);
		panel.setBackgroundTexture(FSkin.getIcon(FSkinProp.BG_TEXTURE));

		panel.add(new FLabel.Builder().text(localizer.getMessage("lblChooseFormats")).fontSize(18).build(), "center, span, wrap, gaptop 10");

		boolean focused = true;
		for (Map.Entry<String, List<FCheckBox>> column : columns.entrySet()) {
			panel.add(makeCheckBoxList(column.getValue(), column.getKey(), focused), "aligny top");
			focused = false;
		}

		final JPanel overlay = FOverlay.SINGLETON_INSTANCE.getPanel();
		overlay.setLayout(new MigLayout("insets 0, gap 0, wrap, ax center, ay center"));

		final Runnable cleanup = SOverlayUtils::hideOverlay;

		FButton btnOk = new FButton(localizer.getMessage("lblOK"));
		btnOk.addActionListener(arg0 -> {
            cleanup.run();
            handleOk();
        });

		FButton btnCancel = new FButton(localizer.getMessage("lblCancel"));
		btnCancel.addActionListener(e -> cleanup.run());

		JPanel southPanel = new JPanel(new MigLayout("insets 10, gap 20, ax center"));
		southPanel.setOpaque(false);
		southPanel.add(cbWantReprints, "center, span, wrap");
		southPanel.add(btnOk, "center, w 40%, h 20!");
		southPanel.add(btnCancel, "center, w 40%, h 20!");

		panel.add(southPanel, "dock south, gapBottom 10");

		overlay.add(panel);
		panel.getRootPane().setDefaultButton(btnOk);
		SOverlayUtils.showOverlay();

	}

	public void setOkCallback(Runnable onOk) {
		okCallback = onOk;
	}

	public List<GameFormat> getSelectedFormats() {
		return selectedFormats;
	}

	public boolean getWantReprints() {
		return wantReprints;
	}

	public void setWantReprintsCB(boolean isSet) {
	    cbWantReprints.setSelected(isSet);
	}

	private JPanel makeCheckBoxList(List<FCheckBox> formats, String title, boolean focused) {

		choices.addAll(formats);
		final FCheckBoxList<FCheckBox> cbl = new FCheckBoxList<>(false);
		cbl.setListData(formats.toArray(new FCheckBox[0]));
		cbl.setVisibleRowCount(Math.min(20, formats.size()));

		if (focused) {
			SwingUtilities.invokeLater(cbl::requestFocusInWindow);
		}

		JPanel pnl = new JPanel(new MigLayout("center, wrap"));
		pnl.setOpaque(false);
		pnl.add(new FLabel.Builder().text(title).build());
		pnl.add(new FScrollPane(cbl, true));
		return pnl;

	}

	private void handleOk() {

		for (FCheckBox box : choices) {
			if (box.isSelected()) {
				selectedFormats.add(FModel.getFormats().getFormat(box.getName()));
			}
			wantReprints = cbWantReprints.isSelected();
		}

		if (null != okCallback) {
			okCallback.run();
		}

	}

}
