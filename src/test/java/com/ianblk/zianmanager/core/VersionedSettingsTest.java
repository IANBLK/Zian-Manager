package com.ianblk.zianmanager.core;

import java.io.IOException;
import java.nio.file.*;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import static org.junit.jupiter.api.Assertions.*;

class VersionedSettingsTest {
  @TempDir Path dir;
  record Box(boolean enabled, int minutes) {}

  @Test void missingFileGivesDefaultsAndWriteAddsTheVersion() throws Exception {
    Path file = dir.resolve("s.json");
    assertEquals(new Box(true, 5), VersionedSettings.read(file, Box.class, new Box(true, 5)));
    VersionedSettings.write(file, new Box(false, 9));
    assertTrue(Files.readString(file).contains("\"formatVersion\": 1"));
    assertEquals(new Box(false, 9), VersionedSettings.read(file, Box.class, null));
  }

  @Test void legacyFileWithoutVersionStillLoads() throws Exception {
    Path file = dir.resolve("legacy.json");
    Files.writeString(file, "{\"enabled\":true,\"minutes\":3}");
    assertEquals(new Box(true, 3), VersionedSettings.read(file, Box.class, null));
  }

  @Test void nullOrFutureFilesFailClosedAndAreNeverOverwritten() throws Exception {
    Path empty = dir.resolve("empty.json"), future = dir.resolve("future.json");
    Files.writeString(empty, "null");
    assertThrows(IOException.class, () -> VersionedSettings.read(empty, Box.class, new Box(true, 5)));
    Files.writeString(future, "{\"formatVersion\":2,\"enabled\":true,\"minutes\":3}");
    assertThrows(IOException.class, () -> VersionedSettings.read(future, Box.class, null));
    assertThrows(IOException.class, () -> VersionedSettings.write(future, new Box(false, 1)));
    assertTrue(Files.readString(future).contains("\"formatVersion\":2"));
  }
}
