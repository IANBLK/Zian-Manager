package com.ianblk.zianmanager.skin;

import static org.junit.jupiter.api.Assertions.*;

import java.nio.file.*;
import java.nio.file.attribute.FileTime;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class SkinCacheTest {
    @TempDir Path dir;

    @Test void removesTheOldestFilesAboveTheLimit() throws Exception {
        for (int i = 0; i < 205; i++) {
            var f = dir.resolve(String.format("%03d.png", i));
            Files.write(f, new byte[] {1});
            Files.setLastModifiedTime(f, FileTime.fromMillis(1_000_000L + i * 1000L));
        }
        Files.writeString(dir.resolve("notes.txt"), "no es un png");
        assertEquals(5, SkinCache.prune(dir, SkinCache.MAX_FILES));
        assertFalse(Files.exists(dir.resolve("000.png")));
        assertFalse(Files.exists(dir.resolve("004.png")));
        assertTrue(Files.exists(dir.resolve("005.png")));
        assertTrue(Files.exists(dir.resolve("204.png")));
        assertTrue(Files.exists(dir.resolve("notes.txt")));
        assertEquals(0, SkinCache.prune(dir, SkinCache.MAX_FILES));
        assertEquals(0, SkinCache.prune(dir.resolve("falta"), SkinCache.MAX_FILES));
    }
}
