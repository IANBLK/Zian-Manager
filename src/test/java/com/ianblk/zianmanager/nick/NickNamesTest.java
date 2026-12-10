package com.ianblk.zianmanager.nick;

import static org.junit.jupiter.api.Assertions.*;

import java.nio.file.*;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class NickNamesTest {
    @TempDir Path dir;
    static final UUID A = new UUID(0, 1), B = new UUID(0, 2);

    @Test void renameFreesOldNameAndPersists() throws Exception {
        var file = dir.resolve("known-names.json");
        var names = new NickNames(file, null);
        names.seen(A, "Alice");
        assertEquals(A, names.uuid("alice"));
        names.seen(A, "Alicia");
        assertNull(names.uuid("Alice"));
        names.seen(B, "Alicia");
        assertEquals(B, names.uuid("ALICIA"));
        assertNull(names.name(A));
        var reloaded = new NickNames(file, null);
        assertEquals(B, reloaded.uuid("alicia"));
        assertNull(reloaded.uuid("nunca"));
        assertTrue(Files.readString(file).contains("\"version\": 1"));
    }

    @Test void seedsFromUserCacheOnlyWhenFileMissing() throws Exception {
        var cache = dir.resolve("usercache.json");
        Files.writeString(cache, "[{\"name\":\"Bob\",\"uuid\":\"" + A + "\",\"expiresOn\":\"x\"},{\"name\":\"mala\"}]");
        var file = dir.resolve("known-names.json");
        var names = new NickNames(file, cache);
        assertEquals(A, names.uuid("bob"));
        assertTrue(Files.exists(file));
        Files.writeString(cache, "[]");
        assertEquals(A, new NickNames(file, cache).uuid("bob"));
    }

    @Test void futureVersionFailsClosedAndIsNotOverwritten() throws Exception {
        var file = dir.resolve("known-names.json");
        Files.writeString(file, "{\"version\":9,\"names\":{}}");
        var names = new NickNames(file, null);
        names.seen(A, "Alice");
        assertEquals("{\"version\":9,\"names\":{}}", Files.readString(file));
    }
}
