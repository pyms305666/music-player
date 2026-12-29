package app.musicplayer.lyrics;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

/** LrcParser 的回归测试。使用可控夹具验证正常流程、边界输入及资源或失败处理。被测职责：LRC 歌词解析器。处理时间标签、偏移、同一行多个时间点及无时间文本，输出共享歌词模型。 */
class LrcParserTest {
    /** 验证带时间的歌词解析与排序。 */
    @Test
    void parsesAndSortsTimedLyrics() {
        var lyrics = LrcParser.parse("test", "[00:02.50]第二行\n[00:01.5][00:03.005]第一行");

        assertTrue(lyrics.timed());
        assertEquals(3, lyrics.lines().size());
        assertEquals(1_500, lyrics.lines().get(0).time().toMillis());
        assertEquals("第一行", lyrics.lines().get(0).text());
        assertEquals(2_500, lyrics.lines().get(1).time().toMillis());
        assertEquals(3_005, lyrics.lines().get(2).time().toMillis());
    }

    /** 验证纯文本歌词解析不把元数据标签作为歌词行。 */
    @Test
    void ignoresMetadataWhenParsingPlainLyrics() {
        var lyrics = LrcParser.parse("test", "[TI:标题]\n[ar:歌手]\n第一行\n第二行");

        assertFalse(lyrics.timed());
        assertEquals(2, lyrics.lines().size());
        assertEquals("第一行", lyrics.lines().get(0).text());
    }

    /** 偏移对整首生效，包括偏移标签之前的多时间点行。缓存往返只校正一次。 */
    @Test
    void offsetsAdvanceOrDelayEveryTimestampWithoutChangingRawText() {
        String raw = "[00:00.10][00:10.00]A\r\n[OFFSET: +500]";
        var early = LrcParser.parse("test", raw);
        assertEquals(0, early.lines().get(0).time().toMillis());
        assertEquals(9_500, early.lines().get(1).time().toMillis());
        assertEquals(raw, early.rawText());
        assertEquals(early, LrcParser.parse("test", early.rawText()));
        var late = LrcParser.parse("test", "[offset:-500]\n[00:10.00]A");
        assertEquals(10_500, late.lines().get(0).time().toMillis());
        var timeline = new LyricTimeline(late.lines());
        assertEquals(-1, timeline.seek(10_499));
        assertEquals(0, timeline.advance(10_500));
    }

    /** 一句译文落在两句原文的容差范围时只归给较近的一句，不能单独凑够双语候选门槛。 */
    @Test
    void oneTranslationCannotCountTwiceAndGoesToCloserOriginal() {
        String original = "[00:01.00]A\n[00:01.20]B\n[00:02.00]C";
        String translation = "[00:01.11]X";
        assertNull(LrcParser.mergeTranslation(original, translation));
        String merged = LrcParser.mergeTranslation(original, translation + "\n[00:02.15]Y");
        assertNotNull(merged);
        var lines = LrcParser.parse("test", merged).lines();
        assertEquals("A", lines.get(0).text());
        assertEquals("B / X", lines.get(1).text());
        assertEquals("C / Y", lines.get(2).text());
    }

    /** 先校正各自的时间轴，再从可用译文中取最近的一句，合并后仍保留毫秒精度。 */
    @Test
    void bilingualLyricsUseAdjustedTimesAndSkipPlaceholders() {
        String merged =
                LrcParser.mergeTranslation(
                        "[offset:497]\n[00:01.50]A\n[00:02.50]B",
                        "[offset:-100]\n[00:00.80]旧\n[00:00.90]优先\n[00:00.903]//\n[00:01.90]尾");
        assertNotNull(merged);
        var lines = LrcParser.parse("test", merged).lines();
        assertEquals(1_003, lines.get(0).time().toMillis());
        assertEquals("A / 优先", lines.get(0).text());
        assertEquals("B / 尾", lines.get(1).text());
    }
}
