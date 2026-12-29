package app.musicplayer.lyrics;

import app.musicplayer.model.LyricLine;
import app.musicplayer.model.Lyrics;

import java.time.Duration;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** LRC 歌词解析器。处理时间标签、偏移、同一行多个时间点及无时间文本，输出共享歌词模型。 */
public final class LrcParser {
    // 匹配常见 LRC 时间标签：[mm:ss]、[mm:ss.xx]、[mm:ss.xxx]。
    // 一行歌词可能带多个时间标签，例如副歌复用：[01:10.00][02:40.00]歌词。
    private static final Pattern TIME_TAG =
            Pattern.compile("\\[(\\d{1,2}):(\\d{2})(?:\\.(\\d{1,3}))?\\]");
    // offset 对整首歌生效，可能出现在时间标签之后。只接受有符号或无符号的毫秒整数。
    private static final Pattern OFFSET_TAG =
            Pattern.compile("(?im)^\\uFEFF?\\h*\\[offset\\h*:\\h*([+-]?\\d{1,9})\\h*\\]");
    private static final int PREVIEW_MAX_CHARS = 90;
    private static final long TRANSLATION_TOLERANCE_MS = 150L;
    private static final List<String> CREDIT_PREFIXES =
            List.of(
                    "作词",
                    "作曲",
                    "编曲",
                    "制作",
                    "词：",
                    "曲：",
                    "词:",
                    "曲:",
                    "演唱",
                    "混音",
                    "母带",
                    "lyrics",
                    "composed",
                    "arranged",
                    "produced",
                    "written by");

    /** 初始化本类型的状态和依赖；生命周期与资源归属见类型说明。 */
    private LrcParser() {}

    /** 解析输入文本或链接，生成本组件使用的结构化结果。 */
    public static Lyrics parse(String source, String rawLyrics) {
        if (rawLyrics == null || rawLyrics.isBlank()) {
            return Lyrics.empty("暂无歌词");
        }

        // timedLines 用于可随播放进度高亮的歌词；plainLines 用于纯文本歌词。
        // 解析后如果存在任何时间轴歌词，就优先按时间轴模式显示。
        List<LyricLine> timedLines = new ArrayList<>();
        List<LyricLine> plainLines = new ArrayList<>();

        for (String line : rawLyrics.replace("\r\n", "\n").replace('\r', '\n').split("\n")) {
            parseLine(line, timedLines, plainLines);
        }

        if (!timedLines.isEmpty()) {
            timedLines.sort(Comparator.comparing(LyricLine::time));
            // 正偏移提前、负偏移推迟。先排序再把越过起点的行压到 0，保留它们原来的先后次序。
            // 只修正内存中的时间轴，缓存仍存原始 LRC，重载时不会累计偏移。
            Matcher offset = OFFSET_TAG.matcher(rawLyrics);
            if (offset.find()) {
                long advance = Long.parseLong(offset.group(1));
                timedLines.replaceAll(
                        line -> {
                            long ms = Math.max(0, line.time().toMillis() - advance);
                            return new LyricLine(Duration.ofMillis(ms), line.text());
                        });
            }
            return new Lyrics(source, timedLines, true, rawLyrics);
        }

        if (!plainLines.isEmpty()) {
            return new Lyrics(source, plainLines, false, rawLyrics);
        }

        return Lyrics.empty("暂无歌词");
    }

    /** 解析一行歌词中的时间标签及文本。 */
    private static void parseLine(
            String line, List<LyricLine> timedLines, List<LyricLine> plainLines) {
        Matcher matcher = TIME_TAG.matcher(line);
        List<Duration> timestamps = new ArrayList<>();
        int lastTagEnd = 0;

        // 收集一行里的所有时间标签，并记录最后一个标签结束位置；
        // 标签后面的内容就是实际歌词文本。
        while (matcher.find()) {
            timestamps.add(toDuration(matcher.group(1), matcher.group(2), matcher.group(3)));
            lastTagEnd = matcher.end();
        }

        String text = line.substring(Math.min(lastTagEnd, line.length())).trim();
        if (!timestamps.isEmpty()) {
            String lyricText = text.isBlank() ? " " : text;
            for (Duration timestamp : timestamps) {
                timedLines.add(new LyricLine(timestamp, lyricText));
            }
            return;
        }

        String plain = line.trim();
        String lowerPlain = plain.toLowerCase(Locale.ROOT);
        // 没有时间标签时，把普通文本作为纯文本歌词；
        // 常见的 LRC 元信息标签不显示给用户。
        if (!plain.isBlank()
                && !lowerPlain.startsWith("[ti:")
                && !lowerPlain.startsWith("[ar:")
                && !lowerPlain.startsWith("[al:")
                && !lowerPlain.startsWith("[by:")
                && !lowerPlain.startsWith("[offset:")) {
            plainLines.add(new LyricLine(null, plain));
        }
    }

    /** 将歌词时间标签换算为时长，供时间轴使用。 */
    private static Duration toDuration(String minutes, String seconds, String fraction) {
        int minuteValue = Integer.parseInt(minutes);
        int secondValue = Integer.parseInt(seconds);
        int millis = 0;

        if (fraction != null) {
            String padded = (fraction + "000").substring(0, 3);
            millis = Integer.parseInt(padded);
        }

        return Duration.ofMillis((minuteValue * 60L + secondValue) * 1000L + millis);
    }

    /** 提取前两行实质歌词用于候选列表预览，自动跳过常见词曲作者信息行。 */
    public static String previewText(String rawLyrics) {
        if (rawLyrics == null || rawLyrics.isBlank()) {
            return "";
        }
        Lyrics parsed = parse("", rawLyrics);
        List<String> lines = new ArrayList<>();
        List<String> fallback = new ArrayList<>();
        for (int i = 0; i < parsed.lines().size(); i++) {
            String text = parsed.lines().get(i).text();
            if (text == null) {
                continue;
            }
            String trimmed = text.trim();
            if (trimmed.isEmpty()) {
                continue;
            }
            if (fallback.size() < 2) {
                fallback.add(trimmed);
            }
            if (isCreditOrHeaderLine(trimmed, i)) {
                continue;
            }
            lines.add(trimmed);
            if (lines.size() >= 2) {
                break;
            }
        }
        List<String> chosen = lines.isEmpty() ? fallback : lines;
        if (chosen.isEmpty()) {
            return "";
        }
        String joined = String.join(" / ", chosen);
        if (joined.length() <= PREVIEW_MAX_CHARS) {
            return joined;
        }
        return joined.substring(0, PREVIEW_MAX_CHARS - 1) + "…";
    }

    /** 将原文与译文时间轴歌词按时间戳容差合并为双语 LRC；未匹配到足够译文行时返回 null。 */
    public static String mergeTranslation(String originalLrc, String translationLrc) {
        if (originalLrc == null
                || originalLrc.isBlank()
                || translationLrc == null
                || translationLrc.isBlank()) {
            return null;
        }
        Lyrics original = parse("", originalLrc);
        Lyrics translation = parse("", translationLrc);
        if (!original.timed() || !translation.timed()) return null;

        // 空时间点、译文占位符不参与最近行竞争，否则会抢走真正的歌词。
        var lines = original.lines().stream().filter(line -> !line.text().isBlank()).toList();
        var transLines =
                translation.lines().stream()
                        .filter(line -> !line.text().isBlank() && !line.text().startsWith("//"))
                        .toList();
        StringBuilder merged = new StringBuilder();
        int matchedCount = 0;
        int j = 0;
        for (int i = 0; i < lines.size(); i++) {
            LyricLine line = lines.get(i);
            long ms = line.time().toMillis();
            merged.append(formatTag(ms)).append(line.text());

            // 两条时间轴均已排序。译文游标只向前移动，每行最多用一次，等距时保留先出现的行。
            while (j < transLines.size()) {
                long translatedMs = transLines.get(j).time().toMillis();
                long distance = Math.abs(translatedMs - ms);
                if (translatedMs > ms + TRANSLATION_TOLERANCE_MS) break;
                if (translatedMs < ms - TRANSLATION_TOLERANCE_MS
                        || (j + 1 < transLines.size()
                                && Math.abs(transLines.get(j + 1).time().toMillis() - ms)
                                        < distance)) {
                    j++;
                    continue;
                }
                // 若下一句原文离它更近，暂不消费这句译文，留给下一轮。
                if (i + 1 < lines.size()
                        && Math.abs(lines.get(i + 1).time().toMillis() - translatedMs) < distance)
                    break;
                String text = transLines.get(j++).text();
                if (!text.equals(line.text())) {
                    merged.append(" / ").append(text);
                    matchedCount++;
                }
                break;
            }
            merged.append('\n');
        }
        return matchedCount >= 2 ? merged.toString() : null;
    }

    private static boolean isCreditOrHeaderLine(String trimmed, int index) {
        String lower = trimmed.toLowerCase(Locale.ROOT);
        for (String prefix : CREDIT_PREFIXES) {
            if (lower.startsWith(prefix)) {
                return true;
            }
        }
        return index == 0 && trimmed.contains(" - ") && trimmed.length() <= 48;
    }

    private static String formatTag(long millis) {
        long totalSeconds = millis / 1000L;
        long minutes = totalSeconds / 60L;
        long seconds = totalSeconds % 60L;
        // 偏移校正可能落在任意毫秒，合并后再解析不能因截断到百分秒而改变跳转位置。
        return String.format(Locale.ROOT, "[%02d:%02d.%03d]", minutes, seconds, millis % 1000L);
    }
}
