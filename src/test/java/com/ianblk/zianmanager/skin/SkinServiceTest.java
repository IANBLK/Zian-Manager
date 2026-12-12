package com.ianblk.zianmanager.skin;

import static org.junit.jupiter.api.Assertions.*;

import com.ianblk.zianmanager.nick.*;
import java.nio.file.*;
import java.util.*;
import java.util.concurrent.atomic.AtomicLong;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class SkinServiceTest {
    @TempDir Path dir;
    final NickService.Actor actor = new NickService.Actor(UUID.randomUUID(), "Admin");
    final AtomicLong clock = new AtomicLong(1_000);
    byte[] png;

    SkinServiceTest() throws Exception { png = SkinValidatorTest.png(64, 64); }
    SkinService service() { return new SkinService(dir.resolve("world/skins"), dir.resolve("config/config-backups"), dir.resolve("config/changes.jsonl"), clock::incrementAndGet); }
    static String key(NickException e) { return e.problem().key().replace("zianmanager.skin.err.", ""); }

    @Test void uploadIsPendingAndCannotBeAssigned() throws Exception {
        var s = service();
        var e = s.upload(actor, "Guardia Real", true, png);
        assertEquals("custom_guardia_real", e.id());
        assertEquals(SkinStore.State.PENDING, e.state());
        assertTrue(e.slim());
        assertEquals(SkinValidator.sha256(png), e.sha256());
        assertFalse(s.assignable(e.id()));
        assertEquals("not_approved", key(assertThrows(NickException.class, () -> s.requireAssignable(e.id()))));
        assertTrue(Files.isRegularFile(dir.resolve("world/skins/custom_guardia_real.png")));
    }

    @Test void approvedCanBeAssignedAndSurvivesReload() throws Exception {
        var s = service();
        s.upload(actor, "Guardia Real", false, png);
        s.approve(actor, "custom_guardia_real");
        assertTrue(s.assignable("custom_guardia_real"));
        s.requireAssignable("custom_guardia_real");
        var again = service().store().get("custom_guardia_real");
        assertEquals(SkinStore.State.APPROVED, again.state());
        assertEquals(actor.name(), again.approvedBy().name());
        assertEquals(actor.uuid(), again.uploadedBy().uuid());
        assertArrayEquals(png, service().store().bytes("custom_guardia_real").orElseThrow());
        assertEquals("already_approved", key(assertThrows(NickException.class, () -> s.approve(actor, "custom_guardia_real"))));
    }

    @Test void jarSkinsAreAlwaysAssignableAndUnknownIdsAreNot() {
        var s = service();
        assertTrue(s.assignable("heraldo_real"));
        assertFalse(s.assignable("custom_nope"));
        assertFalse(s.assignable("../etc"));
    }

    @Test void invalidUploadChangesNothingAndLeavesNoBackup() throws Exception {
        var s = service();
        assertEquals("bad_size", key(assertThrows(NickException.class, () -> s.upload(actor, "Mala", false, SkinValidatorTest.png(32, 32)))));
        assertEquals("bad_name", key(assertThrows(NickException.class, () -> s.upload(actor, "***", false, png))));
        assertTrue(s.store().all().isEmpty());
        assertFalse(Files.exists(dir.resolve("config/config-backups")) && Files.list(dir.resolve("config/config-backups")).findAny().isPresent());
        assertFalse(Files.exists(dir.resolve("world/skins/index.json")));
    }

    @Test void duplicateNameIsRejected() throws Exception {
        var s = service();
        s.upload(actor, "Hola", false, png);
        assertEquals("dup_id", key(assertThrows(NickException.class, () -> s.upload(actor, "hola", true, png))));
    }

    @Test void rejectDeletesPngButNotWhileInUse() throws Exception {
        var s = service();
        s.upload(actor, "Uno", false, png);
        s.approve(actor, "custom_uno");
        assertEquals("in_use", key(assertThrows(NickException.class, () -> s.reject(actor, "custom_uno", id -> 2))));
        assertTrue(Files.exists(dir.resolve("world/skins/custom_uno.png")));
        s.reject(actor, "custom_uno", id -> 0);
        assertFalse(Files.exists(dir.resolve("world/skins/custom_uno.png")));
        assertTrue(service().store().all().isEmpty());
        assertEquals("not_found", key(assertThrows(NickException.class, () -> s.reject(actor, "custom_uno", id -> 0))));
    }

    @Test void slimToggleAndUndoOfApproveAndUpload() throws Exception {
        var s = service();
        s.upload(actor, "Uno", false, png);
        s.approve(actor, "custom_uno");
        s.setSlim(actor, "custom_uno", true);
        assertTrue(s.store().get("custom_uno").slim());
        assertEquals("same_model", key(assertThrows(NickException.class, () -> s.setSlim(actor, "custom_uno", true))));
        s.undo(actor);
        assertFalse(s.store().get("custom_uno").slim());
        s.undo(actor);
        assertEquals(SkinStore.State.PENDING, s.store().get("custom_uno").state());
        s.undo(actor);
        assertTrue(s.store().all().isEmpty());
        assertFalse(Files.exists(dir.resolve("world/skins/custom_uno.png")));
        assertEquals("zianmanager.nick.err.nothing_to_undo", assertThrows(NickException.class, () -> s.undo(actor)).problem().key());
    }

    @Test void undoOfRejectIsRefusedBecauseThePngIsGone() throws Exception {
        var s = service();
        s.upload(actor, "Uno", false, png);
        s.reject(actor, "custom_uno", id -> 0);
        assertEquals("undo_png", key(assertThrows(NickException.class, () -> s.undo(actor))));
        assertTrue(s.store().all().isEmpty());
    }

    @Test void changesAreLoggedWithTheActor() throws Exception {
        var s = service();
        s.upload(actor, "Uno", false, png);
        var log = Files.readString(dir.resolve("config/changes.jsonl"));
        assertTrue(log.contains("\"module\":\"skins\""));
        assertTrue(log.contains(actor.uuid().toString()));
    }

    @Test void tamperedPngIsNotServed() throws Exception {
        var s = service();
        s.upload(actor, "Uno", false, png);
        Files.write(dir.resolve("world/skins/custom_uno.png"), new byte[] {1, 2, 3});
        assertTrue(s.store().bytes("custom_uno").isEmpty());
        assertEquals("png_missing", key(assertThrows(NickException.class, () -> s.approve(actor, "custom_uno"))));
    }

    @Test void indexOfTheFormerFormatWithoutVersionIsReadAndRewrittenAsVersion1() throws Exception {
        Files.createDirectories(dir.resolve("world/skins"));
        var sha = SkinValidator.sha256(png);
        Files.writeString(dir.resolve("world/skins/index.json"), "{\"skins\":[{\"id\":\"custom_viejo\",\"name\":\"Viejo\",\"slim\":false,\"state\":\"approved\",\"uploadedBy\":{\"uuid\":\"" + actor.uuid() + "\",\"name\":\"A\"},\"approvedBy\":null,\"sha256\":\"" + sha + "\"}]}");
        var s = service();
        assertNull(s.store().blocked());
        assertTrue(s.assignable("custom_viejo"));
        s.upload(actor, "Nueva", false, png);
        assertTrue(Files.readString(dir.resolve("world/skins/index.json")).contains("\"version\": 1"));
        assertEquals(2, service().store().all().size());
    }

    @Test void futureVersionAndCorruptIndexBlockWritesAndAreNotOverwritten() throws Exception {
        Files.createDirectories(dir.resolve("world/skins"));
        var file = dir.resolve("world/skins/index.json");
        Files.writeString(file, "{\"version\":2,\"skins\":[]}");
        var s = service();
        assertNotNull(s.store().blocked());
        assertEquals("zianmanager.nick.err.file_future", assertThrows(NickException.class, () -> s.upload(actor, "Uno", false, png)).problem().key());
        assertEquals("{\"version\":2,\"skins\":[]}", Files.readString(file));
        Files.writeString(file, "{\"version\":1,\"skins\":[{\"id\":\"../x\"}]}");
        var corrupt = service();
        assertNotNull(corrupt.store().blocked());
        assertThrows(NickException.class, () -> corrupt.upload(actor, "Uno", false, png));
        assertTrue(Files.readString(file).contains("../x"));
    }

    @Test void idsFromNames() throws Exception {
        assertEquals("custom_guardian_azul", SkinService.idFor("Guardián  Azul!"));
        assertEquals("custom_a1", SkinService.idFor("  A1 "));
        assertThrows(NickException.class, () -> SkinService.idFor("   "));
        assertThrows(NickException.class, () -> SkinService.idFor("x".repeat(33)));
    }

    @Test void customIdsKeepTheNpcValidationFormat() {
        assertTrue(com.ianblk.zianmanager.core.NpcSkins.isCustomId("custom_guardia_real"));
        assertFalse(com.ianblk.zianmanager.core.NpcSkins.isCustomId("custom_"));
        assertFalse(com.ianblk.zianmanager.core.NpcSkins.isCustomId("Custom_A"));
    }

    @Test void storeServesVerifiedBytesFromMemoryAndDropsThemOnAnyWrite() throws Exception {
        var s = service();
        s.upload(actor, "Guardia Real", false, png);
        var store = s.store();
        assertArrayEquals(png, store.bytes("custom_guardia_real").orElseThrow());
        /* el archivo desaparece del disco pero la copia verificada en memoria sigue sirviéndose */
        Files.delete(dir.resolve("world/skins/custom_guardia_real.png"));
        assertArrayEquals(png, store.bytes("custom_guardia_real").orElseThrow());
        /* escribir o borrar vacía la caché: ahora sí manda el disco */
        store.deletePng("custom_guardia_real");
        assertTrue(store.bytes("custom_guardia_real").isEmpty());
        store.writePng("custom_guardia_real", png);
        assertArrayEquals(png, store.bytes("custom_guardia_real").orElseThrow());
        store.writePng("custom_guardia_real", new byte[] {1, 2, 3});
        assertTrue(store.bytes("custom_guardia_real").isEmpty());
    }
}
