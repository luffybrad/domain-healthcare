package com.domaincare.ui;

import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Dimension;
import java.awt.Font;
import java.awt.Insets;
import javax.swing.BorderFactory;
import javax.swing.Box;
import javax.swing.BoxLayout;
import javax.swing.ButtonGroup;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JTabbedPane;
import javax.swing.JToggleButton;
import javax.swing.SwingConstants;

/** Persistent role navigation and page heading around the existing workflow panels. */
final class WorkspaceShell extends JPanel {
    WorkspaceShell(JTabbedPane pages, String user, String role, Runnable signOut) {
        super(new BorderLayout());
        setBackground(AppTheme.CANVAS);
        AppTheme.stylePages(pages);

        JPanel sidebar = new JPanel();
        sidebar.setLayout(new BoxLayout(sidebar, BoxLayout.Y_AXIS));
        sidebar.setPreferredSize(new Dimension(215, 0));
        sidebar.setBackground(AppTheme.NAVY);
        sidebar.setBorder(BorderFactory.createEmptyBorder(23, 14, 17, 14));
        sidebar.add(sidebarLabel("DomainCare", 23, Color.WHITE));
        sidebar.add(Box.createVerticalStrut(5));
        sidebar.add(sidebarLabel(role, 13, new Color(169, 214, 220)));
        sidebar.add(Box.createVerticalStrut(30));

        var navigation = new JToggleButton[pages.getTabCount()];
        ButtonGroup group = new ButtonGroup();
        for (int index = 0; index < pages.getTabCount(); index++) {
            String title = pages.getTitleAt(index);
            final int target = index;
            var button = new JToggleButton(title);
            button.setHorizontalAlignment(SwingConstants.LEFT);
            button.setMargin(new Insets(0, 0, 0, 0));
            button.setAlignmentX(LEFT_ALIGNMENT);
            button.setFont(AppTheme.BODY.deriveFont(Font.BOLD, 13f));
            button.setMaximumSize(new Dimension(Integer.MAX_VALUE, 42));
            button.setPreferredSize(new Dimension(187, 42));
            button.setBorder(BorderFactory.createEmptyBorder(10, 10, 10, 8));
            button.setContentAreaFilled(false);
            button.setOpaque(true);
            button.addActionListener(event -> pages.setSelectedIndex(target));
            navigation[index] = button;
            group.add(button);
            sidebar.add(button);
            sidebar.add(Box.createVerticalStrut(4));
        }
        sidebar.add(Box.createVerticalGlue());
        sidebar.add(sidebarLabel(user, 13, Color.WHITE));
        sidebar.add(Box.createVerticalStrut(10));
        var exit = AppTheme.signOutButton();
        exit.setAlignmentX(LEFT_ALIGNMENT);
        exit.addActionListener(event -> signOut.run());
        sidebar.add(exit);
        add(sidebar, BorderLayout.WEST);

        JLabel pageTitle = new JLabel();
        pageTitle.setForeground(AppTheme.INK);
        pageTitle.setFont(AppTheme.BODY.deriveFont(Font.BOLD, 30f));
        pageTitle.setBorder(BorderFactory.createEmptyBorder(23, 24, 4, 24));
        JPanel content = new JPanel(new BorderLayout());
        content.setOpaque(false);
        content.add(pageTitle, BorderLayout.NORTH);
        content.add(pages, BorderLayout.CENTER);
        add(content, BorderLayout.CENTER);

        Runnable highlight = () -> {
            int selected = pages.getSelectedIndex();
            pageTitle.setText(pages.getTitleAt(selected));
            for (int index = 0; index < navigation.length; index++) {
                boolean active = index == selected;
                navigation[index].setSelected(active);
                navigation[index].setBackground(active ? AppTheme.SELECTED : AppTheme.NAVY);
                navigation[index].setForeground(active ? AppTheme.INK : Color.WHITE);
            }
        };
        pages.addChangeListener(event -> highlight.run());
        highlight.run();
    }

    private static JLabel sidebarLabel(String text, int size, Color color) {
        JLabel label = new JLabel(text);
        label.setAlignmentX(LEFT_ALIGNMENT);
        label.setBorder(BorderFactory.createEmptyBorder(0, 10, 0, 0));
        label.setForeground(color);
        label.setFont(AppTheme.BODY.deriveFont(Font.BOLD, (float) size));
        return label;
    }
}
