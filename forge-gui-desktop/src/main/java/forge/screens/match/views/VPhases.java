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

import javax.swing.JPanel;
import javax.swing.SwingUtilities;

import forge.game.phase.PhaseType;
import forge.gui.framework.DragCell;
import forge.gui.framework.DragTab;
import forge.gui.framework.EDocID;
import forge.gui.framework.IVDoc;
import forge.screens.match.controllers.CPhases;
import forge.toolbox.FSkin;
import forge.toolbox.special.PhaseLabel;
import forge.util.Localizer;
import net.miginfocom.swing.MigLayout;

/**
 * A dockable ladder of the turn's steps. The current step is filled in the
 * active phase colour. The dots beside each step are the stops: the left one
 * for opponents' turns, the right one for yours. Clicking a dot toggles the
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

    private DragCell parentCell;
    private final DragTab tab = new DragTab(Localizer.getInstance().getMessage("lblPhasesTab"));
    private final Ladder ladder = new Ladder();
    private final CPhases controller;

    public VPhases(final CPhases controller) {
        this.controller = controller;
    }

    @Override
    public void populate() {
        parentCell.getBody().removeAll();
        parentCell.getBody().setLayout(new MigLayout("insets 4px, gap 0"));
        parentCell.getBody().add(ladder, "grow, push");
    }

    /** Repaints the ladder, for a new step or a toggled stop. */
    public void refresh() {
        ladder.repaint();
    }

    @Override
    public void setParentCell(final DragCell cell0) {
        parentCell = cell0;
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
                    final int row = rowAt(e.getY());
                    if (row < 0) {
                        return;
                    }
                    final boolean right = SwingUtilities.isRightMouseButton(e);
                    if (e.getX() < DOT_ZONE) {
                        if (right) {
                            controller.toggleYieldMarker(STEPS[row], false);
                        } else {
                            controller.toggleStop(STEPS[row], false);
                        }
                    } else if (e.getX() > getWidth() - DOT_ZONE) {
                        if (right) {
                            controller.toggleYieldMarker(STEPS[row], true);
                        } else {
                            controller.toggleStop(STEPS[row], true);
                        }
                    }
                }

                @Override
                public void mouseMoved(final MouseEvent e) {
                    final boolean onDot = rowAt(e.getY()) >= 0
                            && (e.getX() < DOT_ZONE || e.getX() > getWidth() - DOT_ZONE);
                    setCursor(Cursor.getPredefinedCursor(onDot ? Cursor.HAND_CURSOR : Cursor.DEFAULT_CURSOR));
                }
            };
            addMouseListener(mouse);
            addMouseMotionListener(mouse);
            setToolTipText(""); // tooltips come per row
        }

        @Override
        public String getToolTipText(final MouseEvent e) {
            final int row = rowAt(e.getY());
            return row < 0 ? null : Localizer.getInstance().getMessage("htmlPhaseTooltipFmt", STEPS[row].nameForUi);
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
            return FSkin.getRelativeFont(10).getBaseFont();
        }

        @Override
        protected void paintComponent(final Graphics g) {
            super.paintComponent(g);
            final Graphics2D g2 = (Graphics2D) g.create();
            g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g2.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
            final Localizer localizer = Localizer.getInstance();
            final Color text = FSkin.getColor(FSkin.Colors.CLR_TEXT).getColor();
            final Color muted = new Color(text.getRed(), text.getGreen(), text.getBlue(), 150);
            final Color current = FSkin.getColor(FSkin.Colors.CLR_PHASE_ACTIVE_ENABLED).getColor();
            final Color oppOn = FSkin.getColor(FSkin.Colors.CLR_PHASE_INACTIVE_ENABLED).getColor();
            final int w = getWidth();

            // header: whose stops each column holds
            g2.setFont(smallFont());
            FontMetrics fm = g2.getFontMetrics();
            g2.setColor(muted);
            final int headerBase = fm.getAscent() + 1;
            g2.drawString(localizer.getMessage("lblPhasesOpp"), 2, headerBase);
            final String stops = localizer.getMessage("lblPhasesStops");
            g2.drawString(stops, (w - fm.stringWidth(stops)) / 2, headerBase);
            final String you = localizer.getMessage("lblPhasesYou");
            g2.drawString(you, w - fm.stringWidth(you) - 2, headerBase);

            final PhaseType now = controller.getCurrentPhase();
            final int nowIndex = indexOf(now);
            final int rowH = rowHeight();
            final Font rowFont = FSkin.getRelativeFont(11).getBaseFont();
            int y = headerHeight();
            for (int i = 0; i < STEPS.length; i++, y += rowH) {
                final boolean isNow = i == nowIndex;
                if (isNow) {
                    g2.setColor(current);
                    g2.fill(new RoundRectangle2D.Float(0, y + 1, w - 1, rowH - 2, 8, 8));
                }
                final Color fg = isNow ? FSkin.getHighContrastColor(current) : i < nowIndex ? muted : text;
                if (controller.isYieldMarked(STEPS[i], false)) {
                    drawMarker(g2, DOT_ZONE / 2f, y + rowH / 2f);
                } else {
                    drawDot(g2, DOT_ZONE / 2f, y + rowH / 2f, controller.isStop(STEPS[i], false), isNow ? fg : oppOn, muted);
                }
                if (controller.isYieldMarked(STEPS[i], true)) {
                    drawMarker(g2, w - DOT_ZONE / 2f, y + rowH / 2f);
                } else {
                    drawDot(g2, w - DOT_ZONE / 2f, y + rowH / 2f, controller.isStop(STEPS[i], true), isNow ? fg : current, muted);
                }

                g2.setFont(isNow ? rowFont.deriveFont(Font.BOLD) : rowFont);
                fm = g2.getFontMetrics();
                final String name = clip(STEPS[i].nameForUi, fm, w - 2 * DOT_ZONE - 4);
                g2.setColor(fg);
                g2.drawString(name, (w - fm.stringWidth(name)) / 2, y + (rowH - fm.getHeight()) / 2 + fm.getAscent());
            }
            g2.dispose();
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

    private static int indexOf(final PhaseType phase) {
        for (int i = 0; i < STEPS.length; i++) {
            if (STEPS[i] == phase) {
                return i;
            }
        }
        return phase == PhaseType.UNTAP ? -1 : STEPS.length;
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
