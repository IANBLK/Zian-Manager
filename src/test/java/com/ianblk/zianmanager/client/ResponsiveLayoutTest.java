package com.ianblk.zianmanager.client;

import static org.junit.jupiter.api.Assertions.*;

import org.junit.jupiter.api.Test;

/** Las pantallas de misiones usan un lienzo lógico de 600x360 y un panel de hasta 430x294: tiene que caber con cualquier escala de GUI. */
class ResponsiveLayoutTest {
    /** Tamaños en píxeles lógicos de ventana (1920x1080 y 1280x720 con escala 1 a 4, y una ventana pequeña). */
    private static final int[][] WINDOWS = {{1920, 1080}, {960, 540}, {640, 360}, {480, 270}, {854, 480}, {427, 240}, {320, 180}};

    @Test void questCanvasAlwaysFitsInsideTheWindow() {
        for (var win : WINDOWS) {
            var layout = ResponsiveLayout.fit(win[0], win[1], 600, 360);
            assertTrue(layout.width() * layout.scale() <= win[0] + 1, "ancho " + win[0]);
            assertTrue(layout.height() * layout.scale() <= win[1] + 1, "alto " + win[1]);
            assertTrue(layout.width() >= 600 && layout.height() >= 360);
            /* el panel de las pantallas de misiones: w=min(430,ancho-24), h=min(294,alto-16) */
            int w = Math.min(430, layout.width() - 24), h = Math.min(294, layout.height() - 16);
            assertEquals(430, w);
            assertEquals(294, h);
            /* la última fila de controles (top+264 + 20) cabe en el panel */
            assertTrue(264 + 20 <= h, "controles dentro del panel");
        }
    }

    @Test void mouseCoordinatesRoundTrip() {
        var layout = ResponsiveLayout.fit(640, 360, 600, 360);
        assertEquals(1.0, layout.scale(), 1e-9);
        var small = ResponsiveLayout.fit(300, 180, 600, 360);
        assertEquals(0.5, small.scale(), 1e-9);
        assertEquals(300.0, small.mouseX(150 + small.x()), 1e-6);
    }
}
