package forge.screens.match.views;

import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Cursor;
import java.awt.Font;
import java.awt.FontMetrics;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.awt.geom.Ellipse2D;
import java.awt.geom.Path2D;
import java.awt.geom.RoundRectangle2D;

import java.util.ArrayList;
import java.util.List;

import javax.swing.JPanel;
import javax.swing.SwingUtilities;

import forge.game.phase.PhaseType;
import forge.game.player.PlayerView;
import forge.gui.framework.DragCell;
import forge.gui.framework.DragTab;
import forge.gui.framework.EDocID;
import forge.gui.framework.IVDoc;
import forge.screens.match.TurnTracker;
import forge.screens.match.controllers.CPhases;
import forge.toolbox.FSkin;
import forge.toolbox.special.PhaseLabel;
import forge.util.Localizer;
import forge.view.arcane.motion.MotionStage;
import forge.view.arcane.util.Animation;
import forge.view.arcane.util.Easing;
import net.miginfocom.swing.MigLayout;

/**
 * A dockable ladder of the turn's steps. The current step is filled in the
 * active phase colour. The dots beside each step are the stops: on the left
 * one column per opponent, on the right one for your turns. Clicking a dot toggles the
 * same stop as the phase strip on the player's field, and right-clicking it
 * sets or clears a yield marker there, drawn as a chevron.
 */
public class VPhases implements IVDoc<CPhases> {
    /** The steps with stops, in turn order, as on the field's phase strip. */
    public static final PhaseType[] STEPS = {
            PhaseType.UPKEEP, PhaseType.DRAW, PhaseType.MAIN1, PhaseType.COMBAT_BEGIN,
            PhaseType.COMBAT_DECLARE_ATTACKERS, PhaseType.COMBAT_DECLARE_BLOCKERS,
            PhaseType.COMBAT_FIRST_STRIKE_DAMAGE, PhaseType.COMBAT_DAMAGE, PhaseType.COMBAT_END,
            PhaseType.MAIN2, PhaseType.END_OF_TURN, PhaseType.CLEANUP };

    private static final int MAX_ROW = 26;
    private static final int DOT = 10;
    private static final int DOT_ZONE = 24;
    // the width of each opponent's column when there is more than one
    private static final int OPP_COLUMN = 14;
    // the height of each row of dots in the bar
    private static final int BAR_DOT_ROW = 14;
    // the bar's turn block, the room between its phases and the height of their names
    private static final int TURN_BLOCK = 190;
    private static final int GROUP_GAP = 10;
    private static final int GROUP_HEAD = 13;
    // where each of the five phases starts in STEPS: beginning, main, combat, main, ending
    private static final int[] GROUP_START = {0, 2, 3, 9, 10, 12};
    private static final String[] GROUP_KEYS = {
            "lblPhaseGroupBeginning", "lblPhaseGroupMain", "lblPhaseGroupCombat", "lblPhaseGroupMain", "lblPhaseGroupEnding" };

    private static int groupOf(final int step) {
        for (int g = GROUP_START.length - 2; g >= 0; g--) {
            if (step >= GROUP_START[g]) {
                return g;
            }
        }
        return 0;
    }

    private DragCell parentCell;
    private final DragTab tab = new DragTab(Localizer.getInstance().getMessage("lblPhasesTab"));
    private final Ladder ladder = new Ladder();
    private static final long SLIDE_MILLIS = 200;
    private final CPhases controller;

    public VPhases(final CPhases controller) {
        this.controller = controller;
    }

    @Override
    public void populate() {
        parentCell.getBody().removeAll();
        parentCell.getBody().setLayout(new MigLayout("insets 2px 4px 2px 4px, gap 0"));
        parentCell.getBody().add(ladder, "grow, push");
    }

    /** Repaints the ladder, for a new step or a toggled stop. */
    public void refresh() {
        ladder.repaint();
    }

    @Override
    public void setParentCell(final DragCell cell0) {
        parentCell = cell0;
        // once the cell has all its documents, the fields show or drop their strips
        SwingUtilities.invokeLater(controller::relayoutFields);
    }

    /** True while the Phases panel has a cell to itself, where it replaces the fields' phase strips. */
    public boolean hasOwnPanel() {
        return parentCell != null && parentCell.getDocs().size() == 1;
    }

    @Override
    public DragCell getParentCell() {
        return parentCell;
    }

    @Override
    public EDocID getDocumentID() {
        return EDocID.REPORT_PHASES;
    }

    @Override
    public DragTab getTabLabel() {
        return tab;
    }

    @Override
    public CPhases getLayoutControl() {
        return controller;
    }

    @SuppressWarnings("serial")
    private final class Ladder extends JPanel {
        private Ladder() {
            setOpaque(false);
            final MouseAdapter mouse = new MouseAdapter() {
                @Override
                public void mousePressed(final MouseEvent e) {
                    final int row = stepAt(e.getX(), e.getY());
                    if (row < 0) {
                        return;
                    }
                    final PlayerView player = playerAt(e.getX(), e.getY());
                    if (player == null) {
                        return;
                    }
                    if (SwingUtilities.isRightMouseButton(e)) {
                        controller.toggleYieldMarker(STEPS[row], player);
                    } else {
                        controller.toggleStop(STEPS[row], player);
                    }
                }

                @Override
                public void mouseMoved(final MouseEvent e) {
                    final boolean onDot = stepAt(e.getX(), e.getY()) >= 0 && playerAt(e.getX(), e.getY()) != null;
                    setCursor(Cursor.getPredefinedCursor(onDot ? Cursor.HAND_CURSOR : Cursor.DEFAULT_CURSOR));
                }
            };
            addMouseListener(mouse);
            addMouseMotionListener(mouse);
            setToolTipText(""); // tooltips come per row
        }

        @Override
        public String getToolTipText(final MouseEvent e) {
            final int row = stepAt(e.getX(), e.getY());
            if (row < 0) {
                return null;
            }
            final PlayerView player = playerAt(e.getX(), e.getY());
            final String step = player == null ? STEPS[row].nameForUi : STEPS[row].nameForUi + " \u00b7 " + player.getName();
            return Localizer.getInstance().getMessage("htmlPhaseTooltipFmt", step);
        }

        // A wide, short panel shows the steps as a bar: opponents' stops above the names, yours below
        private boolean horizontal() {
            return getWidth() > getHeight() * 3;
        }

        private int stepAt(final int x, final int y) {
            if (!horizontal()) {
                return rowAt(y);
            }
            final float colW = barColumnWidth();
            for (int i = 0; i < STEPS.length; i++) {
                final float x0 = barColumnX(i);
                if (x >= x0 && x < x0 + colW) {
                    return i;
                }
            }
            return -1;
        }

        private PlayerView playerAt(final int x, final int y) {
            if (!horizontal()) {
                return playerAt(x);
            }
            final List<PlayerView> opponents = controller.getOpponents();
            final int oppRows = Math.max(1, opponents.size());
            if (y >= GROUP_HEAD && y < GROUP_HEAD + oppRows * BAR_DOT_ROW) {
                final int index = (y - GROUP_HEAD) / BAR_DOT_ROW;
                return index < opponents.size() ? opponents.get(index) : null;
            }
            return y >= getHeight() - BAR_DOT_ROW ? controller.getYou() : null;
        }

        // The left zone holds one column per opponent, or a single dot for one opponent
        private int leftZone(final int opponents) {
            return opponents <= 1 ? DOT_ZONE : opponents * OPP_COLUMN + 6;
        }

        private float opponentX(final int index, final int opponents) {
            return opponents <= 1 ? DOT_ZONE / 2f : 4 + OPP_COLUMN * index + OPP_COLUMN / 2f;
        }

        // Whose stop a click at this x toggles, or null between the columns
        private PlayerView playerAt(final int x) {
            final List<PlayerView> opponents = controller.getOpponents();
            if (x > getWidth() - DOT_ZONE) {
                return controller.getYou();
            }
            if (x >= leftZone(opponents.size()) || opponents.isEmpty()) {
                return null;
            }
            if (opponents.size() == 1) {
                return opponents.get(0);
            }
            final int index = (x - 4) / OPP_COLUMN;
            return index >= 0 && index < opponents.size() ? opponents.get(index) : null;
        }

        private int headerHeight() {
            return getFontMetrics(smallFont()).getHeight() + 4;
        }

        private int rowHeight() {
            return Math.max(12, Math.min(MAX_ROW, (getHeight() - headerHeight()) / STEPS.length));
        }

        private int rowAt(final int y) {
            final int row = (y - headerHeight()) / rowHeight();
            return y < headerHeight() || row >= STEPS.length ? -1 : row;
        }

        private Font smallFont() {
            return FSkin.getRelativeFont(11).getBaseFont();
        }

        @Override
        protected void paintComponent(final Graphics g) {
            super.paintComponent(g);
            if (horizontal()) {
                paintBar(g);
                return;
            }
            final Graphics2D g2 = (Graphics2D) g.create();
            g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g2.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
            final Localizer localizer = Localizer.getInstance();
            final Color text = FSkin.getColor(FSkin.Colors.CLR_TEXT).getColor();
            final Color muted = new Color(text.getRed(), text.getGreen(), text.getBlue(), 150);
            final Color current = FSkin.getColor(FSkin.Colors.CLR_PHASE_ACTIVE_ENABLED).getColor();
            final Color oppOn = FSkin.getColor(FSkin.Colors.CLR_PHASE_INACTIVE_ENABLED).getColor();
            final int w = getWidth();
            final List<PlayerView> opponents = controller.getOpponents();
            final PlayerView you = controller.getYou();
            final int left = leftZone(opponents.size());

            // header: whose stops each column holds, by initial when there are several opponents
            g2.setFont(smallFont());
            FontMetrics fm = g2.getFontMetrics();
            g2.setColor(muted);
            final int headerBase = fm.getAscent() + 1;
            if (opponents.size() <= 1) {
                g2.drawString(localizer.getMessage("lblPhasesOpp"), 2, headerBase);
            } else {
                for (int o = 0; o < opponents.size(); o++) {
                    final String name = opponents.get(o).getName();
                    final String initial = name == null || name.isEmpty() ? "?" : name.substring(0, 1).toUpperCase();
                    g2.drawString(initial, opponentX(o, opponents.size()) - fm.stringWidth(initial) / 2f, headerBase);
                }
            }
            final String stops = localizer.getMessage("lblPhasesStops");
            g2.drawString(stops, (w - fm.stringWidth(stops)) / 2, headerBase);
            final String youLabel = localizer.getMessage("lblPhasesYou");
            g2.drawString(youLabel, w - fm.stringWidth(youLabel) - 2, headerBase);

            final PhaseType now = controller.getCurrentPhase();
            final int nowIndex = indexOf(now);
            final int rowH = rowHeight();
            // the step names grow with the rows, so the ladder stays readable in a tall panel
            final int nameW = w - left - DOT_ZONE - 4;
            final Font rowFont = fitFont(g2, Font.PLAIN, Math.max(12, Math.min(15, rowH - 4)), 9, nameW, stepNames());
            final Font nowFont = fitFont(g2, Font.BOLD, rowFont.getSize2D(), 9, nameW, nowIndex >= 0 && nowIndex < STEPS.length ? shortName(STEPS[nowIndex]) : "");
            // the current step is filled in the colour of whose turn it is, and slides to the next step
            final Color turn = controller.turnColour();
            final float shown = shownStep(nowIndex);
            if (shown >= 0) {
                g2.setColor(turn);
                g2.fill(new RoundRectangle2D.Float(0, headerHeight() + shown * rowH + 1, w - 1, rowH - 2, 8, 8));
            }
            int y = headerHeight();
            for (int i = 0; i < STEPS.length; i++, y += rowH) {
                final boolean isNow = i == nowIndex;
                final Color fg = isNow ? FSkin.getHighContrastColor(turn) : i < nowIndex ? muted : text;
                for (int o = 0; o < opponents.size(); o++) {
                    final float cx = opponentX(o, opponents.size());
                    if (controller.isYieldMarked(STEPS[i], opponents.get(o))) {
                        drawMarker(g2, cx, y + rowH / 2f);
                    } else {
                        drawDot(g2, cx, y + rowH / 2f, controller.isStop(STEPS[i], opponents.get(o)), isNow ? fg : oppOn, muted);
                    }
                }
                if (controller.isYieldMarked(STEPS[i], you)) {
                    drawMarker(g2, w - DOT_ZONE / 2f, y + rowH / 2f);
                } else {
                    drawDot(g2, w - DOT_ZONE / 2f, y + rowH / 2f, controller.isStop(STEPS[i], you), isNow ? fg : current, muted);
                }

                g2.setFont(isNow ? nowFont : rowFont);
                fm = g2.getFontMetrics();
                final String name = clip(shortName(STEPS[i]), fm, nameW);
                g2.setColor(fg);
                g2.drawString(name, left + (w - left - DOT_ZONE - fm.stringWidth(name)) / 2, y + (rowH - fm.getHeight()) / 2 + fm.getAscent());
            }
            g2.dispose();
        }

        private float shownStep = -1;
        private int slideTarget = -1;
        private Animation slide;

        // Where the current-step highlight is drawn: it slides forward to a new step, and jumps
        // back at a new turn
        private float shownStep(final int now) {
            if (now != slideTarget) {
                final float from = shownStep;
                slideTarget = now;
                if (slide != null) {
                    slide.stop();
                    slide = null;
                }
                if (from < 0 || now < 0 || now < from || !MotionStage.isEnabled()) {
                    shownStep = now;
                } else {
                    slide = new Animation(SLIDE_MILLIS, Easing.EASE_OUT) {
                        @Override
                        protected void update(final float p) {
                            shownStep = from + (now - from) * p;
                            repaint();
                        }

                        @Override
                        protected void onEnd() {
                            shownStep = now;
                            slide = null;
                            repaint();
                        }
                    };
                    slide.run();
                }
            }
            return shownStep;
        }

        // The bar, as option A on the canvas: the turn on the left, then the steps grouped in the
        // five phases with the current one filled; each opponent's dots in a row above, yours below
        private void paintBar(final Graphics g) {
            final Graphics2D g2 = (Graphics2D) g.create();
            g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g2.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
            final Localizer localizer = Localizer.getInstance();
            final Color text = FSkin.getColor(FSkin.Colors.CLR_TEXT).getColor();
            final Color muted = new Color(text.getRed(), text.getGreen(), text.getBlue(), 150);
            final Color current = FSkin.getColor(FSkin.Colors.CLR_PHASE_ACTIVE_ENABLED).getColor();
            final Color oppOn = FSkin.getColor(FSkin.Colors.CLR_PHASE_INACTIVE_ENABLED).getColor();
            final Color turn = controller.turnColour();
            final List<PlayerView> opponents = controller.getOpponents();
            final PlayerView you = controller.getYou();
            final int oppRows = Math.max(1, opponents.size());
            final int bandTop = GROUP_HEAD + oppRows * BAR_DOT_ROW;
            final int bandH = Math.max(14, getHeight() - bandTop - BAR_DOT_ROW);
            final int nowIndex = indexOf(controller.getCurrentPhase());
            final float colW = barColumnWidth();
            final int tb = turnBlock();

            if (tb > 0) {
                paintTurnBlock(g2, tb, turn, text, muted);
            }

            // the phases: a soft tint and a coloured name on the current one
            FontMetrics fm;
            for (int gi = 0; gi < GROUP_START.length - 1; gi++) {
                final int first = GROUP_START[gi], last = GROUP_START[gi + 1] - 1;
                final float x0 = barColumnX(first), x1 = barColumnX(last) + colW;
                final boolean nowHere = nowIndex >= first && nowIndex <= last;
                if (nowHere) {
                    g2.setColor(new Color(turn.getRed(), turn.getGreen(), turn.getBlue(), 28));
                    g2.fill(new RoundRectangle2D.Float(x0 - 3, 0, x1 - x0 + 6, getHeight(), 8, 8));
                }
                final String head = localizer.getMessage(GROUP_KEYS[gi]).toUpperCase();
                g2.setFont(fitFont(g2, Font.BOLD, 10, 7, (int) (x1 - x0), head));
                fm = g2.getFontMetrics();
                final String name = clip(head, fm, (int) (x1 - x0));
                g2.setColor(nowHere ? turn : muted);
                g2.drawString(name, x0 + 2, fm.getAscent());
            }

            // the current step is filled in the colour of whose turn it is, and slides to the next step
            final float shown = shownStep(nowIndex);
            if (shown >= 0 && shown < STEPS.length) {
                final int lo = (int) Math.floor(shown), hi = Math.min(STEPS.length - 1, lo + 1);
                final float x = barColumnX(lo) + (barColumnX(hi) - barColumnX(lo)) * (shown - lo);
                g2.setColor(turn);
                g2.fill(new RoundRectangle2D.Float(x + 1, bandTop, colW - 2, bandH, 8, 8));
            }
            // one size for every step name, the largest at which they all fit their columns
            final Font font = fitFont(g2, Font.PLAIN, Math.max(11, Math.min(13, bandH - 6)), 8, (int) colW - 4, stepNames());
            final Font nowFont = fitFont(g2, Font.BOLD, font.getSize2D() + 2f, 8, (int) colW - 4, nowIndex >= 0 && nowIndex < STEPS.length ? shortName(STEPS[nowIndex]) : "");
            for (int i = 0; i < STEPS.length; i++) {
                final float cx = barColumnX(i) + colW / 2f;
                final boolean isNow = i == nowIndex;
                final Color fg = isNow ? FSkin.getHighContrastColor(turn) : i < nowIndex ? muted : text;
                for (int o = 0; o < opponents.size(); o++) {
                    final float cy = GROUP_HEAD + o * BAR_DOT_ROW + BAR_DOT_ROW / 2f;
                    if (controller.isYieldMarked(STEPS[i], opponents.get(o))) {
                        drawMarker(g2, cx, cy);
                    } else {
                        drawDot(g2, cx, cy, controller.isStop(STEPS[i], opponents.get(o)), oppOn, muted);
                    }
                }
                final float youY = getHeight() - BAR_DOT_ROW / 2f;
                if (controller.isYieldMarked(STEPS[i], you)) {
                    drawMarker(g2, cx, youY);
                } else {
                    drawDot(g2, cx, youY, controller.isStop(STEPS[i], you), current, muted);
                }
                // the current step is written larger
                g2.setFont(isNow ? nowFont : font);
                fm = g2.getFontMetrics();
                final String name = clip(shortName(STEPS[i]), fm, (int) colW - 4);
                g2.setColor(fg);
                g2.drawString(name, cx - fm.stringWidth(name) / 2f, bandTop + (bandH - fm.getHeight()) / 2f + fm.getAscent());
            }
            g2.dispose();
        }

        // Turn number, whose turn in that player's colour, their own turn count and seat, and the storm count
        private void paintTurnBlock(final Graphics2D g2, final int tb, final Color turn, final Color text, final Color muted) {
            final Localizer localizer = Localizer.getInstance();
            final PlayerView active = controller.activePlayer();
            final boolean yours = controller.isLocal(active);
            final int h = getHeight();
            int y = 0;

            g2.setFont(smallFont().deriveFont(Font.BOLD, 10f));
            FontMetrics fm = g2.getFontMetrics();
            g2.setColor(muted);
            g2.drawString(localizer.getMessage("lblPhasesTurn").toUpperCase(), 4, y + fm.getAscent());
            y += fm.getHeight();

            g2.setFont(FSkin.getRelativeFont(11).getBaseFont().deriveFont(Font.BOLD, (float) Math.max(18, Math.min(30, h * 0.34))));
            fm = g2.getFontMetrics();
            final String number = String.valueOf(controller.turnNumber());
            g2.setColor(text);
            g2.drawString(number, 4, y + fm.getAscent() - 2);
            final int numberRight = 4 + fm.stringWidth(number);
            final int numberMid = y + fm.getAscent() / 2;
            y += fm.getAscent();

            // spells cast this turn, by anyone, next to the turn number
            final int storm = controller.stormCount();
            if (storm > 0) {
                g2.setFont(smallFont().deriveFont(Font.BOLD, 11f));
                final FontMetrics sm = g2.getFontMetrics();
                final String chip = localizer.getMessage("lblStormChip", String.valueOf(storm));
                final int cw = sm.stringWidth(chip) + 12, ch = sm.getHeight() + 2;
                final int cx = numberRight + 10, cy = numberMid - ch / 2 + 2;
                g2.setColor(muted);
                g2.draw(new RoundRectangle2D.Float(cx, cy, cw, ch, 6, 6));
                g2.setColor(text);
                g2.drawString(chip, cx + 6, cy + 1 + sm.getAscent());
            }

            if (active != null) {
                g2.setFont(smallFont().deriveFont(Font.BOLD, 11f));
                fm = g2.getFontMetrics();
                final String whose = yours ? localizer.getMessage("lblPhasesYourTurn")
                        : localizer.getMessage("lblPhasesTheirTurn", active.getName());
                final int pw = Math.min(tb - 16, fm.stringWidth(whose) + 16), ph = fm.getHeight() + 2;
                y += 3;
                g2.setColor(turn);
                g2.fill(new RoundRectangle2D.Float(4, y, pw, ph, ph, ph));
                g2.setColor(FSkin.getHighContrastColor(turn));
                g2.drawString(clip(whose, fm, pw - 12), 12, y + 1 + fm.getAscent());
                y += ph + 2;

                // "Your 4th turn · on the play", when known
                final List<String> parts = new ArrayList<>();
                final int own = controller.ownTurn(active);
                if (own > 0) {
                    parts.add(yours ? localizer.getMessage("lblPhasesYourNthTurn", TurnTracker.ordinal(own))
                            : localizer.getMessage("lblPhasesTheirNthTurn", active.getName(), TurnTracker.ordinal(own)));
                }
                final Boolean play = controller.onThePlay(active);
                if (play != null) {
                    parts.add(localizer.getMessage(play ? "lblOnThePlay" : "lblOnTheDraw"));
                }
                if (!parts.isEmpty()) {
                    g2.setFont(smallFont());
                    fm = g2.getFontMetrics();
                    if (y + fm.getAscent() <= h) {
                        g2.setColor(muted);
                        g2.drawString(clip(String.join(" · ", parts), fm, tb - 12), 4, y + fm.getAscent());
                    }
                }
            }

            g2.setColor(FSkin.getColor(FSkin.Colors.CLR_BORDERS).getColor());
            g2.drawLine(tb - 8, 2, tb - 8, h - 2);
        }

        // The turn block shows when the bar is wide enough to keep the steps readable beside it
        private int turnBlock() {
            return getWidth() >= 760 ? TURN_BLOCK : 0;
        }

        private float barColumnWidth() {
            return Math.max(1f, (getWidth() - turnBlock() - GROUP_GAP * (GROUP_START.length - 2)) / (float) STEPS.length);
        }

        private float barColumnX(final int step) {
            return turnBlock() + step * barColumnWidth() + groupOf(step) * GROUP_GAP;
        }

        // A yield marker: a chevron in the strip's marker colour, pointing at the step it passes to
        private void drawMarker(final Graphics2D g2, final float cx, final float cy) {
            final Path2D chevron = new Path2D.Float();
            chevron.moveTo(cx - DOT / 2f, cy - DOT / 2f);
            chevron.lineTo(cx, cy);
            chevron.lineTo(cx + DOT / 2f, cy - DOT / 2f);
            g2.setColor(PhaseLabel.yieldMarkerColor());
            g2.setStroke(new BasicStroke(2.2f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
            g2.draw(chevron);
            g2.translate(0, DOT / 2f - 1);
            g2.draw(chevron);
            g2.translate(0, -(DOT / 2f - 1));
            g2.setStroke(new BasicStroke(1f));
        }

        private void drawDot(final Graphics2D g2, final float cx, final float cy, final boolean on,
                final Color fill, final Color ring) {
            final Ellipse2D dot = new Ellipse2D.Float(cx - DOT / 2f, cy - DOT / 2f, DOT, DOT);
            if (on) {
                g2.setColor(fill);
                g2.fill(dot);
            } else {
                g2.setColor(ring);
                g2.draw(dot);
            }
        }
    }

    // "Main 1", "Attackers": the short name shown on the ladder; the tooltip keeps the full one
    private static String shortName(final PhaseType phase) {
        final String key;
        switch (phase) {
            case UPKEEP: key = "lblStepUpkeep"; break;
            case DRAW: key = "lblStepDraw"; break;
            case MAIN1: key = "lblStepMain1"; break;
            case COMBAT_BEGIN: key = "lblStepBeginCombat"; break;
            case COMBAT_DECLARE_ATTACKERS: key = "lblStepAttackers"; break;
            case COMBAT_DECLARE_BLOCKERS: key = "lblStepBlockers"; break;
            case COMBAT_FIRST_STRIKE_DAMAGE: key = "lblStepFirstStrike"; break;
            case COMBAT_DAMAGE: key = "lblStepDamage"; break;
            case COMBAT_END: key = "lblStepEndCombat"; break;
            case MAIN2: key = "lblStepMain2"; break;
            case END_OF_TURN: key = "lblStepEnd"; break;
            case CLEANUP: key = "lblStepCleanup"; break;
            default: return phase.nameForUi;
        }
        return Localizer.getInstance().getMessage(key);
    }

    private static int indexOf(final PhaseType phase) {
        for (int i = 0; i < STEPS.length; i++) {
            if (STEPS[i] == phase) {
                return i;
            }
        }
        return phase == PhaseType.UNTAP ? -1 : STEPS.length;
    }

    private static String[] stepNames() {
        final String[] names = new String[STEPS.length];
        for (int i = 0; i < STEPS.length; i++) {
            names[i] = shortName(STEPS[i]);
        }
        return names;
    }

    // The largest size, from max down to min, at which every text fits the width. Below min a
    // text is clipped instead.
    private static Font fitFont(final Graphics2D g2, final int style, final float max, final float min, final int width, final String... texts) {
        final Font base = FSkin.getRelativeFont(11).getBaseFont().deriveFont(style);
        for (float size = max; size > min; size -= 0.5f) {
            final Font font = base.deriveFont(size);
            final FontMetrics fm = g2.getFontMetrics(font);
            boolean fits = true;
            for (final String text : texts) {
                if (fm.stringWidth(text) > width) {
                    fits = false;
                    break;
                }
            }
            if (fits) {
                return font;
            }
        }
        return base.deriveFont(min);
    }

    private static String clip(final String text, final FontMetrics fm, final int width) {
        if (fm.stringWidth(text) <= width) {
            return text;
        }
        String clipped = text;
        while (!clipped.isEmpty() && fm.stringWidth(clipped + "…") > width) {
            clipped = clipped.substring(0, clipped.length() - 1);
        }
        return clipped + "…";
    }
}
