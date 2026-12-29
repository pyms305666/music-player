package app.musicplayer.ui;

import app.musicplayer.artwork.DominantColorExtractor;
import app.musicplayer.model.PlayMode;
import app.musicplayer.model.Track;

import javafx.animation.FadeTransition;
import javafx.animation.Interpolator;
import javafx.animation.ScaleTransition;
import javafx.application.Platform;
import javafx.beans.binding.Bindings;
import javafx.collections.ObservableList;
import javafx.geometry.Bounds;
import javafx.geometry.Insets;
import javafx.geometry.Orientation;
import javafx.geometry.Pos;
import javafx.scene.Node;
import javafx.scene.control.Button;
import javafx.scene.control.ComboBox;
import javafx.scene.control.ContentDisplay;
import javafx.scene.control.Label;
import javafx.scene.control.Separator;
import javafx.scene.control.Slider;
import javafx.scene.control.Tooltip;
import javafx.scene.effect.BlurType;
import javafx.scene.effect.DropShadow;
import javafx.scene.image.Image;
import javafx.scene.image.ImageView;
import javafx.scene.input.MouseButton;
import javafx.scene.input.MouseEvent;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.StackPane;
import javafx.scene.layout.VBox;
import javafx.scene.paint.Color;
import javafx.stage.Popup;
import javafx.stage.Window;
import javafx.util.Duration;

import java.util.Locale;
import java.util.function.DoubleConsumer;

/** 底部播放控制栏，统一管理进度条、音量条和传输按钮的稳定尺寸。 */
public final class PlaybackControls extends VBox {
    private static final Color DEFAULT_ACCENT_START = Color.web("#4FA5FF");
    private static final Color DEFAULT_ACCENT_END = Color.web("#2CE6E6");

    private final Button playPauseButton = new Button("▶");
    private final Slider progressSlider = new Slider(0, 1, 0);
    private final Slider volumeSlider = new Slider(0, 1, 0.75);
    private final Label timeLabel = new Label("00:00 / 00:00");
    private final Label trackTitleLabel = new Label("未播放歌曲");
    private final Label trackArtistLabel = new Label("选择歌曲开始播放");
    private final Label qualityBadge = new Label();
    private final ImageView trackThumbView = new ImageView();
    private final Label trackThumbPlaceholder = new Label("♫");
    private final StackPane trackThumbBox = new StackPane(trackThumbPlaceholder, trackThumbView);
    private final boolean mobileMode;

    private final javafx.beans.property.BooleanProperty playing =
            new javafx.beans.property.SimpleBooleanProperty();
    private boolean seeking;
    private double totalDurationSeconds;
    private double lastNonZeroVolume = 0.75;
    private Color accentStart = DEFAULT_ACCENT_START;
    private Color accentEnd = DEFAULT_ACCENT_END;
    private DropShadow playButtonGlow;
    private Button volumeButton;
    private Popup seekPreviewPopup;
    private Label seekPreviewLabel;

    /** 初始化本类型的状态和依赖；生命周期与资源归属见类型说明。 */
    public PlaybackControls(
            ObservableList<Track> tracks,
            Runnable previousAction,
            Runnable playPauseAction,
            Runnable nextAction,
            Runnable seekAction,
            DoubleConsumer volumeAction,
            boolean mobileMode,
            ComboBox<PlayMode> playModeBox) {
        super(8);
        this.mobileMode = mobileMode;

        Button previousButton = controlButton("⏮", previousAction, "上一首");
        playPauseButton.getStyleClass().addAll("primary-button", "control-button", "play-button");
        playPauseButton.setTooltip(new Tooltip("播放 / 暂停"));
        playPauseButton.setAccessibleText("播放 / 暂停");
        playPauseButton.setOnAction(event -> playPauseAction.run());
        Button nextButton = controlButton("⏭", nextAction, "下一首");

        if (!mobileMode) {
            previousButton.setText(null);
            previousButton.setGraphic(UiIcons.previous(16));
            previousButton.setContentDisplay(ContentDisplay.GRAPHIC_ONLY);
            previousButton.setAccessibleText("上一首");

            playPauseButton.setText(null);
            playPauseButton.setGraphic(UiIcons.play(18));
            playPauseButton.setContentDisplay(ContentDisplay.GRAPHIC_ONLY);

            nextButton.setText(null);
            nextButton.setGraphic(UiIcons.next(16));
            nextButton.setContentDisplay(ContentDisplay.GRAPHIC_ONLY);
            nextButton.setAccessibleText("下一首");

            playButtonGlow =
                    new DropShadow(
                            BlurType.GAUSSIAN,
                            Color.color(
                                    accentEnd.getRed(),
                                    accentEnd.getGreen(),
                                    accentEnd.getBlue(),
                                    0.45),
                            14,
                            0.2,
                            0,
                            2);
            playPauseButton.setEffect(playButtonGlow);
            installSpringInteraction(previousButton, 1.08, 0.92);
            installSpringInteraction(playPauseButton, 1.07, 0.93);
            installSpringInteraction(nextButton, 1.08, 0.92);
        }

        trackThumbView.setFitWidth(38);
        trackThumbView.setFitHeight(38);
        trackThumbView.setPreserveRatio(true);
        trackThumbView.setVisible(false);
        javafx.scene.shape.Rectangle thumbClip = new javafx.scene.shape.Rectangle(38, 38);
        thumbClip.setArcWidth(12);
        thumbClip.setArcHeight(12);
        trackThumbView.setClip(thumbClip);
        trackThumbPlaceholder.getStyleClass().add("player-track-thumb-icon");
        if (!mobileMode) {
            trackThumbPlaceholder.setText(null);
            trackThumbPlaceholder.setGraphic(UiIcons.musicNote(16));
            trackThumbPlaceholder.setContentDisplay(ContentDisplay.GRAPHIC_ONLY);
        }
        trackThumbBox.getStyleClass().add("player-track-thumb");
        trackThumbBox.setMinSize(38, 38);
        trackThumbBox.setPrefSize(38, 38);
        trackThumbBox.setMaxSize(38, 38);

        progressSlider.getStyleClass().add("song-progress-slider");
        progressSlider.setMinWidth(240);
        progressSlider.setPrefWidth(620);
        progressSlider.setMaxWidth(mobileMode ? 760 : Double.MAX_VALUE);
        progressSlider.setMinHeight(28);
        progressSlider.setPrefHeight(28);
        progressSlider.setMaxHeight(28);
        enableDirectPointerInput(progressSlider, true, seekAction);

        timeLabel.getStyleClass().add("time-label");
        timeLabel.setMinWidth(112);
        timeLabel.setPrefWidth(112);
        timeLabel.setMaxWidth(112);
        timeLabel.setMinHeight(28);
        timeLabel.setPrefHeight(28);
        timeLabel.setAlignment(Pos.CENTER_RIGHT);

        Region progressSpacer = new Region();
        HBox.setHgrow(progressSpacer, Priority.ALWAYS);
        HBox progressRow = new HBox(12, progressSlider, timeLabel, progressSpacer);
        progressRow.getStyleClass().add("progress-row");
        progressRow.setAlignment(Pos.CENTER_LEFT);
        HBox.setHgrow(progressSlider, Priority.ALWAYS);

        HBox transportGroup = new HBox(12, previousButton, playPauseButton, nextButton);
        transportGroup.getStyleClass().add("transport-group");
        transportGroup.setAlignment(Pos.CENTER);

        Node volumeIndicator;
        if (mobileMode) {
            Label volumeLabel = new Label("🔊");
            volumeLabel.getStyleClass().add("volume-icon");
            volumeIndicator = volumeLabel;
        } else {
            volumeButton = new Button();
            volumeButton.getStyleClass().add("volume-button");
            volumeButton.setContentDisplay(ContentDisplay.GRAPHIC_ONLY);
            volumeButton.setFocusTraversable(false);
            volumeButton.setTooltip(new Tooltip("静音 / 恢复音量"));
            volumeButton.setAccessibleText("静音 / 恢复音量");
            updateVolumeIcon(volumeSlider.getValue());
            volumeButton.setOnAction(event -> toggleMute());
            volumeIndicator = volumeButton;
        }

        volumeSlider.getStyleClass().add("volume-slider");
        volumeSlider.setMinWidth(72);
        volumeSlider.setPrefWidth(96);
        volumeSlider.setMaxWidth(96);
        volumeSlider
                .valueProperty()
                .addListener(
                        (observable, oldValue, newValue) -> {
                            double val = newValue.doubleValue();
                            if (val > 0.001) {
                                lastNonZeroVolume = val;
                            }
                            if (!mobileMode) {
                                updateVolumeIcon(val);
                                applySliderTrackFill(volumeSlider);
                            }
                            volumeAction.accept(val);
                        });
        enableDirectPointerInput(volumeSlider, false, null);

        HBox volumeGroup = new HBox(8, volumeIndicator, volumeSlider);
        volumeGroup.getStyleClass().add("volume-group");
        volumeGroup.setAlignment(Pos.CENTER_LEFT);
        volumeGroup.setMinWidth(148);
        volumeGroup.setPrefWidth(156);
        volumeGroup.setMaxWidth(164);

        HBox controlRow =
                new HBox(14, transportGroup, new Separator(Orientation.VERTICAL), volumeGroup);
        controlRow.getStyleClass().add("control-row");
        controlRow.setAlignment(Pos.CENTER_LEFT);
        controlRow.setMinHeight(56);
        controlRow.setPrefHeight(56);
        controlRow.setMaxHeight(56);

        getChildren().setAll(progressRow, controlRow);
        getStyleClass().add("controls");
        setPadding(new Insets(10, 22, 14, 22));
        setMinHeight(118);
        setPrefHeight(124);
        setMaxHeight(132);

        if (mobileMode) {
            getStyleClass().add("mobile-controls");
            progressSlider.setMinWidth(0);
            progressSlider.setPrefWidth(260);
            progressSlider.setMaxWidth(Double.MAX_VALUE);
            HBox.setHgrow(progressSlider, Priority.ALWAYS);
            timeLabel.setMinWidth(92);
            timeLabel.setPrefWidth(92);
            timeLabel.setMaxWidth(92);
            progressSpacer.setVisible(false);
            progressSpacer.setManaged(false);
            volumeSlider.setMinWidth(58);
            volumeSlider.setPrefWidth(68);
            volumeSlider.setMaxWidth(68);
            volumeGroup.setMinWidth(104);
            volumeGroup.setPrefWidth(112);
            volumeGroup.setMaxWidth(120);
            Region controlSpacer = new Region();
            HBox.setHgrow(controlSpacer, Priority.ALWAYS);
            controlRow.getChildren().setAll(transportGroup, controlSpacer, volumeGroup);
            setPadding(new Insets(8, 12, 8, 12));
            setMinHeight(100);
            setPrefHeight(106);
            setMaxHeight(112);
        } else {
            progressSpacer.setVisible(false);
            progressSpacer.setManaged(false);
            trackTitleLabel.getStyleClass().add("player-track-title");
            trackArtistLabel.getStyleClass().add("player-track-artist");
            // 音质徽章与歌名同行展示，样式复用曲库列表的胶囊徽章体系。
            qualityBadge.setVisible(false);
            qualityBadge.setManaged(false);
            HBox titleRow = new HBox(6, trackTitleLabel, qualityBadge);
            titleRow.setAlignment(Pos.CENTER_LEFT);
            HBox trackInfo =
                    new HBox(10, trackThumbBox, new VBox(2, titleRow, trackArtistLabel));
            trackInfo.getStyleClass().add("player-track-info");
            trackInfo.setAlignment(Pos.CENTER_LEFT);
            trackInfo.setMinWidth(190);
            trackInfo.setPrefWidth(240);
            trackInfo.setMaxWidth(300);
            Region leadingSpacer = new Region();
            Region trailingSpacer = new Region();
            HBox.setHgrow(leadingSpacer, Priority.ALWAYS);
            HBox.setHgrow(trailingSpacer, Priority.ALWAYS);
            playModeBox.getStyleClass().add("desktop-play-mode");
            controlRow
                    .getChildren()
                    .setAll(
                            trackInfo,
                            leadingSpacer,
                            transportGroup,
                            trailingSpacer,
                            playModeBox,
                            volumeGroup);
            controlRow.setMinHeight(52);
            controlRow.setPrefHeight(52);
            controlRow.setMaxHeight(52);
            setPadding(new Insets(8, 24, 10, 24));
            setMinHeight(100);
            setPrefHeight(100);
            setMaxHeight(100);

            installTrackFillSync(progressSlider);
            installTrackFillSync(volumeSlider);
            installSeekPreviewPopup();
        }

        playPauseButton.disableProperty().bind(Bindings.isEmpty(tracks));
        previousButton.disableProperty().bind(Bindings.isEmpty(tracks));
        nextButton.disableProperty().bind(Bindings.isEmpty(tracks));
    }

    /** 返回播放控件的对应子控件，供主界面连接事件。 */
    public Button playPauseButton() {
        return playPauseButton;
    }

    /** 返回播放控件的对应子控件，供主界面连接事件。 */
    public Slider progressSlider() {
        return progressSlider;
    }

    /** 返回播放控件的对应子控件，供主界面连接事件。 */
    public Slider volumeSlider() {
        return volumeSlider;
    }

    /** 返回播放控件的对应子控件，供主界面连接事件。 */
    public Label timeLabel() {
        return timeLabel;
    }

    /** 迷你窗口绑定真实播放条，在线预览或打开其他页面不改变这里的元数据。 */
    javafx.beans.value.ObservableValue<String> trackCaption() {
        return trackTitleLabel.textProperty().concat("　·　").concat(trackArtistLabel.textProperty());
    }

    javafx.beans.property.ReadOnlyBooleanProperty playingProperty() { return playing; }

    /** 更新控制栏显示的歌名与歌手。 */
    public void setTrackInfo(String title, String artist) {
        trackTitleLabel.setText(title == null || title.isBlank() ? "未播放歌曲" : title);
        trackArtistLabel.setText(artist == null || artist.isBlank() ? "选择歌曲开始播放" : artist);
        if (title == null || title.isBlank()) {
            setArtwork(null);
        }
    }

    /** 更新播放条音质徽章；标签为空或空白时隐藏徽章。 */
    public void setQualityBadge(String label, boolean lossless) {
        if (label == null || label.isBlank()) {
            qualityBadge.setText(null);
            qualityBadge.getStyleClass().clear();
            qualityBadge.setVisible(false);
            qualityBadge.setManaged(false);
            return;
        }
        qualityBadge.setText(label);
        qualityBadge
                .getStyleClass()
                .setAll(lossless ? AudioFormatBadge.STYLE_FLAC : AudioFormatBadge.STYLE_STANDARD);
        qualityBadge.setVisible(true);
        qualityBadge.setManaged(true);
    }

    /** 更新控制栏缩略图。 */
    public void setArtwork(Image image) {
        if (image != null) {
            boolean changed = trackThumbView.getImage() != image;
            trackThumbView.setImage(image);
            trackThumbView.setVisible(true);
            trackThumbPlaceholder.setVisible(false);
            if (!mobileMode && changed) {
                trackThumbView.setOpacity(0.0);
                FadeTransition fade = new FadeTransition(Duration.millis(200), trackThumbView);
                fade.setFromValue(0.0);
                fade.setToValue(1.0);
                fade.setInterpolator(Interpolator.EASE_OUT);
                fade.play();
            } else {
                trackThumbView.setOpacity(1.0);
            }
        } else {
            trackThumbView.setImage(null);
            trackThumbView.setVisible(false);
            trackThumbPlaceholder.setVisible(true);
        }
    }

    /** 根据实际播放状态切换播放或暂停按钮外观。 */
    public void setPlaying(boolean playing) {
        this.playing.set(playing);
        if (mobileMode) {
            playPauseButton.setText(playing ? "⏸" : "▶");
        } else {
            playPauseButton.setGraphic(playing ? UiIcons.pause(18) : UiIcons.play(18));
        }
    }

    /** 更新当前曲目总时长（秒），用于桌面进度条悬停时间预览气泡。 */
    public void setTotalDurationSeconds(double totalSeconds) {
        this.totalDurationSeconds =
                Double.isFinite(totalSeconds) && totalSeconds > 0 ? totalSeconds : 0.0;
        if (this.totalDurationSeconds <= 0.0) {
            hideSeekPreview();
        }
    }

    /** 同步封面提取的主题色到桌面播放按钮、进度条和音量条。 */
    public void setAccentColor(Color primary) {
        if (mobileMode) {
            return;
        }
        this.accentStart = DominantColorExtractor.deriveAccent(primary);
        this.accentEnd = DominantColorExtractor.deriveAccentGlow(primary);
        applySliderTrackFill(progressSlider);
        applySliderTrackFill(volumeSlider);
        playPauseButton.setStyle(
                String.format(
                        Locale.ROOT,
                        "-fx-background-color: linear-gradient(to bottom right, %s, %s);",
                        toHex(accentStart),
                        toHex(accentEnd)));
        updatePlayButtonGlow(0.0);
    }

    /** 同步封面环境主色到底部控制栏与沉浸磨砂玻璃控制坞的 CSS 自定义变量。 */
    public void setAmbientTint(Color primary) {
        if (mobileMode) {
            return;
        }
        setStyle(buildAmbientTintStyle(primary));
    }

    /** 生成底部控制栏与悬浮磨砂控制坞的环境微染 CSS 变量定义（不覆盖背景属性）。 */
    static String buildAmbientTintStyle(Color primary) {
        Color base = primary == null ? DominantColorExtractor.DEFAULT_AMBIENT_COLOR : primary;
        double hue = base.getHue();
        double sat =
                base.getSaturation() < 0.05
                        ? 0.28
                        : Math.max(0.28, Math.min(0.62, base.getSaturation()));
        Color tintTop = Color.hsb(hue, sat * 0.62, 0.19);
        Color tintBottom = Color.hsb(hue, sat * 0.56, 0.12);
        Color dockTop = Color.hsb(hue, sat * 0.58, 0.21);
        Color dockBottom = Color.hsb(hue, sat * 0.50, 0.12);
        Color dockHighlight = Color.hsb(hue, Math.min(0.82, sat + 0.18), 0.92);
        return String.format(
                Locale.ROOT,
                "-controls-tint-top: %s; -controls-tint-bottom: %s; -controls-dock-top: %s; -controls-dock-bottom: %s; -controls-dock-highlight: %s;",
                toRgba(tintTop, 0.56),
                toRgba(tintBottom, 0.70),
                toRgba(dockTop, 0.50),
                toRgba(dockBottom, 0.66),
                toRgba(dockHighlight, 0.16));
    }

    /** 根据实时音频低频能量微调播放按钮外发光呼吸强度。 */
    public void setAudioEnergy(double energy) {
        if (mobileMode || playButtonGlow == null) {
            return;
        }
        double clamped = Double.isFinite(energy) ? Math.max(0.0, Math.min(1.0, energy)) : 0.0;
        updatePlayButtonGlow(clamped);
    }

    /** 隐藏悬浮预览气泡，供窗口关闭或失焦时调用。 */
    public void hideSeekPreview() {
        if (seekPreviewPopup != null && seekPreviewPopup.isShowing()) {
            seekPreviewPopup.hide();
        }
    }

    /** 检查用户是否正在拖动进度，避免自动刷新覆盖手动操作。 */
    public boolean isSeeking() {
        return seeking;
    }

    /** 让点击轨道可直接定位滑块，不必先拖动滑块手柄。 */
    private void enableDirectPointerInput(
            Slider slider, boolean marksSeeking, Runnable commitAction) {
        slider.addEventFilter(
                MouseEvent.MOUSE_PRESSED,
                event -> {
                    if (event.getButton() != MouseButton.PRIMARY) {
                        return;
                    }
                    if (marksSeeking) {
                        seeking = true;
                    }
                    updateSliderFromPointer(slider, event);
                    event.consume();
                });

        slider.addEventFilter(
                MouseEvent.MOUSE_DRAGGED,
                event -> {
                    if (!event.isPrimaryButtonDown()) {
                        return;
                    }
                    updateSliderFromPointer(slider, event);
                    event.consume();
                });

        slider.addEventFilter(
                MouseEvent.MOUSE_RELEASED,
                event -> {
                    if (event.getButton() != MouseButton.PRIMARY) {
                        return;
                    }
                    updateSliderFromPointer(slider, event);
                    if (marksSeeking) {
                        seeking = false;
                    }
                    if (commitAction != null) {
                        commitAction.run();
                    }
                    event.consume();
                });
    }

    /** 将指针位置映射到滑块范围并更新对应值。 */
    private static void updateSliderFromPointer(Slider slider, MouseEvent event) {
        slider.setValue(sliderValueAtPointer(slider, event.getSceneX()));
    }

    private static double sliderValueAtPointer(Slider slider, double sceneX) {
        Node visibleTrack = slider.lookup(".track");
        Bounds trackBounds;
        double trackStart;
        double trackLength;
        if (visibleTrack == null) {
            trackBounds = slider.localToScene(slider.getLayoutBounds());
            trackStart = trackBounds.getMinX();
            trackLength = trackBounds.getWidth();
        } else {
            trackBounds = visibleTrack.localToScene(visibleTrack.getLayoutBounds());
            double capRadius = trackBounds.getHeight() / 2.0;
            trackStart = trackBounds.getMinX() + capRadius;
            trackLength = Math.max(0, trackBounds.getWidth() - capRadius * 2.0);
        }
        return valueAtPosition(
                sceneX, trackStart, trackLength, slider.getMin(), slider.getMax());
    }

    /** 将指针位置映射到滑块范围并更新对应值。 */
    static double valueAtPosition(
            double pointerPosition,
            double trackStart,
            double trackLength,
            double minimum,
            double maximum) {
        if (!Double.isFinite(pointerPosition)
                || !Double.isFinite(trackStart)
                || !Double.isFinite(trackLength)
                || trackLength <= 0
                || maximum <= minimum) {
            return minimum;
        }
        double fraction = Math.max(0, Math.min(1, (pointerPosition - trackStart) / trackLength));
        return minimum + fraction * (maximum - minimum);
    }

    private void toggleMute() {
        if (volumeSlider.getValue() > 0.001) {
            lastNonZeroVolume = volumeSlider.getValue();
            volumeSlider.setValue(0.0);
        } else {
            volumeSlider.setValue(lastNonZeroVolume > 0.05 ? lastNonZeroVolume : 0.75);
        }
    }

    private void updateVolumeIcon(double volume) {
        if (volumeButton == null) {
            return;
        }
        if (volume <= 0.001) {
            volumeButton.setGraphic(UiIcons.volumeMute(15));
        } else if (volume < 0.5) {
            volumeButton.setGraphic(UiIcons.volumeLow(15));
        } else {
            volumeButton.setGraphic(UiIcons.volumeHigh(15));
        }
    }

    private void installTrackFillSync(Slider slider) {
        slider.valueProperty().addListener((obs, oldVal, newVal) -> applySliderTrackFill(slider));
        slider.skinProperty()
                .addListener((obs, oldSkin, newSkin) -> Platform.runLater(() -> applySliderTrackFill(slider)));
        Platform.runLater(() -> applySliderTrackFill(slider));
    }

    private void applySliderTrackFill(Slider slider) {
        if (mobileMode) {
            return;
        }
        Node track = slider.lookup(".track");
        if (track == null) {
            return;
        }
        double span = slider.getMax() - slider.getMin();
        double fraction = span > 0 ? (slider.getValue() - slider.getMin()) / span : 0.0;
        double pct = Math.max(0.0, Math.min(100.0, fraction * 100.0));
        String startHex = toHex(accentStart);
        String endHex = toHex(accentEnd);
        track.setStyle(
                String.format(
                        Locale.ROOT,
                        "-fx-background-color: linear-gradient(to right, %s 0%%, %s %.2f%%, rgba(255, 255, 255, 0.14) %.2f%%, rgba(255, 255, 255, 0.14) 100%%);",
                        startHex,
                        endHex,
                        pct,
                        pct));
    }

    private void installSeekPreviewPopup() {
        seekPreviewLabel = new Label("00:00");
        seekPreviewLabel.getStyleClass().add("seek-preview-pill");
        seekPreviewLabel.setMouseTransparent(true);

        seekPreviewPopup = new Popup();
        seekPreviewPopup.setAutoHide(false);
        seekPreviewPopup.setConsumeAutoHidingEvents(false);
        seekPreviewPopup.getContent().add(seekPreviewLabel);

        progressSlider.addEventHandler(MouseEvent.MOUSE_MOVED, this::showOrMoveSeekPreview);
        progressSlider.addEventHandler(MouseEvent.MOUSE_DRAGGED, this::showOrMoveSeekPreview);
        progressSlider.addEventHandler(MouseEvent.MOUSE_EXITED, event -> hideSeekPreview());

        progressSlider
                .sceneProperty()
                .addListener(
                        (obs, oldScene, newScene) -> {
                            if (newScene == null) {
                                hideSeekPreview();
                                return;
                            }
                            newScene.windowProperty()
                                    .addListener(
                                            (wObs, oldWin, newWin) -> bindWindowHide(newWin));
                            bindWindowHide(newScene.getWindow());
                        });
    }

    private void bindWindowHide(Window window) {
        if (window == null) {
            hideSeekPreview();
            return;
        }
        window.focusedProperty()
                .addListener(
                        (obs, oldVal, focused) -> {
                            if (!focused) hideSeekPreview();
                        });
        window.showingProperty()
                .addListener(
                        (obs, oldVal, showing) -> {
                            if (!showing) hideSeekPreview();
                        });
    }

    private void showOrMoveSeekPreview(MouseEvent event) {
        if (totalDurationSeconds <= 0.0
                || progressSlider.getScene() == null
                || progressSlider.getScene().getWindow() == null
                || !progressSlider.getScene().getWindow().isShowing()) {
            hideSeekPreview();
            return;
        }
        double value = sliderValueAtPointer(progressSlider, event.getSceneX());
        double span = progressSlider.getMax() - progressSlider.getMin();
        double fraction = span > 0 ? (value - progressSlider.getMin()) / span : 0.0;
        double seconds = Math.max(0.0, Math.min(totalDurationSeconds, fraction * totalDurationSeconds));
        long wholeSeconds = Math.round(seconds);
        seekPreviewLabel.setText("%02d:%02d".formatted(wholeSeconds / 60, wholeSeconds % 60));

        Bounds sliderBounds = progressSlider.localToScreen(progressSlider.getLayoutBounds());
        if (sliderBounds == null) {
            return;
        }
        double pillWidth = seekPreviewLabel.getWidth() > 0 ? seekPreviewLabel.getWidth() : 48.0;
        double x = event.getScreenX() - pillWidth / 2.0;
        double y = sliderBounds.getMinY() - 32.0;
        if (!seekPreviewPopup.isShowing()) {
            seekPreviewPopup.show(progressSlider.getScene().getWindow(), x, y);
            if (seekPreviewPopup.getScene() != null
                    && seekPreviewPopup.getScene().getStylesheets().isEmpty()) {
                seekPreviewPopup
                        .getScene()
                        .getStylesheets()
                        .setAll(progressSlider.getScene().getStylesheets());
            }
        } else {
            seekPreviewPopup.setX(x);
            seekPreviewPopup.setY(y);
        }
    }

    private void updatePlayButtonGlow(double energy) {
        if (playButtonGlow == null) {
            return;
        }
        double alpha = Math.max(0.0, Math.min(1.0, 0.42 + energy * 0.30));
        playButtonGlow.setColor(
                Color.color(accentEnd.getRed(), accentEnd.getGreen(), accentEnd.getBlue(), alpha));
        playButtonGlow.setRadius(14.0 + energy * 10.0);
    }

    private static void installSpringInteraction(
            Button button, double hoverScale, double pressScale) {
        button.hoverProperty()
                .addListener(
                        (obs, oldVal, hovered) -> {
                            if (!button.isPressed()) {
                                animateScale(button, hovered ? hoverScale : 1.0);
                            }
                        });
        button.pressedProperty()
                .addListener(
                        (obs, oldVal, pressed) ->
                                animateScale(
                                        button,
                                        pressed ? pressScale : (button.isHover() ? hoverScale : 1.0)));
    }

    private static void animateScale(Node node, double target) {
        ScaleTransition transition = new ScaleTransition(Duration.millis(110), node);
        transition.setToX(target);
        transition.setToY(target);
        transition.setInterpolator(Interpolator.EASE_OUT);
        transition.play();
    }

    private static String toHex(Color color) {
        Color c = color == null ? DEFAULT_ACCENT_START : color;
        return String.format(
                Locale.ROOT,
                "#%02X%02X%02X",
                (int) Math.round(c.getRed() * 255),
                (int) Math.round(c.getGreen() * 255),
                (int) Math.round(c.getBlue() * 255));
    }

    private static String toRgba(Color color, double alpha) {
        Color c = color == null ? DEFAULT_ACCENT_START : color;
        double clampedAlpha = Math.max(0.0, Math.min(1.0, alpha));
        return String.format(
                Locale.ROOT,
                "rgba(%d, %d, %d, %.3f)",
                (int) Math.round(c.getRed() * 255),
                (int) Math.round(c.getGreen() * 255),
                (int) Math.round(c.getBlue() * 255),
                clampedAlpha);
    }

    /** 创建统一外观及提示的播放控制按钮。 */
    private Button controlButton(String text, Runnable action, String tooltipText) {
        Button button = new Button(text);
        button.getStyleClass().add("control-button");
        if (tooltipText != null) {
            button.setTooltip(new Tooltip(tooltipText));
        }
        button.setOnAction(event -> action.run());
        return button;
    }
}
