package app.musicplayer.android;

import android.Manifest;
import android.animation.ObjectAnimator;
import android.animation.ValueAnimator;
import android.content.ActivityNotFoundException;
import android.content.ComponentName;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.res.ColorStateList;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.graphics.Shader;
import android.graphics.drawable.BitmapDrawable;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.media.MediaMetadataRetriever;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Environment;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.view.animation.DecelerateInterpolator;
import android.view.animation.LinearInterpolator;
import android.view.inputmethod.EditorInfo;
import android.widget.ArrayAdapter;
import android.widget.Button;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageButton;
import android.widget.ImageView;
import android.widget.ProgressBar;
import android.widget.ScrollView;
import android.widget.SeekBar;
import android.widget.Spinner;
import android.widget.TextView;

import androidx.activity.OnBackPressedCallback;
import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.RequiresApi;
import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.content.ContextCompat;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowCompat;
import androidx.core.view.WindowInsetsCompat;
import androidx.core.widget.ImageViewCompat;
import androidx.media3.common.MediaItem;
import androidx.media3.common.MediaMetadata;
import androidx.media3.common.Player;
import androidx.media3.session.MediaController;
import androidx.media3.session.SessionToken;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import app.musicplayer.android.data.AndroidLibraryImporter;
import app.musicplayer.android.data.AndroidMusicDatabase;
import app.musicplayer.android.data.TrackEntry;
import app.musicplayer.android.ui.AmbientFluidView;
import app.musicplayer.android.ui.AndroidLyricsPresenter;
import app.musicplayer.android.ui.AndroidOnlineTasks;
import app.musicplayer.android.ui.AndroidSpectrumWaveView;
import app.musicplayer.android.ui.AndroidThemeControls;
import app.musicplayer.android.ui.AudioFormatBadge;
import app.musicplayer.android.ui.LocalTrackList;
import app.musicplayer.android.ui.OnlineTrackAdapter;
import app.musicplayer.android.ui.TrackAdapter;
import app.musicplayer.android.ui.VerticalVolumeView;
import app.musicplayer.lyrics.LyricsMatching;
import app.musicplayer.model.Lyrics;
import app.musicplayer.model.OnlineLyricsResult;
import app.musicplayer.model.OnlineTrackInfo;
import app.musicplayer.model.PlayMode;
import app.musicplayer.online.OnlineMusicSearchService;
import app.musicplayer.playlist.PlaylistSort;
import app.musicplayer.playlist.SortDirection;
import app.musicplayer.util.ArtworkUrlNormalizer;
import app.musicplayer.util.AudioSpectrumAnalyzer;
import app.musicplayer.util.DynamicThemeColors;
import app.musicplayer.util.JsonSupport;

import com.bumptech.glide.Glide;
import com.bumptech.glide.load.DataSource;
import com.bumptech.glide.load.engine.GlideException;
import com.bumptech.glide.request.RequestListener;
import com.bumptech.glide.request.target.Target;
import com.google.android.material.bottomnavigation.BottomNavigationView;
import com.google.android.material.button.MaterialButton;
import com.google.android.material.textfield.TextInputLayout;
import com.google.common.util.concurrent.ListenableFuture;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.concurrent.atomic.AtomicLong;

/** Android 主页面与生命周期。绑定资源布局，连接播放服务，处理曲库列表、权限、在线操作及页面切换，委托歌词和下载保存组件。 */
public final class MainActivity extends AppCompatActivity {
    private final Handler progressHandler = new Handler(Looper.getMainLooper());
    private final List<TrackEntry> tracks = new ArrayList<>();

    private AndroidMusicDatabase database;
    private OnlineMusicSearchService onlineService;
    private AndroidLyricsService lyricsService;
    private app.musicplayer.android.data.DownloadedTrackPublisher downloadedTrackPublisher;
    private AndroidLyricsController lyricsController;
    private MediaController player;
    private ListenableFuture<MediaController> controllerFuture;
    private boolean uiVisible;
    private AndroidLyricsPresenter lyricsPresenter;
    private final java.util.concurrent.ExecutorService libraryExecutor =
            java.util.concurrent.Executors.newSingleThreadExecutor();
    private int libraryRequestId;
    private File privateMusicDir;
    private File onlineTempDir;
    private ActivityResultLauncher<String[]> importLauncher;
    private ActivityResultLauncher<Intent> manageStorageLauncher;
    private ActivityResultLauncher<String> legacyStorageLauncher;
    private OnlineTrackInfo pendingStorageDownload;

    private TrackAdapter trackAdapter;
    private LocalTrackList localTrackList;
    private OnlineTrackAdapter onlineAdapter;
    private AndroidOnlineTasks onlineTasks;
    private TrackEntry currentTrack;
    private Lyrics currentLyrics = Lyrics.empty("导入歌曲后开始播放");
    private PlayMode playMode = PlayMode.ORDER;
    private boolean seeking;

    private View playlistPage;
    private View lyricsPage;
    private View onlinePage;
    private TextView statusText;
    private TextView titleText;
    private TextView artistText;
    private TextView currentTrackBadge;
    private View artworkGlow;
    private android.widget.FrameLayout ambientBlobs;
    private AmbientFluidView ambientFluidView;
    private AndroidSpectrumWaveView spectrumWaveView;
    private View playButtonGlow;
    private AndroidThemeControls.DynamicSeekBarStyle seekBarStyle;
    private AndroidThemeControls.DynamicPlayButtonStyle playButtonStyle;
    // 封面切换时，主界面、音量浮层和排序菜单共用当前插值色，保持过渡同步。
    private final List<AndroidThemeControls.DynamicGlassPanelStyle> glassPanels = new ArrayList<>();
    private @Nullable GradientDrawable artworkGlowDrawable;
    private MaterialButton importButton;
    private MaterialButton namedPlaylistsButton;
    private MaterialButton downloadButton;
    private ImageButton previousButton;
    private ImageButton nextButton;
    private ImageButton onlineSearchButton;
    private TextInputLayout localSearchLayout;
    private TextInputLayout onlineSearchLayout;
    /** 封面流光的呼吸动画；透明度与缩放缓慢脉动，营造流光氛围。 */
    private ValueAnimator glowPulse;
    private float glowPulsePhase = 0.5f;
    private double smoothedAudioEnergy;
    private boolean isPlaybackActive;
    private boolean spectrumConsumerAcquired;
    private boolean spectrumLoopPosted;
    private AudioFormatBadge currentBadge;
    private int lyricDelayMillis;
    private MotionMode motionMode;
    private int currentAmbientPrimary = DynamicThemeColors.DEFAULT_AMBIENT_RGB;
    private int currentAccentStart = DynamicThemeColors.DEFAULT_AMBIENT_RGB;
    private int currentAccentEnd = DynamicThemeColors.DEFAULT_ACCENT_GLOW_RGB;
    private final DecelerateInterpolator easeOut = new DecelerateInterpolator();
    private TextView lyricsText;
    private TextView currentTimeText;
    private TextView durationText;
    private TextView volumePercentText;
    private ImageView artworkView;
    private ScrollView lyricsScroll;
    private EditText localSearch;
    private EditText onlineSearch;
    private Spinner sortType;
    private Spinner sortDirection;
    private SeekBar progressBar;
    private VerticalVolumeView verticalVolume;
    private ImageButton playButton;
    private ImageButton modeButton;
    private ImageButton volumeButton;
    private ImageButton muteButton;
    private ImageButton selectLyricsButton;
    private ImageButton refreshButton;
    private ObjectAnimator refreshSpin;
    private int artworkRequestId;
    private int playbackRequestId;
    private Button removeButton;
    private BottomNavigationView bottomNavigation;
    private View volumeDrawer;
    private View volumeScrim;
    private float lastAudibleVolume = 0.7f;
    private boolean volumeDrawerOpen;

    /** 创建页面或服务，初始化控件、持久化和生命周期依赖。 */
    @Override
    protected void onCreate(@Nullable Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        WindowCompat.setDecorFitsSystemWindows(getWindow(), false);
        setContentView(R.layout.activity_main);

        File externalMusicDir = getExternalFilesDir(Environment.DIRECTORY_MUSIC);
        privateMusicDir =
                new File(externalMusicDir == null ? getFilesDir() : externalMusicDir, "downloads");
        onlineTempDir = new File(getCacheDir(), "online-downloads");
        ensureDirectory(privateMusicDir);
        ensureDirectory(onlineTempDir);
        database = new AndroidMusicDatabase(this);
        onlineService = new OnlineMusicSearchService();
        lyricsService = new AndroidLyricsService();
        downloadedTrackPublisher =
                new app.musicplayer.android.data.DownloadedTrackPublisher(this, privateMusicDir);
        lyricsController =
                new AndroidLyricsController(
                        database,
                        lyricsService::searchOnlineAsync,
                        lyricsService::findArtworkAsync,
                        libraryExecutor,
                        this::runOnUiThread,
                        () -> player == null ? 0 : player.getDuration(),
                        new AndroidLyricsController.Callbacks(
                                this::setRefreshLoading,
                                lyrics -> {
                                    currentLyrics = lyrics;
                                    renderLyrics();
                                },
                                this::loadArtwork,
                                this::showStatus));

        motionMode = MotionMode.load(this);
        bindViews();
        lyricsPresenter = new AndroidLyricsPresenter(lyricsText, lyricsScroll);
        lyricsPresenter.setAccentColor(currentAccentStart);
        lyricsPresenter.setOnLineClickListener(
                millis -> {
                    if (player != null && player.getDuration() > 0) {
                        // 点击按同一校准值映射回音频位置。LRC 文件自身的偏移已由解析器处理。
                        long position = Math.max(0L, Math.min(player.getDuration(), millis + lyricDelayMillis));
                        player.seekTo(position);
                        lyricsPresenter.seek(position - lyricDelayMillis);
                    }
                });
        lyricsPresenter.show(currentLyrics);
        configureWindowInsets();
        // 使用扣除了系统栏、顶栏、控制面板与导航后的真实高度，适配三键导航和小屏设备。
        findViewById(R.id.pageContainer).addOnLayoutChangeListener(
                (view, left, top, right, bottom, oldLeft, oldTop, oldRight, oldBottom) -> {
                    if (bottom - top != oldBottom - oldTop || right - left != oldRight - oldLeft) {
                        applyResponsiveArtworkSize(right - left, bottom - top);
                    }
                });
        configureStorageAccess();
        configureLists();
        configureImport();
        configureActions();
        connectPlayer();
        reloadTracks();
        bottomNavigation.setSelectedItemId(R.id.nav_lyrics);
    }

    /** 通过 XML 资源 ID 取得主页面控件。 */
    private void bindViews() {
        playlistPage = findViewById(R.id.playlistPage);
        lyricsPage = findViewById(R.id.lyricsPage);
        onlinePage = findViewById(R.id.onlinePage);
        statusText = findViewById(R.id.statusText);
        titleText = findViewById(R.id.titleText);
        artistText = findViewById(R.id.artistText);
        currentTrackBadge = findViewById(R.id.currentTrackBadge);
        artworkGlow = findViewById(R.id.artworkGlow);
        ambientBlobs = findViewById(R.id.ambientBlobs);
        spectrumWaveView = findViewById(R.id.spectrumWaveView);
        playButtonGlow = findViewById(R.id.playButtonGlow);
        setupAmbientBlobs();
        lyricsText = findViewById(R.id.lyricsText);
        currentTimeText = findViewById(R.id.currentTimeText);
        durationText = findViewById(R.id.durationText);
        volumePercentText = findViewById(R.id.volumePercentText);
        artworkView = findViewById(R.id.artworkView);
        artworkView.setClipToOutline(true);
        lyricsScroll = findViewById(R.id.lyricsScroll);
        localSearch = findViewById(R.id.localSearch);
        localSearchLayout = findViewById(R.id.localSearchLayout);
        onlineSearch = findViewById(R.id.onlineSearch);
        onlineSearchLayout = findViewById(R.id.onlineSearchLayout);
        sortType = findViewById(R.id.sortType);
        sortDirection = findViewById(R.id.sortDirection);
        progressBar = findViewById(R.id.progressBar);
        verticalVolume = findViewById(R.id.verticalVolume);
        playButton = findViewById(R.id.playButton);
        previousButton = findViewById(R.id.previousButton);
        nextButton = findViewById(R.id.nextButton);
        modeButton = findViewById(R.id.modeButton);
        volumeButton = findViewById(R.id.volumeButton);
        muteButton = findViewById(R.id.muteButton);
        selectLyricsButton = findViewById(R.id.selectLyricsButton);
        refreshButton = findViewById(R.id.refreshLyricsButton);
        importButton = findViewById(R.id.importButton);
        namedPlaylistsButton = findViewById(R.id.namedPlaylistsButton);
        downloadButton = findViewById(R.id.downloadButton);
        onlineSearchButton = findViewById(R.id.onlineSearchButton);
        removeButton = findViewById(R.id.removeButton);
        bottomNavigation = findViewById(R.id.bottomNavigation);
        volumeDrawer = findViewById(R.id.volumeDrawer);
        volumeScrim = findViewById(R.id.volumeScrim);

        seekBarStyle = new AndroidThemeControls.DynamicSeekBarStyle(progressBar);
        playButtonStyle = new AndroidThemeControls.DynamicPlayButtonStyle(playButton, playButtonGlow);
        View playerPanel = findViewById(R.id.playerPanel);
        View lyricsIslandCard = findViewById(R.id.lyricsIslandCard);
        View sortPanel = findViewById(R.id.sortPanel);
        glassPanels.add(new AndroidThemeControls.DynamicGlassPanelStyle(playerPanel, 22f, 0.50f, 0.66f));
        glassPanels.add(new AndroidThemeControls.DynamicGlassPanelStyle(bottomNavigation, 20f, 0.54f, 0.70f));
        glassPanels.add(new AndroidThemeControls.DynamicGlassPanelStyle(lyricsIslandCard, 18f, 0.32f, 0.44f));
        glassPanels.add(new AndroidThemeControls.DynamicGlassPanelStyle(volumeDrawer, 18f, 0.87f, 0.95f));
        glassPanels.add(new AndroidThemeControls.DynamicGlassPanelStyle(sortPanel, 16f, 0.52f, 0.72f));
        glassPanels.add(GlassDialogBuilder.styleDropdown(sortType, currentAmbientPrimary));
        glassPanels.add(GlassDialogBuilder.styleDropdown(sortDirection, currentAmbientPrimary));
        if (ambientFluidView != null) {
            ambientFluidView.setOnThemeColorListener(this::applyDynamicThemeColors);
        }
        AndroidThemeControls.installSpringTouch(playButton, 0.92f);
        AndroidThemeControls.installSpringTouch(previousButton, 0.90f);
        AndroidThemeControls.installSpringTouch(nextButton, 0.90f);
        AndroidThemeControls.installSpringTouch(modeButton, 0.90f);
        AndroidThemeControls.installSpringTouch(volumeButton, 0.90f);
        AndroidThemeControls.installSpringTouch(selectLyricsButton, 0.90f);
        AndroidThemeControls.installSpringTouch(refreshButton, 0.90f);
    }

    /** 按系统栏及窗口边距调整页面，避免控件被遮挡，并防止 BottomNavigationView 重复叠加底部留白。 */
    private void configureWindowInsets() {
        View root = findViewById(R.id.rootView);
        View appContent = findViewById(R.id.appContent);
        if (bottomNavigation != null) {
            ViewCompat.setOnApplyWindowInsetsListener(
                    bottomNavigation,
                    (v, insets) -> {
                        v.setPadding(0, 0, 0, 0);
                        return insets;
                    });
        }
        ViewCompat.setOnApplyWindowInsetsListener(
                root,
                (view, windowInsets) -> {
                    Insets bars = windowInsets.getInsets(WindowInsetsCompat.Type.systemBars());
                    appContent.setPadding(0, bars.top, 0, bars.bottom);
                    if (bottomNavigation != null) {
                        bottomNavigation.setPadding(0, 0, 0, 0);
                    }
                    FrameLayout.LayoutParams drawerParams =
                            (FrameLayout.LayoutParams) volumeDrawer.getLayoutParams();
                    drawerParams.bottomMargin = dp(112) + bars.bottom;
                    volumeDrawer.setLayoutParams(drawerParams);
                    return WindowInsetsCompat.CONSUMED;
                });
        ViewCompat.requestApplyInsets(root);
    }

    /** 小屏优先给歌词保留阅读空间，同时为两枚歌词操作键留出横向余量。 */
    private void applyResponsiveArtworkSize(int width, int height) {
        float density = getResources().getDisplayMetrics().density;
        float widthDp = width / density;
        float heightDp = height / density;
        boolean compact = heightDp < 380;
        int preferred = Math.round(Math.min(168f, widthDp * 0.40f));
        int artworkDp = Math.max(52, Math.min(preferred, Math.round(heightDp - 224f)));
        spectrumWaveView.getLayoutParams().height = dp(compact ? 22 : 36);
        spectrumWaveView.requestLayout();
        lyricsText.setLineSpacing(dp(compact ? 4 : 10), 1f);
        int padding = dp(compact ? 12 : 24);
        lyricsText.setPadding(dp(8), padding, dp(8), padding);
        lyricsScroll.setFadingEdgeLength(dp(compact ? 12 : 24));
        View artworkContainer = findViewById(R.id.artworkContainer);
        if (artworkContainer != null && artworkContainer.getLayoutParams() != null) {
            artworkContainer.getLayoutParams().width = dp(artworkDp);
            artworkContainer.getLayoutParams().height = dp(artworkDp);
            artworkContainer.requestLayout();
        }
        artworkView.getLayoutParams().width = dp(artworkDp);
        artworkView.getLayoutParams().height = dp(artworkDp);
        artworkView.requestLayout();
        if (artworkGlow != null && artworkGlow.getLayoutParams() != null) {
            // 外围柔光比封面大 56dp（四周各留 28dp），通过 clipChildren=false 自然外溢，不挤占歌词纵向空间。
            artworkGlow.getLayoutParams().width = dp(artworkDp + 56);
            artworkGlow.getLayoutParams().height = dp(artworkDp + 56);
            artworkGlow.requestLayout();
        }
    }

    /** 创建曲库及在线结果适配器，并连接选择和播放事件。 */
    private void configureLists() {
        RecyclerView playlistView = findViewById(R.id.playlistView);
        playlistView.setLayoutManager(new LinearLayoutManager(this));
        trackAdapter =
                new TrackAdapter(
                        entry -> {
                            updateRemoveButton();
                            playTrack(entry);
                        },
                        this::showTrackActions);
        playlistView.setAdapter(trackAdapter);
        localTrackList =
                new LocalTrackList(
                        this::runOnUiThread,
                        rows -> trackAdapter.submit(rows, this::updateRemoveButton));

        RecyclerView onlineResults = findViewById(R.id.onlineResults);
        onlineResults.setLayoutManager(new LinearLayoutManager(this));
        onlineAdapter =
                new OnlineTrackAdapter(
                        info -> {
                            onlineTasks.selectionChanged();
                            previewOnlineTrack(info);
                        });
        onlineResults.setAdapter(onlineAdapter);
        onlineTasks =
                new AndroidOnlineTasks(
                        onlineService,
                        this::runOnUiThread,
                        new AndroidOnlineTasks.Controls(
                                onlineSearch,
                                findViewById(R.id.onlineSearchButton),
                                findViewById(R.id.downloadButton),
                                onlineAdapter),
                        this::showStatus);

        ArrayAdapter<PlaylistSort> sortAdapter =
                new ArrayAdapter<>(this, R.layout.item_spinner, PlaylistSort.values());
        sortAdapter.setDropDownViewResource(R.layout.item_spinner_dropdown);
        sortType.setAdapter(sortAdapter);
        ArrayAdapter<SortDirection> directionAdapter =
                new ArrayAdapter<>(this, R.layout.item_spinner, SortDirection.values());
        directionAdapter.setDropDownViewResource(R.layout.item_spinner_dropdown);
        sortDirection.setAdapter(directionAdapter);
        sortType.setOnItemSelectedListener(new SimpleItemSelectedListener(this::refreshTrackList));
        sortDirection.setOnItemSelectedListener(
                new SimpleItemSelectedListener(this::refreshTrackList));

        localSearch.addTextChangedListener(
                new SimpleTextWatcher(
                        () -> localTrackList.search(localSearch.getText().toString())));
    }

    private final ActivityResultLauncher<Intent> namedPlaylistLauncher =
            registerForActivityResult(
                    new ActivityResultContracts.StartActivityForResult(), result -> reloadTracks());
    private final java.util.function.Consumer<String> playlistDownloadListener =
            id -> {
                if (!isDestroyed() && uiVisible) reloadTracks();
            };

    /** 连接按钮、输入和导航的用户操作。 */
    private void configureActions() {
        findViewById(R.id.queueButton).setOnClickListener(v -> {
            if (player == null || player.getMediaItemCount() == 0) {
                showStatus("队列为空，点曲库歌曲播放，或长按添加");
                return;
            }
            PlaybackQueueDialog.show(this, player, this::useOrderedQueue);
        });
        findViewById(R.id.moreButton).setOnClickListener(v -> showPlayerOptions());
        findViewById(R.id.namedPlaylistsButton)
                .setOnClickListener(
                        view -> {
                            Intent intent = new Intent(this, PlaylistActivity.class);
                            intent.putExtra(
                                    PlaylistActivity.EXTRA_AMBIENT_PRIMARY, currentAmbientPrimary);
                            namedPlaylistLauncher.launch(intent);
                        });
        bottomNavigation.setOnItemSelectedListener(
                item -> {
                    if (item.getItemId() == R.id.nav_playlist) showPage(playlistPage);
                    else if (item.getItemId() == R.id.nav_online) showPage(onlinePage);
                    else showPage(lyricsPage);
                    return true;
                });
        findViewById(R.id.importButton)
                .setOnClickListener(view -> importLauncher.launch(new String[] {"audio/*"}));
        removeButton.setOnClickListener(view -> confirmSelectedTrackRemoval());
        findViewById(R.id.onlineSearchButton)
                .setOnClickListener(view -> onlineTasks.toggleSearch());
        findViewById(R.id.downloadButton).setOnClickListener(view -> downloadSelectedOnlineTrack());
        playButton.setOnClickListener(view -> togglePlayback());
        findViewById(R.id.previousButton).setOnClickListener(view -> playRelative(-1));
        findViewById(R.id.nextButton).setOnClickListener(view -> playRelative(1));
        modeButton.setOnClickListener(view -> cyclePlayMode());
        volumeButton.setOnClickListener(view -> toggleVolumeDrawer());
        muteButton.setOnClickListener(view -> toggleMute());
        volumeScrim.setOnClickListener(view -> hideVolumeDrawer(true));
        selectLyricsButton.setOnClickListener(view -> openLyricsPicker());
        refreshButton.setOnClickListener(view -> forceRefreshLyrics());
        refreshSpin = ObjectAnimator.ofFloat(refreshButton, View.ROTATION, 0f, 360f);
        refreshSpin.setDuration(900);
        refreshSpin.setRepeatCount(ObjectAnimator.INFINITE);
        refreshSpin.setInterpolator(new LinearInterpolator());
        onlineSearch.setOnEditorActionListener(
                (view, actionId, event) -> {
                    if (actionId != EditorInfo.IME_ACTION_SEARCH) return false;
                    searchOnline();
                    return true;
                });
        getOnBackPressedDispatcher()
                .addCallback(
                        this,
                        new OnBackPressedCallback(true) {
                            /** 处理返回动作，按当前页面状态关闭抽屉或退出页面。 */
                            @Override
                            public void handleOnBackPressed() {
                                if (volumeDrawerOpen) {
                                    hideVolumeDrawer(true);
                                    return;
                                }
                                setEnabled(false);
                                getOnBackPressedDispatcher().onBackPressed();
                            }
                        });
    }

    /** 播放工具放在通用顶栏，窄屏也无需压缩歌词或底部播放控制区。 */
    private void showPlayerOptions() {
        new GlassDialogBuilder(this)
                .setTitle("播放工具")
                .setItems(new String[] {"曲目详情", "歌词校准", "音效", "定时关闭", "播放动效"},
                        (dialog, which) -> {
                            if (which < 2 && currentTrack == null) {
                                showStatus("请先播放歌曲");
                                return;
                            }
                            switch (which) {
                                case 0 -> TrackDetails.show(this, currentTrack, playbackUri(currentTrack), libraryExecutor);
                                case 1 -> showLyricCalibration();
                                case 2 -> PlaybackTools.showEffects(this, player);
                                case 3 -> PlaybackTools.showSleepTimer(this, player);
                                case 4 -> showMotionSettings();
                            }
                        })
                .show();
    }

    /** 只调整展示时钟，不改原文和缓存。每次点按立即试听，退出时已按歌曲保存。 */
    private void showLyricCalibration() {
        if (!currentLyrics.timed()) {
            showStatus("当前没有可校准的同步歌词");
            return;
        }
        TrackEntry target = currentTrack;
        var choices = new String[] {"提前 0.5 秒", "提前 0.1 秒", "延后 0.1 秒", "延后 0.5 秒", "重置本曲"};
        var steps = new int[] {-500, -100, 100, 500, 0};
        var dialog = new GlassDialogBuilder(this)
                .setTitle(calibrationTitle())
                .setItems(choices, null)
                .setPositiveButton("完成", null)
                .show();
        // 直接监听列表，连续微调时保持弹窗打开。
        dialog.getListView().setOnItemClickListener((list, view, index, id) -> {
            if (currentTrack != target) {
                dialog.dismiss();
                showStatus("歌曲已切换，请为当前曲目重新打开校准");
                return;
            }
            lyricDelayMillis = steps[index] == 0 ? 0 : lyricDelayMillis + steps[index];
            var edit = getSharedPreferences("lyric-delays", MODE_PRIVATE).edit();
            if (lyricDelayMillis == 0) edit.remove(target.key());
            else edit.putInt(target.key(), lyricDelayMillis);
            edit.apply();
            lyricsPresenter.seek(player.getCurrentPosition() - lyricDelayMillis);
            dialog.setTitle(calibrationTitle());
        });
    }

    private String calibrationTitle() {
        return String.format(Locale.ROOT, "本曲歌词  %+.1f 秒", lyricDelayMillis / 1000.0);
    }

    /** 允许从曲库长按插播或追加，不替换正在播放的整个队列。 */
    private void showTrackActions(TrackEntry entry) {
        new GlassDialogBuilder(this)
                .setTitle(entry.track().title())
                .setItems(new String[] {"下一首播放（顺序）", "加入队尾", "曲目详情"}, (d, which) -> {
                    if (which == 2) {
                        TrackDetails.show(this, entry, playbackUri(entry), libraryExecutor);
                        return;
                    }
                    if (player == null) {
                        showStatus("播放服务连接中，请稍后重试");
                        return;
                    }
                    if (which == 0) useOrderedQueue();
                    int size = player.getMediaItemCount();
                    int index = size == 0 || which == 1 ? size : player.getCurrentMediaItemIndex() + 1;
                    player.addMediaItem(index, mediaItem(entry, -1));
                    if (player.getPlaybackState() == Player.STATE_IDLE) player.prepare();
                    if (size == 0 && which == 0) player.play();
                    showStatus((which == 1 ? "已加入队尾" : size == 0 ? "正在播放" : "已设为下一首")
                            + " · " + entry.track().title());
                })
                .show();
    }

    private void showMotionSettings() {
        String[] choices = java.util.Arrays.stream(MotionMode.values())
                .map(mode -> mode.label).toArray(String[]::new);
        new GlassDialogBuilder(this)
                .setTitle("播放动效")
                .setSingleChoiceItems(choices, motionMode.ordinal(), (dialog, which) -> {
                    motionMode = MotionMode.values()[which];
                    motionMode.save(this);
                    applyMotionSettings();
                    dialog.dismiss();
                })
                .show();
    }

    /** 页面隐藏或静态模式都释放 PCM 消费者，后台服务无需继续为不可见频谱计算 FFT。 */
    private void applyMotionSettings() {
        boolean fluid = uiVisible && motionMode == MotionMode.FLUID;
        boolean spectrum = uiVisible && motionMode != MotionMode.STATIC;
        ambientFluidView.setActive(fluid);
        if (fluid) startGlowPulse();
        else if (glowPulse != null) {
            glowPulse.cancel();
            glowPulse = null;
            glowPulsePhase = 0.5f;
        }
        if (spectrum != spectrumConsumerAcquired) {
            if (spectrum) AudioSpectrumBus.acquireConsumer();
            else AudioSpectrumBus.releaseConsumer();
            spectrumConsumerAcquired = spectrum;
        }
        spectrumWaveView.setPowerSaving(motionMode == MotionMode.ECO);
        spectrumWaveView.setVisibility(motionMode == MotionMode.STATIC ? View.GONE : View.VISIBLE);
        if (!spectrum) spectrumWaveView.stop();
        updatePlaybackVisualState(player != null && player.isPlaying());
    }

    /** 注册 Android 文档选择结果入口，交给批量导入器处理。 */
    private void configureImport() {
        importLauncher =
                registerForActivityResult(
                        new ActivityResultContracts.OpenMultipleDocuments(), this::importUris);
    }

    /** 注册存储权限或设置页返回结果，恢复等待中的下载。 */
    private void configureStorageAccess() {
        manageStorageLauncher =
                registerForActivityResult(
                        new ActivityResultContracts.StartActivityForResult(),
                        result -> resumePendingStorageDownload());
        legacyStorageLauncher =
                registerForActivityResult(
                        new ActivityResultContracts.RequestPermission(),
                        granted -> resumePendingStorageDownload());
    }

    /** 权限界面返回后继续先前等待的单曲下载。 */
    private void resumePendingStorageDownload() {
        OnlineTrackInfo selected = pendingStorageDownload;
        pendingStorageDownload = null;
        if (selected != null) {
            beginOnlineDownload(selected, canWriteRootMusicDirectory());
        }
    }

    /** 异步连接后台 MediaSession，完成后同步队列和控件。 */
    private void connectPlayer() {
        controllerFuture =
                new MediaController.Builder(
                                this,
                                new SessionToken(
                                        this, new ComponentName(this, PlaybackService.class)))
                        .buildAsync();
        controllerFuture.addListener(
                () -> {
                    if (isDestroyed()) return;
                    try {
                        player = controllerFuture.get();
                        configurePlayer();
                        playMode =
                                player.getShuffleModeEnabled()
                                        ? PlayMode.SHUFFLE
                                        : player.getRepeatMode() == Player.REPEAT_MODE_ONE
                                                ? PlayMode.REPEAT_ONE
                                                : PlayMode.ORDER;
                        updatePlayModeUi();
                        syncCurrentTrack();
                    } catch (Exception error) {
                        showStatus("无法连接播放服务：" + rootMessage(error));
                    }
                },
                ContextCompat.getMainExecutor(this));
    }

    /** 将持久化歌曲记录转换为 Media3 可播放条目。 */
    private MediaItem mediaItem(TrackEntry entry, int libraryIndex) {
        // 仅完整曲库生成的队列跟随曲库排序。插播、移动、移除后，保留服务中的用户编辑。
        Bundle extras = new Bundle();
        extras.putInt("libraryIndex", libraryIndex);
        extras.putInt("librarySize", tracks.size());
        return new MediaItem.Builder()
                .setMediaId(entry.key())
                .setUri(playbackUri(entry))
                .setMediaMetadata(
                        new MediaMetadata.Builder()
                                .setTitle(entry.track().title())
                                .setArtist(entry.track().artist())
                                .setExtras(extras)
                                .build())
                .build();
    }

    private List<MediaItem> libraryQueue() {
        List<MediaItem> queue = new ArrayList<>(tracks.size());
        for (int i = 0; i < tracks.size(); i++) queue.add(mediaItem(tracks.get(i), i));
        return queue;
    }

    /** 从服务的当前媒体条目恢复页面显示的歌曲。 */
    private void syncCurrentTrack() {
        if (!uiVisible || player == null) return;
        if (player.getCurrentMediaItem() == null) {
            if (currentTrack != null) clearCurrentTrack();
            return;
        }
        String key = player.getCurrentMediaItem().mediaId;
        for (TrackEntry entry : tracks) {
            if (entry.key().equals(key)
                    && (currentTrack == null || !entry.key().equals(currentTrack.key()))) {
                playbackRequestId++;
                currentTrack = entry;
                displayTrack(entry);
                break;
            }
        }
        updatePlaybackVisualState(player.isPlaying());
    }

    /** 把曲库或已保存队列与后台播放服务同步。 */
    private void syncPlaybackQueue() {
        if (player == null
                || player.getMediaItemCount() == 0
                || player.getCurrentMediaItem() == null) return;
        for (int i = 0; i < player.getMediaItemCount(); i++) {
            Bundle extras = player.getMediaItemAt(i).mediaMetadata.extras;
            if (extras == null || extras.getInt("libraryIndex", -1) != i
                    || extras.getInt("librarySize", -1) != player.getMediaItemCount()) return;
        }
        boolean equal = player.getMediaItemCount() == tracks.size();
        for (int i = 0; equal && i < tracks.size(); i++)
            equal = player.getMediaItemAt(i).mediaId.equals(tracks.get(i).key());
        if (equal) return;
        int index = -1;
        String playingKey = player.getCurrentMediaItem().mediaId;
        for (int i = 0; i < tracks.size(); i++)
            if (tracks.get(i).key().equals(playingKey)) {
                index = i;
                break;
            }
        if (index >= 0) {
            long position = player.getCurrentPosition();
            boolean prepared = player.getPlaybackState() != Player.STATE_IDLE;
            player.setMediaItems(libraryQueue(), index, position);
            if (prepared) player.prepare();
        }
    }

    /** 连接播放器事件、进度、音量及控制按钮。 */
    private void configurePlayer() {
        verticalVolume.setProgress(Math.round(player.getVolume() * 100));
        updateVolumeUi(Math.round(player.getVolume() * 100));
        player.addListener(
                new Player.Listener() {
                    /** 将播放器的实际播放状态同步到界面。 */
                    @Override
                    public void onIsPlayingChanged(boolean isPlaying) {
                        updatePlaybackVisualState(isPlaying);
                    }

                    /** 切换媒体条目时同步当前歌曲及歌词。 */
                    @Override
                    public void onMediaItemTransition(@Nullable MediaItem item, int reason) {
                        syncCurrentTrack();
                    }

                    /** 处理实际播放器错误并提供可显示的原因。 */
                    @Override
                    public void onPlayerError(androidx.media3.common.PlaybackException error) {
                        showStatus("播放失败：" + error.getErrorCodeName());
                    }

                    /** 将播放器或音量控件的变化同步到对应界面。 */
                    @Override
                    public void onVolumeChanged(float volume) {
                        int percent = Math.round(volume * 100f);
                        if (percent > 0) lastAudibleVolume = volume;
                        verticalVolume.setProgress(percent);
                        updateVolumeUi(percent);
                    }
                });

        updatePlaybackVisualState(player.isPlaying());

        progressBar.setOnSeekBarChangeListener(
                new SeekBar.OnSeekBarChangeListener() {
                    /** 用户拖动进度条时实时预览目标播放时间。 */
                    @Override
                    public void onProgressChanged(
                            SeekBar seekBar, int progress, boolean fromUser) {
                        if (fromUser && player != null && player.getDuration() > 0) {
                            long preview = player.getDuration() * progress / seekBar.getMax();
                            currentTimeText.setText(formatTime(preview));
                        }
                    }

                    /** 标记滑块拖动开始或结束，避免自动刷新覆盖手动位置。 */
                    @Override
                    public void onStartTrackingTouch(SeekBar seekBar) {
                        seeking = true;
                    }

                    /** 标记滑块拖动开始或结束，避免自动刷新覆盖手动位置。 */
                    @Override
                    public void onStopTrackingTouch(SeekBar seekBar) {
                        long duration = player == null ? 0 : player.getDuration();
                        if (duration > 0) {
                            long target = duration * seekBar.getProgress() / seekBar.getMax();
                            player.seekTo(target);
                            lyricsPresenter.seek(target - lyricDelayMillis);
                        }
                        seeking = false;
                    }
                });
        verticalVolume.setOnVolumeChangedListener(
                (progress, fromUser) -> {
                    if (!fromUser) return;
                    float volume = progress / 100f;
                    if (volume > 0f) lastAudibleVolume = volume;
                    player.setVolume(volume);
                    updateVolumeUi(progress);
                });
    }

    /** 切换竖向音量面板的显示状态。 */
    private void toggleVolumeDrawer() {
        if (volumeDrawerOpen) hideVolumeDrawer(true);
        else showVolumeDrawer();
    }

    /** 显示或收起音量面板，并按参数处理动画。 */
    private void showVolumeDrawer() {
        volumeDrawerOpen = true;
        volumeScrim.animate().cancel();
        volumeDrawer.animate().cancel();
        volumeScrim.setAlpha(0f);
        volumeScrim.setVisibility(View.VISIBLE);
        volumeDrawer.setAlpha(0f);
        volumeDrawer.setTranslationY(dp(24));
        volumeDrawer.setVisibility(View.VISIBLE);
        volumeScrim.animate().alpha(1f).setDuration(180).start();
        volumeDrawer.animate().alpha(1f).translationY(0f).setDuration(180).start();
        updateVolumeControlTints();
    }

    /** 显示或收起音量面板，并按参数处理动画。 */
    private void hideVolumeDrawer(boolean animated) {
        if (!volumeDrawerOpen && volumeDrawer.getVisibility() != View.VISIBLE) return;
        volumeDrawerOpen = false;
        updateVolumeControlTints();
        volumeScrim.animate().cancel();
        volumeDrawer.animate().cancel();
        if (!animated) {
            volumeScrim.setVisibility(View.GONE);
            volumeDrawer.setVisibility(View.GONE);
            return;
        }
        volumeScrim
                .animate()
                .alpha(0f)
                .setDuration(150)
                .withEndAction(() -> volumeScrim.setVisibility(View.GONE))
                .start();
        volumeDrawer
                .animate()
                .alpha(0f)
                .translationY(dp(24))
                .setDuration(150)
                .withEndAction(() -> volumeDrawer.setVisibility(View.GONE))
                .start();
    }

    /** 切换静音，保留恢复时需要的原音量。 */
    private void toggleMute() {
        if (player == null) return;
        if (player.getVolume() > 0f) {
            lastAudibleVolume = player.getVolume();
            player.setVolume(0f);
        } else {
            player.setVolume(Math.max(0.05f, lastAudibleVolume));
        }
    }

    /** 把实际音量百分比同步到图标、滑块和文字。 */
    private void updateVolumeUi(int percent) {
        volumePercentText.setText(getString(R.string.volume_percent, percent));
        int icon = percent == 0 ? R.drawable.ic_volume_off : R.drawable.ic_volume;
        volumeButton.setImageResource(icon);
        muteButton.setImageResource(icon);
        muteButton.setContentDescription(getString(percent == 0 ? R.string.unmute : R.string.mute));
        updateVolumeControlTints();
    }

    private void updateVolumeControlTints() {
        int secondary = ContextCompat.getColor(this, R.color.text_secondary);
        if (volumeButton != null) {
            ImageViewCompat.setImageTintList(
                    volumeButton,
                    ColorStateList.valueOf(volumeDrawerOpen ? currentAccentEnd : secondary));
        }
        if (muteButton != null) {
            boolean muted = player != null && player.getVolume() <= 0.001f;
            ImageViewCompat.setImageTintList(
                    muteButton, ColorStateList.valueOf(muted ? currentAccentEnd : secondary));
        }
    }

    private AndroidLibraryImporter importer;
    private int importRequestId;

    /** 把文档选择的 URI 列表交给串行批量导入任务。 */
    private void importUris(List<Uri> uris) {
        if (uris == null || uris.isEmpty()) return;
        if (importer == null)
            importer =
                    new AndroidLibraryImporter(
                            getApplicationContext(),
                            privateMusicDir,
                            database,
                            libraryExecutor,
                            this::runOnUiThread);
        int request = ++importRequestId;
        showStatus("正在导入 " + uris.size() + " 首歌曲");
        importer.submit(
                uris,
                progress -> {
                    if (isDestroyed()) return;
                    if (progress.finished() && progress.success() > 0) reloadTracks();
                    if (request != importRequestId) return;
                    int failed = progress.processed() - progress.success() - progress.duplicates();
                    String message =
                            (progress.finished()
                                            ? "导入完成"
                                            : "导入 " + progress.processed() + "/" + progress.total())
                                    + "：成功 "
                                    + progress.success()
                                    + "，重复 "
                                    + progress.duplicates()
                                    + "，失败 "
                                    + failed;
                    if (!progress.failures().isEmpty())
                        message += "（" + progress.failures().get(0).detail() + "）";
                    showStatus(message);
                    if (progress.finished()) bottomNavigation.setSelectedItemId(R.id.nav_playlist);
                });
    }

    /** 在后台重新读取曲库，完成后刷新列表及可选的后续操作。 */
    private void reloadTracks() {
        reloadTracks(() -> {});
    }

    /** 在后台重新读取曲库，完成后刷新列表及可选的后续操作。 */
    private void reloadTracks(Runnable afterLoad) {
        int request = ++libraryRequestId;
        CompletableFuture.supplyAsync(database::loadTracks, libraryExecutor)
                .whenComplete(
                        (loaded, error) ->
                                runOnUiThread(
                                        () -> {
                                            if (isDestroyed() || request != libraryRequestId)
                                                return;
                                            if (error != null) {
                                                showStatus("读取曲库失败：" + rootMessage(error));
                                                return;
                                            }
                                            tracks.clear();
                                            tracks.addAll(loaded);
                                            syncCurrentTrack();
                                            refreshTrackList();
                                            afterLoad.run();
                                        }));
    }

    /** 按当前搜索和排序规则刷新曲库的显示快照。 */
    private void refreshTrackList() {
        if (trackAdapter == null) return;
        String query = localSearch == null ? "" : localSearch.getText().toString();
        PlaylistSort selectedSort =
                sortType != null && sortType.getSelectedItem() instanceof PlaylistSort value
                        ? value
                        : PlaylistSort.TITLE;
        SortDirection direction =
                sortDirection != null
                                && sortDirection.getSelectedItem() instanceof SortDirection value
                        ? value
                        : SortDirection.ASCENDING;
        List<TrackEntry> ordered = localTrackList.replace(tracks, selectedSort, direction, query);
        tracks.clear();
        tracks.addAll(ordered);
        syncPlaybackQueue();
        updateRemoveButton();
    }

    /** 播放指定歌曲或队列位置，并开始对应的歌词与封面加载。 */
    private void playTrack(TrackEntry entry) {
        if (player == null) {
            showStatus("播放服务连接中，请稍后重试");
            return;
        }
        int index = indexOfTrack(entry);
        if (index < 0) return;
        playbackRequestId++;
        currentTrack = entry;
        player.setMediaItems(libraryQueue(), index, 0);
        player.prepare();
        player.play();
        bottomNavigation.setSelectedItemId(R.id.nav_lyrics);
        displayTrack(entry);
    }

    /** 队列被清空时同时清理歌词、封面与定位状态，曲库和持久化缓存不受影响。 */
    private void clearCurrentTrack() {
        currentTrack = null;
        currentBadge = null;
        lyricDelayMillis = 0;
        trackAdapter.setPlayingTrackKey(null);
        titleText.setText(R.string.no_track);
        artistText.setText(R.string.select_track);
        currentTrackBadge.setVisibility(View.GONE);
        lyricsController.invalidate();
        setRefreshLoading(false);
        currentLyrics = Lyrics.empty("请从曲库或歌单选择歌曲");
        renderLyrics();
        showArtworkPlaceholder();
        AudioSpectrumBus.clear();
        progressBar.setProgress(0);
        updatePlaybackVisualState(false);
        showStatus("播放队列已清空");
    }
    /** 更新当前歌曲名称、歌手及播放标记。 */
    private void displayTrack(TrackEntry entry) {
        AudioSpectrumBus.clear();
        titleText.setText(entry.track().title());
        artistText.setText(entry.track().artist());
        if (trackAdapter != null) {
            trackAdapter.setPlayingTrackKey(entry.key());
        }
        currentBadge = AudioFormatBadge.of(entry);
        currentBadge.bind(currentTrackBadge, currentAccentEnd);
        lyricDelayMillis = getSharedPreferences("lyric-delays", MODE_PRIVATE).getInt(entry.key(), 0);
        loadEmbeddedArtwork(entry);
        loadLyrics(entry);
        showStatus("正在播放：" + entry.track().title());
    }

    /** 把当前歌曲交给 AndroidLyricsController，按缓存、旁车和在线顺序加载。 */
    private void loadLyrics(TrackEntry entry) {
        lyricsController.load(entry);
    }

    /** 走共享歌词渠道（网易云 → QQ → 酷狗 → LRCLIB）在线查词，与下载来源完全解耦。 */

    /** 强制刷新：跳过数据库缓存重新在线查词，成功后覆盖缓存。 */
    private void forceRefreshLyrics() {
        if (currentTrack == null) {
            showStatus("请先播放歌曲再刷新歌词");
            return;
        }
        lyricsController.refresh(currentTrack);
    }

    /** 打开多渠道歌词版本选择弹窗，允许用户切换粤语、国语、外语或现场版歌词。 */
    private void openLyricsPicker() {
        TrackEntry target = currentTrack;
        if (target == null) {
            showStatus("请先播放歌曲再选择歌词");
            return;
        }
        View view = LayoutInflater.from(this).inflate(R.layout.dialog_lyrics_picker, null);
        EditText queryInput = view.findViewById(R.id.lyricsPickerQuery);
        MaterialButton searchBtn = view.findViewById(R.id.lyricsPickerSearchButton);
        int ink = DynamicThemeColors.contrastInk(currentAccentStart);
        updatePrimaryMaterialButton(searchBtn, ColorStateList.valueOf(currentAccentStart), ink, ColorStateList.valueOf(ink));
        ProgressBar progressBar = view.findViewById(R.id.lyricsPickerProgress);
        TextView statusView = view.findViewById(R.id.lyricsPickerStatus);
        RecyclerView recyclerView = view.findViewById(R.id.lyricsPickerList);
        recyclerView.setLayoutManager(new LinearLayoutManager(this));
        queryInput.setText(JsonSupport.queryText(target.track()));

        AlertDialog dialog =
                new GlassDialogBuilder(this)
                        .setTitle(R.string.lyrics_picker_title)
                        .setView(view)
                        .setNegativeButton(R.string.cancel, null)
                        .create();

        LyricsCandidateAdapter adapter =
                new LyricsCandidateAdapter(
                        candidate -> {
                            if (target == currentTrack) lyricsController.applyCandidate(target, candidate);
                            else showStatus("已切换歌曲，请重新选择歌词");
                            dialog.dismiss();
                        });
        recyclerView.setAdapter(adapter);

        AtomicLong generation = new AtomicLong();
        Runnable triggerSearch =
                () -> {
                    long requestId = generation.incrementAndGet();
                    String query = queryInput.getText().toString();
                    progressBar.setVisibility(View.VISIBLE);
                    searchBtn.setEnabled(false);
                    statusView.setText(R.string.lyrics_picker_searching);
                    long dur = player == null ? 0L : Math.max(0L, player.getDuration());
                    lyricsService
                            .searchCandidatesAsync(target.track(), dur, query)
                            .whenComplete(
                                    (results, error) ->
                                            runOnUiThread(
                                                    () -> {
                                                        if (isDestroyed()
                                                                || !dialog.isShowing()
                                                                || generation.get() != requestId) {
                                                            return;
                                                        }
                                                        progressBar.setVisibility(View.GONE);
                                                        searchBtn.setEnabled(true);
                                                        if (error != null || results == null) {
                                                            adapter.submit(List.of());
                                                            statusView.setText(
                                                                    R.string.lyrics_picker_failed);
                                                            return;
                                                        }
                                                        adapter.submit(results);
                                                        if (results.isEmpty()) {
                                                            statusView.setText(
                                                                    R.string.lyrics_picker_empty);
                                                        } else {
                                                            statusView.setText(
                                                                    getString(
                                                                            R.string
                                                                                    .lyrics_picker_count,
                                                                            results.size()));
                                                        }
                                                    }));
                };

        searchBtn.setOnClickListener(v -> triggerSearch.run());
        queryInput.setOnEditorActionListener(
                (v, actionId, event) -> {
                    if (actionId == EditorInfo.IME_ACTION_SEARCH) {
                        triggerSearch.run();
                        return true;
                    }
                    return false;
                });

        dialog.show();
        triggerSearch.run();
    }

    /** 同步歌词刷新按钮、透明度及旋转动画。 */
    private void setRefreshLoading(boolean loading) {
        refreshButton.setEnabled(!loading);
        refreshButton.setAlpha(loading ? 0.6f : 1f);
        if (loading) {
            refreshSpin.start();
        } else {
            refreshSpin.cancel();
            refreshButton.setRotation(0f);
        }
    }

    /** 仅在切歌或手选其他封面之前，允许嵌入封面更新播放页。 */
    private void loadEmbeddedArtwork(TrackEntry entry) {
        showArtworkPlaceholder();
        int request = artworkRequestId;
        CompletableFuture.supplyAsync(
                        () -> {
                            MediaMetadataRetriever retriever = new MediaMetadataRetriever();
                            try {
                                if (entry.storageType() == TrackEntry.StorageType.MEDIA_STORE)
                                    retriever.setDataSource(this, Uri.parse(entry.location()));
                                else retriever.setDataSource(entry.location());
                                return retriever.getEmbeddedPicture();
                            } catch (RuntimeException ignored) {
                                return null;
                            } finally {
                                try {
                                    retriever.release();
                                } catch (IOException ignored) {
                                }
                            }
                        },
                        libraryExecutor)
                .whenComplete(
                        (picture, error) ->
                                runOnUiThread(
                                        () -> {
                                            if (isDestroyed()
                                                    || request != artworkRequestId
                                                    || currentTrack == null
                                                    || !currentTrack.key().equals(entry.key()))
                                                return;
                                            if (picture != null) loadArtwork(picture);
                                        }));
    }

    /** 加载指定封面，空地址或失败时保留现有有效封面，并按封面主色驱动背景流光。 */
    private void loadArtwork(Object source) {
        Object resolvedSource = source;
        if (source instanceof String rawUrl) {
            String normalized = ArtworkUrlNormalizer.normalize(rawUrl);
            if (normalized == null) {
                return;
            }
            resolvedSource = normalized;
        }
        int requestId = ++artworkRequestId;
        Drawable existingDrawable = artworkView.getDrawable();
        boolean preserveExisting = resolvedSource instanceof String && existingDrawable != null;
        artworkView.setPadding(0, 0, 0, 0);
        ImageViewCompat.setImageTintList(artworkView, null);
        var request = Glide.with(this).load(resolvedSource).centerCrop();
        if (preserveExisting) {
            request = request.placeholder(existingDrawable).error(existingDrawable);
        }
        request.listener(
                        new RequestListener<Drawable>() {
                            /** 加载失败时仅在原本无图时恢复默认幽蓝流光，避免覆盖内嵌封面。 */
                            @Override
                            public boolean onLoadFailed(
                                    @Nullable GlideException exception,
                                    Object model,
                                    Target<Drawable> target,
                                    boolean isFirstResource) {
                                if (!preserveExisting && ambientFluidView != null) {
                                    ambientFluidView.setPalette(
                                            DynamicThemeColors.defaultPalette(), true);
                                }
                                return false;
                            }

                            /** 加载成功时播放渐显缩放动效并异步采样五色色板驱动 700ms 全域渐变。 */
                            @Override
                            public boolean onResourceReady(
                                    Drawable resource,
                                    Object model,
                                    Target<Drawable> target,
                                    DataSource dataSource,
                                    boolean isFirstResource) {
                                playArtworkRevealAnimation();
                                Bitmap bitmap =
                                        resource instanceof BitmapDrawable drawable
                                                ? drawable.getBitmap()
                                                : null;
                                if (bitmap == null || bitmap.getWidth() <= 0) {
                                    if (!preserveExisting && ambientFluidView != null) {
                                        ambientFluidView.setPalette(
                                                DynamicThemeColors.defaultPalette(), true);
                                    }
                                    return false;
                                }
                                libraryExecutor.execute(
                                        () -> {
                                            int[] palette = sampleAmbientPalette(bitmap);
                                            runOnUiThread(
                                                    () -> {
                                                        if (!isDestroyed()
                                                                && requestId == artworkRequestId
                                                                && ambientFluidView != null) {
                                                            ambientFluidView.setPalette(
                                                                    palette, motionMode == MotionMode.FLUID);
                                                        }
                                                    });
                                        });
                                return false;
                            }
                        })
                .into(artworkView);
    }

    /** 把封面降采样为 16x16 并提取五色氛围色板，规则与桌面端一致。 */
    private static int[] sampleAmbientPalette(Bitmap bitmap) {
        try {
            Bitmap small = Bitmap.createScaledBitmap(bitmap, 16, 16, true);
            int[] pixels = new int[256];
            small.getPixels(pixels, 0, 16, 0, 0, 16, 16);
            return DynamicThemeColors.extractPalette(pixels, 16, 16);
        } catch (Exception ignored) {
            return DynamicThemeColors.defaultPalette();
        }
    }

    /** 弹窗从当前显示的封面取色，切换歌曲过渡中也沿用屏幕正在显示的色调。 */
    int ambientPrimary() {
        return currentAmbientPrimary;
    }

    /** 创建全页五色流体氛围光效（API 31+ 叠加实时高斯模糊）与初始流光。 */
    private void setupAmbientBlobs() {
        if (ambientBlobs == null) return;
        if (Build.VERSION.SDK_INT >= 31) {
            ambientBlobs.setRenderEffect(
                    android.graphics.RenderEffect.createBlurEffect(
                            56f, 56f, Shader.TileMode.CLAMP));
        }
        ambientFluidView = new AmbientFluidView(this);
        ambientBlobs.removeAllViews();
        ambientBlobs.addView(
                ambientFluidView,
                new FrameLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.MATCH_PARENT));
    }

    /** 将五色流光当前插值色调同步到按钮、进度条、音量条、歌词、导航与列表行。 */
    private void applyDynamicThemeColors(int primaryRgb, int accentStart, int accentEnd) {
        this.currentAmbientPrimary = primaryRgb;
        this.currentAccentStart = accentStart;
        this.currentAccentEnd = accentEnd;

        applyArtworkGlow(primaryRgb);
        for (var panel : glassPanels) {
            panel.updateColors(primaryRgb, accentStart);
        }
        if (seekBarStyle != null) {
            seekBarStyle.updateColors(accentStart, accentEnd);
        }
        if (playButtonStyle != null) {
            playButtonStyle.updateColors(accentStart, accentEnd);
        }
        if (verticalVolume != null) {
            verticalVolume.setAccentColors(accentStart, accentEnd);
        }
        if (spectrumWaveView != null) {
            spectrumWaveView.setAccentColors(accentStart, accentEnd);
        }
        if (lyricsPresenter != null) {
            lyricsPresenter.setAccentColor(accentStart);
        }
        if (trackAdapter != null) {
            trackAdapter.setAccentColors(accentStart, accentEnd);
        }
        if (bottomNavigation != null) {
            int secondary = ContextCompat.getColor(this, R.color.text_secondary);
            ColorStateList navColors =
                    new ColorStateList(
                            new int[][] {
                                new int[] {android.R.attr.state_checked}, new int[0]
                            },
                            new int[] {accentStart, secondary});
            bottomNavigation.setItemIconTintList(navColors);
            bottomNavigation.setItemTextColor(navColors);
            bottomNavigation.setItemRippleColor(
                    ColorStateList.valueOf(DynamicThemeColors.withAlpha(accentStart, 0.22f)));
        }
        ColorStateList accentTint = ColorStateList.valueOf(accentStart);
        int ink = DynamicThemeColors.contrastInk(accentStart);
        ColorStateList inkTint = ColorStateList.valueOf(ink);
        updatePrimaryMaterialButton(importButton, accentTint, ink, inkTint);
        updatePrimaryMaterialButton(namedPlaylistsButton, accentTint, ink, inkTint);
        updatePrimaryMaterialButton(downloadButton, accentTint, ink, inkTint);

        if (onlineSearchButton != null) {
            ImageViewCompat.setImageTintList(
                    onlineSearchButton, ColorStateList.valueOf(accentEnd));
        }
        // 保留 Material 输入框原生浮动提示与聚焦描边，用封面暗色替换固定的藏蓝底。
        int field = DynamicThemeColors.glassTint(primaryRgb, 0.16f, 0.60f);
        ColorStateList stroke = new ColorStateList(
                new int[][] {{android.R.attr.state_focused}, {}}, new int[] {accentStart, 0x38FFFFFF});
        localSearchLayout.setBoxBackgroundColor(field);
        localSearchLayout.setBoxStrokeColorStateList(stroke);
        localSearchLayout.setHintTextColor(accentTint);
        onlineSearchLayout.setBoxBackgroundColor(field);
        onlineSearchLayout.setBoxStrokeColorStateList(stroke);
        onlineSearchLayout.setHintTextColor(accentTint);
        if (currentBadge != null && currentBadge.accented()) {
            currentBadge.bind(currentTrackBadge, accentEnd);
        }
        updatePlayModeTint();
        updateVolumeControlTints();
    }

    private static void updatePrimaryMaterialButton(
            @Nullable MaterialButton button,
            ColorStateList bgTint,
            int inkColor,
            ColorStateList inkTint) {
        if (button == null) {
            return;
        }
        button.setBackgroundTintList(bgTint);
        button.setTextColor(inkColor);
        button.setIconTint(inkTint);
    }

    /** 原地更新封面背后的径向流光颜色，避免在 700ms 颜色过渡期间反复重建 Drawable。 */
    private void applyArtworkGlow(int ambientColor) {
        if (artworkGlow == null) return;
        float[] hsv = new float[3];
        Color.colorToHSV(ambientColor, hsv);
        hsv[2] = Math.max(0.45f, Math.min(0.75f, hsv[2]));
        int glowColor = Color.HSVToColor(hsv);
        if (artworkGlowDrawable == null) {
            artworkGlowDrawable = new GradientDrawable();
            artworkGlowDrawable.setShape(GradientDrawable.OVAL);
            artworkGlowDrawable.setGradientType(GradientDrawable.RADIAL_GRADIENT);
            artworkGlowDrawable.setGradientCenter(0.5f, 0.5f);
            artworkGlow.setBackground(artworkGlowDrawable);
        }
        artworkGlowDrawable.setColors(
                new int[] {
                    (0x88 << 24) | (glowColor & 0x00FFFFFF),
                    (0x33 << 24) | (glowColor & 0x00FFFFFF),
                    0x00000000
                });
        int layoutW =
                artworkGlow.getLayoutParams() != null ? artworkGlow.getLayoutParams().width : 0;
        int radiusPx =
                artworkGlow.getWidth() > 0
                        ? artworkGlow.getWidth() / 2
                        : (layoutW > 0 ? layoutW / 2 : dp(104));
        artworkGlowDrawable.setGradientRadius(radiusPx);
        artworkGlow.invalidate();
    }

    private void applyArtworkGlowVisual() {
        if (artworkGlow == null) {
            return;
        }
        float energy = isPlaybackActive ? (float) smoothedAudioEnergy : 0f;
        float alpha = Math.min(1f, 0.62f + 0.22f * glowPulsePhase + energy * 0.28f);
        float scale = 0.95f + 0.05f * glowPulsePhase + energy * 0.08f;
        artworkGlow.setAlpha(alpha);
        artworkGlow.setScaleX(scale);
        artworkGlow.setScaleY(scale);
    }

    /** 启动封面光晕呼吸动画：与实时音频能量叠加合成，零 Drawable 重建。 */
    private void startGlowPulse() {
        if (glowPulse != null) return;
        glowPulse = ValueAnimator.ofFloat(0f, 1f);
        glowPulse.setDuration(3200L);
        glowPulse.setRepeatCount(ValueAnimator.INFINITE);
        glowPulse.setRepeatMode(ValueAnimator.REVERSE);
        glowPulse.setInterpolator(new android.view.animation.AccelerateDecelerateInterpolator());
        glowPulse.addUpdateListener(
                animation -> {
                    glowPulsePhase = (float) animation.getAnimatedValue();
                    applyArtworkGlowVisual();
                });
        glowPulse.start();
    }

    private void playArtworkRevealAnimation() {
        if (motionMode != MotionMode.FLUID) {
            return;
        }
        float targetScale = isPlaybackActive ? 1.03f : 0.96f;
        artworkView.animate().cancel();
        artworkView.setAlpha(0f);
        artworkView.setScaleX(0.94f);
        artworkView.setScaleY(0.94f);
        artworkView
                .animate()
                .alpha(1f)
                .scaleX(targetScale)
                .scaleY(targetScale)
                .setDuration(260L)
                .setInterpolator(easeOut)
                .start();
    }

    /** 同步播放/暂停视觉状态：播放键图标、封面轻度缩放、流体流速、声波及曲库音浪。 */
    private void updatePlaybackVisualState(boolean playing) {
        isPlaybackActive = playing;
        playButton.setImageResource(playing ? R.drawable.ic_pause : R.drawable.ic_play);
        playButton.setContentDescription(getString(playing ? R.string.pause : R.string.play));
        boolean animate = playing && uiVisible && motionMode != MotionMode.STATIC;
        if (ambientFluidView != null) {
            ambientFluidView.setPlaying(animate);
        }
        if (spectrumWaveView != null) {
            spectrumWaveView.setPlaying(animate);
        }
        if (trackAdapter != null) {
            trackAdapter.setPlaying(animate);
        }
        if (motionMode == MotionMode.FLUID && uiVisible) {
            float targetScale = playing ? 1.03f : 0.96f;
            artworkView
                    .animate()
                    .scaleX(targetScale)
                    .scaleY(targetScale)
                    .setDuration(300L)
                    .setInterpolator(easeOut)
                    .start();
        } else {
            artworkView.animate().cancel();
            artworkView.setAlpha(1f);
            artworkView.setScaleX(1f);
            artworkView.setScaleY(1f);
        }
        if (animate) {
            startSpectrumLoop();
        } else {
            stopSpectrumLoop();
            smoothedAudioEnergy = 0.0;
            if (ambientFluidView != null) {
                ambientFluidView.setAudioEnergy(0f);
            }
            if (playButtonStyle != null) {
                playButtonStyle.setAudioEnergy(0f);
            }
            if (trackAdapter != null) {
                trackAdapter.setAudioEnergy(0f);
            }
            applyArtworkGlowVisual();
        }
    }

    /** 显示默认封面占位，并按 700ms 渐变回到默认幽蓝流光。 */
    private void showArtworkPlaceholder() {
        artworkRequestId++;
        Glide.with(this).clear(artworkView);
        artworkView.setPadding(0, 0, 0, 0);
        ImageViewCompat.setImageTintList(artworkView, null);
        artworkView.setImageResource(R.drawable.vinyl_placeholder);
        if (ambientFluidView != null) {
            ambientFluidView.setPalette(DynamicThemeColors.defaultPalette(), motionMode == MotionMode.FLUID);
        }
    }

    /** 从当前搜索输入启动在线查询，结果由专用协调器更新。 */
    private void searchOnline() {
        onlineTasks.search();
    }

    /** 预览只写独立弹窗，播放页的歌词、封面与时间轴继续属于原来的歌曲。 */
    private void previewOnlineTrack(OnlineTrackInfo info) {
        View view = getLayoutInflater().inflate(R.layout.dialog_online_preview, null);
        ImageView cover = view.findViewById(R.id.previewCover);
        TextView lyrics = view.findViewById(R.id.previewLyrics);
        ((TextView) view.findViewById(R.id.previewName)).setText(info.title());
        ((TextView) view.findViewById(R.id.previewSubtitle)).setText(info.subtitle());
        lyrics.setText("正在获取歌词…");
        Glide.with(this).load(ArtworkUrlNormalizer.normalize(info.artworkUrl()))
                .placeholder(R.drawable.vinyl_placeholder).into(cover);
        var builder = new GlassDialogBuilder(this)
                .setTitle("在线预览")
                .setView(view)
                .setNegativeButton("返回搜索", null);
        if (currentTrack != null) {
            builder.setPositiveButton("返回正在播放",
                    (d, which) -> bottomNavigation.setSelectedItemId(R.id.nav_lyrics));
        }
        AlertDialog dialog = builder.show();
        var request = onlineService.preview(info);
        dialog.setOnDismissListener(d -> request.cancel());
        request.result().whenCompleteAsync((lookup, error) -> {
            if (isDestroyed() || !dialog.isShowing()) return;
            if (error != null || lookup == null) {
                lyrics.setText("在线结果暂无歌词");
                return;
            }
            lyrics.setText(String.join("\n", lookup.lyrics().lines().stream()
                    .map(app.musicplayer.model.LyricLine::text).toList()));
            String url = ArtworkUrlNormalizer.normalize(lookup.artworkUrl());
            if (url != null) Glide.with(this).load(url).error(cover.getDrawable()).into(cover);
        }, this::runOnUiThread);
    }
    /** 检查在线选择和存储权限，再开始下载选中歌曲。 */
    private void downloadSelectedOnlineTrack() {
        if (onlineTasks.cancelSelectedDownload()) return;
        OnlineTrackInfo selected = onlineAdapter.selected();
        if (selected == null) {
            showStatus("请先选择在线歌曲");
            return;
        }
        if (canWriteRootMusicDirectory()) {
            beginOnlineDownload(selected, true);
            return;
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            requestAllFilesAccess(selected);
            return;
        }
        if (Build.VERSION.SDK_INT <= Build.VERSION_CODES.P) {
            pendingStorageDownload = selected;
            legacyStorageLauncher.launch(Manifest.permission.WRITE_EXTERNAL_STORAGE);
            return;
        }
        beginOnlineDownload(selected, false);
    }

    /** 启动单曲下载，后台保存及登记完成后刷新曲库并播放。 */
    private void beginOnlineDownload(OnlineTrackInfo selected, boolean useRootDirectory) {
        int request = ++playbackRequestId;
        onlineTasks.download(
                selected,
                onlineTempDir.toPath().resolve(useRootDirectory ? "public" : "media"),
                path ->
                        CompletableFuture.supplyAsync(
                                () -> {
                                    try {
                                        TrackEntry entry =
                                                downloadedTrackPublisher.publish(
                                                        path.toFile(), selected, useRootDirectory);
                                        database.saveTrack(entry);
                                        return entry;
                                    } catch (IOException error) {
                                        throw new CompletionException(error);
                                    } finally {
                                        try {
                                            Files.deleteIfExists(path);
                                        } catch (IOException ignored) {
                                        }
                                    }
                                },
                                libraryExecutor),
                entry ->
                        reloadTracks(
                                () -> {
                                    if (request == playbackRequestId) {
                                        playTrack(entry);
                                        showStatus("下载完成并开始播放");
                                    } else showStatus("下载完成，已加入曲库");
                                }));
    }

    /** 为保存到指定公共目录申请对应版本的存储权限。 */
    @RequiresApi(Build.VERSION_CODES.R)
    private void requestAllFilesAccess(OnlineTrackInfo selected) {
        pendingStorageDownload = selected;
        new GlassDialogBuilder(this)
                .setTitle(R.string.storage_permission_title)
                .setMessage(R.string.storage_permission_message)
                .setNegativeButton(
                        R.string.storage_permission_fallback,
                        (dialog, which) -> {
                            pendingStorageDownload = null;
                            beginOnlineDownload(selected, false);
                        })
                .setPositiveButton(
                        R.string.storage_permission_action,
                        (dialog, which) -> launchAllFilesSettings())
                .setOnCancelListener(dialog -> pendingStorageDownload = null)
                .show();
    }

    /** 打开 Android 全文件访问设置页，处理不可用的设置入口。 */
    @RequiresApi(Build.VERSION_CODES.R)
    private void launchAllFilesSettings() {
        Intent appSettings =
                new Intent(
                        Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION,
                        Uri.parse("package:" + getPackageName()));
        try {
            manageStorageLauncher.launch(appSettings);
        } catch (ActivityNotFoundException firstError) {
            try {
                manageStorageLauncher.launch(
                        new Intent(Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION));
            } catch (ActivityNotFoundException secondError) {
                resumePendingStorageDownload();
            }
        }
    }

    /** 按 Android 版本及授权判断能否直接写公共 music 目录。 */
    private boolean canWriteRootMusicDirectory() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            return Environment.isExternalStorageManager();
        }
        return Build.VERSION.SDK_INT <= Build.VERSION_CODES.P
                && ContextCompat.checkSelfPermission(
                                this, Manifest.permission.WRITE_EXTERNAL_STORAGE)
                        == PackageManager.PERMISSION_GRANTED;
    }

    /** 按 FILE 或 MediaStore 存储类型取得可交给播放器的位置。 */
    private Uri playbackUri(TrackEntry entry) {
        return entry.storageType() == TrackEntry.StorageType.MEDIA_STORE
                ? Uri.parse(entry.location())
                : Uri.fromFile(Paths.get(entry.location()).toFile());
    }

    /** 按记录的存储类型删除受管理音频位置。 */
    private boolean deleteStoredTrack(TrackEntry entry) {
        try {
            if (entry.storageType() == TrackEntry.StorageType.MEDIA_STORE) {
                return getContentResolver().delete(Uri.parse(entry.location()), null, null) > 0;
            }
            return Files.deleteIfExists(Paths.get(entry.location()));
        } catch (IOException | RuntimeException ignored) {
            return false;
        }
    }

    /** 显示移除确认，确认后交给曲库删除流程。 */
    private void confirmSelectedTrackRemoval() {
        TrackEntry selected = trackAdapter.selected();
        if (selected == null) {
            showStatus("请先在歌单中选择歌曲");
            return;
        }
        new GlassDialogBuilder(this)
                .setTitle(R.string.remove_confirm_title)
                .setMessage(getString(R.string.remove_confirm_message, selected.track().title()))
                .setNegativeButton(R.string.cancel, null)
                .setPositiveButton(
                        R.string.confirm_remove, (dialog, which) -> removeSelectedTrack())
                .show();
    }

    /** 删除选中歌曲记录并刷新选择和播放状态。 */
    private void removeSelectedTrack() {
        TrackEntry selected = trackAdapter.selected();
        if (selected == null) {
            showStatus("请先在歌单中选择歌曲");
            return;
        }
        // 删除本地文件时，独立队列中相同文件的重复行也应一并移除。
        if (player != null) {
            for (int i = player.getMediaItemCount() - 1; i >= 0; i--) {
                if (player.getMediaItemAt(i).mediaId.equals(selected.key())) {
                    PlaybackQueueDialog.remove(player, i);
                }
            }
        }
        getSharedPreferences("lyric-delays", MODE_PRIVATE).edit().remove(selected.key()).apply();
        CompletableFuture.supplyAsync(
                        () -> {
                            database.removeTrack(selected);
                            return deleteStoredTrack(selected);
                        },
                        libraryExecutor)
                .whenComplete(
                        (deleted, error) ->
                                runOnUiThread(
                                        () -> {
                                            if (isDestroyed()) return;
                                            if (error != null) {
                                                showStatus("移除失败：" + rootMessage(error));
                                                return;
                                            }
                                            reloadTracks();
                                            showStatus(
                                                    deleted
                                                            ? "已从歌单和本地文件中删除"
                                                            : "已移除歌单记录，文件可能已在外部删除");
                                        }));
    }

    /** 根据当前选择和可删除状态更新移除按钮。 */
    private void updateRemoveButton() {
        if (removeButton != null && trackAdapter != null) {
            removeButton.setEnabled(trackAdapter.selected() != null);
        }
    }

    /** 在播放与暂停之间切换；尚无播放器时从有效选择开始播放。 */
    private void togglePlayback() {
        if (player == null) return;
        if (currentTrack == null) {
            if (!tracks.isEmpty()) playTrack(tracks.get(0));
            return;
        }
        if (player.isPlaying()) player.pause();
        else player.play();
    }

    /** 按上一首或下一首方向选择队列条目，保留首尾回绕规则。 */
    private void playRelative(int direction) {
        if (player == null || tracks.isEmpty()) return;
        if (player.getMediaItemCount() == 0) {
            playTrack(tracks.get(0));
            return;
        }
        playbackRequestId++;
        if (direction > 0) player.seekToNextMediaItem();
        else player.seekToPreviousMediaItem();
        player.play();
    }

    /** 插播要遵循屏幕上的顺序，随机和单曲循环都会改变实际下一首。 */
    private void useOrderedQueue() {
        if (playMode == PlayMode.ORDER) return;
        playMode = PlayMode.ORDER;
        player.setShuffleModeEnabled(false);
        player.setRepeatMode(Player.REPEAT_MODE_ALL);
        updatePlayModeUi();
        showStatus("已切换为顺序循环");
    }

    /** 用稳定路径查找当前曲库位置，兼容差分刷新保留的旧行对象。 */
    private int indexOfTrack(TrackEntry entry) {
        for (int index = 0; index < tracks.size(); index++) {
            if (tracks.get(index).key().equals(entry.key())) return index;
        }
        return -1;
    }

    /** 按现有顺序切换播放模式并同步到服务。 */
    private void cyclePlayMode() {
        if (player == null) return;
        playMode =
                switch (playMode) {
                    case ORDER -> PlayMode.SHUFFLE;
                    case SHUFFLE -> PlayMode.REPEAT_ONE;
                    case REPEAT_ONE -> PlayMode.ORDER;
                };
        player.setShuffleModeEnabled(playMode == PlayMode.SHUFFLE);
        player.setRepeatMode(
                playMode == PlayMode.REPEAT_ONE ? Player.REPEAT_MODE_ONE : Player.REPEAT_MODE_ALL);
        updatePlayModeUi();
    }

    /** 把实际播放模式同步到按钮文字或图标。 */
    private void updatePlayModeUi() {
        int icon =
                switch (playMode) {
                    case ORDER -> R.drawable.ic_repeat;
                    case SHUFFLE -> R.drawable.ic_shuffle;
                    case REPEAT_ONE -> R.drawable.ic_repeat_one;
                };
        int description =
                switch (playMode) {
                    case ORDER -> R.string.play_mode_order;
                    case SHUFFLE -> R.string.play_mode_shuffle;
                    case REPEAT_ONE -> R.string.play_mode_repeat_one;
                };
        modeButton.setImageResource(icon);
        modeButton.setContentDescription(getString(description));
        updatePlayModeTint();
    }

    private void updatePlayModeTint() {
        if (modeButton == null) {
            return;
        }
        int secondary = ContextCompat.getColor(this, R.color.text_secondary);
        ImageViewCompat.setImageTintList(
                modeButton,
                ColorStateList.valueOf(
                        playMode == PlayMode.ORDER ? secondary : currentAccentEnd));
    }

    private final Runnable progressUpdater =
            new Runnable() {
                /** 执行当前任务的实际工作；调度方决定所在线程。 */
                @Override
                public void run() {
                    if (!uiVisible) return;
                    long duration = Math.max(0, player == null ? 0 : player.getDuration());
                    long position = Math.max(0, player == null ? 0 : player.getCurrentPosition());
                    if (!seeking && duration > 0)
                        progressBar.setProgress((int) (position * progressBar.getMax() / duration));
                    if (!seeking) currentTimeText.setText(formatTime(position));
                    durationText.setText(formatTime(duration));
                    updateLyricPosition(position);
                    progressHandler.postDelayed(this, 180);
                }
            };

    private final Runnable spectrumUpdater =
            new Runnable() {
                @Override
                public void run() {
                    if (!uiVisible || !isPlaybackActive) {
                        spectrumLoopPosted = false;
                        return;
                    }
                    AudioSpectrumBus.Snapshot snap = AudioSpectrumBus.latestSnapshot(150_000_000L);
                    float[] mags = snap == null ? null : snap.magnitudes();
                    smoothedAudioEnergy =
                            AudioSpectrumAnalyzer.smoothEnergy(
                                    smoothedAudioEnergy, mags, AudioSpectrumAnalyzer.THRESHOLD_DB);
                    float energy = (float) smoothedAudioEnergy;
                    if (ambientFluidView != null) {
                        ambientFluidView.setAudioEnergy(energy);
                    }
                    if (playButtonStyle != null) {
                        playButtonStyle.setAudioEnergy(energy);
                    }
                    if (trackAdapter != null) {
                        trackAdapter.setAudioEnergy(energy);
                    }
                    applyArtworkGlowVisual();
                    if (spectrumWaveView != null
                            && lyricsPage.getVisibility() == View.VISIBLE
                            && mags != null) {
                        spectrumWaveView.updateSpectrum(mags, AudioSpectrumAnalyzer.THRESHOLD_DB);
                    }
                    progressHandler.postDelayed(this, motionMode == MotionMode.ECO ? 66 : 33);
                }
            };

    private void startSpectrumLoop() {
        if (!spectrumLoopPosted && uiVisible && isPlaybackActive) {
            spectrumLoopPosted = true;
            progressHandler.post(spectrumUpdater);
        }
    }

    private void stopSpectrumLoop() {
        spectrumLoopPosted = false;
        progressHandler.removeCallbacks(spectrumUpdater);
    }

    /** 把实际播放位置交给歌词时间轴，更新活动行。 */
    private void updateLyricPosition(long positionMillis) {
        if (lyricsPage.getVisibility() != View.VISIBLE
                || currentLyrics == null
                || !currentLyrics.timed()) return;
        lyricsPresenter.update(positionMillis - lyricDelayMillis);
    }

    /** 将当前歌词模型交给界面，并重新建立时间轴或文本布局。 */
    private void renderLyrics() {
        if (currentLyrics != null) lyricsPresenter.show(currentLyrics);
    }

    /** 切换 Android 主页面的可见区块，并调节全页流光亮度。 */
    private void showPage(View target) {
        playlistPage.setVisibility(target == playlistPage ? View.VISIBLE : View.GONE);
        lyricsPage.setVisibility(target == lyricsPage ? View.VISIBLE : View.GONE);
        onlinePage.setVisibility(target == onlinePage ? View.VISIBLE : View.GONE);
        if (ambientFluidView != null) {
            ambientFluidView.setPageOpacity(target == lyricsPage ? 1.0f : 0.62f);
        }
    }

    /** 在主页面显示操作或错误提示。 */
    private void showStatus(String message) {
        if (statusText != null) statusText.setText(message);
    }

    /** 提取异常链最内层的原因或可显示信息。 */
    private static String rootMessage(Throwable error) {
        if (error == null) return "未知错误";
        Throwable current = error;
        while (current.getCause() != null) current = current.getCause();
        return current.getMessage() == null
                ? current.getClass().getSimpleName()
                : current.getMessage();
    }

    /** 把有效播放时长格式化为分秒文字，无效时长使用零值显示。 */
    private static String formatTime(long millis) {
        long seconds = Math.max(0, millis / 1000);
        return String.format(Locale.ROOT, "%02d:%02d", seconds / 60, seconds % 60);
    }

    /** 为显示或字段读取提取安全的字符串值。 */
    private static String safe(String value) {
        return value == null ? "" : value;
    }

    /** 将 dp 尺寸按设备密度转换为实际像素。 */
    private int dp(int value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }

    /** 确认目录已存在，必要时创建，返回创建是否成功。 */
    private static boolean ensureDirectory(File directory) {
        return directory.isDirectory() || directory.mkdirs();
    }

    /** 页面进入可见状态时接通监听并恢复界面更新。 */
    @Override
    protected void onStart() {
        super.onStart();
        uiVisible = true;
        applyMotionSettings();
        PlaylistRuntime.get(this).workspace.downloads.listenPublished(playlistDownloadListener);
        syncCurrentTrack();
        progressHandler.removeCallbacks(progressUpdater);
        progressHandler.post(progressUpdater);
    }

    /** 页面离开可见状态时停止界面更新与动画循环，后台播放继续由服务管理。 */
    @Override
    protected void onStop() {
        uiVisible = false;
        applyMotionSettings();
        PlaylistRuntime.get(this).workspace.downloads.unlistenPublished(playlistDownloadListener);
        progressHandler.removeCallbacks(progressUpdater);
        super.onStop();
    }

    /** 候选歌词列表适配器，展示来源、版本信息与前两句歌词预览。 */
    private static final class LyricsCandidateAdapter
            extends RecyclerView.Adapter<LyricsCandidateAdapter.Holder> {
        private final java.util.function.Consumer<OnlineLyricsResult> onPick;
        private List<OnlineLyricsResult> items = List.of();

        LyricsCandidateAdapter(java.util.function.Consumer<OnlineLyricsResult> onPick) {
            this.onPick = onPick;
        }

        void submit(List<OnlineLyricsResult> next) {
            this.items = next == null ? List.of() : List.copyOf(next);
            notifyDataSetChanged();
        }

        @NonNull
        @Override
        public Holder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
            View row =
                    LayoutInflater.from(parent.getContext())
                            .inflate(R.layout.item_lyrics_candidate, parent, false);
            return new Holder(row);
        }

        @Override
        public void onBindViewHolder(@NonNull Holder holder, int position) {
            OnlineLyricsResult item = items.get(position);
            String provider =
                    item.providerName().isBlank() ? item.source() : item.providerName();
            holder.provider.setText(provider);
            String title = item.trackName().isBlank() ? item.source() : item.trackName();
            holder.title.setText(
                    item.artistName().isBlank() ? title : title + " — " + item.artistName());
            StringBuilder meta = new StringBuilder(item.isTimed() ? "同步" : "纯文本");
            if (item.hasArtwork()) {
                meta.append(" · 含封面");
            }
            String dur = LyricsMatching.formatDuration(item.durationMillis());
            if (!dur.isEmpty()) {
                meta.append(" · ").append(dur);
            }
            holder.meta.setText(meta.toString());
            if (item.albumName().isBlank()) {
                holder.album.setVisibility(View.GONE);
            } else {
                holder.album.setVisibility(View.VISIBLE);
                holder.album.setText("专辑：" + item.albumName());
            }
            holder.preview.setText(
                    item.previewText().isBlank() ? "（暂无歌词预览）" : item.previewText());
            holder.itemView.setOnClickListener(v -> onPick.accept(item));
        }

        @Override
        public int getItemCount() {
            return items.size();
        }

        static final class Holder extends RecyclerView.ViewHolder {
            final TextView provider;
            final TextView title;
            final TextView meta;
            final TextView album;
            final TextView preview;

            Holder(@NonNull View itemView) {
                super(itemView);
                provider = itemView.findViewById(R.id.candidateProvider);
                title = itemView.findViewById(R.id.candidateTitle);
                meta = itemView.findViewById(R.id.candidateMeta);
                album = itemView.findViewById(R.id.candidateAlbum);
                preview = itemView.findViewById(R.id.candidatePreview);
            }
        }
    }

    /** 页面或服务销毁时解除监听并释放自身资源，按顺序结束数据库工作。 */
    @Override
    protected void onDestroy() {
        if (importer != null) importer.close();
        if (lyricsPresenter != null) lyricsPresenter.close();
        if (onlineTasks != null) onlineTasks.close();
        if (localTrackList != null) localTrackList.close();
        progressHandler.removeCallbacksAndMessages(null);
        if (controllerFuture != null) MediaController.releaseFuture(controllerFuture);
        player = null;
        if (onlineService != null) onlineService.close();
        if (lyricsController != null) lyricsController.close();
        if (lyricsService != null) lyricsService.close();
        if (database != null) libraryExecutor.execute(database::close);
        if (spectrumConsumerAcquired) {
            AudioSpectrumBus.releaseConsumer();
            spectrumConsumerAcquired = false;
        }
        if (spectrumWaveView != null) spectrumWaveView.stop();
        if (glowPulse != null) glowPulse.cancel();
        libraryExecutor.shutdown();
        super.onDestroy();
    }

    /** 将 Android 文字变化转为一个回调，供搜索框刷新列表。 */
    private static final class SimpleTextWatcher implements android.text.TextWatcher {
        private final Runnable callback;

        /** 初始化本类型的状态和依赖；生命周期与资源归属见类型说明。 */
        private SimpleTextWatcher(Runnable callback) {
            this.callback = callback;
        }

        /** 接收输入变化；实际筛选操作由该监听器所在的界面决定。 */
        @Override
        public void beforeTextChanged(CharSequence s, int start, int count, int after) {}

        /** 接收输入变化；实际筛选操作由该监听器所在的界面决定。 */
        @Override
        public void onTextChanged(CharSequence s, int start, int before, int count) {
            callback.run();
        }

        /** 接收输入变化；实际筛选操作由该监听器所在的界面决定。 */
        @Override
        public void afterTextChanged(android.text.Editable s) {}
    }

    /** 将下拉项选择变化转交指定回调，减少页面中的重复监听代码。 */
    private static final class SimpleItemSelectedListener
            implements android.widget.AdapterView.OnItemSelectedListener {
        private final Runnable callback;

        /** 初始化本类型的状态和依赖；生命周期与资源归属见类型说明。 */
        private SimpleItemSelectedListener(Runnable callback) {
            this.callback = callback;
        }

        /** 接收下拉选择变化，并按当前页面刷新对应数据。 */
        @Override
        public void onItemSelected(
                android.widget.AdapterView<?> parent, View view, int position, long id) {
            callback.run();
        }

        /** 接收下拉选择变化，并按当前页面刷新对应数据。 */
        @Override
        public void onNothingSelected(android.widget.AdapterView<?> parent) {}
    }
}
