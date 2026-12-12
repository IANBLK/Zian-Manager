package com.ianblk.zianmanager.quest;

import static org.junit.jupiter.api.Assertions.*;

import com.ianblk.zianmanager.nick.NickException;
import java.nio.file.*;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class QuestSettingsTest {
    @TempDir Path dir;

    @Test void setPersistsAndRangeIsOneToFifty() throws Exception {
        var file = dir.resolve(QuestSettings.NAME);
        var s = new QuestSettings(file);
        assertEquals(10, s.maxActive());
        s.set(1);
        s.set(50);
        assertEquals(50, new QuestSettings(file).maxActive());
        assertThrows(NickException.class, () -> s.set(0));
        assertThrows(NickException.class, () -> s.set(51));
        assertEquals(50, s.maxActive());
    }

    @Test void outOfRangeFileIsBlocked() throws Exception {
        var file = dir.resolve(QuestSettings.NAME);
        Files.writeString(file, "{\"version\":1,\"maxActive\":99}");
        assertNotNull(new QuestSettings(file).blocked());
    }

    @Test void damagedOrFutureFileUsesDefaultAndIsNotOverwritten() throws Exception {
        for (var content : new String[] {"{no es json", "{\"version\":2,\"maxActive\":7}"}) {
            var file = dir.resolve(QuestSettings.NAME);
            Files.writeString(file, content);
            var s = new QuestSettings(file);
            assertEquals(10, s.maxActive());
            assertNotNull(s.blocked());
            assertThrows(NickException.class, () -> s.set(5));
            assertEquals(content, Files.readString(file));
        }
    }
}
