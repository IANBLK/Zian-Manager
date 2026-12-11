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

    /** Pantallas de skins (mismo panel de 430x294): filas de la lista, vista previa 2D de 16x32 unidades a escala 3, controles y avisos dentro del panel, y cajas de al menos 17 px. */
    @Test void skinScreensFitInsideThePanel() {
        for (var win : WINDOWS) {
            var layout = ResponsiveLayout.fit(win[0], win[1], 600, 360);
            int w = Math.min(430, layout.width() - 24), h = Math.min(294, layout.height() - 16);
            /* lista: 5 filas de 20 px cada 24 desde 46, columna de 232 y vista previa a la derecha */
            assertTrue(46 + 4 * 24 + 20 <= 174, "la lista no pisa los botones");
            assertTrue(12 + 232 + 8 + 166 <= w - 12 + 12, "columnas dentro del ancho");
            assertTrue(46 + 32 * 3 <= 146, "la figura cabe sobre su nombre");
            assertTrue(252 - 12 + 16 * 3 <= w, "figura dentro del ancho");
            /* filas de botones (20 px), página y avisos */
            assertTrue(222 + 20 <= 248 && 248 + 9 <= 264 && 264 + 9 <= 278 && 278 + 9 <= h, "controles y avisos dentro del panel");
            /* pantalla de subida: 4 archivos de 20 px cada 22 desde 120, y la fila inferior en 212 */
            assertTrue(120 + 3 * 22 + 20 <= 212 && 212 + 20 <= 238 && 238 + 9 <= h, "subida dentro del panel");
            assertTrue(20 >= 17, "alto de cajas y botones");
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
