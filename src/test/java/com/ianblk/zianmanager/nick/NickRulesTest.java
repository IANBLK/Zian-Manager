package com.ianblk.zianmanager.nick;

import static org.junit.jupiter.api.Assertions.*;

import java.util.*;
import org.junit.jupiter.api.Test;

class NickRulesTest {
    static final UUID ME = UUID.randomUUID(), OTHER = UUID.randomUUID();
    static final List<String> WORDS = List.of("fuck", "puta");

    private static String key(String nick, Map<String, UUID> real, Map<String, UUID> nicks) {
        var p = NickRules.check(nick, ME, real::get, nicks::get, WORDS);
        return p == null ? null : p.key();
    }
    private static String key(String nick) { return key(nick, Map.of(), Map.of()); }

    @Test void validNickAccepted() { assertNull(key("Zian_01")); assertNull(key("abc")); assertNull(key("a".repeat(16))); }
    @Test void lengthLimits() {
        assertEquals("zianmanager.nick.err.length", key("ab"));
        assertEquals("zianmanager.nick.err.length", key("a".repeat(17)));
        assertEquals("zianmanager.nick.err.length", key(null));
    }
    @Test void onlyLettersDigitsUnderscore() {
        for (String bad : List.of("ab cd", "ñandú", "a-b-c", "ab!c", "abc§"))
            assertEquals("zianmanager.nick.err.chars", key(bad), bad);
    }
    @Test void duplicateIgnoresCase() {
        assertEquals("zianmanager.nick.err.taken", key("STEVE", Map.of(), Map.of("steve", OTHER)));
        assertEquals("zianmanager.nick.err.same", key("Steve", Map.of(), Map.of("steve", ME)));
    }
    @Test void cannotImpersonateAnotherRealName() {
        assertEquals("zianmanager.nick.err.real_name", key("Notch", Map.of("notch", OTHER), Map.of()));
    }
    @Test void ownRealNameAllowed() { assertNull(key("Notch", Map.of("notch", ME), Map.of())); }
    @Test void filterCatchesLeetAndUnderscore() {
        for (String bad : List.of("fuck", "FUCK", "xfuckx", "fu_ck", "f_u_c_k", "pu7a", "Pu_74"))
            assertEquals("zianmanager.nick.err.filter", key(bad), bad);
        assertNull(key("Fuego"));
    }
    @Test void normalize() { assertEquals("oieastx", NickRules.normalize("0_1E4S7_X")); }
}
