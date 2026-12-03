package com.ianblk.zianmanager.core;

import com.google.gson.JsonObject;
import com.ianblk.zianmanager.storage.StorageFiles;
import java.io.IOException;
import java.nio.file.Path;

/** Settings files with formatVersion: legacy files (no version) still load, a future version is neither read nor overwritten. */
public final class VersionedSettings {
    public static final int FORMAT = 1;

    private VersionedSettings() {}

    /** Missing file gives the defaults; an empty or unreadable file fails closed (never replaced by defaults). */
    public static <T> T read(Path file, Class<T> type, T defaults) throws IOException {
        if (!StorageFiles.exists(file)) return defaults;
        var raw = AtomicJson.read(file, JsonObject.class, null);
        if (raw == null) throw new IOException("Ajustes vacíos; archivo conservado: " + file);
        checkVersion(raw, file);
        try {
            T value = AtomicJson.GSON.fromJson(raw, type);
            if (value == null) throw new IOException("Ajustes vacíos; archivo conservado: " + file);
            return value;
        } catch (RuntimeException error) {
            throw new IOException("Ajustes inválidos; archivo conservado: " + file, error);
        }
    }

    public static void write(Path file, Object value) throws IOException {
        if (StorageFiles.exists(file)) {
            JsonObject existing = null;
            try { existing = AtomicJson.read(file, JsonObject.class, null); } catch (IOException | RuntimeException unreadable) { /* a broken file may be replaced by an admin save */ }
            if (existing != null) checkVersion(existing, file);
        }
        var json = AtomicJson.GSON.toJsonTree(value).getAsJsonObject();
        json.addProperty("formatVersion", FORMAT);
        AtomicJson.write(file, json);
    }

    private static void checkVersion(JsonObject raw, Path file) throws IOException {
        try {
            if (raw.has("formatVersion") && raw.get("formatVersion").getAsInt() > FORMAT)
                throw new IOException("Versión de ajustes más nueva que este mod; archivo conservado: " + file);
        } catch (RuntimeException error) {
            throw new IOException("formatVersion inválido; archivo conservado: " + file, error);
        }
    }
}
