package com.ianblk.zianmanager.core;

import java.nio.file.Path;
import java.util.*;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import static org.junit.jupiter.api.Assertions.*;

class WriteCapsTest {
  @TempDir Path dir;

  @Test void referencesStayBoundedKeepTheNewestAndNeverReuseASequence() throws Exception {
    var refs = new HumanReferences(dir.resolve("refs.json"), "PREMIO");
    UUID owner = UUID.randomUUID(), first = UUID.randomUUID(), last = null;
    refs.reference(first, owner, "IAN");
    for (int i = 0; i < HumanReferences.LIMIT + 50; i++) { last = UUID.randomUUID(); refs.reference(last, owner, "IAN"); }
    assertNull(refs.entry(first));
    assertNotNull(refs.entry(last));
    var reopened = new HumanReferences(dir.resolve("refs.json"), "PREMIO");
    assertEquals(refs.entry(last).reference(), reopened.entry(last).reference());
    assertTrue(refs.reference(UUID.randomUUID(), owner, "IAN").endsWith(String.format("-%04d", HumanReferences.LIMIT + 52)));
  }

  @Test void npcJournalOnlyForgetsDoneEntriesOlderThanTheLongestCooldown() {
    long now = 100L * 86400000L;
    var map = new HashMap<String, NpcCommands.Entry>();
    map.put("old", new NpcCommands.Entry("DONE", 0));
    map.put("recent", new NpcCommands.Entry("DONE", now - 86400000L));
    map.put("failed", new NpcCommands.Entry("FAILED", 0));
    map.put("started", new NpcCommands.Entry("STARTED", 0));
    NpcCommands.trim(map, 10, now);
    assertEquals(4, map.size());
    NpcCommands.trim(map, 4, now);
    assertEquals(Set.of("recent", "failed", "started"), map.keySet());
  }

  @Test void npcJournalFailsClosedWhenFullOfUnexpiredEntries() throws Exception {
    var commands = new NpcCommands(dir.resolve("npc.json"));
    UUID npc = UUID.randomUUID();
    commands.limit = 3;
    for (int i = 0; i < 3; i++) commands.begin(npc, new UUID(0, i), 0, 1000);
    assertThrows(IllegalStateException.class, () -> commands.begin(npc, UUID.randomUUID(), 0, 2000));
  }
}
