package app.musicplayer.android;

import android.media.AudioFormat;
import android.media.MediaExtractor;
import android.media.MediaFormat;
import android.net.Uri;

import androidx.appcompat.app.AppCompatActivity;

import app.musicplayer.android.data.TrackEntry;
import app.musicplayer.android.ui.AudioFormatBadge;

import java.io.IOException;
import java.util.Locale;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Executor;

/** 只在用户查看详情时读取音轨，列表滚动和切曲不做额外的媒体文件探测。 */
final class TrackDetails {
    private TrackDetails() {}

    static void show(AppCompatActivity activity, TrackEntry entry, Uri uri, Executor library) {
        String format = AudioFormatBadge.of(entry).label();
        String summary = entry.track().artist() + "\n"
                + (format.isEmpty() ? "" : "文件格式　" + format + "\n");
        String location = "\n\n文件位置\n" + entry.location();
        var dialog = new GlassDialogBuilder(activity)
                .setTitle(entry.track().title())
                .setMessage(summary + "正在读取音轨…" + location)
                .setPositiveButton("关闭", null)
                .show();
        CompletableFuture.supplyAsync(() -> {
            MediaExtractor media = new MediaExtractor();
            // 同一个文件描述符同时提供音轨和文件长度，兼容 file://、媒体库与用户选择的文档。
            try (var file = activity.getContentResolver().openAssetFileDescriptor(uri, "r")) {
                if (file == null) return "无法打开文件";
                media.setDataSource(file);
                long bytes = file.getLength();
                for (int i = 0; i < media.getTrackCount(); i++) {
                    MediaFormat audio = media.getTrackFormat(i);
                    String mime = audio.getString(MediaFormat.KEY_MIME);
                    if (mime == null || !mime.startsWith("audio/")) continue;
                    // 只有解复用器实际报告的数值才显示，尤其不能仅凭 M4A 容器猜测 AAC 或 ALAC。
                    StringBuilder text = new StringBuilder("音轨类型　").append(mime);
                    long micros = audio.containsKey(MediaFormat.KEY_DURATION)
                            ? audio.getLong(MediaFormat.KEY_DURATION) : 0;
                    if (micros > 0) {
                        long seconds = micros / 1_000_000;
                        text.append(String.format(Locale.ROOT, "\n时长　%d:%02d", seconds / 60, seconds % 60));
                    }
                    if (audio.containsKey(MediaFormat.KEY_SAMPLE_RATE))
                        text.append("\n采样率　").append(audio.getInteger(MediaFormat.KEY_SAMPLE_RATE)).append(" Hz");
                    if (audio.containsKey(MediaFormat.KEY_CHANNEL_COUNT))
                        text.append("\n声道数　").append(audio.getInteger(MediaFormat.KEY_CHANNEL_COUNT));
                    if (audio.containsKey(MediaFormat.KEY_BIT_RATE))
                        text.append("\n码率　").append(audio.getInteger(MediaFormat.KEY_BIT_RATE) / 1000).append(" kbps");
                    else if (bytes > 0 && micros > 0)
                        text.append("\n码率　约 ").append(Math.round(bytes * 8000.0 / micros)).append(" kbps");
                    // 只有原始 PCM 的采样编码能直接说明位深，不把压缩音频解码后的位数当成原文件位深。
                    int bits = audio.containsKey("bits-per-sample") ? audio.getInteger("bits-per-sample") : 0;
                    if (bits == 0 && "audio/raw".equals(mime) && audio.containsKey(MediaFormat.KEY_PCM_ENCODING)) {
                        bits = switch (audio.getInteger(MediaFormat.KEY_PCM_ENCODING)) {
                            case AudioFormat.ENCODING_PCM_8BIT -> 8;
                            case AudioFormat.ENCODING_PCM_16BIT -> 16;
                            case AudioFormat.ENCODING_PCM_24BIT_PACKED -> 24;
                            case AudioFormat.ENCODING_PCM_32BIT, AudioFormat.ENCODING_PCM_FLOAT -> 32;
                            default -> 0;
                        };
                    }
                    text.append("\n位深　").append(bits > 0 ? bits + " bit" : "未知");
                    if (bytes >= 0) text.append(String.format(Locale.ROOT, "\n文件大小　%,d 字节", bytes));
                    return text.toString();
                }
                return "未找到音轨";
            } catch (IOException | RuntimeException unavailable) {
                return "无法读取音轨信息";
            } finally {
                media.release();
            }
        }, library).thenAcceptAsync(text -> {
            if (dialog.isShowing() && !activity.isDestroyed()) dialog.setMessage(summary + text + location);
        }, activity::runOnUiThread);
    }
}
