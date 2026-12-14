package com.domaincare.ui;

import java.awt.Color;
import java.awt.Component;
import java.awt.Font;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.Insets;
import java.awt.RenderingHints;
import javax.swing.BorderFactory;
import javax.swing.JButton;
import javax.swing.JTabbedPane;
import javax.swing.JTable;
import javax.swing.UIManager;
import javax.swing.UnsupportedLookAndFeelException;
import javax.swing.plaf.basic.BasicTabbedPaneUI;
import javax.swing.plaf.nimbus.NimbusLookAndFeel;
import javax.swing.table.DefaultTableCellRenderer;

/** Shared colors and component styling for the Swing workspaces. */
public final class AppTheme {
    static final Color NAVY = new Color(20, 42, 65);
    static final Color TEAL = new Color(0, 105, 108);
    static final Color CANVAS = new Color(239, 245, 248);
    static final Color SURFACE = Color.WHITE;
    static final Color INK = new Color(24, 43, 60);
    static final Color MUTED = new Color(78, 100, 117);
    static final Color LINE = new Color(206, 222, 230);
    static final Color SELECTED = new Color(210, 238, 237);
    static final Font BODY = new Font(Font.SANS_SERIF, Font.PLAIN, 14);

    private AppTheme() {}

    public static void install() {
        try {
            UIManager.setLookAndFeel(new NimbusLookAndFeel());
        } catch (UnsupportedLookAndFeelException unavailable) {
            // The workspace styling also works with the platform look and feel.
        }
        UIManager.put("defaultFont", BODY);
        UIManager.put("control", CANVAS);
        UIManager.put("nimbusBase", NAVY);
        UIManager.put("nimbusBlueGrey", new Color(215, 229, 235));
        UIManager.put("nimbusFocus", TEAL);
        UIManager.put("nimbusSelectionBackground", TEAL);
        UIManager.put("text", INK);
        UIManager.put("Table.background", SURFACE);
        UIManager.put("Table.selectionBackground", SELECTED);
        UIManager.put("Table.selectionForeground", INK);
    }

    static JButton button(String label, boolean primary) {
        return button(label, primary ? TEAL : SURFACE,
                primary ? new Color(0, 84, 87) : SELECTED, primary ? Color.WHITE : INK);
    }

    static JButton signOutButton() {
        return button("Sign out", new Color(173, 45, 56), new Color(139, 32, 43), Color.WHITE);
    }

    private static JButton button(String label, Color fill, Color hover, Color foreground) {
        boolean filled = !SURFACE.equals(fill);
        JButton button = new JButton(label) {
            @Override
            protected void paintComponent(Graphics graphics) {
                Graphics2D surface = (Graphics2D) graphics.create();
                try {
                    surface.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                    surface.setColor(!isEnabled() ? CANVAS : getModel().isRollover() ? hover : fill);
                    surface.fillRoundRect(0, 0, getWidth() - 1, getHeight() - 1, 12, 12);
                    surface.setColor(!isEnabled() ? LINE
                            : isFocusOwner() ? (filled ? INK : TEAL) : (filled ? fill : LINE));
                    surface.drawRoundRect(0, 0, getWidth() - 1, getHeight() - 1, 12, 12);
                    if (isFocusOwner()) {
                        surface.setColor(filled ? Color.WHITE : TEAL);
                        surface.drawRoundRect(2, 2, getWidth() - 5, getHeight() - 5, 9, 9);
                    }
                } finally {
                    surface.dispose();
                }
                super.paintComponent(graphics);
            }
        };
        button.setRolloverEnabled(true);
        button.setContentAreaFilled(false);
        button.setBorder(BorderFactory.createEmptyBorder(9, 15, 9, 15));
        button.setFont(BODY.deriveFont(Font.BOLD, 13f));
        button.setForeground(foreground);
        button.addPropertyChangeListener("enabled", event ->
                button.setForeground(!button.isEnabled() ? MUTED : foreground));
        return button;
    }

    static void styleTable(JTable table) {
        table.setFont(BODY);
        table.setRowHeight(34);
        table.setShowGrid(false);
        table.setSelectionBackground(SELECTED);
        table.setSelectionForeground(INK);
        table.getTableHeader().setFont(BODY.deriveFont(Font.BOLD, 13f));
        table.getTableHeader().setReorderingAllowed(false);
        table.setDefaultRenderer(Object.class, new DefaultTableCellRenderer() {
            @Override
            public Component getTableCellRendererComponent(JTable source, Object value, boolean selected,
                    boolean focused, int row, int column) {
                super.getTableCellRendererComponent(source, value, selected, focused, row, column);
                setBorder(focused
                        ? BorderFactory.createCompoundBorder(BorderFactory.createLineBorder(TEAL),
                                BorderFactory.createEmptyBorder(0, 9, 0, 7))
                        : BorderFactory.createEmptyBorder(0, 10, 0, 8));
                setBackground(selected ? SELECTED : row % 2 == 0 ? SURFACE : CANVAS);
                setForeground(INK);
                if (value instanceof Enum<?> entry) {
                    setText(humanize(entry));
                }
                if ("Status".equals(source.getColumnName(column))) {
                    setForeground(switch (getText()) {
                        case "Paid", "Completed", "Dispensed", "Active" -> new Color(18, 105, 74);
                        case "Partially paid", "Pending", "Checked in", "In consultation", "Maintenance" ->
                            new Color(125, 74, 5);
                        case "Unpaid", "No show", "Cancelled", "Closed" -> new Color(151, 52, 57);
                        default -> INK;
                    });
                }
                setToolTipText(getText());
                return this;
            }
        });
    }

    static String humanize(Enum<?> entry) {
        String label = entry.name().toLowerCase(java.util.Locale.ROOT).replace('_', ' ');
        return Character.toUpperCase(label.charAt(0)) + label.substring(1);
    }

    static void stylePages(JTabbedPane tabs) {
        tabs.setOpaque(false);
        tabs.setUI(new BasicTabbedPaneUI() {
            @Override
            protected void installDefaults() {
                super.installDefaults();
                contentBorderInsets = new Insets(0, 0, 0, 0);
            }

            @Override
            protected int calculateTabAreaHeight(int placement, int runs, int maxHeight) {
                return 0;
            }

            @Override
            protected void paintTabArea(Graphics graphics, int placement, int selected) {
            }

            @Override
            protected void paintContentBorder(Graphics graphics, int placement, int selected) {
            }
        });
    }
}
