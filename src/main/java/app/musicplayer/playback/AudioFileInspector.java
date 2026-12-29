package app.musicplayer.playback;

import java.io.BufferedInputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Locale;

/** 根据文件头而不是扩展名判断常见音频格式。 */
public final class AudioFileInspector {
    private static final int HEADER_SIZE = 512;

    /** MPEG1 Layer III 帧头码率表（kbps），索引由帧头第 3 字节高 4 位给出。 */
    private static final int[] MP3_BITRATES_MPEG1 = {
        0, 32, 40, 48, 56, 64, 80, 96, 112, 128, 160, 192, 224, 256, 320
    };

    /** MPEG2 / MPEG2.5 Layer III 帧头码率表（kbps）。 */
    private static final int[] MP3_BITRATES_MPEG2 = {
        0, 8, 16, 24, 32, 40, 48, 56, 64, 80, 96, 112, 128, 144, 160
    };

    /** 播放条音质徽章信息：展示文案与是否无损。 */
    public record QualityInfo(String label, boolean lossless) {}

    /** 按实际文件头识别音频编码，避免仅凭后缀选择播放格式。 */
    public AudioFormat detect(Path path) {
        if (path == null || !Files.isRegularFile(path)) {
            return AudioFormat.UNKNOWN;
        }
        return detectHeader(readHeader(path));
    }

    /** 详情面板可以复用同一份文件头，同时判断容器和音频参数。 */
    AudioFormat detectHeader(byte[] header) {
        if (header.length < 4) {
            return AudioFormat.UNKNOWN;
        }
        if (containsAscii(header, "ftyp", 0, 64)) {
            return AudioFormat.MP4;
        }
        if (isMp3FrameHeader(header)) {
            return AudioFormat.MP3;
        }
        if (isAdtsHeader(header)) {
            return AudioFormat.RAW_AAC;
        }
        return AudioFormat.UNKNOWN;
    }

    /**
     * 按文件头识别适合播放条展示的高精度音质徽章（如 FLAC、320K）。
     * 识别不出时返回 null，由调用方按扩展名兜底展示。
     */
    public QualityInfo qualityLabel(Path path) {
        if (path == null || !Files.isRegularFile(path)) {
            return null;
        }
        return qualityFromHeader(readHeader(path));
    }

    /** 播放条和歌曲详情共用同一套格式、MP3 码率识别规则。 */
    QualityInfo qualityFromHeader(byte[] header) {
        if (header.length < 4) {
            return null;
        }
        if (containsAscii(header, "fLaC", 0, 4)) {
            return new QualityInfo("FLAC", true);
        }
        if (containsAscii(header, "RIFF", 0, 4) && containsAscii(header, "WAVE", 8, 12)) {
            return new QualityInfo("WAV", true);
        }
        if (containsAscii(header, "MAC ", 0, 4)) {
            return new QualityInfo("APE", true);
        }
        if (containsAscii(header, "ftyp", 0, 64)) {
            return new QualityInfo("AAC", false);
        }
        if (isAdtsHeader(header)) {
            return new QualityInfo("AAC", false);
        }
        String mp3 = mp3BitrateLabel(header);
        return mp3 == null ? null : new QualityInfo(mp3, false);
    }

    /** 只读取音频开头。ID3 封面常远超 512 字节，按标签长度跳过，避免把封面数据识别为音频帧。 */
    byte[] readHeader(Path path) {
        try (var input = new BufferedInputStream(Files.newInputStream(path))) {
            input.mark(10);
            byte[] tag = input.readNBytes(10);
            if (tag.length == 10 && tag[0] == 'I' && tag[1] == 'D' && tag[2] == '3') {
                // ID3v2 的大小字段每个字节只使用低 7 位，不包含已读取的 10 字节标签头。
                int size = (tag[6] & 127) << 21 | (tag[7] & 127) << 14
                        | (tag[8] & 127) << 7 | (tag[9] & 127);
                input.skipNBytes(size);
            } else {
                input.reset();
            }
            return input.readNBytes(HEADER_SIZE);
        } catch (IOException ignored) {
            return new byte[0];
        }
    }

    /** 解析 MP3 帧头码率并返回如 "320K" 的标签；非 Layer III 或解析不出时返回 "MP3" 或 null。 */
    private String mp3BitrateLabel(byte[] header) {
        if (!isMp3FrameHeader(header) || header.length < 4) {
            return null;
        }
        int second = header[1] & 0xff;
        // Layer III 的 layer 位组合是 01；其他 Layer 不做码率解析，仅展示 MP3。
        if (((second >> 1) & 0x03) != 0x01) {
            return "MP3";
        }
        int versionBits = (second >> 3) & 0x03;
        int bitrateIndex = (header[2] >> 4) & 0x0f;
        int[] table = versionBits == 0x03 ? MP3_BITRATES_MPEG1 : MP3_BITRATES_MPEG2;
        int kbps = bitrateIndex < table.length ? table[bitrateIndex] : 0;
        return kbps > 0 ? kbps + "K" : "MP3";
    }

    /** 检查文件是否具有指定扩展名，不区分大小写。 */
    public boolean hasExtension(Path path, String... extensions) {
        if (path == null || path.getFileName() == null) {
            return false;
        }
        String fileName = path.getFileName().toString().toLowerCase(Locale.ROOT);
        for (String extension : extensions) {
            if (fileName.endsWith("." + extension.toLowerCase(Locale.ROOT))) {
                return true;
            }
        }
        return false;
    }

    /** 识别媒体异常是否可能由不支持的音频格式引起。 */
    public boolean isUnsupportedMediaError(Throwable error) {
        if (error == null) {
            return false;
        }
        String message =
                error.getMessage() == null ? "" : error.getMessage().toLowerCase(Locale.ROOT);
        return message.contains("corrupted")
                || message.contains("unsupported")
                || message.contains("error_media_corrupted");
    }

    /** 检查字节前缀是否符合对应音频帧头规则。 */
    private boolean isMp3FrameHeader(byte[] header) {
        int first = header[0] & 0xff;
        int second = header[1] & 0xff;
        return first == 0xff && (second & 0xe0) == 0xe0 && (second & 0x06) != 0;
    }

    /** 检查字节前缀是否符合对应音频帧头规则。 */
    private boolean isAdtsHeader(byte[] header) {
        int first = header[0] & 0xff;
        int second = header[1] & 0xff;
        return first == 0xff && (second & 0xf6) == 0xf0;
    }

    /** 检查文件头是否包含指定 ASCII 格式标记。 */
    private boolean containsAscii(byte[] header, String token, int start, int endExclusive) {
        int end = Math.min(header.length - token.length() + 1, endExclusive);
        for (int index = Math.max(0, start); index < end; index++) {
            boolean matched = true;
            for (int tokenIndex = 0; tokenIndex < token.length(); tokenIndex++) {
                if (header[index + tokenIndex] != (byte) token.charAt(tokenIndex)) {
                    matched = false;
                    break;
                }
            }
            if (matched) {
                return true;
            }
        }
        return false;
    }
}
