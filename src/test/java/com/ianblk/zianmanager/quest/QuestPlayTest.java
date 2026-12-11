package com.ianblk.zianmanager.quest;

import static org.junit.jupiter.api.Assertions.*;

import java.nio.file.*;
import java.util.*;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class QuestPlayTest {
    @TempDir Path dir;
    final UUID me = UUID.randomUUID();
    static final long H = 3_600_000L;

    static class FakeBag implements QuestPlay.Bag {
        final Map<String, Integer> items = new HashMap<>();
        boolean failTakeOf = false;
        public int count(String item) { return items.getOrDefault(item, 0); }
        public boolean take(String item, int n) { if (failTakeOf && item.equals("minecraft:iron_ingot")) return false; if (count(item) < n) return false; items.merge(item, -n, Integer::sum); return true; }
        public void give(String item, int n) { items.merge(item, n, Integer::sum); }
    }

    Quest quest(boolean repeatable, long cooldown) {
        return new Quest("q", "Misión", "a", List.of(
            new Quest.Step("a", "Habla", List.of()),
            new Quest.Step("b", "Trae cosas", List.of(new Quest.Delivery("minecraft:bread", 3), new Quest.Delivery("minecraft:iron_ingot", 2)))),
            List.of(Quest.Reward.item("minecraft:diamond", 1)), repeatable, cooldown);
    }
    QuestPlay play(Quest... quests) throws Exception {
        var store = new QuestStore(dir.resolve("quests.json"));
        for (var q : quests) store.put(q);
        return new QuestPlay(store, new QuestProgress(dir.resolve("data/quest_progress.json")));
    }

    @Test void fullFlowWithAtomicDelivery() throws Exception {
        var p = play(quest(false, 0));
        var bag = new FakeBag();
        assertEquals(QuestPlay.Kind.START, p.offers(me, "a", 0).get(0).kind());
        assertTrue(p.offers(me, "b", 0).isEmpty());
        assertTrue(p.start(me, "q", "a", 0).ok());
        assertEquals(QuestPlay.Kind.STEP, p.offers(me, "a", 0).get(0).kind());
        assertTrue(p.advance(me, "q", "a", bag, 1).ok());
        assertTrue(p.offers(me, "a", 0).isEmpty());
        var offer = p.offers(me, "b", 0).get(0);
        assertEquals(1, offer.step());
        /* falta hierro: no se quita nada, ni siquiera el pan */
        bag.items.put("minecraft:bread", 5);
        bag.items.put("minecraft:iron_ingot", 1);
        var missing = p.advance(me, "q", "b", bag, 2);
        assertEquals("zianmanager.quest.play.missing", missing.problem().key());
        assertEquals(5, bag.count("minecraft:bread"));
        assertEquals(1, bag.count("minecraft:iron_ingot"));
        assertEquals(1, p.progress().get(me).active().get("q").step());
        /* con todo: se quita lo justo y se completa */
        bag.items.put("minecraft:iron_ingot", 4);
        var done = p.advance(me, "q", "b", bag, 3);
        assertTrue(done.ok());
        assertEquals("q", done.completed().id());
        assertEquals(2, bag.count("minecraft:bread"));
        assertEquals(2, bag.count("minecraft:iron_ingot"));
        assertTrue(p.progress().get(me).active().isEmpty());
        assertEquals(1, p.progress().get(me).done().get("q").count());
        /* no repetible: no se ofrece más ni se puede empezar */
        assertTrue(p.offers(me, "a", 99 * H).isEmpty());
        assertEquals("zianmanager.quest.play.cannot_start", p.start(me, "q", "a", 99 * H).problem().key());
    }

    @Test void failedTakeRollsBackEverythingTaken() throws Exception {
        var p = play(quest(false, 0));
        var bag = new FakeBag();
        bag.items.put("minecraft:bread", 3);
        bag.items.put("minecraft:iron_ingot", 2);
        bag.failTakeOf = true;
        p.start(me, "q", "a", 0);
        p.advance(me, "q", "a", bag, 0);
        assertFalse(p.advance(me, "q", "b", bag, 1).ok());
        assertEquals(3, bag.count("minecraft:bread"));
        assertEquals(2, bag.count("minecraft:iron_ingot"));
        assertEquals(1, p.progress().get(me).active().get("q").step());
    }

    @Test void saveFailureGivesItemsBack() throws Exception {
        var p = play(quest(false, 0));
        var bag = new FakeBag();
        bag.items.put("minecraft:bread", 3);
        bag.items.put("minecraft:iron_ingot", 2);
        p.start(me, "q", "a", 0);
        p.advance(me, "q", "a", bag, 0);
        /* un directorio ocupa el lugar del archivo: la escritura falla */
        Files.delete(dir.resolve("data/quest_progress.json"));
        Files.createDirectories(dir.resolve("data/quest_progress.json/x"));
        var result = p.advance(me, "q", "b", bag, 1);
        assertFalse(result.ok());
        assertEquals(3, bag.count("minecraft:bread"));
        assertEquals(2, bag.count("minecraft:iron_ingot"));
        assertEquals(1, p.progress().get(me).active().get("q").step());
    }

    @Test void wrongNpcAndWrongStepAreRejected() throws Exception {
        var p = play(quest(false, 0));
        var bag = new FakeBag();
        assertEquals("zianmanager.quest.play.wrong_npc", p.start(me, "q", "b", 0).problem().key());
        assertEquals("zianmanager.quest.play.wrong_step", p.advance(me, "q", "a", bag, 0).problem().key());
        p.start(me, "q", "a", 0);
        assertEquals("zianmanager.quest.play.cannot_start", p.start(me, "q", "a", 0).problem().key());
        assertEquals("zianmanager.quest.play.wrong_step", p.advance(me, "q", "b", bag, 0).problem().key());
        assertEquals("zianmanager.quest.err.not_found", p.start(me, "nada", "a", 0).problem().key());
    }

    @Test void nonRepeatableCannotBeOfferedOrStartedAgainEvenAfterAnyWait() throws Exception {
        var q = new Quest("n", "N", "a", List.of(new Quest.Step("a", "", List.of())), List.of(), false, 0);
        var p = play(q);
        p.start(me, "n", "a", 0);
        assertNotNull(p.advance(me, "n", "a", new FakeBag(), 1).completed());
        assertTrue(p.offers(me, "a", 1000 * H).isEmpty());
        assertEquals("zianmanager.quest.play.cannot_start", p.start(me, "n", "a", 1000 * H).problem().key());
    }

    @Test void completionIsReturnedOnlyAfterProgressIsSaved() throws Exception {
        var q = new Quest("s", "S", "a", List.of(new Quest.Step("a", "", List.of())), List.of(Quest.Reward.item("minecraft:diamond", 1)), false, 0);
        var p = play(q);
        p.start(me, "s", "a", 0);
        Files.delete(dir.resolve("data/quest_progress.json"));
        Files.createDirectories(dir.resolve("data/quest_progress.json/x"));
        var r = p.advance(me, "s", "a", new FakeBag(), 1);
        assertFalse(r.ok());
        assertNull(r.completed());
    }

    @Test void repeatableWaitsForCooldown() throws Exception {
        var q = new Quest("r", "R", "a", List.of(new Quest.Step("a", "", List.of())), List.of(), true, 3600);
        var p = play(q);
        var bag = new FakeBag();
        p.start(me, "r", "a", 0);
        assertNotNull(p.advance(me, "r", "a", bag, 1000).completed());
        assertTrue(p.offers(me, "a", 1000 + H - 1).isEmpty());
        assertEquals(1, p.offers(me, "a", 1000 + H).size());
        p.start(me, "r", "a", 1000 + H);
        p.advance(me, "r", "a", bag, 2000 + H);
        assertEquals(2, p.progress().get(me).done().get("r").count());
    }

    @Test void severalActiveQuestsEachNpcShowsItsOwn() throws Exception {
        var q1 = new Quest("q1", "Uno", "a", List.of(new Quest.Step("b", "", List.of())), List.of(), false, 0);
        var q2 = new Quest("q2", "Dos", "a", List.of(new Quest.Step("c", "", List.of())), List.of(), false, 0);
        var p = play(q1, q2);
        assertEquals(2, p.offers(me, "a", 0).size());
        p.start(me, "q1", "a", 0);
        p.start(me, "q2", "a", 0);
        assertTrue(p.offers(me, "a", 0).isEmpty());
        assertEquals("q1", p.offers(me, "b", 0).get(0).quest().id());
        assertEquals("q2", p.offers(me, "c", 0).get(0).quest().id());
    }

    @Test void progressSurvivesRestartAndIsPerPlayer() throws Exception {
        var p = play(quest(false, 0));
        p.start(me, "q", "a", 5);
        var again = new QuestProgress(dir.resolve("data/quest_progress.json"));
        assertEquals(0, again.get(me).active().get("q").step());
        assertTrue(again.get(UUID.randomUUID()).active().isEmpty());
        assertTrue(Files.readString(dir.resolve("data/quest_progress.json")).contains("\"version\": 1"));
    }

    @Test void corruptOrFutureProgressFailsClosed() throws Exception {
        Files.createDirectories(dir.resolve("data"));
        Files.writeString(dir.resolve("data/quest_progress.json"), "{\"version\":2,\"players\":{}}");
        var p = play(quest(false, 0));
        assertNotNull(p.progress().blocked());
        assertTrue(p.offers(me, "a", 0).isEmpty());
        assertFalse(p.start(me, "q", "a", 0).ok());
        assertEquals("{\"version\":2,\"players\":{}}", Files.readString(dir.resolve("data/quest_progress.json")));
        Files.writeString(dir.resolve("data/quest_progress.json"), "[1,");
        assertNotNull(new QuestProgress(dir.resolve("data/quest_progress.json")).blocked());
    }

    @Test void adminResetLetsTheQuestRunAgain() throws Exception {
        var p = play(quest(false, 0));
        p.start(me, "q", "a", 0);
        p.reset(me, "q");
        assertEquals(1, p.offers(me, "a", 0).size());
    }
}
