package com.domaincare;

import com.domaincare.persistence.ObjectStore;
import com.domaincare.ui.AppTheme;
import com.domaincare.ui.MainFrame;
import java.io.IOException;
import java.awt.event.WindowAdapter;
import java.awt.event.WindowEvent;
import java.nio.channels.FileChannel;
import java.nio.file.Path;
import java.time.LocalDate;
import javax.swing.JOptionPane;
import javax.swing.SwingUtilities;

public final class Main {
    private Main() {}

    public static void main(String[] args) {
        Path directory = Path.of(System.getProperty("domaincare.dataDir", "data"));
        if (args.length == 1 && args[0].equals("--seed-demo")) {
            var store = new ObjectStore(directory);
            try (var session = store.lockSession()) {
                boolean seeded = new ApplicationLogic(store).seedDemoData(LocalDate.now());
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
                openWorkspace(new ObjectStore(directory));
            } catch (IOException error) {
                JOptionPane.showMessageDialog(null, error.getMessage(),
                        "Could not open DomainCare records", JOptionPane.ERROR_MESSAGE);
            }
        });
    }

    private static void openWorkspace(ObjectStore store) throws IOException {
        FileChannel session = store.lockSession();
        try {
            var logic = new ApplicationLogic(store);
            logic.seedDemoData(LocalDate.now());
            var frame = new MainFrame(logic);
            frame.setDefaultCloseOperation(MainFrame.DISPOSE_ON_CLOSE);
            frame.addWindowListener(new WindowAdapter() {
                @Override public void windowClosed(WindowEvent event) {
                    try {
                        session.close();
                    } catch (IOException error) {
                        System.err.println("Could not close the DomainCare session: " + error.getMessage());
                    }
                }
            });
            frame.setVisible(true);
        } catch (IOException | RuntimeException failure) {
            session.close();
            throw failure;
        }
    }
}
