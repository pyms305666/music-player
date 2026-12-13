package app.musicplayer.lyrics;

import app.musicplayer.model.OnlineLyricsResult;
import app.musicplayer.model.Track;

import java.time.Duration;
import java.util.List;
import java.util.Optional;

/** 一个在线歌词来源；HTTP 通过 LyricsHttp 注入，桌面与 Android 共享实现。 */
public interface OnlineLyricsProvider {
    /** 按查询文字搜索歌曲，返回本来源的最佳匹配结果。 */
    Optional<OnlineLyricsResult> search(Track track, Duration duration, LyricsHttp http);

    /** 搜索当前来源的多条候选歌词（支持自定义关键词和跨语种搜索）。 */
    default List<OnlineLyricsResult> searchCandidates(
            Track track, Duration duration, String customQuery, int limit, LyricsHttp http) {
        if (limit <= 0) {
            return List.of();
        }
        return search(track, duration, http).map(List::of).orElseGet(List::of);
    }

    /** 仅检索当前来源的专辑封面地址，用于无封面歌词补全。 */
    default Optional<String> searchArtwork(Track track, String customQuery, LyricsHttp http) {
        return Optional.empty();
    }
}
