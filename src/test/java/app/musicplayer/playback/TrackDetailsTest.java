package app.musicplayer.playback;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.ByteArrayInputStream;
import java.nio.ByteBuffer;
import java.nio.file.Files;
import java.nio.file.Path;
import javax.sound.sampled.AudioFileFormat;
import javax.sound.sampled.AudioInputStream;
import javax.sound.sampled.AudioSystem;

/** 仅使用本地夹具，验证详情以音频头为准，并如实区分已知参数和未知值。 */
class TrackDetailsTest {
    @TempDir Path folder;

    @Test
    void readsPcmMetadataWithoutStartingPlayback() throws Exception {
        Path file = folder.resolve("实际为波形音频.mp3");
        var audio = new javax.sound.sampled.AudioFormat(48_000, 16, 2, true, false);
        try (var stream = new AudioInputStream(new ByteArrayInputStream(new byte[192_000]), audio, 48_000)) {
            AudioSystem.write(stream, AudioFileFormat.Type.WAVE, file.toFile());
        }
        var details = TrackDetails.read(file, 0);
        assertEquals("WAV", details.get("格式"));
        assertEquals("48000 Hz", details.get("采样率"));
        assertEquals("16 bit", details.get("位深"));
        assertEquals("2 声道", details.get("声道"));
        assertEquals("1536 kbps", details.get("码率"));
        assertEquals("00:01", details.get("时长"));
        assertEquals(file.toString(), details.get("路径"));
    }

    @Test
    void readsMp3AfterLargeArtworkAndKeepsMissingValuesUnknown() throws Exception {
        // ID3 大小采用每字节 7 位，8 << 7 指代 1024 字节，超过普通文件头的探测长度。
        byte[] bytes = new byte[10 + 1024 + 4];
        ByteBuffer.wrap(bytes).put(new byte[] {'I', 'D', '3', 4, 0, 0, 0, 0, 8, 0})
                .position(1034).putInt(0xfffbe000);
        Path file = Files.write(folder.resolve("错后缀.m4a"), bytes);
        var details = TrackDetails.read(file, 72);
        assertEquals("MP3", details.get("格式"));
        assertEquals("320 kbps（首帧）", details.get("码率"));
        assertEquals("44100 Hz", details.get("采样率"));
        assertEquals("未知", details.get("位深"));
        assertEquals("01:12", details.get("时长"));
        var missing = TrackDetails.read(folder.resolve("已删除.flac"), 0);
        assertEquals("未知", missing.get("格式"));
        assertEquals("未知", missing.get("文件大小"));
    }

    @Test
    void readsFlacStreamInfo() throws Exception {
        // 96 kHz、双声道、24 位，共 192000 个采样点。
        var header = ByteBuffer.allocate(42);
        header.putInt(0x664c6143).putInt(0x80000022);
        header.putLong(18, (96_000L << 44) | (1L << 41) | (23L << 36) | 192_000);
        var details = TrackDetails.read(Files.write(folder.resolve("测试.flac"), header.array()), 0);
        assertEquals("FLAC", details.get("格式"));
        assertEquals("96000 Hz", details.get("采样率"));
        assertEquals("24 bit", details.get("位深"));
        assertEquals("2 声道", details.get("声道"));
        assertEquals("00:02", details.get("时长"));
    }
}
