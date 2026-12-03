package com.ianblk.zianmanager.reward;

import com.google.gson.JsonObject;
import java.nio.file.*;
import java.util.*;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import static org.junit.jupiter.api.Assertions.*;

class OnlinePruningTest {
  @TempDir Path root;

  private RewardDefinition repeat() { return new RewardDefinition("avecoins:coppercoin", 1, List.of("{id:\"minecraft:stone\"}"), RewardDefinition.Mode.REPEAT, 1); }

  private void deliver(RewardJournal journal, UUID owner, UUID id) throws Exception {
    RewardDelivery.deliver(journal, owner, id, new RewardDelivery.Port() {
      public String unavailable(RewardClaim.Part part) { return null; }
      public RewardDelivery.Result apply(RewardClaim.Part part) { return RewardDelivery.Result.APPLIED; }
    });
  }

  @Test void oldDeliveredCyclesLoseTheirPayloadButNothingUnresolvedIsTouched() throws Exception {
    Path path = root.resolve("claims.json");
    var journal = RewardJournal.open(path);
    UUID owner = UUID.randomUUID();
    var states = new ArrayList<RewardClaim>();
    for (var phase : List.of("DELIVERED", "APPLYING", "REVIEW", "PENDING")) {
      String trainer = "chest." + phase.toLowerCase();
      journal.reserveAt(owner, trainer, repeat(), 1000, UUID.randomUUID());
      var first = journal.latest(owner, trainer);
      if (phase.equals("DELIVERED")) deliver(journal, owner, first.id());
      if (phase.equals("APPLYING")) journal.phase(first.id(), 0, RewardClaim.Phase.APPLYING, "intent");
      if (phase.equals("REVIEW")) { journal.phase(first.id(), 0, RewardClaim.Phase.APPLYING, "intent"); journal.phase(first.id(), 0, RewardClaim.Phase.REVIEW_REQUIRED, "unsure"); }
      /* a newer cycle exists only for the delivered one, so every old claim is not the latest of its key */
    }
    var all = new LinkedHashMap<UUID, RewardClaim>();
    journal.allForMaintenance().forEach(c -> all.put(c.id(), c));
    long future = System.currentTimeMillis() + 200L * 86400000L;
    var delivered = journal.latest(owner, "chest.delivered");
    RewardClaim newer = new RewardClaim(RewardJournal.id(owner, "chest.delivered", 1), owner, "chest.delivered", future, List.of(), 1, 1, UUID.randomUUID());
    all.put(newer.id(), newer);
    var compacted = RewardJournal.compact(all, future + 1);
    assertTrue(compacted.get(delivered.id()).retired());
    assertTrue(compacted.get(delivered.id()).parts().isEmpty());
    assertEquals(delivered.cycle(), compacted.get(delivered.id()).cycle());
    assertEquals(delivered.battle(), compacted.get(delivered.id()).battle());
    for (var trainer : List.of("chest.applying", "chest.review", "chest.pending"))
      assertEquals(journal.latest(owner, trainer), compacted.get(journal.latest(owner, trainer).id()));
    assertEquals(newer, compacted.get(newer.id()));
    var json = new JsonObject();
    json.addProperty("schemaVersion", 2);
    json.add("claims", RewardFiles.GSON.toJsonTree(List.copyOf(compacted.values())));
    Path file = root.resolve("compacted.json");
    RewardFiles.write(file, json);
    var reopened = RewardJournal.open(file);
    assertEquals(newer, reopened.latest(owner, "chest.delivered"));
    assertTrue(reopened.get(delivered.id()).complete());
  }
}
