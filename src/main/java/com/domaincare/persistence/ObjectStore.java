package com.domaincare.persistence;

import java.io.IOException;
import java.io.ObjectInputFilter;
import java.io.ObjectInputStream;
import java.io.ObjectOutputStream;
import java.io.Serializable;
import java.nio.channels.FileChannel;
import java.nio.channels.OverlappingFileLockException;
import java.nio.file.Files;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.StandardOpenOption;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;

/** Saves a complete snapshot so related records are committed together. */
public final class ObjectStore {
    private final Path file;

    public ObjectStore(Path directory) {
        file = directory.resolve("domaincare.obj").toAbsolutePath();
    }

    /** Hold the returned channel for the entire session. Closing it releases the lock. */
    public FileChannel lockSession() throws IOException {
        Files.createDirectories(file.getParent());
        FileChannel channel = FileChannel.open(file.getParent().resolve("session.lock"),
                StandardOpenOption.CREATE, StandardOpenOption.WRITE);
        try {
            if (channel.tryLock() != null) return channel;
        } catch (OverlappingFileLockException busy) {
            // Another session in this JVM holds the same lock.
        } catch (IOException | RuntimeException failure) {
            channel.close();
            throw failure;
        }
        channel.close();
        throw new IOException("This data directory is already open in DomainCare. Close the other instance first.");
    }

    public <T extends Serializable> T read(Class<T> type, T initial) throws IOException {
        try {
            return type.cast(readObject(file));
        } catch (NoSuchFileException missing) {
            return initial;
        } catch (ClassCastException invalid) {
            throw new IOException("The local records could not be read.", invalid);
        }
    }

    public Map<String, Object> readRecords(Set<String> names) throws IOException {
        String active = activeSlot();
        Map<String, Object> records = new LinkedHashMap<>();
        if (active == null) return records;
        Path directory = file.getParent().resolve(active);
        for (String name : names) records.put(name, readObject(directory.resolve(name + ".obj")));
        return records;
    }

    public void saveRecords(Map<String, ? extends Serializable> records) throws IOException {
        // Write to the inactive slot and publish it only after every record file was saved.
        String next = "records-a".equals(activeSlot()) ? "records-b" : "records-a";
        Path directory = file.getParent().resolve(next);
        Files.createDirectories(directory);
        for (var record : records.entrySet()) {
            try (var output = new ObjectOutputStream(Files.newOutputStream(directory.resolve(record.getKey() + ".obj")))) {
                output.writeObject(record.getValue());
            }
        }
        Path temporary = Files.createTempFile(file.getParent(), "domaincare-", ".tmp");
        try {
            Files.writeString(temporary, next);
            Files.move(temporary, file.getParent().resolve("current-records"), StandardCopyOption.ATOMIC_MOVE,
                    StandardCopyOption.REPLACE_EXISTING);
        } finally {
            Files.deleteIfExists(temporary);
        }
    }

    private String activeSlot() throws IOException {
        try {
            String slot = Files.readString(file.getParent().resolve("current-records")).trim();
            if (!slot.equals("records-a") && !slot.equals("records-b")) throw new IOException("Invalid records index.");
            return slot;
        } catch (NoSuchFileException missing) {
            return null;
        }
    }

    private Object readObject(Path path) throws IOException {
        try (var input = new ObjectInputStream(Files.newInputStream(path))) {
            input.setObjectInputFilter(ObjectInputFilter.Config.createFilter(
                    "maxdepth=32;maxrefs=200000;maxbytes=25000000;com.domaincare.**;java.base/*;!*"));
            return input.readObject();
        } catch (ClassNotFoundException invalid) {
            throw new IOException("The local records could not be read.", invalid);
        }
    }
}
