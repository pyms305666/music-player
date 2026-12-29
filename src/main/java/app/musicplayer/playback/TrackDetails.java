package app.musicplayer.playback;

import app.musicplayer.lyrics.LyricsMatching;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.Locale;
import javax.sound.sampled.AudioSystem;
import javax.sound.sampled.UnsupportedAudioFileException;

/** 供桌面歌曲详情使用。在后台读取原文件的音频参数，不启动播放器或解码整首歌。 */
public final class TrackDetails {
    private static final String UNKNOWN = "未知";

    private TrackDetails() {}

    /** 按界面显示顺序返回详情。seconds 来自播放器，尚未取得时可传 0。 */
    public static LinkedHashMap<String, String> read(Path path, double seconds) {
        var inspector = new AudioFileInspector();
        byte[] header = inspector.readHeader(path);
        var quality = inspector.qualityFromHeader(header);
        String format = quality == null ? UNKNOWN : quality.label();
        String bitrate = UNKNOWN;
        int rate = 0, depth = 0, channels = 0;
        long size = -1;
        try {
            size = Files.size(path);
            switch (inspector.detectHeader(header)) {
                case MP3 -> {
                    // MPEG-2 和 2.5 的采样率分别为 MPEG-1 表中值的 1/2 和 1/4。
                    int version = (header[1] >> 3) & 3;
                    int[] rates = {44_100, 48_000, 32_000, 0};
                    int base = rates[(header[2] >> 2) & 3];
                    rate = switch (version) {
                        case 3 -> base;
                        case 2 -> base / 2;
                        case 0 -> base / 4;
                        default -> 0;
                    };
                    channels = (header[3] & 0xc0) == 0xc0 ? 1 : 2;
                    // VBR 的首帧和整首平均值可能不同，不能将首帧码率当作固定码率。
                    if (format.endsWith("K"))
                        bitrate = format.substring(0, format.length() - 1) + " kbps（首帧）";
                    format = "MP3";
                }
                case MP4 -> format = "MP4 容器";
                case RAW_AAC -> format = "AAC";
                case UNKNOWN -> {
                    if ("FLAC".equals(format) && header.length >= 42 && (header[4] & 127) == 0) {
                        // FLAC 首块 STREAMINFO 的连续 64 位依次存放采样率、声道数减一、
                        // 位深减一和总采样数。总采样数为 0 表示文件未提供时长。
                        long info = ByteBuffer.wrap(header).getLong(18);
                        rate = (int) (info >>> 44);
                        channels = (int) ((info >>> 41) & 7) + 1;
                        depth = (int) ((info >>> 36) & 31) + 1;
                        long samples = info & 0xfffffffffL;
                        if (rate > 0 && samples > 0) seconds = samples / (double) rate;
                    } else if ("WAV".equals(format) || inspector.hasExtension(path, "aiff", "aif")) {
                        // 交给 JDK 遍历 WAV/AIFF 的可变长度数据块，避免假设固定的 44 字节文件头。
                        var file = AudioSystem.getAudioFileFormat(path.toFile());
                        var audio = file.getFormat();
                        format = file.getType().getExtension().toUpperCase(Locale.ROOT);
                        rate = Math.round(audio.getSampleRate());
                        depth = audio.getSampleSizeInBits();
                        channels = audio.getChannels();
                        if (file.getFrameLength() > 0 && audio.getFrameRate() > 0)
                            seconds = file.getFrameLength() / (double) audio.getFrameRate();
                        if (audio.getFrameSize() > 0 && audio.getFrameRate() > 0) {
                            long kbps = Math.round(audio.getFrameSize() * audio.getFrameRate() / 125);
                            bitrate = kbps + " kbps";
                        }
                    }
                }
            }
        } catch (IOException | UnsupportedAudioFileException ignored) {
            // 文件已移走或 JDK 不能解析该编码时，仍显示已知路径、大小和播放器时长。
        }

        // 以文件总大小计算的均值包含封面、标签等开销，明确标为估算值。
        boolean timed = seconds > 0 && Double.isFinite(seconds);
        if (UNKNOWN.equals(bitrate) && timed && size > 0 && !UNKNOWN.equals(format)) {
            long kbps = Math.round(size / seconds / 125);
            if (kbps > 0) bitrate = "约 " + kbps + " kbps";
        }
        var details = new LinkedHashMap<String, String>();
        details.put("格式", format);
        details.put("码率", bitrate);
        details.put("采样率", rate > 0 ? rate + " Hz" : UNKNOWN);
        details.put("位深", depth > 0 ? depth + " bit" : UNKNOWN);
        details.put("声道", channels > 0 ? channels + " 声道" : UNKNOWN);
        details.put("时长", timed ? LyricsMatching.formatDuration(Math.round(seconds * 1000)) : UNKNOWN);
        details.put("文件大小", size < 0 ? UNKNOWN : String.format(Locale.ROOT, "%,d 字节", size));
        details.put("路径", path.toAbsolutePath().normalize().toString());
        return details;
    }
}
