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

    StreamerModel model() { return new StreamerModel(dir.resolve("config/streamer.json"), dir.resolve("data"), dir.resolve("config/backups"), dir.resolve("config/changes.jsonl"), clock::incrementAndGet, new LinkCodes(new java.util.Random(7)::nextInt), n -> 0); }
    StreamerConfig withDrop(StreamerConfig base) { return base.withDrops(List.of(StreamerConfig.Drop.item("d1", 5, "minecraft:diamond", 2))).with(true, 1, true, true); }
    static StreamPlatform.ChatMessage chat(String id, String text) { return new StreamPlatform.ChatMessage("zianblk", id, "viewer" + id, text); }
    static StreamerModel.Sample live(StreamPlatform.Chatter... who) { return new StreamerModel.Sample(Set.of("zianblk"), Map.of("zianblk", List.of(who))); }
    static StreamerModel.Sample offline() { return new StreamerModel.Sample(Set.of(), Map.of()); }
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
        var viewers = live(chatter("1"), chatter("9"));
        assertEquals(Set.of("zianblk"), m.onPoll(viewers, PLATFORM, t).wentLive());
        assertEquals(0, m.pending().size(player));
        var out = m.onPoll(viewers, PLATFORM, t + 60_000);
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
        var viewers = live(chatter("1"));
        m.onPoll(offline(), PLATFORM, 1_000_000);
        m.onPoll(offline(), PLATFORM, 1_060_000);
        assertEquals(0, m.links().seconds(player));
        m.onPoll(viewers, PLATFORM, 1_120_000);
        var off = m.onPoll(offline(), PLATFORM, 1_180_000);
        assertEquals(Set.of("zianblk"), off.wentOffline());
        assertEquals(0, m.pending().size(player));
        m.save(admin, m.config().withDrops(List.of()), env, false, "vaciar");
        m.onPoll(viewers, PLATFORM, 2_000_000);
        m.onPoll(viewers, PLATFORM, 2_060_000);
        assertEquals(0, m.links().seconds(player));
    }

    @Test void partialTimeAccumulatesAcrossRestart() throws Exception {
        var m = model();
        m.save(admin, withDrop(m.config()).with(true, 2, true, true), env, false, "test");
        m.onChat(PLATFORM, chat("1", "!zian " + m.issueCode(player)));
        var viewers = live(chatter("1"));
        m.onPoll(viewers, PLATFORM, 1_000_000);
        m.onPoll(viewers, PLATFORM, 1_060_000);
        assertEquals(60, m.links().seconds(player));
        assertEquals(60, model().links().seconds(player));
        assertTrue(m.onPoll(viewers, PLATFORM, 1_120_000).queued().contains(player));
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

    @Test void fakePlatformDeliversChatAndFiltersLive() throws Exception {
        var f = new FakeStreamPlatform();
        var seen = new ArrayList<String>();
        f.say("zianblk", "1", "a", "perdido");
        f.listen(msg -> seen.add(msg.text()), r -> seen.add(r.title()));
        f.say("zianblk", "1", "a", "!zian ABC");
        f.redeem("1", "a", "Premio");
        assertEquals(List.of("!zian ABC", "Premio"), seen);
        f.setLive("zianblk");
        assertEquals(Set.of("zianblk"), f.live(List.of(new StreamPlatform.Channel("", "zianblk"), new StreamPlatform.Channel("", "otro"))));
        f.forbid("otro");
        assertThrows(StreamPlatform.Forbidden.class, () -> f.chatters(new StreamPlatform.Channel("", "otro")));
    }

    UUID linkViewer(StreamerModel m, String id, String channel) throws Exception {
        var p = UUID.randomUUID();
        m.onChat(PLATFORM, new StreamPlatform.ChatMessage(channel, id, "viewer" + id, "!zian " + m.issueCode(p)));
        return p;
    }

    @Test void creatorChannelsAreWatchedAndCodesWorkInAnyWatchedChannel() throws Exception {
        var m = model();
        var creator = linkViewer(m, "50", "zianblk");
        assertEquals(List.of("zianblk"), m.channels(PLATFORM).stream().map(StreamPlatform.Channel::login).toList());
        m.registerChannel(creator, admin, PLATFORM);
        assertEquals(List.of("zianblk", "viewer50"), m.channels(PLATFORM).stream().map(StreamPlatform.Channel::login).toList());
        assertEquals("zianmanager.streamer.err.channel_exists", assertThrows(NickException.class, () -> m.registerChannel(creator, admin, PLATFORM)).problem().key());
        assertEquals("zianmanager.streamer.err.need_link", assertThrows(NickException.class, () -> m.registerChannel(UUID.randomUUID(), admin, PLATFORM)).problem().key());
        var other = UUID.randomUUID();
        assertTrue(m.onChat(PLATFORM, new StreamPlatform.ChatMessage("viewer50", "7", "siete", "!zian " + m.issueCode(other))).isPresent());
        assertTrue(m.onChat(PLATFORM, new StreamPlatform.ChatMessage("canalajeno", "8", "ocho", "!zian " + m.issueCode(UUID.randomUUID()))).isEmpty(), "canal no vigilado");
        assertEquals(List.of("zianblk", "viewer50"), model().channels(PLATFORM).stream().map(StreamPlatform.Channel::login).toList(), "persiste");
        m.removeChannel(creator, admin);
        assertEquals(1, m.channels(PLATFORM).size());
        assertEquals("zianmanager.streamer.err.channel_missing", assertThrows(NickException.class, () -> m.removeChannel(creator, admin)).problem().key());
    }

    @Test void oldLinksFileWithoutChannelsIsRead() throws Exception {
        Files.createDirectories(dir.resolve("data"));
        var id = UUID.randomUUID();
        Files.writeString(dir.resolve("data/links.json"), "{\"version\":1,\"links\":{\"" + id + "\":{\"platform\":\"twitch\",\"accountId\":\"5\",\"login\":\"cinco\",\"at\":1}},\"seconds\":{}}");
        var m = model();
        assertNull(m.links().blocked());
        assertEquals("5", m.links().get(id).accountId());
        assertTrue(m.links().state().channels().isEmpty());
    }

    @Test void viewerCountsOnceAcrossChannelsAndStreamerDoesNotWinOwnChannel() throws Exception {
        var m = model();
        m.save(admin, withDrop(m.config()), env, false, "test");
        var creator = linkViewer(m, "50", "zianblk");
        m.registerChannel(creator, admin, PLATFORM);
        var viewer = linkViewer(m, "1", "zianblk");
        var sample = new StreamerModel.Sample(Set.of("zianblk", "viewer50"), Map.of("zianblk", List.of(chatter("1"), chatter("50")), "viewer50", List.of(chatter("1"), chatter("50"))));
        m.onPoll(sample, PLATFORM, 5_000_000);
        var out = m.onPoll(sample, PLATFORM, 5_060_000);
        assertEquals(Set.of(viewer, creator), out.queued(), "el creador gana en el canal ajeno pero no en el suyo");
        assertEquals(1, m.pending().size(viewer), "una sola vez por sondeo");
        assertEquals(1, m.pending().size(creator));
        assertEquals(Set.of(creator), m.liveStreamers(PLATFORM));
    }

    @Test void chanceFixedEntriesAndRedemptions() throws Exception {
        var m = model();
        var cfg = withDrop(m.config()).withChance(50).withFixed(List.of(StreamerConfig.Drop.item("f1", 1, "minecraft:bread", 3)))
            .withRedemptions(List.of(new StreamerConfig.Redemption("Pan gratis", StreamerConfig.Drop.item("r1", 1, "minecraft:bread", 1))));
        m.save(admin, cfg, env, false, "test");
        assertEquals(cfg, model().config());
        var p = linkViewer(m, "1", "zianblk");
        m.onPoll(live(chatter("1")), PLATFORM, 1_000_000);
        var miss = new StreamerModel.Sample(Set.of("zianblk"), Map.of("zianblk", List.of(chatter("1"))));
        var model2 = new StreamerModel(dir.resolve("config/streamer.json"), dir.resolve("data"), dir.resolve("config/backups"), dir.resolve("config/changes.jsonl"), clock::incrementAndGet, new LinkCodes(new java.util.Random(7)::nextInt), n -> 99);
        model2.onPoll(miss, PLATFORM, 2_000_000);
        model2.onPoll(miss, PLATFORM, 2_060_000);
        assertEquals(List.of("fixed.f1"), model2.pending().get(p).stream().map(PendingDrops.Entry::drop).toList(), "con 99 no cae el sorteo (50 %) pero sí el fijo");
        m.onPoll(miss, PLATFORM, 3_000_000);
        m.onPoll(miss, PLATFORM, 3_060_000);
        assertTrue(m.pending().get(p).stream().anyMatch(e -> e.drop().equals("d1")));
        assertNull(m.redeem(PLATFORM, new StreamPlatform.Redemption("1", "viewer1", "otro")));
        assertNull(m.redeem(PLATFORM, new StreamPlatform.Redemption("77", "x", "Pan gratis")).player(), "sin vincular se ignora");
        int before = m.pending().size(p);
        assertEquals(p, m.redeem(PLATFORM, new StreamPlatform.Redemption("1", "viewer1", "Pan gratis")).player());
        assertEquals(before + 1, m.pending().size(p));
        assertEquals("points.r1", m.pending().get(p).get(before).drop());
    }

    @Test void drawPicksALinkedViewerOfALiveChannel() throws Exception {
        var m = model();
        m.save(admin, withDrop(m.config()), env, false, "test");
        assertEquals("zianmanager.streamer.err.draw_none", assertThrows(NickException.class, () -> m.draw(null)).problem().key());
        var p = linkViewer(m, "1", "zianblk");
        m.onPoll(live(chatter("1"), chatter("99")), PLATFORM, 1_000_000);
        assertEquals("zianmanager.streamer.err.draw_none", assertThrows(NickException.class, () -> m.draw("otrocanal")).problem().key());
        var r = m.draw("zianblk");
        assertEquals(p, r.player());
        assertEquals("draw.d1", m.pending().get(p).get(0).drop());
    }

    /** Ocupa la ruta con una carpeta no vacía: así cualquier escritura atómica sobre ese archivo falla. */
    void breakFile(Path file) throws Exception {
        Files.deleteIfExists(file); Files.createDirectories(file); Files.writeString(file.resolve("x"), "x");
    }
    void unbreak(Path file) throws Exception { Files.delete(file.resolve("x")); Files.delete(file); }

    @Test void failedTimeWriteQueuesNothingAndFailedQueueReturnsTheSeconds() throws Exception {
        var m = model();
        m.save(admin, withDrop(m.config()), env, false, "test");
        m.onChat(PLATFORM, chat("1", "!zian " + m.issueCode(player)));
        var viewers = live(chatter("1"));
        m.onPoll(viewers, PLATFORM, 5_000_000);
        var links = dir.resolve("data").resolve(StreamerLinks.NAME);
        breakFile(links);
        assertTrue(m.onPoll(viewers, PLATFORM, 5_060_000).queued().isEmpty());
        assertEquals(0, m.pending().size(player), "si falla el contador no se encola nada: no se duplica");
        unbreak(links);
        var pendingFile = dir.resolve("data/pending").resolve(player + ".json");
        breakFile(pendingFile);
        assertTrue(m.onPoll(viewers, PLATFORM, 5_120_000).queued().isEmpty());
        assertEquals(0, m.pending().size(player));
        assertEquals(60, m.links().seconds(player), "si falla la cola se devuelven los segundos");
        unbreak(pendingFile);
        assertEquals(Set.of(player), m.onPoll(viewers, PLATFORM, 5_180_000).queued());
        assertTrue(m.pending().size(player) >= 1);
    }

    @Test void unreadablePendingFolderBlocksAllWrites() throws Exception {
        var folder = dir.resolve("pend-file");
        Files.writeString(folder, "no es una carpeta");
        var pending = new PendingDrops(folder);
        assertNotNull(pending.blockedAll());
        var entry = new PendingDrops.Entry("i", "d", "minecraft:stick", 1, "", 0);
        assertEquals("zianmanager.streamer.err.pending_unreadable", assertThrows(NickException.class, () -> pending.add(player, List.of(entry))).problem().key());
        assertEquals(0, pending.size(player));
    }

    @Test void fullQueueIsReportedOnlyOnce() throws Exception {
        var m = model();
        m.save(admin, withDrop(m.config()), env, false, "test");
        m.onChat(PLATFORM, chat("1", "!zian " + m.issueCode(player)));
        var all = new ArrayList<PendingDrops.Entry>();
        for (int i = 0; i < PendingDrops.MAX_PER_PLAYER; i++) all.add(new PendingDrops.Entry("e" + i, "d1", "minecraft:stick", 1, "", 0));
        m.pending().add(player, all);
        var viewers = live(chatter("1"));
        m.onPoll(viewers, PLATFORM, 5_000_000);
        assertEquals(Set.of(player), m.onPoll(viewers, PLATFORM, 5_060_000).full());
        assertTrue(m.onPoll(viewers, PLATFORM, 5_120_000).full().isEmpty(), "la segunda vez no se repite el aviso");
        assertEquals(PendingDrops.MAX_PER_PLAYER, m.pending().size(player));
    }
}
