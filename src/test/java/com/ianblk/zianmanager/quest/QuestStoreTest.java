package com.ianblk.zianmanager.quest;

import static org.junit.jupiter.api.Assertions.*;

import java.nio.file.*;
import java.util.*;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class QuestStoreTest {
    @TempDir Path dir;

    @Test void savesAndReloadsWithVersion() throws Exception {
        var file = dir.resolve("config/quests.json");
        var s = new QuestStore(file);
        s.put(QuestRulesTest.ok());
        assertTrue(Files.readString(file).contains("\"version\": 1"));
        assertEquals(QuestRulesTest.ok(), new QuestStore(file).get("guardian_1"));
        assertNotNull(s.remove("guardian_1"));
        assertTrue(new QuestStore(file).all().isEmpty());
    }

    @Test void fileWithoutVersionIsReadAsVersionZero() throws Exception {
        var file = dir.resolve("quests.json");
        Files.writeString(file, "{\"quests\":[" + QuestJson.json(QuestRulesTest.ok()) + "]}");
        assertEquals(1, new QuestStore(file).all().size());
    }

    @Test void futureVersionFailsClosedAndIsNeverOverwritten() throws Exception {
        var file = dir.resolve("quests.json");
        var future = "{\"version\":9,\"quests\":[]}";
        Files.writeString(file, future);
        var s = new QuestStore(file);
        assertNotNull(s.blocked());
        assertEquals("zianmanager.nick.err.file_future", s.blocked().key());
        assertThrows(Exception.class, () -> s.put(QuestRulesTest.ok()));
        assertEquals(future, Files.readString(file));
    }

    @Test void corruptFileFailsClosedAndIsKept() throws Exception {
        var file = dir.resolve("quests.json");
        Files.writeString(file, "{no json");
        var s = new QuestStore(file);
        assertNotNull(s.blocked());
        assertThrows(Exception.class, () -> s.put(QuestRulesTest.ok()));
        assertEquals("{no json", Files.readString(file));
        Files.writeString(file, "{\"version\":1,\"quests\":[{\"id\":\"Mal Id\"}]}");
        assertNotNull(new QuestStore(file).blocked());
    }
}
