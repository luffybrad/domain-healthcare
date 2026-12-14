package com.domaincare;

import com.domaincare.persistence.ObjectStore;
import com.domaincare.ui.AppTheme;
import com.domaincare.ui.MainFrame;
import java.io.IOException;
import java.nio.file.Path;
import java.time.LocalDate;
import javax.swing.JOptionPane;
import javax.swing.SwingUtilities;

public final class Main {
    private Main() {}

    public static void main(String[] args) {
        Path directory = Path.of(System.getProperty("domaincare.dataDir", "data"));
        if (args.length == 1 && args[0].equals("--seed-demo")) {
            try {
                boolean seeded = new ApplicationLogic(new ObjectStore(directory)).seedDemoData(LocalDate.now());
                System.out.println(seeded ? "Fictional demo records saved to " + directory.toAbsolutePath()
                        : "This data directory already contains saved records.");
            } catch (IOException error) {
                System.err.println("Could not save demo records: " + error.getMessage());
                System.exit(1);
            }
            return;
        }
        SwingUtilities.invokeLater(() -> {
            AppTheme.install();
            try {
                var logic = new ApplicationLogic(new ObjectStore(directory));
                logic.seedDemoData(LocalDate.now());
                new MainFrame(logic).setVisible(true);
            } catch (IOException error) {
                JOptionPane.showMessageDialog(null, error.getMessage(),
                        "Could not open DomainCare records", JOptionPane.ERROR_MESSAGE);
            }
        });
    }
}
