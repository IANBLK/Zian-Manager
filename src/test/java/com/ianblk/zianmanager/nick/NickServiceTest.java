package com.ianblk.zianmanager.nick;

import static org.junit.jupiter.api.Assertions.*;

import java.nio.file.*;
import java.util.*;
import java.util.concurrent.atomic.AtomicLong;
import org.junit.jupiter.api.*;
import org.junit.jupiter.api.io.TempDir;

class NickServiceTest {
    @TempDir Path dir;
    final UUID admin = UUID.randomUUID(), a = UUID.randomUUID(), b = UUID.randomUUID();
    final NickService.Actor actor = new NickService.Actor(admin, "Admin");
    final AtomicLong clock = new AtomicLong(1_000);
    Map<String, UUID> real = new HashMap<>();

    NickService service() {
        return new NickService(dir.resolve("data/nicks.json"), dir.resolve("config/nick-filter.json"), dir.resolve("config/config-backups"), dir.resolve("config/changes.jsonl"), real::get, clock::incrementAndGet);
    }

    @Test void indexAndRemove() throws Exception {
        var s = service();
        s.set(actor, a, "Ana", "Reina");
        assertEquals("Reina", s.store().nick(a));
        assertEquals(a, s.store().owner("reina"));
        assertEquals(admin, s.store().entry(a).setBy());
        assertEquals(Set.of(a), s.remove(actor, a, "Ana"));
        assertNull(s.store().nick(a));
        assertNull(s.store().owner("reina"));
        assertEquals("zianmanager.nick.err.none", assertThrows(NickException.class, () -> s.remove(actor, a, "Ana")).problem().key());
    }

    @Test void changingNickFreesThePreviousOne() throws Exception {
        var s = service();
        s.set(actor, a, "Ana", "Reina");
        s.set(actor, a, "Ana", "Duquesa");
        assertNull(s.store().owner("reina"));
        s.set(actor, b, "Beto", "Reina");
        assertEquals(b, s.store().owner("reina"));
        assertEquals("zianmanager.nick.err.taken", assertThrows(NickException.class, () -> s.set(actor, a, "Ana", "REINA")).problem().key());
    }

    @Test void persistsAndReloads() throws Exception {
        service().set(actor, a, "Ana", "Reina");
        var again = service();
        assertEquals("Reina", again.store().nick(a));
        assertTrue(Files.readString(dir.resolve("data/nicks.json")).contains("\"version\": 1"));
    }

    @Test void realNameOfAnotherPlayerRejected() throws Exception {
        real.put("notch", b);
        var s = service();
        assertThrows(NickException.class, () -> s.set(actor, a, "Ana", "Notch"));
        s.set(actor, b, "Notch", "Notch");
    }

    @Test void backupsRotateToTen() throws Exception {
        var s = service();
        for (int i = 0; i < 14; i++) s.set(actor, a, "Ana", "Nick" + i);
        try (var files = Files.list(dir.resolve("config/config-backups"))) {
            assertEquals(10, files.filter(f -> f.toString().endsWith("_nicks.json.bak")).count());
        }
    }

    @Test void undoRestoresPreviousStateAndConsumesBackup() throws Exception {
        var s = service();
        s.set(actor, a, "Ana", "Reina");
        s.set(actor, a, "Ana", "Duquesa");
        assertEquals(Set.of(a), s.undo(actor));
        assertEquals("Reina", s.store().nick(a));
        assertEquals(a, service().store().owner("reina"));
        s.undo(actor);
        assertNull(s.store().nick(a));
        assertEquals("zianmanager.nick.err.nothing_to_undo", assertThrows(NickException.class, () -> s.undo(actor)).problem().key());
    }

    @Test void undoCoversTheFilterToo() throws Exception {
        var s = service();
        s.set(actor, a, "Ana", "Reina");
        s.addWord(actor, "Palabra");
        assertTrue(s.filter().words().contains("palabra"));
        s.undo(actor);
        assertFalse(s.filter().words().contains("palabra"));
        assertEquals("Reina", s.store().nick(a));
    }

    @Test void filterEditedAndUsed() throws Exception {
        var s = service();
        assertTrue(s.filter().blocks("xshitx"));
        s.addWord(actor, "Zorro");
        assertNotNull(s.validate(a, "zorro1"));
        s.removeWord(actor, "zorro");
        assertNull(s.validate(a, "zorro1"));
        assertEquals("zianmanager.nick.err.word", assertThrows(NickException.class, () -> s.addWord(actor, "a b")).problem().key());
    }

    @Test void changesAreLogged() throws Exception {
        service().set(actor, a, "Ana", "Reina");
        var lines = Files.readAllLines(dir.resolve("config/changes.jsonl"));
        assertEquals(1, lines.size());
        assertTrue(lines.get(0).contains("\"module\":\"apodos\"") && lines.get(0).contains(admin.toString()) && lines.get(0).contains("Admin"));
    }

    @Test void corruptFileIsNeverOverwritten() throws Exception {
        Files.createDirectories(dir.resolve("data"));
        Files.writeString(dir.resolve("data/nicks.json"), "{ esto no es json");
        var s = service();
        assertNotNull(s.store().blocked());
        var error = assertThrows(NickException.class, () -> s.set(actor, a, "Ana", "Reina"));
        assertEquals("zianmanager.nick.err.file_corrupt", error.problem().key());
        assertEquals("{ esto no es json", Files.readString(dir.resolve("data/nicks.json")));
        assertFalse(Files.exists(dir.resolve("config/config-backups")));
    }

    @Test void futureVersionIsNeverOverwritten() throws Exception {
        Files.createDirectories(dir.resolve("data"));
        String future = "{\"version\":9,\"nicks\":{}}";
        Files.writeString(dir.resolve("data/nicks.json"), future);
        var s = service();
        assertEquals("zianmanager.nick.err.file_future", assertThrows(NickException.class, () -> s.set(actor, a, "Ana", "Reina")).problem().key());
        assertEquals(future, Files.readString(dir.resolve("data/nicks.json")));
    }

    @Test void futureFilterKeepsDefaultsInMemoryAndFileUntouched() throws Exception {
        Files.createDirectories(dir.resolve("config"));
        String future = "{\"version\":4,\"words\":[\"x\"]}";
        Files.writeString(dir.resolve("config/nick-filter.json"), future);
        var s = service();
        assertTrue(s.filter().blocks("fuck"));
        assertThrows(NickException.class, () -> s.addWord(actor, "zorro"));
        assertEquals(future, Files.readString(dir.resolve("config/nick-filter.json")));
    }

    @Test void legacyVersionZeroIsMigratedOnNextWrite() throws Exception {
        Files.createDirectories(dir.resolve("data"));
        Files.writeString(dir.resolve("data/nicks.json"), "{\"nicks\":{\"" + a + "\":\"Vieja\"}}");
        var s = service();
        assertNull(s.store().blocked());
        assertEquals("Vieja", s.store().nick(a));
        s.set(actor, b, "Beto", "Nueva");
        var text = Files.readString(dir.resolve("data/nicks.json"));
        assertTrue(text.contains("\"version\": 1") && text.contains("Vieja") && text.contains("Nueva"));
    }

    @Test void filterFileCreatedWithDefaults() throws Exception {
        service();
        assertTrue(Files.readString(dir.resolve("config/nick-filter.json")).contains("\"version\": 1"));
    }
}
