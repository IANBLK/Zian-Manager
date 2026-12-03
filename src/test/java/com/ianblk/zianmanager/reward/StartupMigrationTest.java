package com.ianblk.zianmanager.reward;

import com.ianblk.zianmanager.core.KeyLedger;
import com.ianblk.zianmanager.core.KeyStorageMaintenance;
import java.nio.file.*;
import java.util.*;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import static org.junit.jupiter.api.Assertions.*;

class StartupMigrationTest {
  @TempDir Path root;

  @Test void rewardsMigrateOnceAfterACrashLeftTheMarkerAndStayIdempotent() throws Exception {
    Path path = root.resolve("claims.json");
    UUID owner = UUID.randomUUID();
    var old = RewardJournal.open(path);
    old.reserve(owner, "one", new RewardDefinition("avecoins:coppercoin", 1, List.of()));
    var expected = old.forPlayer(owner);
    byte[] before = Files.readAllBytes(path);
    Files.writeString(path.resolveSibling("claims.json.maintenance"), "crashed");
    assertThrows(java.io.IOException.class, () -> RewardJournal.open(path));
    assertTrue(RewardStorageMaintenance.ensureSharded(path));
    assertFalse(RewardStorageMaintenance.ensureSharded(path));
    assertEquals(expected, RewardJournal.open(path).forPlayer(owner));
    try (var files = Files.list(root)) {
      var archive = files.filter(p -> p.getFileName().toString().startsWith("claims.json.archive-")).findFirst().orElseThrow();
      assertArrayEquals(before, Files.readAllBytes(archive));
    }
  }

  @Test void missingFilesStartShardedAndCorruptOnesFailClosed() throws Exception {
    Path path = root.resolve("claims.json"), keys = root.resolve("keys.json");
    assertTrue(RewardStorageMaintenance.ensureSharded(path));
    assertTrue(KeyStorageMaintenance.ensureSharded(keys));
    assertFalse(KeyStorageMaintenance.ensureSharded(keys));
    assertNull(new KeyLedger(keys).get(UUID.randomUUID(), UUID.randomUUID()));
    Path bad = root.resolve("bad.json");
    Files.writeString(bad, "{ not json");
    assertThrows(java.io.IOException.class, () -> RewardStorageMaintenance.ensureSharded(bad));
    assertEquals("{ not json", Files.readString(bad));
  }

  @Test void keysMigrateOnceAfterACrashLeftTheMarker() throws Exception {
    Path path = root.resolve("keys.json");
    UUID player = UUID.randomUUID(), claim = UUID.randomUUID();
    new KeyLedger(path).bind(claim, player, "zianmanager:rare_key");
    Files.writeString(path.resolveSibling("keys.json.maintenance"), "crashed");
    assertTrue(KeyStorageMaintenance.ensureSharded(path));
    assertFalse(KeyStorageMaintenance.ensureSharded(path));
    assertEquals("RESERVED", new KeyLedger(path).get(player, claim).phase());
  }

  @Test void applyingAndReviewClaimsSurviveMigrationUntouched() throws Exception {
    Path path = root.resolve("claims.json");
    UUID owner = UUID.randomUUID();
    var old = RewardJournal.open(path);
    var reward = new RewardDefinition("avecoins:coppercoin", 1, List.of());
    old.reserve(owner, "applying", reward);
    old.reserve(owner, "review", reward);
    old.phase(old.latest(owner, "applying").id(), 0, RewardClaim.Phase.APPLYING, "intent");
    old.phase(old.latest(owner, "review").id(), 0, RewardClaim.Phase.APPLYING, "intent");
    old.phase(old.latest(owner, "review").id(), 0, RewardClaim.Phase.REVIEW_REQUIRED, "unsure");
    var expected = new HashSet<>(old.forPlayer(owner));
    assertTrue(RewardStorageMaintenance.ensureSharded(path));
    var migrated = RewardJournal.open(path);
    assertEquals(expected, new HashSet<>(migrated.forPlayer(owner)));
    assertEquals(RewardClaim.Phase.APPLYING, migrated.latest(owner, "applying").parts().get(0).phase());
    assertEquals(RewardClaim.Phase.REVIEW_REQUIRED, migrated.latest(owner, "review").parts().get(0).phase());
    assertEquals(2, migrated.forPlayer(owner).stream().filter(c -> !c.complete()).count());
  }
}
