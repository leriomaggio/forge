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
package forge.screens.match.views;

import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Cursor;
import java.awt.Font;
import java.awt.FontMetrics;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.Insets;
import java.awt.event.KeyAdapter;
import java.awt.event.KeyEvent;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.awt.geom.RoundRectangle2D;
import java.util.function.BooleanSupplier;
import java.util.function.Supplier;

import javax.swing.BorderFactory;
import javax.swing.JComponent;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.ScrollPaneConstants;
import javax.swing.SwingConstants;

import forge.control.KeyboardShortcuts;
import forge.game.card.CardView;
import forge.gui.framework.DragCell;
import forge.gui.framework.DragTab;
import forge.gui.framework.EDocID;
import forge.gui.framework.IVDoc;
import forge.localinstance.properties.ForgePreferences;
import forge.localinstance.properties.ForgePreferences.FPref;
import forge.model.FModel;
import forge.screens.match.controllers.CPrompt;
import forge.toolbox.FButton;
import forge.toolbox.FHtmlViewer;
import forge.toolbox.FLabel;
import forge.toolbox.FScrollPane;
import forge.toolbox.FSkin;
import forge.toolbox.FSkinStyle;
import forge.toolbox.ModernPaint;
import forge.util.Localizer;
import net.miginfocom.swing.MigLayout;

/**
 * Assembles Swing components of message report.
 * 
 * <br><br><i>(V at beginning of class name denotes a view class.)</i>
 */
public class VPrompt implements IVDoc<CPrompt> {

    // Fields used with interface IVDoc
    private DragCell parentCell;
    final Localizer localizer = Localizer.getInstance();
    private final DragTab tab = new DragTab(localizer.getMessage("lblPrompt"));

    // Various components
    private final KeyedButton btnOK = new KeyedButton(localizer.getMessage("lblOK"));
    private final KeyedButton btnCancel = new KeyedButton(localizer.getMessage("lblCancel"));
    // The decision panel's intents, each with the key that also does it
    private final KeyedButton btnRespond = intentButton();
    private final KeyedButton btnPassTurn = intentButton();
    private final KeyedButton btnClearYields = intentButton();
    private final KeyedButton btnAlphaStrike = intentButton();
    // the play settings a player changes mid-game, as switches under the intents
    private final SwitchRow swAutoPass;
    private final SwitchRow swSkipNoActions;
    private boolean stacked;
    // Lays its content out from its own height each time Swing lays it out, so a resized or redocked cell switches between the two arrangements
    private final JPanel decision = new JPanel() {
        @Override
        public void doLayout() {
            final boolean tall = getHeight() >= stackedHeight();
            if (tall != stacked || getComponentCount() == 0) {
                stacked = tall;
                arrange(this, tall);
            }
            super.doLayout();
        }

        // On your turn the panel glows in your turn colour, so it never looks the same on both turns
        @Override
        protected void paintChildren(final Graphics g) {
            super.paintChildren(g);
            if (!controller.isYourTurn()) {
                return;
            }
            final Graphics2D g2 = (Graphics2D) g.create();
            g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            final Color c = controller.turnColour();
            final int arc = Math.max(8, FSkinStyle.isModern() ? ModernPaint.arc() : 8);
            g2.setStroke(new BasicStroke(5f));
            g2.setColor(new Color(c.getRed(), c.getGreen(), c.getBlue(), 60));
            g2.draw(new RoundRectangle2D.Float(2.5f, 2.5f, getWidth() - 5f, getHeight() - 5f, arc, arc));
            g2.setStroke(new BasicStroke(2f));
            g2.setColor(c);
            g2.draw(new RoundRectangle2D.Float(1f, 1f, getWidth() - 2f, getHeight() - 2f, arc, arc));
            g2.dispose();
        }
    };

    /** Repaints the panel's turn glow. */
    public void repaintTurn() {
        decision.repaint();
    }

    private final FHtmlViewer tarMessage = new FHtmlViewer();
    private final FScrollPane messageScroller = new FScrollPane(tarMessage, false,
    		ScrollPaneConstants.VERTICAL_SCROLLBAR_AS_NEEDED, ScrollPaneConstants.HORIZONTAL_SCROLLBAR_NEVER);
    private final JLabel lblGames;
    private CardView card = null;

    public void setCardView(final CardView card) {
        this.card = card;
    }

    private KeyAdapter buttonKeyAdapter = new KeyAdapter() {
        @Override
        public void keyPressed(final KeyEvent e) {
            if (e.getKeyCode() == KeyEvent.VK_ESCAPE
                    && btnCancel.isEnabled()
                    && (FModel.getPreferences().getPrefBoolean(FPref.UI_ALLOW_ESC_TO_END_TURN)
                            || !btnCancel.getText().equals(Localizer.getInstance().getMessage("lblEndTurn")))) {
                btnCancel.doClick();
                e.consume();
            }
        }
    };

    private final CPrompt controller;

    public VPrompt(final CPrompt controller) {
        this.controller = controller;

        // the decision panel's title: who holds priority
        lblGames = new FLabel.Builder()
                .fontSize(14)
                .fontStyle(Font.BOLD)
                .fontAlign(SwingConstants.LEFT)
                .build();

        btnOK.addKeyListener(buttonKeyAdapter);
        btnCancel.addKeyListener(buttonKeyAdapter);
        decision.setOpaque(false);
        swAutoPass = new SwitchRow(localizer.getMessage("lblSwitchAutoPass"), localizer.getMessage("lblSwitchAutoPassTip"),
                () -> KeyboardShortcuts.getShortcutDisplayText(FPref.SHORTCUT_AUTO_PASS_AFTER_CAST),
                () -> FModel.getPreferences().getPrefBoolean(FPref.YIELD_AUTO_PASS_AFTER_CAST),
                controller::toggleAutoPassAfterCast);
        swSkipNoActions = new SwitchRow(localizer.getMessage("lblSwitchSkipNoActions"), localizer.getMessage("lblSwitchSkipNoActionsTip"),
                () -> KeyboardShortcuts.getShortcutDisplayText(FPref.SHORTCUT_YIELD_AUTO_PASS),
                () -> FModel.getPreferences().getPrefBoolean(FPref.YIELD_AUTO_PASS_NO_ACTIONS),
                controller::toggleSkipNoActions);
        btnOK.setKey(() -> KeyboardShortcuts.getShortcutDisplayText(FPref.SHORTCUT_PASS_PRIORITY));
        // the second answer's key; Esc presses it too
        btnCancel.setKey(() -> KeyboardShortcuts.getShortcutDisplayText(FPref.SHORTCUT_DECLINE));

        tarMessage.setForeground(FSkin.getColor(FSkin.Colors.CLR_TEXT));
        tarMessage.setMargin(new Insets(3, 3, 3, 3));
        tarMessage.getAccessibleContext().setAccessibleName("Prompt");
        tarMessage.setFocusable(true); // Allow tab to navigate to the prompt.
        messageScroller.getViewport().getView().addMouseListener(new MouseAdapter() {
        	@Override 
        	public void mouseEntered(final MouseEvent e) {
        		if (card != null) {
                    controller.getMatchUI().setCard(card);
        		}
        	}
        });
    }

    /* (non-Javadoc)
     * @see forge.gui.framework.IVDoc#populate()
     */
    @Override
    public void populate() {
    	ForgePreferences prefs = FModel.getPreferences();
        JPanel container = parentCell.getBody();

        // the title names who holds priority once a game is on, also after switching back from another tab
        lblGames.setText(localizer.getMessage("lblGameSetup"));
        controller.updateText();
        controller.updateIntents();
        labelIntent(btnRespond, "lblIntentRespond", "lblSHORTCUT_PASS_UNTIL_STACK_RESOLVES");
        labelIntent(btnPassTurn, "lblIntentPassTurn", "lblSHORTCUT_PASS_TURN");
        labelIntent(btnClearYields, "lblIntentClearYields", "lblSHORTCUT_CLEAR_YIELDS");
        labelIntent(btnAlphaStrike, "lblAlphaStrike", "lblSHORTCUT_ALPHASTRIKE");
        btnAlphaStrike.setKey(() -> KeyboardShortcuts.getShortcutDisplayText(FPref.SHORTCUT_ALPHASTRIKE));
        btnRespond.setKey(() -> KeyboardShortcuts.getShortcutDisplayText(FPref.SHORTCUT_PASS_UNTIL_STACK_RESOLVES));
        btnPassTurn.setKey(() -> KeyboardShortcuts.getShortcutDisplayText(FPref.SHORTCUT_PASS_TURN));
        btnClearYields.setKey(() -> KeyboardShortcuts.getShortcutDisplayText(FPref.SHORTCUT_CLEAR_YIELDS));
        final String okKey = KeyboardShortcuts.getShortcutDisplayText(FPref.SHORTCUT_PASS_PRIORITY);
        btnOK.setToolTipText(okKey.isEmpty() ? null : okKey);

        if (prefs.getPrefBoolean(FPref.UI_COMPACT_PROMPT)) {
            // compact: no title and no intents, the message and the two buttons in a row
            container.setLayout(new MigLayout("wrap 2, gap 0px!, insets 1px 1px 3px 1px"));
            tarMessage.setFont(FSkin.getFont());
            container.add(messageScroller, "span 2, w 10:100%, h 0:100%");
            container.add(btnOK, "w 10:50%, hmin 24px, gaptop 2px!");
            container.add(btnCancel, "w 10:50%, hmin 24px, gaptop 2px!");
            return;
        }

        tarMessage.setFont(FSkin.getRelativeFont(14));
        container.setLayout(new MigLayout("insets 0, gap 0, fill"));
        decision.removeAll();
        container.add(decision, "grow, push");
    }

    // Puts the title, message and buttons in the decision panel: stacked when it is tall, in rows when it is short
    private void arrange(final JPanel panel, final boolean tall) {
        panel.removeAll();
        final boolean largerButtons = FModel.getPreferences().getPrefBoolean(FPref.UI_TOUCHSCREEN_OPTIMIZE);
        if (tall) {
            // the title, the message, a large OK, then Cancel and each intent on its own row
            panel.setLayout(new MigLayout("wrap 1, gap 0px!, insets 6px 8px 6px 8px, hidemode 3"));
            panel.add(lblGames, "w 10:100%, h 22px!");
            panel.add(messageScroller, "w 10:100%, h 0:100%, gaptop 2px!");
            panel.add(btnOK, "w 10:100%, h " + (largerButtons ? 56 : STACKED_OK) + "px!, gaptop 4px!");
            panel.add(btnCancel, "w 10:100%, h " + (largerButtons ? 56 : STACKED_CANCEL) + "px!, gaptop 4px!");
            for (final KeyedButton intent : intents()) {
                intent.setHorizontalAlignment(SwingConstants.LEFT);
                panel.add(intent, "w 10:100%, h " + STACKED_INTENT + "px!, gaptop 3px!");
            }
            panel.add(swAutoPass, "w 10:100%, h " + STACKED_SWITCH + "px!, gaptop 4px!");
            panel.add(swSkipNoActions, "w 10:100%, h " + STACKED_SWITCH + "px!, gaptop 2px!");
            return;
        }

        // OK and Cancel side by side, and the intents in one row under them
        panel.setLayout(new MigLayout("wrap 2, gap 0px!, insets 4px 6px 4px 6px, hidemode 3"));
        panel.add(lblGames, "span 2, w 10:100%, h 22px!");
        panel.add(messageScroller, "span 2, w 10:100%, h 0:100%");
        String constraints = largerButtons ? "w 10:50%, h 40%:40%:60px" : "w 10:50%, h 32px!";
        constraints += ", gaptop 2px!";
        panel.add(btnOK, constraints);
        panel.add(btnCancel, constraints);

        final JPanel row = new JPanel(new MigLayout("insets 0, gap 2px!, fill, hidemode 3"));
        row.setOpaque(false);
        for (final KeyedButton intent : intents()) {
            intent.setHorizontalAlignment(SwingConstants.LEFT);
            row.add(intent, "growx, sizegroupx intent, wmin 10, h 24px!");
        }
        panel.add(row, "span 2, w 10:100%, gaptop 2px!");
        final JPanel switches = new JPanel(new MigLayout("insets 0, gap 6px!, fill"));
        switches.setOpaque(false);
        switches.add(swAutoPass, "growx, sizegroupx switch, wmin 10, h 22px!");
        switches.add(swSkipNoActions, "growx, sizegroupx switch, wmin 10, h 22px!");
        panel.add(switches, "span 2, w 10:100%, gaptop 2px!");
    }

    // The stacked arrangement's row heights, and the least room a message keeps in it
    private static final int STACKED_OK = 36;
    private static final int STACKED_CANCEL = 30;
    private static final int STACKED_INTENT = 26;
    private static final int STACKED_SWITCH = 22;
    private static final int STACKED_MESSAGE = 30;

    // The height the stacked arrangement needs for what the panel shows now: the title, the message
    // if there is one, OK, Cancel, each visible intent and the two switches. A shorter panel puts its
    // buttons in rows instead.
    private int stackedHeight() {
        final boolean largerButtons = FModel.getPreferences().getPrefBoolean(FPref.UI_TOUCHSCREEN_OPTIMIZE);
        int height = 12 + 22 + 4 + (largerButtons ? 56 : STACKED_OK) + 4 + (largerButtons ? 56 : STACKED_CANCEL)
                + 4 + STACKED_SWITCH + 2 + STACKED_SWITCH;
        for (final KeyedButton intent : intents()) {
            if (intent.isVisible()) {
                height += 3 + STACKED_INTENT;
            }
        }
        if (messageScroller.isVisible()) {
            height += 2 + STACKED_MESSAGE;
        }
        return height;
    }

    /** Repaints the switches, after one was toggled from a key, the dock or a menu. */
    public void repaintSwitches() {
        swAutoPass.repaint();
        swSkipNoActions.repaint();
    }

    // The intents in the order they are offered: attacking first, then the stack, the turn and the yields
    private KeyedButton[] intents() {
        return new KeyedButton[] {btnAlphaStrike, btnRespond, btnPassTurn, btnClearYields};
    }

    /**
     * Shows each intent only while it can do something: Alpha Strike while you declare attackers,
     * Resolve stack with two or more items to pass through, Clear yields while a yield is running.
     * Passing the turn is always offered.
     */
    public void showIntents(final boolean attacking, final boolean stackToResolve, final boolean yielding) {
        if (btnAlphaStrike.isVisible() == attacking && btnRespond.isVisible() == stackToResolve
                && btnClearYields.isVisible() == yielding) {
            return;
        }
        btnAlphaStrike.setVisible(attacking);
        btnRespond.setVisible(stackToResolve);
        btnClearYields.setVisible(yielding);
        decision.revalidate();
        decision.repaint();
    }

    // Not focusable, so Space and Enter keep going to OK or Cancel
    private static KeyedButton intentButton() {
        final KeyedButton button = new KeyedButton("");
        button.setFont(FSkin.getRelativeFont(11));
        button.setFocusable(false);
        // FButton ignores margins, so the label's room from the edges comes from the border
        button.setBorder(BorderFactory.createEmptyBorder(0, 10, 0, 10));
        button.quiet = true;
        return button;
    }

    // An intent's short label, with the shortcut's full description as tooltip
    private void labelIntent(final FButton button, final String labelKey, final String descriptionKey) {
        button.setText(localizer.getMessage(labelKey));
        button.setToolTipText(localizer.getMessage(descriptionKey));
    }

    /** A labelled on/off switch, with the key that also toggles it, for a setting the player changes during play. */
    private static final class SwitchRow extends JComponent {
        private final String label;
        private final Supplier<String> key;
        private final BooleanSupplier on;

        SwitchRow(final String label, final String tooltip, final Supplier<String> key, final BooleanSupplier on, final Runnable toggle) {
            this.label = label;
            this.key = key;
            this.on = on;
            setToolTipText(tooltip);
            setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
            addMouseListener(new MouseAdapter() {
                @Override
                public void mouseClicked(final MouseEvent e) {
                    toggle.run();
                    repaint();
                }
            });
        }

        @Override
        protected void paintComponent(final Graphics g) {
            final Graphics2D g2 = (Graphics2D) g.create();
            g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g2.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
            final int h = getHeight();
            final boolean isOn = on.getAsBoolean();
            final Color text = FSkin.getColor(FSkin.Colors.CLR_TEXT).getColor();

            // the switch, at the right edge
            final int sw = 26, sh = 14, sx = getWidth() - sw - 2, sy = (h - sh) / 2;
            g2.setColor(isOn ? ModernPaint.accent() : FSkin.getColor(FSkin.Colors.CLR_INACTIVE).getColor());
            g2.fillRoundRect(sx, sy, sw, sh, sh, sh);
            g2.setColor(FSkin.getColor(FSkin.Colors.CLR_BORDERS).getColor());
            g2.drawRoundRect(sx, sy, sw, sh, sh, sh);
            g2.setColor(Color.WHITE);
            g2.fillOval(isOn ? sx + sw - sh + 2 : sx + 2, sy + 2, sh - 4, sh - 4);

            // the key, left of the switch
            int right = sx - 6;
            final String k = key.get();
            g2.setFont(FSkin.getRelativeFont(9).getBaseFont());
            FontMetrics fm = g2.getFontMetrics();
            if (k != null && !k.isEmpty()) {
                final int kw = fm.stringWidth(k), kh = fm.getAscent() + fm.getDescent();
                final int kx = right - kw - 3, ky = (h - kh) / 2;
                g2.setColor(new Color(text.getRed(), text.getGreen(), text.getBlue(), 150));
                g2.drawRoundRect(kx - 4, ky - 1, kw + 7, kh + 1, 6, 6);
                g2.drawString(k, kx, ky + fm.getAscent());
                right = kx - 10;
            }

            // the label, clipped to what is left
            g2.setFont(FSkin.getRelativeFont(11).getBaseFont());
            fm = g2.getFontMetrics();
            g2.setColor(text);
            String shown = label;
            while (shown.length() > 1 && fm.stringWidth(shown) > right - 2) {
                shown = shown.substring(0, shown.length() - 2) + "\u2026";
            }
            g2.drawString(shown, 2, (h - fm.getHeight()) / 2 + fm.getAscent());
            g2.dispose();
        }
    }

    /** A button that shows the key that also presses it, at its right edge. */
    private static final class KeyedButton extends FButton {
        private Supplier<String> key = () -> "";
        // an intent: on modern skins a quiet fill and outline, so OK stays the one strong button
        private boolean quiet;

        KeyedButton(final String label) {
            super(label);
        }

        void setKey(final Supplier<String> key0) {
            key = key0;
            repaint();
        }

        @Override
        protected void paintComponent(final Graphics g) {
            super.paintComponent(g);
            if (quiet && FSkinStyle.isModern()) {
                paintQuiet(g);
            }
            final String text = key.get();
            if (text == null || text.isEmpty()) {
                return;
            }
            final Graphics2D g2 = (Graphics2D) g.create();
            g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g2.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
            g2.setFont(FSkin.getRelativeFont(9).getBaseFont());
            final FontMetrics fm = g2.getFontMetrics();
            final int w = fm.stringWidth(text), h = fm.getAscent() + fm.getDescent();
            final int x = getWidth() - 10 - w, y = (getHeight() - h) / 2;
            final Color fg = getForeground();
            g2.setColor(new Color(fg.getRed(), fg.getGreen(), fg.getBlue(), isEnabled() ? 170 : 60));
            g2.drawRoundRect(x - 4, y - 1, w + 7, h + 1, 6, 6);
            g2.drawString(text, x, y + fm.getAscent());
            g2.dispose();
        }

        // Paints over the skin's button image with the inactive colour and a thin border, then the label again
        private void paintQuiet(final Graphics g) {
            final Color base = FSkin.getColor(FSkin.Colors.CLR_INACTIVE).getColor();
            final Color fill = getModel().isPressed() ? FSkin.getColor(FSkin.Colors.CLR_ACTIVE).getColor()
                    : getModel().isRollover() ? FSkin.getColor(FSkin.Colors.CLR_HOVER).getColor() : base;
            ModernPaint.fill(g, fill, 0, 0, getWidth(), getHeight());
            ModernPaint.outline(g, FSkin.getColor(FSkin.Colors.CLR_BORDERS).getColor(), getWidth(), getHeight());
            final Graphics2D g2 = (Graphics2D) g.create();
            g2.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
            g2.setFont(getFont());
            final FontMetrics fm = g2.getFontMetrics();
            final Color fg = getForeground();
            g2.setColor(new Color(fg.getRed(), fg.getGreen(), fg.getBlue(), isEnabled() ? 255 : 90));
            g2.drawString(getText(), getInsets().left, (getHeight() - fm.getHeight()) / 2 + fm.getAscent());
            g2.dispose();
        }
    }

    /* (non-Javadoc)
     * @see forge.gui.framework.IVDoc#setParentCell()
     */
    @Override
    public void setParentCell(final DragCell cell0) {
        this.parentCell = cell0;
    }

    /* (non-Javadoc)
     * @see forge.gui.framework.IVDoc#getParentCell()
     */
    @Override
    public DragCell getParentCell() {
        return this.parentCell;
    }

    /* (non-Javadoc)
     * @see forge.gui.framework.IVDoc#getDocumentID()
     */
    @Override
    public EDocID getDocumentID() {
        return EDocID.REPORT_MESSAGE;
    }

    /* (non-Javadoc)
     * @see forge.gui.framework.IVDoc#getLayoutControl()
     */
    @Override
    public CPrompt getLayoutControl() {
        return controller;
    }

    /* (non-Javadoc)
     * @see forge.gui.framework.IVDoc#getTabLabel()
     */
    @Override
    public DragTab getTabLabel() {
        return tab;
    }

    //========= Retrieval methods
    /** @return {@link javax.swing.JButton} */
    public FButton getBtnOK() {
        return this.btnOK;
    }

    /** @return {@link javax.swing.JButton} */
    public FButton getBtnCancel() {
        return this.btnCancel;
    }

    public FButton getBtnRespond() {
        return btnRespond;
    }

    public FButton getBtnPassTurn() {
        return btnPassTurn;
    }

    public FButton getBtnClearYields() {
        return btnClearYields;
    }

    public FButton getBtnAlphaStrike() {
        return btnAlphaStrike;
    }

    /** @return {@link javax.swing.JTextArea} */
    public FScrollPane getMessageScroller() {
        return this.messageScroller;
    }

    public FHtmlViewer getTarMessage() {
        return this.tarMessage;
    }

    /** @return {@link javax.swing.JLabel} */
    public JLabel getLblGames() {
        return this.lblGames;
    }
}
