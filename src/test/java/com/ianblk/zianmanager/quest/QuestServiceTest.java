package com.ianblk.zianmanager.quest;

import static org.junit.jupiter.api.Assertions.*;

import com.ianblk.zianmanager.nick.*;
import java.nio.file.*;
import java.util.*;
import java.util.concurrent.atomic.AtomicLong;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class QuestServiceTest {
    @TempDir Path dir;
    final NickService.Actor actor = new NickService.Actor(UUID.randomUUID(), "Admin");
    final AtomicLong clock = new AtomicLong(1_000);
    final QuestService.Env env = new QuestService.Env(s -> s.equals("a") || s.equals("b"), s -> s.startsWith("minecraft:"));

    QuestService service() { return new QuestService(dir.resolve("config/quests.json"), dir.resolve("config/quest-commands.json"), dir.resolve("config/config-backups"), dir.resolve("config/changes.jsonl"), clock::incrementAndGet); }
    static String key(NickException e) { return e.problem().key().replace("zianmanager.quest.err.", ""); }
    Quest withCommand(String id, String cmd) { return new Quest(id, "N", "a", List.of(new Quest.Step("a", "t", List.of())), List.of(Quest.Reward.command(cmd)), false, 0); }
    Quest plain(String id) { return new Quest(id, "N", "a", List.of(new Quest.Step("b", "t", List.of())), List.of(), false, 0); }

    @Test void createEditDeleteAndDuplicates() throws Exception {
        var s = service();
        s.save(actor, plain("q1"), true, env, false);
        assertEquals("dup_id", key(assertThrows(NickException.class, () -> s.save(actor, plain("q1"), true, env, false))));
        assertEquals("not_found", key(assertThrows(NickException.class, () -> s.save(actor, plain("q2"), false, env, false))));
        s.save(actor, new Quest("q1", "Otro", "a", plain("q1").steps(), List.of(), false, 0), false, env, false);
        assertEquals("Otro", service().store().get("q1").name());
        s.delete(actor, "q1");
        assertTrue(service().store().all().isEmpty());
    }

    @Test void invalidQuestChangesNothingAndLeavesNoBackup() throws Exception {
        var s = service();
        var bad = new Quest("q1", "N", "zz", List.of(), List.of(), false, 0);
        assertEquals("zianmanager.quest.err.no_start_npc", assertThrows(NickException.class, () -> s.save(actor, bad, true, env, true)).problem().key());
        assertFalse(Files.exists(dir.resolve("config/quests.json")));
        assertFalse(Files.exists(dir.resolve("config/config-backups")) && Files.list(dir.resolve("config/config-backups")).findAny().isPresent());
    }

    @Test void whitelistNeedsOp4AndCommandRewardsNeedWhitelistAndOp4() throws Exception {
        var s = service();
        assertEquals("need_op4", key(assertThrows(NickException.class, () -> s.addCommand(actor, "avecoins add {player} 5", false))));
        s.addCommand(actor, "avecoins add {player} 5", true);
        assertEquals("need_op4", key(assertThrows(NickException.class, () -> s.save(actor, withCommand("q1", "avecoins add {player} 5"), true, env, false))));
        assertEquals("reward_command", key(assertThrows(NickException.class, () -> s.save(actor, withCommand("q1", "op {player}"), true, env, true))));
        s.save(actor, withCommand("q1", "avecoins add {player} 5"), true, env, true);
        /* un admin sin OP 4 puede editar otras partes si los comandos no cambian */
        s.save(actor, new Quest("q1", "Nuevo nombre", "a", withCommand("q1", "x").steps(), withCommand("q1", "avecoins add {player} 5").rewards(), false, 0), false, env, false);
        assertEquals("Nuevo nombre", s.store().get("q1").name());
    }

    @Test void commandInUseCannotBeRemoved() throws Exception {
        var s = service();
        s.addCommand(actor, "give {player} diamond", true);
        s.save(actor, withCommand("q1", "give {player} diamond"), true, env, true);
        var e = assertThrows(NickException.class, () -> s.removeCommand(actor, "give {player} diamond", true));
        assertEquals("cmd_in_use", key(e));
        assertTrue(e.getMessage().contains("q1"));
        assertEquals("need_op4", key(assertThrows(NickException.class, () -> s.removeCommand(actor, "give {player} diamond", false))));
        s.delete(actor, "q1");
        s.removeCommand(actor, "give {player} diamond", true);
        assertTrue(service().commands().commands().isEmpty());
    }

    @Test void commandFormatIsChecked() {
        var s = service();
        assertEquals("cmd_slash", key(assertThrows(NickException.class, () -> s.addCommand(actor, "/give x", true))));
        assertEquals("cmd_format", key(assertThrows(NickException.class, () -> s.addCommand(actor, "give x\nop y", true))));
        assertEquals("cmd_format", key(assertThrows(NickException.class, () -> s.addCommand(actor, " ", true))));
    }

    @Test void corruptWhitelistFailsClosed() throws Exception {
        Files.createDirectories(dir.resolve("config"));
        Files.writeString(dir.resolve("config/quest-commands.json"), "{ roto");
        var s = service();
        assertNotNull(s.commands().blocked());
        assertTrue(s.commands().commands().isEmpty());
        assertFalse(s.commands().allowed("anything"));
        assertThrows(NickException.class, () -> s.addCommand(actor, "say hola", true));
        assertEquals("{ roto", Files.readString(dir.resolve("config/quest-commands.json")));
        Files.writeString(dir.resolve("config/quest-commands.json"), "{\"version\":3,\"commands\":[\"say x\"]}");
        var future = service();
        assertFalse(future.commands().allowed("say x"));
        assertThrows(NickException.class, () -> future.addCommand(actor, "say y", true));
    }

    @Test void undoRestoresPreviousStateAndConsumesTheBackup() throws Exception {
        var s = service();
        s.save(actor, plain("q1"), true, env, false);
        s.save(actor, plain("q2"), true, env, false);
        s.undo(actor, false);
        assertEquals(Set.of("q1"), s.store().all().keySet());
        s.undo(actor, false);
        assertTrue(s.store().all().isEmpty());
        assertEquals("zianmanager.nick.err.nothing_to_undo", assertThrows(NickException.class, () -> s.undo(actor, false)).problem().key());
    }

    @Test void undoRestoresMaxActiveSetting() throws Exception {
        var s = service();
        s.setMaxActive(actor, 5);
        s.setMaxActive(actor, 20);
        s.undo(actor, false);
        assertEquals(5, s.settings().maxActive());
        assertEquals(5, service().settings().maxActive());
        s.undo(actor, false);
        assertEquals(10, s.settings().maxActive());
    }

    @Test void undoOfWhitelistNeedsOp4AndNeverOrphansACommand() throws Exception {
        var s = service();
        s.addCommand(actor, "say a", true);
        s.addCommand(actor, "say b", true);
        s.save(actor, withCommand("q1", "say b"), true, env, true);
        s.undo(actor, true); /* deshace la misión */
        assertTrue(s.store().all().isEmpty());
        s.save(actor, withCommand("q1", "say b"), true, env, true);
        s.delete(actor, "q1");
        s.removeCommand(actor, "say b", true);
        /* la última copia es la lista blanca anterior: restaurarla es válido (ninguna misión usa «say b») */
        assertEquals("need_op4", key(assertThrows(NickException.class, () -> s.undo(actor, false))));
        s.undo(actor, true);
        assertEquals(Set.of("say a", "say b"), s.commands().commands());
        /* ahora la última copia es la de las misiones: restaurar q1 es válido porque «say b» sigue permitido */
        s.undo(actor, true);
        assertNotNull(s.store().get("q1"));
    }

    @Test void undoOfQuestsThatChangeCommandsNeedsOp4() throws Exception {
        var s = service();
        s.addCommand(actor, "say a", true);
        s.save(actor, withCommand("q1", "say a"), true, env, true);
        s.delete(actor, "q1");
        assertEquals("need_op4", key(assertThrows(NickException.class, () -> s.undo(actor, false))));
        s.undo(actor, true);
        assertNotNull(s.store().get("q1"));
    }

    @Test void undoRefusesQuestsUsingACommandNoLongerAllowed() throws Exception {
        var s = service();
        s.addCommand(actor, "say a", true);
        s.save(actor, withCommand("q1", "say a"), true, env, true);
        s.delete(actor, "q1");
        /* el admin edita el archivo a mano y quita el comando */
        Files.writeString(dir.resolve("config/quest-commands.json"), "{\"version\":1,\"commands\":[]}");
        var again = service();
        assertEquals("undo_commands", key(assertThrows(NickException.class, () -> again.undo(actor, true))));
        assertTrue(again.store().all().isEmpty());
    }

    @Test void backupsRotateToTenAndChangesAreLogged() throws Exception {
        var s = service();
        for (int i = 0; i < 14; i++) s.save(actor, new Quest("q", "N" + i, "a", plain("q").steps(), List.of(), false, 0), i == 0, env, false);
        try (var files = Files.list(dir.resolve("config/config-backups"))) { assertEquals(10, files.count()); }
        var lines = Files.readAllLines(dir.resolve("config/changes.jsonl"));
        assertEquals(14, lines.size());
        assertTrue(lines.get(0).contains("\"module\":\"misiones\"") && lines.get(0).contains("crear misión q"));
    }

    @Test void nickUndoIgnoresQuestBackups() throws Exception {
        var s = service();
        s.save(actor, plain("q1"), true, env, false);
        var nicks = new NickService(dir.resolve("data/nicks.json"), dir.resolve("config/nick-filter.json"), dir.resolve("config/config-backups"), dir.resolve("config/changes.jsonl"), n -> null, clock::incrementAndGet);
        assertEquals("zianmanager.nick.err.nothing_to_undo", assertThrows(NickException.class, () -> nicks.undo(actor)).problem().key());
        assertNotNull(service().store().get("q1"));
    }
}
