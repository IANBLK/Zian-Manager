package com.ianblk.zianmanager.permission;

import static com.ianblk.zianmanager.permission.LuckPermsLookup.Decision.*;
import static org.junit.jupiter.api.Assertions.*;

import java.util.List;
import org.junit.jupiter.api.Test;

class QuestCommandsPermissionTest {
    @Test void op4IsRequiredAndATrueDoesNotGrantIt() {
        assertFalse(ManagerPermissions.questCommandsDecision(false, TRUE));
        assertFalse(ManagerPermissions.questCommandsDecision(false, ABSENT));
        assertTrue(ManagerPermissions.questCommandsDecision(true, ABSENT));
        assertTrue(ManagerPermissions.questCommandsDecision(true, UNDEFINED));
    }

    @Test void anExplicitFalseRemovesItEvenFromAnOp4() {
        assertFalse(ManagerPermissions.questCommandsDecision(true, FALSE));
    }

    @Test void noNewPublicRootIsAdded() {
        assertEquals(List.of("zianmanager", "tiempos", "zianstorage"), com.ianblk.zianmanager.HybridPublicAccess.ROOTS);
    }
}
