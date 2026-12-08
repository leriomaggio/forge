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
import forge.toolbox.FLabel;
import forge.toolbox.FOptionPane;
import forge.toolbox.FRadioButton;
import forge.toolbox.FSpinner;
import forge.util.Localizer;
import net.miginfocom.swing.MigLayout;

/**
 * Asks how to test a deck: one match against a chosen or random opponent, or a gauntlet,
 * where opponents come from, and how long a match is. Remembers the last choices per format.
 */
public final class TestDeckDialog {
    private static final Set<DeckType> DEFAULT_SOURCES = EnumSet.of(
            DeckType.CUSTOM_DECK, DeckType.PRECONSTRUCTED_DECK,
            DeckType.PRECON_COMMANDER_DECK, DeckType.RANDOM_COMMANDER_DECK);
    private static final int DEFAULT_OPPONENTS = 3;

    /** The last choices for each format, kept while Forge runs. */
    private static final Map<TestDeckFormat, TestDeckSettings> LAST = new HashMap<>();

    private final Localizer localizer = Localizer.getInstance();
    private final TestDeckFormat format;
    private final boolean useGamesInMatch;
    private final JPanel panel = new JPanel(new MigLayout("insets 0, gap 0, wrap 1"));
    private final FRadioButton rbOneOpponent;
    private final FRadioButton rbGauntlet;
    private final FRadioButton rbGoldfish;
    private final FRadioButton rbChosenDeck;
    private final FRadioButton rbRandomDeck;
    private final FLabel lblChosenDeck = new FLabel.Builder().fontSize(13).build();
    private final FButton btnChoose;
    private final FSpinner spnOpponents;
    private final Map<DeckType, FCheckBox> sourceBoxes = new LinkedHashMap<>();
    private final FRadioButton rbBestOf1;
    private final FRadioButton rbBestOf3;
    private Deck chosenDeck;
    private FDeckChooser opponentChooser;
    private FOptionPane optionPane;

    /** Shows the dialog for testing {@code deck} as {@code format}; returns the choices, or null if cancelled. */
    public static TestDeckSettings show(final Deck deck, final TestDeckFormat format) {
        return show(deck, format, false);
    }

    /**
     * As {@link #show(Deck, TestDeckFormat)}; with {@code useGamesInMatch}, as from the lobby, a single match too
     * is as long as the Games in match setting, which the lobby shows next to Start.
     */
    public static TestDeckSettings show(final Deck deck, final TestDeckFormat format, final boolean useGamesInMatch) {
        return new TestDeckDialog(deck, format, useGamesInMatch).show();
    }

    private TestDeckDialog(final Deck deck, final TestDeckFormat format, final boolean useGamesInMatch) {
        this.format = format;
        this.useGamesInMatch = useGamesInMatch;
        final TestDeckSettings last = LAST.get(format);
        panel.setOpaque(false);

        panel.add(new FLabel.Builder().text(deck.getName()).fontSize(16).fontStyle(Font.BOLD).build(), "growx");
        panel.add(new FLabel.Builder().text(summary(deck)).fontSize(13).build(), "growx, gapbottom 6");
        final String problem = format.legalityProblem(deck);
        if (problem != null) {
            panel.add(new FLabel.Builder().text(localizer.getMessage("lblTestDeckNotLegal", format.displayName(), problem))
                    .fontSize(13).build(), "growx, gapbottom 6");
        }

        rbOneOpponent = new FRadioButton(localizer.getMessage("lblTestOneOpponent"));
        rbGauntlet = new FRadioButton(localizer.getMessage("lblTestGauntlet"));
        rbGoldfish = new FRadioButton(localizer.getMessage("lblTestGoldfish"));
        group(rbOneOpponent, rbGauntlet, rbGoldfish);
        if (!format.allowsGauntlet()) {
            rbGauntlet.setEnabled(false);
            rbGauntlet.setToolTipText(localizer.getMessage("lblTestGauntletUnavailable"));
        }
        addHeading("lblTestPlayAgainst");
        panel.add(rbOneOpponent);
        panel.add(rbGauntlet);
        panel.add(rbGoldfish, "gapbottom 6");

        rbChosenDeck = new FRadioButton(localizer.getMessage("lblTestChosenDeck"));
        rbRandomDeck = new FRadioButton(localizer.getMessage("lblTestRandomOpponent"));
        group(rbChosenDeck, rbRandomDeck);
        btnChoose = new FButton(localizer.getMessage("lblChoose"));
        btnChoose.addActionListener(e -> chooseOpponentDeck());
        addHeading("lblTestOpponentDeck");
        final JPanel chosenRow = new JPanel(new MigLayout("insets 0, gap 6"));
        chosenRow.setOpaque(false);
        chosenRow.add(rbChosenDeck);
        chosenRow.add(lblChosenDeck, "pushx, growx, wmin 120, gapright 12");
        chosenRow.add(btnChoose, "w 120px!, h 30px!");
        panel.add(chosenRow, "growx");
        panel.add(rbRandomDeck, "gapbottom 6");

        spnOpponents = new FSpinner.Builder().minValue(1).maxValue(10).initialValue(DEFAULT_OPPONENTS).build();
        final JPanel opponentsRow = new JPanel(new MigLayout("insets 0, gap 6"));
        opponentsRow.setOpaque(false);
        opponentsRow.add(new FLabel.Builder().text(localizer.getMessage("lblTestOpponents")).fontSize(13).fontStyle(Font.BOLD).build());
        opponentsRow.add(spnOpponents, "w 60px!, h 26px!");
        panel.add(opponentsRow, "gapbottom 6");

        panel.add(new FLabel.Builder().fontSize(13).fontStyle(Font.BOLD).text(format.legality() == null
                ? localizer.getMessage("lblTestOpponentSources")
                : localizer.getMessage("lblTestOpponentSourcesLegal", format.displayName())).build(), "gapbottom 2");
        final JPanel sourcesPanel = new JPanel(new MigLayout("insets 0, gap 12 2, wrap 2"));
        sourcesPanel.setOpaque(false);
        for (final DeckType type : format.sources()) {
            final FCheckBox box = new FCheckBox(format.sourceLabel(type));
            box.addItemListener(e -> update());
            sourceBoxes.put(type, box);
            sourcesPanel.add(box);
        }
        panel.add(sourcesPanel, "growx, gapbottom 6");

        rbBestOf1 = new FRadioButton(localizer.getMessage("lblTestBestOf", 1));
        rbBestOf3 = new FRadioButton(localizer.getMessage("lblTestBestOf", 3));
        group(rbBestOf1, rbBestOf3);
        addHeading("lblTestMatchLength");
        final JPanel lengthRow = new JPanel(new MigLayout("insets 0, gap 12"));
        lengthRow.setOpaque(false);
        lengthRow.add(rbBestOf1);
        lengthRow.add(rbBestOf3);
        panel.add(lengthRow);
        panel.add(new FLabel.Builder().fontSize(12).text(localizer.getMessage(
                useGamesInMatch ? "lblTestLobbyMatchLength" : "lblTestGauntletMatchLength", gamesInMatch())).build());

        restore(last);
        prepareOpponentChooser();
        for (final FRadioButton rb : List.of(rbOneOpponent, rbGauntlet, rbGoldfish, rbChosenDeck, rbRandomDeck)) {
            rb.addItemListener(e -> update());
        }
    }

    private static int gamesInMatch() {
        return FModel.getPreferences().getPrefInt(FPref.UI_MATCHES_PER_GAME);
    }

    private void addHeading(final String key) {
        panel.add(new FLabel.Builder().text(localizer.getMessage(key)).fontSize(13).fontStyle(Font.BOLD).build(), "gapbottom 2");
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
        if (mode == TestDeckSettings.Mode.GAUNTLET && rbGauntlet.isEnabled()) {
            rbGauntlet.setSelected(true);
        } else if (mode == TestDeckSettings.Mode.GOLDFISH) {
            rbGoldfish.setSelected(true);
        } else {
            rbOneOpponent.setSelected(true);
        }
        chosenDeck = last == null ? null : last.opponentDeck();
        (chosenDeck != null ? rbChosenDeck : rbRandomDeck).setSelected(true);
        lblChosenDeck.setText(chosenDeck != null ? chosenDeck.getName() : localizer.getMessage("lblTestNoDeckChosen"));
        spnOpponents.setValue(last == null ? DEFAULT_OPPONENTS : last.opponents());
        for (final Map.Entry<DeckType, FCheckBox> entry : sourceBoxes.entrySet()) {
            entry.getValue().setSelected(last == null ? DEFAULT_SOURCES.contains(entry.getKey()) : last.sources().contains(entry.getKey()));
        }
        (last != null && last.gamesPerMatch() == 3 ? rbBestOf3 : rbBestOf1).setSelected(true);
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
        lblChosenDeck.setText(deck.getName());
        rbChosenDeck.setSelected(true);
        update();
    }

    /** Enables what applies to the current choices, and Start only when they are complete. */
    private void update() {
        final boolean oneOpponent = rbOneOpponent.isSelected();
        final boolean gauntlet = rbGauntlet.isSelected();
        final boolean goldfish = rbGoldfish.isSelected();
        final boolean random = rbRandomDeck.isSelected();
        rbChosenDeck.setEnabled(oneOpponent);
        rbRandomDeck.setEnabled(oneOpponent);
        btnChoose.setEnabled(oneOpponent);
        spnOpponents.setEnabled(gauntlet);
        rbBestOf1.setEnabled(!gauntlet && !useGamesInMatch);
        rbBestOf3.setEnabled(!gauntlet && !useGamesInMatch);
        final boolean useSources = gauntlet || oneOpponent && random;
        boolean anySource = false;
        for (final FCheckBox box : sourceBoxes.values()) {
            box.setEnabled(useSources);
            anySource |= box.isSelected();
        }
        if (optionPane != null) {
            optionPane.setButtonEnabled(0, goldfish || (useSources ? anySource : chosenDeck != null));
        }
    }

    private TestDeckSettings show() {
        optionPane = new FOptionPane(null, localizer.getMessage("lblTestDeck"), null, panel,
                List.of(localizer.getMessage("lblStart"), localizer.getMessage("lblCancel")), 0);
        update();
        optionPane.setVisible(true);
        final int result = optionPane.getResult();
        optionPane.dispose();
        if (result != 0) {
            return null;
        }

        final List<DeckType> sources = new ArrayList<>();
        for (final Map.Entry<DeckType, FCheckBox> entry : sourceBoxes.entrySet()) {
            if (entry.getValue().isSelected()) {
                sources.add(entry.getKey());
            }
        }
        final TestDeckSettings settings = new TestDeckSettings(
                rbGauntlet.isSelected() ? TestDeckSettings.Mode.GAUNTLET
                        : rbGoldfish.isSelected() ? TestDeckSettings.Mode.GOLDFISH : TestDeckSettings.Mode.ONE_OPPONENT,
                rbChosenDeck.isSelected() ? chosenDeck : null,
                sources,
                ((Number) spnOpponents.getValue()).intValue(),
                useGamesInMatch ? gamesInMatch() : rbBestOf3.isSelected() ? 3 : 1);
        LAST.put(format, settings);
        return settings;
    }
}
