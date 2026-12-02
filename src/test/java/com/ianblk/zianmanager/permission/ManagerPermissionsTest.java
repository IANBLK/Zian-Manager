package com.ianblk.zianmanager.permission;

import com.ianblk.zianmanager.permission.LuckPermsLookup.Decision;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class ManagerPermissionsTest {
    @Test void explicitTrueWinsOverFallback() { assertTrue(ManagerPermissions.evaluate(false, () -> Decision.TRUE)); }
    @Test void explicitFalseWinsOverFallback() { assertFalse(ManagerPermissions.evaluate(true, () -> Decision.FALSE)); }
    @Test void absentAndUndefinedUseFallback() {
        for (Decision d : new Decision[] {Decision.ABSENT, Decision.UNDEFINED}) {
            assertTrue(ManagerPermissions.evaluate(true, () -> d));
            assertFalse(ManagerPermissions.evaluate(false, () -> d));
        }
    }
    @Test void runtimeFailureDenies() {
        assertFalse(ManagerPermissions.evaluate(true, () -> { throw new IllegalStateException("x"); }));
    }
    @Test void linkageErrorDenies() {
        assertFalse(ManagerPermissions.evaluate(true, () -> { throw new NoClassDefFoundError("x"); }));
    }
    @Test void wildcardTrueIsNotAnExplicitGrant() {
        assertEquals(Decision.UNDEFINED, ManagerPermissions.withoutWildcard(Decision.TRUE, Decision.TRUE));
        assertEquals(Decision.TRUE, ManagerPermissions.withoutWildcard(Decision.TRUE, Decision.UNDEFINED));
        assertEquals(Decision.FALSE, ManagerPermissions.withoutWildcard(Decision.FALSE, Decision.TRUE));
        assertFalse(ManagerPermissions.evaluate(false, () -> ManagerPermissions.withoutWildcard(Decision.TRUE, Decision.TRUE)));
        assertTrue(ManagerPermissions.evaluate(true, () -> ManagerPermissions.withoutWildcard(Decision.TRUE, Decision.TRUE)));
    }
    @Test void probeSitsUnderTheSameParentSoEveryWildcardLevelMatchesIt() {
        assertEquals("zianmanager.dungeon.zian-wildcard-probe", ManagerPermissions.probe("zianmanager.dungeon.bypass"));
        assertEquals("zian-wildcard-probe", ManagerPermissions.probe("admin"));
    }
}
