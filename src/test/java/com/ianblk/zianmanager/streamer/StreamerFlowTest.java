package com.ianblk.zianmanager.streamer;

import static org.junit.jupiter.api.Assertions.*;

import com.ianblk.zianmanager.nick.*;
import com.ianblk.zianmanager.quest.QuestService;
import java.nio.file.*;
import java.util.*;
import java.util.concurrent.atomic.AtomicLong;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** Vinculación, cola, reinicios, archivos dañados y lista blanca compartida del modo streamer. */
class StreamerFlowTest {
    @TempDir Path dir;
    final NickService.Actor admin = new NickService.Actor(UUID.randomUUID(), "Admin");
    final AtomicLong clock = new AtomicLong(1_000_000);
    final StreamerModel.Env env = new StreamerModel.Env(i -> i.startsWith("minecraft:"), c -> c.startsWith("give "));
    static final String P = "twitch";

    StreamerModel model(int rnd) { return new StreamerModel(dir.resolve("config/streamer.json"), dir.resolve("data"), dir.resolve("config/backups"), dir.resolve("config/changes.jsonl"), clock::incrementAndGet, new LinkCodes(new Random(7)::nextInt), n -> rnd); }
    StreamerModel model() { return model(0); }
    static StreamPlatform.ChatMessage chat(String channel, String id, String text) { return new StreamPlatform.ChatMessage(channel, id, "viewer" + id, text); }
    static StreamerModel.Sample live(String... ids) { return new StreamerModel.Sample(Set.of("zianblk"), Map.of("zianblk", Arrays.stream(ids).map(i -> new StreamPlatform.Chatter(i, "viewer" + i)).toList())); }
    UUID link(StreamerModel m, String id) throws Exception { var p = UUID.randomUUID(); assertTrue(m.onChat(P, chat("zianblk", id, "!zian " + m.issueCode(p))).isPresent()); return p; }
    StreamerConfig drops(StreamerModel m) { return m.config().withDrops(List.of(StreamerConfig.Drop.item("d1", 5, "minecraft:diamond", 2))).with(true, 1, true, true); }

    // 1. Vinculación
    @Test void expiredWrongAndForeignCodesDoNotLink() throws Exception {
        var m = model();
        var p = UUID.randomUUID();
        var code = m.issueCode(p);
        clock.addAndGet(LinkCodes.TTL_MS + 10);
        assertTrue(m.onChat(P, chat("zianblk", "1", "!zian " + code)).isEmpty(), "caducado");
        var fresh = m.issueCode(p);
        assertTrue(m.onChat(P, chat("zianblk", "1", "!zian " + (fresh.charAt(0) == 'A' ? "B" : "A") + fresh.substring(1))).isEmpty(), "incorrecto");
        assertTrue(m.onChat(P, chat("zianblk", "1", "!zian")).isEmpty());
        assertNull(m.links().get(p));
        var other = UUID.randomUUID();
        var otherCode = m.issueCode(other);
        assertEquals(other, m.onChat(P, chat("zianblk", "2", "!zian " + otherCode)).orElseThrow().player(), "el código vincula a su dueño, no a otro");
        assertNull(m.links().get(p));
        assertTrue(m.onChat(P, chat("zianblk", "", "!zian " + fresh)).isEmpty(), "sin id de cuenta");
    }

    @Test void oneAccountNeverEndsInTwoPlayers() throws Exception {
        var m = model();
        var a = link(m, "1");
        var b = link(m, "1");
        assertNull(m.links().get(a));
        assertEquals(1, m.links().state().links().values().stream().filter(l -> l.accountId().equals("1")).count());
        assertEquals(1, model().links().state().links().size());
        assertEquals(b, model().links().byAccount(P, "1"));
    }

    // 2. Drops
    @Test void gapIsCappedAtTwoIntervalsAndDeliveryKeepsOrderAndEmptiesQueue() throws Exception {
        var m = model();
        m.save(admin, drops(m).withFixed(List.of(StreamerConfig.Drop.item("f", 1, "minecraft:bread", 1))), env, false, "t");
        var p = link(m, "1");
        m.onPoll(live("1"), P, 10_000_000);
        m.onPoll(live("1"), P, 10_000_000 + 30 * 60_000L);
        assertEquals(4, m.pending().size(p), "corte de red: máximo 2 intervalos, cada uno fijo + sorteo");
        assertEquals(List.of("fixed.f", "d1", "fixed.f", "d1"), m.pending().get(p).stream().map(PendingDrops.Entry::drop).toList());
        var reloaded = model();
        for (var expected : List.of("fixed.f", "d1", "fixed.f", "d1")) assertEquals(expected, reloaded.pending().pop(p).drop());
        assertNull(reloaded.pending().pop(p));
        assertEquals(0, model().pending().size(p));
        assertFalse(Files.exists(dir.resolve("data/pending/" + p + ".json")));
    }

    @Test void dropChanceBoundsAndZeroWeightsDoNotBreak() throws Exception {
        var m = model(99);
        assertEquals("zianmanager.streamer.err.chance", assertThrows(NickException.class, () -> m.save(admin, drops(m).withChance(0), env, false, "t")).problem().key());
        m.save(admin, drops(m).withChance(100), env, false, "t");
        var p = link(m, "1");
        m.onPoll(live("1"), P, 1_000_000);
        m.onPoll(live("1"), P, 1_060_000);
        assertEquals(1, m.pending().size(p), "con 100 % cae siempre aunque el dado dé 99");
        m.save(admin, m.config().withChance(1), env, false, "t");
        m.onPoll(live("1"), P, 1_120_000);
        assertEquals(1, m.pending().size(p), "con 1 % y dado 99 no cae");
        var zero = StreamerConfig.defaults().withDrops(List.of(StreamerConfig.Drop.item("a", 0, "minecraft:x", 1), StreamerConfig.Drop.item("b", 3, "minecraft:y", 1)));
        assertEquals("b", zero.pick(t -> 0).id());
        assertNull(StreamerConfig.defaults().withDrops(List.of(StreamerConfig.Drop.item("a", 0, "minecraft:x", 1))).pick(t -> 0));
        assertEquals("zianmanager.streamer.err.drop_bad", zero.problem(i -> true, c -> true).key());
    }

    // 3. Reinicios
    @Test void fullStateSurvivesRestart() throws Exception {
        var m = model();
        m.save(admin, drops(m).with(true, 2, true, true), env, false, "t");
        var creator = link(m, "50");
        m.registerChannel(creator, admin, P);
        var viewer = link(m, "1");
        m.onPoll(live("1"), P, 1_000_000);
        m.onPoll(live("1"), P, 1_060_000);
        var again = model();
        assertEquals(m.config(), again.config());
        assertEquals(m.links().state(), again.links().state());
        assertEquals(60, again.links().seconds(viewer));
        assertEquals(Set.of(creator), again.links().state().channels());
        m.onPoll(live("1"), P, 1_120_000);
        assertEquals(1, model().pending().size(viewer));
    }

    @Test void corruptOrFutureFilesFailClosedAndOnlyAffectTheirPlayer() throws Exception {
        var good = UUID.randomUUID(); var bad = UUID.randomUUID(); var future = UUID.randomUUID();
        var pend = dir.resolve("data/pending"); Files.createDirectories(pend);
        Files.writeString(pend.resolve(good + ".json"), "{\"version\":1,\"drops\":[{\"id\":\"x\",\"drop\":\"d\",\"item\":\"minecraft:bread\",\"count\":1,\"at\":1}]}");
        Files.writeString(pend.resolve(bad + ".json"), "{no es json");
        Files.writeString(pend.resolve(future + ".json"), "{\"version\":99,\"drops\":[]}");
        var m = model();
        assertEquals(1, m.pending().size(good));
        assertNotNull(m.pending().blocked(bad));
        assertNotNull(m.pending().blocked(future));
        assertNull(m.pending().blocked(good));
        var e = new PendingDrops.Entry("i", "d", "minecraft:bread", 1, "", 1);
        assertThrows(NickException.class, () -> m.pending().add(bad, List.of(e)));
        assertThrows(NickException.class, () -> m.pending().add(future, List.of(e)));
        m.pending().add(good, List.of(e));
        assertEquals("{no es json", Files.readString(pend.resolve(bad + ".json")));
        assertTrue(Files.readString(pend.resolve(future + ".json")).contains("99"));

        Files.writeString(dir.resolve("data/links.json"), "{\"version\":99}");
        var l = model().links();
        assertNotNull(l.blocked());
        assertThrows(NickException.class, () -> l.update(s -> s));
        assertEquals("{\"version\":99}", Files.readString(dir.resolve("data/links.json")));
        Files.writeString(dir.resolve("data/links.json"), "{\"version\":1,\"links\":{\"" + good + "\":{\"platform\":\"twitch\",\"accountId\":\"1\",\"login\":\"a\"},\"" + bad + "\":{\"platform\":\"twitch\",\"accountId\":\"1\",\"login\":\"b\"}}}");
        assertNotNull(model().links().blocked(), "una cuenta en dos jugadores es un archivo dañado");

        Files.createDirectories(dir.resolve("config"));
        Files.writeString(dir.resolve("config/streamer.json"), "{\"enabled\":tru");
        var c = model();
        assertNotNull(c.store().blocked());
        assertFalse(c.config().enabled(), "falla cerrado: apagado");
        assertThrows(NickException.class, () -> c.save(admin, c.config(), env, true, "x"));
        assertEquals("{\"enabled\":tru", Files.readString(dir.resolve("config/streamer.json")));
    }

    @Test void writesLeaveNoTempFilesAndUndoRestoresPreviousConfig() throws Exception {
        var m = model();
        var before = m.config();
        m.save(admin, drops(m), env, false, "uno");
        var p = link(m, "1");
        m.onPoll(live("1"), P, 1_000_000);
        m.onPoll(live("1"), P, 1_060_000);
        for (var d : List.of(dir.resolve("config"), dir.resolve("data"), dir.resolve("data/pending")))
            try (var files = Files.list(d)) { assertTrue(files.noneMatch(f -> f.getFileName().toString().contains("tmp") || f.getFileName().toString().endsWith(".new")), d.toString()); }
        m.undo(admin, env, false);
        assertEquals(before, m.config());
        assertEquals(before, model().config());
        assertEquals("zianmanager.nick.err.nothing_to_undo", assertThrows(NickException.class, () -> m.undo(admin, env, false)).problem().key());
        assertEquals(1, model().pending().size(p));
    }

    // 5. Lista blanca compartida
    @Test void sharedWhitelistRefusesToRemoveCommandsUsedByDropsFixedOrRedemptions() throws Exception {
        var m = model();
        var q = new QuestService(dir.resolve("config/quests.json"), dir.resolve("config/quest-commands.json"), dir.resolve("config/config-backups"), dir.resolve("config/qchanges.jsonl"), clock::incrementAndGet);
        q.extraUsers(m::usesCommand);
        var cmds = List.of("give {player} minecraft:bread 1", "give {player} minecraft:coal 1", "give {player} minecraft:stick 1", "give {player} minecraft:apple 1");
        for (var c : cmds) q.addCommand(admin, c, true);
        m.save(admin, m.config().withDrops(List.of(StreamerConfig.Drop.command("a", 1, cmds.get(0))))
            .withFixed(List.of(StreamerConfig.Drop.command("b", 1, cmds.get(1))))
            .withRedemptions(List.of(new StreamerConfig.Redemption("Premio", StreamerConfig.Drop.command("c", 1, cmds.get(2))))), env, true, "t");
        for (var c : cmds.subList(0, 3)) {
            assertEquals("zianmanager.quest.err.cmd_in_use", assertThrows(NickException.class, () -> q.removeCommand(admin, c, true)).problem().key(), c);
            assertTrue(q.commands().allowed(c));
        }
        q.removeCommand(admin, cmds.get(3), true);
        assertFalse(q.commands().allowed(cmds.get(3)));
    }
}
