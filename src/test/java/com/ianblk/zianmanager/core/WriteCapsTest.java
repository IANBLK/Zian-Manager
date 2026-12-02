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

  @Test void npcJournalDropsTheOldestFinishedEntriesInsteadOfFailing() {
    var map = new HashMap<String, NpcCommands.Entry>();
    for (int i = 0; i < 100; i++) map.put("done" + i, new NpcCommands.Entry("DONE", i));
    map.put("started", new NpcCommands.Entry("STARTED", 0));
    NpcCommands.trim(map, 101);
    assertTrue(map.size() <= 90);
    assertTrue(map.containsKey("started"));
    assertFalse(map.containsKey("done0"));
    assertTrue(map.containsKey("done99"));
  }
}
