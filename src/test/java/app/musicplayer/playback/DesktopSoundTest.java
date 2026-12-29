package app.musicplayer.playback;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

/** 纯时间轴验证，无需启动 JavaFX 音频设备。音量系数在 0 到 1 之间。 */
class DesktopSoundTest {
    @Test
    void leavesVolumeUntouchedWhenFadingIsDisabled() {
        assertEquals(1, DesktopSound.envelope(0, 30, 0));
        assertEquals(1, DesktopSound.envelope(30, 30, 0));
    }

    @Test
    void rampsAtBothEndsAndPreservesTheMiddle() {
        assertEquals(0, DesktopSound.envelope(0, 30, 3));
        assertEquals(0.5, DesktopSound.envelope(1.5, 30, 3));
        assertEquals(1, DesktopSound.envelope(12, 30, 3));
        assertEquals(0.5, DesktopSound.envelope(28.5, 30, 3));
        assertEquals(0, DesktopSound.envelope(30, 30, 3));
    }

    @Test
    void reservesAMiddleSectionEvenForVeryShortClips() {
        // 六秒片段设置五秒淡化时，两个淡化区各为两秒，中间仍能达到目标音量。
        assertEquals(0.5, DesktopSound.envelope(1, 6, 5));
        assertEquals(1, DesktopSound.envelope(3, 6, 5));
        assertEquals(0.5, DesktopSound.envelope(5, 6, 5));
    }

    @Test
    void fadesInBeforeTheMediaDurationIsKnown() {
        assertEquals(0.5, DesktopSound.envelope(1, Double.NaN, 2));
        assertEquals(1, DesktopSound.envelope(10, Double.NaN, 2));
    }
}
