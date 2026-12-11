package com.ianblk.zianmanager.nick;

import static org.junit.jupiter.api.Assertions.*;

import com.google.gson.JsonParser;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.regex.Pattern;
import org.junit.jupiter.api.Test;

/** El texto español de reserva que lleva el código debe ser idéntico al de es_es.json (y la clave existir en los tres idiomas). */
class NickLangTest {
    @Test void fallbacksMatchLanguageFiles() throws Exception {
        var langs = new java.util.HashMap<String, com.google.gson.JsonObject>();
        for (var n : new String[] {"es_es", "es_mx", "en_us"})
            langs.put(n, JsonParser.parseString(Files.readString(Path.of("src/main/resources/assets/zianmanager/lang/" + n + ".json"), StandardCharsets.UTF_8)).getAsJsonObject());
        var pattern = Pattern.compile("\"(zianmanager\\.nick\\.[a-z_.]+)\",\"((?:[^\"\\\\]|\\\\.)*)\"");
        int found = 0;
        for (var dir : new Path[] {Path.of("src/main/java/com/ianblk/zianmanager/nick"), Path.of("src/main/java/com/ianblk/zianmanager")}) {
            try (var files = Files.list(dir)) {
                for (var f : files.filter(x -> x.toString().endsWith(".java")).toList()) {
                    var m = pattern.matcher(Files.readString(f, StandardCharsets.UTF_8));
                    while (m.find()) {
                        found++;
                        for (var l : langs.values()) assertTrue(l.has(m.group(1)), "falta " + m.group(1));
                        assertEquals(langs.get("es_es").get(m.group(1)).getAsString(), m.group(2).replace("\\\"", "\""), m.group(1));
                    }
                }
            }
        }
        assertTrue(found > 25, "pocas claves encontradas: " + found);
    }
}
