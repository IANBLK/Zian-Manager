package com.ianblk.zianmanager.skin;

import static org.junit.jupiter.api.Assertions.*;

import com.ianblk.zianmanager.nick.NickException;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import org.junit.jupiter.api.Test;

class SkinValidatorTest {
    static byte[] png(int w, int h) throws Exception {
        var image = new BufferedImage(w, h, BufferedImage.TYPE_INT_ARGB);
        for (int x = 0; x < w; x++) for (int y = 0; y < h; y++) image.setRGB(x, y, 0xFF000000 | (x * 4 << 16) | (y * 3 << 8));
        var out = new ByteArrayOutputStream();
        javax.imageio.ImageIO.write(image, "png", out);
        return out.toByteArray();
    }
    static String key(byte[] data) { return assertThrows(NickException.class, () -> SkinValidator.validate(data)).problem().key().replace("zianmanager.skin.err.", ""); }

    @Test void acceptsBothSizes() throws Exception {
        assertEquals(new SkinValidator.Info(64, 64), SkinValidator.validate(png(64, 64)));
        var legacy = SkinValidator.validate(png(64, 32));
        assertTrue(legacy.legacy());
    }

    @Test void rejectsWrongSizesWithTheSizeInTheMessage() throws Exception {
        for (int[] size : new int[][] {{32, 32}, {128, 128}, {64, 48}, {64, 128}, {16, 16}}) {
            var e = assertThrows(NickException.class, () -> SkinValidator.validate(png(size[0], size[1])));
            assertEquals("zianmanager.skin.err.bad_size", e.problem().key());
            assertTrue(e.getMessage().contains(size[0] + "x" + size[1]));
        }
    }

    @Test void rejectsOversizedBeforeAnythingElse() {
        assertEquals("too_big", key(new byte[SkinValidator.MAX_BYTES + 1]));
    }

    @Test void acceptsExactlyTheLimitOnlyIfItIsAValidPng() throws Exception {
        var data = new byte[SkinValidator.MAX_BYTES];
        System.arraycopy(png(64, 64), 0, data, 0, 40);
        assertNotEquals("too_big", key(data));
    }

    @Test void rejectsNonPngAndEmpty() {
        assertEquals("empty", key(new byte[0]));
        assertEquals("not_png", key("GIF89a".repeat(20).getBytes()));
        assertEquals("not_png", key(new byte[] {(byte) 0xFF, (byte) 0xD8, (byte) 0xFF, (byte) 0xE0, 0, 0x10, 'J', 'F', 'I', 'F', 0, 1, 1, 0, 0, 1, 0, 1, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0}));
        assertEquals("not_png", key(new byte[10]));
    }

    @Test void rejectsBrokenHeaderAndCorruptImageData() throws Exception {
        var data = png(64, 64);
        var noIhdr = data.clone();
        noIhdr[12] = 'X';
        assertEquals("bad_header", key(noIhdr));
        var damaged = data.clone();
        for (int i = 60; i < damaged.length - 20; i++) damaged[i] = (byte) (damaged[i] ^ 0x5A);
        assertEquals("unreadable", key(damaged));
        assertEquals("unreadable", key(java.util.Arrays.copyOf(data, data.length / 2)));
    }

    @Test void hashIsStableSha256Hex() {
        assertEquals("e3b0c44298fc1c149afbf4c8996fb92427ae41e4649b934ca495991b7852b855", SkinValidator.sha256(new byte[0]));
    }

    @Test void decodedImageMatchesTheHeader() throws Exception {
        var data = png(64, 64);
        assertEquals(64, javax.imageio.ImageIO.read(new ByteArrayInputStream(data)).getWidth());
    }

    @Test void failsClosedWhenTheImageCannotBeDecoded() throws Exception {
        var data = png(64, 64);
        var missing = assertThrows(NickException.class, () -> SkinValidator.validate(data, d -> { throw new NoClassDefFoundError("java/awt/image/BufferedImage"); }));
        assertEquals("zianmanager.skin.err.no_decoder", missing.problem().key());
        var broken = assertThrows(NickException.class, () -> SkinValidator.validate(data, d -> null));
        assertEquals("zianmanager.skin.err.unreadable", broken.problem().key());
    }
}
