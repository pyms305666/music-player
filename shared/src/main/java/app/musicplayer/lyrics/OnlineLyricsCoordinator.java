package app.musicplayer.lyrics;

import app.musicplayer.model.Lyrics;
import app.musicplayer.model.LyricsLookupResult;
import app.musicplayer.model.OnlineLyricsResult;
import app.musicplayer.model.Track;
import app.musicplayer.util.ArtworkUrlNormalizer;

import java.time.Duration;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.TimeUnit;

/** 双端共享在线歌词与专辑封面协调器：自动查词优先补齐封面，并支持并行汇聚多渠道多语种歌词候选。 */
public final class OnlineLyricsCoordinator {
    private static final long CANDIDATE_WAIT_SECONDS = 12L;

    private final List<OnlineLyricsProvider> providers;
    private final ItunesArtworkProvider itunesArtworkProvider;

    /** 使用默认四家歌词渠道（网易云 → QQ → 酷狗 → LRCLIB）与 iTunes 封面兜底创建协调器。 */
    public OnlineLyricsCoordinator() {
        this(
                List.of(
                        new NeteaseMusicProvider(),
                        new QqMusicProvider(),
                        new KugouMusicProvider(),
                        new LrclibLyricsProvider()),
                new ItunesArtworkProvider());
    }

    /** 允许测试注入可控渠道列表。 */
    public OnlineLyricsCoordinator(
            List<OnlineLyricsProvider> providers, ItunesArtworkProvider itunesArtworkProvider) {
        this.providers = List.copyOf(Objects.requireNonNull(providers));
        this.itunesArtworkProvider =
                Objects.requireNonNullElseGet(itunesArtworkProvider, ItunesArtworkProvider::new);
    }

    /** 按渠道优先级查询最佳歌词；若命中渠道无封面则从其他渠道及全球封面库自动补齐。 */
    public Optional<LyricsLookupResult> searchBest(
            Track track, Duration duration, LyricsHttp http) {
        for (OnlineLyricsProvider provider : providers) {
            if (Thread.currentThread().isInterrupted()) {
                return Optional.empty();
            }
            Optional<OnlineLyricsResult> result = provider.search(track, duration, http);
            if (result.isPresent() && result.get().hasLyrics()) {
                OnlineLyricsResult found = result.get();
                Lyrics lyrics = LrcParser.parse("联网歌词：" + found.source(), found.rawLyrics());
                String artworkUrl = found.normalizedArtworkUrl();
                if (artworkUrl == null) {
                    artworkUrl = findArtwork(track, null, http).orElse(null);
                }
                return Optional.of(new LyricsLookupResult(lyrics, artworkUrl));
            }
        }
        return Optional.empty();
    }

    /** 按顺位查询专辑封面地址（网易云 → QQ → 酷狗 → iTunes 全球）。 */
    public Optional<String> findArtwork(Track track, String customQuery, LyricsHttp http) {
        for (OnlineLyricsProvider provider : providers) {
            if (Thread.currentThread().isInterrupted()) {
                return Optional.empty();
            }
            try {
                Optional<String> url =
                        provider.searchArtwork(track, customQuery, http)
                                .map(ArtworkUrlNormalizer::normalize)
                                .filter(Objects::nonNull);
                if (url.isPresent()) {
                    return url;
                }
            } catch (Exception ignored) {
            }
        }
        if (Thread.currentThread().isInterrupted()) {
            return Optional.empty();
        }
        return itunesArtworkProvider.searchArtwork(track, customQuery, http);
    }

    /** 并行查询所有渠道的歌词候选并去重排序，供用户挑选粤语/国语/外语/Live 等不同版本。 */
    public List<OnlineLyricsResult> searchAllCandidates(
            Track track,
            Duration duration,
            String customQuery,
            int perProviderLimit,
            LyricsHttp http,
            ExecutorService executor) {
        if (perProviderLimit <= 0 || providers.isEmpty()) {
            return List.of();
        }
        List<CompletableFuture<List<OnlineLyricsResult>>> futures = new ArrayList<>();
        for (OnlineLyricsProvider provider : providers) {
            futures.add(
                    CompletableFuture.supplyAsync(
                            () -> {
                                try {
                                    return provider.searchCandidates(
                                            track, duration, customQuery, perProviderLimit, http);
                                } catch (Exception ignored) {
                                    return List.<OnlineLyricsResult>of();
                                }
                            },
                            executor));
        }

        CompletableFuture<Void> all =
                CompletableFuture.allOf(futures.toArray(new CompletableFuture[0]));
        try {
            all.get(CANDIDATE_WAIT_SECONDS, TimeUnit.SECONDS);
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
        } catch (Exception ignored) {
            // 超时时保留已完成渠道的候选，不拖慢界面呈现。
        }

        Map<String, OnlineLyricsResult> deduplicated = new LinkedHashMap<>();
        for (CompletableFuture<List<OnlineLyricsResult>> future : futures) {
            if (!future.isDone() || future.isCompletedExceptionally()) {
                future.cancel(true);
                continue;
            }
            List<OnlineLyricsResult> list = future.getNow(List.of());
            for (OnlineLyricsResult item : list) {
                if (item == null || !item.hasLyrics()) {
                    continue;
                }
                String key = item.providerName() + "\n" + item.rawLyrics().trim();
                deduplicated.merge(
                        key,
                        item,
                        (existing, incoming) ->
                                incoming.score() > existing.score() ? incoming : existing);
            }
        }

        List<OnlineLyricsResult> sorted = new ArrayList<>(deduplicated.values());
        sorted.sort(
                Comparator.comparingInt(OnlineLyricsResult::score)
                        .thenComparing(OnlineLyricsResult::isTimed)
                        .thenComparing(OnlineLyricsResult::hasArtwork)
                        .reversed());
        return sorted;
    }
}
