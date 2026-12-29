package app.musicplayer;

import app.musicplayer.artwork.ArtworkPresenter;
import app.musicplayer.artwork.ArtworkService;
import app.musicplayer.artwork.DominantColorExtractor;
import app.musicplayer.config.AppPaths;
import app.musicplayer.config.LayoutMode;
import app.musicplayer.data.MusicDatabase;
import app.musicplayer.lyrics.LyricsService;
import app.musicplayer.model.LyricLine;
import app.musicplayer.model.Lyrics;
import app.musicplayer.model.OnlineTrackInfo;
import app.musicplayer.model.PlayMode;
import app.musicplayer.model.Track;
import app.musicplayer.online.DownloadEvent;
import app.musicplayer.online.OnlineMusicSearchService;
import app.musicplayer.playback.AudioFileInspector;
import app.musicplayer.playback.AudioFormat;
import app.musicplayer.playback.DesktopSound;
import app.musicplayer.ui.PlaybackTools;
import app.musicplayer.ui.DesktopGlass;
import app.musicplayer.ui.PlaybackQueueDialog;
import app.musicplayer.playback.PlaybackFileResolver;
import app.musicplayer.playlist.LocalSearch;
import app.musicplayer.playlist.PlaylistSort;
import app.musicplayer.playlist.SearchSnapshot;
import app.musicplayer.playlist.SortDirection;
import app.musicplayer.playlist.TrackLibraryService;
import app.musicplayer.ui.AudioFormatBadge;
import app.musicplayer.ui.DesktopOnlineTasks;
import app.musicplayer.ui.LyricsPickerDialog;
import app.musicplayer.ui.MobileViewSwitcher;
import app.musicplayer.ui.MobileWindowSizer;
import app.musicplayer.ui.OnlineDrawer;
import app.musicplayer.ui.OnlinePreviewPane;
import app.musicplayer.util.AudioSpectrumAnalyzer;
import app.musicplayer.ui.PlaybackControls;
import app.musicplayer.ui.PlaylistPane;
import app.musicplayer.ui.SpectrumWaveView;
import app.musicplayer.ui.ToastOverlay;
import app.musicplayer.ui.UiIcons;

import javafx.application.Application;
import javafx.application.Platform;
import javafx.animation.Animation;
import javafx.animation.FadeTransition;
import javafx.animation.Interpolator;
import javafx.animation.KeyFrame;
import javafx.animation.KeyValue;
import javafx.animation.ScaleTransition;
import javafx.animation.Timeline;
import javafx.animation.Transition;
import javafx.collections.FXCollections;
import javafx.collections.ObservableList;
import javafx.geometry.Insets;
import javafx.geometry.Orientation;
import javafx.geometry.Pos;
import javafx.scene.Scene;
import javafx.scene.effect.BlurType;
import javafx.scene.effect.DropShadow;
import javafx.scene.paint.Color;
import javafx.scene.paint.CycleMethod;
import javafx.scene.paint.RadialGradient;
import javafx.scene.paint.Stop;
import javafx.scene.control.Button;
import javafx.scene.control.ComboBox;
import javafx.scene.control.ContentDisplay;
import javafx.scene.control.Label;
import javafx.scene.control.ListCell;
import javafx.scene.control.ListView;
import javafx.scene.control.MenuButton;
import javafx.scene.control.MenuItem;
import javafx.scene.control.ProgressIndicator;
import javafx.scene.control.ScrollBar;
import javafx.scene.control.Slider;
import javafx.scene.control.SplitPane;
import javafx.scene.control.TextField;
import javafx.scene.control.Tooltip;
import javafx.scene.image.Image;
import javafx.scene.image.ImageView;
import javafx.scene.input.KeyCode;
import javafx.scene.input.KeyEvent;
import javafx.scene.input.MouseButton;
import javafx.scene.input.ScrollEvent;
import javafx.scene.shape.Rectangle;
import javafx.scene.layout.Background;
import javafx.scene.layout.BackgroundFill;
import javafx.scene.layout.BorderPane;
import javafx.scene.layout.CornerRadii;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.StackPane;
import javafx.scene.layout.VBox;
import javafx.scene.media.Media;
import javafx.scene.media.MediaException;
import javafx.scene.media.MediaPlayer;
import javafx.stage.DirectoryChooser;
import javafx.stage.FileChooser;
import javafx.stage.Screen;
import javafx.stage.Stage;
import javafx.util.Duration;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.Random;
import java.util.concurrent.CompletableFuture;
import java.util.prefs.Preferences;

/** 桌面主界面与应用生命周期。组装曲库、歌词、封面、在线搜索和播放控件，将用户操作交给专门的服务与控制器处理。 */
public final class MusicPlayerApp extends Application {
    private static final AppPaths APP_PATHS = AppPaths.resolve(MusicPlayerApp.class);
    private static final Path LYRICS_CACHE_DIR = APP_PATHS.lyricsCacheDir();
    private static final Path ARTWORK_CACHE_DIR = APP_PATHS.artworkCacheDir();
    private static final Path PLAYBACK_CACHE_DIR = APP_PATHS.playbackCacheDir();
    private static final double DEFAULT_LYRICS_FONT_SIZE = 17.0;
    private static final double MIN_LYRICS_FONT_SIZE = 13.0;
    private static final double MAX_LYRICS_FONT_SIZE = 30.0;

    private final ObservableList<Track> tracks = FXCollections.observableArrayList();
    private final ObservableList<Track> filteredTracks = FXCollections.observableArrayList();
    private final LocalSearch<Track> localSearch =
            new LocalSearch<>(Platform::runLater, this::displayFilteredTracks);
    private final ObservableList<String> lyricRows = FXCollections.observableArrayList();
    private final ObservableList<OnlineTrackInfo> onlineResults =
            FXCollections.observableArrayList();
    private final Random random = new Random();
    private final TrackLibraryService trackLibrary = new TrackLibraryService();
    private final AudioFileInspector audioFileInspector = new AudioFileInspector();
    private final PlaybackFileResolver playbackFileResolver =
            new PlaybackFileResolver(PLAYBACK_CACHE_DIR, audioFileInspector);
    private final ArtworkService artworkService = new ArtworkService(ARTWORK_CACHE_DIR);
    private final Preferences preferences =
            Preferences.userRoot()
                    .node(System.getProperty("musicplayer.preferences-node", "/app/musicplayer"));
    private final app.musicplayer.config.DownloadDirectorySettings downloadSettings =
            new app.musicplayer.config.DownloadDirectorySettings(
                    preferences,
                    APP_PATHS.dataDir(),
                    System.getProperty("jpackage.app-path") == null ? null : APP_PATHS.baseDir());
    private app.musicplayer.ui.DesktopStorageBootstrap.Session storageSession;
    private app.musicplayer.ui.DownloadSettingsDialog downloadSettingsDialog;
    private Stage primaryStage;

    private app.musicplayer.lyrics.DesktopLyricsController lyricsController;

    private app.musicplayer.playlist.PlaylistWorkspace playlistWorkspace;
    private app.musicplayer.playlist.DesktopPlaylistFiles playlistFiles;
    private app.musicplayer.ui.PlaylistWindow savedPlaylistWindow;
    private final java.util.List<Track> playbackOrder = new java.util.ArrayList<>();
    private int savedPlaybackIndex = -1;
    private PlaybackQueueDialog queueDialog;
    private DesktopGlass desktopGlass;
    private final DesktopSound sound = new DesktopSound(preferences);
    private int motion = preferences.getInt("ui.motion", 0); // 0 流畅，1 节能，2 静态
    private boolean handingOff;
    private boolean sleepPaused;
    private MusicDatabase database;
    private LyricsService lyricsService;
    private OnlineMusicSearchService onlineMusicSearchService;
    private PlaylistPane playlistPane;
    private OnlineDrawer onlineDrawer;
    private DesktopOnlineTasks onlineTasks;
    private MobileViewSwitcher mobileViews;
    private PlaybackControls playbackControls;
    private ListView<Track> playlistView;
    private ListView<String> lyricsView;
    private ListView<OnlineTrackInfo> onlineResultsView;
    private TextField searchField;
    private ComboBox<PlaylistSort> sortTypeBox;
    private ComboBox<SortDirection> sortOrderBox;
    private Label titleLabel;
    private Label artistLabel;
    private Label sourceLabel;
    private Label playbackContextLabel;
    private Label statusLabel;
    private Label timeLabel;
    private Slider progressSlider;
    private Slider volumeSlider;
    private ComboBox<PlayMode> playModeBox;
    private ProgressIndicator loadingLyrics;
    private ImageView artworkImageView;
    private ArtworkPresenter artworkPresenter;
    /** 桌面端流体光效的色团列表与动画容器；每个色团独立漂移，颜色来自封面色板。 */
    private java.util.List<Region> glowBlobs;
    private StackPane glowBlobHost;
    private final java.util.List<Timeline> glowTimelines = new java.util.ArrayList<>();
    private Color[] currentAmbientPalette;
    private Transition ambientTransition;
    private DropShadow artworkGlowEffect;
    private Color currentAccentColor = DominantColorExtractor.DEFAULT_AMBIENT_COLOR;
    /** 各色团渐变中心（相对自身宽高），错开位置让色团交融出流动层次。 */
    private static final double[] BLOB_CX = {0.34, 0.72, 0.60, 0.22, 0.82};
    private static final double[] BLOB_CY = {0.28, 0.20, 0.72, 0.74, 0.48};
    /** 各色团核心透明度与漂移周期（秒）；周期互质化避免整体动画出现明显循环感。 */
    private static final double[] BLOB_ALPHA = {0.65, 0.55, 0.48, 0.42, 0.36};
    private static final double[] BLOB_PERIOD = {16, 21, 26, 31, 36};
    private Region artworkDimmer;
    private StackPane desktopWindowRoot;
    private ToastOverlay toastOverlay;
    private HBox desktopTopBar;
    private SplitPane mainSplitPane;
    private StackPane centerSlot;
    private VBox immersiveOverlay;
    private StackPane normalControlsHost;
    private StackPane immersiveDockHost;
    private StackPane contentPane;
    private Rectangle contentClip;
    private VBox nowPlayingContainer;
    private StackPane artworkTile;
    private Rectangle artworkClip;
    private VBox lyricsMetaBox;
    private HBox sourceRow;
    private StackPane lyricsShell;
    private HBox lyricsToolbar;
    private Button lyricsLockButton;
    private Button pureLyricsButton;
    private Button spectrumToggleButton;
    private Button onlineToggleButton;
    private HBox desktopHero;
    private HBox immersiveStage;
    private VBox immersiveLeftPane;
    private SpectrumWaveView spectrumWaveView;
    private boolean spectrumVisible = true;
    private static final String PREF_SPECTRUM_VISIBLE = "ui.desktop.spectrum.enabled";
    private int activeLyricIndex = -1;
    private Timeline lyricScrollTimeline;
    private boolean lyricsScrollFadeBound;
    private final java.util.Set<LyricRowCell> activeLyricCells =
            java.util.Collections.newSetFromMap(new java.util.WeakHashMap<>());
    private double smoothedAudioEnergy;
    private boolean isPlaybackActive;

    private MediaPlayer mediaPlayer;
    private volatile boolean closing;
    private final app.musicplayer.playlist.DesktopLibraryController libraryController =
            new app.musicplayer.playlist.DesktopLibraryController();
    // 同一串行队列也供歌单登记与下载入库使用，不能另建线程并发访问数据库。
    private final java.util.concurrent.ExecutorService libraryExecutor =
            libraryController.executor();
    private final java.util.List<Track> pendingImports = new java.util.ArrayList<>();
    private Track currentTrack;
    private Lyrics currentLyrics = Lyrics.empty("导入歌曲后开始播放");
    private app.musicplayer.lyrics.LyricTimeline lyricTimeline =
            new app.musicplayer.lyrics.LyricTimeline(currentLyrics.lines());
    private OnlinePreviewPane previewPane;
    private boolean previewingOnlineResult;
    // 用户校准独立于文件内的 offset，正值表示歌词在播放进度上延后出现。
    private int lyricDelayMillis;
    private long playbackRequestId;
    private long onlinePreviewRequestId;
    private boolean lyricsAutoScrollLocked;
    private boolean pureLyricsMode;
    private double lyricsFontSize = DEFAULT_LYRICS_FONT_SIZE;
    private LayoutMode layoutMode = LayoutMode.DESKTOP;

    /** 命令行或应用启动入口，准备运行环境并启动本文件的主流程。 */
    public static void main(String[] args) {
        launch(args);
    }

    /** 开始当前组件的工作，并接通所需状态与完成回调。 */
    @Override
    public void start(Stage stage) {
        primaryStage = stage;
        layoutMode =
                LayoutMode.resolve(
                        getParameters().getRaw(), Boolean.getBoolean("musicplayer.mobile"));
        if (!layoutMode.isMobile()) desktopGlass = new DesktopGlass(stage);
        initializeServices(stage);
        stage.getIcons()
                .add(
                        new Image(
                                Objects.requireNonNull(
                                        getClass().getResourceAsStream("/app-icon.png"),
                                        "Missing application icon")));
        BorderPane root = new BorderPane();
        if (layoutMode.isMobile()) {
            root.getStyleClass().addAll("app-root", "mobile-root");
            root.setTop(createMobileTopBar(stage));
            root.setCenter(createMobileContent());
            VBox mobileBottom = new VBox(createControls(), mobileViews.navigationBar());
            mobileBottom.getStyleClass().add("mobile-bottom");
            root.setBottom(mobileBottom);
        } else {
            toastOverlay = new ToastOverlay();
            desktopTopBar = createTopBar(stage);
            root.setStyle("-fx-background-color: transparent;");
            root.setTop(desktopTopBar);
            root.setCenter(createResizableContent());
            normalControlsHost = new StackPane(createControls());
            normalControlsHost.setPickOnBounds(false);
            normalControlsHost.setAlignment(Pos.BOTTOM_CENTER);
            normalControlsHost.setPadding(new Insets(6, 16, 12, 16));
            root.setBottom(normalControlsHost);
            immersiveDockHost = new StackPane();
            immersiveDockHost.setPickOnBounds(false);
            immersiveDockHost.setAlignment(Pos.BOTTOM_CENTER);
            immersiveDockHost.setPadding(new Insets(0, 24, 16, 24));
            StackPane.setAlignment(immersiveDockHost, Pos.BOTTOM_CENTER);
            immersiveOverlay = new VBox();
            immersiveOverlay.setVisible(false);
            immersiveOverlay.setManaged(false);
            immersiveOverlay.setMinWidth(0);
            immersiveOverlay.setMinHeight(0);
            glowBlobHost = createDesktopAmbientLayer();
            desktopWindowRoot = new StackPane(glowBlobHost, root, immersiveOverlay, toastOverlay);
            desktopWindowRoot.getStyleClass().addAll("app-root", "desktop-root");
            Rectangle glowClip = new Rectangle();
            glowClip.widthProperty().bind(desktopWindowRoot.widthProperty());
            glowClip.heightProperty().bind(desktopWindowRoot.heightProperty());
            glowBlobHost.setClip(glowClip);
            applyAmbientGlow(DominantColorExtractor.extractPalette(null));
            startGlowAnimation();
        }

        double initialWidth =
                layoutMode.isMobile()
                        ? 405
                        : Math.min(1320, Screen.getPrimary().getVisualBounds().getWidth() - 32);
        double initialHeight =
                layoutMode.isMobile()
                        ? 720
                        : Math.min(720, Screen.getPrimary().getVisualBounds().getHeight() - 32);
        Scene scene =
                new Scene(
                        layoutMode.isMobile() ? root : desktopWindowRoot,
                        initialWidth,
                        initialHeight);
        scene.getStylesheets().add(getClass().getResource("/styles.css").toExternalForm());
        if (layoutMode.isMobile()) {
            scene.getStylesheets()
                    .add(getClass().getResource("/styles-mobile.css").toExternalForm());
        } else {
            scene.getStylesheets()
                    .add(getClass().getResource("/styles-desktop.css").toExternalForm());
        }
        scene.addEventFilter(
                KeyEvent.KEY_PRESSED,
                event -> {
                    if (event.getCode() == KeyCode.ESCAPE && previewingOnlineResult) {
                        closeOnlinePreview();
                        event.consume();
                        return;
                    }
                    if (event.getCode() == KeyCode.ESCAPE
                            && !layoutMode.isMobile()
                            && pureLyricsMode) {
                        togglePureLyricsMode();
                        event.consume();
                        return;
                    }
                    if (event.getCode() == KeyCode.SPACE && !isTextInputFocused(scene)) {
                        togglePlayPause();
                        event.consume();
                    }
                });
        scene.widthProperty().addListener((o, ov, nv) -> applyResponsiveLayout(nv.doubleValue()));

        stage.setTitle(layoutMode.isMobile() ? "ZA音乐 - 移动预览" : "ZA音乐");
        stage.setMinWidth(layoutMode.isMobile() ? 360 : Math.min(1120, initialWidth));
        stage.setMinHeight(layoutMode.isMobile() ? 640 : Math.min(560, initialHeight));
        stage.setScene(scene);
        if (!layoutMode.isMobile()) {
            stage.showingProperty().addListener(obs -> applyMotion());
            stage.iconifiedProperty().addListener(obs -> applyMotion());
        }
        if (!layoutMode.isMobile()) stage.centerOnScreen();
        stage.show();
        if (layoutMode.isMobile()) {
            MobileWindowSizer.bind(stage, scene);
        }
        Platform.runLater(
                () -> {
                    if (!layoutMode.isMobile()) {
                        onlineDrawer.restore(scene.getWidth());
                        updateOnlineToggleButton();
                    }
                    applyResponsiveLayout(scene.getWidth());
                });
        restoreSavedTracks();
    }

    /** 创建桌面分栏容器；保持 SplitPane 三栏对象不变以兼容分隔记忆。 */
    private SplitPane createResizableContent() {
        createPlaylistPane();
        StackPane nowPlaying = createNowPlaying();
        createOnlineDrawer();

        playlistPane.setMinWidth(256);
        playlistPane.setPrefWidth(292);
        centerSlot = new StackPane(nowPlaying);
        centerSlot.setMinWidth(480);
        centerSlot.setMinHeight(0);
        onlineDrawer.setMinWidth(0);
        onlineDrawer.setPrefWidth(0);

        mainSplitPane = new SplitPane(playlistPane, centerSlot, onlineDrawer);
        mainSplitPane.setOrientation(Orientation.HORIZONTAL);
        mainSplitPane.getStyleClass().add("main-split-pane");
        mainSplitPane.setDividerPositions(0.23, 1.0);

        SplitPane.setResizableWithParent(playlistPane, true);
        SplitPane.setResizableWithParent(centerSlot, true);
        SplitPane.setResizableWithParent(onlineDrawer, true);
        onlineDrawer.attach(mainSplitPane);

        return mainSplitPane;
    }

    /** 创建桌面分栏或手机比例的主内容布局。 */
    private MobileViewSwitcher createMobileContent() {
        createPlaylistPane();
        StackPane nowPlaying = createNowPlaying();
        createOnlineDrawer();

        playlistPane.setMinWidth(0);
        playlistPane.setPrefWidth(405);
        playlistPane.setMaxWidth(Double.MAX_VALUE);
        onlineDrawer.enableMobileMode();
        mobileViews = new MobileViewSwitcher(playlistPane, nowPlaying, onlineDrawer);
        return mobileViews;
    }

    /** 停止当前工作，按应用生命周期保留或释放相关资源。 */
    @Override
    public void stop() {
        closing = true;
        if (desktopGlass != null) desktopGlass.close();
        sound.setSleep(0, null);
        if (ambientTransition != null) ambientTransition.stop();
        stopLyricScrollAnimation();
        for (Timeline timeline : glowTimelines) {
            timeline.stop();
        }
        glowTimelines.clear();
        if (playlistPane != null) playlistPane.stopAnimations();
        if (playbackControls != null) playbackControls.hideSeekPreview();
        if (spectrumWaveView != null) spectrumWaveView.stop();
        if (toastOverlay != null) toastOverlay.stop();
        localSearch.close();
        if (lyricsController != null) lyricsController.close();
        if (previewPane != null) previewPane.close();
        if (artworkPresenter != null) artworkPresenter.close();
        artworkService.close();
        if (lyricsService != null) {
            lyricsService.close();
        }
        if (onlineTasks != null) onlineTasks.close();
        if (onlineMusicSearchService != null) {
            onlineMusicSearchService.close();
        }
        disposePlayer();
        playbackFileResolver.close();
        libraryController.finish(
                () -> {
                    if (playlistWorkspace != null) playlistWorkspace.shutdown().join();
                    if (storageSession != null) {
                        try {
                            storageSession.close();
                        } catch (java.io.IOException failure) {
                            java.util.logging.Logger.getLogger(MusicPlayerApp.class.getName())
                                    .warning(failure.getMessage());
                        }
                    } else if (database != null) database.close();
                });
    }

    /** 准备桌面数据目录、数据库、共享服务与平台控制器。 */
    private void initializeServices(Stage owner) {
        System.setProperty("musicplayer.desktop", "true");
        while (true) {
            try {
                APP_PATHS.initialize();
                break;
            } catch (RuntimeException failure) {
                var retry = new javafx.scene.control.ButtonType("重试");
                var choose = new javafx.scene.control.ButtonType("选择旧版数据目录");
                var exit = new javafx.scene.control.ButtonType("退出");
                var alert =
                        new javafx.scene.control.Alert(
                                javafx.scene.control.Alert.AlertType.ERROR,
                                "曲库初始化或迁移失败，原数据未删除。请关闭旧版后重试。\n" + failure.getMessage(),
                                retry,
                                choose,
                                exit);
                alert.setHeaderText("无法打开曲库");
                var selected = alert.showAndWait().orElse(exit);
                if (selected == exit) throw failure;
                if (selected == choose) {
                    DirectoryChooser chooser = new DirectoryChooser();
                    chooser.setTitle("选择含 music-player.db 的旧版 downloads 文件夹");
                    var directory = chooser.showDialog(null);
                    if (directory != null)
                        System.setProperty("musicplayer.migrate-from", directory.getAbsolutePath());
                }
            }
        }
        try {
            storageSession =
                    app.musicplayer.ui.DesktopStorageBootstrap.open(
                            owner, APP_PATHS, downloadSettings);
            database = storageSession.database();
        } catch (Exception e) {
            throw new IllegalStateException("无法初始化本地数据库", e);
        }
        downloadSettingsDialog =
                new app.musicplayer.ui.DownloadSettingsDialog(
                        downloadSettings,
                        new app.musicplayer.config.DownloadMigrationService(
                                database, downloadSettings, APP_PATHS.dataDir()),
                        libraryExecutor,
                        () -> closing,
                        Platform::exit,
                        path -> getHostServices().showDocument(path.toUri().toString()));
        lyricsService = new LyricsService(database, LYRICS_CACHE_DIR);
        lyricsController =
                new app.musicplayer.lyrics.DesktopLyricsController(
                        (track, duration, manual) ->
                                manual
                                        ? lyricsService.searchOnlineAsync(track, duration)
                                        : lyricsService.findLyrics(track, duration),
                        Platform::runLater,
                        () -> currentTrack,
                        new app.musicplayer.lyrics.DesktopLyricsController.Callbacks(
                                loading -> {
                                    loadingLyrics.setVisible(loading);
                                    loadingLyrics.setManaged(loading);
                                },
                                text -> sourceLabel.setText(text),
                                result -> {
                                    showLyrics(result.lyrics());
                                    // 查询结果没有封面 URL 时保留内嵌封面，避免把已显示的封面清空。
                                    if (result.artworkUrl() != null) showArtwork(result.artworkUrl());
                                },
                                this::showLyrics));
        onlineMusicSearchService = new OnlineMusicSearchService();
        playlistFiles = new app.musicplayer.playlist.DesktopPlaylistFiles(database);
        playlistWorkspace =
                new app.musicplayer.playlist.PlaylistWorkspace(
                        database,
                        APP_PATHS.dataDir().resolve(".playlist-staging"),
                        playlistFiles,
                        Platform::runLater);
        playlistWorkspace.downloads.listenPublished(
                id -> {
                    if (!closing) restoreSavedTracks();
                });
    }

    /** 检查焦点是否在输入框，避免播放快捷键影响文字输入。 */
    private static boolean isTextInputFocused(Scene scene) {
        return scene.getFocusOwner() instanceof TextField;
    }

    /** 创建对应布局的标题栏及主要操作入口；桌面端状态文案通过浮动 Toast 展示以保持顶栏轻盈。 */
    private HBox createTopBar(Stage stage) {
        StackPane brandBadge = new StackPane(UiIcons.musicNote(14));
        brandBadge.getStyleClass().add("desktop-brand-badge");
        brandBadge.setMinSize(28, 28);
        brandBadge.setPrefSize(28, 28);
        brandBadge.setMaxSize(28, 28);

        Label appTitle = new Label("ZA音乐");
        appTitle.getStyleClass().add("desktop-app-title");
        Label sectionLabel = new Label("本地曲库");
        sectionLabel.getStyleClass().add("desktop-section-label");

        MenuItem importFilesItem = new MenuItem("导入音频文件");
        importFilesItem.setOnAction(event -> importFiles(stage));
        MenuItem importFolderItem = new MenuItem("导入文件夹");
        importFolderItem.setOnAction(event -> importFolder(stage));
        MenuItem playlistImport = new MenuItem("歌单导入 / 我的歌单");
        playlistImport.setOnAction(event -> showSavedPlaylists(stage));
        MenuButton importButton =
                new MenuButton("导入音乐", null, importFilesItem, importFolderItem, playlistImport);
        importButton.getStyleClass().add("primary-button");

        Button savedPlaylists = new Button("我的歌单");
        savedPlaylists.setOnAction(event -> showSavedPlaylists(stage));
        Button queueButton = new Button("播放队列");
        queueButton.setId("play-queue");
        queueButton.setOnAction(e -> showQueue());
        MenuButton tools = createToolsMenu(stage);
        Button storageSettingsButton = new Button("下载位置");
        storageSettingsButton.setId("download-settings");
        storageSettingsButton.setOnAction(event -> downloadSettingsDialog.show(stage));
        playModeBox = createPlayModeBox();
        onlineToggleButton = new Button("在线搜索");
        onlineToggleButton.getStyleClass().add("online-toggle-button");
        onlineToggleButton.setOnAction(
                event -> {
                    if (onlineDrawer != null) {
                        onlineDrawer.toggleFromHeader();
                        updateOnlineToggleButton();
                    }
                });

        Region spacer = new Region();
        HBox.setHgrow(spacer, Priority.ALWAYS);
        statusLabel = new Label("请选择文件夹或音频文件");
        statusLabel.getStyleClass().addAll("muted-label", "desktop-status");
        statusLabel
                .textProperty()
                .addListener(
                        (observable, oldValue, value) -> {
                            boolean isError =
                                    value != null
                                            && (value.contains("失败") || value.contains("无法"));
                            statusLabel.getStyleClass().remove("status-error");
                            if (isError) {
                                statusLabel.getStyleClass().add("status-error");
                            }
                            if (toastOverlay != null
                                    && value != null
                                    && !value.isBlank()
                                    && !"请选择文件夹或音频文件".equals(value)) {
                                toastOverlay.show(value, isError);
                            }
                        });

        HBox topBar =
                new HBox(
                        12,
                        brandBadge,
                        appTitle,
                        sectionLabel,
                        spacer,
                        importButton,
                        savedPlaylists,
                        queueButton,
                        tools,
                        storageSettingsButton,
                        onlineToggleButton);
        topBar.getStyleClass().add("top-bar");
        topBar.setAlignment(Pos.CENTER_LEFT);
        topBar.setPadding(new Insets(0, 24, 0, 24));
        topBar.setMinHeight(56);
        topBar.setPrefHeight(56);
        topBar.setMaxHeight(56);
        return topBar;
    }

    /** 把不常用的播放选项收在一个菜单内，常用的播放队列保留顶栏直达。 */
    private MenuButton createToolsMenu(Stage stage) {
        MenuItem effects = new MenuItem("音效与过渡");
        effects.setOnAction(e -> PlaybackTools.sound(stage, sound));
        MenuItem timer = new MenuItem("睡眠定时");
        timer.setOnAction(e -> PlaybackTools.timer(stage, sound, this::pauseForSleep));
        MenuItem details = new MenuItem("歌曲详情");
        details.setOnAction(e -> showDetails(currentTrack != null ? currentTrack
                : playlistView.getSelectionModel().getSelectedItem()));
        MenuItem sync = new MenuItem("歌词校准");
        sync.setOnAction(e -> adjustLyrics());
        MenuItem mini = new MenuItem("迷你播放器");
        mini.setOnAction(e -> PlaybackTools.mini(stage, playbackControls, this::previousTrack, () -> nextTrack(true)));
        var motionMenu = new javafx.scene.control.Menu("动效模式");
        var group = new javafx.scene.control.ToggleGroup();
        String[] names = {"流畅", "节能 · 降低频谱帧率", "静态 · 停止律动"};
        for (int i = 0; i < names.length; i++) {
            int choice = i;
            var item = new javafx.scene.control.RadioMenuItem(names[i]);
            item.setToggleGroup(group);
            item.setSelected(i == motion);
            item.setOnAction(e -> {
                motion = choice;
                preferences.putInt("ui.motion", choice);
                applyMotion();
            });
            motionMenu.getItems().add(item);
        }
        MenuButton tools = new MenuButton("播放工具", null, effects, timer, details, sync, mini, motionMenu);
        tools.setId("play-tools");
        tools.setOnShowing(e -> {
            sync.setDisable(currentTrack == null || previewingOnlineResult);
            timer.setText("睡眠定时　" + sound.sleepStatus());
        });
        return tools;
    }

    private void adjustLyrics() {
        Track target = currentTrack;
        if (target == null || previewingOnlineResult) {
            statusLabel.setText("请先返回正在播放的歌曲");
            return;
        }
        PlaybackTools.syncLyrics(primaryStage, target, lyricDelayMillis, delay -> {
            preferences.putInt(lyricDelayKey(target), delay);
            if (target != currentTrack) return;
            lyricDelayMillis = delay;
            if (mediaPlayer != null) updateHighlightedLyric(mediaPlayer.getCurrentTime());
            refreshLyricCellStyles();
        });
    }

    private void showDetails(Track track) {
        if (track == null) {
            statusLabel.setText("请先选择一首歌曲");
            return;
        }
        double seconds = track == currentTrack && mediaPlayer != null ? mediaPlayer.getTotalDuration().toSeconds() : 0;
        PlaybackTools.details(primaryStage, track, seconds, libraryExecutor);
    }

    /** 编辑时才复制曲库顺序，按行号维护游标，兼容歌单中同一首歌多次出现。 */
    private void showQueue() {
        if (queueDialog == null) {
            queueDialog = new PlaybackQueueDialog(primaryStage, this::playTrack,
                    (row, delta) -> moveQueueRow(row, row + delta), row -> {
                        editQueue();
                        playbackOrder.remove((int) row);
                        if (row < savedPlaybackIndex) savedPlaybackIndex--;
                        refreshQueue(row);
                    }, row -> {
                        int current = currentTrackIndex();
                        moveQueueRow(row, row < current ? current : current + 1);
                        playModeBox.setValue(PlayMode.ORDER);
                    }, () -> {
                        playbackOrder.clear();
                        savedPlaybackIndex = -1;
                        refreshQueue(tracks.indexOf(currentTrack));
                    });
        }
        queueDialog.show(playbackQueue(), currentTrack == null ? -1 : currentTrackIndex());
    }

    private void editQueue() {
        if (playbackOrder.isEmpty()) {
            playbackOrder.addAll(tracks);
            savedPlaybackIndex = tracks.indexOf(currentTrack);
        }
    }

    private void moveQueueRow(int from, int to) {
        editQueue();
        playbackOrder.add(to, playbackOrder.remove(from));
        if (savedPlaybackIndex == from) savedPlaybackIndex = to;
        else if (from < savedPlaybackIndex && to >= savedPlaybackIndex) savedPlaybackIndex--;
        else if (from > savedPlaybackIndex && to <= savedPlaybackIndex) savedPlaybackIndex++;
        refreshQueue(to);
    }

    private void insertNext(Track track) {
        if (currentTrack == null) {
            playTrack(track);
            return;
        }
        editQueue();
        // “下一首”是一条明确的顺序指令，避免随机或单曲循环跳过刚插入的歌曲。
        int position = savedPlaybackIndex + 1;
        playbackOrder.add(position, track);
        playModeBox.setValue(PlayMode.ORDER);
        refreshQueue(position);
        statusLabel.setText("已插播 " + track.title() + " · 顺序播放");
    }

    private void refreshQueue(int selected) {
        if (queueDialog != null) {
            queueDialog.refresh(playbackQueue(), currentTrack == null ? -1 : currentTrackIndex(), selected);
        }
    }

    /** 取得当前有效播放队列，独立歌单队列优先于曲库顺序。 */
    private List<Track> playbackQueue() {
        return playbackOrder.isEmpty() ? tracks : playbackOrder;
    }

    /** 显示已保存项，供本文件的主流程使用。 */
    private void showSavedPlaylists(Stage stage) {
        if (savedPlaylistWindow == null) {
            savedPlaylistWindow =
                    new app.musicplayer.ui.PlaylistWindow(
                            stage,
                            playlistWorkspace,
                            playlistFiles,
                            () -> downloadSettings.suggested().toString(),
                            this::playSavedPlaylist);
            Color primary =
                    currentAmbientPalette != null && currentAmbientPalette.length > 0
                            ? currentAmbientPalette[0]
                            : DominantColorExtractor.DEFAULT_AMBIENT_COLOR;
            savedPlaylistWindow.setAmbientColors(
                    primary,
                    DominantColorExtractor.deriveAccent(primary),
                    DominantColorExtractor.deriveAccentGlow(primary));
        }
        savedPlaylistWindow.show();
    }

    /** 把已保存位置登记为歌曲，再按替换或追加选项更新播放队列。 */
    private void playSavedPlaylist(List<String> locations, boolean append) {
        CompletableFuture.supplyAsync(() -> playlistFiles.register(locations), libraryExecutor)
                .whenComplete(
                        (saved, error) ->
                                Platform.runLater(
                                        () -> {
                                            if (closing) return;
                                            if (error != null) {
                                                statusLabel.setText(
                                                        "读取歌单歌曲失败：" + error.getMessage());
                                                return;
                                            }
                                            if (append && playbackOrder.isEmpty()) {
                                                playbackOrder.addAll(tracks);
                                                savedPlaybackIndex = tracks.indexOf(currentTrack);
                                            }
                                            tracks.addAll(
                                                    trackLibrary
                                                            .mergeUnique(tracks, saved)
                                                            .addedTracks());
                                            sortTracks();
                                            var ordered =
                                                    saved.stream()
                                                            .map(
                                                                    t ->
                                                                            tracks.stream()
                                                                                    .filter(
                                                                                            existing ->
                                                                                                    existing.path()
                                                                                                            .toAbsolutePath()
                                                                                                            .normalize()
                                                                                                            .equals(
                                                                                                                    t.path()
                                                                                                                            .toAbsolutePath()
                                                                                                                            .normalize()))
                                                                                    .findFirst()
                                                                                    .orElse(t))
                                                            .toList();
                                            if (append) {
                                                playbackOrder.addAll(ordered);
                                                refreshQueue(savedPlaybackIndex);
                                            }
                                            else {
                                                playbackOrder.clear();
                                                playbackOrder.addAll(ordered);
                                                savedPlaybackIndex = -1;
                                                if (!ordered.isEmpty()) playTrack(0);
                                            }
                                            statusLabel.setText(
                                                    append ? "已加入播放队列" : "正在播放歌单中的本地歌曲");
                                        }));
    }

    /** 同步按钮，供本文件的主流程使用。 */
    private void updateOnlineToggleButton() {
        if (onlineToggleButton == null || onlineDrawer == null) return;
        onlineToggleButton.setText(onlineDrawer.isExpanded() ? "收起搜索" : "在线搜索");
    }

    /** 创建对应布局的标题栏及主要操作入口。 */
    private VBox createMobileTopBar(Stage stage) {
        Label appTitle = new Label("ZA音乐");
        appTitle.getStyleClass().add("mobile-app-title");

        Button importFilesButton = new Button("导入音频");
        importFilesButton.getStyleClass().add("primary-button");
        importFilesButton.setOnAction(event -> importFiles(stage));

        MenuItem importFolderItem = new MenuItem("导入文件夹");
        importFolderItem.setOnAction(event -> importFolder(stage));
        MenuItem removeTrackItem = new MenuItem("移除选中歌曲");
        removeTrackItem.setOnAction(event -> removeSelectedTrack());
        MenuItem reloadLyricsItem = new MenuItem("重新搜索歌词");
        reloadLyricsItem.setOnAction(
                event -> {
                    if (currentTrack != null) {
                        loadLyrics(currentTrack, true);
                    }
                });
        MenuItem savedPlaylistsItem = new MenuItem("我的歌单 / 导入歌单");
        savedPlaylistsItem.setOnAction(event -> showSavedPlaylists(stage));
        MenuItem storageSettingsItem = new MenuItem("下载位置设置");
        storageSettingsItem.setOnAction(event -> downloadSettingsDialog.show(stage));
        MenuButton manageButton =
                new MenuButton(
                        "管理",
                        null,
                        savedPlaylistsItem,
                        storageSettingsItem,
                        importFolderItem,
                        removeTrackItem,
                        reloadLyricsItem);

        playModeBox = createPlayModeBox();
        playModeBox.getStyleClass().add("mobile-play-mode");
        playModeBox.setButtonCell(
                new ListCell<>() {
                    /** 在 JavaFX 复用列表行时绑定当前对象或清空旧内容。 */
                    @Override
                    protected void updateItem(PlayMode item, boolean empty) {
                        super.updateItem(item, empty);
                        setText(
                                empty || item == null
                                        ? null
                                        : switch (item) {
                                            case ORDER -> "顺序";
                                            case SHUFFLE -> "随机";
                                            case REPEAT_ONE -> "单曲";
                                        });
                    }
                });

        Region titleSpacer = new Region();
        HBox.setHgrow(titleSpacer, Priority.ALWAYS);
        HBox brandRow = new HBox(appTitle, titleSpacer);
        brandRow.getStyleClass().add("mobile-brand-row");
        brandRow.setAlignment(Pos.CENTER_LEFT);

        importFilesButton.setMaxWidth(Double.MAX_VALUE);
        HBox.setHgrow(importFilesButton, Priority.ALWAYS);
        HBox actions = new HBox(8, playModeBox, importFilesButton, manageButton);
        actions.getStyleClass().add("mobile-action-row");
        actions.setAlignment(Pos.CENTER_LEFT);

        statusLabel = new Label("请选择音频文件");
        statusLabel.getStyleClass().addAll("muted-label", "mobile-status");
        statusLabel.setWrapText(true);
        statusLabel.setMaxWidth(Double.MAX_VALUE);

        VBox topBar = new VBox(6, brandRow, actions, statusLabel);
        topBar.getStyleClass().addAll("top-bar", "mobile-top-bar");
        return topBar;
    }

    /** 创建播放模式选择器并连接设置保存与播放器更新。 */
    private ComboBox<PlayMode> createPlayModeBox() {
        ComboBox<PlayMode> comboBox = new ComboBox<>();
        comboBox.getItems().setAll(PlayMode.ORDER, PlayMode.SHUFFLE, PlayMode.REPEAT_ONE);
        comboBox.getSelectionModel().select(PlayMode.ORDER);
        comboBox.setButtonCell(
                new ListCell<>() {
                    /** 在 JavaFX 复用列表行时绑定当前对象或清空旧内容。 */
                    @Override
                    protected void updateItem(PlayMode mode, boolean empty) {
                        super.updateItem(mode, empty);
                        setText(
                                empty || mode == null
                                        ? null
                                        : switch (mode) {
                                            case ORDER -> "顺序";
                                            case SHUFFLE -> "随机";
                                            case REPEAT_ONE -> "单曲";
                                        });
                    }
                });
        return comboBox;
    }

    /** 创建本地曲库面板，并连接搜索、排序、导入和播放操作。 */
    private void createPlaylistPane() {
        playlistPane =
                new PlaylistPane(
                        filteredTracks,
                        preferences,
                        this::applyTrackFilter,
                        this::sortTracks,
                        track -> {
                            playbackOrder.clear();
                            playTrack(track);
                        },
                        this::insertNext,
                        this::showDetails,
                        this::removeSelectedTrack,
                        !layoutMode.isMobile());
        searchField = playlistPane.searchField();
        sortTypeBox = playlistPane.sortTypeBox();
        sortOrderBox = playlistPane.sortOrderBox();
        playlistView = playlistPane.playlistView();
    }

    /** 创建在线面板并接通搜索、预览与下载协调器。 */
    private void createOnlineDrawer() {
        onlineDrawer =
                new OnlineDrawer(
                        onlineResults,
                        preferences,
                        this::searchOnlineTracks,
                        this::previewOnlineTrack,
                        this::downloadAndPlayOnlineTrack);
        onlineDrawer.setOnExpandedChanged(expanded -> updateOnlineToggleButton());
        onlineResultsView = onlineDrawer.resultsView();
        onlineTasks =
                new DesktopOnlineTasks(
                        onlineMusicSearchService,
                        onlineDrawer,
                        onlineResults,
                        new DesktopOnlineTasks.Callbacks(
                                text -> statusLabel.setText(text),
                                this::closeOnlinePreview,
                                notice -> {
                                    OnlineTrackInfo selected =
                                            onlineResultsView.getSelectionModel().getSelectedItem();
                                    if (!previewingOnlineResult
                                            || selected == null
                                            || !selected.identity()
                                                    .equals(notice.track().identity())) return;
                                    if (notice.event().stage() == DownloadEvent.Stage.FAILED)
                                        previewPane.message("下载失败，可点击重试");
                                    else if (notice.event().stage()
                                            == DownloadEvent.Stage.CANCELLED)
                                        previewPane.message("下载已取消");
                                }));
    }

    /** 组装当前播放歌曲、封面与歌词显示区。 */
    private StackPane createNowPlaying() {
        titleLabel = new Label("未播放歌曲");
        titleLabel.getStyleClass().add("track-title");
        titleLabel.setWrapText(true);
        artistLabel = new Label("导入文件夹或音频文件后双击歌曲播放");
        artistLabel.getStyleClass().add("track-artist");
        artistLabel.setWrapText(true);
        sourceLabel = new Label("歌词来源：暂无");
        sourceLabel.getStyleClass().add("muted-label");
        if (!layoutMode.isMobile()) sourceLabel.setWrapText(true);
        loadingLyrics = new ProgressIndicator();
        loadingLyrics.setMaxSize(18, 18);
        loadingLyrics.setVisible(false);
        loadingLyrics.setManaged(false);

        sourceRow = new HBox(8, sourceLabel, loadingLyrics);
        sourceRow.getStyleClass().add("lyrics-source-row");

        lyricsView = new ListView<>(lyricRows);
        lyricsView.getStyleClass().add("lyrics-view");
        lyricsView.setFocusTraversable(false);
        lyricsView.setMinWidth(0);
        lyricsView.setMinHeight(0);
        if (layoutMode.isMobile()) {
            lyricsView.setCellFactory(
                    v ->
                            new ListCell<>() {
                                /** 在 JavaFX 复用列表行时绑定当前对象或清空旧内容。 */
                                @Override
                                protected void updateItem(String item, boolean empty) {
                                    super.updateItem(item, empty);
                                    setText(empty || item == null ? null : item);
                                    setWrapText(true);
                                    setStyle(
                                            String.format(
                                                    Locale.US,
                                                    "-fx-font-size: %.1fpx;",
                                                    lyricsFontSize));
                                }
                            });
        } else {
            lyricsView.setCellFactory(v -> new LyricRowCell());
            lyricsView.addEventFilter(ScrollEvent.SCROLL, event -> stopLyricScrollAnimation());
            lyricsView
                    .skinProperty()
                    .addListener((obs, oldSkin, newSkin) -> Platform.runLater(this::bindLyricsScrollFade));
            lyricsView.heightProperty().addListener((obs, oldH, newH) -> refreshLyricCellStyles());
            Platform.runLater(this::bindLyricsScrollFade);
        }

        lyricsToolbar = createLyricsToolbar();
        lyricsShell = new StackPane();
        lyricsShell.getStyleClass().add("lyrics-shell");
        lyricsShell.setMinSize(0, 0);
        VBox.setVgrow(lyricsShell, Priority.ALWAYS);
        if (layoutMode.isMobile()) {
            lyricsShell.getChildren().add(lyricsView);
        } else {
            // 工具栏占用真实布局高度。正文按剩余高度滚动，首行永远不会穿到按钮背后。
            lyricsToolbar.setMaxWidth(Region.USE_PREF_SIZE);
            VBox.setMargin(lyricsToolbar, new Insets(4, 6, 0, 0));
            VBox.setVgrow(lyricsView, Priority.ALWAYS);
            VBox column = new VBox(lyricsToolbar, lyricsView);
            column.setMinSize(0, 0);
            column.setAlignment(Pos.TOP_RIGHT);
            lyricsShell.getChildren().add(column);
        }

        lyricsMetaBox = new VBox(8, titleLabel, artistLabel, sourceRow);
        lyricsMetaBox.getStyleClass().add("lyrics-meta");
        if (!layoutMode.isMobile()) {
            playbackContextLabel = new Label("未播放");
            playbackContextLabel.getStyleClass().add("playback-context-label");
            lyricsMetaBox.getChildren().addFirst(playbackContextLabel);
            spectrumVisible = preferences.getBoolean(PREF_SPECTRUM_VISIBLE, true);
            spectrumWaveView = new SpectrumWaveView();
            spectrumWaveView.setVisible(spectrumVisible);
            spectrumWaveView.setManaged(spectrumVisible);
            lyricsMetaBox.getChildren().add(spectrumWaveView);
        }

        artworkImageView = new ImageView();
        artworkImageView.getStyleClass().add("artwork-background");
        artworkImageView.setSmooth(true);
        artworkImageView.setVisible(false);
        artworkDimmer = new Region();
        artworkDimmer.getStyleClass().add("artwork-dimmer");

        VBox nowPlaying;
        if (layoutMode.isMobile()) {
            nowPlaying = new VBox(12, lyricsToolbar, lyricsMetaBox, lyricsShell);
        } else {
            Label artworkPlaceholder = new Label();
            artworkPlaceholder.setGraphic(UiIcons.musicNote(42));
            artworkPlaceholder.setContentDisplay(ContentDisplay.GRAPHIC_ONLY);
            artworkPlaceholder.getStyleClass().add("artwork-placeholder");
            Region artworkSheen = new Region();
            artworkSheen.getStyleClass().add("artwork-sheen");
            artworkSheen.setMouseTransparent(true);
            artworkTile = new StackPane(artworkPlaceholder, artworkImageView, artworkSheen);
            artworkTile.getStyleClass().add("artwork-tile");
            artworkTile.setMinSize(144, 144);
            artworkTile.setPrefSize(144, 144);
            artworkTile.setMaxSize(144, 144);
            artworkTile.setScaleX(0.96);
            artworkTile.setScaleY(0.96);
            artworkImageView.setFitWidth(144);
            artworkImageView.setFitHeight(144);
            artworkImageView.setPreserveRatio(true);
            artworkImageView
                    .visibleProperty()
                    .addListener(
                            (observable, oldValue, visible) ->
                                    artworkPlaceholder.setVisible(!visible));
            artworkImageView
                    .imageProperty()
                    .addListener(
                            (obs, oldImg, newImg) -> {
                                if (newImg != null && !layoutMode.isMobile()) {
                                    playArtworkRevealAnimation();
                                }
                            });
            desktopHero = new HBox(20, artworkTile, lyricsMetaBox);
            desktopHero.getStyleClass().add("desktop-hero");
            desktopHero.setAlignment(Pos.CENTER_LEFT);
            HBox.setHgrow(lyricsMetaBox, Priority.ALWAYS);
            artworkClip = new Rectangle(144, 144);
            artworkClip.setArcWidth(36);
            artworkClip.setArcHeight(36);
            artworkImageView.setClip(artworkClip);
            // 深色主题下封面观感偏暗，轻度提亮让封面保持鲜活。
            artworkImageView.setEffect(new javafx.scene.effect.ColorAdjust(0, 0, 0.12, 0));
            nowPlaying = new VBox(16, desktopHero, lyricsShell);
        }
        nowPlayingContainer = nowPlaying;
        nowPlaying.getStyleClass().add("content-foreground");
        nowPlaying.setPadding(layoutMode.isMobile() ? new Insets(24, 22, 16, 22) : new Insets(24));
        nowPlaying.setMinWidth(0);
        nowPlaying.setMinHeight(0);

        StackPane stack;
        if (layoutMode.isMobile()) {
            stack = new StackPane(artworkImageView, artworkDimmer, nowPlaying);
        } else {
            // 桌面端流体光效已上提至 desktopWindowRoot 全窗铺底，中间舞台保持透明以无缝融合四周磨砂面板。
            stack = new StackPane(nowPlaying);
        }
        stack.getStyleClass().add("content");
        stack.setMinWidth(0);
        stack.setMinHeight(0);
        previewPane = new OnlinePreviewPane(artworkService, this::closeOnlinePreview);
        stack.getChildren().add(previewPane);
        contentPane = stack;
        VBox.setVgrow(contentPane, Priority.ALWAYS);
        if (layoutMode.isMobile()) {
            applyAmbientGlow(DominantColorExtractor.extractPalette(null));
            artworkImageView.setPreserveRatio(false);
            artworkImageView.fitWidthProperty().bind(stack.widthProperty());
            artworkImageView.fitHeightProperty().bind(stack.heightProperty());
        }
        showLyrics(Lyrics.empty("导入歌曲后开始播放"));
        applyPureLyricsMode();
        return stack;
    }

    /** 创建桌面端全窗共享的五色软边流体氛围层（不使用 GaussianBlur 也不绑定色团宽高）。 */
    private StackPane createDesktopAmbientLayer() {
        StackPane blobHost = new StackPane();
        blobHost.setMouseTransparent(true);
        blobHost.setOpacity(0.62);
        // 注意：不要给 blobHost 挂 GaussianBlur——实测 Media 播放器初始化后其缓存纹理
        // 失效会导致整个色团层停止渲染（播放后背景全黑）。色团本身是软边径向渐变，
        // 叠加后视觉上已等效预模糊，无需真实模糊滤镜。
        // 色团尺寸也不能绑定到 blobHost 的宽高：StackPane 的期望尺寸来自子节点，
        // 反向绑定会形成循环布局，重新布局时尺寸爆炸成无穷大、色团整体消失。
        glowBlobs = new java.util.ArrayList<>();
        for (int i = 0; i < BLOB_CX.length; i++) {
            Region blob = new Region();
            blob.setMouseTransparent(true);
            blob.setScaleX(1.4);
            blob.setScaleY(1.4);
            blobHost.getChildren().add(blob);
            glowBlobs.add(blob);
        }
        return blobHost;
    }

    /** 创建歌词刷新、锁定、字号及纯歌词模式控件。 */
    private HBox createLyricsToolbar() {
        lyricsLockButton = createLyricsToolButton("🔒", "锁定歌词滚动", this::toggleLyricsLock);
        Button zoomInButton = createLyricsToolButton("A⁺", "放大字体", () -> changeLyricsFontSize(1.5));
        Button zoomOutButton = createLyricsToolButton("A⁻", "缩小字体", () -> changeLyricsFontSize(-1.5));
        pureLyricsButton = createLyricsToolButton("⤢", "纯歌词模式", this::togglePureLyricsMode);
        Button selectLyricsButton =
                createLyricsToolButton("选词", "选择歌词版本（多语言/多版本）", this::openLyricsPicker);
        Button reloadLyricsButton =
                createLyricsToolButton(
                        "⟳",
                        "重新获取联网歌词",
                        () -> {
                            if (currentTrack != null) loadLyrics(currentTrack, true);
                        });
        if (!layoutMode.isMobile()) {
            spectrumToggleButton =
                    createLyricsToolButton("", "显示 / 隐藏声波律动", this::toggleSpectrumWave);
            setGraphicOnly(lyricsLockButton, UiIcons.unlock(13), "锁定歌词滚动");
            setGraphicOnly(zoomInButton, UiIcons.zoomIn(14), "放大字体");
            setGraphicOnly(zoomOutButton, UiIcons.zoomOut(14), "缩小字体");
            setGraphicOnly(pureLyricsButton, UiIcons.expand(14), "沉浸模式");
            setGraphicOnly(selectLyricsButton, UiIcons.lyricsPicker(14), "选择歌词版本");
            setGraphicOnly(reloadLyricsButton, UiIcons.reload(14), "重新获取联网歌词");
            setGraphicOnly(spectrumToggleButton, UiIcons.waveform(14), "显示 / 隐藏声波律动");
        }

        Region spacer = new Region();
        HBox.setHgrow(spacer, Priority.ALWAYS);

        HBox toolbar =
                layoutMode.isMobile()
                        ? new HBox(
                                8,
                                lyricsLockButton,
                                zoomInButton,
                                zoomOutButton,
                                pureLyricsButton,
                                selectLyricsButton,
                                spacer)
                        : new HBox(
                                8,
                                selectLyricsButton,
                                reloadLyricsButton,
                                spectrumToggleButton,
                                lyricsLockButton,
                                zoomInButton,
                                zoomOutButton,
                                pureLyricsButton);
        toolbar.getStyleClass().add("lyrics-toolbar");
        updateLyricsToolbarState();
        return toolbar;
    }

    private static void setGraphicOnly(
            Button button, javafx.scene.Node graphic, String accessibleText) {
        button.setText(null);
        button.setGraphic(graphic);
        button.setContentDisplay(ContentDisplay.GRAPHIC_ONLY);
        button.setAccessibleText(accessibleText);
    }

    /** 创建具有统一样式和操作回调的歌词工具按钮。 */
    private Button createLyricsToolButton(String text, String tooltipText, Runnable action) {
        Button button = new Button(text);
        button.getStyleClass().add("toolbar-button");
        if (tooltipText != null) {
            button.setTooltip(new Tooltip(tooltipText));
        }
        button.setFocusTraversable(!layoutMode.isMobile());
        button.setOnAction(e -> action.run());
        return button;
    }

    /** 切换歌词自动滚动锁定状态并保存设置。 */
    private void toggleLyricsLock() {
        lyricsAutoScrollLocked = !lyricsAutoScrollLocked;
        updateLyricsToolbarState();
        if (!lyricsAutoScrollLocked && mediaPlayer != null) {
            updateHighlightedLyric(mediaPlayer.getCurrentTime());
        }
    }

    /** 在约定上下限内调整歌词字号并刷新界面。 */
    private void changeLyricsFontSize(double delta) {
        lyricsFontSize = clamp(lyricsFontSize + delta, MIN_LYRICS_FONT_SIZE, MAX_LYRICS_FONT_SIZE);
        refreshLyricCellStyles();
        if (lyricsView != null) lyricsView.refresh();
    }

    /** 切换桌面声波条显示状态并持久化设置。 */
    private void toggleSpectrumWave() {
        spectrumVisible = !spectrumVisible;
        preferences.putBoolean(PREF_SPECTRUM_VISIBLE, spectrumVisible);
        if (spectrumWaveView != null) {
            spectrumWaveView.setVisible(spectrumVisible);
            spectrumWaveView.setManaged(spectrumVisible);
        }
        updateLyricsToolbarState();
    }

    /** 切换纯歌词 / 桌面全窗口沉浸模式，并播放平滑过渡动画。 */
    private void togglePureLyricsMode() {
        pureLyricsMode = !pureLyricsMode;
        applyPureLyricsMode();
        updateLyricsToolbarState();
        if (!layoutMode.isMobile() && nowPlayingContainer != null && nowPlayingContainer.getScene() != null) {
            nowPlayingContainer.setOpacity(0.65);
            FadeTransition fade = new FadeTransition(Duration.millis(240), nowPlayingContainer);
            fade.setFromValue(0.65);
            fade.setToValue(1.0);
            fade.setInterpolator(Interpolator.EASE_OUT);
            fade.play();
            if (pureLyricsMode && toastOverlay != null) {
                toastOverlay.show("已进入沉浸模式（按 ESC 退出）", false);
            }
        }
    }

    /** 只在可用高度确实改变时重设封面，避免调整尺寸导致重复解码。 */
    private void resizeImmersiveCover() {
        if (!pureLyricsMode || immersiveLeftPane.getHeight() <= 0) return;
        double available = immersiveLeftPane.getHeight() - lyricsMetaBox.getHeight()
                - immersiveLeftPane.getInsets().getTop() - immersiveLeftPane.getInsets().getBottom()
                - immersiveLeftPane.getSpacing() - 6;
        double size = clamp(Math.floor(available), 72, 268);
        if (size != artworkImageView.getFitWidth()) setDesktopArtworkSize(size, Math.min(44, size / 4));
    }

    /** 根据当前模式更新布局：移动端保持纯歌词，桌面端切换为 Apple Music 全窗口双栏沉浸舞台。 */
    private void applyPureLyricsMode() {
        if (layoutMode.isMobile()) {
            if (lyricsMetaBox != null) {
                lyricsMetaBox.setVisible(!pureLyricsMode);
                lyricsMetaBox.setManaged(!pureLyricsMode);
            }
            if (artworkDimmer != null) {
                artworkDimmer.setOpacity(pureLyricsMode ? 0.48 : 1.0);
            }
            if (artworkImageView != null) {
                artworkImageView.setOpacity(pureLyricsMode ? 0.16 : 0.34);
            }
            if (lyricsShell != null) {
                StackPane.setMargin(
                        lyricsShell, pureLyricsMode ? new Insets(2, 0, 0, 0) : Insets.EMPTY);
            }
            return;
        }

        if (nowPlayingContainer == null || artworkTile == null || lyricsMetaBox == null) {
            return;
        }
        if (pureLyricsMode) {
            setDesktopArtworkSize(168, 44);
            lyricsMetaBox.setAlignment(Pos.CENTER);
            titleLabel.setAlignment(Pos.CENTER);
            artistLabel.setAlignment(Pos.CENTER);
            sourceRow.setAlignment(Pos.CENTER);
            if (playbackContextLabel != null) playbackContextLabel.setAlignment(Pos.CENTER);
            if (spectrumWaveView != null) spectrumWaveView.setCentered(true);

            if (immersiveLeftPane == null) {
                immersiveLeftPane = new VBox(14);
                immersiveLeftPane.setMinHeight(0);
                // 采用实际内容高度，兼顾长标题换行和小窗口；底部控制栏另外占一行。
                immersiveLeftPane.heightProperty().addListener(observable -> resizeImmersiveCover());
                lyricsMetaBox.heightProperty().addListener(observable -> resizeImmersiveCover());
                immersiveLeftPane.getStyleClass().add("immersive-left-pane");
                immersiveLeftPane.setAlignment(Pos.CENTER);
                immersiveLeftPane.setMinWidth(280);
                immersiveLeftPane.setPrefWidth(360);
                immersiveLeftPane.setMaxWidth(420);
            }
            if (immersiveStage == null) {
                immersiveStage = new HBox(48);
                immersiveStage.getStyleClass().add("immersive-stage");
                immersiveStage.setMinHeight(0);
                immersiveStage.setAlignment(Pos.CENTER);
                VBox.setVgrow(immersiveStage, Priority.ALWAYS);
            }
            if (desktopHero != null) desktopHero.getChildren().clear();
            immersiveLeftPane.getChildren().setAll(artworkTile, lyricsMetaBox);
            immersiveStage.getChildren().setAll(immersiveLeftPane, lyricsShell);
            HBox.setHgrow(lyricsShell, Priority.ALWAYS);
            nowPlayingContainer.getChildren().setAll(immersiveStage);
            nowPlayingContainer.setPadding(new Insets(18, 48, 14, 48));
            Platform.runLater(this::resizeImmersiveCover);

            if (centerSlot != null && immersiveOverlay != null && contentPane != null) {
                centerSlot.getChildren().remove(contentPane);
                if (playbackControls != null && normalControlsHost != null && immersiveDockHost != null) {
                    normalControlsHost.getChildren().remove(playbackControls);
                    playbackControls.setMaxWidth(1160);
                    immersiveDockHost.getChildren().setAll(playbackControls);
                    normalControlsHost.setVisible(false);
                    normalControlsHost.setManaged(false);
                    immersiveOverlay.getChildren().setAll(contentPane, immersiveDockHost);
                } else {
                    immersiveOverlay.getChildren().setAll(contentPane);
                }
                immersiveOverlay.setVisible(true);
                immersiveOverlay.setManaged(true);
                if (mainSplitPane != null) {
                    mainSplitPane.setVisible(false);
                    mainSplitPane.setManaged(false);
                }
                if (desktopTopBar != null) {
                    desktopTopBar.setVisible(false);
                    desktopTopBar.setManaged(false);
                }
                if (desktopWindowRoot != null
                        && !desktopWindowRoot.getStyleClass().contains("immersive-mode")) {
                    desktopWindowRoot.getStyleClass().add("immersive-mode");
                }
                if (contentClip != null) {
                    contentClip.setArcWidth(0);
                    contentClip.setArcHeight(0);
                }
            }
        } else {
            setDesktopArtworkSize(144, 36);
            lyricsMetaBox.setAlignment(Pos.CENTER_LEFT);
            titleLabel.setAlignment(Pos.CENTER_LEFT);
            artistLabel.setAlignment(Pos.CENTER_LEFT);
            sourceRow.setAlignment(Pos.CENTER_LEFT);
            if (playbackContextLabel != null) playbackContextLabel.setAlignment(Pos.CENTER_LEFT);
            if (spectrumWaveView != null) spectrumWaveView.setCentered(false);

            if (immersiveLeftPane != null) immersiveLeftPane.getChildren().clear();
            if (immersiveStage != null) immersiveStage.getChildren().clear();
            if (desktopHero != null) {
                desktopHero.getChildren().setAll(artworkTile, lyricsMetaBox);
            }
            nowPlayingContainer.getChildren().setAll(desktopHero, lyricsShell);
            nowPlayingContainer.setPadding(new Insets(24));

            if (centerSlot != null && immersiveOverlay != null && contentPane != null) {
                if (immersiveDockHost != null) {
                    immersiveOverlay.getChildren().remove(immersiveDockHost);
                }
                immersiveOverlay.getChildren().remove(contentPane);
                immersiveOverlay.setVisible(false);
                immersiveOverlay.setManaged(false);
                if (!centerSlot.getChildren().contains(contentPane)) {
                    centerSlot.getChildren().setAll(contentPane);
                }
                if (playbackControls != null && normalControlsHost != null && immersiveDockHost != null) {
                    immersiveDockHost.getChildren().remove(playbackControls);
                    playbackControls.setMaxWidth(Double.MAX_VALUE);
                    normalControlsHost.getChildren().setAll(playbackControls);
                    normalControlsHost.setVisible(true);
                    normalControlsHost.setManaged(true);
                }
                if (mainSplitPane != null) {
                    mainSplitPane.setVisible(true);
                    mainSplitPane.setManaged(true);
                }
                if (desktopTopBar != null) {
                    desktopTopBar.setVisible(true);
                    desktopTopBar.setManaged(true);
                }
                if (desktopWindowRoot != null) {
                    desktopWindowRoot.getStyleClass().remove("immersive-mode");
                }
                if (contentClip != null) {
                    contentClip.setArcWidth(20);
                    contentClip.setArcHeight(20);
                }
            }
        }
        refreshLyricCellStyles();
    }

    private void setDesktopArtworkSize(double size, double arc) {
        if (artworkTile != null) {
            artworkTile.setMinSize(size, size);
            artworkTile.setPrefSize(size, size);
            artworkTile.setMaxSize(size, size);
        }
        if (artworkImageView != null) {
            artworkImageView.setFitWidth(size);
            artworkImageView.setFitHeight(size);
        }
        if (artworkClip != null) {
            artworkClip.setWidth(size);
            artworkClip.setHeight(size);
            artworkClip.setArcWidth(arc);
            artworkClip.setArcHeight(arc);
        }
    }

    /** 把当前歌词设置同步到工具栏按钮状态。 */
    private void updateLyricsToolbarState() {
        toggleToolbarButtonState(lyricsLockButton, lyricsAutoScrollLocked);
        toggleToolbarButtonState(pureLyricsButton, pureLyricsMode);
        toggleToolbarButtonState(spectrumToggleButton, spectrumVisible);
        if (lyricsLockButton != null) {
            if (layoutMode.isMobile()) {
                lyricsLockButton.setText(lyricsAutoScrollLocked ? "🔒" : "🔓");
            } else {
                lyricsLockButton.setGraphic(
                        lyricsAutoScrollLocked ? UiIcons.lock(13) : UiIcons.unlock(13));
            }
            lyricsLockButton.setTooltip(new Tooltip(lyricsAutoScrollLocked ? "已锁定歌词滚动" : "自动滚动已开启"));
        }
        if (pureLyricsButton != null && !layoutMode.isMobile()) {
            pureLyricsButton.setGraphic(
                    pureLyricsMode ? UiIcons.collapse(14) : UiIcons.expand(14));
            pureLyricsButton.setTooltip(
                    new Tooltip(pureLyricsMode ? "退出沉浸模式 (ESC)" : "全屏沉浸模式"));
        }
    }

    /** 按启用状态切换工具按钮的样式与选择标记。 */
    private static void toggleToolbarButtonState(Button button, boolean active) {
        if (button == null) return;
        if (active) {
            if (!button.getStyleClass().contains("toolbar-button-active")) {
                button.getStyleClass().add("toolbar-button-active");
            }
        } else {
            button.getStyleClass().remove("toolbar-button-active");
        }
    }

    /** 创建底部播放控制栏并连接播放、进度与音量操作。 */
    private PlaybackControls createControls() {
        playbackControls =
                new PlaybackControls(
                        tracks,
                        this::previousTrack,
                        this::togglePlayPause,
                        () -> nextTrack(true),
                        this::seekToProgress,
                        sound::volume,
                        layoutMode.isMobile(),
                        playModeBox);
        progressSlider = playbackControls.progressSlider();
        volumeSlider = playbackControls.volumeSlider();
        timeLabel = playbackControls.timeLabel();
        if (artworkImageView != null) {
            artworkImageView
                    .imageProperty()
                    .addListener(
                            (obs, oldImg, newImg) -> {
                                if (playbackControls != null) {
                                    playbackControls.setArtwork(newImg);
                                }
                            });
        }
        return playbackControls;
    }

    /** 打开文件夹或音频选择器，再交给后台曲库控制器读取。 */
    private void importFolder(Stage stage) {
        DirectoryChooser c = new DirectoryChooser();
        c.setTitle("选择歌曲文件夹");
        Path dp = Path.of(System.getProperty("user.home"), "Music");
        if (Files.isDirectory(dp)) c.setInitialDirectory(dp.toFile());
        var dir = c.showDialog(stage);
        if (dir == null) return;
        statusLabel.setText("正在扫描文件夹...");
        libraryController
                .scanFolder(trackLibrary, dir.toPath())
                .whenComplete(
                        (imported, error) ->
                                Platform.runLater(
                                        () -> {
                                            if (closing) return;
                                            if (error != null) {
                                                statusLabel.setText("导入失败：" + error.getMessage());
                                                return;
                                            }
                                            addImportedTracks(imported, "文件夹");
                                        }));
    }

    /** 打开文件夹或音频选择器，再交给后台曲库控制器读取。 */
    private void importFiles(Stage stage) {
        FileChooser c = new FileChooser();
        c.setTitle("选择音频文件");
        c.getExtensionFilters()
                .add(
                        new FileChooser.ExtensionFilter(
                                "音频文件", "*.mp3", "*.m4a", "*.aac", "*.wav", "*.aif", "*.aiff"));
        List<java.io.File> files = c.showOpenMultipleDialog(stage);
        if (files == null || files.isEmpty()) return;
        libraryController
                .fromFiles(trackLibrary, files.stream().map(java.io.File::toPath).toList())
                .whenComplete(
                        (imported, error) ->
                                Platform.runLater(
                                        () -> {
                                            if (closing) return;
                                            if (error != null) {
                                                statusLabel.setText("导入失败：" + error.getMessage());
                                                return;
                                            }
                                            addImportedTracks(imported, "音频文件");
                                        }));
    }

    /** 合并待导入歌曲并持久化，保存成功后才更新可播放列表。 */
    private void addImportedTracks(List<Track> imported, String source) {
        if (imported == null || imported.isEmpty()) {
            statusLabel.setText("没有找到可导入的" + source);
            return;
        }
        var existing = new java.util.ArrayList<>(tracks);
        existing.addAll(pendingImports);
        var result = trackLibrary.mergeUnique(existing, imported);
        List<Track> added = result.addedTracks();
        if (added.isEmpty()) {
            statusLabel.setText("歌曲已经在曲库或导入任务中");
            return;
        }
        pendingImports.addAll(added);
        libraryController
                .save(database, added)
                .whenComplete(
                        (ignored, error) ->
                                Platform.runLater(
                                        () -> {
                                            pendingImports.removeAll(added);
                                            if (closing) return;
                                            if (error != null) {
                                                statusLabel.setText("保存曲库失败：" + error.getMessage());
                                                return;
                                            }
                                            tracks.addAll(added);
                                            sortTracks();
                                            applyTrackFilter(
                                                    searchField == null
                                                            ? ""
                                                            : searchField.getText());
                                            playlistView.getSelectionModel().select(added.get(0));
                                            statusLabel.setText("已新增 " + added.size() + " 首");
                                            if (currentTrack == null) playTrack(added.get(0));
                                        }));
    }

    /** 后台恢复有效歌曲，并与当前界面已有曲库去重合并。 */
    private void restoreSavedTracks() {
        libraryController
                .restore(database, trackLibrary)
                .whenComplete(
                        (saved, error) ->
                                Platform.runLater(
                                        () -> {
                                            if (closing) return;
                                            if (error != null) {
                                                statusLabel.setText("读取曲库失败：" + error.getMessage());
                                                return;
                                            }
                                            if (!saved.isEmpty()) {
                                                tracks.addAll(
                                                        trackLibrary
                                                                .mergeUnique(tracks, saved)
                                                                .addedTracks());
                                                sortTracks();
                                                // sortTracks 使用当前关键词重建快照，交给 displayFilteredTracks 恢复选择。
                                                statusLabel.setText(
                                                        "已恢复 " + tracks.size() + " 首歌曲");
                                            }
                                        }));
    }

    /** 把最新搜索文字交给本地搜索协调器。 */
    private void applyTrackFilter(String q) {
        localSearch.search(q);
    }

    /** 应用新的搜索结果，保留有效选择或当前播放歌曲。 */
    private void displayFilteredTracks(List<Track> values) {
        if (closing) return;
        Track selected =
                playlistView == null ? null : playlistView.getSelectionModel().getSelectedItem();
        filteredTracks.setAll(values);
        if (playlistView == null) return;
        if (selected != null && filteredTracks.contains(selected))
            playlistView.getSelectionModel().select(selected);
        else if (currentTrack != null && filteredTracks.contains(currentTrack))
            playlistView.getSelectionModel().select(currentTrack);
        else if (!filteredTracks.isEmpty()) playlistView.getSelectionModel().select(0);
    }

    /** 手动切歌会退出预览，自动连播则保留用户正在阅读的在线歌词和下载意图。 */
    private void playTrack(int idx) {
        closeOnlinePreview();
        playQueueEntry(idx);
    }

    private void playQueueEntry(int idx) {
        var queue = playbackQueue();
        if (idx >= 0 && idx < queue.size()) {
            if (!playbackOrder.isEmpty()) savedPlaybackIndex = idx;
            startPlayback(queue.get(idx));
        }
    }

    private void playTrack(Track track) {
        closeOnlinePreview();
        startPlayback(track);
    }

    /** 准备音频、歌词和封面。预览面板单独展示，后台切歌只更新正在播放的内容。 */
    private void startPlayback(Track track) {
        int idx = tracks.indexOf(track);
        if (idx < 0) return;
        if (!playbackOrder.isEmpty()) {
            if (!playbackOrder.contains(track)) {
                playbackOrder.clear();
                savedPlaybackIndex = -1;
            } else if (savedPlaybackIndex < 0
                    || savedPlaybackIndex >= playbackOrder.size()
                    || playbackOrder.get(savedPlaybackIndex) != track)
                savedPlaybackIndex = playbackOrder.indexOf(track);
        }
        disposePlayer();
        sleepPaused = false;
        currentTrack = track;
        lyricDelayMillis = preferences.getInt(lyricDelayKey(track), 0);
        if (playbackContextLabel != null) playbackContextLabel.setText("正在播放");
        updatePlaybackVisualState(false);
        if (mobileViews != null) {
            mobileViews.select(MobileViewSwitcher.Section.NOW_PLAYING);
        }
        if (filteredTracks.contains(track)) {
            playlistView.getSelectionModel().select(track);
            playlistView.scrollTo(track);
        }
        playlistPane.setCurrentTrack(track);
        refreshQueue(currentTrackIndex());
        titleLabel.setText(currentTrack.title());
        artistLabel.setText(currentTrack.artist());
        playbackControls.setTrackInfo(currentTrack.title(), currentTrack.artist());
        playbackControls.setQualityBadge(null, false);
        progressSlider.setValue(0);
        timeLabel.setText("00:00 / 00:00");
        showArtwork(null);
        showLyrics(Lyrics.empty("正在准备歌词..."));
        long request = playbackRequestId;
        CompletableFuture.supplyAsync(
                        () -> {
                            var resolved = playbackFileResolver.resolve(track.path());
                            if (audioFileInspector.detect(resolved.path()) == AudioFormat.RAW_AAC) {
                                resolved.close();
                                throw new IllegalStateException("JavaFX 无法稳定播放原始 AAC 音频");
                            }
                            return resolved;
                        },
                        libraryExecutor)
                .whenComplete(
                        (resolution, error) ->
                                Platform.runLater(
                                        () -> {
                                            if (closing
                                                    || request != playbackRequestId
                                                    || currentTrack != track) {
                                                if (resolution != null) resolution.close();
                                                return;
                                            }
                                            if (error != null) {
                                                showPlayerError(error);
                                                return;
                                            }
                                            if (resolution.correctedExtension())
                                                statusLabel.setText("已按实际音频格式准备播放");
                                            playbackResolution = resolution;
                                            applyPlaybackQualityBadge(track, resolution.path());
                                            createPlayer(track, resolution.path(), request);
                                        }));
    }

    /** 为解析后的音频创建 JavaFX 播放器，只允许当前请求接管播放状态。 */
    private void createPlayer(Track track, Path playbackPath, long request) {
        try {
            Media media = new Media(playbackPath.toUri().toString());
            MediaPlayer created = new MediaPlayer(media);
            mediaPlayer = created;
            sound.attach(created, volumeSlider.getValue());
            created.setAudioSpectrumInterval(0.033);
            created.setAudioSpectrumNumBands(48);
            created.setAudioSpectrumThreshold(-72);
            created.setAudioSpectrumListener(
                    (timestamp, duration, magnitudes, phases) -> {
                        if (mediaPlayer != created || closing || !isPlaybackActive) return;
                        sound.measure(magnitudes);
                        if (layoutMode.isMobile() || motion == 2 || primaryStage.isIconified()
                                || !primaryStage.isShowing()) return;
                        smoothedAudioEnergy =
                                AudioSpectrumAnalyzer.smoothEnergy(
                                        smoothedAudioEnergy, magnitudes, -72f);
                        if (artworkGlowEffect != null) {
                            artworkGlowEffect.setRadius(34.0 + smoothedAudioEnergy * 24.0);
                            artworkGlowEffect.setColor(
                                    Color.color(
                                            currentAccentColor.getRed(),
                                            currentAccentColor.getGreen(),
                                            currentAccentColor.getBlue(),
                                            Math.min(1.0, 0.56 + smoothedAudioEnergy * 0.28)));
                        }
                        if (playbackControls != null) {
                            playbackControls.setAudioEnergy(smoothedAudioEnergy);
                        }
                        if (playlistPane != null) {
                            playlistPane.setAudioEnergy(smoothedAudioEnergy);
                        }
                        if (spectrumWaveView != null && spectrumVisible) {
                            spectrumWaveView.updateSpectrum(magnitudes, -72f);
                        }
                    });
            created.currentTimeProperty()
                    .addListener(
                            (o, ot, nt) -> {
                                if (mediaPlayer == created) updatePlaybackProgress(nt);
                            });
            created.setOnReady(
                    () -> {
                        if (mediaPlayer != created || closing || currentTrack != track) return;
                        updateMetadata(media);
                        updateDurationLabel();
                        loadLyrics(track, false);
                        if (!sleepPaused) created.play();
                    });
            created.setOnPlaying(
                    () -> {
                        if (mediaPlayer == created) {
                            sound.playing(true);
                            updatePlaybackVisualState(true);
                        }
                    });
            created.setOnPaused(
                    () -> {
                        if (mediaPlayer == created) {
                            sound.playing(false);
                            updatePlaybackVisualState(false);
                        }
                    });
            created.setOnStopped(
                    () -> {
                        if (mediaPlayer == created) {
                            sound.playing(false);
                            updatePlaybackVisualState(false);
                        }
                    });
            created.setOnEndOfMedia(
                    () -> {
                        if (mediaPlayer == created) handleEndOfMedia();
                    });
            created.setOnError(
                    () -> {
                        if (mediaPlayer == created) showPlayerError(created.getError());
                    });
            media.setOnError(
                    () -> {
                        if (mediaPlayer == created) showPlayerError(media.getError());
                    });
        } catch (MediaException error) {
            disposePlayer();
            showPlayerError(error);
        }
    }

    /** 使用有效的音频标签或在线信息更新歌曲标题与歌手。 */
    private void updateMetadata(Media media) {
        String t = valueAsString(media.getMetadata().get("title")),
                a = valueAsString(media.getMetadata().get("artist"));
        // 播放就绪即用内嵌封面立即显示并驱动流光，不必等歌词查询返回联网封面。
        if (media.getMetadata().get("image") instanceof javafx.scene.image.Image embedded
                && !embedded.isError()) {
            showEmbeddedArtwork(embedded);
        }
        String oldTitle = currentTrack.title(), oldArtist = currentTrack.artist();
        currentTrack.updateMetadata(t, a);
        titleLabel.setText(currentTrack.title());
        artistLabel.setText(currentTrack.artist());
        playbackControls.setTrackInfo(currentTrack.title(), currentTrack.artist());
        playlistView.refresh();
        if (!Objects.equals(oldTitle, currentTrack.title())
                || !Objects.equals(oldArtist, currentTrack.artist())) sortTracks();
        Track snapshot = new Track(currentTrack.path());
        snapshot.updateMetadata(currentTrack.title(), currentTrack.artist());
        var duration = mediaPlayer == null ? null : javaDuration(mediaPlayer.getTotalDuration());
        CompletableFuture.runAsync(() -> database.saveTrack(snapshot, duration), libraryExecutor)
                .whenComplete(
                        (ignored, error) -> {
                            if (error != null && !closing)
                                Platform.runLater(() -> statusLabel.setText("歌曲信息保存失败"));
                        });
    }

    /** 为显示或字段读取提取安全的字符串值。 */
    private static String valueAsString(Object v) {
        return v instanceof String s ? s : null;
    }

    /** 立即显示音频内嵌封面，并异步取色刷新环境流光；联网封面加载成功后会自然覆盖它。 */
    private void showEmbeddedArtwork(javafx.scene.image.Image embedded) {
        if (artworkImageView == null || closing) return;
        artworkImageView.setImage(embedded);
        artworkImageView.setVisible(true);
        CompletableFuture.supplyAsync(
                () -> DominantColorExtractor.extractPalette(embedded), libraryExecutor)
                .thenAccept(
                        color ->
                                Platform.runLater(
                                        () -> {
                                            if (!closing) applyAmbientGlow(color);
                                        }));
    }

    // ========== 在线搜索结果：双击爬虫下载到本地再播放 ==========

    /** 下载并登记在线歌曲，完成后按当前操作决定是否自动播放。 */
    private void downloadAndPlayOnlineTrack(OnlineTrackInfo info) {
        if (info == null) return;
        if (onlineTasks.cancelDownload(info)) return;
        downloadSettingsDialog.resolve(
                primaryStage,
                directory -> beginDownloadAndPlay(info, directory, ++onlinePreviewRequestId));
    }

    /** 已确认可写目标后才调整播放；每次任务使用捕获的目录和请求编号。 */
    private void beginDownloadAndPlay(OnlineTrackInfo info, Path directory, long reqId) {
        if (closing) return;
        if (reqId == onlinePreviewRequestId) {
            // 下载期间让当前歌曲继续播放，只有文件成功入库后才切换。

            if (info.canAttemptDownload()) {
                statusLabel.setText("正在爬取下载：" + info.title());
            } else {
                // 受限歌曲不再直接拒绝，交给 MusicCrawler 自动换源到其他可用来源。
                statusLabel.setText("正在换源下载：" + info.title() + "（" + info.availabilityText() + "）");
            }
            if (previewingOnlineResult) previewPane.message("正在下载 " + info.title() + "…");
        }

        onlineTasks.download(
                info,
                directory,
                path ->
                        CompletableFuture.supplyAsync(
                                () -> {
                                    Track downloaded = new Track(path);
                                    database.saveTracks(List.of(downloaded));
                                    trackLibrary.primeCreationTimes(List.of(downloaded));
                                    return path;
                                },
                                libraryExecutor),
                downloadedPath -> {
                    if (closing) return;
                    boolean autoPlay = reqId == onlinePreviewRequestId;
                    Track newTrack = new Track(downloadedPath);
                    TrackLibraryService.ImportResult result =
                            trackLibrary.mergeUnique(tracks, List.of(newTrack));
                    if (result.addedTracks().isEmpty()) {
                        statusLabel.setText("已在歌单中：" + info.title());
                        Track et =
                                tracks.stream()
                                        .filter(
                                                t ->
                                                        t.path()
                                                                .toAbsolutePath()
                                                                .normalize()
                                                                .toString()
                                                                .equals(
                                                                        downloadedPath
                                                                                .toAbsolutePath()
                                                                                .normalize()
                                                                                .toString()))
                                        .findFirst()
                                        .orElse(newTrack);
                        if (autoPlay) playTrack(et);
                        return;
                    }

                    tracks.add(newTrack);

                    sortTracks();
                    statusLabel.setText("爬取下载完成：" + info.title());
                    if (autoPlay) playTrack(newTrack);
                });
    }

    // ========== 共享播放控制 ==========

    /** 在播放与暂停之间切换；尚无播放器时从有效选择开始播放。 */
    private void togglePlayPause() {
        sleepPaused = false;
        if (mediaPlayer == null && sound.hasTail()) {
            pauseForSleep();
            return;
        }
        if (mediaPlayer == null) {
            Track sel = playlistView.getSelectionModel().getSelectedItem();
            if (sel != null) playTrack(sel);
            else if (!tracks.isEmpty()) playTrack(0);
            return;
        }
        if (mediaPlayer.getStatus() == MediaPlayer.Status.PLAYING) mediaPlayer.pause();
        else mediaPlayer.play();
    }

    /** 按当前队列和播放模式选择上一首或下一首。 */
    private void previousTrack() {
        if (tracks.isEmpty()) return;
        int cur = currentTrackIndex();
        playTrack(cur <= 0 ? playbackQueue().size() - 1 : cur - 1);
    }

    /** 按当前队列和播放模式选择上一首或下一首。 */
    private void nextTrack(boolean manual) {
        if (tracks.isEmpty()) return;
        PlayMode m = playModeBox.getValue();
        if (m == PlayMode.REPEAT_ONE && !manual) {
            replayCurrent();
            return;
        }
        if (manual) closeOnlinePreview();
        playQueueEntry(
                switch (m) {
                    case SHUFFLE -> randomIndex();
                    case ORDER, REPEAT_ONE ->
                            nextOrderedIndex(currentTrackIndex(), playbackQueue().size());
                });
    }

    /** 计算顺序模式下一首的队列索引，末曲后回到第一首。 */
    static int nextOrderedIndex(int currentIndex, int trackCount) {
        if (trackCount <= 0) throw new IllegalArgumentException("trackCount must be positive");
        return app.musicplayer.playlist.QueueOrder.relative(currentIndex, 1, trackCount);
    }

    /** 随机选择不同于当前歌曲的队列位置，单曲队列保留唯一位置。 */
    private int randomIndex() {
        int size = playbackQueue().size();
        if (size <= 1) return 0;
        int c = currentTrackIndex(), n;
        do {
            n = random.nextInt(size);
        } while (n == c);
        return n;
    }

    /** 在自然播放结束时按当前播放模式继续。 */
    private void handleEndOfMedia() {
        if (sound.stopAtEnd() || sleepPaused) {
            sound.setSleep(0, null);
            mediaPlayer.stop();
            statusLabel.setText("本曲已结束，定时播放已停止");
            return;
        }
        nextTrack(false);
    }

    /** 定时暂停也覆盖切歌过程中尚未就绪的播放器。 */
    private void pauseForSleep() {
        sleepPaused = true;
        sound.finishTail();
        if (mediaPlayer != null) mediaPlayer.pause();
        statusLabel.setText("已暂停播放");
    }

    /** 取得当前歌曲在播放队列中的位置，必要时使用有效选择作为起点。 */
    private int currentTrackIndex() {
        if (!playbackOrder.isEmpty()
                && savedPlaybackIndex >= 0
                && savedPlaybackIndex < playbackOrder.size()
                && playbackOrder.get(savedPlaybackIndex) == currentTrack) return savedPlaybackIndex;
        int i = currentTrack == null ? -1 : playbackQueue().indexOf(currentTrack);
        if (i >= 0) return i;
        Track s = playlistView.getSelectionModel().getSelectedItem();
        return s == null ? -1 : playbackQueue().indexOf(s);
    }

    /** 将当前音频回到起点并开始播放。 */
    private void replayCurrent() {
        if (mediaPlayer != null) {
            mediaPlayer.seek(Duration.ZERO);
            mediaPlayer.play();
        }
    }

    /** 把进度滑块换算为音频时间，跳转播放器及歌词时间轴。 */
    private void seekToProgress() {
        if (mediaPlayer == null || mediaPlayer.getTotalDuration() == null) return;
        Duration t = mediaPlayer.getTotalDuration();
        if (t.greaterThan(Duration.ZERO)) {
            Duration target = t.multiply(progressSlider.getValue());
            sound.finishTail();
            mediaPlayer.seek(target);
            highlightLyric(lyricTimeline.seek(Math.round(target.toMillis()) - lyricDelayMillis));
        }
    }

    /** 刷新播放进度与歌词；拖动进度时避免覆盖用户选择。 */
    private void updatePlaybackProgress(Duration ct) {
        if (mediaPlayer == null) return;
        Duration t = mediaPlayer.getTotalDuration();
        if (t != null && t.greaterThan(Duration.ZERO) && !playbackControls.isSeeking()) {
            progressSlider.setValue(ct.toMillis() / t.toMillis());
        }
        updateDurationLabel();
        updateHighlightedLyric(ct);
        // 在尾声提前进入下一曲。单曲循环、定时结束和单首队列不抢先切歌。
        if (!sleepPaused && playbackQueue().size() > 1 && playModeBox.getValue() != PlayMode.REPEAT_ONE
                && sound.shouldOverlap(ct)) {
            handingOff = true;
            nextTrack(false);
            handingOff = false;
        }
    }

    /** 同步当前时长和总时长的显示。 */
    private void updateDurationLabel() {
        if (mediaPlayer == null) {
            timeLabel.setText("00:00 / 00:00");
            playbackControls.setTotalDurationSeconds(0.0);
            return;
        }
        Duration c = mediaPlayer.getCurrentTime(), t = mediaPlayer.getTotalDuration();
        timeLabel.setText(formatTime(c) + " / " + formatTime(t));
        double totalSeconds =
                t != null && !t.isUnknown() && t.greaterThan(Duration.ZERO) ? t.toSeconds() : 0.0;
        playbackControls.setTotalDurationSeconds(totalSeconds);
    }

    /** 把有效播放时长格式化为分秒文字，无效时长使用零值显示。 */
    private static String formatTime(Duration duration) {
        if (duration == null || duration.isUnknown() || duration.lessThan(Duration.ZERO)) {
            return "00:00";
        }
        long seconds = (long) Math.floor(duration.toSeconds());
        return "%02d:%02d".formatted(seconds / 60, seconds % 60);
    }

    // ========== 歌词与封面 ==========

    /** 把当前歌曲及时长交给桌面歌词控制器，手动刷新时跳过缓存。 */
    private void loadLyrics(Track track, boolean manual) {
        if (track == null) return;
        java.time.Duration duration =
                mediaPlayer == null ? null : javaDuration(mediaPlayer.getTotalDuration());
        lyricsController.load(track, duration, manual);
    }

    /** 打开多渠道歌词版本选择器，允许切换粤语/国语/外语/Live 等不同版本。 */
    private void openLyricsPicker() {
        if (previewingOnlineResult) return;
        Track target = currentTrack;
        if (target == null) {
            statusLabel.setText("请先播放一首歌曲");
            return;
        }
        java.time.Duration duration =
                mediaPlayer == null ? null : javaDuration(mediaPlayer.getTotalDuration());
        LyricsPickerDialog.show(
                primaryStage,
                target,
                query -> lyricsService.searchCandidatesAsync(target, duration, query),
                candidate -> {
                    if (closing || currentTrack != target || previewingOnlineResult) return;
                    lyricsController.invalidate();
                    CompletableFuture.supplyAsync(
                                    () -> lyricsService.applySelectedCandidate(target, candidate),
                                    libraryExecutor)
                            .whenComplete(
                                    (applied, error) ->
                                            Platform.runLater(
                                                    () -> {
                                                        if (closing || currentTrack != target) {
                                                            return;
                                                        }
                                                        if (error != null || applied == null) {
                                                            statusLabel.setText("切换歌词失败");
                                                            return;
                                                        }
                                                        showLyrics(applied.lyrics());
                                                        if (applied.artworkUrl() != null) {
                                                            showArtwork(applied.artworkUrl());
                                                        }
                                                        statusLabel.setText("已切换歌词：" + candidate.source());
                                                    }));
                });
    }

    /** 取消等待中的歌词重试，保留歌词服务供后续歌曲使用。 */
    private void cancelLyricRetry() {
        if (lyricsController != null) lyricsController.cancelRetry();
    }

    /** 把 JavaFX 时长转换为共享服务使用的 java.time.Duration。 */
    private static java.time.Duration javaDuration(Duration d) {
        if (d == null || d.isUnknown() || d.lessThanOrEqualTo(Duration.ZERO)) return null;
        return java.time.Duration.ofMillis(Math.max(0, Math.round(d.toMillis())));
    }

    /** 将当前歌词模型交给界面，并重新建立时间轴或文本布局。 */
    private void showLyrics(Lyrics lyrics) {
        stopLyricScrollAnimation();
        currentLyrics = lyrics;
        lyricTimeline = new app.musicplayer.lyrics.LyricTimeline(lyrics.lines());
        lyricRows.setAll(lyrics.lines().stream().map(LyricLine::text).toList());
        sourceLabel.setText("歌词来源：" + lyrics.source());
        activeLyricIndex = (!lyricRows.isEmpty() && (layoutMode.isMobile() || lyrics.timed())) ? 0 : -1;
        if (lyricsView != null) {
            if (activeLyricIndex >= 0) {
                lyricsView.getSelectionModel().select(0);
                lyricsView.scrollTo(0);
            } else {
                lyricsView.getSelectionModel().clearSelection();
            }
        }
        refreshLyricCellStyles();
        if (lyricsView != null) {
            // 暂停时播放器不会推送进度。换词后立即按现有播放位置和本曲偏移定位。
            if (mediaPlayer != null) updateHighlightedLyric(mediaPlayer.getCurrentTime());
            lyricsView.refresh();
        }
    }

    /** 按当前排序选项调整曲库顺序并刷新搜索快照。 */
    private void sortTracks() {
        PlaylistSort sort = sortTypeBox == null ? PlaylistSort.TITLE : sortTypeBox.getValue();
        SortDirection direction =
                sortOrderBox == null ? SortDirection.ASCENDING : sortOrderBox.getValue();
        Track selected =
                playlistView == null ? null : playlistView.getSelectionModel().getSelectedItem();
        tracks.sort(trackLibrary.comparator(sort, direction));
        refreshQueue(currentTrackIndex());
        localSearch.replace(
                SearchSnapshot.ofTracks(tracks), searchField == null ? "" : searchField.getText());
        if (selected != null && filteredTracks.contains(selected)) {
            playlistView.getSelectionModel().select(selected);
            playlistView.scrollTo(selected);
        }
    }

    /** 根据窗口或设备的可用尺寸调整布局或封面大小。 */
    private void applyResponsiveLayout(double windowWidth) {
        if (statusLabel != null) {
            statusLabel.setMaxWidth(
                    layoutMode.isMobile()
                            ? Math.max(200, windowWidth - 28)
                            : clamp(windowWidth * 0.24, 220, 420));
        }
        if (onlineDrawer != null && !layoutMode.isMobile()) {
            onlineDrawer.applyResponsiveLayout(windowWidth);
        }
    }

    /** 将数值限制在指定上下界之间。 */
    private static double clamp(double value, double min, double max) {
        return Math.max(min, Math.min(max, value));
    }

    /** 加载指定封面，空地址或失败时使用现有占位规则。 */
    private void showArtwork(String url) {
        if (artworkImageView == null) return;
        if (artworkPresenter == null) {
            artworkPresenter = new ArtworkPresenter(artworkService, artworkImageView);
            artworkPresenter.setOnColorExtracted(this::applyAmbientGlow);
        }
        artworkPresenter.show(url);
    }

    /** 响应封面色板提取结果，使用 700ms 渐变平滑过渡流光色板，并同步全域主题强调色。 */
    private void applyAmbientGlow(Color[] palette) {
        if (!Platform.isFxApplicationThread()) {
            Platform.runLater(() -> applyAmbientGlow(palette));
            return;
        }
        Color[] target =
                palette != null && palette.length > 0
                        ? palette.clone()
                        : DominantColorExtractor.extractPalette(null);
        Color primary = target[0];
        currentAccentColor = DominantColorExtractor.deriveAccent(primary);

        if (layoutMode == null || !layoutMode.isMobile()) {
            Color accent = DominantColorExtractor.deriveAccent(primary);
            Color glow = DominantColorExtractor.deriveAccentGlow(primary);
            if (desktopGlass != null) desktopGlass.update(primary, accent, glow);
            if (playbackControls != null) playbackControls.setAccentColor(primary);
            if (playlistPane != null) playlistPane.setAccentColor(primary);
            if (spectrumWaveView != null) spectrumWaveView.setAccentColors(accent, glow);
            if (savedPlaylistWindow != null) {
                savedPlaylistWindow.setAmbientColors(primary, accent, glow);
            }
            refreshLyricCellStyles();
        }

        if (glowBlobs != null) {
            if (ambientTransition != null) {
                ambientTransition.stop();
                ambientTransition = null;
            }
            if (currentAmbientPalette == null || motion == 2) {
                currentAmbientPalette = target;
                renderAmbientPalette(target);
            } else {
                Color[] from = currentAmbientPalette.clone();
                ambientTransition =
                        new Transition() {
                            {
                                setCycleDuration(Duration.millis(700));
                                setInterpolator(Interpolator.EASE_BOTH);
                            }

                            @Override
                            protected void interpolate(double frac) {
                                Color[] mixed =
                                        DominantColorExtractor.interpolatePalette(from, target, frac);
                                currentAmbientPalette = mixed;
                                renderAmbientPalette(mixed);
                            }
                        };
                ambientTransition.play();
            }
        } else if (contentPane != null) {
            // 移动预览模式没有色团层，保留整面渐变底色。
            contentPane.setStyle(
                    String.format(
                            Locale.ROOT,
                            "-fx-background-color: radial-gradient(focus-angle 0deg, focus-distance 0%%, center 30%% 22%%, radius 88%%, rgba(%d, %d, %d, 0.52) 0%%, rgba(11, 14, 20, 0.98) 100%%);",
                            (int) Math.round(primary.getRed() * 255),
                            (int) Math.round(primary.getGreen() * 255),
                            (int) Math.round(primary.getBlue() * 255)));
        }
    }

    /** 将指定色板立即渲染到流光色团及桌面封面环境光阴影。 */
    private void renderAmbientPalette(Color[] palette) {
        if (palette == null || palette.length == 0) return;
        Color primary = palette[0];
        if (playbackControls != null && (layoutMode == null || !layoutMode.isMobile())) {
            playbackControls.setAmbientTint(primary);
        }
        if (glowBlobs != null) {
            for (int i = 0; i < glowBlobs.size(); i++) {
                Color tint = palette[i % palette.length];
                glowBlobs
                        .get(i)
                        .setBackground(blobFill(BLOB_CX[i], BLOB_CY[i], tint, BLOB_ALPHA[i]));
            }
        }
        if (artworkTile != null && (layoutMode == null || !layoutMode.isMobile())) {
            if (artworkGlowEffect == null) {
                artworkGlowEffect =
                        new DropShadow(
                                BlurType.GAUSSIAN,
                                Color.color(
                                        primary.getRed(),
                                        primary.getGreen(),
                                        primary.getBlue(),
                                        0.56),
                                36,
                                0.18,
                                0,
                                4);
                artworkTile.setEffect(artworkGlowEffect);
            } else {
                double alpha = Math.min(1.0, 0.56 + smoothedAudioEnergy * 0.26);
                artworkGlowEffect.setColor(
                        Color.color(primary.getRed(), primary.getGreen(), primary.getBlue(), alpha));
            }
        }
    }

    /**
     * 构建单个色团的软边径向渐变背景；颜色到全透明的柔和衰减模拟模糊流体。
     * 色板只贡献色相，渲染时统一提升到高饱和高亮度——封面平均色的原始明度
     * 叠加透明度后在深底上会显得灰暗（验收中踩过的坑），必须提亮才有流光感。
     */
    private static Background blobFill(double centerX, double centerY, Color tint, double alpha) {
        Color vivid = Color.hsb(tint.getHue(), 0.72, 0.92);
        return new Background(
                new BackgroundFill(
                        new RadialGradient(
                                0,
                                0,
                                centerX,
                                centerY,
                                0.55,
                                true,
                                CycleMethod.NO_CYCLE,
                                new Stop(
                                        0.0,
                                        Color.color(
                                                vivid.getRed(),
                                                vivid.getGreen(),
                                                vivid.getBlue(),
                                                alpha)),
                                new Stop(1.0, Color.TRANSPARENT)),
                        CornerRadii.EMPTY,
                        Insets.EMPTY));
    }

    /** 启动色团动画：每个色团有独立的漂移方向、周期与呼吸相位，叠出非重复的流体感。 */
    private void startGlowAnimation() {
        for (int i = 0; i < glowBlobs.size(); i++) {
            Region blob = glowBlobs.get(i);
            double range = 90 + i * 34;
            double period = BLOB_PERIOD[i];
            Timeline driftX =
                    new Timeline(
                            new KeyFrame(
                                    Duration.ZERO,
                                    new KeyValue(
                                            blob.translateXProperty(), -range, Interpolator.EASE_BOTH)),
                            new KeyFrame(
                                    Duration.seconds(period),
                                    new KeyValue(
                                            blob.translateXProperty(), range, Interpolator.EASE_BOTH)));
            driftX.setAutoReverse(true);
            driftX.setCycleCount(Animation.INDEFINITE);
            // Y 轴周期取 X 轴的 0.62 倍，两轴叠加后轨迹不重复，流动更自然。
            Timeline driftY =
                    new Timeline(
                            new KeyFrame(
                                    Duration.ZERO,
                                    new KeyValue(
                                            blob.translateYProperty(),
                                            range * 0.5,
                                            Interpolator.EASE_BOTH)),
                            new KeyFrame(
                                    Duration.seconds(period * 0.62),
                                    new KeyValue(
                                            blob.translateYProperty(),
                                            -range * 0.5,
                                            Interpolator.EASE_BOTH)));
            driftY.setAutoReverse(true);
            driftY.setCycleCount(Animation.INDEFINITE);
            Timeline pulse =
                    new Timeline(
                            new KeyFrame(
                                    Duration.ZERO,
                                    new KeyValue(
                                            blob.opacityProperty(), 0.72, Interpolator.EASE_BOTH)),
                            new KeyFrame(
                                    Duration.seconds(4 + i * 1.3),
                                    new KeyValue(
                                            blob.opacityProperty(), 1.0, Interpolator.EASE_BOTH)));
            pulse.setAutoReverse(true);
            pulse.setCycleCount(Animation.INDEFINITE);
            double initialRate = isPlaybackActive ? 1.0 : 0.20;
            driftX.setRate(initialRate);
            driftY.setRate(initialRate);
            pulse.setRate(initialRate);
            glowTimelines.add(driftX);
            glowTimelines.add(driftY);
            glowTimelines.add(pulse);
            driftX.play();
            driftY.play();
            pulse.play();
        }
    }

    /** 异步按实际文件头检测音质并更新播放条徽章；文件头识别不出时按扩展名兜底。 */
    private void applyPlaybackQualityBadge(Track track, Path playbackPath) {
        CompletableFuture.supplyAsync(
                        () -> {
                            AudioFileInspector.QualityInfo quality =
                                    audioFileInspector.qualityLabel(playbackPath);
                            return quality != null
                                    ? quality
                                    : toQualityInfo(AudioFormatBadge.resolve(track.path()));
                        },
                        libraryExecutor)
                .whenComplete(
                        (quality, error) ->
                                Platform.runLater(
                                        () -> {
                                            if (closing || currentTrack != track || quality == null)
                                                return;
                                            playbackControls.setQualityBadge(
                                                    quality.label(), quality.lossless());
                                        }));
    }

    /** 把扩展名徽章信息转成播放条音质徽章信息。 */
    private static AudioFileInspector.QualityInfo toQualityInfo(
            AudioFormatBadge.AudioFormatInfo info) {
        return info == null
                ? null
                : new AudioFileInspector.QualityInfo(info.label(), info.isLossless());
    }

    /** 把实际播放位置交给歌词时间轴，更新活动行。 */
    private void updateHighlightedLyric(Duration ct) {
        if (lyricsAutoScrollLocked
                || previewingOnlineResult
                || currentLyrics == null
                || !currentLyrics.timed()
                || currentLyrics.lines().isEmpty()) return;
        int sel = lyricTimeline.advance(Math.round(ct.toMillis()) - lyricDelayMillis);
        highlightLyric(sel);
    }

    /** 选中当前活动歌词行，并按滚动锁定设置决定是否平滑滚动居中。 */
    private void highlightLyric(int sel) {
        if (lyricsAutoScrollLocked
                || previewingOnlineResult
                || currentLyrics == null
                || !currentLyrics.timed()) return;
        if (lyricsView.getSelectionModel().getSelectedIndex() != sel || activeLyricIndex != sel) {
            if (sel < 0) {
                activeLyricIndex = -1;
                lyricsView.getSelectionModel().clearSelection();
            } else {
                activeLyricIndex = sel;
                lyricsView.getSelectionModel().select(sel);
                if (layoutMode.isMobile()) {
                    lyricsView.scrollTo(Math.max(0, sel - 4));
                } else {
                    smoothScrollLyricsTo(sel);
                }
            }
            refreshLyricCellStyles();
        }
    }

    /** 刷新可见歌词行的景深透明度和发光状态。 */
    private void refreshLyricCellStyles() {
        for (LyricRowCell cell : activeLyricCells) {
            cell.updateDepthStyle();
        }
    }

    /** 单击带时间戳的歌词行跳转到对应播放位置。 */
    private void seekToLyricIndex(int index) {
        if (previewingOnlineResult || mediaPlayer == null || currentLyrics == null
                || index < 0 || index >= currentLyrics.lines().size()) {
            return;
        }
        LyricLine line = currentLyrics.lines().get(index);
        if (!line.timed()) {
            return;
        }
        Duration target = Duration.millis(Math.max(0, line.time().toMillis() + lyricDelayMillis));
        sound.finishTail();
        mediaPlayer.seek(target);
        int resolved = lyricTimeline.seek(line.time().toMillis());
        if (lyricsAutoScrollLocked) {
            int nextIndex = resolved >= 0 ? resolved : index;
            activeLyricIndex = nextIndex;
            lyricsView.getSelectionModel().select(nextIndex);
            refreshLyricCellStyles();
        } else {
            highlightLyric(resolved >= 0 ? resolved : index);
        }
    }

    /** 平滑缓动歌词滚动条，将当前高亮歌词带到舒适的视觉中上部。 */
    private void smoothScrollLyricsTo(int index) {
        if (lyricsView == null) return;
        ScrollBar vbar = null;
        for (javafx.scene.Node node : lyricsView.lookupAll(".scroll-bar")) {
            if (node instanceof ScrollBar sb
                    && sb.getOrientation() == Orientation.VERTICAL
                    && sb.isVisible()) {
                vbar = sb;
                break;
            }
        }
        if (vbar == null || lyricRows.size() <= 1 || lyricsView.getHeight() <= 0) {
            lyricsView.scrollTo(Math.max(0, index - 4));
            return;
        }
        double estimatedRowHeight = Math.max(38.0, lyricsFontSize * 2.25 + 14.0);
        double visibleRows = Math.max(3.0, lyricsView.getHeight() / estimatedRowHeight);
        double maxOffset = Math.max(1.0, lyricRows.size() - visibleRows);
        double targetStart = index - visibleRows * 0.36;
        double fraction = clamp(targetStart / maxOffset, 0.0, 1.0);
        double targetValue = vbar.getMin() + fraction * (vbar.getMax() - vbar.getMin());

        stopLyricScrollAnimation();
        lyricScrollTimeline =
                new Timeline(
                        new KeyFrame(
                                Duration.millis(340),
                                new KeyValue(
                                        vbar.valueProperty(),
                                        targetValue,
                                        Interpolator.SPLINE(0.22, 1.0, 0.36, 1.0))));
        lyricScrollTimeline.play();
    }

    private void bindLyricsScrollFade() {
        if (lyricsScrollFadeBound || lyricsView == null) return;
        for (javafx.scene.Node node : lyricsView.lookupAll(".scroll-bar")) {
            if (node instanceof ScrollBar sb && sb.getOrientation() == Orientation.VERTICAL) {
                sb.valueProperty().addListener((obs, ov, nv) -> refreshLyricCellStyles());
                lyricsScrollFadeBound = true;
                break;
            }
        }
    }

    private void stopLyricScrollAnimation() {
        if (lyricScrollTimeline != null) {
            lyricScrollTimeline.stop();
            lyricScrollTimeline = null;
        }
    }

    private void playArtworkRevealAnimation() {
        artworkImageView.setOpacity(0.0);
        artworkImageView.setScaleX(0.94);
        artworkImageView.setScaleY(0.94);
        FadeTransition fade = new FadeTransition(Duration.millis(260), artworkImageView);
        fade.setFromValue(0.0);
        fade.setToValue(1.0);
        fade.setInterpolator(Interpolator.EASE_OUT);
        ScaleTransition scale = new ScaleTransition(Duration.millis(260), artworkImageView);
        scale.setToX(1.0);
        scale.setToY(1.0);
        scale.setInterpolator(Interpolator.EASE_OUT);
        fade.play();
        scale.play();
    }

    /** 背景漂移和频谱分开控制。静态或迷你窗口暂停持续动画，音量均衡仍可使用频谱数据。 */
    private void applyMotion() {
        if (spectrumWaveView == null) return;
        boolean visible = primaryStage.isShowing() && !primaryStage.isIconified();
        boolean animated = visible && motion < 2;
        for (var animation : glowTimelines) {
            if (visible && motion == 0) animation.play();
            else animation.pause();
        }
        spectrumWaveView.setReducedMotion(motion == 1);
        spectrumWaveView.setPlaying(animated && isPlaybackActive);
        playlistPane.setPlaying(animated && isPlaybackActive);
        if (!animated) {
            playbackControls.setAudioEnergy(0);
            playlistPane.setAudioEnergy(0);
        }
    }

    private void updatePlaybackVisualState(boolean playing) {
        isPlaybackActive = playing;
        if (playbackControls != null) {
            playbackControls.setPlaying(playing);
        }
        applyMotion();
        if (layoutMode != null && layoutMode.isMobile()) {
            return;
        }
        if (artworkTile != null && motion != 2) {
            ScaleTransition scale = new ScaleTransition(Duration.millis(300), artworkTile);
            scale.setToX(playing ? 1.03 : 0.96);
            scale.setToY(playing ? 1.03 : 0.96);
            scale.setInterpolator(Interpolator.EASE_OUT);
            scale.play();
        }
        double targetRate = playing ? 1.0 : 0.20;
        for (Timeline timeline : glowTimelines) {
            timeline.setRate(targetRate);
        }
        if (glowBlobHost != null && motion != 2) {
            FadeTransition fade = new FadeTransition(Duration.millis(350), glowBlobHost);
            fade.setToValue(playing ? 1.0 : 0.62);
            fade.setInterpolator(Interpolator.EASE_BOTH);
            fade.play();
        }
        if (!playing) {
            smoothedAudioEnergy = 0.0;
            if (playbackControls != null) playbackControls.setAudioEnergy(0.0);
            if (playlistPane != null) playlistPane.setAudioEnergy(0.0);
            if (artworkGlowEffect != null) {
                artworkGlowEffect.setRadius(36.0);
                if (currentAmbientPalette != null && currentAmbientPalette.length > 0) {
                    Color p = currentAmbientPalette[0];
                    artworkGlowEffect.setColor(Color.color(p.getRed(), p.getGreen(), p.getBlue(), 0.56));
                }
            }
        }
    }

    /** 桌面端景深歌词行控件：支持距离衰减透明度、当前行柔光与点击跳转。 */
    private final class LyricRowCell extends ListCell<String> {
        private final Label lineLabel = new Label();
        private final Label timeHint = new Label();
        private final HBox row = new HBox(10, lineLabel, timeHint);

        private LyricRowCell() {
            activeLyricCells.add(this);
            lineLabel.setWrapText(true);
            lineLabel.setMinWidth(0);
            lineLabel.setMaxWidth(Double.MAX_VALUE);
            HBox.setHgrow(lineLabel, Priority.ALWAYS);

            timeHint.getStyleClass().add("lyric-time-hint");
            timeHint.setOpacity(0.0);
            timeHint.setMinWidth(Region.USE_PREF_SIZE);

            row.setAlignment(Pos.CENTER_LEFT);
            // 由虚拟列表单元扣除左右边距，避免再把列表全宽加上滚动条宽度。
            row.setMinWidth(0);
            row.prefWidthProperty().bind(lyricsView.widthProperty().subtract(78));
            hoverProperty().addListener((obs, oldVal, hovered) -> updateDepthStyle());
            setOnMouseClicked(
                    event -> {
                        if (event.getButton() == MouseButton.PRIMARY
                                && event.getClickCount() == 1
                                && !isEmpty()) {
                            seekToLyricIndex(getIndex());
                        }
                    });
        }

        @Override
        protected void updateItem(String item, boolean empty) {
            super.updateItem(item, empty);
            getStyleClass().remove("lyric-line-hoverable");
            if (empty || item == null) {
                setText(null);
                setGraphic(null);
                timeHint.setText(null);
                timeHint.setOpacity(0.0);
                return;
            }
            lineLabel.setText(item);
            setText(null);
            setGraphic(row);
            updateDepthStyle();
        }

        private void updateDepthStyle() {
            if (isEmpty() || getItem() == null) return;
            int idx = getIndex();
            boolean timedLine =
                    currentLyrics != null
                            && idx >= 0
                            && idx < currentLyrics.lines().size()
                            && currentLyrics.lines().get(idx).timed();

            if (timedLine) {
                if (!getStyleClass().contains("lyric-line-hoverable")) {
                    getStyleClass().add("lyric-line-hoverable");
                }
                long secs = Math.max(0, currentLyrics.lines().get(idx).time().toMillis() + lyricDelayMillis) / 1000;
                timeHint.setText("%02d:%02d".formatted(secs / 60, secs % 60));
            } else {
                getStyleClass().remove("lyric-line-hoverable");
                timeHint.setText(null);
            }

            boolean timedMode =
                    currentLyrics != null && currentLyrics.timed() && activeLyricIndex >= 0;
            double baseOpacity;
            double size = lyricsFontSize + (pureLyricsMode ? 3.0 : 0.0);
            String weight = "500";
            String colorHex = "#F4F7FB";
            DropShadow glow = null;
            int dist = Integer.MAX_VALUE;

            if (timedMode) {
                dist = Math.abs(idx - activeLyricIndex);
                if (dist == 0) {
                    size += 3.5;
                    weight = "800";
                    colorHex = "#FFFFFF";
                    baseOpacity = 1.0;
                    glow =
                            new DropShadow(
                                    BlurType.GAUSSIAN,
                                    Color.color(
                                            currentAccentColor.getRed(),
                                            currentAccentColor.getGreen(),
                                            currentAccentColor.getBlue(),
                                            0.55),
                                    12,
                                    0.25,
                                    0,
                                    0);
                } else if (dist == 1) {
                    weight = "600";
                    baseOpacity = 0.62;
                } else if (dist == 2) {
                    baseOpacity = 0.38;
                } else {
                    weight = "400";
                    baseOpacity = 0.22;
                }
            } else {
                colorHex = "#DCE6F1";
                baseOpacity = 0.72;
            }

            double edgeFactor = edgeFadeFactor();
            double fadedOpacity =
                    dist == 0
                            ? Math.max(0.78, edgeFactor) * baseOpacity
                            : baseOpacity * edgeFactor;
            boolean hoveredTimed = timedLine && isHover();
            double finalOpacity = hoveredTimed ? Math.max(fadedOpacity, 0.92) : fadedOpacity;
            lineLabel.setStyle(
                    String.format(
                            Locale.US,
                            "-fx-font-size: %.1fpx; -fx-font-weight: %s; -fx-text-fill: %s;",
                            size,
                            weight,
                            colorHex));
            lineLabel.setOpacity(finalOpacity);
            lineLabel.setEffect(glow);
            timeHint.setOpacity(hoveredTimed ? 0.85 : 0.0);
        }

        private double edgeFadeFactor() {
            if (lyricsView == null || getScene() == null || lyricsView.getHeight() <= 0) {
                return 1.0;
            }
            var cellBounds = localToScene(getLayoutBounds());
            var viewBounds = lyricsView.localToScene(lyricsView.getLayoutBounds());
            if (cellBounds == null || viewBounds == null) {
                return 1.0;
            }
            double cellCenterY = (cellBounds.getMinY() + cellBounds.getMaxY()) * 0.5;
            double relY = cellCenterY - viewBounds.getMinY();
            double viewH = viewBounds.getHeight();
            double fadeZone = Math.min(56.0, viewH * 0.16);
            if (fadeZone <= 1.0) {
                return 1.0;
            }
            double minDist = Math.min(relY, viewH - relY);
            if (minDist >= fadeZone) {
                return 1.0;
            }
            double ratio = clamp(minDist / fadeZone, 0.0, 1.0);
            return 0.10 + 0.90 * ratio;
        }
    }

    /** 把播放器异常转换为可显示提示，保留可诊断的具体原因。 */
    private void showPlayerError(Throwable err) {
        sound.finishTail();
        String message = err == null ? "未知错误" : err.getMessage();
        if (audioFileInspector.isUnsupportedMediaError(err)) {
            message = "当前文件编码不受支持，建议换成 mp3 / m4a";
        }
        statusLabel.setText("播放失败：" + message);
        updatePlaybackVisualState(false);
        showLyrics(Lyrics.empty("当前文件无法播放或编码不受支持"));
    }

    // ========== 在线搜索与预览 ==========

    /** 从当前搜索输入启动在线查询，结果由专用协调器更新。 */
    private void searchOnlineTracks() {
        onlineTasks.search();
    }

    /** 预览独立于本地播放。只更新预览控件，关闭后迟到的响应也不会改变当前歌曲。 */
    private void previewOnlineTrack(OnlineTrackInfo info) {
        if (info == null) return;
        long request = ++onlinePreviewRequestId;
        previewingOnlineResult = true;
        nowPlayingContainer.setVisible(false);
        previewPane.show(info);
        if (mobileViews != null) mobileViews.select(MobileViewSwitcher.Section.NOW_PLAYING);
        onlineMusicSearchService.preview(info).result().whenComplete((lookup, error) ->
                Platform.runLater(() -> {
                    if (closing || request != onlinePreviewRequestId) return;
                    if (error == null && lookup != null) previewPane.display(lookup);
                    else previewPane.message("在线预览加载失败");
                }));
    }

    private void closeOnlinePreview() {
        onlinePreviewRequestId++;
        if (!previewingOnlineResult) return;
        previewingOnlineResult = false;
        previewPane.hide();
        nowPlayingContainer.setVisible(true);
        onlineResultsView.getSelectionModel().clearSelection();
        if (mediaPlayer != null) updateHighlightedLyric(mediaPlayer.getCurrentTime());
    }

    private static String lyricDelayKey(Track track) {
        return "lyrics.delay." + app.musicplayer.util.Hashing.sha1(
                track.path().toAbsolutePath().normalize().toString());
    }

    // ========== 歌单管理 ==========

    /** 删除选中歌曲记录并刷新选择和播放状态。 */
    private void removeSelectedTrack() {
        Track sel =
                playlistView == null ? null : playlistView.getSelectionModel().getSelectedItem();
        if (sel == null) {
            statusLabel.setText("请先选择要移除的歌曲");
            return;
        }
        CompletableFuture.runAsync(() -> database.removeTrack(sel), libraryExecutor)
                .whenComplete(
                        (ignored, error) ->
                                Platform.runLater(
                                        () -> {
                                            if (closing) return;
                                            if (error != null) {
                                                statusLabel.setText("移除失败：" + error.getMessage());
                                                return;
                                            }
                                            int ri = tracks.indexOf(sel);
                                            boolean removingCurrent = sel == currentTrack;
                                            tracks.remove(sel);
                                            for (int row = playbackOrder.size() - 1; row >= 0; row--) {
                                                if (playbackOrder.get(row) != sel) continue;
                                                playbackOrder.remove(row);
                                                if (row < savedPlaybackIndex) savedPlaybackIndex--;
                                            }
                                            sortTracks();
                                            if (removingCurrent) {
                                                cancelLyricRetry();
                                                disposePlayer();
                                                currentTrack = null;
                                                closeOnlinePreview();
                                                if (playbackContextLabel != null)
                                                    playbackContextLabel.setText("未播放");
                                                playlistPane.setCurrentTrack(null);
                                                playbackControls.setTrackInfo(null, null);
                                                playbackControls.setQualityBadge(null, false);
                                                updatePlaybackVisualState(false);
                                                titleLabel.setText("未播放歌曲");
                                                artistLabel.setText("当前歌曲已从歌单和缓存移除");
                                                timeLabel.setText("00:00 / 00:00");
                                                showArtwork(null);
                                                showLyrics(Lyrics.empty("当前歌曲已移除"));
                                                if (!tracks.isEmpty()) {
                                                    int ni = Math.min(ri, tracks.size() - 1);
                                                    Track nt = tracks.get(ni);
                                                    if (filteredTracks.contains(nt))
                                                        playlistView.getSelectionModel().select(nt);
                                                    else if (!filteredTracks.isEmpty())
                                                        playlistView.getSelectionModel().select(0);
                                                }
                                            } else if (!filteredTracks.isEmpty())
                                                playlistView
                                                        .getSelectionModel()
                                                        .select(
                                                                Math.min(
                                                                        ri,
                                                                        filteredTracks.size() - 1));
                                            refreshQueue(currentTrackIndex());
                                            statusLabel.setText("已移除：" + sel);
                                        }));
    }

    private PlaybackFileResolver.Resolution playbackResolution;

    /** 使旧播放及歌词请求失效，释放当前播放器和对应文件句柄。 */
    private void disposePlayer() {
        if (lyricsController != null) lyricsController.invalidate();
        playbackRequestId++;
        smoothedAudioEnergy = 0.0;
        if (playbackControls != null && !closing) {
            playbackControls.setTotalDurationSeconds(0.0);
        }
        if (handingOff) {
            sound.overlap(playbackResolution);
            playbackResolution = null;
            mediaPlayer = null;
        } else {
            sound.detach();
        }
        if (mediaPlayer != null) {
            mediaPlayer.setAudioSpectrumListener(null);
            mediaPlayer.stop();
            mediaPlayer.dispose();
            mediaPlayer = null;
        }
        if (!closing && playbackControls != null) {
            updatePlaybackVisualState(false);
        }
        if (playbackResolution != null) {
            playbackResolution.close();
            playbackResolution = null;
        }
    }
}
