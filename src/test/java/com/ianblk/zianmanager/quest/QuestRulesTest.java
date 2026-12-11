package com.ianblk.zianmanager.quest;

import static org.junit.jupiter.api.Assertions.*;

import com.ianblk.zianmanager.nick.NickProblem;
import java.util.*;
import org.junit.jupiter.api.Test;

class QuestRulesTest {
    static final String NPC_A = "a", NPC_B = "b";
    static final QuestRules.Context CTX = new QuestRules.Context(s -> s.equals(NPC_A) || s.equals(NPC_B), s -> s.startsWith("minecraft:"), s -> s.equals("avecoins add {player} 100"));

    static Quest.Step step(String npc, Quest.Delivery... d) { return new Quest.Step(npc, "Hola", List.of(d)); }
    static Quest quest(String id, List<Quest.Step> steps, List<Quest.Reward> rewards) { return new Quest(id, "Misión", NPC_A, steps, rewards, false, 0); }
    static Quest ok() { return quest("guardian_1", List.of(step(NPC_A), step(NPC_B, new Quest.Delivery("minecraft:bread", 3))), List.of(Quest.Reward.item("minecraft:diamond", 2), Quest.Reward.command("avecoins add {player} 100"))); }
    static Set<String> keys(Quest q) { var out = new TreeSet<String>(); for (NickProblem p : QuestRules.validate(q, CTX)) out.add(p.key().replace("zianmanager.quest.err.", "")); return out; }

    @Test void validQuestHasNoProblems() { assertEquals(Set.of(), keys(ok())); }

    @Test void badIdStopsEarly() { assertEquals(Set.of("bad_id"), keys(quest("Mal Id", List.of(), List.of()))); }

    @Test void stepWithoutNpcSaysWhichStep() {
        var q = quest("q", List.of(step(NPC_A), step("")), List.of());
        var p = QuestRules.validate(q, CTX);
        assertEquals("zianmanager.quest.err.step_no_npc", p.get(0).key());
        assertEquals("2", p.get(0).args().get(0));
        assertTrue(String.format(p.get(0).fallback(), p.get(0).args().toArray()).contains("lista de NPC"));
    }

    @Test void deliveryCountAndItemAndDuplicates() {
        assertEquals(Set.of("delivery_count"), keys(quest("q", List.of(step(NPC_A, new Quest.Delivery("minecraft:bread", 0))), List.of())));
        assertEquals(Set.of("delivery_count"), keys(quest("q", List.of(step(NPC_A, new Quest.Delivery("minecraft:bread", -4))), List.of())));
        assertEquals(Set.of("delivery_item"), keys(quest("q", List.of(step(NPC_A, new Quest.Delivery("mod:nada", 1))), List.of())));
        assertEquals(Set.of("delivery_dup"), keys(quest("q", List.of(step(NPC_A, new Quest.Delivery("minecraft:bread", 1), new Quest.Delivery("minecraft:bread", 2))), List.of())));
    }

    @Test void commandOutsideWhitelistIsRejected() {
        assertEquals(Set.of("reward_command"), keys(quest("q", List.of(step(NPC_A)), List.of(Quest.Reward.command("op {player}")))));
    }

    @Test void rewardNeedsItemOrCommandNotBoth() {
        assertEquals(Set.of("reward_both"), keys(quest("q", List.of(step(NPC_A)), List.of(new Quest.Reward("minecraft:dirt", 1, "avecoins add {player} 100")))));
        assertEquals(Set.of("reward_item"), keys(quest("q", List.of(step(NPC_A)), List.of(new Quest.Reward("", 0, "")))));
        assertEquals(Set.of("reward_count"), keys(quest("q", List.of(step(NPC_A)), List.of(Quest.Reward.item("minecraft:dirt", 2305)))));
    }

    @Test void limitsAndCooldown() {
        var many = new ArrayList<Quest.Step>();
        for (int i = 0; i < 17; i++) many.add(step(NPC_A));
        assertEquals(Set.of("steps"), keys(quest("q", many, List.of())));
        assertEquals(Set.of("steps"), keys(quest("q", List.of(), List.of())));
        assertEquals(Set.of("cooldown"), keys(new Quest("q", "n", NPC_A, List.of(step(NPC_A)), List.of(), true, QuestRules.MAX_COOLDOWN + 1)));
        assertEquals(Set.of("no_start_npc", "bad_name"), keys(new Quest("q", " ", "zz", List.of(step(NPC_A)), List.of(), false, 0)));
    }

    @Test void problemArgumentsAreOnlyStringsOrNumbers() {
        var q = new Quest("q", "", "zz", List.of(step(""), step(NPC_A, new Quest.Delivery("x", 0))), List.of(Quest.Reward.command("x")), true, -1);
        for (var p : QuestRules.validate(q, CTX)) for (var a : p.args()) assertTrue(a instanceof String || a instanceof Number, p.key());
    }

    @Test void jsonRoundTrip() {
        var q = ok();
        assertEquals(q, QuestJson.quest(QuestJson.json(q)));
        var map = QuestJson.parse(com.google.gson.JsonParser.parseString(QuestJson.toJson(Map.of(q.id(), q))).getAsJsonObject());
        assertEquals(q, map.get("guardian_1"));
    }

    @Test void duplicateIdInFileIsCorrupt() {
        var json = "{\"version\":1,\"quests\":[" + QuestJson.json(ok()) + "," + QuestJson.json(ok()) + "]}";
        assertThrows(IllegalArgumentException.class, () -> QuestJson.parse(com.google.gson.JsonParser.parseString(json).getAsJsonObject()));
    }
}
