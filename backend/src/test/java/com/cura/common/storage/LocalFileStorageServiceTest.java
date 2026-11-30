package com.cura.common.storage;

import com.cura.common.exception.ResourceNotFoundException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.ByteArrayInputStream;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.*;

class LocalFileStorageServiceTest {

    @TempDir
    Path root;

    private LocalFileStorageService storage;

    @BeforeEach
    void setUp() {
        storage = new LocalFileStorageService(root.toString());
    }

    @Test
    void store_writesFileUnderGeneratedNameAndLoadReadsItBack() throws Exception {
        String key = storage.store(new ByteArrayInputStream("hello".getBytes()), "records/7", "pdf");

        assertTrue(key.matches("records/7/[0-9a-f-]{36}\\.pdf"), key);
        assertEquals("hello", new String(storage.load(key).getInputStream().readAllBytes()));
        assertTrue(Files.exists(root.resolve(key)));
    }

    @Test
    void store_twice_neverCollides() {
        String a = storage.store(new ByteArrayInputStream(new byte[]{1}), "records/7", "png");
        String b = storage.store(new ByteArrayInputStream(new byte[]{1}), "records/7", "png");
        assertNotEquals(a, b);
    }

    @Test
    void store_rejectsTraversalInDirectoryOrExtension() {
        assertThrows(IllegalArgumentException.class,
                () -> storage.store(new ByteArrayInputStream(new byte[]{1}), "../outside", "pdf"));
        assertThrows(IllegalArgumentException.class,
                () -> storage.store(new ByteArrayInputStream(new byte[]{1}), "/abs", "pdf"));
        assertThrows(IllegalArgumentException.class,
                () -> storage.store(new ByteArrayInputStream(new byte[]{1}), "records/1", "../x"));
    }

    @Test
    void load_rejectsKeysEscapingRoot() {
        assertThrows(IllegalArgumentException.class, () -> storage.load("../../etc/passwd"));
    }

    @Test
    void load_missingFile_throwsNotFound() {
        assertThrows(ResourceNotFoundException.class, () -> storage.load("records/1/missing.pdf"));
    }

    @Test
    void delete_removesFileAndIgnoresMissing() {
        String key = storage.store(new ByteArrayInputStream(new byte[]{1}), "records/7", "pdf");
        storage.delete(key);
        assertFalse(Files.exists(root.resolve(key)));
        assertDoesNotThrow(() -> storage.delete(key));
    }
}
