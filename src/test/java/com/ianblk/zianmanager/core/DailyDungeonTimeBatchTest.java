package com.ianblk.zianmanager.core;

import java.nio.file.*;
import java.time.LocalDate;
import java.util.*;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import static org.junit.jupiter.api.Assertions.*;

class DailyDungeonTimeBatchTest {
  @TempDir Path dir;

  @Test void chargesStayInMemoryUntilFlushedAndOldDaysAreDropped() throws Exception {
    Path file = dir.resolve("usage.json");
    var time = new DailyDungeonTime(file);
    UUID player = UUID.randomUUID(), old = UUID.randomUUID();
    var yesterday = LocalDate.of(2026, 10, 9);
    var today = yesterday.plusDays(1);
    time.charge(Map.of(old, 30L), yesterday);
    byte[] written = Files.readAllBytes(file);
    for (int second = 0; second < 10; second++) time.accumulate(Map.of(player, 1L), today);
    assertEquals(10, time.used(player, today));
    assertArrayEquals(written, Files.readAllBytes(file));
    assertFalse(time.flushIfDue(System.currentTimeMillis()));
    assertArrayEquals(written, Files.readAllBytes(file));
    time.flush();
    var reopened = new DailyDungeonTime(file);
    assertEquals(10, reopened.used(player, today));
    assertEquals(0, reopened.used(old, yesterday));
    assertFalse(Files.readString(file).contains(old.toString()));
  }

  @Test void flushIfDueWritesOncePerWindowAndNothingWhenClean() throws Exception {
    Path file = dir.resolve("usage.json");
    var time = new DailyDungeonTime(file);
    UUID player = UUID.randomUUID();
    var day = LocalDate.of(2026, 10, 10);
    assertFalse(time.flushIfDue(Long.MAX_VALUE));
    assertFalse(Files.exists(file));
    time.accumulate(Map.of(player, 5L), day);
    assertTrue(time.flushIfDue(Long.MAX_VALUE));
    assertFalse(time.flushIfDue(Long.MAX_VALUE));
    assertEquals(5, new DailyDungeonTime(file).used(player, day));
  }
}
