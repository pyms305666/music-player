package app.musicplayer.android;

import app.musicplayer.lyrics.LyricsHttp;
import app.musicplayer.lyrics.OnlineLyricsCoordinator;
import app.musicplayer.model.LyricsLookupResult;
import app.musicplayer.model.OnlineLyricsResult;
import app.musicplayer.model.Track;
import app.musicplayer.online.CrawlerSession;
import app.musicplayer.util.LatestRequest;

import java.time.Duration;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** Android 端独立歌词与封面查询：与桌面共享相同的在线渠道与 iTunes 封面兜底，支持多版本候选检索。 */
public final class AndroidLyricsService {
    private static final int CANDIDATES_PER_PROVIDER = 4;

    private final LatestRequest<LyricsLookupResult> requests = new LatestRequest<>();
    private final LatestRequest<List<OnlineLyricsResult>> candidateRequests = new LatestRequest<>();
    private final CrawlerSession session = new CrawlerSession();
    private final OnlineLyricsCoordinator coordinator = new OnlineLyricsCoordinator();
    private final ExecutorService executor =
            Executors.newFixedThreadPool(
                    2,
                    runnable -> {
                        Thread thread = new Thread(runnable, "android-lyrics");
                        thread.setDaemon(true);
                        return thread;
                    });
    private final ExecutorService candidatePool =
            Executors.newFixedThreadPool(
                    4,
                    runnable -> {
                        Thread thread = new Thread(runnable, "android-lyrics-candidates");
                        thread.setDaemon(true);
                        return thread;
                    });
    private final LyricsHttp http =
            (url, referer) -> {
                session.ensurePrimed();
                return session.fetch(url, referer);
            };

    /** 在线四连查并自动补齐缺失封面，返回 null 表示所有渠道都没有歌词。 */
    public LyricsLookupResult searchOnline(Track track, long durationMillis) {
        Duration duration = durationMillis > 0 ? Duration.ofMillis(durationMillis) : null;
        return coordinator.searchBest(track, duration, http).orElse(null);
    }

    /** 在后台查询在线歌词与封面，使用异步结果通知调用者。 */
    public CompletableFuture<LyricsLookupResult> searchOnlineAsync(
            Track track, long durationMillis) {
        return requests.submit(
                executor,
                () -> session.withinTimeout(15_000, () -> searchOnline(track, durationMillis)));
    }

    /** 同步检索专辑封面地址，供缓存缺失或失效封面自愈。 */
    public Optional<String> findArtwork(Track track) {
        return coordinator.findArtwork(track, null, http);
    }

    /** 异步检索专辑封面地址，不打断正在进行的在线查词任务。 */
    public CompletableFuture<String> findArtworkAsync(Track track) {
        return CompletableFuture.supplyAsync(
                () -> session.withinTimeout(6_000, () -> findArtwork(track).orElse(null)),
                candidatePool);
    }

    /** 并行检索多渠道多版本候选歌词，供用户挑选粤语/国语/外语/Live 等不同版本。 */
    public CompletableFuture<List<OnlineLyricsResult>> searchCandidatesAsync(
            Track track, long durationMillis, String customQuery) {
        Duration duration = durationMillis > 0 ? Duration.ofMillis(durationMillis) : null;
        return candidateRequests.submit(
                executor,
                () ->
                        session.withinTimeout(
                                12_000,
                                () ->
                                        coordinator.searchAllCandidates(
                                                track,
                                                duration,
                                                customQuery,
                                                CANDIDATES_PER_PROVIDER,
                                                http,
                                                candidatePool)));
    }

    /** 结束本组件或句柄的使用；具体资源归属见所属类型的说明。 */
    public void close() {
        requests.close();
        candidateRequests.close();
        executor.shutdownNow();
        candidatePool.shutdownNow();
        session.close();
    }
}
