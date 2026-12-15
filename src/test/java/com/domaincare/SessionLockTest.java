package com.domaincare;

import com.domaincare.persistence.ObjectStore;
import java.io.IOException;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import static org.junit.jupiter.api.Assertions.*;

class SessionLockTest {
    @TempDir Path directory;

    @Test
    void onlyOneSessionCanUseTheDirectoryAndClosingReleasesIt() throws IOException {
        var first = new ObjectStore(directory);
        var second = new ObjectStore(directory);
        try (var session = first.lockSession()) {
            var busy = assertThrows(IOException.class, second::lockSession);
            assertTrue(busy.getMessage().contains("already open"));
            try (var separate = new ObjectStore(directory.resolve("review")).lockSession()) {
                assertTrue(separate.isOpen());
            }
        }
        try (var next = second.lockSession()) {
            assertTrue(next.isOpen());
        }
    }
}
