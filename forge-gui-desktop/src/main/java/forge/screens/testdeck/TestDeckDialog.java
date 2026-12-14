package forge.screens.testdeck;

import java.awt.Dimension;
import java.awt.Font;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import javax.swing.ButtonGroup;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.SwingConstants;

import forge.deck.Deck;
import forge.deck.DeckProxy;
import forge.deck.DeckSection;
import forge.deck.DeckType;
import forge.deckchooser.FDeckChooser;
import forge.gui.FThreads;
import forge.gui.UiCommand;
import forge.item.PaperCard;
import forge.localinstance.properties.ForgePreferences.FPref;
import forge.model.FModel;
import forge.toolbox.FButton;
import forge.toolbox.FCheckBox;
import forge.toolbox.FComboBox;
import forge.toolbox.FLabel;
import forge.toolbox.FOptionPane;
import forge.toolbox.FPanel;
import forge.toolbox.FRadioButton;
import forge.toolbox.FSkin;
import forge.toolbox.FSkin.SkinColor;
import forge.toolbox.FSpinner;
import forge.toolbox.FTextArea;
import forge.toolbox.FTextField;
import forge.util.Localizer;
import forge.view.FDialog;
import net.miginfocom.swing.MigLayout;

/**
 * Asks how to test a deck: one match against a chosen or random opponent, a gauntlet, or a goldfish, where
 * opponents come from, and how long a match is. Sections that do not apply to the current choice are hidden.
 * Remembers the last choices per format.
 */
public final class TestDeckDialog {
    private static final Set<DeckType> DEFAULT_SOURCES = EnumSet.of(
            DeckType.CUSTOM_DECK, DeckType.PRECONSTRUCTED_DECK,
            DeckType.PRECON_COMMANDER_DECK, DeckType.RANDOM_COMMANDER_DECK);
    private static final int DEFAULT_OPPONENTS = 3;
    private static final int WIDTH = 560;
    private static final int SOURCES_GAP = 16;

    /** The last choices for each format, kept while Forge runs. */
    private static final Map<TestDeckFormat, TestDeckSettings> LAST = new HashMap<>();

    private final Localizer localizer = Localizer.getInstance();
    private final SkinColor mutedText = FSkin.getColor(FSkin.Colors.CLR_TEXT).alphaColor(170);
    private final TestDeckFormat format;
    private final boolean useGamesInMatch;
    private final FDialog dialog = new FDialog();
    private final JPanel content = transparentPanel("insets 0, gap 0, wrap 1, hidemode 3", "[" + WIDTH + "px!]");
    private final Choice oneOpponent;
    private final Choice gauntlet;
    private final Choice goldfish;
    private final JPanel opponentSection = transparentPanel("insets 0, gap 0, wrap 1", "[grow]");
    private final JPanel gauntletSection = transparentPanel("insets 0, gap 8");
    private final JPanel sourcesSection = transparentPanel("insets 0, gap 0, wrap 1, hidemode 3");
    private final FRadioButton rbChosenDeck;
    private final FRadioButton rbRandomDeck;
    private final FTextField txtChosenDeck;
    private final FButton btnChoose;
    private final FSpinner spnOpponents;
    private final FCheckBox chkMirror;
    private final Map<DeckType, FCheckBox> sourceBoxes = new LinkedHashMap<>();
    private final FComboBox<String> cbxFolder = new FComboBox<>();
    private final List<TestDeckFormat.MyDecksFolder> myDecksFolders;
    private final FLabel lblFolderHint = label("", 12, false);
    private final FPanel btnBestOf1;
    private final FPanel btnBestOf3;
    private final FButton btnStart;
    private int bestOf = 1;
    private Deck chosenDeck;
    private FDeckChooser opponentChooser;
    private boolean started;

    /** Shows the dialog for testing {@code deck} as {@code format}; returns the choices, or null if cancelled. */
    public static TestDeckSettings show(final Deck deck, final TestDeckFormat format) {
        return show(deck, format, false);
    }

    /**
     * As {@link #show(Deck, TestDeckFormat)}; with {@code useGamesInMatch}, as from the lobby, a match is as long
     * as the Games in match setting, which the lobby shows next to Start.
     */
    public static TestDeckSettings show(final Deck deck, final TestDeckFormat format, final boolean useGamesInMatch) {
        return new TestDeckDialog(deck, format, useGamesInMatch).show();
    }

    private TestDeckDialog(final Deck deck, final TestDeckFormat format, final boolean useGamesInMatch) {
        this.format = format;
        this.useGamesInMatch = useGamesInMatch;
        final TestDeckSettings last = LAST.get(format);

        // the deck being tested, and whether it conforms to the format
        content.add(label(deck.getName(), 18, true), "growx");
        final FLabel lblSummary = label(summary(deck), 13, false);
        lblSummary.setForeground(mutedText);
        content.add(lblSummary, "growx, gapbottom 10");
        final String problem = format.legalityProblem(deck);
        if (problem != null) {
            final FPanel warning = new FPanel(new MigLayout("insets 6 10 6 10, gap 0"));
            warning.setBorderColor(FSkin.getColor(FSkin.Colors.CLR_PHASE_ACTIVE_ENABLED));
            warning.setCornerDiameter(6);
            // a text area, which wraps, as the problem can be longer than the dialog is wide
            final FTextArea txtProblem = new FTextArea(localizer.getMessage("lblTestDeckNotLegal", format.displayName(), problem));
            txtProblem.setFont(FSkin.getFont(13));
            // its preferred height follows its width, so give it the width it will have before the dialog is packed
            txtProblem.setSize(WIDTH - 20, Short.MAX_VALUE);
            warning.add(txtProblem, "growx, pushx");
            content.add(warning, "growx, gapbottom 10");
        }

        // what to play against, as one card per choice
        oneOpponent = new Choice("lblTestOneOpponent", localizer.getMessage("lblTestOneOpponentDetail"), true);
        gauntlet = new Choice("lblTestGauntlet", format.allowsGauntlet()
                ? localizer.getMessage("lblTestGauntletDetail") : localizer.getMessage("lblTestGauntletUnavailable"),
                format.allowsGauntlet());
        goldfish = new Choice("lblTestGoldfish", localizer.getMessage("lblTestGoldfishDetail"), true);
        group(oneOpponent.radio, gauntlet.radio, goldfish.radio);
        content.add(heading("lblTestPlayAgainst"), "gapbottom 4");
        content.add(oneOpponent, "growx, gapbottom 4");
        content.add(gauntlet, "growx, gapbottom 4");
        content.add(goldfish, "growx, gapbottom 10");

        // the opponent of a single match
        rbChosenDeck = new FRadioButton(localizer.getMessage("lblTestChosenDeck"));
        rbRandomDeck = new FRadioButton(localizer.getMessage("lblTestRandomOpponent"));
        group(rbChosenDeck, rbRandomDeck);
        txtChosenDeck = new FTextField.Builder().readonly().ghostText(localizer.getMessage("lblTestNoDeckChosen")).build();
        btnChoose = new FButton(localizer.getMessage("lblChoose"));
        btnChoose.addActionListener(e -> chooseOpponentDeck());
        final JPanel chosenRow = transparentPanel("insets 0, gap 8");
        chosenRow.add(rbChosenDeck);
        chosenRow.add(txtChosenDeck, "pushx, growx, wmin 120px, h 26px!");
        chosenRow.add(btnChoose, "w 110px!, h 28px!");
        opponentSection.add(heading("lblTestOpponentDeck"), "gapbottom 4");
        opponentSection.add(chosenRow, "growx, gapbottom 2");
        opponentSection.add(rbRandomDeck);
        content.add(opponentSection, "growx, gapbottom 10");

        // the size of a gauntlet
        spnOpponents = new FSpinner.Builder().minValue(1).maxValue(10).initialValue(DEFAULT_OPPONENTS).build();
        gauntletSection.add(heading("lblTestOpponents"));
        gauntletSection.add(spnOpponents, "w 60px!, h 26px!");
        final FLabel lblOpponentsHint = label(localizer.getMessage("lblTestOpponentsHint"), 13, false);
        lblOpponentsHint.setForeground(mutedText);
        gauntletSection.add(lblOpponentsHint);
        chkMirror = new FCheckBox(localizer.getMessage("lblTestIncludeMirror"));
        gauntletSection.add(chkMirror, "newline, span, gaptop 4");
        content.add(gauntletSection, "growx, gapbottom 10");

        // where random opponents come from
        sourcesSection.add(label(format.legality() == null
                ? localizer.getMessage("lblTestOpponentSources")
                : localizer.getMessage("lblTestOpponentSourcesLegal", format.displayName()), 13, true), "gapbottom 4");
        // the user's own decks are left out when none of them can be drawn, as when none is legal in the format
        myDecksFolders = format.myDecksFolders(deck);
        final boolean anyMyDecks = myDecksFolders.get(0).legal() > 0;
        final List<FCheckBox> otherBoxes = new ArrayList<>();
        for (final DeckType type : format.sources()) {
            if (type == format.myDecksType() && !anyMyDecks) {
                continue;
            }
            final FCheckBox box = new FCheckBox(format.sourceLabel(type));
            box.addItemListener(e -> update());
            sourceBoxes.put(type, box);
            if (type != format.myDecksType()) {
                otherBoxes.add(box);
            }
        }
        // the user's own decks on a row of their own, with the folder they are drawn from when they keep decks in
        // folders holding decks that can be drawn
        final FCheckBox myDecks = sourceBoxes.get(format.myDecksType());
        if (myDecks != null) {
            cbxFolder.addItem(localizer.getMessage("lblTestAllFolders"));
            for (final TestDeckFormat.MyDecksFolder folder : myDecksFolders.subList(1, myDecksFolders.size())) {
                cbxFolder.addItem(folder.path());
            }
            final JPanel myDecksRow = transparentPanel("insets 0, gap 8");
            myDecksRow.add(myDecks);
            if (myDecksFolders.size() > 1) {
                myDecksRow.add(label(localizer.getMessage("lblTestMyDecksFolder"), 13, false), "gapleft 8");
                myDecksRow.add(cbxFolder, "wmin 180px, wmax 300px, h 26px!");
            }
            lblFolderHint.setForeground(mutedText);
            sourcesSection.add(subheading("lblTestYourDecks"), "gaptop 2");
            sourcesSection.add(myDecksRow);
            sourcesSection.add(lblFolderHint, "gapleft 4");
            sourcesSection.add(subheading("lblTestOtherSources"), "gaptop 6");
        }
        // two columns when they fit the dialog's width, as longer languages may not
        int leftWidth = 0;
        int rightWidth = 0;
        for (int i = 0; i < otherBoxes.size(); i++) {
            final int width = otherBoxes.get(i).getPreferredSize().width;
            if (i % 2 == 0) {
                leftWidth = Math.max(leftWidth, width);
            } else {
                rightWidth = Math.max(rightWidth, width);
            }
        }
        final boolean twoColumns = leftWidth + SOURCES_GAP + rightWidth <= WIDTH;
        final JPanel sourcesGrid = transparentPanel("insets 0, gap " + SOURCES_GAP + " 2, wrap " + (twoColumns ? 2 : 1));
        for (final FCheckBox box : otherBoxes) {
            sourcesGrid.add(box);
        }
        sourcesSection.add(sourcesGrid, "growx");
        content.add(sourcesSection, "growx, gapbottom 10");

        // how long a match is
        btnBestOf1 = lengthToggle(1);
        btnBestOf3 = lengthToggle(3);
        final JPanel lengthRow = transparentPanel("insets 0, gap 10");
        lengthRow.add(heading("lblTestMatchLength"));
        if (useGamesInMatch) {
            final FLabel lblLength = label(localizer.getMessage("lblTestLobbyMatchLength", gamesInMatch()), 13, false);
            lblLength.setForeground(mutedText);
            lengthRow.add(lblLength);
        } else {
            lengthRow.add(btnBestOf1, "sg length, wmin 100px, h 28px!");
            lengthRow.add(btnBestOf3, "sg length, wmin 100px, h 28px!");
        }
        content.add(lengthRow, "growx");

        // what is remembered, and the two ways out
        btnStart = new FButton(localizer.getMessage("lblStart"));
        btnStart.addActionListener(e -> {
            started = true;
            dialog.setVisible(false);
        });
        final FButton btnCancel = new FButton(localizer.getMessage("lblCancel"));
        btnCancel.addActionListener(e -> dialog.setVisible(false));
        final FLabel lblKept = label(localizer.getMessage("lblTestChoicesKept"), 12, false);
        lblKept.setForeground(mutedText);
        final JPanel footer = transparentPanel("insets 0, gap 8");
        footer.add(lblKept, "pushx, growx");
        footer.add(btnStart, "sg footer, wmin 110px, h 30px!");
        footer.add(btnCancel, "sg footer, wmin 110px, h 30px!");

        dialog.setTitle(localizer.getMessage("lblTestDeck"));
        dialog.add(content, "w " + WIDTH + "px!, wrap");
        dialog.add(footer, "w " + WIDTH + "px!, gaptop 14");
        dialog.getRootPane().setDefaultButton(btnStart);

        restore(last);
        prepareOpponentChooser();
        for (final FRadioButton rb : List.of(oneOpponent.radio, gauntlet.radio, goldfish.radio, rbChosenDeck, rbRandomDeck)) {
            rb.addItemListener(e -> update());
        }
        cbxFolder.addActionListener(e -> update());
    }

    /** A choice of what to play against: a card with a radio button and a line saying what it means. */
    private final class Choice extends FPanel {
        private final FRadioButton radio;
        private final FLabel lblDetail;

        private Choice(final String titleKey, final String detail, final boolean enabled) {
            super(new MigLayout("insets 6 10 6 10, gap 10"));
            setCornerDiameter(8);
            setHoverable(enabled);
            radio = new FRadioButton(localizer.getMessage(titleKey));
            radio.setOpaque(false);
            radio.setEnabled(enabled);
            lblDetail = label(detail, 13, false);
            lblDetail.setForeground(mutedText);
            add(radio);
            add(lblDetail, "pushx, growx");
            // the whole card selects the choice, not only the radio button
            setCommand((UiCommand) () -> {
                if (radio.isEnabled()) {
                    radio.setSelected(true);
                }
            });
        }

        private void refresh() {
            setSelected(radio.isSelected());
        }
    }

    private static JPanel transparentPanel(final String layout) {
        return transparentPanel(layout, "");
    }

    /** A panel with column constraints, such as "[grow]" for a column that takes the panel's free width. */
    private static JPanel transparentPanel(final String layout, final String columns) {
        final JPanel panel = new JPanel(new MigLayout(layout, columns));
        panel.setOpaque(false);
        return panel;
    }

    /** A match length button, shown selected as the choice cards are. */
    private FPanel lengthToggle(final int games) {
        final FPanel toggle = new FPanel(new MigLayout("insets 0 10 0 10, gap 0, al center center"));
        toggle.setCornerDiameter(8);
        toggle.setHoverable(true);
        toggle.add(label(localizer.getMessage("lblTestBestOf", games), 13, false));
        toggle.setCommand((UiCommand) () -> setBestOf(games));
        return toggle;
    }

    private static FLabel label(final String text, final int size, final boolean bold) {
        return new FLabel.Builder().text(text).fontSize(size).fontStyle(bold ? Font.BOLD : Font.PLAIN)
                .fontAlign(SwingConstants.LEFT).build();
    }

    private FLabel heading(final String key) {
        return label(localizer.getMessage(key), 13, true);
    }

    private FLabel subheading(final String key) {
        final FLabel subheading = label(localizer.getMessage(key), 13, false);
        subheading.setForeground(mutedText);
        return subheading;
    }

    private static int gamesInMatch() {
        return FModel.getPreferences().getPrefInt(FPref.UI_MATCHES_PER_GAME);
    }

    private static void group(final FRadioButton... buttons) {
        final ButtonGroup group = new ButtonGroup();
        for (final FRadioButton button : buttons) {
            group.add(button);
        }
    }

    private String summary(final Deck deck) {
        final int main = deck.getMain().countAll();
        if (format.isConstructed()) {
            final int side = deck.has(DeckSection.Sideboard) ? deck.get(DeckSection.Sideboard).countAll() : 0;
            return localizer.getMessage("lblTestDeckSummary", format.displayName(), main, side);
        }
        final List<String> names = new ArrayList<>();
        for (final PaperCard commander : deck.getCommanders()) {
            names.add(commander.getName());
        }
        return localizer.getMessage("lblTestDeckSummaryCommander", format.displayName(), String.join(", ", names), main);
    }

    private void restore(final TestDeckSettings last) {
        final TestDeckSettings.Mode mode = last == null ? TestDeckSettings.Mode.ONE_OPPONENT : last.mode();
        if (mode == TestDeckSettings.Mode.GAUNTLET && gauntlet.radio.isEnabled()) {
            gauntlet.radio.setSelected(true);
        } else if (mode == TestDeckSettings.Mode.GOLDFISH) {
            goldfish.radio.setSelected(true);
        } else {
            oneOpponent.radio.setSelected(true);
        }
        chosenDeck = last == null ? null : last.opponentDeck();
        (chosenDeck != null ? rbChosenDeck : rbRandomDeck).setSelected(true);
        txtChosenDeck.setText(chosenDeck != null ? chosenDeck.getName() : "");
        spnOpponents.setValue(last == null ? DEFAULT_OPPONENTS : last.opponents());
        chkMirror.setSelected(last != null && last.mirror());
        for (final Map.Entry<DeckType, FCheckBox> entry : sourceBoxes.entrySet()) {
            entry.getValue().setSelected(last == null ? DEFAULT_SOURCES.contains(entry.getKey()) : last.sources().contains(entry.getKey()));
        }
        // a folder that no longer holds decks falls back to all of them; the list is empty when none can be drawn
        if (cbxFolder.getItemCount() > 0) {
            cbxFolder.setSelectedIndex(0);
        }
        if (last != null && !last.myDecksFolder().isEmpty()) {
            for (int i = 1; i < cbxFolder.getItemCount(); i++) {
                if (cbxFolder.getItemAt(i).equals(last.myDecksFolder())) {
                    cbxFolder.setSelectedIndex(i);
                }
            }
        }
        setBestOf(last != null && last.gamesPerMatch() == 3 ? 3 : 1);
    }

    private void setBestOf(final int games) {
        bestOf = games;
        btnBestOf1.setSelected(games == 1);
        btnBestOf3.setSelected(games == 3);
    }

    /**
     * Builds the opponent deck list before Choose is clicked. The list works out each deck's colours, formats, set
     * and AI status as it paints, which can take seconds with many decks, so that is done now in the background.
     */
    private void prepareOpponentChooser() {
        opponentChooser = new FDeckChooser(null, true, format.gameType(), !format.isConstructed());
        opponentChooser.initialize(format.myDecksType());
        opponentChooser.populate();
        // only decks legal in the format, as the lobby's deck lists do
        opponentChooser.getLstDecks().setRequiredFormat(format.legality());
        final List<DeckProxy> decks = opponentChooser.getLstDecks().getPool().toFlatList();
        FThreads.invokeInBackgroundThread(() -> {
            for (final DeckProxy proxy : decks) {
                proxy.getColor();
                proxy.getFormatsString();
                proxy.getExhaustiveFormats();
                proxy.getEdition();
                proxy.getAI();
                proxy.getMainSize();
                proxy.getSideSize();
            }
        });
    }

    private void chooseOpponentDeck() {
        final Dimension parentSize = JOptionPane.getRootFrame().getSize();
        opponentChooser.setMinimumSize(new Dimension(parentSize.width / 2, parentSize.height - 200));
        final FOptionPane chooserPane = new FOptionPane(null, localizer.getMessage("lblSelectOpponentDeck"), null, opponentChooser,
                List.of(localizer.getMessage("lblOK"), localizer.getMessage("lblCancel")), 0);
        chooserPane.setDefaultFocus(opponentChooser);
        // a double click or Enter accepts the deck
        opponentChooser.getLstDecks().setItemActivateCommand((UiCommand) () -> chooserPane.setResult(0));
        chooserPane.setVisible(true);
        final int result = chooserPane.getResult();
        chooserPane.dispose();
        final Deck deck = result == 0 ? opponentChooser.getDeck() : null;
        if (deck == null) {
            return;
        }
        chosenDeck = deck;
        txtChosenDeck.setText(deck.getName());
        rbChosenDeck.setSelected(true);
        update();
    }

    /** Shows the sections that apply to the current choices, and enables Start only when they are complete. */
    private void update() {
        final boolean single = oneOpponent.radio.isSelected();
        final boolean isGauntlet = gauntlet.radio.isSelected();
        final boolean isGoldfish = goldfish.radio.isSelected();
        oneOpponent.refresh();
        gauntlet.refresh();
        goldfish.refresh();

        final boolean useSources = isGauntlet || single && rbRandomDeck.isSelected();
        opponentSection.setVisible(single);
        gauntletSection.setVisible(isGauntlet);
        sourcesSection.setVisible(useSources);

        boolean anySource = false;
        for (final FCheckBox box : sourceBoxes.values()) {
            anySource |= box.isSelected();
        }
        final FCheckBox myDecks = sourceBoxes.get(format.myDecksType());
        cbxFolder.setEnabled(myDecks != null && myDecks.isSelected());
        // when some decks of the folder are not legal in the format, say that only the others are drawn
        final TestDeckFormat.MyDecksFolder folder = myDecksFolders.get(Math.max(cbxFolder.getSelectedIndex(), 0));
        lblFolderHint.setText(localizer.getMessage("lblTestLegalInFolder", format.displayName(), folder.legal(), folder.total()));
        lblFolderHint.setVisible(myDecks != null && myDecks.isSelected() && folder.legal() < folder.total());
        btnStart.setEnabled(isGoldfish || (useSources ? anySource : chosenDeck != null));

        // the dialog grows and shrinks with the sections shown, keeping its top where it is
        if (dialog.isVisible()) {
            dialog.pack();
        }
    }

    private TestDeckSettings show() {
        update();
        dialog.pack();
        dialog.setVisible(true);
        dialog.dispose();
        if (!started) {
            return null;
        }

        final List<DeckType> sources = new ArrayList<>();
        for (final Map.Entry<DeckType, FCheckBox> entry : sourceBoxes.entrySet()) {
            if (entry.getValue().isSelected()) {
                sources.add(entry.getKey());
            }
        }
        final TestDeckSettings settings = new TestDeckSettings(
                gauntlet.radio.isSelected() ? TestDeckSettings.Mode.GAUNTLET
                        : goldfish.radio.isSelected() ? TestDeckSettings.Mode.GOLDFISH : TestDeckSettings.Mode.ONE_OPPONENT,
                chkMirror.isSelected(),
                rbChosenDeck.isSelected() ? chosenDeck : null,
                sources,
                cbxFolder.getSelectedIndex() > 0 ? cbxFolder.getSelectedItem() : "",
                ((Number) spnOpponents.getValue()).intValue(),
                useGamesInMatch ? gamesInMatch() : bestOf);
        LAST.put(format, settings);
        return settings;
    }
}
