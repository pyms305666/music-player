package app.musicplayer.lyrics;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import app.musicplayer.data.MusicDatabase;
import app.musicplayer.model.Lyrics;
import app.musicplayer.model.LyricsLookupResult;
import app.musicplayer.model.OnlineLyricsResult;
import app.musicplayer.model.Track;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.TimeUnit;

/** 验证桌面 LyricsService 的历史封面自愈、模板清洗以及切换无封面歌词版本时保留原封面行为。 */
class LyricsServiceTest {
    @TempDir Path tempDir;

    @Test
    void healsBrokenTemplateArtworkAndPreservesCoverWhenCandidateHasNone() throws Exception {
        Path audio = tempDir.resolve("陈奕迅 - 十年.mp3");
        Track track = new Track(audio);
        Track noCoverTrack = new Track(tempDir.resolve("陈奕迅 - 明年今日.mp3"));

        OnlineLyricsProvider artworkProvider =
                new OnlineLyricsProvider() {
                    @Override
                    public Optional<OnlineLyricsResult> search(
                            Track t, java.time.Duration duration, LyricsHttp http) {
                        return Optional.empty();
                    }

                    @Override
                    public Optional<String> searchArtwork(
                            Track t, String customQuery, LyricsHttp http) {
                        return Optional.of(
                                "https://y.gtimg.cn/music/photo_new/T002R800x800M000HEALED.jpg");
                    }
                };
        OnlineLyricsCoordinator coordinator =
                new OnlineLyricsCoordinator(List.of(artworkProvider), new ItunesArtworkProvider());

        try (MusicDatabase db = new MusicDatabase(tempDir.resolve("music.db"));
                LyricsService service =
                        new LyricsService(db, tempDir.resolve("lyrics"), coordinator)) {
            db.saveTracks(List.of(track, noCoverTrack));

            // 1. 历史缓存中只有无效的 {size} 模板封面
            db.saveLyrics(
                    track,
                    LrcParser.parse("联网歌词：酷狗音乐", "[00:01.00]如果那两个字没有颤抖"),
                    "http://imge.kugou.com/stdmusic/{size}/20250812/old.jpg");

            LyricsLookupResult loaded = service.findLyrics(track, null).get(5, TimeUnit.SECONDS);
            assertEquals(
                    "https://imge.kugou.com/stdmusic/400/20250812/old.jpg",
                    loaded.artworkUrl());

            // 2. 缓存中仅有歌词无封面时，自动调用封面补全并写回数据库
            db.saveLyrics(
                    noCoverTrack,
                    LrcParser.parse("联网歌词：LRCLIB", "[00:02.00]明年今日"),
                    null);
            LyricsLookupResult healed =
                    service.findLyrics(noCoverTrack, null).get(5, TimeUnit.SECONDS);
            assertEquals(
                    "https://y.gtimg.cn/music/photo_new/T002R800x800M000HEALED.jpg",
                    healed.artworkUrl());
            assertEquals(
                    "https://y.gtimg.cn/music/photo_new/T002R800x800M000HEALED.jpg",
                    db.loadLyricsLookup(noCoverTrack).orElseThrow().artworkUrl());

            // 3. 切换到没有封面的新歌词候选时，保留已有专辑封面
            OnlineLyricsResult cantoneseNoCover =
                    new OnlineLyricsResult(
                            "LRCLIB：明年今日（粤语）",
                            "[00:05.00]若这一束吊灯倾泻下来",
                            null,
                            70,
                            "LRCLIB",
                            "明年今日",
                            "陈奕迅",
                            "The Line-Up",
                            205000L,
                            null);
            LyricsLookupResult applied =
                    service.applySelectedCandidate(noCoverTrack, cantoneseNoCover);
            assertTrue(applied.lyrics().rawText().contains("若这一束吊灯倾泻下来"));
            assertEquals(
                    "https://y.gtimg.cn/music/photo_new/T002R800x800M000HEALED.jpg",
                    db.loadLyricsLookup(noCoverTrack).orElseThrow().artworkUrl());
        }
    }
}
