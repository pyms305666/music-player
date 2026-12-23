package app.musicplayer.util;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

/** DynamicThemeColors 的单元测试，覆盖色板提取、强调色派生、插值与对比墨水计算。 */
class DynamicThemeColorsTest {

    @Test
    void invalidOrGrayImageFallsBackToDefaultPalette() {
        int[] fallback = DynamicThemeColors.extractPalette(null, 0, 0);
        assertEquals(5, fallback.length);
        for (int color : fallback) {
            assertEquals(DynamicThemeColors.DEFAULT_AMBIENT_RGB, color);
        }

        int[] gray = new int[16 * 16];
        for (int i = 0; i < gray.length; i++) {
            gray[i] = 0xFF808080;
        }
        int[] fromGray = DynamicThemeColors.extractPalette(gray, 16, 16);
        for (int color : fromGray) {
            assertEquals(DynamicThemeColors.DEFAULT_AMBIENT_RGB, color);
        }
    }

    @Test
    void extractsFiveQuadrantColorsAndDerivesBrightAccents() {
        int[] pixels = new int[16 * 16];
        for (int y = 0; y < 16; y++) {
            for (int x = 0; x < 16; x++) {
                int color;
                if (x < 8 && y < 8) color = 0xFFFF2244;
                else if (x >= 8 && y < 8) color = 0xFF22CC66;
                else if (x < 8) color = 0xFF3366FF;
                else color = 0xFFFFAA00;
                pixels[y * 16 + x] = color;
            }
        }
        int[] palette = DynamicThemeColors.extractPalette(pixels, 16, 16);
        assertEquals(5, palette.length);
        assertNotEquals(palette[1], palette[2]);
        assertNotEquals(palette[3], palette[4]);

        int accent = DynamicThemeColors.deriveAccent(palette[1]);
        int glow = DynamicThemeColors.deriveAccentGlow(palette[1]);
        assertNotEquals(accent, glow);
        assertEquals(
                DynamicThemeColors.DEFAULT_AMBIENT_RGB,
                DynamicThemeColors.deriveAccent(DynamicThemeColors.DEFAULT_AMBIENT_RGB));
        assertEquals(
                DynamicThemeColors.DEFAULT_ACCENT_GLOW_RGB,
                DynamicThemeColors.deriveAccentGlow(DynamicThemeColors.DEFAULT_AMBIENT_RGB));
    }

    @Test
    void interpolatesPalettesAndSelectsReadableInk() {
        int[] a = DynamicThemeColors.defaultPalette();
        int[] b = new int[] {0xFFFF5500, 0xFFFF8800, 0xFFFF2244, 0xFFAA33FF, 0xFF22EEAA};
        int[] start = DynamicThemeColors.interpolatePalette(a, b, 0f);
        int[] end = DynamicThemeColors.interpolatePalette(a, b, 1f);
        int[] mid = DynamicThemeColors.interpolatePalette(a, b, 0.5f);

        assertEquals(a[0], start[0]);
        assertEquals(b[0], end[0]);
        assertNotEquals(a[0], mid[0]);
        assertNotEquals(b[0], mid[0]);

        assertEquals(DynamicThemeColors.DARK_INK_RGB, DynamicThemeColors.contrastInk(0xFF4FA5FF));
        assertEquals(0xFFFFFFFF, DynamicThemeColors.contrastInk(0xFF101826));
        assertEquals(0x804FA5FF, DynamicThemeColors.withAlpha(0xFF4FA5FF, 0.502f) & 0x80FFFFFF);
        assertTrue((DynamicThemeColors.withAlpha(0xFF4FA5FF, 0f) >>> 24) == 0);
    }

    @Test
    void glassTintPreservesVividHueAndFallsBackForGrayscale() {
        int vivid = DynamicThemeColors.glassTint(0xFFE05A47, 0.20f, 0.50f);
        int gray = DynamicThemeColors.glassTint(0xFF808080, 0.20f, 0.50f);
        int fallback = DynamicThemeColors.glassTint(DynamicThemeColors.DEFAULT_AMBIENT_RGB, 0.20f, 0.50f);

        assertEquals(128, (vivid >>> 24) & 0xFF);
        assertEquals(fallback, gray);
        assertNotEquals(vivid, fallback);
    }
}
