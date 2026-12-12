package com.ianblk.zianmanager.streamer;

import static org.junit.jupiter.api.Assertions.*;

import com.google.gson.JsonParser;
import com.ianblk.zianmanager.nick.*;
import java.nio.file.*;
import java.util.*;
import java.util.concurrent.atomic.AtomicLong;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class StreamerModelTest {
    @TempDir Path dir;
    final NickService.Actor admin = new NickService.Actor(UUID.randomUUID(), "Admin");
    final AtomicLong clock = new AtomicLong(1_000_000);
    final UUID player = UUID.randomUUID();
    final StreamerModel.Env env = new StreamerModel.Env(i -> i.startsWith("minecraft:"), c -> c.equals("give {player} minecraft:bread 1"));
    static final String PLATFORM = "twitch";

    StreamerModel model() { return new StreamerModel(dir.resolve("config/streamer.json"), dir.resolve("data"), dir.resolve("config/backups"), dir.resolve("config/changes.jsonl"), clock::incrementAndGet, new LinkCodes(n -> 0), n -> 0); }
    StreamerConfig withDrop(StreamerConfig base) { return base.withDrops(List.of(StreamerConfig.Drop.item("d1", 5, "minecraft:diamond", 2))).with(true, 1, true, true); }
    static StreamPlatform.ChatMessage chat(String id, String text) { return new StreamPlatform.ChatMessage(id, "viewer" + id, text); }
    static StreamPlatform.Chatter chatter(String id) { return new StreamPlatform.Chatter(id, "viewer" + id); }

    @Test void configRoundTripAndValidation() {
        var cfg = StreamerConfig.defaults().withDrops(List.of(StreamerConfig.Drop.item("a", 1, "minecraft:stick", 3), StreamerConfig.Drop.command("b", 7, "give {player} minecraft:bread 1")));
        assertEquals(cfg, StreamerConfig.parse(JsonParser.parseString(cfg.toJson()).getAsJsonObject()));
        assertNull(cfg.problem(i -> true, c -> true));
        assertEquals("zianmanager.streamer.err.drop_cmd", cfg.problem(i -> true, c -> false).key());
        assertEquals("zianmanager.streamer.err.drop_item", cfg.problem(i -> false, c -> true).key());
        assertEquals("zianmanager.streamer.err.interval", cfg.with(true, 0, true, true).problem(i -> true, c -> true).key());
        assertThrows(IllegalArgumentException.class, () -> StreamerConfig.parse(JsonParser.parseString("{\"version\":1,\"intervalMinutes\":99999}").getAsJsonObject()));
        assertThrows(IllegalArgumentException.class, () -> StreamerConfig.parse(JsonParser.parseString("{\"drops\":[{\"id\":\"a\",\"weight\":0,\"item\":\"minecraft:x\",\"count\":1}]}").getAsJsonObject()));
        assertEquals(30, StreamerConfig.defaults().intervalMinutes());
    }

    @Test void weightedPickFollowsWeights() {
        var cfg = StreamerConfig.defaults().withDrops(List.of(StreamerConfig.Drop.item("a", 1, "minecraft:stick", 1), StreamerConfig.Drop.item("b", 3, "minecraft:coal", 1)));
        assertEquals("a", cfg.pick(t -> 0).id());
        assertEquals("b", cfg.pick(t -> 1).id());
        assertEquals("b", cfg.pick(t -> 3).id());
        assertNull(StreamerConfig.defaults().pick(t -> 0));
    }

    @Test void watchTimeCapsAtTwoPolls() {
        var w = new WatchTime(60_000);
        assertEquals(0, w.step(0, true));
        assertEquals(60, w.step(60_000, true));
        assertEquals(120, w.step(10 * 60_000, true));
        assertEquals(0, w.step(11 * 60_000, false));
        assertEquals(0, w.step(12 * 60_000, true));
    }

    @Test void codesExpireAndAreOnePerPlayer() {
        var c = new LinkCodes();
        var first = c.issue(player, 0);
        assertEquals(6, first.length());
        var second = c.issue(player, 1);
        assertNull(c.peek(first, 2));
        assertEquals(player, c.peek(second.toLowerCase(), 2));
        assertNull(c.peek(second, LinkCodes.TTL_MS + 1));
    }

    @Test void linkReplacesBothSides() throws Exception {
        var m = model();
        var code = m.issueCode(player);
        assertTrue(m.onChat(PLATFORM, chat("1", "hola")).isEmpty());
        assertTrue(m.onChat(PLATFORM, chat("1", "!zian ZZZZZZ")).isEmpty());
        var linked = m.onChat(PLATFORM, chat("1", "!zian " + code.toLowerCase())).orElseThrow();
        assertEquals(player, linked.player());
        assertEquals("1", m.links().get(player).accountId());
        assertTrue(m.onChat(PLATFORM, chat("1", "!zian " + code)).isEmpty(), "el código se gasta");
        var other = UUID.randomUUID();
        var code2 = m.issueCode(other);
        var again = m.onChat(PLATFORM, chat("1", "!zian " + code2)).orElseThrow();
        assertEquals(player, again.replacedPlayer());
        assertNull(m.links().get(player));
        assertEquals("1", m.links().get(other).accountId());
        var third = m.issueCode(other);
        m.onChat(PLATFORM, chat("2", "!zian " + third));
        assertEquals("2", model().links().get(other).accountId(), "persiste y sustituye el vínculo anterior del jugador");
        assertTrue(m.unlink(other, admin));
        assertFalse(m.unlink(other, admin));
    }

    @Test void dropIsQueuedForOfflinePlayerAndSurvivesRestart() throws Exception {
        var m = model();
        m.save(admin, withDrop(m.config()), env, false, "test");
        m.onChat(PLATFORM, chat("1", "!zian " + m.issueCode(player)));
        long t = 5_000_000;
        var viewers = List.of(chatter("1"), chatter("9"));
        assertTrue(m.onPoll(true, viewers, PLATFORM, t).wentLive());
        assertEquals(0, m.pending().size(player));
        var out = m.onPoll(true, viewers, PLATFORM, t + 60_000);
        assertEquals(Set.of(player), out.queued());
        assertEquals(1, m.pending().size(player));
        var again = model();
        assertEquals(1, again.pending().size(player));
        assertEquals("minecraft:diamond", again.pending().get(player).get(0).item());
        assertEquals(0, again.links().seconds(player));
        var entry = again.pending().pop(player);
        assertEquals("d1", entry.drop());
        assertEquals(0, model().pending().size(player), "primero se guarda la cola sin el drop");
    }

    @Test void noTimeWhileOfflineOrWithoutDrops() throws Exception {
        var m = model();
        m.save(admin, withDrop(m.config()), env, false, "test");
        m.onChat(PLATFORM, chat("1", "!zian " + m.issueCode(player)));
        var viewers = List.of(chatter("1"));
        m.onPoll(false, viewers, PLATFORM, 1_000_000);
        m.onPoll(false, viewers, PLATFORM, 1_060_000);
        assertEquals(0, m.links().seconds(player));
        m.onPoll(true, viewers, PLATFORM, 1_120_000);
        var off = m.onPoll(false, viewers, PLATFORM, 1_180_000);
        assertTrue(off.wentOffline());
        assertEquals(0, m.pending().size(player));
        m.save(admin, m.config().withDrops(List.of()), env, false, "vaciar");
        m.onPoll(true, viewers, PLATFORM, 2_000_000);
        m.onPoll(true, viewers, PLATFORM, 2_060_000);
        assertEquals(0, m.links().seconds(player));
    }

    @Test void partialTimeAccumulatesAcrossRestart() throws Exception {
        var m = model();
        m.save(admin, withDrop(m.config()).with(true, 2, true, true), env, false, "test");
        m.onChat(PLATFORM, chat("1", "!zian " + m.issueCode(player)));
        var viewers = List.of(chatter("1"));
        m.onPoll(true, viewers, PLATFORM, 1_000_000);
        m.onPoll(true, viewers, PLATFORM, 1_060_000);
        assertEquals(60, m.links().seconds(player));
        assertEquals(60, model().links().seconds(player));
        assertTrue(m.onPoll(true, viewers, PLATFORM, 1_120_000).queued().contains(player));
    }

    @Test void commandDropsNeedOp4AndWhitelistAndUndoIsGuarded() throws Exception {
        var m = model();
        var cmd = m.config().withDrops(List.of(StreamerConfig.Drop.command("c", 1, "give {player} minecraft:bread 1")));
        assertEquals("need_op4", assertThrows(NickException.class, () -> m.save(admin, cmd, env, false, "x")).problem().key().replace("zianmanager.streamer.err.", ""));
        m.save(admin, cmd, env, true, "x");
        assertEquals(Set.of("give {player} minecraft:bread 1"), model().config().commands());
        assertTrue(m.usesCommand("give {player} minecraft:bread 1"));
        m.save(admin, m.config().withDrops(List.of()), env, true, "quitar");
        var noCommands = new StreamerModel.Env(i -> true, c -> false);
        assertEquals("zianmanager.streamer.err.undo_commands", assertThrows(NickException.class, () -> m.undo(admin, noCommands, true)).problem().key());
        assertEquals("zianmanager.streamer.err.need_op4", assertThrows(NickException.class, () -> m.undo(admin, env, false)).problem().key());
        m.undo(admin, env, true);
        assertEquals(1, m.config().drops().size());
        assertTrue(Files.readString(dir.resolve("config/changes.jsonl")).contains("\"module\":\"streamer\""));
    }

    @Test void futureVersionFilesAreNeverOverwritten() throws Exception {
        Files.createDirectories(dir.resolve("config"));
        Files.writeString(dir.resolve("config/streamer.json"), "{\"version\":99}");
        var m = model();
        assertNotNull(m.store().blocked());
        assertThrows(NickException.class, () -> m.save(admin, m.config(), env, true, "x"));
        assertEquals("{\"version\":99}", Files.readString(dir.resolve("config/streamer.json")));
    }

    @Test void fakePlatformDeliversChat() throws Exception {
        var f = new FakeStreamPlatform();
        var seen = new ArrayList<String>();
        f.say("1", "a", "perdido");
        f.listen(msg -> seen.add(msg.text()));
        f.say("1", "a", "!zian ABC");
        assertEquals(List.of("!zian ABC"), seen);
        f.live = true;
        assertTrue(f.isLive());
    }
}
