package com.ianblk.zianmanager.skin;

import static org.junit.jupiter.api.Assertions.*;

import java.util.UUID;
import org.junit.jupiter.api.Test;

class RequestLimiterTest {
    @Test void blocksOverTheLimitPerPlayerAndRecoversAfterTheWindow() {
        var l = new RequestLimiter();
        var a = UUID.randomUUID();
        var b = UUID.randomUUID();
        for (int i = 0; i < RequestLimiter.MAX; i++) assertTrue(l.allow(a, 100), "" + i);
        assertFalse(l.allow(a, 200));
        assertTrue(l.allow(b, 200));
        assertFalse(l.allow(a, RequestLimiter.WINDOW_MS + 99));
        assertTrue(l.allow(a, RequestLimiter.WINDOW_MS + 100));
        l.forget(a);
        assertTrue(l.allow(a, 0));
    }
}
